// Exports the advisor model for the Android app: the user's "what happened after each
// drop-off" samples plus the zone tables and where every street and postal code is. The file
// holds personal data, so it is written outside the repository and copied to the phone over
// USB (see android/README.md).
//
// Usage:
//   npx tsx --require dotenv/config scripts/export-advisor-model.ts --email you@example.com \
//     --out ../data/advisor-model.json

import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { prisma } from '@/lib/prisma';
import { costPerKmCents, loadHistory } from '@/server/advisor/advisor-service';
import { CP4_RANGES, NAME_ALIASES, OVERRIDES } from '@/domain/advisor/concelhos';
import { DEFAULT_LUNCH } from '@/domain/advisor/history';
import { weekProfile } from '@/domain/advisor/week';
import { ParishIndex } from '@/domain/advisor/parishes';
import { zoneFromAddress } from '@/domain/advisor/zones';
import { buildStreetsModel, localityAliases, lookup, parseGeocoderCache, pointSightings } from './ctt-table';

/** Douglas–Peucker simplification of a ring of [lng, lat] points (tolerance in degrees). */
function simplify(ring: number[][], tol: number): number[][] {
  if (ring.length < 4) return ring;
  const dist = (p: number[], a: number[], b: number[]) => {
    const dx = b[0] - a[0];
    const dy = b[1] - a[1];
    const len = dx * dx + dy * dy;
    const t = len === 0 ? 0 : Math.max(0, Math.min(1, ((p[0] - a[0]) * dx + (p[1] - a[1]) * dy) / len));
    return Math.hypot(p[0] - (a[0] + t * dx), p[1] - (a[1] + t * dy));
  };
  const keep = new Array(ring.length).fill(false);
  keep[0] = keep[ring.length - 1] = true;
  const stack: [number, number][] = [[0, ring.length - 1]];
  while (stack.length) {
    const [i, j] = stack.pop()!;
    let far = -1;
    let max = tol;
    for (let k = i + 1; k < j; k++) {
      const d = dist(ring[k], ring[i], ring[j]);
      if (d > max) {
        max = d;
        far = k;
      }
    }
    if (far >= 0) {
      keep[far] = true;
      stack.push([i, far], [far, j]);
    }
  }
  return ring.filter((_, k) => keep[k]);
}

/** Simplification of the parish outlines, in degrees (~45 m): fine enough to say which parish a point is in, 99.8% of the time. */
export const OUTLINE_TOLERANCE = 0.0004;

/**
 * Parish outlines (public boundaries saved by tools/collect/geo-parishes.mjs), simplified to ~45 m, for the plan map and to tell
 * which parish a point is in: [{ name, concelho, rings: [[lat, lng, lat, lng, …]] }].
 */
function outlines(file: string) {
  if (!existsSync(file)) return [];
  const data: Record<string, { nome: string; polygons: number[][][][] }[]> = JSON.parse(readFileSync(file, 'utf8'));
  return Object.entries(data).flatMap(([concelho, list]) =>
    list.map((f) => ({
      name: f.nome,
      concelho,
      rings: f.polygons.map((poly) => simplify(poly[0], OUTLINE_TOLERANCE).flatMap(([lng, lat]) => [Math.round(lat * 1e4) / 1e4, Math.round(lng * 1e4) / 1e4])),
    })),
  );
}

function arg(name: string): string | undefined {
  const i = process.argv.indexOf(`--${name}`);
  return i > 0 ? process.argv[i + 1] : undefined;
}

