// Exports the advisor model for the Android app: the user's "what happened after each
// drop-off" samples plus the zone tables. The file holds personal data, so it is written
// outside the repository and copied to the phone over USB (see android/README.md).
//
// Usage:
//   npx tsx --require dotenv/config scripts/export-advisor-model.ts --email you@example.com \
//     --out ../data/advisor-model.json

import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { prisma } from '@/lib/prisma';
import { costPerKmCents, loadHistory } from '@/server/advisor/advisor-service';
import { CP4_RANGES, NAME_ALIASES, OVERRIDES } from '@/domain/advisor/concelhos';
import { DEFAULT_LUNCH } from '@/domain/advisor/history';
import { StreetIndex } from '@/domain/advisor/streets';

/**
 * The streets for the phone: the CTT table (every street of the municipalities the driver works in, placed from its postal
 * codes: scripts/ctt-table.ts) and the ones the history alone could place. Where the two disagree on the parish the street is dropped.
 * [byNumber]: streets that cross parishes, by stretches of door numbers.
 */
async function streetTables(trips: { pickup: string | null; dropoff: string | null }[], geoFile: string, cttFile: string) {
  const own = await streetTable(trips, geoFile);
  const merged = new Map<string, (string | number | null)[]>();
  for (const e of own) merged.set(e[0], e);
  let byNumber: unknown[] = [];
  if (existsSync(cttFile)) {
    const ctt: { streets: (string | number | null)[][]; byNumber: unknown[] } = JSON.parse(readFileSync(cttFile, 'utf8'));
    for (const e of ctt.streets) {
      const old = merged.get(e[0] as string);
      if (old && old[1] !== e[1]) merged.delete(e[0] as string);
      else if (!old || e[2] != null) merged.set(e[0] as string, e);
    }
    for (const e of own) if (merged.has(e[0]) && ctt.streets.some((c) => c[0] === e[0] && c[1] !== e[1])) merged.delete(e[0]);
    byNumber = ctt.byNumber;
  }
  return { streets: [...merged.values()].sort((a, b) => ((a[0] as string) < (b[0] as string) ? -1 : 1)), streetsByNumber: byNumber };
}

/** Streets that can be placed for sure (history plus the street lists of the postal codes): see domain/advisor/streets.ts. */
async function streetTable(trips: { pickup: string | null; dropoff: string | null }[], geoFile: string) {
  const places = await prisma.postalPlace.findMany();
  const index = new StreetIndex(places);
  for (const t of trips) {
    index.addHistory(t.pickup);
    index.addHistory(t.dropoff);
  }
  if (existsSync(geoFile)) {
    const geo: Record<string, { ruas?: string[] }> = JSON.parse(readFileSync(geoFile, 'utf8'));
    for (const [cp7, e] of Object.entries(geo)) for (const r of e.ruas ?? []) index.addListed(cp7, r);
  }
  return index.table();
}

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

/**
 * Parish outlines for the plan map (public boundaries saved by tools/collect/geo-parishes.mjs),
 * simplified to ~150 m: [{ name, concelho, rings: [[lat, lng, lat, lng, …]] }].
 */
function outlines(file: string) {
  if (!existsSync(file)) return [];
  const data: Record<string, { nome: string; polygons: number[][][][] }[]> = JSON.parse(readFileSync(file, 'utf8'));
  return Object.entries(data).flatMap(([concelho, list]) =>
    list.map((f) => ({
      name: f.nome,
      concelho,
      rings: f.polygons.map((poly) => simplify(poly[0], 0.0015).flatMap(([lng, lat]) => [Math.round(lat * 1e4) / 1e4, Math.round(lng * 1e4) / 1e4])),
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
  if (!email) throw new Error('Missing --email');
  const user = await prisma.user.findUnique({ where: { email }, select: { id: true } });
  if (!user) throw new Error(`No user with email ${email}`);

  const { trips, after, windows } = await loadHistory(user.id);
  const model = {
    version: 1,
    generatedAt: new Date().toISOString(),
    trips: trips.length,
    windows,
    lunch: DEFAULT_LUNCH,
    defaults: { costPerKmCents: costPerKmCents(), emptyKmPerTrip: 6, horizonMin: 120, runs: 2000 },
    zones: { cp4Ranges: CP4_RANGES, overrides: OVERRIDES, nameAliases: NAME_ALIASES },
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
    // Postal codes seen in the trips: cp7, lat, lng, parish, concelho (to place offers on the phone).
    outlines: outlines(arg('outlines') ?? '../data/freguesias.json'),
    places: (await prisma.postalPlace.findMany({ orderBy: { cp7: 'asc' } })).map((p) => [p.cp7, p.lat, p.lng, p.freguesia, p.concelho]),
    // Streets placed for sure, for offers that show a street but no postal code: key, parish, lat, lng.
    ...(await streetTables(trips, arg('geo') ?? '../data/geo-cp7.json', arg('ctt') ?? '../data/ctt-table.json')),
  };
  writeFileSync(out, JSON.stringify(model));
  console.log(`${after.length} samples from ${trips.length} trips → ${out}`);
  await prisma.$disconnect();
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
