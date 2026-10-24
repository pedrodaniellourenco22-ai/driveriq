// The driver's typical week: for each weekday, how much was earned per hour worked, when the days usually start and end, and
// what each hour of the day paid when the driver was working in it. Lets the app show which days and hours are strong.

import { lisbonParts, type HistoryTrip } from './history';

export type WeekHour = {
  hour: number;
  /** Earnings started in this hour, averaged over the days the driver was working in it (cents). */
  centsPerHour: number;
  /** How many days the driver was working in this hour. */
  days: number;
};

export type WeekDayProfile = {
  /** 0 = Sunday. */
  weekday: number;
  days: number;
  grossPerDayCents: number;
  hoursPerDay: number;
  /** Earned per hour of the day (first trip to last drop-off). */
  grossPerHourCents: number;
  /** Median start of the first trip and end of the last, in minutes after midnight. */
  firstMin: number;
  lastMin: number;
  hours: WeekHour[];
};

/** An hour is only reported when the driver worked in it on at least this many days of that weekday. */
export const MIN_DAYS_PER_HOUR = 4;

function median(xs: number[]): number {
  const s = [...xs].sort((a, b) => a - b);
  return s[Math.floor(s.length / 2)];
}

/**
 * The week from the trips (Lisbon time). A day runs from the start of its first trip to the end of its last; each trip's earnings
 * count in the hour it started.
 */
export function weekProfile(trips: HistoryTrip[]): WeekDayProfile[] {
  type Day = { weekday: number; first: number; last: number; gross: number; byHour: Map<number, number> };
  const days = new Map<string, Day>();
  for (const t of trips) {
    const s = lisbonParts(t.start);
    const e = lisbonParts(t.end);
    const startMin = s.hour * 60 + s.minute;
    const endMin = e.hour * 60 + e.minute + (e.ymd !== s.ymd ? 1440 : 0);
    const d = days.get(s.ymd) ?? { weekday: s.weekday, first: startMin, last: endMin, gross: 0, byHour: new Map() };
    d.first = Math.min(d.first, startMin);
    d.last = Math.max(d.last, endMin);
    d.gross += t.earningsCents;
    d.byHour.set(s.hour, (d.byHour.get(s.hour) ?? 0) + t.earningsCents);
    days.set(s.ymd, d);
  }
  const byWeekday = new Map<number, Day[]>();
  for (const d of days.values()) byWeekday.set(d.weekday, [...(byWeekday.get(d.weekday) ?? []), d]);
  const out: WeekDayProfile[] = [];
  for (const [weekday, list] of byWeekday) {
    const gross = list.reduce((s, d) => s + d.gross, 0);
    const spanH = list.reduce((s, d) => s + (d.last - d.first) / 60, 0);
    const active = new Map<number, number>();
    const sums = new Map<number, number>();
    for (const d of list) {
      for (let h = Math.floor(d.first / 60); h <= Math.floor((d.last - 1) / 60) && h <= 23; h++) {
        active.set(h, (active.get(h) ?? 0) + 1);
        sums.set(h, (sums.get(h) ?? 0) + (d.byHour.get(h) ?? 0));
      }
    }
    const hours: WeekHour[] = [...active.entries()]
      .filter(([, n]) => n >= MIN_DAYS_PER_HOUR)
      .sort((a, b) => a[0] - b[0])
      .map(([hour, n]) => ({ hour, centsPerHour: Math.round((sums.get(hour) ?? 0) / n), days: n }));
    out.push({
      weekday,
      days: list.length,
      grossPerDayCents: Math.round(gross / list.length),
      hoursPerDay: spanH / list.length,
      grossPerHourCents: spanH > 0 ? Math.round(gross / spanH) : 0,
      firstMin: median(list.map((d) => d.first)),
      lastMin: median(list.map((d) => d.last)),
      hours,
    });
  }
  return out.sort((a, b) => a.weekday - b.weekday);
}
