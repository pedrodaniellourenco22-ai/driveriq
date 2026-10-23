// Monte Carlo forecast of earnings over a horizon (default 2 h), from the
// driver's own history of "what happened after each drop-off".
//
// Starting in a zone at a given time, it repeatedly samples a past drop-off in a
// similar situation (same zone if possible, else same locality, else anywhere),
// waits that long, takes that next trip (earning, duration, next zone) and
// carries on until the horizon. Many runs give a range and probabilities.
// Nothing is invented: every step reuses something that really happened, and the
// result reports how much evidence it rests on.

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
  /** Probability of a new trip starting within 10 minutes of the first drop-off. */
  pNextWithin10: number;
  /** Where the first step's samples came from, and how many there were. */
  evidence: { level: EvidenceLevel; samples: number };
};

export type SimOptions = { horizonMin?: number; runs?: number; seed?: number; minSamples?: number };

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

/**
 * Forecast of earnings over the horizon after becoming free in `start`, plus `upfrontCents`
 * earned in `upfrontMin` minutes before that (e.g. the offered trip: pickup + ride).
 */
export function forecast(
  history: AfterDropoff[],
  start: Situation,
  upfront: { cents: number; minutes: number } = { cents: 0, minutes: 0 },
  opts: SimOptions = {},
): Forecast {
  const horizon = opts.horizonMin ?? 120;
  const runs = opts.runs ?? 2000;
  const minSamples = opts.minSamples ?? 5;
  const random = rng(opts.seed ?? 1);

  const first = buildPool(history, start, minSamples);
  if (first.level === 'sem-dados') {
    return { runs: 0, p25: 0, p50: 0, p75: 0, pNextWithin10: 0, evidence: { level: 'sem-dados', samples: 0 } };
  }

  const pools = new Map<string, Pool>();
  const poolFor = (s: Situation) => {
    const k = `${s.zone}|${s.zoneLabel}`;
    if (!pools.has(k)) pools.set(k, buildPool(history, s, minSamples));
    return pools.get(k)!;
  };

  const totals: number[] = [];
  let quickFirst = 0;
  for (let run = 0; run < runs; run++) {
    let t = upfront.minutes;
    let total = upfront.cents;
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
      total += a.next.earningsCents * Math.min(1, (horizon - t) / dur);
      t += dur;
      s = { ...s, zone: a.next.zone ?? s.zone, zoneLabel: a.next.zoneLabel ?? s.zoneLabel };
    }
    totals.push(Math.round(total));
  }
  totals.sort((x, y) => x - y);
  return {
    runs,
    p25: percentile(totals, 0.25),
    p50: percentile(totals, 0.5),
    p75: percentile(totals, 0.75),
    pNextWithin10: quickFirst / runs,
    evidence: { level: first.level, samples: first.items.length },
  };
}

export type Advice = {
  light: 'verde' | 'amarelo' | 'vermelho' | 'sem-dados';
  accept: Forecast;
  decline: Forecast;
};

/**
 * Compares taking the offer (earn it, then continue from its destination) with
 * declining (continue from where the driver is now), over the same horizon.
 */
export function adviseOffer(
  history: AfterDropoff[],
  offer: { earningsCents: number; pickupMin: number; tripMin: number; destination: Situation },
  current: Situation,
  opts: SimOptions = {},
): Advice {
  const accept = forecast(history, offer.destination, { cents: offer.earningsCents, minutes: offer.pickupMin + offer.tripMin }, opts);
  const decline = forecast(history, current, { cents: 0, minutes: 0 }, opts);
  if (accept.evidence.level === 'sem-dados' || decline.evidence.level === 'sem-dados') {
    return { light: 'sem-dados', accept, decline };
  }
  const gain = accept.p50 - decline.p50;
  // Green when the typical outcome is clearly better; red when clearly worse.
  const margin = Math.max(200, decline.p50 * 0.1);
  const light = gain >= margin ? 'verde' : gain <= -margin ? 'vermelho' : 'amarelo';
  return { light, accept, decline };
}
