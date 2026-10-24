// What the phone knows about streets and postal codes, built from the CTT list (street → postal codes by door number) and the
// coordinates of every postal code (GeoAPI.pt, by postal code only; the parish of each point is worked out locally).
//   buildStreetsModel(dir)  → the compact tables the model carries (places of every postal code, street entries)
//   npx tsx scripts/ctt-table.ts [../data]  → prints how it does on the driver's history: every past address with a postal code
//                                              is looked up as if it had none and compared with where it really was.
import { readFileSync } from 'node:fs';
import { distanceKm, type PostalPlace } from '@/domain/advisor/places';
import { normalizeConcelho, parseStreet, streetKey } from '@/domain/advisor/streets';
import { encodeEntry, filterByTrip, MAX_SET, resolveEntry, type Resolved, type StreetEntry } from '@/domain/advisor/streettable';
import { zoneFromAddress } from '@/domain/advisor/zones';
import { CttStreets, meanPoint } from './ctt-streets';

type Text = string | string[] | null | undefined;
type Geo = { ok: boolean; lat?: number; lng?: number; freguesia?: Text; concelho?: Text };
const text = (v: Text): string | null => (Array.isArray(v) ? v.join(' / ') : (v ?? null));

/** Municipalities whose streets the model carries (where the driver works). */
export const TARGET_CONCELHOS = new Set(['lisboa', 'oeiras', 'amadora', 'odivelas', 'loures', 'cascais', 'sintra', 'almada', 'seixal']);

export function loadPlaces(dir: string): Map<string, PostalPlace> {
  const out = new Map<string, PostalPlace>();
  for (const file of ['geo-cp7.json', 'geo-cp7-ctt.json']) {
    let geo: Record<string, Geo>;
    try {
      geo = JSON.parse(readFileSync(`${dir}/${file}`, 'utf8'));
    } catch {
      continue;
    }
    for (const [cp7, e] of Object.entries(geo)) {
      if (e.ok && e.lat != null && e.lng != null) out.set(cp7, { cp7, lat: e.lat, lng: e.lng, freguesia: text(e.freguesia), concelho: text(e.concelho) });
    }
  }
  return out;
}

/** Where an address is, from its street entry (and door number): null when the street is unknown. */
export function lookup(entries: Map<string, StreetEntry>, address: string, concelho: string | null | undefined): Resolved | null {
  const key = streetKey(address, concelho);
  const e = key ? entries.get(key) : null;
  return e ? resolveEntry(e, parseStreet(address)?.number ?? null) : null;
}

const r5 = (v: number) => Math.round(v * 1e5) / 1e5;
const CP7 = /\b(\d{4}-\d{3})\b/;

/** Sightings a street needs, in the driver's own history or in the geocoder's answers, to be kept when the CTT list does not have it. */
export const MIN_HISTORY_SIGHTINGS = 2;

/** One sighting of a street (or a place: a hospital, a station): it was at this point, in this parish. */
export type Sighting = { key: string; parish: string; lat: number; lng: number };

/**
 * Street entries from sightings: one parish gives the street whole (with the mean point of the sightings when they lie close together),
 * several (up to MAX_SET) a set. Kept only when seen at least [minSupport] times. Used only where the CTT list has no entry.
 */
export function entriesFromSightings(sightings: Sighting[], minSupport = MIN_HISTORY_SIGHTINGS): Map<string, StreetEntry> {
  const byKey = new Map<string, Map<string, Sighting[]>>();
  for (const s of sightings) {
    const parishes = byKey.get(s.key) ?? new Map<string, Sighting[]>();
    parishes.set(s.parish, [...(parishes.get(s.parish) ?? []), s]);
    byKey.set(s.key, parishes);
  }
  const out = new Map<string, StreetEntry>();
  for (const [key, parishes] of byKey) {
    const total = [...parishes.values()].reduce((n, l) => n + l.length, 0);
    if (total < minSupport || parishes.size > MAX_SET) continue;
    const cands = [...parishes.entries()].map(([parish, ss]) => ({ parish, ...meanPoint(ss) }));
    out.set(key, cands.length === 1 ? { whole: cands[0] } : { set: cands });
  }
  return out;
}

