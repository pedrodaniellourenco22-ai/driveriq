// Monte Carlo forecast of earnings over a horizon (default 1 h), from the
// driver's own history of "what happened after each drop-off".
//
// Starting in a zone at a given time, it repeatedly samples a past drop-off in a
// similar situation (same zone if possible, else same locality, else anywhere),
// waits that long, takes that next trip (earning, duration, distance, next zone) and
// carries on until the horizon. Many runs give a range and probabilities.
// Nothing is invented: every step reuses something that really happened, and the
// result reports how much evidence it rests on.
//
// "Similar" means: the closer the hour (when the clock is known), the same weekday or at
// least the same kind of day, and the same month or season count more. The clock moves
// on as each simulated trip ends, so a run that crosses into lunchtime uses lunchtime data.
//
// Kilometres matter too: each run adds the loaded km of the trips it takes plus an
// estimate of the empty km driven to reach each pickup, and the "net" value subtracts
// a cost per km (energy, tyres, depreciation…). With a cost of 0, net equals earnings.
//
// The Android app runs a Kotlin copy of this file (android/.../Advisor.kt); keep them in step.

import type { AfterDropoff } from './history';
import { distanceKm, isFar } from './places';
import { timeBand, type DayType, type Season, type TimeBand } from './zones';

export type Situation = {
  zone: string;
  zoneLabel: string;
  band: TimeBand;
  day: DayType;
  season: Season;
  /** Street-level point and parish, when known (searched first, see buildPool). */
  lat?: number;
  lng?: number;
  freguesia?: string | null;
  /**
   * When the destination is in one of SEVERAL parishes and which one is not known (a street that exists in each): all of them. The
   * pool is then the past drop-offs in any of them (level 'freguesias'). Not used when [freguesia] is known.
   */
  freguesias?: string[];
  /** Lisbon clock (minutes after midnight), weekday (0 = Sunday) and month, when known. */
  minuteOfDay?: number;
  weekday?: number;
  month?: number;
};

export type EvidenceLevel = 'rua' | 'freguesia' | 'freguesias' | 'zona' | 'localidade' | 'longe' | 'geral' | 'sem-dados';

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
  /** Probability of a new trip starting within 10 / 20 minutes of the first drop-off. */
  pNextWithin10: number;
  pNextWithin20: number;
  /** Probability of waiting more than 30 minutes there for the next trip ("stuck"). */
  pWaitOver30: number;
  /** Typical wait for the first next trip, in minutes. */
  firstWait50: number;
  /** Where the first next trip went, most frequent first (locality and share of runs, top 3). */
  nextTop: { zoneLabel: string; share: number }[];
  /** Probability that the first next trip ends in `returnToLabel` (null when not asked). */
  pReturn: number | null;
  /** Where the first step's samples came from, and how many there were. */
  evidence: { level: EvidenceLevel; samples: number; far: boolean };
};

