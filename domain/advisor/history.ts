// Turns a driver's trip history (all platforms together) into "what happened
// after each drop-off": how long until the next trip started, how much that
// next trip paid and where it went. This is the raw material of the advisor.

import { driveBackKm, isFar, type PlaceIndex } from './places';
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
  /** Where the drop-off happened, when the platform gives coordinates (Uber). */
  dropoffPoint?: { lat: number; lng: number } | null;
};

export type AfterDropoff = {
  zone: string; // CP4
  zoneLabel: string;
  band: TimeBand;
  day: DayType;
  season: Season;
  /** Lisbon hour (0–23), weekday (0 = Sunday) and month (1–12) of the drop-off. */
  hour?: number;
  weekday?: number;
  month?: number;
  /** Point and parish of the drop-off (street level), when known. */
  lat?: number;
  lng?: number;
  freguesia?: string | null;
  /**
   * Only on a long wait after a far drop-off (see afterDropoffs): the empty km driven back by road
   * before the next trip, which the simulation adds to the km of the run.
   */
  returnKm?: number;
  /** Minutes from this drop-off until the next trip started. */
  waitMin: number;
  /**
   * What really came in the hour after this drop-off: earnings of the trips started within 60 min and
   * their loaded km; null when the driver stopped (break, lunch, end of day) inside that hour.
   */
  nextHour?: { cents: number; km: number; trips: number } | null;
  next: {
    earningsCents: number;
    durationMin: number;
    /** Loaded distance of the next trip, when known. */
    distanceKm: number | null;
    zone: string | null;
    zoneLabel: string | null;
    /** Parish where the next trip ended, when known. */
    freguesia?: string | null;
    platform: HistoryTrip['platform'];
  };
};

const LISBON = 'Europe/Lisbon';

/** Longest gap after a far drop-off still taken as the drive back (minutes). */
export const MAX_FAR_GAP_MIN = 180;

export function lisbonParts(d: Date) {
  const p = new Intl.DateTimeFormat('en-GB', {
    timeZone: LISBON,
    year: 'numeric',
    month: 'numeric',
    day: 'numeric',
    hour: 'numeric',
    minute: 'numeric',
    hourCycle: 'h23',
    weekday: 'short',
  }).formatToParts(d);
  const get = (t: string) => p.find((x) => x.type === t)?.value ?? '';
  const weekdays = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  return {
    ymd: `${get('year')}-${get('month').padStart(2, '0')}-${get('day').padStart(2, '0')}`,
    month: Number(get('month')),
    day: Number(get('day')),
    hour: Number(get('hour')),
    minute: Number(get('minute')),
    weekday: weekdays.indexOf(get('weekday')),
  };
}

/** Midday window where the longest stop of the day is the lunch break (minutes after midnight). */
export type LunchRule = { fromMin: number; toMin: number; minGapMin: number };

/**
 * Lunch: on each day, the longest gap of at least 30 min that starts between 11:30 and 15:30.
 * In the collected history (Jan–Sep 2026) 135 of 176 working days have one, typically starting
 * around 12:50 and lasting ~1h45; shorter lunches (30–60 min) would otherwise look like waiting.
 */
export const DEFAULT_LUNCH: LunchRule = { fromMin: 11 * 60 + 30, toMin: 15 * 60 + 30, minGapMin: 30 };

/** Point and parish of a trip's drop-off, when the place index knows it. */
function located(t: HistoryTrip, places: PlaceIndex | null): { lat?: number; lng?: number; freguesia?: string | null } {
  const at = places?.locate(t.dropoff, t.dropoffPoint ?? null);
  return at ? { lat: at.lat, lng: at.lng, freguesia: at.freguesia } : {};
}

/** Indices i (in start order) whose gap to trip i+1 is that day's lunch break. */
function lunchGaps(sorted: HistoryTrip[], rule: LunchRule): Set<number> {
  const best = new Map<string, { i: number; gap: number }>();
  for (let i = 0; i < sorted.length - 1; i++) {
    const p = lisbonParts(sorted[i].end);
    const at = p.hour * 60 + p.minute;
    if (at < rule.fromMin || at > rule.toMin) continue;
    const gap = (sorted[i + 1].start.getTime() - sorted[i].end.getTime()) / 60000;
    if (gap < rule.minGapMin) continue;
    const cur = best.get(p.ymd);
    if (!cur || gap > cur.gap) best.set(p.ymd, { i, gap });
  }
  return new Set([...best.values()].map((b) => b.i));
}

