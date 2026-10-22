import { describe, expect, it } from 'vitest';
import { knownTotal, summarizeRecorded } from '@/domain/summary/recorded';
import { odometerDistanceMetres, shiftDurationSeconds } from '@/domain/shifts';

const at = (iso: string) => new Date(iso);

describe('shift facts', () => {
  it('computes duration only for finished, consistent shifts', () => {
    expect(shiftDurationSeconds(at('2026-10-20T08:00:00Z'), at('2026-10-20T16:30:00Z'))).toBe(8.5 * 3600);
    expect(shiftDurationSeconds(at('2026-10-20T08:00:00Z'), null)).toBeNull();
    expect(shiftDurationSeconds(at('2026-10-20T08:00:00Z'), at('2026-10-20T07:00:00Z'))).toBeNull();
  });

  it('computes odometer distance only when both readings exist', () => {
    expect(odometerDistanceMetres(100_000, 250_000)).toBe(150_000);
    expect(odometerDistanceMetres(null, 250_000)).toBeNull();
    expect(odometerDistanceMetres(250_000, 100_000)).toBeNull();
  });
});

describe('knownTotal', () => {
  it('sums known values and counts missing ones', () => {
    expect(knownTotal([100, null, 250, undefined])).toEqual({ total: 350, known: 2, missing: 2 });
  });

  it('returns null, not zero, when nothing is known', () => {
    expect(knownTotal([null, null])).toEqual({ total: null, known: 0, missing: 2 });
    expect(knownTotal([])).toEqual({ total: null, known: 0, missing: 0 });
  });

  it('keeps a recorded zero as known', () => {
    expect(knownTotal([0])).toEqual({ total: 0, known: 1, missing: 0 });
  });
});

describe('summarizeRecorded', () => {
  const trips = [
    { grossFareCents: 1200, tipsCents: 0, platformFeeCents: 300, distanceM: 8000 },
    { grossFareCents: 800, tipsCents: null, platformFeeCents: null, distanceM: 5000 },
    { grossFareCents: null, tipsCents: null, platformFeeCents: null, distanceM: null },
  ];
  const shifts = [
    { startedAt: at('2026-10-20T08:00:00Z'), endedAt: at('2026-10-20T12:00:00Z'), odometerStartM: 1_000_000, odometerEndM: 1_060_000 },
    { startedAt: at('2026-10-21T08:00:00Z'), endedAt: at('2026-10-21T10:00:00Z'), odometerStartM: null, odometerEndM: null },
    { startedAt: at('2026-10-22T08:00:00Z'), endedAt: null, odometerStartM: 2_000_000, odometerEndM: null },
  ];

  it('totals recorded facts and reports what is missing', () => {
    const s = summarizeRecorded(trips, shifts);
    expect(s.tripCount).toBe(3);
    expect(s.fares).toEqual({ total: 2000, known: 2, missing: 1 });
    expect(s.tips).toEqual({ total: 0, known: 1, missing: 2 });
    expect(s.platformFees).toEqual({ total: 300, known: 1, missing: 2 });
    expect(s.passengerDistanceM).toEqual({ total: 13000, known: 2, missing: 1 });
  });

  it('counts only finished shifts for time and odometer distance', () => {
    const s = summarizeRecorded(trips, shifts);
    expect(s.shiftCount).toBe(3);
    expect(s.openShiftCount).toBe(1);
    expect(s.shiftSeconds).toEqual({ total: 6 * 3600, known: 2, missing: 0 });
    expect(s.odometerDistanceM).toEqual({ total: 60_000, known: 1, missing: 1 });
  });
});