export type SimOptions = {
  /** Minutes looked at (default 60). For an offer: after arriving at the destination. */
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
  /**
   * How today compares with the usual (default 1): waits are multiplied by this. Above 1 on a slow
   * day (fewer offers than usual), below 1 on a busy one. See DayMeter in the Android app.
   */
  waitFactor?: number;
  /**
   * Minutes the driver has already waited here for the next trip (default 0): the first wait can only be one that lasts longer than
   * that, and what is left of it is what counts (when at least MIN_WAITED_POOL such waits exist). Used for staying put.
   */
  waitedMin?: number;
  /**
   * The street-level search starts at radiusKm and widens to 2x and 3x until it has enough drop-offs (default true): in a quiet
   * area 1 km finds too few. Off for a place judged within its own radius (an airport terminal).
   */
  widenRadius?: boolean;
  /** Radius of the street-level search around a point, in km (default 1). */
  radiusKm?: number;
  /** Radius for the destination of an offer only (a known place such as one airport terminal is judged more tightly than a street). */
  acceptRadiusKm?: number;
  /** Locality whose "comes back here" probability is reported (pReturn). */
  returnToLabel?: string;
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

/**
 * Weight of a past drop-off for the current situation (integers, so sampling is exact).
 * Time: same hour 8, ±1 h 4, ±2 h 2, else same band 2 / 1 (without a clock: same band 3 / 1).
 * Day: same weekday 4, same kind of day 2, else 1 (without a weekday: same kind 2 / 1).
 * Season: same month 3, same season 2, else 1 (without a month: same season 2 / 1).
 */
function weight(a: AfterDropoff, s: Situation): number {
  let time: number;
  if (s.minuteOfDay != null && a.hour != null) {
    const h = Math.floor(s.minuteOfDay / 60);
    const d = Math.min(Math.abs(a.hour - h), 24 - Math.abs(a.hour - h));
    time = d === 0 ? 8 : d === 1 ? 4 : d === 2 ? 2 : a.band === s.band ? 2 : 1;
  } else {
    time = a.band === s.band ? 3 : 1;
  }
  let day: number;
  if (s.weekday != null && a.weekday != null) day = a.weekday === s.weekday ? 4 : a.day === s.day ? 2 : 1;
  else day = a.day === s.day ? 2 : 1;
  let season: number;
  if (s.month != null && a.month != null) season = a.month === s.month ? 3 : a.season === s.season ? 2 : 1;
  else season = a.season === s.season ? 2 : 1;
  return time * day * season;
}

type Pool = { items: AfterDropoff[]; cumulative: number[]; level: EvidenceLevel; far: boolean };

/** Fewest past drop-offs needed to trust the street and parish levels. */
/** Fewest past waits longer than the one already spent for the remaining wait to be taken from them. */
export const MIN_WAITED_POOL = 4;
export const MIN_STREET_SAMPLES = 8;
export const MIN_PARISH_SAMPLES = 6;

/** Fewest past drop-offs a far place needs of its own; below it the pool is all the far places (see buildPool). */
export const FAR_LOCAL_MIN = 20;
/** The place's own drop-offs count this many times more than those of the other far places. */
const LOCAL_WEIGHT = 3;
/** Fewest drop-offs with a point for a locality to have a centre. */
const MIN_CENTROID = 3;
/** Below this many samples a far destination is "little history": the card says so and green drops to amber. */
export const FEW_SAMPLES = 15;
/** From FEW_SAMPLES up to this many, a far destination can be green but needs a bigger advantage (the history is thin). */
export const THIN_SAMPLES = 20;
export const THIN_GREEN_MARGIN_CENTS = 500;

/** Localities whose centre (mean of their drop-offs with a point) is more than 25 km from central Lisbon. */
function farLabels(history: AfterDropoff[]): Set<string> {
  const acc = new Map<string, { lat: number; lng: number; n: number }>();
  for (const a of history) {
    if (a.lat == null || a.lng == null) continue;
    const v = acc.get(a.zoneLabel) ?? { lat: 0, lng: 0, n: 0 };
    v.lat += a.lat;
    v.lng += a.lng;
    v.n += 1;
    acc.set(a.zoneLabel, v);
  }
  const out = new Set<string>();
  for (const [label, v] of acc) if (v.n >= MIN_CENTROID && isFar({ lat: v.lat / v.n, lng: v.lng / v.n })) out.add(label);
  return out;
}

/**
 * Past drop-offs like this situation, from the finest level with enough of them: within
 * `radiusKm` of the point (street), same parish, same postal-code area (CP4), same locality,
 * else everything.
 */
function buildPool(history: AfterDropoff[], s: Situation, minSamples: number, radiusKm: number, far: Set<string>, widen = true): Pool {
  const levels: [EvidenceLevel, () => AfterDropoff[], number][] = [];
  if (s.lat != null && s.lng != null) {
    const here = { lat: s.lat, lng: s.lng };
    const min = Math.max(minSamples, MIN_STREET_SAMPLES);
    const within = (r: number) => history.filter((a) => a.lat != null && a.lng != null && distanceKm(here, { lat: a.lat, lng: a.lng }) <= r);
    levels.push([
      'rua',
      () => {
        for (const r of widen ? [radiusKm, radiusKm * 2, radiusKm * 3] : [radiusKm]) {
          const found = within(r);
          if (found.length >= min) return found;
        }
        return within(radiusKm);
      },
      min,
    ]);
  }
  if (s.freguesia) levels.push(['freguesia', () => history.filter((a) => a.freguesia === s.freguesia), Math.max(minSamples, MIN_PARISH_SAMPLES)]);
  else if (s.freguesias && s.freguesias.length >= 2) {
    const set = new Set(s.freguesias);
    levels.push(['freguesias', () => history.filter((a) => a.freguesia != null && set.has(a.freguesia)), Math.max(minSamples, MIN_PARISH_SAMPLES)]);
  }
  // "nome:Lisboa" is not a postal area: it only says the address had no postal code. Those drop-offs are a mixed bag, not
  // the destination, so this level is skipped for them and the whole locality is used instead.
  levels.push(['zona', () => (s.zone.startsWith('nome:') ? [] : history.filter((a) => a.zone === s.zone)), minSamples]);
  levels.push(['localidade', () => history.filter((a) => a.zoneLabel === s.zoneLabel), minSamples]);
  levels.push(['geral', () => history, minSamples]);
  let level: EvidenceLevel = 'sem-dados';
  let items: AfterDropoff[] = [];
  for (const [l, list, min] of levels) {
    const found = list();
    if (found.length >= min) {
      level = l;
      items = found;
      break;
    }
  }
  // A destination far from Lisbon (Setúbal, Sesimbra…) with fewer than FAR_LOCAL_MIN drop-offs of its own borrows
  // those of all the far places, its own counting LOCAL_WEIGHT times more: what happens next there (waiting, the
  // empty drive back) is alike, and a few cases alone say little.
  const startFar = (s.lat != null && s.lng != null && isFar({ lat: s.lat, lng: s.lng })) || far.has(s.zoneLabel);
  if (startFar && !(level !== 'geral' && level !== 'sem-dados' && items.length >= FAR_LOCAL_MIN)) {
    const farRows = history.filter((a) => far.has(a.zoneLabel));
    if (farRows.length >= Math.max(minSamples, 5)) {
      level = 'longe';
      items = farRows;
    }
  }
  let acc = 0;
  const cumulative = items.map((a) => (acc += weight(a, s) * (level === 'longe' && a.zoneLabel === s.zoneLabel ? LOCAL_WEIGHT : 1)));
  return { items, cumulative, level, far: startFar };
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

/** The same situation `minutes` later on the clock (time band follows); unchanged without a clock. */
export function later(s: Situation, minutes: number): Situation {
  if (s.minuteOfDay == null) return s;
  const m = Math.floor(s.minuteOfDay + minutes) % 1440;
  return { ...s, minuteOfDay: m, band: timeBand(Math.floor(m / 60)) };
}

/**
 * Forecast of earnings over the horizon after becoming free in `start`, plus `upfront`
 * earned in `upfront.minutes` over `upfront.km` before that (e.g. the offered trip: pickup + ride).
 * `start` is the situation when free (for an offer: at the destination, at arrival time).
 */
export function forecast(
  history: AfterDropoff[],
  start: Situation,
  upfront: { cents: number; minutes: number; km?: number } = { cents: 0, minutes: 0 },
  opts: SimOptions = {},
): Forecast {
  const horizon = opts.horizonMin ?? 60;
  const runs = opts.runs ?? 2000;
  const minSamples = opts.minSamples ?? 5;
  const radiusKm = opts.radiusKm ?? 1;
  const costPerKm = opts.costPerKmCents ?? 0;
  const emptyKm = opts.emptyKmPerTrip ?? 6;
  const random = rng(opts.seed ?? 1);
  const waitFactor = opts.waitFactor ?? 1;
  const waited = opts.waitedMin ?? 0;

  const far = farLabels(history);
  const widen = opts.widenRadius ?? true;
  let first = buildPool(history, start, minSamples, radiusKm, far, widen);
  if (first.level === 'sem-dados') {
    return {
      runs: 0,
      p25: 0,
      p50: 0,
      p75: 0,
      km50: 0,
      net50: 0,
      pNextWithin10: 0,
      pNextWithin20: 0,
      nextTop: [],
      pWaitOver30: 0,
      firstWait50: 0,
      pReturn: null,
      evidence: { level: 'sem-dados', samples: 0, far: false },
    };
  }
  // Already waited: only the waits that last longer are possible, and the first wait is what is left of them.
  let spent = 0;
  if (waited > 0) {
    const keep = first.items.map((a, i) => (a.waitMin * waitFactor > waited ? i : -1)).filter((i) => i >= 0);
    if (keep.length >= MIN_WAITED_POOL) {
      let acc = 0;
      first = { ...first, items: keep.map((i) => first.items[i]), cumulative: keep.map((i) => (acc += first.cumulative[i] - (i > 0 ? first.cumulative[i - 1] : 0))) };
      spent = waited;
    }
  }
  const fallbackKm = typicalKm(history);

  const pools = new Map<string, Pool>();
  const poolFor = (s: Situation) => {
    const k = `${s.zone}|${s.zoneLabel}|${s.freguesia ?? ""}|${(s.freguesias ?? []).join(',')}|${s.minuteOfDay == null ? s.band : Math.floor(s.minuteOfDay / 60)}`;
    if (!pools.has(k)) pools.set(k, buildPool(history, s, minSamples, radiusKm, far, widen));
    return pools.get(k)!;
  };

  const totals: number[] = [];
  const kms: number[] = [];
  const nets: number[] = [];
  const firstWaits: number[] = [];
  let quickFirst = 0;
  let within20 = 0;
  const nextCounts = new Map<string, number>();
  let stuckFirst = 0;
  let returned = 0;
  for (let run = 0; run < runs; run++) {
    let t = upfront.minutes;
    let total = upfront.cents;
    let km = upfront.km ?? 0;
    let s = start;
    let firstStep = true;
    while (t < horizon) {
      const pool = firstStep ? first : poolFor(later(s, t - upfront.minutes));
      if (pool.items.length === 0) break;
      const a = pick(pool, random());
      const wait = a.waitMin * waitFactor - (firstStep ? spent : 0);
      if (firstStep) {
        if (wait <= 10) quickFirst++;
        if (wait <= 20) within20++;
        const nl = a.next.zoneLabel ?? '?';
        nextCounts.set(nl, (nextCounts.get(nl) ?? 0) + 1);
        if (wait > 30) stuckFirst++;
        if (opts.returnToLabel != null && a.next.zoneLabel === opts.returnToLabel) returned++;
        firstWaits.push(wait);
      }
      firstStep = false;
      t += wait;
      if (t >= horizon) break;
      km += a.returnKm ?? 0; // the long empty drive back that this past wait included
      const dur = Math.max(1, a.next.durationMin);
      // A trip that runs past the horizon counts in proportion to the time inside it.
      const share = Math.min(1, (horizon - t) / dur);
      total += a.next.earningsCents * share;
      km += emptyKm + (a.next.distanceKm ?? fallbackKm) * share;
      t += dur;
      // Later steps start from where that past trip ended: its area and parish (no exact point).
      s = { ...s, zone: a.next.zone ?? s.zone, zoneLabel: a.next.zoneLabel ?? s.zoneLabel, freguesia: a.next.freguesia ?? null, freguesias: undefined, lat: undefined, lng: undefined };
    }
    totals.push(Math.round(total));
    kms.push(km);
    nets.push(Math.round(total - km * costPerKm));
  }
  totals.sort((x, y) => x - y);
  kms.sort((x, y) => x - y);
  nets.sort((x, y) => x - y);
  firstWaits.sort((x, y) => x - y);
  return {
    runs,
    p25: percentile(totals, 0.25),
    p50: percentile(totals, 0.5),
    p75: percentile(totals, 0.75),
    km50: Math.round(percentile(kms, 0.5) * 10) / 10,
    net50: percentile(nets, 0.5),
    pNextWithin10: quickFirst / runs,
    pNextWithin20: within20 / runs,
    nextTop: [...nextCounts.entries()]
      .sort((x, y) => y[1] - x[1] || (x[0] < y[0] ? -1 : x[0] > y[0] ? 1 : 0))
      .slice(0, 3)
      .map(([zoneLabel, n]) => ({ zoneLabel, share: n / runs })),
    pWaitOver30: stuckFirst / runs,
    firstWait50: firstWaits.length ? percentile(firstWaits, 0.5) : 0,
    pReturn: opts.returnToLabel != null ? returned / runs : null,
    evidence: { level: first.level, samples: first.items.length, far: first.far },
  };
}

export type ZoneRank = { zoneLabel: string; samples: number; forecast: Forecast };

/**
 * "Where does it pay to be now?": each locality with at least `minZoneSamples` past drop-offs,
 * ranked by the typical net value of the next 2 hours starting free there, at this time.
 */
export function rankZones(
  history: AfterDropoff[],
  at: { band: TimeBand; day: DayType; season: Season; minuteOfDay?: number; weekday?: number; month?: number },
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
      forecast: forecast(
        history,
        { band: at.band, day: at.day, season: at.season, minuteOfDay: at.minuteOfDay, weekday: at.weekday, month: at.month, zone: '', zoneLabel },
        { cents: 0, minutes: 0 },
        opts,
      ),
    }))
    .sort((a, b) => b.forecast.net50 - a.forecast.net50 || (a.zoneLabel < b.zoneLabel ? -1 : a.zoneLabel > b.zoneLabel ? 1 : 0));
}