/**
 * For each trip, what happened next on the same working session.
 * A gap longer than `maxGapMin` is treated as a break or going offline (we cannot tell which),
 * and so is each day's lunch break (see `DEFAULT_LUNCH`); neither is counted as waiting.
 * Overlapping trips (two platforms at once) give a 0-minute wait.
 * One exception to the first rule: after a FAR drop-off (more than 25 km from central Lisbon: Setúbal,
 * Mafra, Sesimbra…) a long gap on the same day, up to [MAX_FAR_GAP_MIN], is the drive back empty and the wait
 * for work there, not a break; it counts as a wait, with the empty km driven back (returnKm). Without it,
 * only the lucky cases of a far place would remain and it would look easier than it is.
 */
export function afterDropoffs(
  trips: HistoryTrip[],
  maxGapMin = 60,
  lunch: LunchRule | null = DEFAULT_LUNCH,
  places: PlaceIndex | null = null,
): AfterDropoff[] {
  const sorted = [...trips].sort((a, b) => a.start.getTime() - b.start.getTime());
  const lunches = lunch ? lunchGaps(sorted, lunch) : new Set<number>();
  const out: AfterDropoff[] = [];
  const isBreak = (k: number) =>
    k >= sorted.length - 1 || lunches.has(k) || (sorted[k + 1].start.getTime() - sorted[k].end.getTime()) / 60000 > maxGapMin;
  const nextHour = (i: number) => {
    const until = sorted[i].end.getTime() + 60 * 60000;
    let cents = 0;
    let km = 0;
    let trips = 0;
    for (let j = i + 1; j < sorted.length && sorted[j].start.getTime() < until; j++) {
      cents += sorted[j].earningsCents;
      km += sorted[j].distanceKm ?? 0;
      trips++;
      if (isBreak(j) && sorted[j].end.getTime() < until) return null; // stopped inside the hour
    }
    return { cents, km: Math.round(km * 10) / 10, trips };
  };
  for (let i = 0; i < sorted.length - 1; i++) {
    const t = sorted[i];
    const n = sorted[i + 1];
    const zone = zoneFromAddress(t.dropoff);
    if (!zone) continue;
    const waitMin = Math.max(0, (n.start.getTime() - t.end.getTime()) / 60000);
    if (lunches.has(i)) continue;
    const p = lisbonParts(t.end);
    const where = located(t, places);
    let returnKm: number | undefined;
    if (waitMin > maxGapMin) {
      const far = where.lat != null && where.lng != null && isFar({ lat: where.lat, lng: where.lng });
      if (!far || waitMin > MAX_FAR_GAP_MIN || lisbonParts(n.start).ymd !== p.ymd) continue;
      const back = places?.locate(n.pickup, null);
      returnKm = driveBackKm({ lat: where.lat!, lng: where.lng! }, back ? { lat: back.lat, lng: back.lng } : null);
    }
    const nextZone = zoneFromAddress(n.dropoff);
    out.push({
      zone: zone.cp4,
      zoneLabel: zone.label,
      band: timeBand(p.hour),
      day: dayType(p.weekday),
      season: season(p.month, p.day),
      hour: p.hour,
      weekday: p.weekday,
      month: p.month,
      ...where,
      ...(returnKm != null ? { returnKm } : {}),
      waitMin: Math.round(waitMin * 10) / 10,
      nextHour: nextHour(i),
      next: {
        earningsCents: n.earningsCents,
        durationMin: Math.round((n.end.getTime() - n.start.getTime()) / 60000),
        distanceKm: n.distanceKm,
        zone: nextZone?.cp4 ?? null,
        zoneLabel: nextZone?.label ?? null,
        ...(places ? { freguesia: located(n, places).freguesia ?? null } : {}),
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
