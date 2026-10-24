// Writes reference results of the TypeScript advisor on a fictional history, so the
// Android (Kotlin) copy can be checked to give exactly the same numbers.
// Usage: npx tsx scripts/advisor-golden.ts android/app/src/test/resources/advisor-golden.json

import { writeFileSync } from 'node:fs';
import { adviseOffer, forecast, rankZones, type Situation } from '@/domain/advisor/simulate';
import type { AfterDropoff } from '@/domain/advisor/history';
import { zoneFromAddress } from '@/domain/advisor/zones';

const out = process.argv[2] ?? 'android/app/src/test/resources/advisor-golden.json';

function drop(i: number): AfterDropoff {
  const zones = [
    ['1000', 'Lisboa'],
    ['1600', 'Lisboa'],
    ['2700', 'Amadora'],
    ['2710', 'Sintra'],
  ] as const;
  const [zone, zoneLabel] = zones[i % 4];
  const [nz, nl] = zones[(i * 7 + 3) % 4];
  return {
    zone,
    zoneLabel,
    band: (['manha', 'almoco', 'tarde', 'final-tarde'] as const)[i % 4],
    day: i % 3 ? 'util' : 'fim-de-semana',
    season: i % 5 ? 'escolar' : 'verao',
    // Clock fields on most drop-offs (a few without, like older history).
    ...(i % 7 ? { hour: 6 + ((i * 5) % 15), weekday: (i * 3) % 7, month: 1 + ((i * 2) % 9) } : {}),
    // Street-level point and parish on most drop-offs: four parishes, points spread ~2 km around each zone.
    ...(i % 5 !== 4 ? { lat: 38.7 + (i % 4) * 0.03 + ((i * 7) % 10) * 0.002, lng: -9.15 - (i % 4) * 0.05 - ((i * 3) % 10) * 0.002, freguesia: ['Arroios', 'Benfica', 'Venteira', 'Algueirão'][i % 4] } : {}),
    // Every ninth drop-off is a long wait at a far place, with the empty km driven back.
    waitMin: i % 9 === 4 ? 70 + (i % 5) * 10 : (i * 13) % 37,
    ...(i % 9 === 4 ? { returnKm: 25.5 + i } : {}),
    next: {
      earningsCents: 400 + ((i * 97) % 1500),
      durationMin: 8 + ((i * 11) % 40),
      distanceKm: i % 6 ? 2 + ((i * 3.7) % 25) : null,
      zone: nz,
      zoneLabel: nl,
      freguesia: i % 3 ? ['Arroios', 'Benfica', 'Venteira', 'Algueirão'][(i * 7 + 3) % 4] : null,
      platform: i % 2 ? 'uber' : 'bolt',
    },
  };
}
// Far places (more than 30 km from central Lisbon): Setúbal with few drop-offs of its own, Sesimbra with enough.
function farDrop(i: number, label: 'Setúbal' | 'Sesimbra'): AfterDropoff {
  const base = drop(i);
  const [zone, lat, lng] = label === 'Setúbal' ? (['2900', 38.52, -8.89] as const) : (['2970', 38.44, -9.1] as const);
  return {
    ...base, zone, zoneLabel: label, lat: lat + (i % 7) * 0.002, lng: lng + (i % 5) * 0.002, freguesia: null,
    waitMin: label === 'Setúbal' ? (i * 5) % 25 : 20 + ((i * 11) % 70),
    ...(i % 4 === 0 && label === 'Sesimbra' ? { returnKm: 12 + (i % 9) } : {}),
  };
}
const history = [
  ...Array.from({ length: 60 }, (_, i) => drop(i)),
  ...Array.from({ length: 12 }, (_, i) => farDrop(100 + i, 'Setúbal')),
  ...Array.from({ length: 22 }, (_, i) => farDrop(200 + i, 'Sesimbra')),
];

const sit = (zone: string, zoneLabel: string, band: Situation['band'], day: Situation['day'] = 'util', season: Situation['season'] = 'escolar'): Situation => ({ zone, zoneLabel, band, day, season });
/** With the clock: minute of day, weekday and month. */
const clock = (s: Situation, minuteOfDay: number, weekday: number, month: number): Situation => ({ ...s, minuteOfDay, weekday, month });

