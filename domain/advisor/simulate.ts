// Monte Carlo forecast of earnings over a horizon (default 2 h), from the
// driver's own history of "what happened after each drop-off".
//
// Starting in a zone at a given time, it repeatedly samples a past drop-off in a
// similar situation (same zone if possible, else same locality, else anywhere),
// waits that long, takes that next trip (earning, duration, distance, next zone) and
// carries on until the horizon. Many runs give a range and probabilities.
// Nothing is invented: every step reuses something that really happened, and the
// result reports how much evidence it rests on.
//
// Kilometres matter too: each run adds the loaded km of the trips it takes plus an
// estimate of the empty km driven to reach each pickup, and the "net" value subtracts
// a cost per km (fuel/energy and wear). With a cost of 0, net equals earnings.
//
// The Android app runs a Kotlin copy of this file (android/.../Advisor.kt); keep them in step.

import type { AfterDropoff } from './history';
import type { DayType, Season, TimeBand } from './zones';

export type Situation = { zone: string; zoneLabel: string; band: TimeBand; day: DayType; season: Season };

export type EvidenceLevel = 'zona' | 'localidade' | 'geral' | 'sem-dados';

export type Forecast = {
  runs: number;
  /** Earnings over the horizon, in cents: 25th, 50th and 75th percentiles. */
  p25: number;
  p50: number;
  p75: number;
  /** Typical kilometres driven over the horizon (loaded + empty). */
  km50: number;
  /** Typical earnings minus the cost of the kilometres, in cents. */
  net50: number;
  /** Probability of a new trip starting within 10 minutes of the first drop-off. */
  pNextWithin10: number;
  /** Where the first step's samples came from, and how many there were. */
  evidence: { level: EvidenceLevel; samples: number };
};

export type SimOptions = {
  horizonMin?: number;
  runs?: number;
  seed?: number;
  minSamples?: number;
  /** Cost of each kilometre driven, in cents (default 0). */
  costPerKmCents?: number;
  /**
   * Empty kilometres per trip: driving to the pickup and moving around between trips (default 6).
   * Calibrated on the driver: 250–350 km a day, 148 km with a passenger, ~50 km home↔Lisbon (not
   * per trip), 12 trips → about 6 km per trip.
   */
  emptyKmPerTrip?: number;
};

/** Small seeded PRNG (mulberry32) so forecasts are reproducible. */
function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

/** Weight of a past drop-off for the current situation: same band, day type and season count more. */
function weight(a: AfterDropoff, s: Situation): number {
  return (a.band === s.band ? 3 : 1) * (a.day === s.day ? 2 : 1) * (a.season === s.season ? 2 : 1);
}

type Pool = { items: AfterDropoff[]; cumulative: number[]; level: EvidenceLevel };

function buildPool(history: AfterDropoff[], s: Situation, minSamples: number): Pool {
  const levels: [EvidenceLevel, AfterDropoff[]][] = [
    ['zona', history.filter((a) => a.zone === s.zone)],
    ['localidade', history.filter((a) => a.zoneLabel === s.zoneLabel)],
    ['geral', history],
  ];
  const [level, items] = levels.find(([, list]) => list.length >= minSamples) ?? ['sem-dados', []];
  let acc = 0;
  const cumulative = items.map((a) => (acc += weight(a, s)));
  return { items, cumulative, level };
}

function pick(pool: Pool, r: number): AfterDropoff {
  const total = pool.cumulative[pool.cumulative.length - 1];
  const x = r * total;
  let lo = 0;
  let hi = pool.cumulative.length - 1;
  while (lo < hi) {
    const mid = (lo + hi) >> 1;
    if (pool.cumulative[mid] >= x) hi = mid;
    else lo = mid + 1;
  }
  return pool.items[lo];
}

const percentile = (sorted: number[], p: number) => sorted[Math.min(sorted.length - 1, Math.floor(p * sorted.length))];

/** Median loaded distance in the history, used when a past trip has no distance. */
function typicalKm(history: AfterDropoff[]): number {
  const known = history
    .map((a) => a.next.distanceKm)
    .filter((d): d is number => d != null)
    .sort((x, y) => x - y);
  return known.length ? known[Math.floor(known.length / 2)] : 8;
}

/**
 * Forecast of earnings over the horizon after becoming free in `start`, plus `upfront`
 * earned in `upfront.minutes` over `upfront.km` before that (e.g. the offered trip: pickup + ride).
 */