/** Sightings from past addresses that have a full postal code: the point and parish of that postal code. */
export function postalSightings(places: Map<string, PostalPlace>, addresses: (string | null | undefined)[]): Sighting[] {
  const out: Sighting[] = [];
  for (const a of addresses) {
    const code = a ? CP7.exec(a)?.[1] : null;
    const place = code ? places.get(code) : null;
    const st = parseStreet(a);
    if (!place?.freguesia || !st) continue;
    out.push({ key: `${st.street}|${normalizeConcelho(place.concelho)}`, parish: place.freguesia, lat: place.lat, lng: place.lng });
  }
  return out;
}

/**
 * Sightings from addresses that come with a point instead of a postal code (a GPS drop-off, a geocoder answer): the parish of the
 * point, the municipality from the text as the phone reads it. Points outside every parish are left out.
 */
export function pointSightings(
  items: { address: string | null | undefined; lat: number; lng: number }[],
  parishAt: (lat: number, lng: number) => string | null,
): Sighting[] {
  const out: Sighting[] = [];
  for (const it of items) {
    const key = it.address ? streetKey(it.address, zoneFromAddress(it.address)?.label) : null;
    const parish = parishAt(it.lat, it.lng);
    if (key && parish) out.push({ key, parish, lat: r5(it.lat), lng: r5(it.lng) });
  }
  return out;
}

/** Streets the history alone knows (postal sightings only), kept when seen at least [minSupport] times. */
export function historyEntries(places: Map<string, PostalPlace>, addresses: (string | null | undefined)[], minSupport = MIN_HISTORY_SIGHTINGS): Map<string, StreetEntry> {
  return entriesFromSightings(postalSightings(places, addresses), minSupport);
}

/** The phone's geocoder cache (files/geocoder-cache.json: address → [lat, lng, postal code, locality]) as addresses with a point. */
export function parseGeocoderCache(text: string): { address: string; lat: number; lng: number }[] {
  try {
    const o: Record<string, unknown> = JSON.parse(text);
    return Object.entries(o).flatMap(([address, v]) => (Array.isArray(v) && typeof v[0] === 'number' && typeof v[1] === 'number' ? [{ address, lat: v[0], lng: v[1] }] : []));
  } catch {
    return [];
  }
}

/** Municipalities whose streets the model carries: the list tools/collect/geo-fetch-ctt.mjs writes (core area plus where the driver works). */
export function targetConcelhos(dir: string): Set<string> {
  try {
    const names: string[] = JSON.parse(readFileSync(`${dir}/concelhos-alvo.json`, 'utf8'));
    return new Set(names.map((n) => normalizeConcelho(n)));
  } catch {
    return TARGET_CONCELHOS;
  }
}

/**
 * Localities that belong to one municipality only (Rio de Mouro → Sintra), from the CTT list: the name an offer writes instead of the
 * municipality. Only names with a single municipality; those in [known] (NAME_ALIASES) are left to it.
 */
export function localityAliases(dir: string, known: Record<string, string> = {}): Record<string, string> {
  const conc = new Map<string, string>();
  for (const l of readFileSync(`${dir}/ctt-ruas/concelhos.csv`, 'utf8').split('\n').slice(1)) {
    const [d, c, ...n] = l.trim().split(',');
    if (d && c) conc.set(`${d}-${c}`, n.join(','));
  }
  const seen = new Map<string, Set<string>>();
  for (const l of readFileSync(`${dir}/ctt-ruas/codigos_postais.csv`, 'utf8').split('\n').slice(1)) {
    const c = l.split(',');
    const name = conc.get(`${c[0]}-${c[1]}`);
    if (!name || !c[4]) continue;
    for (const loc of [c[3], c[16]]) {
      const k = (loc ?? '').trim().toLowerCase();
      if (k.length < 3 || k in known) continue;
      seen.set(k, (seen.get(k) ?? new Set()).add(name));
    }
  }
  const out: Record<string, string> = {};
  for (const [k, set] of seen) if (set.size === 1) out[k] = [...set][0];
  return out;
}

