// Builds the advisor's inputs from the user's real (non-DEMO) trips.

import { TripsRepository } from '@/server/db/trips-repository';
import { tripEarningsCents } from '@/domain/trips/value';
import { afterDropoffs, onCompleteDays, statsByZone, type AfterDropoff, type DayWindow, type HistoryTrip } from '@/domain/advisor/history';
import { dayType, season, timeBand } from '@/domain/advisor/zones';
import type { Situation } from '@/domain/advisor/simulate';

export type { Situation };

/**
 * Days where every platform history is complete, e.g. "2026-07-23..2026-08-16,2026-09-13..2026-09-27".
 * Waits are only measured on those days (elsewhere a gap may hide a trip on the other platform).
 */
export function completeWindows(raw = process.env.HISTORY_COMPLETE_WINDOWS): DayWindow[] {
  if (!raw) return [];
  return raw
    .split(',')
    .map((w) => w.trim().split('..'))
    .filter((p) => p.length === 2 && /^\d{4}-\d{2}-\d{2}$/.test(p[0]) && /^\d{4}-\d{2}-\d{2}$/.test(p[1]))
    .map(([from, to]) => ({ from, to }));
}

export async function loadHistory(userId: string): Promise<{ trips: HistoryTrip[]; after: AfterDropoff[]; windows: DayWindow[] }> {
  const rows = await new TripsRepository(userId).findAll({ demo: false });
  const trips: HistoryTrip[] = [];
  for (const r of rows) {
    const earnings = tripEarningsCents(r);
    if (!r.endedAt || earnings == null) continue;
    trips.push({
      platform: r.platform?.name === 'Bolt' ? 'bolt' : 'uber',
      start: r.startedAt,
      end: r.endedAt,
      earningsCents: earnings,
      distanceKm: r.distanceM != null ? r.distanceM / 1000 : null,
      pickup: r.originLabel,
      dropoff: r.destLabel,
    });
  }
  const windows = completeWindows();
  return { trips, after: afterDropoffs(onCompleteDays(trips, windows)), windows };
}

/** Localities the driver has ended trips in, most frequent first (for the simulator's pickers). */
export function knownLocalities(after: AfterDropoff[]): { label: string; samples: number }[] {
  return statsByZone(after, () => true, 'locality').map((z) => ({ label: z.zoneLabel, samples: z.samples }));
}

/** The situation "now" in a locality, in Lisbon time. */
export function situationAt(locality: string, at: Date): Situation {
  const p = new Intl.DateTimeFormat('en-GB', {
    timeZone: 'Europe/Lisbon',
    hour: 'numeric',
    minute: 'numeric',
    hourCycle: 'h23',
    month: 'numeric',
    day: 'numeric',
    weekday: 'short',
  }).formatToParts(at);
  const g = (t: string) => p.find((x) => x.type === t)?.value ?? '';
  const weekday = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].indexOf(g('weekday'));
  const hour = Number(g('hour'));
  // The simulator matches by CP4 first; with only a locality we let it start at locality level.
  return {
    zone: `loc:${locality}`,
    zoneLabel: locality,
    band: timeBand(hour),
    day: dayType(weekday),
    season: season(Number(g('month')), Number(g('day'))),
    minuteOfDay: hour * 60 + Number(g('minute')),
    weekday,
    month: Number(g('month')),
  };
}

/**
 * Running cost per km for the advisor, from ADVISOR_COST_PER_KM_CENTS; 13 cents by default:
 * electricity 6.3 (14 kWh/100 km + 10% charging loss at 0.41 €/kWh), tyres 1.0, cleaning and small
 * repairs 0.4, and the car losing value with the km (~5; Tesla Model 3 2022 listings).
 */
export function costPerKmCents(raw = process.env.ADVISOR_COST_PER_KM_CENTS): number {
  const v = Number(raw ?? 13);
  return Number.isFinite(v) && v >= 0 ? v : 13;
}