export type Advice = {
  light: 'verde' | 'amarelo' | 'vermelho' | 'sem-dados';
  accept: Forecast;
  decline: Forecast;
  /** The destination often leaves the driver waiting (more than 30 min in at least 1 of 4 cases). */
  stuckRisk: boolean;
  /** A far destination known from fewer than FEW_SAMPLES past drop-offs: the card warns and green drops to amber. */
  fewData: boolean;
  /** A far destination known from FEW_SAMPLES to THIN_SAMPLES drop-offs: green needs at least twice the usual margin (and 5 euros). */
  thinData: boolean;
  /** Neither the destination nor where the driver is has any history of its own (a region never worked): no advice. */
  noZone: boolean;
  /**
   * The destination has no history and is far (see FAR_TRIP_KM): accepting was counted as going there and coming
   * back empty (same km and time as the way there), then working as usual from where the driver is now.
   */
  roundTrip: boolean;
  /** In a round trip, the toll of the way back counted against the offer (cents), and whether it is an estimate. */
  returnTollCents: number;
  tollEstimated: boolean;
};

/** An offer of at least this many km (pickup + trip) to a place with no history is counted as a round trip. */
export const FAR_TRIP_KM = 40;

/** The least an offer must beat staying put by (or fall short by) to be green (or red), in cents: 1,50 €, or 10% of staying if more. */
export const MIN_MARGIN_CENTS = 150;