export type StreetsModelOptions = {
  /** Past addresses of the driver (with their postal codes): they place the streets the CTT list does not have. */
  addresses?: (string | null | undefined)[];
  /** More sightings (GPS drop-offs without a postal code, geocoder answers), see [pointSightings]. */
  sightings?: Sighting[];
  /** Postal codes with a point that the files do not have. */
  morePlaces?: Iterable<PostalPlace>;
  /** Municipalities whose streets the CTT list gives (normalised names; default [targetConcelhos]). */
  concelhos?: Set<string>;
};

/** The compact tables for the model: dictionaries, every postal code with its point and parish, and the street entries. */
export function buildStreetsModel(dir: string, opts: StreetsModelOptions = {}) {
  const places = loadPlaces(dir);
  for (const p of opts.morePlaces ?? []) if (!places.has(p.cp7)) places.set(p.cp7, p);
  const ctt = new CttStreets(`${dir}/ctt-ruas`);
  const entries = ctt.entries(places, opts.concelhos ?? targetConcelhos(dir));
  // What the driver's own history and the phone's geocoder know, where the list has nothing.
  let learned = 0;
  for (const [k, e] of entriesFromSightings([...postalSightings(places, opts.addresses ?? []), ...(opts.sightings ?? [])])) {
    if (!entries.has(k)) {
      entries.set(k, e);
      learned++;
    }
  }

  const parishes: string[] = [];
  const parishIdx = new Map<string, number>();
  const idx = (p: string) => {
    let i = parishIdx.get(p);
    if (i == null) {
      i = parishes.length;
      parishes.push(p);
      parishIdx.set(p, i);
    }
    return i;
  };
  const concelhos: string[] = [];
  const concelhoIdx = new Map<string, number>();
  const cidx = (c: string) => {
    let i = concelhoIdx.get(c);
    if (i == null) {
      i = concelhos.length;
      concelhos.push(c);
      concelhoIdx.set(c, i);
    }
    return i;
  };
  const placesC = [...places.values()].sort((a, b) => (a.cp7 < b.cp7 ? -1 : 1)).map(
    (p) => `${p.cp7}|${r5(p.lat)}|${r5(p.lng)}|${p.freguesia ? idx(p.freguesia) : ''}|${p.concelho ? cidx(p.concelho) : ''}`,
  );
  const streetsC = [...entries.keys()].sort().map((k) => `${k}\t${encodeEntry(entries.get(k)!, idx)}`);
  return { dict: { parishes, concelhos }, placesC, streetsC, entries, places, learned };
}

