// Street → postal code from the CTT list of postal codes (public domain, centraldedados/codigos_postais),
// downloaded once to ../data/ctt-ruas. The list says, for each street (and each stretch of door numbers),
// its postal code, so a street name plus house number gives the postal code, with no network at all.
// Used by streets-ctt-backtest.ts and the model export.

import { readFileSync } from 'node:fs';
import { distanceKm, type PostalPlace } from '@/domain/advisor/places';
import { MAX_SPREAD_KM, normalizeConcelho, normalizeStreet } from '@/domain/advisor/streets';

/** A street the list lets us place for sure: all its postal codes are known, in one parish, and close together. */
/** [lat]/[lng] are null when the postal codes of the street lie far apart (only the parish is certain). */
export type CttHit = { freguesia: string; lat: number | null; lng: number | null; cp7s: string[] };

export type TableOptions = {
  /** Share of the street's postal codes that must have coordinates (1 = all). */
  minKnownShare?: number;
  /** A street in one parish whose postal codes lie far apart is kept with the parish only. */
  parishOnlyWhenSpread?: boolean;
};

/** A stretch of a street by door numbers ("Impares de 3 a 15") with where it is. */
export type NumberedStretch = { parity: 'P' | 'I' | 'A'; from: number; to: number; lat: number; lng: number; freguesia: string };

export type Segment = { cp7: string; parity: 'P' | 'I' | 'A' | null; from: number; to: number };

const TITLES = new Set([
  'doutor', 'doutora', 'engenheiro', 'professor', 'general', 'capitao', 'comandante', 'almirante', 'marechal', 'coronel', 'tenente',
  'padre', 'santo', 'santa', 'senhor', 'senhora', 'visconde', 'conde', 'dom', 'dona', 'major', 'sargento', 'cabo', 'comendador',
  'desembargador', 'juiz', 'mestre', 'infante', 'rei', 'rainha', 'principe', 'principe', 'frei', 'madre', 'arquiteto', 'arquitecto',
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

  /**
   * The postal code of a street and house number in a municipality, or null when it is not unique:
   * the street has one postal code; or its stretches put this number in exactly one.
   */
  cp7(street: string, number: number | null, concelho: string | null | undefined): string | null {
    const ck = normalizeConcelho(concelho);
    for (const [map, s] of [[this.full, street], [this.plain, withoutTitles(street)]] as const) {
      const segs = map.get(`${s}|${ck}`);
      if (!segs) continue;
      const all = new Set(segs.map((x) => x.cp7));
      if (all.size === 1) return [...all][0];
      if (number == null) return null;
      const hit = new Set(
        segs
          .filter((x) => x.parity != null && number >= x.from && number <= x.to && (x.parity === 'A' || (x.parity === 'P') === (number % 2 === 0)))
          .map((x) => x.cp7),
      );
      return hit.size === 1 ? [...hit][0] : null;
    }
    return null;
  }

  /**
   * The streets that can be placed for sure given the postal codes whose parish and point are known: every
   * postal code the street has (under its full name or without titles) is known, all in one parish and
   * within [MAX_SPREAD_KM] of each other. Streets with a postal code we know nothing about, or running
   * through several parishes, are left out.
   */
  table(known: Map<string, PostalPlace>, concelhos?: Set<string>, opts: TableOptions = {}): Map<string, CttHit> {
    const minShare = opts.minKnownShare ?? 1;
    const out = new Map<string, CttHit>();
    const keys = new Set([...this.full.keys(), ...this.plain.keys()]);
    for (const key of keys) {
      if (concelhos && !concelhos.has(key.split('|')[1])) continue;
      const cp7s = [...new Set([...(this.full.get(key) ?? []), ...(this.plain.get(key) ?? [])].map((x) => x.cp7))];
      const ps = cp7s.map((c) => known.get(c)).filter((p): p is PostalPlace => !!p && !!p.freguesia);
      if (ps.length === 0 || ps.length / cp7s.length < minShare) continue;
      if (new Set(ps.map((p) => p.freguesia)).size > 1) continue;
      let spread = 0;
      for (let a = 0; a < ps.length; a++) for (let b = a + 1; b < ps.length; b++) spread = Math.max(spread, distanceKm(ps[a], ps[b]));
      const far = spread > MAX_SPREAD_KM;
      if (far && !opts.parishOnlyWhenSpread) continue;
      out.set(key, {
        freguesia: ps[0].freguesia as string,
        lat: far ? null : ps.reduce((x, p) => x + p.lat, 0) / ps.length,
        lng: far ? null : ps.reduce((x, p) => x + p.lng, 0) / ps.length,
        cp7s,
      });
    }
    return out;
  }
  /**
   * What the phone needs: [whole] the streets that can be placed as a whole (as table()), and [byNumber] for the rest
   * (several parishes, or postal codes far apart) the stretches by door number, each with its point. A street
   * qualifies for [byNumber] only if every one of its postal codes is a stretch with door numbers and is placed.
   */
  tables(known: Map<string, PostalPlace>, concelhos?: Set<string>, opts: TableOptions = {}): { whole: Map<string, CttHit>; byNumber: Map<string, NumberedStretch[]> } {
    const whole = this.table(known, concelhos, opts);
    const byNumber = new Map<string, NumberedStretch[]>();
    const keys = new Set([...this.full.keys(), ...this.plain.keys()]);
    for (const key of keys) {
      if (whole.has(key) || (concelhos && !concelhos.has(key.split('|')[1]))) continue;
      const segs = [...(this.full.get(key) ?? []), ...(this.plain.get(key) ?? [])];
      const out: NumberedStretch[] = [];
      let ok = segs.length > 0;
      const seen = new Set<string>();
      for (const sg of segs) {
        const p = known.get(sg.cp7);
        if (sg.parity == null || !p || !p.freguesia) { ok = false; break; }
        const k = sg.cp7 + sg.parity + sg.from + '-' + sg.to;
        if (seen.has(k)) continue;
        seen.add(k);
        out.push({ parity: sg.parity, from: sg.from, to: sg.to, lat: Math.round(p.lat * 1e5) / 1e5, lng: Math.round(p.lng * 1e5) / 1e5, freguesia: p.freguesia });
      }
      if (ok && out.length > 0) byNumber.set(key, out);
    }
    return { whole, byNumber };
  }

  /** The stretches of a street (full name or without titles) in a municipality, to look at why it cannot be placed. */
  segmentsOf(street: string, concelho: string | null | undefined): Segment[] {
    const ck = normalizeConcelho(concelho);
    return [...(this.full.get(`${street}|${ck}`) ?? []), ...(this.plain.get(`${withoutTitles(street)}|${ck}`) ?? [])];
  }

  /** Every postal code the street has (for the parish check when no number is known). */
  allCp7(street: string, concelho: string | null | undefined): string[] {
    const ck = normalizeConcelho(concelho);
    for (const [map, s] of [[this.full, street], [this.plain, withoutTitles(street)]] as const) {
      const segs = map.get(`${s}|${ck}`);
      if (segs) return [...new Set(segs.map((x) => x.cp7))];
    }
    return [];
  }
}
