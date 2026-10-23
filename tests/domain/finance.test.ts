import { describe, expect, it } from 'vitest';
import { estimateEnergyCents, lisbonDays, perKmCosts, timeCostsForDays, type CostLine } from '@/domain/finance/costs';
import { computePeriod, type EngineShift, type EngineTrip } from '@/domain/finance/engine';
import { confidence } from '@/domain/quality/confidence';

const at = (iso: string) => new Date(iso);
const cost = (c: Partial<CostLine> & Pick<CostLine, 'amountCents' | 'period'>): CostLine => ({
  source: 'manual',
  validFrom: null,
  validTo: null,
  createdAt: at('2026-01-01T00:00:00Z'),
  ...c,
});

describe('lisbonDays', () => {
  it('lists each Lisbon calendar day once, across the October DST change', () => {
    // 23:00Z on 24 Oct is 00:00 on 25 Oct in Lisbon (still UTC+1).
    expect(lisbonDays(at('2026-10-24T23:00:00Z'), at('2026-10-26T12:00:00Z'))).toEqual(['2026-10-25', '2026-10-26']);
  });

  it('returns a single day for a same-day range', () => {
    expect(lisbonDays(at('2026-10-20T08:00:00Z'), at('2026-10-20T20:00:00Z'))).toEqual(['2026-10-20']);
  });
});

describe('timeCostsForDays', () => {
  const week = ['2026-10-01', '2026-10-02', '2026-10-03', '2026-10-04', '2026-10-05', '2026-10-06', '2026-10-07'];

  it('spreads monthly costs by the days of each month and weekly costs by 7', () => {
    const r = timeCostsForDays([cost({ amountCents: 9300, period: 'per_month' }), cost({ amountCents: 21000, period: 'per_week' })], week);
    expect(r).toEqual({ knownCents: 9300 / 31 * 7 + 21000, estimatedCents: 0 });
  });

  it('keeps estimated costs in their own bucket', () => {
    const r = timeCostsForDays([cost({ amountCents: 700, period: 'per_day', source: 'estimated' })], week.slice(0, 2));
    expect(r).toEqual({ knownCents: 0, estimatedCents: 1400 });
  });

  it('respects validity dates and counts one-off costs on their date', () => {
    const r = timeCostsForDays(
      [
        cost({ amountCents: 100, period: 'per_day', validFrom: at('2026-10-03T10:00:00Z'), validTo: at('2026-10-04T10:00:00Z') }),
        cost({ amountCents: 5000, period: 'one_off', validFrom: at('2026-10-05T10:00:00Z') }),
        cost({ amountCents: 9999, period: 'one_off', validFrom: at('2026-11-05T10:00:00Z') }),
      ],
      week,
    );
    expect(r.knownCents).toBe(200 + 5000);
  });

  it('ignores per-km costs (they depend on distance)', () => {
    expect(timeCostsForDays([cost({ amountCents: 2, period: 'per_km' })], week)).toEqual({ knownCents: 0, estimatedCents: 0 });
  });
});

describe('perKmCosts and energy', () => {
  it('multiplies per-km costs by km and is unknown without distance', () => {
    const lines = [cost({ amountCents: 2, period: 'per_km' }), cost({ amountCents: 3, period: 'per_km', source: 'estimated' })];
    expect(perKmCosts(lines, 100_000)).toEqual({ knownCents: 200, estimatedCents: 300 });
    expect(perKmCosts(lines, null)).toBeNull();
    expect(perKmCosts([], null)).toEqual({ knownCents: 0, estimatedCents: 0 });
  });

  it('estimates energy from consumption, price and km', () => {
    // 16 kWh/100 km × 100 km × 0,20 €/kWh = 3,20 €
    expect(estimateEnergyCents({ consumptionPer100km: 16_000, energyCostDefault: 20 }, 100_000)).toBe(320);
    // 6,5 L/100 km × 50 km × 1,80 €/L = 5,85 €
    expect(estimateEnergyCents({ consumptionPer100km: 6_500, energyCostDefault: 180 }, 50_000)).toBe(585);
    expect(estimateEnergyCents({ consumptionPer100km: null, energyCostDefault: 20 }, 100_000)).toBeNull();
    expect(estimateEnergyCents(null, 100_000)).toBeNull();
  });
});

describe('confidence', () => {
  const base = { closedShifts: 12, tripsWithShift: 100, tripsWithEarnings: 100, hasUnknownCosts: false, estimatedShare: 0.1 };

  it('is "alta" only with enough complete shifts and few estimates', () => {
    expect(confidence(base)).toEqual({ level: 'alta', reasons: [] });
  });

  it('is "insuficiente" without closed shifts or earnings', () => {
    expect(confidence({ ...base, closedShifts: 0 }).level).toBe('insuficiente');
    expect(confidence({ ...base, tripsWithEarnings: 0 }).level).toBe('insuficiente');
  });

  it('drops to "media" or "baixa" and says why', () => {
    expect(confidence({ ...base, closedShifts: 5 })).toEqual({ level: 'media', reasons: ['poucos-turnos'] });
    expect(confidence({ ...base, closedShifts: 2 }).level).toBe('baixa');
    expect(confidence({ ...base, tripsWithEarnings: 70 }).level).toBe('baixa');
    expect(confidence({ ...base, hasUnknownCosts: true }).level).toBe('baixa');
    expect(confidence({ ...base, estimatedShare: 0.5 })).toEqual({ level: 'media', reasons: ['muitas-estimativas'] });
  });
});