/** With "sem retorno" green needs this much more than staying put, in cents (otherwise the usual margin: 1,50 € or 10%). */
export const STUCK_GREEN_MARGIN_CENTS = 600;

/** Share of first waits over 30 minutes from which the destination is flagged as "no return". */
export const STUCK_THRESHOLD = 0.25;

export type Offer = {
  earningsCents: number;
  pickupMin: number;
  tripMin: number;
  /** The destination, with the clock at the moment the offer arrives (shifted to arrival here). */
  destination: Situation;
  /** Distance to the pickup and of the trip, when the offer shows them. */
  pickupKm?: number;
  tripKm?: number;
  /** The toll the offer shows (Bolt): taken as the toll of the empty way back when the trip is counted as there and back. */
  returnTollCents?: number;
};

/**
 * Estimate of the toll of the way back when the offer does not show one (Uber): the share of the trip km on
 * motorway times the average class-1 toll per km. Only used for trips counted as there and back.
 */
export const MOTORWAY_SHARE = 0.8;
export const TOLL_CENTS_PER_KM = 9;
export const estimateTollCents = (km: number): number => Math.round(km * MOTORWAY_SHARE * TOLL_CENTS_PER_KM);

/**
 * Compares taking the offer (earn it, then continue from its destination at arrival time) with
 * declining (continue from where the driver is now), over the same window: the trip plus
 * `horizonMin` (default 60) minutes after arriving. The comparison uses
 * net values (earnings minus the cost of the km driven). It also reports how likely the driver
 * is to get stuck at the destination and to be brought back to where they are now.
 */