export function forecast(
  history: AfterDropoff[],
  start: Situation,
  upfront: { cents: number; minutes: number; km?: number } = { cents: 0, minutes: 0 },
  opts: SimOptions = {},
): Forecast {
  const horizon = opts.horizonMin ?? 120;
  const runs = opts.runs ?? 2000;
  const minSamples = opts.minSamples ?? 5;
  const costPerKm = opts.costPerKmCents ?? 0;
  const emptyKm = opts.emptyKmPerTrip ?? 6;
  const random = rng(opts.seed ?? 1);

  const first = buildPool(history, start, minSamples);
  if (first.level === 'sem-dados') {
    return { runs: 0, p25: 0, p50: 0, p75: 0, km50: 0, net50: 0, pNextWithin10: 0, evidence: { level: 'sem-dados', samples: 0 } };
  }
  const fallbackKm = typicalKm(history);

  const pools = new Map<string, Pool>();
  const poolFor = (s: Situation) => {
    const k = `${s.zone}|${s.zoneLabel}`;
    if (!pools.has(k)) pools.set(k, buildPool(history, s, minSamples));
    return pools.get(k)!;
  };

  const totals: number[] = [];
  const kms: number[] = [];
  const nets: number[] = [];
  let quickFirst = 0;
  for (let run = 0; run < runs; run++) {
    let t = upfront.minutes;
    let total = upfront.cents;
    let km = upfront.km ?? 0;
    let s = start;
    let firstStep = true;
    while (t < horizon) {
      const pool = firstStep ? first : poolFor(s);
      if (pool.items.length === 0) break;
      const a = pick(pool, random());
      if (firstStep && a.waitMin <= 10) quickFirst++;
      firstStep = false;
      t += a.waitMin;
      if (t >= horizon) break;
      const dur = Math.max(1, a.next.durationMin);
      // A trip that runs past the horizon counts in proportion to the time inside it.
      const share = Math.min(1, (horizon - t) / dur);
      total += a.next.earningsCents * share;
      km += emptyKm + (a.next.distanceKm ?? fallbackKm) * share;
      t += dur;
      s = { ...s, zone: a.next.zone ?? s.zone, zoneLabel: a.next.zoneLabel ?? s.zoneLabel };
    }
    totals.push(Math.round(total));
    kms.push(km);
    nets.push(Math.round(total - km * costPerKm));
  }
  totals.sort((x, y) => x - y);
  kms.sort((x, y) => x - y);
  nets.sort((x, y) => x - y);
  return {
    runs,
    p25: percentile(totals, 0.25),
    p50: percentile(totals, 0.5),
    p75: percentile(totals, 0.75),
    km50: Math.round(percentile(kms, 0.5) * 10) / 10,
    net50: percentile(nets, 0.5),
    pNextWithin10: quickFirst / runs,
    evidence: { level: first.level, samples: first.items.length },
  };
}

export type ZoneRank = { zoneLabel: string; samples: number; forecast: Forecast };

/**
 * "Where does it pay to be now?": each locality with at least `minZoneSamples` past drop-offs,
 * ranked by the typical net value of the next 2 hours starting free there, at this time.
 */
export function rankZones(
  history: AfterDropoff[],
  at: { band: TimeBand; day: DayType; season: Season },
  opts: SimOptions = {},
  minZoneSamples = 15,
): ZoneRank[] {
  const counts = new Map<string, number>();
  for (const a of history) counts.set(a.zoneLabel, (counts.get(a.zoneLabel) ?? 0) + 1);
  return [...counts.entries()]
    .filter(([, n]) => n >= minZoneSamples)
    .map(([zoneLabel, samples]) => ({
      zoneLabel,
      samples,
      forecast: forecast(history, { band: at.band, day: at.day, season: at.season, zone: '', zoneLabel }, { cents: 0, minutes: 0 }, opts),
    }))
    .sort((a, b) => b.forecast.net50 - a.forecast.net50 || (a.zoneLabel < b.zoneLabel ? -1 : a.zoneLabel > b.zoneLabel ? 1 : 0));
}

export type Advice = {
  light: 'verde' | 'amarelo' | 'vermelho' | 'sem-dados';
  accept: Forecast;
  decline: Forecast;
};

export type Offer = {
  earningsCents: number;
  pickupMin: number;
  tripMin: number;
  destination: Situation;
  /** Distance to the pickup and of the trip, when the offer shows them. */
  pickupKm?: number;
  tripKm?: number;
};

/**
 * Compares taking the offer (earn it, then continue from its destination) with
 * declining (continue from where the driver is now), over the same horizon.
 * The comparison uses net values (earnings minus the cost of the km driven).
 */
export function adviseOffer(history: AfterDropoff[], offer: Offer, current: Situation, opts: SimOptions = {}): Advice {
  const upfrontKm = (offer.pickupKm ?? 0) + (offer.tripKm ?? 0);
  const accept = forecast(history, offer.destination, { cents: offer.earningsCents, minutes: offer.pickupMin + offer.tripMin, km: upfrontKm }, opts);
  const decline = forecast(history, current, { cents: 0, minutes: 0 }, opts);
  if (accept.evidence.level === 'sem-dados' || decline.evidence.level === 'sem-dados') {
    return { light: 'sem-dados', accept, decline };
  }
  const gain = accept.net50 - decline.net50;
  // Green when the typical outcome is clearly better; red when clearly worse.
  const margin = Math.max(200, decline.net50 * 0.1);
  const light = gain >= margin ? 'verde' : gain <= -margin ? 'vermelho' : 'amarelo';
  return { light, accept, decline };
}
