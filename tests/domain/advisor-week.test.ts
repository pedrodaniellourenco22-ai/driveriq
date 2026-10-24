import { describe, expect, it } from 'vitest';
import { weekProfile, MIN_DAYS_PER_HOUR } from '@/domain/advisor/week';
import type { HistoryTrip } from '@/domain/advisor/history';

// January: Lisbon is on UTC, so the times below are the Lisbon ones.
const trip = (day: string, start: string, end: string, cents: number): HistoryTrip => ({
  platform: 'uber',
  start: new Date(`${day}T${start}:00Z`),
  end: new Date(`${day}T${end}:00Z`),
  earningsCents: cents,
  distanceKm: 5,
  pickup: null,
  dropoff: null,
});

describe('weekProfile', () => {
  // Five Mondays (2026-01-05, 12, 19, 26 and 2026-02-02): a trip at 07:00 paying 12 € and one at 09:10 paying 8 €, the day ending at 10:00.
  const mondays = ['2026-01-05', '2026-01-12', '2026-01-19', '2026-01-26', '2026-02-02'];
  const trips = mondays.flatMap((d) => [trip(d, '07:00', '07:30', 1200), trip(d, '09:10', '10:00', 800)]);

  it('reports the weekday with its days, what a day pays and when it starts and ends', () => {
    const [mon] = weekProfile(trips);
    expect(mon.weekday).toBe(1);
    expect(mon.days).toBe(5);
    expect(mon.grossPerDayCents).toBe(2000);
    expect(mon.firstMin).toBe(7 * 60);
    expect(mon.lastMin).toBe(10 * 60);
    // 20 € in 3 hours (07:00 to 10:00)
    expect(mon.hoursPerDay).toBeCloseTo(3, 5);
    expect(mon.grossPerHourCents).toBe(667);
  });

  it('gives what each hour paid while the driver was working in it', () => {
    const [mon] = weekProfile(trips);
    expect(mon.hours.map((h) => [h.hour, h.centsPerHour, h.days])).toEqual([
      [7, 1200, 5],
      [8, 0, 5], // worked through the hour, no trip started in it
      [9, 800, 5],
    ]);
  });

  it('leaves out hours with too few days', () => {
    const few = mondays.slice(0, MIN_DAYS_PER_HOUR - 1).flatMap((d) => [trip(d, '07:00', '07:30', 1200)]);
    expect(weekProfile(few)[0].hours).toEqual([]);
  });
});
