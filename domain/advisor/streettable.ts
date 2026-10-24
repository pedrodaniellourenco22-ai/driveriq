// Where a street is, as the phone keeps it. A street name (with its municipality) maps to one entry:
//  - whole: all its postal codes are in ONE parish, with a point (their mean) or only the parish when they lie far apart;
//  - set: it exists in SEVERAL parishes (up to 6), each with the mean point of its postal codes: the true place is one of them;
//  - stretches: by door number ("Impares de 3 a 15"), each with the point of its postal code.
// A set is not a failure but an honest answer: the advisor then looks at what happened after past drop-offs in ANY of those
// parishes. The offer's own numbers can narrow it: the door number picks a stretch, and the trip length rules out parishes that
// are farther from the pickup than the trip itself (the road is never shorter than the straight line).
// The Kotlin copy (StreetTable.kt) must give exactly the same answers (street-golden.json is checked on both sides).

import { distanceKm } from './places';

export type Cand = { parish: string; lat: number | null; lng: number | null };
export type Stretch = { parity: 'P' | 'I' | 'A'; from: number; to: number; parish: string; lat: number; lng: number };
export type StreetEntry = { whole?: Cand; set?: Cand[]; stretches?: Stretch[] };

/** How an answer was reached: "numero" (door number in a stretch), "rua" (a street in one parish, with a point), "freguesia" (one parish, no point), "candidatas" (several parishes). */
export type How = 'numero' | 'rua' | 'freguesia' | 'candidatas';
export type Resolved = { how: How; candidates: Cand[] };

/** Farthest two postal codes may lie apart for their mean point to stand for the street (km). */
export const MAX_POINT_SPREAD_KM = 0.6;
/** Most parishes a set may have (more says too little). */
export const MAX_SET = 6;
/** Slack on the physical bound, in km: the point of a parish is the mean of its postal codes, not the destination itself. */
export const TRIP_SLACK_KM = 0.6;

const c5 = (v: number | null) => (v == null ? '' : String(Math.round(v * 1e5) / 1e5));
const cand = (c: Cand, idx: (n: string) => number) => `${idx(c.parish)}:${c5(c.lat)}:${c5(c.lng)}`;

/** The compact text of an entry; [idx] maps a parish name to its number in the dictionary. */
export function encodeEntry(e: StreetEntry, idx: (parish: string) => number): string {
  const parts: string[] = [];
  if (e.whole) parts.push('W,' + cand(e.whole, idx));
  if (e.set && e.set.length > 0) parts.push('S,' + e.set.map((c) => cand(c, idx)).join(';'));
  if (e.stretches && e.stretches.length > 0) parts.push('N,' + e.stretches.map((s) => `${s.parity}:${s.from}:${s.to}:${idx(s.parish)}:${c5(s.lat)}:${c5(s.lng)}`).join(';'));
  return parts.join('#');
}

const num = (s: string) => (s === '' ? null : Number(s));

export function decodeEntry(text: string, parishes: string[]): StreetEntry {
  const e: StreetEntry = {};
  const one = (s: string): Cand => {
    const [p, lat, lng] = s.split(':');
    return { parish: parishes[Number(p)], lat: num(lat), lng: num(lng) };
  };
  for (const part of text.split('#')) {
    const kind = part[0];
    const body = part.slice(2);
    if (kind === 'W') e.whole = one(body);
    else if (kind === 'S') e.set = body.split(';').map(one);
    else if (kind === 'N') {
      e.stretches = body.split(';').map((x) => {
        const [parity, from, to, p, lat, lng] = x.split(':');
        return { parity: parity as Stretch['parity'], from: Number(from), to: Number(to), parish: parishes[Number(p)], lat: Number(lat), lng: Number(lng) };
      });
    }
  }
  return e;
}

/** What the street says about where an address is, given its door number (null when it has none). */
export function resolveEntry(e: StreetEntry, number: number | null): Resolved | null {
  if (number != null && e.stretches) {
    const hits = e.stretches.filter((s) => number >= s.from && number <= s.to && (s.parity === 'A' || (s.parity === 'P') === (number % 2 === 0)));
    if (hits.length > 0) {
      const byParish = new Map<string, Stretch[]>();
      for (const h of hits) byParish.set(h.parish, [...(byParish.get(h.parish) ?? []), h]);
      const cands: Cand[] = [];
      for (const [parish, hs] of byParish) {
        let spread = 0;
        for (let i = 0; i < hs.length; i++) for (let j = i + 1; j < hs.length; j++) spread = Math.max(spread, distanceKm(hs[i], hs[j]));
        const close = spread <= MAX_POINT_SPREAD_KM;
        cands.push({ parish, lat: close ? hs.reduce((a, h) => a + h.lat, 0) / hs.length : null, lng: close ? hs.reduce((a, h) => a + h.lng, 0) / hs.length : null });
      }
      return { how: cands.length === 1 ? 'numero' : 'candidatas', candidates: cands.slice(0, MAX_SET) };
    }
  }
  if (e.whole) return { how: e.whole.lat != null ? 'rua' : 'freguesia', candidates: [e.whole] };
  if (e.set && e.set.length > 0) return { how: 'candidatas', candidates: e.set };
  return null;
}

/**
 * Rules out the parishes that are farther from [from] (where the driver picks up) than the trip is long: the road is never
 * shorter than the straight line. Parishes with no point are kept. If everything would be ruled out, nothing is.
 */
export function filterByTrip(cands: Cand[], from: { lat: number; lng: number } | null, tripKm: number | null): Cand[] {
  if (cands.length < 2 || !from || tripKm == null) return cands;
  const kept = cands.filter((c) => c.lat == null || c.lng == null || distanceKm(from, { lat: c.lat, lng: c.lng }) <= tripKm + TRIP_SLACK_KM);
  return kept.length > 0 ? kept : cands;
}