describe('computePeriod', () => {
  const vehicle = { consumptionPer100km: 16_000, energyCostDefault: 20 };
  const shifts: EngineShift[] = [
    {
      id: 'S1',
      startedAt: at('2026-10-02T08:00:00Z'),
      endedAt: at('2026-10-02T16:00:00Z'),
      odometerStartM: 100_000,
      odometerEndM: 200_000,
      vehicle,
      pauses: [{ startedAt: at('2026-10-02T12:00:00Z'), endedAt: at('2026-10-02T12:30:00Z') }],
      shiftCosts: [{ category: 'portagem', amountCents: 250, source: 'manual' }],
    },
    {
      id: 'S2',
      startedAt: at('2026-10-03T08:00:00Z'),
      endedAt: at('2026-10-03T12:00:00Z'),
      odometerStartM: null,
      odometerEndM: null,
      vehicle,
      pauses: [],
      shiftCosts: [{ category: 'carregamento', amountCents: 800, source: 'manual' }],
    },
  ];
  const trip = (t: Partial<EngineTrip>): EngineTrip => ({
    netReceivedCents: null,
    grossFareCents: null,
    platformFeeCents: null,
    tipsCents: null,
    distanceM: null,
    shiftId: null,
    ...t,
  });
  const trips: EngineTrip[] = [
    trip({ shiftId: 'S1', netReceivedCents: 1000, tipsCents: 100, distanceM: 10_000 }),
    trip({ shiftId: 'S1', grossFareCents: 2000, platformFeeCents: 500, distanceM: 20_000 }),
    trip({ shiftId: 'S2', netReceivedCents: 900 }),
    trip({ shiftId: 'S2' }),
    trip({ netReceivedCents: 500 }),
  ];
  const r = computePeriod({
    trips,
    shifts,
    costItems: [
      cost({ amountCents: 9300, period: 'per_month' }),
      cost({ amountCents: 21000, period: 'per_week' }),
      cost({ amountCents: 2, period: 'per_km', source: 'estimated' }),
    ],
    days: ['2026-10-01', '2026-10-02', '2026-10-03', '2026-10-04', '2026-10-05', '2026-10-06', '2026-10-07'],
    now: at('2026-10-08T00:00:00Z'),
  });

  it('sums earnings without tips and reports unknown and derived values', () => {
    expect(r.earnings).toEqual({ totalCents: 1000 + 1500 + 900 + 500, trips: 5, withValue: 4, derived: 1 });
  });

  it('subtracts pauses from worked time', () => {
    expect(r.workedSeconds).toBe(7.5 * 3600 + 4 * 3600);
    expect(r.pausedSeconds).toBe(30 * 60);
  });

  it('computes ratios only over complete shifts (S1)', () => {
    expect(r.ratioShifts).toBe(1);
    expect(r.perHourCents).toBe(Math.round((2500 / (7.5 * 3600)) * 3600)); // 3,33 €/h
    expect(r.perKmCents).toBe(25); // 25,00 € / 100 km
  });

  it('keeps empty km as an estimate from complete shifts only', () => {
    expect(r.km).toEqual({ totalM: 100_000, shiftsWithOdometer: 1, passengerM: 30_000, emptyEstimatedM: 70_000 });
  });

  it('uses recorded energy when present and estimates it otherwise, never both', () => {
    expect(r.costs.energyEstimatedCents).toBe(320); // S1 only; S2 has a charging cost
    expect(r.costs.shiftRecordedCents).toBe(1050);
  });

  it('separates known and estimated costs and leaves per-km unknown without full km', () => {
    expect(r.costs.fixedKnownCents).toBe(2100 + 21000);
    expect(r.costs.knownCents).toBe(1050 + 23100);
    expect(r.costs.estimatedCents).toBe(320);
    expect(r.resultBeforeTaxCents).toBe(3900 - 24150 - 320);
  });

  it('lists what is missing and lowers confidence', () => {
    expect(r.missing.sort()).toEqual(['custos-por-km', 'km-conta-km', 'recebido', 'viagens-sem-turno']);
    expect(r.confidence.level).toBe('baixa');
  });

  it('returns no result without any earnings', () => {
    const empty = computePeriod({ trips: [trip({ shiftId: 'S1' })], shifts, costItems: [], days: ['2026-10-02'], now: at('2026-10-08T00:00:00Z') });
    expect(empty.resultBeforeTaxCents).toBeNull();
    expect(empty.perHourCents).toBeNull();
    expect(empty.missing).toContain('custos-fixos');
  });
});
