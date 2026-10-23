// Turns a driver's trip history (all platforms together) into "what happened
// after each drop-off": how long until the next trip started, how much that
// next trip paid and where it went. This is the raw material of the advisor.

import { dayType, season, timeBand, zoneFromAddress, type DayType, type Season, type TimeBand } from './zones';

export type HistoryTrip = {
  platform: 'uber' | 'bolt';
  /** When the trip started (request accepted / pickup), and when it ended (drop-off). */
  start: Date;
  end: Date;
  /** Driver earnings for the trip, excluding tips and toll reimbursements. */
  earningsCents: number;
  distanceKm: number | null;
  pickup: string | null;
  dropoff: string | null;
};

export type AfterDropoff = {
  zone: string; // CP4
  zoneLabel: string;
  band: TimeBand;
  day: DayType;
  season: Season;
  /** Minutes from this drop-off until the next trip started. */
  waitMin: number;
  next: {
    earningsCents: number;
    durationMin: number;
    zone: string | null;
    zoneLabel: string | null;
    platform: HistoryTrip['platform'];
  };
};

const LISBON = 'Europe/Lisbon';

function lisbonParts(d: Date) {
  const p = new Intl.DateTimeFormat('en-GB', {
    timeZone: LISBON,
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    hourCycle: 'h23',
    weekday: 'short',
  }).formatToParts(d);
  const get = (t: string) => p.find((x) => x.type === t)?.value ?? '';
  const weekdays = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  return { month: Number(get('month')), day: Number(get('day')), hour: Number(get('hour')), weekday: weekdays.indexOf(get('weekday')) };
}

/**
 * For each trip, what happened next on the same working session.
 * A gap longer than `maxGapMin` is treated as a break or going offline (we cannot tell which),
 * so it is not counted as waiting. Overlapping trips (two platforms at once) give a 0-minute wait.
 */
export function afterDropoffs(trips: HistoryTrip[], maxGapMin = 60): AfterDropoff[] {
  const sorted = [...trips].sort((a, b) => a.start.getTime() - b.start.getTime());
  const out: AfterDropoff[] = [];
  for (let i = 0; i < sorted.length - 1; i++) {
    const t = sorted[i];
    const n = sorted[i + 1];
    const zone = zoneFromAddress(t.dropoff);
    if (!zone) continue;
    const waitMin = Math.max(0, (n.start.getTime() - t.end.getTime()) / 60000);
    if (waitMin > maxGapMin) continue;
    const p = lisbonParts(t.end);
    const nextZone = zoneFromAddress(n.dropoff);
    out.push({
      zone: zone.cp4,
      zoneLabel: zone.label,
      band: timeBand(p.hour),
      day: dayType(p.weekday),
      season: season(p.month, p.day),
      waitMin: Math.round(waitMin * 10) / 10,
      next: {
        earningsCents: n.earningsCents,
        durationMin: Math.round((n.end.getTime() - n.start.getTime()) / 60000),
        zone: nextZone?.cp4 ?? null,
        zoneLabel: nextZone?.label ?? null,
        platform: n.platform,
      },
    });
  }
  return out;
}

/** Inclusive Lisbon calendar-day windows, "YYYY-MM-DD". */
export type DayWindow = { from: string; to: string };

/**
 * Keeps only drop-offs (and the trips around them) on days where the history of every platform
 * the driver works on is complete. Outside those days a gap may hide a trip on another platform
 * and would look like waiting. No windows means "all days are complete".
 */
export function onCompleteDays(trips: HistoryTrip[], windows: DayWindow[]): HistoryTrip[] {
  if (windows.length === 0) return trips;
  const day = (d: Date) => new Intl.DateTimeFormat('en-CA', { timeZone: 'Europe/Lisbon' }).format(d);
  return trips.filter((t) => windows.some((w) => day(t.end) >= w.from && day(t.end) <= w.to));
}

export type ZoneStats = {
  zone: string;
  zoneLabel: string;
  samples: number;
  medianWaitMin: number;
  /** Share of drop-offs followed by a new trip within 10 minutes. */
  shareWithin10Min: number;
  medianNextEarningsCents: number;
};

function median(xs: number[]): number {
  const s = [...xs].sort((a, b) => a - b);
  const m = Math.floor(s.length / 2);
  return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2;
}

/**
 * Aggregates drop-offs by zone, most frequent first. `level` picks the grouping:
 * 'cp4' (postal-code area) or 'locality' (Lisboa, Amadora…), which pools more samples.
 */
export function statsByZone(
  items: AfterDropoff[],
  filter: (a: AfterDropoff) => boolean = () => true,
  level: 'cp4' | 'locality' = 'cp4',
): ZoneStats[] {
  const key = (a: AfterDropoff) => (level === 'cp4' ? a.zone : a.zoneLabel);
  const groups = new Map<string, AfterDropoff[]>();
  for (const a of items.filter(filter)) groups.set(key(a), [...(groups.get(key(a)) ?? []), a]);
  return [...groups.entries()]
    .map(([zone, list]) => ({
      zone,
      zoneLabel: list[0].zoneLabel,
      samples: list.length,
      medianWaitMin: Math.round(median(list.map((a) => a.waitMin)) * 10) / 10,
      shareWithin10Min: list.filter((a) => a.waitMin <= 10).length / list.length,
      medianNextEarningsCents: Math.round(median(list.map((a) => a.next.earningsCents))),
    }))
    .sort((a, b) => b.samples - a.samples);
}
