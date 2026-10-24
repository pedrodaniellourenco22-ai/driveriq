// Reference answers of the TypeScript street table for the Kotlin copy to match (StreetTableTest).
// Usage: npx tsx scripts/street-golden.ts android/app/src/test/resources/street-golden.json
import { writeFileSync } from 'node:fs';
import { decodeEntry, encodeEntry, filterByTrip, resolveEntry, type Cand, type StreetEntry } from '@/domain/advisor/streettable';

const out = process.argv[2] ?? 'android/app/src/test/resources/street-golden.json';
const parishes = ['Estrela', 'Campo de Ourique', 'Santo António', 'Avenidas Novas', 'Alvalade', 'Benfica'];
const idx = (p: string) => parishes.indexOf(p);

const entries: Record<string, StreetEntry> = {
  inteira: { whole: { parish: 'Estrela', lat: 38.7151, lng: -9.1651 } },
  soFreguesia: { whole: { parish: 'Alvalade', lat: null, lng: null } },
  conjunto: { set: [{ parish: 'Estrela', lat: 38.715, lng: -9.165 }, { parish: 'Campo de Ourique', lat: 38.72, lng: -9.16 }, { parish: 'Benfica', lat: 38.75, lng: -9.2 }] },
  conjuntoSemPonto: { set: [{ parish: 'Estrela', lat: null, lng: null }, { parish: 'Santo António', lat: 38.72, lng: -9.15 }] },
  porNumero: {
    set: [{ parish: 'Santo António', lat: 38.72, lng: -9.14 }, { parish: 'Avenidas Novas', lat: 38.74, lng: -9.15 }],
    stretches: [
      { parity: 'I', from: 1, to: 99, parish: 'Santo António', lat: 38.72, lng: -9.14 },
      { parity: 'P', from: 2, to: 100, parish: 'Santo António', lat: 38.7205, lng: -9.1402 },
      { parity: 'I', from: 101, to: 199, parish: 'Avenidas Novas', lat: 38.74, lng: -9.15 },
    ],
  },
  sobrepostas: {
    whole: { parish: 'Estrela', lat: 38.7, lng: -9.1 },
    stretches: [
      { parity: 'A', from: 1, to: 50, parish: 'Estrela', lat: 38.7, lng: -9.1 },
      { parity: 'A', from: 40, to: 90, parish: 'Estrela', lat: 38.71, lng: -9.11 }, // 1.4 km from the first: no point
      { parity: 'A', from: 40, to: 90, parish: 'Benfica', lat: 38.75, lng: -9.2 },
    ],
  },
};
const names = Object.keys(entries);
const encoded = names.map((n) => encodeEntry(entries[n], idx));
for (const [i, n] of names.entries()) {
  // the codec must give back what it was given (rounded to 5 decimals)
  const back = decodeEntry(encoded[i], parishes);
  if (JSON.stringify(back) !== JSON.stringify(JSON.parse(JSON.stringify(entries[n])))) {
    // lat/lng are written with 5 decimals; the test entries already have at most 5
    throw new Error('round trip failed for ' + n + '\n' + JSON.stringify(back) + '\n' + JSON.stringify(entries[n]));
  }
}

const numbers = [null, 1, 2, 3, 36, 51, 99, 100, 101, 150, 151, 199, 200];
const resolved = names.flatMap((n, i) => numbers.map((num) => ({ entry: i, number: num, expected: resolveEntry(decodeEntry(encoded[i], parishes), num) })));

const cands: Cand[] = [
  { parish: 'Estrela', lat: 38.715, lng: -9.165 },
  { parish: 'Campo de Ourique', lat: 38.72, lng: -9.16 },
  { parish: 'Benfica', lat: 38.75, lng: -9.2 },
  { parish: 'Alvalade', lat: null, lng: null },
];
const from = { lat: 38.716, lng: -9.163 };
const filters = [null, 0.5, 1.5, 3, 6, 15].map((km) => ({ tripKm: km, from, expected: filterByTrip(cands, from, km) }));
filters.push({ tripKm: 2, from: null as unknown as typeof from, expected: filterByTrip(cands, null, 2) });
filters.push({ tripKm: 0.01, from: { lat: 38.0, lng: -8.0 }, expected: filterByTrip(cands, { lat: 38.0, lng: -8.0 }, 0.01) }); // all ruled out: nothing is

writeFileSync(out, JSON.stringify({ parishes, encoded, resolved, cands, filters }, null, 1));
console.log(`street golden → ${out} (${resolved.length} resoluções, ${filters.length} filtros)`);
