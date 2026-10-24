// Checks how far the street lookup (domain/advisor/streets.ts) can be trusted, on the driver's own history.
// Every past address that has a full postal code is looked up as if it had none (leaving that address
// out of the evidence) and the answer is compared with the real postal code and parish. Then it lists
// the addresses WITHOUT a postal code that can be completed, and those that cannot.
// Usage: npx tsx scripts/streets-backtest.ts [../data]
import { readFileSync, writeFileSync } from 'node:fs';
import { type PostalPlace } from '@/domain/advisor/places';
import { StreetIndex, parseStreet } from '@/domain/advisor/streets';
import { zoneFromAddress } from '@/domain/advisor/zones';

type Text = string | string[] | null | undefined;
type Geo = { ok: boolean; lat?: number; lng?: number; freguesia?: Text; concelho?: Text; ruas?: string[] };
const text = (v: Text): string | null => (Array.isArray(v) ? v.join(' / ') : (v ?? null));

const dir = process.argv[2] ?? '../data';
const geo: Record<string, Geo> = JSON.parse(readFileSync(`${dir}/geo-cp7.json`, 'utf8'));
const trips: { pickup: string | null; dropoff: string | null }[] = [
  ...JSON.parse(readFileSync(`${dir}/uber-trips-detail.json`, 'utf8')),
  ...JSON.parse(readFileSync(`${dir}/bolt-trips.json`, 'utf8')),
];
const addresses = trips.flatMap((t) => [t.pickup, t.dropoff]).filter((a): a is string => !!a);

const places: PostalPlace[] = Object.entries(geo)
  .filter(([, e]) => e.ok && e.lat != null && e.lng != null)
  .map(([cp7, e]) => ({ cp7, lat: e.lat!, lng: e.lng!, freguesia: text(e.freguesia), concelho: text(e.concelho) }));
const byCp7 = new Map(places.map((p) => [p.cp7, p]));

const index = new StreetIndex(places);
for (const a of addresses) index.addHistory(a);
for (const [cp7, e] of Object.entries(geo)) for (const r of e.ruas ?? []) index.addListed(cp7, r);

const cpOf = (a: string) => /\b(\d{4}-\d{3})\b/.exec(a)?.[1] ?? null;
const sightings = new Map<string, number>();
for (const a of addresses) {
  const c = cpOf(a);
  if (c) sightings.set(c, (sightings.get(c) ?? 0) + 1);
}

// ---- Backtest ----
type Tier = { n: number; cp7Right: number; parishRight: number; parishWrong: number; examples: string[] };
const tiers: Record<string, Tier> = { resposta: { n: 0, cp7Right: 0, parishRight: 0, parishWrong: 0, examples: [] } };
const records: { level: string; support: number; kind: string; ok: boolean; cp7ok: boolean }[] = [];
const kindOf = (a: string) => {
  const w = parseStreet(a)!.street.split(' ')[0];
  return ['avenida', 'estrada', 'alameda', 'via', 'circular', 'marginal', 'praca', 'largo', 'calcada'].includes(w) ? 'longa' : w === 'rua' || w === 'travessa' || w === 'beco' ? 'rua' : 'outra';
};
let tested = 0;
let answered = 0;
let unknownStreet = 0;
for (const a of addresses) {
  const cp = cpOf(a);
  const truth = cp ? byCp7.get(cp) : null;
  if (!cp || !truth || !truth.freguesia || !parseStreet(a)) continue;
  tested++;
  // Realistic: a postal code seen only in this address would not have been known without it.
  const only = (sightings.get(cp) ?? 0) <= 1;
  const r = index.resolve(a, zoneFromAddress(a)?.label ?? truth.concelho, { cp7: cp, dropCp7: only });
  if (!r) {
    unknownStreet++;
    continue;
  }
  answered++;
  const level = 'resposta';
  records.push({ level, support: r.support, kind: kindOf(a), ok: r.freguesia === truth.freguesia, cp7ok: false });
  const t = tiers[level];
  t.n++;
  if (r.freguesia === truth.freguesia) t.parishRight++;
  else {
    t.parishWrong++;
    if (t.examples.length < 15) t.examples.push(`${a} → ${r.freguesia} (era ${truth.freguesia})`);
  }
}
const pct = (a: number, b: number) => (b ? `${((a / b) * 100).toFixed(1)}%` : '–');
const out: string[] = [];
out.push(`# Ruas: completar moradas sem código postal`, '');
out.push('## Teste com o teu histórico (cada morada com código postal é procurada como se não o tivesse)', '');
out.push(`- Moradas testadas: ${tested}`);
out.push(`- Respondidas: ${answered} (${pct(answered, tested)}); sem resposta segura: ${unknownStreet}`);
for (const [name, t] of Object.entries(tiers)) {
  out.push(`- Nível "${name}": ${t.n} respostas · freguesia certa ${t.parishRight} (${pct(t.parishRight, t.n)}) · errada ${t.parishWrong}` + '');
  for (const e of t.examples) out.push(`    - erro: ${e}`);
}

out.push('', '## Precisão por nível, confirmações e tipo de rua (freguesia certa)', '', '| Nível | Rua | Confirmações | Respostas | Freguesia certa |', '|---|---|---|---|---|');
for (const level of ['resposta']) for (const kind of ['rua', 'longa', 'outra']) for (const [lo, hi] of [[2, 2], [3, 3], [4, 5], [6, 999]]) {
  const rs = records.filter((r) => r.level === level && r.kind === kind && r.support >= lo && r.support <= hi);
  if (rs.length) out.push(`| ${level} | ${kind} | ${lo === hi ? lo : hi === 999 ? lo + '+' : lo + '–' + hi} | ${rs.length} | ${pct(rs.filter((r) => r.ok).length, rs.length)} |`);
}

// ---- Addresses without a postal code ----
const missing = [...new Set(addresses.filter((a) => !cpOf(a)))];
const resolved: { address: string; freguesia: string; lat: number; lng: number; support: number }[] = [];
let unresolved = 0;
for (const a of missing) {
  const r = index.resolve(a, zoneFromAddress(a)?.label);
  if (r) resolved.push({ address: a, freguesia: r.freguesia, lat: r.lat, lng: r.lng, support: r.support });
  else unresolved++;
}
out.push('', '## Moradas do histórico sem código postal', '');
out.push(`- Moradas diferentes sem código postal: ${missing.length}`);
out.push(`- Completadas com segurança: ${resolved.length} `);
out.push(`- Ficam como estavam (rua desconhecida ou em várias freguesias): ${unresolved}`);
out.push('', 'Exemplos completados:');
for (const r of resolved.slice(0, 20)) out.push(`- ${r.address} → ${r.freguesia} · ${r.support} confirmações`);
writeFileSync(`${dir}/ruas-relatorio.md`, out.join('\n'));
writeFileSync(`${dir}/ruas-completadas.json`, JSON.stringify(resolved, null, 1));
console.log(out.join('\n'));
