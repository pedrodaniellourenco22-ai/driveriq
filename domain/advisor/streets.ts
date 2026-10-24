// Finds where a street is when the offer shows its name but no full postal code ("Rua Correia Teles 36,
// Lisboa"). It looks the street up in what the driver's own history and the postal-code lists
// (GeoAPI.pt: the streets of each CP7 seen in the trips) already say, and answers only when that is
// safe: a postal code when the street has just one, the parish when all its postal codes lie in the
// same parish, and nothing when they do not (the advisor then keeps using the municipality).
// Pure functions: no network. The Kotlin copy (Streets.kt) must give exactly the same answers.

import type { PostalPlace } from './places';
import { distanceKm } from './places';

const CP7 = /\b(\d{4}-\d{3})\b/;
const COUNTRY = /^(PT|PRT|Portugal)$/i;

const ABBREVIATIONS: Record<string, string> = {
  r: 'rua', av: 'avenida', avd: 'avenida', tv: 'travessa', trav: 'travessa', pc: 'praca', pca: 'praca', pr: 'praca',
  lg: 'largo', est: 'estrada', estr: 'estrada', al: 'alameda', cc: 'calcada', calc: 'calcada', bc: 'beco',
  urb: 'urbanizacao', qta: 'quinta', dr: 'doutor', dra: 'doutora', eng: 'engenheiro', prof: 'professor',
  gen: 'general', cap: 'capitao', cmdt: 'comandante', alm: 'almirante', mal: 'marechal', cel: 'coronel',
  ten: 'tenente', pe: 'padre', sto: 'santo', sta: 'santa', sr: 'senhor', sra: 'senhora', s: 'sao', nsra: 'nossa senhora',
  vc: 'visconde', cde: 'conde', dom: 'dom', d: 'dom', ex: 'ex', cmte: 'comandante', maj: 'major', tte: 'tenente',
  // as Bolt writes them
  pct: 'praceta', az: 'azinhaga', br: 'bairro', imp: 'impasse', ccnh: 'caminho', cpo: 'campo', pto: 'patio',
};
const STOPWORDS = new Set(['de', 'da', 'do', 'das', 'dos', 'e', 'a', 'o', 'as', 'os']);
const NOISE = new Set(['n', 'no', 'lote', 'lt', 'bloco', 'bl', 'lj', 'loja', 'piso', 'andar', 'esq', 'dto', 'rc', 'fraccao', 'fr', 'ap', 'apt']);

const strip = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** The words that identify a street, in a fixed form: "R. Dr. Júlio de Matos 12" → "rua doutor julio matos". */
export function normalizeStreet(raw: string): string {
  const words = strip(raw).replace(/\bq\.\s?ta\b/g, 'qta').replace(/[^a-z0-9]+/g, ' ').trim().split(' ').filter(Boolean);
  const out: string[] = [];
  for (const w of words) {
    if (/^\d+$/.test(w)) continue; // house numbers and the like
    if (NOISE.has(w) || STOPWORDS.has(w)) continue;
    out.push(ABBREVIATIONS[w] ?? w);
  }
  return out.join(' ');
}

export function normalizeConcelho(raw: string | null | undefined): string {
  return strip(raw ?? '').replace(/[^a-z0-9]+/g, ' ').trim();
}

/** The street part of an address: its first part, if it is not a postal code or a country, with its number. */
export function parseStreet(address: string | null | undefined): { street: string; number: number | null } | null {
  if (!address) return null;
  const first = address.split(',').map((p) => p.trim()).find((p) => p && !COUNTRY.test(p));
  if (!first || CP7.test(first) || /^\d{4}\b/.test(first)) return null;
  // The door number ("36", "36A") is cut off before the name is put in its fixed form.
  const num = /\b(\d{1,4})\s*[A-Za-z]?\s*$/.exec(first);
  const street = normalizeStreet(num ? first.slice(0, num.index) : first);
  // At least two words and a few letters: "lisbon" or "n10" say nothing about where we are.
  if (street.split(' ').length < 2 || street.length < 8) return null;
  return { street, number: num ? Number(num[1]) : null };
}

export type StreetPlace = {
  freguesia: string;
  lat: number;
  lng: number;
  /** How many sightings back it up (history trips and postal-code lists). */
  support: number;
};

/** Farthest two postal codes of one street may be apart for their mean point to stand for it. */
export const MAX_SPREAD_KM = 0.6;
/** Sightings needed when the street has a single postal code; and when it has several (plain streets only). */
export const MIN_SUPPORT_CP7 = 4;
export const MIN_SUPPORT_SEVERAL = 6;
const PLAIN_STREET = new Set(['rua', 'travessa', 'beco']);

type Evidence = { history: number; list: boolean };

export class StreetIndex {
  private byKey = new Map<string, Map<string, Evidence>>();
  private places = new Map<string, PostalPlace>();

