import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import type { PostalPlace } from '@/domain/advisor/places';
import { CttStreets } from '../../scripts/ctt-streets';
import { entriesFromSightings, historyEntries, lookup, parseGeocoderCache, pointSightings } from '../../scripts/ctt-table';

// A tiny CTT list: columns as in the real file (distrito, concelho, localidade, nome, cod_arteria, tipo, prep1, titulo, prep2, nome_arteria,
// local, troco, porta, cliente, cp4, cp3, desig).
const row = (cp: string, tipo: string, nome: string, troco = '') => `11,06,1,Lisboa,${nome.length}${cp},${tipo},,,,${nome},,${troco},,,${cp.slice(0, 4)},${cp.slice(5)},LISBOA`;
function ctt() {
  const dir = mkdtempSync(join(tmpdir(), 'ctt-'));
  writeFileSync(join(dir, 'concelhos.csv'), 'cod_distrito,cod_concelho,nome_concelho\n11,06,Lisboa\n');
  writeFileSync(
    join(dir, 'codigos_postais.csv'),
    ['header',
      row('1350-091', 'Rua', 'Correia Teles'), row('1350-092', 'Rua', 'Correia Teles'), // one street, two close postal codes, one parish
      row('1000-001', 'Avenida', 'da Liberdade', 'Impares de 1 a 99'), row('1250-002', 'Avenida', 'da Liberdade', 'Impares de 101 a 199'), // crosses parishes, by door number
      row('1500-001', 'Rua', 'Dos Mistérios'), row('1500-002', 'Rua', 'Dos Mistérios'), // one of two postal codes unknown
      row('1600-001', 'Rua', 'Nova'), row('1700-001', 'Rua', 'Nova'), // the same name in two parishes, no door numbers: a set
    ].join('\n'),
  );
  return new CttStreets(dir);
}
const place = (cp7: string, lat: number, lng: number, freguesia: string): PostalPlace => ({ cp7, lat, lng, freguesia, concelho: 'Lisboa' });
const known = new Map<string, PostalPlace>([
  ['1350-091', place('1350-091', 38.715, -9.165, 'Estrela')],
  ['1350-092', place('1350-092', 38.7152, -9.1652, 'Estrela')],
  ['1000-001', place('1000-001', 38.72, -9.14, 'Santo António')],
  ['1250-002', place('1250-002', 38.74, -9.15, 'Avenidas Novas')],
  ['1500-001', place('1500-001', 38.75, -9.18, 'Benfica')],
  ['1600-001', place('1600-001', 38.76, -9.16, 'Alvalade')],
  ['1700-001', place('1700-001', 38.77, -9.13, 'Areeiro')],
]);
const entries = (kn = known, opts = {}) => ctt().entries(kn, new Set(['lisboa']), opts);

describe('streets from the CTT list', () => {
  it('places a street whose postal codes are in one parish and close together, with their mean point', () => {
    const e = entries().get('rua correia teles|lisboa')!;
    expect(e.whole?.parish).toBe('Estrela');
    expect(e.whole?.lat).toBeCloseTo(38.7151, 4);
    expect(e.stretches).toBeUndefined(); // the whole street already gives a point
  });

  it('a street that crosses parishes is a set, and its door number picks the stretch', () => {
    const t = entries();
    expect(t.get('avenida liberdade|lisboa')?.set?.map((c) => c.parish).sort()).toEqual(['Avenidas Novas', 'Santo António']);
    expect(lookup(t, 'Av. da Liberdade 51, Lisboa', 'Lisboa')).toMatchObject({ how: 'numero', candidates: [{ parish: 'Santo António' }] });
    expect(lookup(t, 'Av. da Liberdade 151, Lisboa', 'Lisboa')).toMatchObject({ how: 'numero', candidates: [{ parish: 'Avenidas Novas' }] });
    expect(lookup(t, 'Av. da Liberdade 51, Lisboa', 'Lisboa')?.candidates[0].lat).toBeCloseTo(38.72, 4);
    // an even number is in no odd stretch, and without a number the street is only known to be in these two parishes
    expect(lookup(t, 'Av. da Liberdade 50, Lisboa', 'Lisboa')).toMatchObject({ how: 'candidatas' });
    expect(lookup(t, 'Av. da Liberdade, Lisboa', 'Lisboa')?.candidates).toHaveLength(2);
  });

  it('the same name in two parishes, with no door numbers, is a set of both', () => {
    const r = lookup(entries(), 'Rua Nova 12, Lisboa', 'Lisboa')!;
    expect(r.how).toBe('candidatas');
    expect(r.candidates.map((c) => c.parish).sort()).toEqual(['Alvalade', 'Areeiro']);
  });

  it('a street with only some postal codes known gives its parish, but no point', () => {
    const e = entries().get('rua misterios|lisboa')!;
    expect(e.whole).toEqual({ parish: 'Benfica', lat: 38.75, lng: -9.18 }); // 1 of 2 known = 0.5: enough for a point
    const few = entries(new Map([['1500-001', place('1500-001', 38.75, -9.18, 'Benfica')]]), { pointShare: 0.75 }).get('rua misterios|lisboa')!;
    expect(few.whole).toEqual({ parish: 'Benfica', lat: null, lng: null });
  });

  it('keeps only the parish when the postal codes of a street are far apart', () => {
    const far = new Map(known);
    far.set('1350-092', place('1350-092', 38.73, -9.165, 'Estrela')); // 1.7 km away, same parish
    expect(entries(far).get('rua correia teles|lisboa')?.whole).toEqual({ parish: 'Estrela', lat: null, lng: null });
  });

  it('leaves out a street none of whose postal codes is known', () => {
    expect(entries(new Map()).size).toBe(0);
  });
});