if (process.argv[1]?.includes('ctt-table')) {
  const dir = process.argv[2] ?? '../data';
  const { entries, places, streetsC, placesC } = buildStreetsModel(dir);
  const sizeKb = (a: string[]) => Math.round(a.reduce((s, x) => s + x.length + 3, 0) / 1000);
  const kinds = { whole: 0, wholeNoPoint: 0, set: 0, stretches: 0 };
  for (const e of entries.values()) {
    if (e.whole) {
      if (e.whole.lat != null) kinds.whole++;
      else kinds.wholeNoPoint++;
    }
    if (e.set) kinds.set++;
    if (e.stretches) kinds.stretches++;
  }
  console.log(`códigos postais com coordenadas: ${places.size} (${sizeKb(placesC)} KB)`);
  console.log(`ruas: ${entries.size} (${sizeKb(streetsC)} KB) · numa freguesia com ponto ${kinds.whole} · numa freguesia sem ponto ${kinds.wholeNoPoint} · em várias ${kinds.set} · com troços por número ${kinds.stretches}`);

  const trips: { pickup: string | null; dropoff: string | null; distanceKm?: number | null }[] = [
    ...JSON.parse(readFileSync(`${dir}/uber-trips-detail.json`, 'utf8')),
    ...JSON.parse(readFileSync(`${dir}/bolt-trips.json`, 'utf8')),
  ];
  const cpOf = (a: string | null) => (a ? /\b(\d{4}-\d{3})\b/.exec(a)?.[1] ?? null : null);

  // Per distinct destination address; the trip's pickup (if it has a postal code) and length stand for what an offer shows.
  const seen = new Set<string>();
  const byHow: Record<string, { n: number; ok: number }> = {};
  let tested = 0, answered = 0, exact = 0, exactOk = 0, sets = 0, setHit = 0, setSize = 0, filtered = 0, filteredHit = 0, filteredSize = 0, withTrip = 0;
  const within = [0, 0, 0, 0];
  const dists: number[] = [];
  const wrong: string[] = [];
  for (const t of trips) {
    const a = t.dropoff;
    if (!a || seen.has(a)) continue;
    const code = cpOf(a);
    const truth = code ? places.get(code) : null;
    if (!truth?.freguesia || !parseStreet(a)) continue;
    seen.add(a);
    tested++;
    const r = lookup(entries, a, zoneFromAddress(a)?.label);
    if (!r) continue;
    answered++;
    const hit = r.candidates.some((c) => c.parish === truth.freguesia);
    (byHow[r.how] ??= { n: 0, ok: 0 }).n++;
    if (hit) byHow[r.how].ok++;
    if (r.candidates.length === 1) {
      exact++;
      if (hit) exactOk++;
      else if (wrong.length < 10) wrong.push(`${a} → ${r.candidates[0].parish} (era ${truth.freguesia}) [${r.how}]`);
      const c = r.candidates[0];
      if (c.lat != null && c.lng != null) {
        const d = distanceKm({ lat: c.lat, lng: c.lng }, truth);
        dists.push(d);
        if (d <= 0.15) within[0]++;
        if (d <= 0.3) within[1]++;
        if (d <= 0.6) within[2]++;
        if (d <= 1) within[3]++;
      }
    } else {
      sets++;
      setSize += r.candidates.length;
      if (hit) setHit++;
      const pc = cpOf(t.pickup);
      const pickup = pc ? places.get(pc) : null;
      if (pickup && t.distanceKm) {
        withTrip++;
        const f = filterByTrip(r.candidates, pickup, t.distanceKm);
        filteredSize += f.length;
        if (f.some((c) => c.parish === truth.freguesia)) filteredHit++;
        if (f.length < r.candidates.length) filtered++;
      }
    }
  }
  const pct = (a: number, b: number) => (b ? `${((a / b) * 100).toFixed(1)}%` : '–');
  dists.sort((x, y) => x - y);
  console.log(`\nTeste no histórico (código postal escondido), ${tested} moradas diferentes:`);
  console.log(`  respondidas ${answered} (${pct(answered, tested)})`);
  console.log(`  uma só freguesia: ${exact} · certa ${exactOk} (${pct(exactOk, exact)}) · posição: mediana ${dists.length ? dists[Math.floor(dists.length / 2)].toFixed(2) : '–'} km, ≤150 m ${pct(within[0], dists.length)}, ≤300 m ${pct(within[1], dists.length)}, ≤1 km ${pct(within[3], dists.length)}`);
  console.log(`  várias freguesias (conjunto): ${sets} · a verdadeira está no conjunto ${pct(setHit, sets)} · tamanho médio ${(setSize / Math.max(1, sets)).toFixed(2)}`);
  console.log(`  com o comprimento da viagem: ${withTrip} moradas com recolha conhecida · o conjunto encolheu em ${filtered} · verdadeira ainda lá ${pct(filteredHit, withTrip)} · tamanho médio ${(filteredSize / Math.max(1, withTrip)).toFixed(2)}`);
  for (const [k, v] of Object.entries(byHow)) console.log(`  por ${k}: ${v.n} · a verdadeira lá dentro ${pct(v.ok, v.n)}`);
  for (const w of wrong) console.log('  erro: ' + w);
}