  constructor(places: PostalPlace[]) {
    for (const p of places) this.places.set(p.cp7, p);
  }

  private key(street: string, concelho: string | null | undefined) {
    return `${street}|${normalizeConcelho(concelho)}`;
  }

  private entry(street: string, concelho: string | null | undefined, cp7: string): Evidence {
    const k = this.key(street, concelho);
    let m = this.byKey.get(k);
    if (!m) this.byKey.set(k, (m = new Map()));
    let e = m.get(cp7);
    if (!e) m.set(cp7, (e = { history: 0, list: false }));
    return e;
  }

  /** A past address of the driver with a full postal code (counts once per trip end). */
  addHistory(address: string | null | undefined): void {
    const cp = address ? CP7.exec(address)?.[1] : null;
    const place = cp ? this.places.get(cp) : null;
    const st = parseStreet(address);
    if (!cp || !place || !st) return;
    this.entry(st.street, place.concelho, cp).history += 1;
  }

  /** A street name from the list of a postal code (GeoAPI.pt), e.g. "PASSEIO DO LEVANTE". */
  addListed(cp7: string, street: string): void {
    const place = this.places.get(cp7);
    const norm = normalizeStreet(street);
    if (!place || norm.split(' ').length < 2 || norm.length < 8) return;
    this.entry(norm, place.concelho, cp7).list = true;
  }

  /**
   * Where the street of [address] is, given the municipality it is in. Null when it is not safe to say.
   * Safe means, from the backtest on the driver's own history (see scripts/streets-backtest.ts):
   *  - the street has one postal code and at least [MIN_SUPPORT_CP7] sightings: its parish and point; or
   *  - it has several postal codes, all in one parish and close together, at least [MIN_SUPPORT_SEVERAL]
   *    sightings, and it is a plain street (rua, travessa, beco — not an avenue or road, which run on).
   * Anything else (unknown street, several parishes, long roads) stays at municipality level.
   * The postal code itself is never given: even then it is right only two times in three.
   */
  resolve(
    address: string | null | undefined,
    concelho: string | null | undefined,
    /** For testing only: pretend this very address (and, if asked, its postal code) was never seen. */
    leaveOut?: { cp7: string; dropCp7: boolean },
  ): StreetPlace | null {
    const st = parseStreet(address);
    if (!st) return null;
    return this.resolveKey(this.key(st.street, concelho), st.street, leaveOut);
  }

  private resolveKey(key: string, street: string, leaveOut?: { cp7: string; dropCp7: boolean }): StreetPlace | null {
    const found = this.byKey.get(key);
    if (!found || found.size === 0) return null;
    const rows = [...found.entries()]
      .filter(([cp7]) => !(leaveOut && leaveOut.dropCp7 && leaveOut.cp7 === cp7))
      .map(([cp7, e]) => ({ cp7, place: this.places.get(cp7)!, support: e.history - (leaveOut?.cp7 === cp7 ? 1 : 0) + (e.list ? 1 : 0) }))
      .filter((r) => r.support > 0);
    if (rows.length === 0) return null;
    if (rows.some((r) => !r.place || !r.place.freguesia)) return null;
    if (new Set(rows.map((r) => r.place.freguesia)).size > 1) return null; // the street runs through several parishes
    const freguesia = rows[0].place.freguesia as string;
    const support = rows.reduce((a, r) => a + r.support, 0);
    if (rows.length === 1) {
      if (support < MIN_SUPPORT_CP7) return null;
      return { freguesia, lat: rows[0].place.lat, lng: rows[0].place.lng, support };
    }
    if (support < MIN_SUPPORT_SEVERAL || !PLAIN_STREET.has(street.split(' ')[0])) return null;
    let spread = 0;
    for (let i = 0; i < rows.length; i++) for (let j = i + 1; j < rows.length; j++) spread = Math.max(spread, distanceKm(rows[i].place, rows[j].place));
    if (spread > MAX_SPREAD_KM) return null;
    return { freguesia, lat: rows.reduce((a, r) => a + r.place.lat, 0) / rows.length, lng: rows.reduce((a, r) => a + r.place.lng, 0) / rows.length, support };
  }

  /** Every street that can be placed safely, as [key, parish, lat, lng]: what the phone looks offers up in. */
  table(): [string, string, number, number][] {
    const out: [string, string, number, number][] = [];
    for (const key of [...this.byKey.keys()].sort()) {
      const r = this.resolveKey(key, key.split('|')[0]);
      if (r) out.push([key, r.freguesia, Math.round(r.lat * 1e5) / 1e5, Math.round(r.lng * 1e5) / 1e5]);
    }
    return out;
  }
}

/** The key under which the phone's table stores a street: its words and its municipality. */
export function streetKey(address: string | null | undefined, concelho: string | null | undefined): string | null {
  const st = parseStreet(address);
  return st ? `${st.street}|${normalizeConcelho(concelho)}` : null;
}
