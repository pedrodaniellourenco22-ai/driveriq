// Deterministic generator of FICTIONAL demo data. It does not use or imitate
// real Uber/Bolt figures: amounts are random within plain ranges, assigned to a
// "Plataforma DEMO", and some values are left unknown on purpose so the UI
// shows how incomplete data is handled. Every row is persisted with isDemo = true.

export type DemoTrip = {
  startedAt: Date;
  endedAt: Date;
  distanceM: number | null;
  grossFareCents: number | null;
  tipsCents: number | null;
  platformFeeCents: number | null;
};

export type DemoShift = {
  startedAt: Date;
  endedAt: Date;
  odometerStartM: number | null;
  odometerEndM: number | null;
  trips: DemoTrip[];
  chargingCents: number;
};

export type DemoData = {
  platformName: string;
  vehicle: { name: string; fuelType: 'electric'; consumptionPer100km: number; energyCostDefault: number };
  costItems: { category: string; costKind: 'fixed' | 'variable'; amountCents: number; period: 'per_month' | 'per_week' | 'per_km'; source: 'manual' | 'estimated' }[];
  shifts: DemoShift[];
};

/** Small seeded PRNG (mulberry32) so the same seed always yields the same data. */
function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

const MIN = 60_000;

export function generateDemoData(now: Date, seed = 42): DemoData {
  const r = rng(seed);
  const between = (lo: number, hi: number) => Math.round(lo + r() * (hi - lo));

  const shifts: DemoShift[] = [];
  let odometer = 48_250_000; // metres

  for (let daysAgo = 14; daysAgo >= 1; daysAgo--) {
    if (r() < 0.25) continue; // some days off

    const day = new Date(now.getTime() - daysAgo * 24 * 60 * MIN);
    const evening = r() < 0.35;
    const start = new Date(day);
    start.setUTCHours(evening ? between(16, 18) : between(6, 9), between(0, 3) * 15, 0, 0);
    const length = between(5 * 60, 9 * 60) * MIN;
    const end = new Date(start.getTime() + length);

    const trips: DemoTrip[] = [];
    let cursor = start.getTime() + between(5, 20) * MIN;
    let passengerM = 0;
    while (cursor < end.getTime() - 25 * MIN) {
      const duration = between(8, 35) * MIN;
      const distance = between(2_000, 18_000);
      const fare = between(450, 2_200);
      const missingFee = r() < 0.2;
      const missingDistance = r() < 0.08;
      trips.push({
        startedAt: new Date(cursor),
        endedAt: new Date(cursor + duration),
        distanceM: missingDistance ? null : distance,
        grossFareCents: fare,
        tipsCents: r() < 0.15 ? between(50, 300) : r() < 0.5 ? 0 : null,
        platformFeeCents: missingFee ? null : Math.round(fare * 0.25),
      });
      passengerM += distance;
      cursor += duration + between(3, 25) * MIN;
    }

    const emptyM = Math.round(passengerM * (0.3 + r() * 0.4));
    const missingOdometer = r() < 0.15;
    const odoStart = odometer;
    odometer += passengerM + emptyM;

    shifts.push({
      startedAt: start,
      endedAt: end,
      odometerStartM: missingOdometer ? null : odoStart,
      odometerEndM: missingOdometer ? null : odometer,
      trips,
      chargingCents: between(600, 1_500),
    });
  }

  return {
    platformName: 'Plataforma DEMO',
    vehicle: { name: 'Carro DEMO (elétrico)', fuelType: 'electric', consumptionPer100km: 16_000, energyCostDefault: 22 },
    costItems: [
      { category: 'seguro', costKind: 'fixed', amountCents: 9_500, period: 'per_month', source: 'manual' },
      { category: 'aluguer', costKind: 'fixed', amountCents: 22_000, period: 'per_week', source: 'manual' },
      { category: 'manutencao', costKind: 'variable', amountCents: 2, period: 'per_km', source: 'estimated' },
    ],
    shifts,
  };
}
