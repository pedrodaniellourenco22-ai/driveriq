import { describe, expect, it } from 'vitest';
import { ParishIndex, type ParishBoundaries } from '@/domain/advisor/parishes';

// Squares as [lng, lat] rings.
const square = (lat0: number, lat1: number, lng0: number, lng1: number) => [[lng0, lat0], [lng1, lat0], [lng1, lat1], [lng0, lat1], [lng0, lat0]];

const data: ParishBoundaries = {
  Lisboa: [
    { nome: 'Oeste', polygons: [[square(38.7, 38.72, -9.2, -9.18)]] },
    { nome: 'Este', polygons: [[square(38.7, 38.72, -9.18, -9.16)]] },
    // a parish with a hole (an enclave that belongs to the next one) and a second part
    { nome: 'Anel', polygons: [[square(38.8, 38.9, -9.2, -9.1), square(38.83, 38.87, -9.17, -9.13)], [square(38.6, 38.62, -9.2, -9.18)]] },
    { nome: 'Enclave', polygons: [[square(38.83, 38.87, -9.17, -9.13)]] },
  ],
  Oeiras: [{ nome: 'Grande', polygons: [[square(38.65, 38.95, -9.3, -9.0)]] }],
};

describe('ParishIndex', () => {
  const index = new ParishIndex(data);

  it('says which parish a point is in', () => {
    expect(index.at(38.71, -9.19)).toEqual({ freguesia: 'Oeste', concelho: 'Lisboa' });
    expect(index.at(38.71, -9.17)).toEqual({ freguesia: 'Este', concelho: 'Lisboa' });
  });

  it('says nothing outside every boundary', () => {
    expect(index.at(38.75, -9.5)).toBeNull();
    expect(index.at(39.5, -9.19)).toBeNull();
  });

  it('a hole belongs to whatever fills it, and the parts of one parish are all the parish', () => {
    expect(index.at(38.85, -9.15)?.freguesia).toBe('Enclave');
    expect(index.at(38.81, -9.19)?.freguesia).toBe('Anel');
    expect(index.at(38.61, -9.19)?.freguesia).toBe('Anel');
  });

  it('where two boundaries overlap, the smaller wins', () => {
    expect(index.at(38.71, -9.19)?.freguesia).toBe('Oeste'); // inside the big Oeiras square too
    expect(index.at(38.9, -9.25)?.freguesia).toBe('Grande');
  });
});
