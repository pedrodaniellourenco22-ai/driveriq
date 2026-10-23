import { describe, expect, it } from 'vitest';
import { resolveTripValue, tripEarningsCents } from '@/domain/trips/value';
import { workTime } from '@/domain/shifts/worktime';

const at = (iso: string) => new Date(iso);

describe('resolveTripValue', () => {
  it('keeps typed values and derives nothing when only Recebido is known', () => {
    const r = resolveTripValue({ netReceivedCents: 1000, grossFareCents: null, platformFeeCents: null });
    expect(r.net).toEqual({ cents: 1000, derived: false });
    expect(r.gross.cents).toBeNull();
    expect(r.fee.cents).toBeNull();
  });

  it('derives Recebido from passenger price and commission', () => {
    const r = resolveTripValue({ netReceivedCents: null, grossFareCents: 2000, platformFeeCents: 500 });
    expect(r.net).toEqual({ cents: 1500, derived: true });
  });

  it('derives the commission or the passenger price from the other two', () => {
    expect(resolveTripValue({ netReceivedCents: 1500, grossFareCents: 2000, platformFeeCents: null }).fee).toEqual({ cents: 500, derived: true });
    expect(resolveTripValue({ netReceivedCents: 1500, grossFareCents: null, platformFeeCents: 500 }).gross).toEqual({ cents: 2000, derived: true });
  });

  it('never derives a negative value', () => {
    expect(resolveTripValue({ netReceivedCents: null, grossFareCents: 300, platformFeeCents: 500 }).net.cents).toBeNull();
  });

  it('flags typed values that do not add up, tolerating 1 cent of rounding', () => {
    expect(resolveTripValue({ netReceivedCents: 1500, grossFareCents: 2000, platformFeeCents: 400 }).inconsistent).toBe(true);
    expect(resolveTripValue({ netReceivedCents: 1501, grossFareCents: 2000, platformFeeCents: 500 }).inconsistent).toBe(false);
  });
});

describe('tripEarningsCents', () => {
  it('is Recebido only: tips never count for earnings', () => {
    expect(tripEarningsCents({ netReceivedCents: 1000, grossFareCents: null, platformFeeCents: null, tipsCents: 150 })).toBe(1000);
    expect(tripEarningsCents({ netReceivedCents: 1000, grossFareCents: null, platformFeeCents: null, tipsCents: null })).toBe(1000);
  });

  it('stays unknown without Recebido, even with a tip', () => {
    expect(tripEarningsCents({ netReceivedCents: null, grossFareCents: 2000, platformFeeCents: null, tipsCents: 200 })).toBeNull();
  });

  it('uses a derived Recebido', () => {
    expect(tripEarningsCents({ netReceivedCents: null, grossFareCents: 2000, platformFeeCents: 500, tipsCents: 0 })).toBe(1500);
  });
});

describe('workTime', () => {
  const start = at('2026-10-20T08:00:00Z');
  const end = at('2026-10-20T16:00:00Z');

  it('subtracts pauses from the shift duration', () => {
    const w = workTime(start, end, [{ startedAt: at('2026-10-20T12:00:00Z'), endedAt: at('2026-10-20T12:45:00Z') }], end);
    expect(w).toEqual({ elapsedSeconds: 8 * 3600, pausedSeconds: 45 * 60, workedSeconds: 8 * 3600 - 45 * 60, onPause: false });
  });

  it('merges overlapping pauses and clips them to the shift', () => {
    const w = workTime(
      start,
      end,
      [
        { startedAt: at('2026-10-20T12:00:00Z'), endedAt: at('2026-10-20T12:30:00Z') },
        { startedAt: at('2026-10-20T12:15:00Z'), endedAt: at('2026-10-20T12:45:00Z') },
        { startedAt: at('2026-10-20T07:00:00Z'), endedAt: at('2026-10-20T08:10:00Z') },
        { startedAt: at('2026-10-20T15:50:00Z'), endedAt: at('2026-10-20T17:00:00Z') },
      ],
      end,
    );
    expect(w.pausedSeconds).toBe((45 + 10 + 10) * 60);
  });

  it('counts an open shift and an open pause up to now', () => {
    const now = at('2026-10-20T10:00:00Z');
    const w = workTime(start, null, [{ startedAt: at('2026-10-20T09:30:00Z'), endedAt: null }], now);
    expect(w).toEqual({ elapsedSeconds: 2 * 3600, pausedSeconds: 30 * 60, workedSeconds: 90 * 60, onPause: true });
  });
});