export function adviseOffer(history: AfterDropoff[], offer: Offer, current: Situation, opts: SimOptions = {}): Advice {
  const upfrontKm = (offer.pickupKm ?? 0) + (offer.tripKm ?? 0);
  const minutes = offer.pickupMin + offer.tripMin;
  const arrival = later(offer.destination, minutes);
  // Same window for both: the offered trip plus an hour after arriving (default), or that long staying here.
  const horizonMin = minutes + (opts.horizonMin ?? 60);
  let accept = forecast(history, arrival, { cents: offer.earningsCents, minutes, km: upfrontKm }, { ...opts, horizonMin, returnToLabel: current.zoneLabel, radiusKm: opts.acceptRadiusKm ?? opts.radiusKm, widenRadius: opts.acceptRadiusKm == null, waitedMin: 0 });
  let decline = forecast(history, current, { cents: 0, minutes: 0 }, { ...opts, horizonMin });
  let noZone = false;
  let roundTrip = false;
  let returnTollCents = 0;
  let tollEstimated = false;
  if (accept.evidence.level === 'geral') {
    // The destination has nothing of its own, so the estimate would be the average of the whole history, which is
    // not what happens there. If where the driver is has nothing either, there is no basis at all.
    if (decline.evidence.level === 'geral') noZone = true;
    else if (upfrontKm >= FAR_TRIP_KM) {
      // Far and unknown: assume the way back is empty (same km and time), then work as usual from here, over the same window for both.
      roundTrip = true;
      tollEstimated = offer.returnTollCents == null;
      returnTollCents = offer.returnTollCents ?? estimateTollCents(offer.tripKm ?? 0);
      const horizonBack = minutes + offer.tripMin + (opts.horizonMin ?? 60);
      accept = forecast(history, later(current, minutes + offer.tripMin), { cents: offer.earningsCents - returnTollCents, minutes: minutes + offer.tripMin, km: upfrontKm + (offer.tripKm ?? 0) }, { ...opts, horizonMin: horizonBack, returnToLabel: current.zoneLabel, waitedMin: 0 });
      decline = forecast(history, current, { cents: 0, minutes: 0 }, { ...opts, horizonMin: horizonBack });
    }
  }
  const stuckRisk = accept.evidence.level !== 'sem-dados' && accept.pWaitOver30 >= STUCK_THRESHOLD;
  if (noZone || accept.evidence.level === 'sem-dados' || decline.evidence.level === 'sem-dados') {
    return { light: 'sem-dados', accept, decline, stuckRisk: noZone ? false : stuckRisk, fewData: false, thinData: false, noZone, roundTrip: false, returnTollCents: 0, tollEstimated: false };
  }
  const gain = accept.net50 - decline.net50;
  // Green when the typical outcome is clearly better; red when clearly worse.
  const margin = Math.max(MIN_MARGIN_CENTS, decline.net50 * 0.1);
  const fewData = accept.evidence.far && accept.evidence.samples < FEW_SAMPLES;
  // A destination where the driver is often left waiting ("sem retorno") needs a much bigger advantage to be green.
  const thinData = !fewData && accept.evidence.far && accept.evidence.samples < THIN_SAMPLES;
  let greenMargin = stuckRisk ? Math.max(STUCK_GREEN_MARGIN_CENTS, margin) : margin;
  if (thinData) greenMargin = Math.max(greenMargin, THIN_GREEN_MARGIN_CENTS, margin * 2);
  const raw = gain >= greenMargin ? 'verde' : gain <= -margin ? 'vermelho' : 'amarelo';
  const light = fewData && raw === 'verde' ? 'amarelo' : raw;
  return { light, accept, decline, stuckRisk, fewData, thinData, noZone: false, roundTrip, returnTollCents, tollEstimated };
}