describe('streets from the driver\'s own history', () => {
  const at = (cp7: string, lat: number, lng: number, freguesia: string): PostalPlace => ({ cp7, lat, lng, freguesia, concelho: 'Setúbal' });
  const seen = new Map<string, PostalPlace>([
    ['2900-100', at('2900-100', 38.52, -8.89, 'São Sebastião')],
    ['2900-101', at('2900-101', 38.5201, -8.8901, 'São Sebastião')],
    ['2910-200', at('2910-200', 38.55, -8.9, 'Sado')],
  ]);

  it('places a street seen twice in one parish, at the mean point of its postal codes', () => {
    const e = historyEntries(seen, ['Rua Nova da Boavista 5, 2900-100 Setúbal', 'R. Nova da Boavista 9, 2900-101 Setúbal']).get('rua nova boavista|setubal')!;
    expect(e.whole?.parish).toBe('São Sebastião');
    expect(e.whole?.lat).toBeCloseTo(38.52005, 4);
  });

  it('does not keep a street seen only once', () => {
    expect(historyEntries(seen, ['Rua Nova da Boavista 5, 2900-100 Setúbal']).size).toBe(0);
  });

  it('a street seen in two parishes is a set of both', () => {
    const e = historyEntries(seen, ['Rua do Sado 5, 2900-100 Setúbal', 'Rua do Sado 80, 2910-200 Setúbal']).get('rua sado|setubal')!;
    expect(e.set?.map((c) => c.parish).sort()).toEqual(['Sado', 'São Sebastião']);
  });

  it('skips addresses with no known postal code or no street', () => {
    const out = historyEntries(seen, ['Rua Nova da Boavista 5, 2999-999 Setúbal', 'Rua Nova da Boavista 5, 2999-999 Setúbal', 'Setúbal, Portugal', 'Setúbal, 2900-100 Setúbal', null]);
    expect(out.size).toBe(0);
  });
});

describe('streets learned from points (GPS drop-offs, geocoder answers)', () => {
  // Two squares of parishes: the point's parish is told by a function, as the boundaries do.
  const parishAt = (lat: number, lng: number) => (lng < -8.88 ? 'Oeste' : lng < -8.8 ? 'Este' : null);

  it('turns addresses with a point into sightings in the parish of the point, with the municipality as the phone reads it', () => {
    const s = pointSightings(
      [
        { address: 'Atlantic Ferris, Doca do Comércio, 2900 Setúbal', lat: 38.5214, lng: -8.8931 },
        { address: 'Rua Sem Parish 3, Setúbal', lat: 38.5, lng: -8.0 },
        { address: null, lat: 38.5, lng: -8.9 },
      ],
      parishAt,
    );
    expect(s).toEqual([{ key: 'atlantic ferris|setubal', parish: 'Oeste', lat: 38.5214, lng: -8.8931 }]);
  });

  it('keeps a street seen twice in one parish, at the mean point, and a street seen in two as a set', () => {
    const e = entriesFromSightings([
      { key: 'rua nova boavista|setubal', parish: 'Oeste', lat: 38.52, lng: -8.89 },
      { key: 'rua nova boavista|setubal', parish: 'Oeste', lat: 38.5202, lng: -8.8902 },
      { key: 'rua sado|setubal', parish: 'Oeste', lat: 38.52, lng: -8.89 },
      { key: 'rua sado|setubal', parish: 'Este', lat: 38.55, lng: -8.85 },
      { key: 'rua unica|setubal', parish: 'Oeste', lat: 38.52, lng: -8.89 },
    ]);
    expect(e.get('rua nova boavista|setubal')?.whole).toEqual({ parish: 'Oeste', lat: 38.5201, lng: -8.8901 });
    expect(e.get('rua sado|setubal')?.set?.map((c) => c.parish).sort()).toEqual(['Este', 'Oeste']);
    expect(e.has('rua unica|setubal')).toBe(false); // one sighting is not enough to speak for a whole street
  });

  it('gives no point to a street whose sightings lie far apart', () => {
    const e = entriesFromSightings([
      { key: 'estrada longa|setubal', parish: 'Oeste', lat: 38.5, lng: -8.9 },
      { key: 'estrada longa|setubal', parish: 'Oeste', lat: 38.6, lng: -8.9 },
    ]);
    expect(e.get('estrada longa|setubal')?.whole).toEqual({ parish: 'Oeste', lat: null, lng: null });
  });

  it('reads the geocoder cache of the phone and ignores what is not an answer', () => {
    const text = JSON.stringify({ 'rua x 1, setúbal': [38.5, -8.9, '2900-001', 'Setúbal'], 'rua y 2': [38.6, -8.8, '', ''], mau: 'x', 'rua z': [1] });
    expect(parseGeocoderCache(text)).toEqual([
      { address: 'rua x 1, setúbal', lat: 38.5, lng: -8.9 },
      { address: 'rua y 2', lat: 38.6, lng: -8.8 },
    ]);
    expect(parseGeocoderCache('not json')).toEqual([]);
  });
});