const forecasts = [
  { start: sit('1000', 'Lisboa', 'manha'), upfront: { cents: 0, minutes: 0 }, opts: {} },
  { start: sit('2710', 'Sintra', 'tarde', 'fim-de-semana', 'verao'), upfront: { cents: 1200, minutes: 35, km: 22 }, opts: { costPerKmCents: 10 } },
  { start: sit('9999', 'Faro', 'almoco'), upfront: { cents: 500, minutes: 10 }, opts: { runs: 500, seed: 7, horizonMin: 90 } },
  { start: clock(sit('1600', 'Lisboa', 'manha'), 10 * 60 + 40, 3, 10), upfront: { cents: 0, minutes: 0 }, opts: { costPerKmCents: 13, returnToLabel: 'Amadora' } },
  { start: clock(sit('2710', 'Sintra', 'final-tarde'), 19 * 60 + 50, 6, 7), upfront: { cents: 900, minutes: 25, km: 12 }, opts: { costPerKmCents: 13 } },
  // Street level (point within 1 km) and parish level.
  { start: { ...clock(sit('1600', 'Lisboa', 'manha'), 9 * 60, 2, 3), lat: 38.73, lng: -9.2, freguesia: 'Benfica' }, upfront: { cents: 0, minutes: 0 }, opts: { costPerKmCents: 13, radiusKm: 2 } },
  { start: { ...sit('2700', 'Amadora', 'tarde'), freguesia: 'Venteira' }, upfront: { cents: 600, minutes: 15 }, opts: {} },
  // A destination without postal code (zone "nome:Lisboa"): that pseudo-zone is skipped and the locality is used.
  { start: clock(sit('nome:Lisboa', 'Lisboa', 'manha'), 9 * 60 + 15, 4, 10), upfront: { cents: 1500, minutes: 30, km: 14 }, opts: { costPerKmCents: 13 } },
  // A street in several parishes (which one is not known): the past drop-offs in any of them; too few of them falls back to the zone.
  { start: { ...clock(sit('1600', 'Lisboa', 'manha'), 9 * 60 + 15, 4, 10), freguesias: ['Benfica', 'Venteira'] }, upfront: { cents: 1200, minutes: 25, km: 9 }, opts: { costPerKmCents: 13 } },
  { start: { ...sit('2700', 'Amadora', 'tarde'), freguesias: ['Arroios', 'Algueirão'] }, upfront: { cents: 0, minutes: 0 }, opts: {} },
  { start: { ...sit('2700', 'Amadora', 'tarde'), freguesias: ['Mina de Água', 'Odivelas'] }, upfront: { cents: 0, minutes: 0 }, opts: {} },
  // Already waited 12 minutes: the first wait can only be a longer one, and what is left of it counts.
  { start: clock(sit('1000', 'Lisboa', 'manha'), 10 * 60, 2, 10), upfront: { cents: 0, minutes: 0 }, opts: { costPerKmCents: 13, waitedMin: 12 } },
  { start: { ...clock(sit('1600', 'Lisboa', 'manha'), 9 * 60, 2, 3), lat: 38.73, lng: -9.2, freguesia: 'Benfica' }, upfront: { cents: 0, minutes: 0 }, opts: { costPerKmCents: 13, radiusKm: 2, waitedMin: 60 } }, // longer than almost any wait: falls back to the whole pool
  // Far places: Setúbal borrows the other far places (own ones count 3x), Sesimbra has enough of its own.
  { start: clock(sit('2900', 'Setúbal', 'manha'), 9 * 60 + 40, 1, 10), upfront: { cents: 2300, minutes: 46, km: 55 }, opts: { costPerKmCents: 13, returnToLabel: 'Amadora' } },
  { start: clock(sit('2970', 'Sesimbra', 'tarde'), 15 * 60, 4, 10), upfront: { cents: 1500, minutes: 40, km: 40 }, opts: { costPerKmCents: 13, horizonMin: 120 } },
].map((c) => ({ ...c, expected: forecast(history, c.start, c.upfront, c.opts) }));

