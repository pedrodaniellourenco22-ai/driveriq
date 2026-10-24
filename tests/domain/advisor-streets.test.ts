import { describe, expect, it } from 'vitest';
import type { PostalPlace } from '@/domain/advisor/places';
import { StreetIndex, normalizeStreet, parseStreet, streetKey } from '@/domain/advisor/streets';

// The same literals are checked by the Kotlin copy (StreetsTest.kt): both must give the same words.
describe('street names', () => {
  it('turns abbreviations and noise into one form', () => {
    expect(normalizeStreet('R. Dr. Júlio de Matos 12')).toBe('rua doutor julio matos');
    expect(normalizeStreet('Av. Nossa Sra. do Rosario')).toBe('avenida nossa senhora rosario');
    expect(normalizeStreet('R. S. João de Deus')).toBe('rua sao joao deus');
    expect(normalizeStreet('R. Q.ta da Ladeira')).toBe('rua quinta ladeira');
    expect(normalizeStreet('R. Cmte. Augusto Castilho')).toBe('rua comandante augusto castilho');
    expect(normalizeStreet('R. Maj. Neutel de Abreu')).toBe('rua major neutel abreu');
  });

  it('knows the abbreviations Bolt uses for the type of street', () => {
    expect(normalizeStreet('PCT de Canquelifá')).toBe('praceta canquelifa');
    expect(normalizeStreet('Az Lameiros')).toBe('azinhaga lameiros');
    expect(normalizeStreet('Br Gen Afonso Botelho')).toBe('bairro general afonso botelho');
    expect(normalizeStreet('Imp Joaquim Eleutério Gaspar Gomes')).toBe('impasse joaquim eleuterio gaspar gomes');
    expect(normalizeStreet('Cpo Grande')).toBe('campo grande');
  });

  it('reads the street and number from the first part of an address', () => {
    expect(parseStreet('Rua Correia Teles 36, Lisboa')).toEqual({ street: 'rua correia teles', number: 36 });
    expect(parseStreet('Av. Cruzeiro Seixas, 5 e 7, Loja 30 / Piso 0, 2650 Amadora, PT')).toEqual({ street: 'avenida cruzeiro seixas', number: null });
    expect(streetKey('Rua Correia Teles 36, Lisboa', 'Lisboa')).toBe('rua correia teles|lisboa');
  });

  it('cuts a door number with a letter off the name ("36A")', () => {
    expect(parseStreet('Rua Correia Teles 36A, Lisboa')).toEqual({ street: 'rua correia teles', number: 36 });
    expect(parseStreet('R. Correia Teles 36 B, Lisboa')).toEqual({ street: 'rua correia teles', number: 36 });
  });

  it('refuses what is not a street', () => {
    expect(parseStreet('Lisbon, Portugal')).toBeNull();
    expect(parseStreet('N10, 2900 Setúbal, PRT')).toBeNull();
    expect(parseStreet('2840 Seixal')).toBeNull();
    expect(parseStreet(null)).toBeNull();
  });
});

describe('placing a street for sure', () => {
  const place = (cp7: string, lat: number, lng: number, freguesia: string, concelho = 'Lisboa'): PostalPlace => ({ cp7, lat, lng, freguesia, concelho });
  const places = [
    place('1350-100', 38.7150, -9.1650, 'Estrela'),
    place('1350-101', 38.7155, -9.1655, 'Estrela'),
    place('1250-200', 38.7200, -9.1500, 'Santo António'),
    place('1200-300', 38.7100, -9.1400, 'Misericórdia'),
  ];
  const seen = (index: StreetIndex, address: string, times: number) => {
    for (let i = 0; i < times; i++) index.addHistory(address);
  };

  it('places a street with one postal code seen often enough', () => {
    const index = new StreetIndex(places);
    seen(index, 'Rua Correia Teles 1, 1350-100 Lisboa, Portugal', 4);
    expect(index.resolve('Rua Correia Teles 36, Lisboa', 'Lisboa')).toMatchObject({ freguesia: 'Estrela', lat: 38.715, lng: -9.165, support: 4 });
    // another municipality with the same street name is another street
    expect(index.resolve('Rua Correia Teles 36, Sintra', 'Sintra')).toBeNull();
  });

  it('says nothing when it has seen the street too few times', () => {
    const index = new StreetIndex(places);
    seen(index, 'Rua Correia Teles 1, 1350-100 Lisboa, Portugal', 3);
    expect(index.resolve('Rua Correia Teles 36, Lisboa', 'Lisboa')).toBeNull();
  });

  it('counts the street list of a postal code as one more sighting', () => {
    const index = new StreetIndex(places);
    seen(index, 'Rua Correia Teles 1, 1350-100 Lisboa, Portugal', 3);
    index.addListed('1350-100', 'RUA CORREIA TELES');
    expect(index.resolve('Rua Correia Teles 36, Lisboa', 'Lisboa')?.freguesia).toBe('Estrela');
  });

  it('says nothing when the street runs through two parishes', () => {
    const index = new StreetIndex(places);
    seen(index, 'Rua Nova 1, 1350-100 Lisboa, Portugal', 5);
    seen(index, 'Rua Nova 90, 1250-200 Lisboa, Portugal', 5);
    expect(index.resolve('Rua Nova 5, Lisboa', 'Lisboa')).toBeNull();
  });

  it('places a plain street with several close postal codes in one parish, but not an avenue', () => {
    const index = new StreetIndex(places);
    seen(index, 'Rua Longa 1, 1350-100 Lisboa, Portugal', 3);
    seen(index, 'Rua Longa 50, 1350-101 Lisboa, Portugal', 3);
    seen(index, 'Avenida Larga 1, 1350-100 Lisboa, Portugal', 3);
    seen(index, 'Avenida Larga 50, 1350-101 Lisboa, Portugal', 3);
    const r = index.resolve('Rua Longa 20, Lisboa', 'Lisboa');
    expect(r?.freguesia).toBe('Estrela');
    expect(r?.lat).toBeCloseTo(38.71525, 5);
    expect(index.resolve('Avenida Larga 20, Lisboa', 'Lisboa')).toBeNull();
  });

  it('exports the table of what it can place', () => {
    const index = new StreetIndex(places);
    seen(index, 'Rua Correia Teles 1, 1350-100 Lisboa, Portugal', 4);
    seen(index, 'Rua Nova 1, 1350-100 Lisboa, Portugal', 1);
    expect(index.table()).toEqual([['rua correia teles|lisboa', 'Estrela', 38.715, -9.165]]);
  });
});
