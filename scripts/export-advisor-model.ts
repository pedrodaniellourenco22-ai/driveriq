// Exports the advisor model for the Android app: the user's "what happened after each
// drop-off" samples plus the zone tables. The file holds personal data, so it is written
// outside the repository and copied to the phone over USB (see android/README.md).
//
// Usage:
//   npx tsx --require dotenv/config scripts/export-advisor-model.ts --email you@example.com \
//     --out ../data/advisor-model.json

import { writeFileSync } from 'node:fs';
import { prisma } from '@/lib/prisma';
import { costPerKmCents, loadHistory } from '@/server/advisor/advisor-service';
import { CP4_RANGES, NAME_ALIASES, OVERRIDES } from '@/domain/advisor/concelhos';
import { DEFAULT_LUNCH } from '@/domain/advisor/history';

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
    // month, lat, lng, parish, next parish, next hour (earnings, km, trips; null when the driver stopped).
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
    ]),
    // Postal codes seen in the trips: cp7, lat, lng, parish, concelho (to place offers on the phone).
    places: (await prisma.postalPlace.findMany({ orderBy: { cp7: 'asc' } })).map((p) => [p.cp7, p.lat, p.lng, p.freguesia, p.concelho]),
  };
  writeFileSync(out, JSON.stringify(model));
  console.log(`${after.length} samples from ${trips.length} trips → ${out}`);
  await prisma.$disconnect();
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