const advices = [
  { offer: { earningsCents: 900, pickupMin: 4, tripMin: 18, pickupKm: 1.2, tripKm: 9, destination: sit('2700', 'Amadora', 'tarde') }, current: sit('1600', 'Lisboa', 'tarde'), opts: { costPerKmCents: 10 } },
  { offer: { earningsCents: 1600, pickupMin: 6, tripMin: 40, tripKm: 30, destination: sit('2710', 'Sintra', 'manha') }, current: sit('1000', 'Lisboa', 'manha'), opts: { costPerKmCents: 25 } },
  { offer: { earningsCents: 1450, pickupMin: 5, tripMin: 35, pickupKm: 1.5, tripKm: 25, destination: clock(sit('2700', 'Amadora', 'manha'), 10 * 60, 3, 10) }, current: clock(sit('1600', 'Lisboa', 'manha'), 10 * 60, 3, 10), opts: { costPerKmCents: 13 } },
  // A destination in one of two parishes (a street in both): the pool is the drop-offs of both.
  { offer: { earningsCents: 1300, pickupMin: 4, tripMin: 20, pickupKm: 1.1, tripKm: 8, destination: { ...clock(sit('1600', 'Lisboa', 'tarde'), 15 * 60, 2, 10), freguesias: ['Benfica', 'Venteira'] } }, current: clock(sit('2700', 'Amadora', 'tarde'), 15 * 60, 2, 10), opts: { costPerKmCents: 13 } },
  // Staying put after 15 minutes already waited: only the decline side uses it.
  { offer: { earningsCents: 1100, pickupMin: 4, tripMin: 22, pickupKm: 1.2, tripKm: 13, destination: clock(sit('2700', 'Amadora', 'manha'), 10 * 60, 3, 10) }, current: clock(sit('1600', 'Lisboa', 'manha'), 10 * 60, 3, 10), opts: { costPerKmCents: 13, waitedMin: 15 } },
  // A far destination with few drop-offs of its own: little history, green drops to amber.
  { offer: { earningsCents: 4200, pickupMin: 4, tripMin: 45, pickupKm: 1, tripKm: 55, destination: clock(sit('2900', 'Setúbal', 'manha'), 9 * 60, 1, 10) }, current: clock(sit('2700', 'Amadora', 'manha'), 9 * 60, 1, 10), opts: { costPerKmCents: 13 } },
  // A far destination with no history at all (Faro): counted as there and back, then work as usual.
  { offer: { earningsCents: 2900, pickupMin: 4, tripMin: 61, pickupKm: 2.3, tripKm: 74.6, destination: clock(sit('8000', 'Faro', 'manha'), 9 * 60, 1, 10) }, current: clock(sit('1600', 'Lisboa', 'manha'), 9 * 60, 1, 10), opts: { costPerKmCents: 13 } },
  // The same, with the toll the offer shows (Bolt): 2,20 € on the way back.
  { offer: { earningsCents: 2900, pickupMin: 4, tripMin: 61, pickupKm: 2.3, tripKm: 74.6, returnTollCents: 220, destination: clock(sit('8000', 'Faro', 'manha'), 9 * 60, 1, 10) }, current: clock(sit('1600', 'Lisboa', 'manha'), 9 * 60, 1, 10), opts: { costPerKmCents: 13 } },
  // A destination with a point, judged within 0.6 km only (one airport terminal): acceptRadiusKm.
  { offer: { earningsCents: 1100, pickupMin: 4, tripMin: 22, pickupKm: 1.2, tripKm: 13, destination: { ...clock(sit('1600', 'Lisboa', 'manha'), 10 * 60 + 35, 2, 10), lat: 38.73, lng: -9.2, freguesia: null } }, current: clock(sit('1600', 'Lisboa', 'manha'), 10 * 60 + 35, 2, 10), opts: { costPerKmCents: 13, acceptRadiusKm: 0.6 } },
  // A region never worked (neither end has history): no advice.
  { offer: { earningsCents: 236, pickupMin: 2, tripMin: 4, pickupKm: 0.9, tripKm: 1.8, destination: clock(sit('3800', 'Aveiro', 'manha'), 9 * 60, 1, 10) }, current: clock(sit('3810', 'Aveiro', 'manha'), 9 * 60, 1, 10), opts: { costPerKmCents: 13 } },
  // A slow day: waits 1.7x the usual.
  { offer: { earningsCents: 2000, pickupMin: 5, tripMin: 64, tripKm: 26, destination: clock(sit('1000', 'Lisboa', 'manha'), 8 * 60, 1, 10) }, current: clock(sit('2780', 'Oeiras', 'manha'), 8 * 60, 1, 10), opts: { costPerKmCents: 13, waitFactor: 1.7 } },
].map((c) => ({ ...c, expected: adviseOffer(history, c.offer, c.current, c.opts) }));

const ranking = {
  at: { band: 'tarde', day: 'util', season: 'escolar', minuteOfDay: 15 * 60 + 20, weekday: 2, month: 5 } as const,
  opts: { costPerKmCents: 10, runs: 800 },
  minZoneSamples: 10,
};
const rankingExpected = rankZones(history, ranking.at, ranking.opts, ranking.minZoneSamples);

const addresses = [
  'R. Xavier de Araújo, 1600-226 Lisboa, Portugal',
  'Av Sintra, Casal de Cambra 2605-871, Portugal',
  'Avenida de Brasília, 1350 Lisbon, PRT',
  'Rua Romulo de Carvalho, Queluz, Portugal',
  'Rua Z, 2775-001 Carcavelos, PT',
  'Terminal 1, Aeroporto de Lisboa (LIS), 1700-111 Lisboa, PT',
  'Lisbon, Portugal',
  'Rua Romulo de Carvalho, Queluz, Португалија',
].map((a) => ({ address: a, expected: zoneFromAddress(a) }));

writeFileSync(out, JSON.stringify({ history, forecasts, advices, ranking: { ...ranking, expected: rankingExpected }, addresses }, null, 1));
console.log(`golden → ${out}`);
