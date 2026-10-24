// How well does the CTT list give the postal code of a past address when its postal code is hidden?
// Usage: npx tsx scripts/streets-ctt-backtest.ts [../data]
import { readFileSync } from 'node:fs';
import { parseStreet } from '@/domain/advisor/streets';
import { zoneFromAddress } from '@/domain/advisor/zones';
import { CttStreets } from './ctt-streets';

const dir = process.argv[2] ?? '../data';
const ctt = new CttStreets(`${dir}/ctt-ruas`);
const geo: Record<string, { ok: boolean; lat?: number; lng?: number; freguesia?: string | string[] | null }> = JSON.parse(readFileSync(`${dir}/geo-cp7.json`, 'utf8'));
const trips: { pickup: string | null; dropoff: string | null }[] = [
  ...JSON.parse(readFileSync(`${dir}/uber-trips-detail.json`, 'utf8')),
  ...JSON.parse(readFileSync(`${dir}/bolt-trips.json`, 'utf8')),
];
const addresses = [...new Set(trips.flatMap((t) => [t.pickup, t.dropoff]).filter((a): a is string => !!a))];
const cpOf = (a: string) => /\b(\d{4}-\d{3})\b/.exec(a)?.[1] ?? null;
const known = (cp: string) => !!geo[cp]?.ok;
const parish = (cp: string) => { const f = geo[cp]?.freguesia; return Array.isArray(f) ? f.join(' / ') : (f ?? null); };
let parishRight = 0, parishWrong = 0, parishUnknownTruth = 0;
const parishErrors: string[] = [];

let tested = 0, answered = 0, right = 0, rightKnown = 0, answeredKnown = 0;
let withNumber = 0, answeredWithNumber = 0, rightWithNumber = 0;
const wrong: string[] = [];
for (const a of addresses) {
  const truth = cpOf(a);
  const st = parseStreet(a);
  if (!truth || !st) continue;
  tested++;
  if (st.number != null) withNumber++;
  const concelho = zoneFromAddress(a)?.label;
  const cp = ctt.cp7(st.street, st.number, concelho);
  if (!cp) continue;
  answered++;
  if (st.number != null) answeredWithNumber++;
  if (known(cp)) {
    answeredKnown++;
    const pt = parish(truth), pa = parish(cp);
    if (!pt) parishUnknownTruth++;
    else if (pa === pt) parishRight++;
    else {
      parishWrong++;
      if (parishErrors.length < 15) parishErrors.push(`${a} → ${cp} (${pa}) era ${truth} (${pt})`);
    }
  }
  if (cp === truth) {
    right++;
    if (st.number != null) rightWithNumber++;
    if (known(cp)) rightKnown++;
  } else if (wrong.length < 25) wrong.push(`${a} → ${cp} (era ${truth}) [${st.street} | ${concelho} | nº ${st.number}]`);
}
const pct = (a: number, b: number) => (b ? `${((a / b) * 100).toFixed(1)}%` : '–');
console.log(`Linhas de rua na lista: ${ctt.rows}`);
console.log(`Moradas do histórico testadas (com código postal escondido): ${tested}; com nº de porta: ${withNumber}`);
console.log(`Respondidas: ${answered} (${pct(answered, tested)}) · código postal certo: ${right} (${pct(right, answered)})`);
console.log(`Com nº de porta: respondidas ${answeredWithNumber}/${withNumber} · certas ${rightWithNumber} (${pct(rightWithNumber, answeredWithNumber)})`);
console.log(`Respostas cujo código postal já tenho no mapa: ${answeredKnown}/${answered}`);
console.log(`Nível freguesia (só respostas com código postal conhecido): certa ${parishRight}, errada ${parishWrong} (${pct(parishRight, parishRight + parishWrong)})`);
for (const w of parishErrors) console.log('  freguesia errada: ' + w);
console.log('Erros de código postal (primeiros):');
for (const w of wrong) console.log('  ' + w);

// ---- Table mode: only streets whose postal codes are all known and in one parish ----
import { type PostalPlace } from '@/domain/advisor/places';
import { streetKey } from '@/domain/advisor/streets';
const txt = (v: string | string[] | null | undefined) => (Array.isArray(v) ? v.join(' / ') : (v ?? null));
const sightings = new Map<string, number>();
for (const a of addresses) {
  const c = cpOf(a);
  if (c) sightings.set(c, (sightings.get(c) ?? 0) + 1);
}
const knownPlaces = new Map<string, PostalPlace>();
for (const [cp7, e] of Object.entries(geo)) if (e.ok && e.lat != null && e.lng != null) knownPlaces.set(cp7, { cp7, lat: e.lat, lng: e.lng, freguesia: txt(e.freguesia), concelho: null });
const table = ctt.table(knownPlaces);
let tTested = 0, tAnswered = 0, tRight = 0;
const tErrors: string[] = [];
for (const a of addresses) {
  const truth = cpOf(a);
  const key = streetKey(a, zoneFromAddress(a)?.label);
  if (!truth || !key || !knownPlaces.get(truth)?.freguesia) continue;
  tTested++;
  const hit = table.get(key);
  if (!hit) continue;
  // Realistic: a postal code seen only in this address would have been unknown, so the street would not be in the table.
  if (hit.cp7s.includes(truth) && (sightings.get(truth) ?? 0) <= 1) continue;
  tAnswered++;
  if (hit.freguesia === knownPlaces.get(truth)!.freguesia) tRight++;
  else if (tErrors.length < 15) tErrors.push(`${a} → ${hit.freguesia} (era ${knownPlaces.get(truth)!.freguesia})`);
}
console.log('');
console.log(`Tabela (ruas com todos os códigos postais conhecidos, numa só freguesia): ${table.size} chaves`);
console.log(`Teste: ${tTested} moradas · respondidas ${tAnswered} (${pct(tAnswered, tTested)}) · freguesia certa ${tRight} (${pct(tRight, tAnswered)})`);
for (const e of tErrors) console.log('  erro: ' + e);
