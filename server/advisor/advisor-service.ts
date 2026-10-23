// Builds the advisor's inputs from the user's real (non-DEMO) trips.

import { TripsRepository } from '@/server/db/trips-repository';
import { tripEarningsCents } from '@/domain/trips/value';
import { afterDropoffs, statsByZone, type AfterDropoff, type HistoryTrip } from '@/domain/advisor/history';
import { dayType, season, timeBand } from '@/domain/advisor/zones';
import type { Situation } from '@/domain/advisor/simulate';

export type { Situation };

export async function loadHistory(userId: string): Promise<{ trips: HistoryTrip[]; after: AfterDropoff[] }> {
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
  return { trips, after: afterDropoffs(trips) };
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
    hourCycle: 'h23',
    month: 'numeric',
    day: 'numeric',
    weekday: 'short',
  }).formatToParts(at);
  const g = (t: string) => p.find((x) => x.type === t)?.value ?? '';
  const weekday = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'].indexOf(g('weekday'));
  // The simulator matches by CP4 first; with only a locality we let it start at locality level.
  return {
    zone: `loc:${locality}`,
    zoneLabel: locality,
    band: timeBand(Number(g('hour'))),
    day: dayType(weekday),
    season: season(Number(g('month')), Number(g('day'))),
  };
}
