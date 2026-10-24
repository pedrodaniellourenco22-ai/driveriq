// Builds the advisor's inputs from the user's real (non-DEMO) trips.

import { TripsRepository } from '@/server/db/trips-repository';
import { tripEarningsCents } from '@/domain/trips/value';
import { DEFAULT_LUNCH, afterDropoffs, onCompleteDays, statsByZone, type AfterDropoff, type DayWindow, type HistoryTrip } from '@/domain/advisor/history';
import { PlaceIndex } from '@/domain/advisor/places';
import { StreetIndex } from '@/domain/advisor/streets';
import { zoneFromAddress } from '@/domain/advisor/zones';
import { prisma } from '@/lib/prisma';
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

/** Street-level places (postal codes with centroid and parish); shared reference data. */
export async function loadPlaces(): Promise<PlaceIndex> {
  const rows = await prisma.postalPlace.findMany({ select: { cp7: true, lat: true, lng: true, freguesia: true, concelho: true } });
  return new PlaceIndex(rows);
}

/** Where an address without a postal code is, when the model's street table knows it: point and parish. */
export type StreetFinder = (address: string) => { lat: number; lng: number; freguesia: string } | null;

export type HistoryOptions = {
  /** Finds the streets of addresses without a postal code from the trips (default: the streets the history alone knows for sure). */
  streets?: (trips: HistoryTrip[]) => StreetFinder;
  /** Parish of a point without a postal code (a GPS drop-off), from the parish boundaries. */
  parishAt?: (lat: number, lng: number) => string | null;
};

export async function loadHistory(userId: string, opts: HistoryOptions = {}): Promise<{ trips: HistoryTrip[]; after: AfterDropoff[]; windows: DayWindow[]; places: PlaceIndex }> {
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
      dropoffPoint: r.destLat != null && r.destLng != null ? { lat: r.destLat, lng: r.destLng } : null,
    });
  }
  const windows = completeWindows();
  const places = await loadPlaces();
  // Addresses without a postal code: the street, when it is known for sure, gives parish and point.
  if (opts.streets) places.useStreets(opts.streets(trips));
  else {
    const streets = new StreetIndex(await prisma.postalPlace.findMany());
    for (const t of trips) {
      streets.addHistory(t.dropoff);
      streets.addHistory(t.pickup);
    }
    places.useStreets((a) => streets.resolve(a, zoneFromAddress(a)?.label));
  }
  if (opts.parishAt) places.useParishes(opts.parishAt);
  return { trips, after: afterDropoffs(onCompleteDays(trips, windows), 60, DEFAULT_LUNCH, places), windows, places };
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
 * Running cost per km for the advisor, from ADVISOR_COST_PER_KM_CENTS; 15 cents by default (set by the driver; the parts below add up to 13.2):
 * electricity 6.8 (14 kWh/100 km + 10% charging loss at 0.44 €/kWh, what the driver really pays per kWh, taxes included: his
 * PowerDot/Atlante sessions of Oct 2026 average 0.437), tyres 1.0, cleaning and small
 * repairs 0.4, and the car losing value with the km (~5; Tesla Model 3 2022 listings).
 */
export function costPerKmCents(raw = process.env.ADVISOR_COST_PER_KM_CENTS): number {
  const v = Number(raw ?? 15);
  return Number.isFinite(v) && v >= 0 ? v : 15;
}

/** Parishes the driver has ended trips in, most frequent first, with their locality. */
export function knownParishes(after: AfterDropoff[]): { name: string; locality: string; samples: number }[] {
  const m = new Map<string, { name: string; locality: string; samples: number }>();
  for (const a of after) {
    if (!a.freguesia) continue;
    const e = m.get(a.freguesia) ?? { name: a.freguesia, locality: a.zoneLabel, samples: 0 };
    e.samples++;
    m.set(a.freguesia, e);
  }
  return [...m.values()].sort((x, y) => y.samples - x.samples || x.name.localeCompare(y.name));
}
