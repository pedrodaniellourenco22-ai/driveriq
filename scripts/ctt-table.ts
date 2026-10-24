// The street table for the phone, from the CTT list (street → postal codes by door number) and the coordinates of every
// postal code (GeoAPI.pt, by postal code only): where each street is, with its parish and point. Also tests it on the
// driver's history: every past address with a postal code is looked up as if it had none and compared with where it was.
// Usage: npx tsx scripts/ctt-table.ts [../data]   (writes ../data/ctt-table.json)
import { readFileSync, writeFileSync } from 'node:fs';
import { distanceKm, type PostalPlace } from '@/domain/advisor/places';
import { parseStreet, streetKey } from '@/domain/advisor/streets';
import { zoneFromAddress } from '@/domain/advisor/zones';
import { CttStreets, type CttHit, type NumberedStretch } from './ctt-streets';

type Text = string | string[] | null | undefined;
type Geo = { ok: boolean; lat?: number; lng?: number; freguesia?: Text; concelho?: Text };
const text = (v: Text): string | null => (Array.isArray(v) ? v.join(' / ') : (v ?? null));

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

type Tables = { whole: Map<string, CttHit>; byNumber: Map<string, NumberedStretch[]> };

/** Where an address is: its street as a whole, or its door number in a stretch; null when neither can say. */
export function lookup(t: Tables, address: string, concelho: string | null | undefined) {
  const key = streetKey(address, concelho);
  if (!key) return null;
  const w = t.whole.get(key);
  if (w) return { freguesia: w.freguesia, lat: w.lat, lng: w.lng, how: 'rua' as const };
  const n = parseStreet(address)?.number;
  const segs = t.byNumber.get(key);
  if (segs && n != null) {
    const hit = segs.filter((x) => n >= x.from && n <= x.to && (x.parity === 'A' || (x.parity === 'P') === (n % 2 === 0)));
    const uniq = new Set(hit.map((x) => x.lat + ',' + x.lng));
    if (hit.length > 0 && uniq.size === 1) return { freguesia: hit[0].freguesia, lat: hit[0].lat, lng: hit[0].lng, how: 'número' as const };
  }
  return null;
}

if (process.argv[1]?.includes('ctt-table')) {
  const dir = process.argv[2] ?? '../data';
  const places = loadPlaces(dir);
  const ctt = new CttStreets(`${dir}/ctt-ruas`);
  const targets = new Set(['lisboa', 'oeiras', 'amadora', 'odivelas', 'loures', 'cascais', 'sintra', 'almada', 'seixal']);
  const arg = (n: string) => { const i = process.argv.indexOf(`--${n}`); return i > 0 ? process.argv[i + 1] : undefined; };
  const opts = { minKnownShare: Number(arg('share') ?? 1), parishOnlyWhenSpread: process.argv.includes('--parish-only') };
  console.log('opções:', JSON.stringify(opts));
  const tables = ctt.tables(places, targets, opts);
  console.log(`códigos postais com coordenadas: ${places.size}`);
  console.log(`ruas colocadas inteiras: ${tables.whole.size} · só por número de porta: ${tables.byNumber.size}`);

  const trips: { pickup: string | null; dropoff: string | null }[] = [
    ...JSON.parse(readFileSync(`${dir}/uber-trips-detail.json`, 'utf8')),
    ...JSON.parse(readFileSync(`${dir}/bolt-trips.json`, 'utf8')),
  ];
  const addresses = [...new Set(trips.flatMap((t) => [t.pickup, t.dropoff]).filter((a): a is string => !!a))];
  const cpOf = (a: string) => /\b(\d{4}-\d{3})\b/.exec(a)?.[1] ?? null;
  let tested = 0;
  let answered = 0;
  let parishOk = 0;
  const within = [0, 0, 0, 0];
  const dists: number[] = [];
  const byHow = { rua: { n: 0, ok: 0 }, número: { n: 0, ok: 0 } };
  const wrong: string[] = [];
  for (const a of addresses) {
    const code = cpOf(a);
    const truth = code ? places.get(code) : null;
    if (!truth || !truth.freguesia || !parseStreet(a)) continue;
    tested++;
    const r = lookup(tables, a, zoneFromAddress(a)?.label);
    if (!r) continue;
    answered++;
    const d = r.lat != null && r.lng != null ? distanceKm({ lat: r.lat, lng: r.lng }, truth) : null;
    if (d != null) dists.push(d);
    byHow[r.how].n++;
    if (r.freguesia === truth.freguesia) {
      parishOk++;
      byHow[r.how].ok++;
    } else if (wrong.length < 12) wrong.push(`${a} → ${r.freguesia} (era ${truth.freguesia}, ${d == null ? 'só freguesia' : d.toFixed(2) + ' km'}) [${r.how}]`);
    if (d != null && d <= 0.15) within[0]++;
    if (d != null && d <= 0.3) within[1]++;
    if (d != null && d <= 0.6) within[2]++;
    if (d != null && d <= 1) within[3]++;
  }
  const pct = (a: number, b: number) => (b ? `${((a / b) * 100).toFixed(1)}%` : '–');
  const withPoint = dists.length;
  console.log(`  com ponto: ${withPoint} · só freguesia: ${answered - withPoint}`);
  dists.sort((x, y) => x - y);
  console.log(`\nTeste no histórico (código postal escondido): ${tested} moradas`);
  console.log(`Respondidas: ${answered} (${pct(answered, tested)}) · freguesia certa ${parishOk} (${pct(parishOk, answered)})`);
  console.log(`  por rua inteira: ${byHow.rua.n} (${pct(byHow.rua.ok, byHow.rua.n)} certas) · por número de porta: ${byHow['número'].n} (${pct(byHow['número'].ok, byHow['número'].n)} certas)`);
  console.log(`Erro de posição: mediana ${dists.length ? dists[Math.floor(dists.length / 2)].toFixed(2) : '–'} km · ≤150 m ${pct(within[0], answered)} · ≤300 m ${pct(within[1], answered)} · ≤600 m ${pct(within[2], answered)} · ≤1 km ${pct(within[3], answered)}`);
  for (const w of wrong) console.log('  erro: ' + w);

  const table = {
    streets: [...tables.whole.entries()].sort(([a], [b]) => (a < b ? -1 : 1)).map(([k, v]) => [k, v.freguesia, v.lat == null ? null : Math.round(v.lat * 1e5) / 1e5, v.lng == null ? null : Math.round(v.lng * 1e5) / 1e5]),
    byNumber: [...tables.byNumber.entries()].sort(([a], [b]) => (a < b ? -1 : 1)).map(([k, v]) => [k, v.map((x) => [x.parity, x.from, x.to, x.lat, x.lng, x.freguesia])]),
  };
  const json = JSON.stringify(table);
  writeFileSync(`${dir}/ctt-table.json`, json);
  console.log(`\nctt-table.json: ${(json.length / 1e6).toFixed(2)} MB`);
}
