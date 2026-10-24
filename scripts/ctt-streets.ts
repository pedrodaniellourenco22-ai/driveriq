// Streets from the CTT list of postal codes (public domain, centraldedados/codigos_postais), downloaded once to
// ../data/ctt-ruas. The list says, for each street (and each stretch of door numbers), its postal code; with the point of
// every postal code (GeoAPI.pt, by postal code only) it says where the street is. entries() turns that into what the phone
// keeps (see domain/advisor/streettable.ts): the street in one parish, or in several, and the stretches by door number.

import { readFileSync } from 'node:fs';
import { distanceKm, type Point, type PostalPlace } from '@/domain/advisor/places';
import { normalizeConcelho, normalizeStreet } from '@/domain/advisor/streets';
import { MAX_POINT_SPREAD_KM, MAX_SET, type Stretch, type StreetEntry } from '@/domain/advisor/streettable';

export type Segment = { cp7: string; parity: 'P' | 'I' | 'A' | null; from: number; to: number };

export type EntryOptions = {
  /** Share of the street's postal codes that must have coordinates for its mean point to be given (otherwise only the parish). */
  pointShare?: number;
  /** Most stretches kept per street. */
  maxStretches?: number;
};

const TITLES = new Set([
  'doutor', 'doutora', 'engenheiro', 'professor', 'general', 'capitao', 'comandante', 'almirante', 'marechal', 'coronel', 'tenente',
  'padre', 'santo', 'santa', 'senhor', 'senhora', 'visconde', 'conde', 'dom', 'dona', 'major', 'sargento', 'cabo', 'comendador',
  'desembargador', 'juiz', 'mestre', 'infante', 'rei', 'rainha', 'principe', 'frei', 'madre', 'arquiteto', 'arquitecto',
  'poeta', 'escritor', 'pintor', 'bispo', 'cardeal', 'dr', 'eng', 'prof',
]);

/** The same street without its title words ("rua doutor julio matos" → "rua julio matos"). */
export function withoutTitles(street: string): string {
  const w = street.split(' ');
  return [w[0], ...w.slice(1).filter((x) => !TITLES.has(x))].join(' ');
}

const num = (s: string) => Number((/\d+/.exec(s) ?? ['0'])[0]);

/** "Impares de 3 a 15", "Pares de 18 a 24B", "Portas de 2 a 8" → parity and range; anything else (lots) → null. */
function parseStretch(t: string): { parity: 'P' | 'I' | 'A'; from: number; to: number } | null {
  const m = /^(Pares|Impares|Ímpares|Portas) de (\S+) a (\S+)$/i.exec(t.trim());
  if (!m) return null;
  return { parity: /^pares/i.test(m[1]) ? 'P' : /^[ií]mpares/i.test(m[1]) ? 'I' : 'A', from: num(m[2]), to: num(m[3]) };
}

const r5 = (v: number) => Math.round(v * 1e5) / 1e5;

type MaybePoint = { lat: number | null; lng: number | null };

/** How far apart the farthest two of these postal codes are. */
export function spreadOf(ps: Point[]): number {
  let s = 0;
  for (let a = 0; a < ps.length; a++) for (let b = a + 1; b < ps.length; b++) s = Math.max(s, distanceKm(ps[a], ps[b]));
  return s;
}

/** The mean point of the points (postal codes, sightings) of one street, when they lie close together (else no point). */
export function meanPoint(ps: Point[]): MaybePoint {
  return spreadOf(ps) <= MAX_POINT_SPREAD_KM
    ? { lat: r5(ps.reduce((x, p) => x + p.lat, 0) / ps.length), lng: r5(ps.reduce((x, p) => x + p.lng, 0) / ps.length) }
    : { lat: null, lng: null };
}

export class CttStreets {
  /** key (street words + municipality) → segments, for the full name and for the name without titles. */
  private full = new Map<string, Segment[]>();
  private plain = new Map<string, Segment[]>();
  rows = 0;