async function main() {
  const email = arg('email')?.toLowerCase();
  const out = arg('out') ?? '../data/advisor-model.json';
  const dataDir = arg('data') ?? '../data';
  if (!email) throw new Error('Missing --email');
  const user = await prisma.user.findUnique({ where: { email }, select: { id: true } });
  if (!user) throw new Error(`No user with email ${email}`);

  // Where every postal code and street is: the CTT list with the point of each postal code (see scripts/ctt-table.ts), plus what the
  // driver's own past addresses place where the list has nothing: addresses with a postal code, GPS drop-offs without one (the parish
  // of the point, from the parish boundaries) and the answers the phone's geocoder gave (files/geocoder-cache.json, brought by phone.sh).
  const known = (await prisma.postalPlace.findMany()).map((p) => ({ cp7: p.cp7, lat: p.lat, lng: p.lng, freguesia: p.freguesia, concelho: p.concelho }));
  const parishFile = arg('outlines') ?? `${dataDir}/freguesias.json`;
  const boundaries = existsSync(parishFile) ? new ParishIndex(JSON.parse(readFileSync(parishFile, 'utf8'))) : null;
  const parishAt = (lat: number, lng: number) => boundaries?.at(lat, lng)?.freguesia ?? null;
  const cacheFile = `${dataDir}/geocoder-cache.json`;
  let streets!: ReturnType<typeof buildStreetsModel>;
  const { trips, after, windows } = await loadHistory(user.id, {
    parishAt: boundaries ? parishAt : undefined,
    // The history's own addresses without a postal code (nor a point) are placed with the same table as the offers.
    streets: (history) => {
      const noCode = history.filter((t) => t.dropoff && !/\b\d{4}-\d{3}\b/.test(t.dropoff) && t.dropoffPoint);
      const points = [...noCode.map((t) => ({ address: t.dropoff, lat: t.dropoffPoint!.lat, lng: t.dropoffPoint!.lng })), ...(existsSync(cacheFile) ? parseGeocoderCache(readFileSync(cacheFile, 'utf8')) : [])];
      streets = buildStreetsModel(dataDir, { addresses: history.flatMap((t) => [t.pickup, t.dropoff]), sightings: boundaries ? pointSightings(points, parishAt) : [], morePlaces: known });
      return (address) => {
        const c = lookup(streets.entries, address, zoneFromAddress(address)?.label)?.candidates;
        return c && c.length === 1 && c[0].lat != null && c[0].lng != null ? { lat: c[0].lat, lng: c[0].lng, freguesia: c[0].parish } : null;
      };
    },
  });
  const model = {
    version: 1,
    generatedAt: new Date().toISOString(),
    trips: trips.length,
    windows,
    lunch: DEFAULT_LUNCH,
    defaults: { costPerKmCents: costPerKmCents(), emptyKmPerTrip: 6, horizonMin: 120, runs: 2000 },
    zones: { cp4Ranges: CP4_RANGES, overrides: OVERRIDES, nameAliases: { ...localityAliases(dataDir, NAME_ALIASES), ...NAME_ALIASES } },
    // Compact rows: zone, label, band, day, season, wait, next earnings, duration, km, zone, label, hour, weekday,
    // month, lat, lng, parish, next parish, next hour (earnings, km, trips; null when the driver stopped), empty km driven back after a long wait at a far place.
    after: after.map((a) => [
      a.zone,
      a.zoneLabel,
      a.band,
      a.day,
      a.season,
      a.waitMin,
      a.next.earningsCents,
      a.next.durationMin,
      a.next.distanceKm,
      a.next.zone,
      a.next.zoneLabel,
      a.hour ?? null,
      a.weekday ?? null,
      a.month ?? null,
      a.lat ?? null,
      a.lng ?? null,
      a.freguesia ?? null,
      a.next.freguesia ?? null,
      a.nextHour?.cents ?? null,
      a.nextHour?.km ?? null,
      a.nextHour?.trips ?? null,
      a.returnKm ?? null,
    ]),
    // The typical week: weekday, days, € per day (cents), hours per day (×10), € per hour (cents), median first start and last end (minutes), and
    // the hours [hour, cents per hour worked, days]. See domain/advisor/week.ts.
    week: weekProfile(trips).map((w) => [w.weekday, w.days, w.grossPerDayCents, Math.round(w.hoursPerDay * 10), w.grossPerHourCents, w.firstMin, w.lastMin, w.hours.map((h) => [h.hour, h.centsPerHour, h.days])]),
    outlines: outlines(parishFile),
    // Names of parishes and municipalities, numbered; the two tables below refer to them by number.
    dict: streets.dict,
    // Every postal code with its point, parish and municipality: "cp7|lat|lng|parish|concelho".
    placesC: streets.placesC,
    // Every street of the municipalities worked in, as "key<TAB>entry": the parish it is in (or the parishes it may be in) and the
    // stretches by door number (see domain/advisor/streettable.ts).
    streetsC: streets.streetsC,
  };
  writeFileSync(out, JSON.stringify(model));
  console.log(`${after.length} samples from ${trips.length} trips → ${out}`);
  console.log(`${streets.placesC.length} postal codes · ${streets.streetsC.length} streets (${streets.learned} learned from the driver's own addresses and the geocoder) · ${model.outlines.length} parish outlines`);
  await prisma.$disconnect();
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
