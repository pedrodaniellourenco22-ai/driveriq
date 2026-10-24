import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { describe, expect, it } from 'vitest';
import type { PostalPlace } from '@/domain/advisor/places';
import { CttStreets } from '../../scripts/ctt-streets';
import { lookup } from '../../scripts/ctt-table';

// A tiny CTT list: columns as in the real file (distrito, concelho, localidade, nome, cod_arteria, tipo, prep1, titulo, prep2, nome_arteria,
// local, troco, porta, cliente, cp4, cp3, desig).
const row = (cp: string, tipo: string, nome: string, troco = '') => `11,06,1,Lisboa,${nome.length}${cp},${tipo},,,,${nome},,${troco},,,${cp.slice(0, 4)},${cp.slice(5)},LISBOA`;
function ctt() {
  const dir = mkdtempSync(join(tmpdir(), 'ctt-'));
  writeFileSync(join(dir, 'concelhos.csv'), 'cod_distrito,cod_concelho,nome_concelho\n11,06,Lisboa\n');
  writeFileSync(
    join(dir, 'codigos_postais.csv'),
    ['header', row('1350-091', 'Rua', 'Correia Teles'), row('1350-092', 'Rua', 'Correia Teles'), // one street, two close postal codes, one parish
      row('1000-001', 'Avenida', 'da Liberdade', 'Impares de 1 a 99'), row('1250-002', 'Avenida', 'da Liberdade', 'Impares de 101 a 199'), // crosses parishes, by door number
      row('1500-001', 'Rua', 'Dos Mistérios'), row('1500-002', 'Rua', 'Dos Mistérios'), // one of two postal codes unknown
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
]);

describe('streets from the CTT list', () => {
  it('places a street whose postal codes are known, in one parish and close together', () => {
    const t = ctt().tables(known, new Set(['lisboa']));
    const hit = t.whole.get('rua correia teles|lisboa')!;
    expect(hit.freguesia).toBe('Estrela');
    expect(hit.lat).toBeCloseTo(38.7151, 4);
  });

  it('puts a street that crosses parishes by door number', () => {
    const t = ctt().tables(known, new Set(['lisboa']));
    expect(t.whole.has('avenida liberdade|lisboa')).toBe(false);
    expect(lookup(t, 'Av. da Liberdade 51, Lisboa', 'Lisboa')).toMatchObject({ freguesia: 'Santo António', how: 'número' });
    expect(lookup(t, 'Av. da Liberdade 151, Lisboa', 'Lisboa')).toMatchObject({ freguesia: 'Avenidas Novas', how: 'número' });
    expect(lookup(t, 'Av. da Liberdade 51, Lisboa', 'Lisboa')?.lat).toBeCloseTo(38.72, 4);
    // even numbers are not in these stretches, and without a number nothing is said
    expect(lookup(t, 'Av. da Liberdade 50, Lisboa', 'Lisboa')).toBeNull();
    expect(lookup(t, 'Av. da Liberdade, Lisboa', 'Lisboa')).toBeNull();
  });

  it('leaves a street out when too few of its postal codes have coordinates, unless half are enough', () => {
    expect(ctt().tables(known, new Set(['lisboa'])).whole.has('rua misterios|lisboa')).toBe(false);
    expect(ctt().tables(known, new Set(['lisboa']), { minKnownShare: 0.5 }).whole.get('rua misterios|lisboa')?.freguesia).toBe('Benfica');
  });

  it('keeps only the parish when the postal codes of a street are far apart', () => {
    const far = new Map(known);
    far.set('1350-092', place('1350-092', 38.73, -9.165, 'Estrela')); // 1.7 km away, same parish
    const strict = ctt().tables(far, new Set(['lisboa']));
    expect(strict.whole.has('rua correia teles|lisboa')).toBe(false);
    const loose = ctt().tables(far, new Set(['lisboa']), { parishOnlyWhenSpread: true });
    expect(loose.whole.get('rua correia teles|lisboa')).toMatchObject({ freguesia: 'Estrela', lat: null, lng: null });
  });
});