  constructor(dir: string) {
    const conc = new Map<string, string>();
    for (const l of readFileSync(`${dir}/concelhos.csv`, 'utf8').split('\n').slice(1)) {
      const [d, c, ...n] = l.trim().split(',');
      if (d && c) conc.set(`${d}-${c}`, n.join(','));
    }
    const lines = readFileSync(`${dir}/codigos_postais.csv`, 'utf8').split('\n');
    for (const l of lines.slice(1)) {
      if (!l) continue;
      // The file has no quoted fields with commas in the columns used here.
      const c = l.split(',');
      if (!c[4] || c[14] === '' || c[15] === '') continue; // not a street row
      const concelho = conc.get(`${c[0]}-${c[1]}`);
      if (!concelho) continue;
      const name = normalizeStreet([c[5], c[6], c[7], c[8], c[9]].filter(Boolean).join(' '));
      if (name.split(' ').length < 2) continue;
      const st = c[11] ? parseStretch(c[11]) : null;
      const seg: Segment = { cp7: `${c[14]}-${c[15]}`, parity: st?.parity ?? null, from: st?.from ?? 0, to: st?.to ?? 0 };
      const ck = normalizeConcelho(concelho);
      for (const [map, street] of [[this.full, name], [this.plain, withoutTitles(name)]] as const) {
        const k = `${street}|${ck}`;
        const a = map.get(k);
        if (a) a.push(seg);
        else map.set(k, [seg]);
      }
      this.rows++;
    }
  }

  /** The stretches of a street (full name or without titles) in a municipality. */
  segmentsOf(street: string, concelho: string | null | undefined): Segment[] {
    const ck = normalizeConcelho(concelho);
    return [...(this.full.get(`${street}|${ck}`) ?? []), ...(this.plain.get(`${withoutTitles(street)}|${ck}`) ?? [])];
  }

  /**
   * What the phone keeps for every street of the given municipalities, from the postal codes that have coordinates and a parish
   * ([known]): the street in ONE parish (with the mean point of its postal codes when they lie close together and enough of them
   * are known, else only the parish), or in SEVERAL parishes (up to MAX_SET; a set, each with its own mean point), and its stretches
   * by door number (kept only where they can tell something the whole street cannot).
   */
  entries(known: Map<string, PostalPlace>, concelhos?: Set<string>, opts: EntryOptions = {}): Map<string, StreetEntry> {
    const pointShare = opts.pointShare ?? 0.5;
    const maxStretches = opts.maxStretches ?? 60;
    const out = new Map<string, StreetEntry>();
    const keys = new Set([...this.full.keys(), ...this.plain.keys()]);
    for (const key of keys) {
      if (concelhos && !concelhos.has(key.split('|')[1])) continue;
      const segs = [...(this.full.get(key) ?? []), ...(this.plain.get(key) ?? [])];
      const cp7s = [...new Set(segs.map((x) => x.cp7))];
      const placed = cp7s.map((c) => known.get(c)).filter((p): p is PostalPlace => !!p && !!p.freguesia);
      if (placed.length === 0) continue;
      const byParish = new Map<string, PostalPlace[]>();
      for (const p of placed) byParish.set(p.freguesia as string, [...(byParish.get(p.freguesia as string) ?? []), p]);

      const entry: StreetEntry = {};
      if (byParish.size === 1) {
        const [parish, ps] = [...byParish.entries()][0];
        const point: MaybePoint = placed.length / cp7s.length >= pointShare ? meanPoint(ps) : { lat: null, lng: null };
        entry.whole = { parish, ...point };
      } else if (byParish.size <= MAX_SET) {
        entry.set = [...byParish.entries()].map(([parish, ps]) => ({ parish, ...meanPoint(ps) }));
      }
      // Stretches only help where the whole street cannot give a point: several parishes, or one parish with no single point.
      if (!entry.whole || entry.whole.lat == null) {
        const stretches: Stretch[] = [];
        const seen = new Set<string>();
        for (const sg of segs) {
          const p = known.get(sg.cp7);
          if (sg.parity == null || !p || !p.freguesia) continue;
          const k = sg.cp7 + sg.parity + sg.from + '-' + sg.to;
          if (seen.has(k)) continue;
          seen.add(k);
          stretches.push({ parity: sg.parity, from: sg.from, to: sg.to, parish: p.freguesia, lat: r5(p.lat), lng: r5(p.lng) });
        }
        if (stretches.length > 0 && stretches.length <= maxStretches) entry.stretches = stretches;
      }
      if (entry.whole || entry.set || entry.stretches) out.set(key, entry);
    }
    return out;
  }
}
