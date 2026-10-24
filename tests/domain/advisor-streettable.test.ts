import { describe, expect, it } from 'vitest';
import { decodeEntry, encodeEntry, filterByTrip, resolveEntry, type StreetEntry } from '@/domain/advisor/streettable';

const parishes = ['Estrela', 'Campo de Ourique', 'Santo António', 'Avenidas Novas', 'Benfica'];
const idx = (p: string) => parishes.indexOf(p);

describe('the street table', () => {
  it('keeps what it is given through its compact text', () => {
    const e: StreetEntry = {
      whole: { parish: 'Estrela', lat: 38.7151, lng: -9.1651 },
      set: [{ parish: 'Estrela', lat: null, lng: null }, { parish: 'Benfica', lat: 38.75, lng: -9.2 }],
      stretches: [{ parity: 'I', from: 1, to: 99, parish: 'Santo António', lat: 38.72, lng: -9.14 }],
    };
    const text = encodeEntry(e, idx);
    expect(text).toBe('W,0:38.7151:-9.1651#S,0::;4:38.75:-9.2#N,I:1:99:2:38.72:-9.14');
    expect(decodeEntry(text, parishes)).toEqual(e);
  });

  it('a street in one parish gives it, with a point when it has one', () => {
    expect(resolveEntry({ whole: { parish: 'Estrela', lat: 38.7, lng: -9.1 } }, null)).toEqual({ how: 'rua', candidates: [{ parish: 'Estrela', lat: 38.7, lng: -9.1 }] });
    expect(resolveEntry({ whole: { parish: 'Estrela', lat: null, lng: null } }, 5)?.how).toBe('freguesia');
  });

  it('a street in several parishes gives all of them; the door number picks the stretch', () => {
    const e: StreetEntry = {
      set: [{ parish: 'Santo António', lat: 38.72, lng: -9.14 }, { parish: 'Avenidas Novas', lat: 38.74, lng: -9.15 }],
      stretches: [
        { parity: 'I', from: 1, to: 99, parish: 'Santo António', lat: 38.72, lng: -9.14 },
        { parity: 'I', from: 101, to: 199, parish: 'Avenidas Novas', lat: 38.74, lng: -9.15 },
      ],
    };
    expect(resolveEntry(e, null)?.how).toBe('candidatas');
    expect(resolveEntry(e, null)?.candidates).toHaveLength(2);
    expect(resolveEntry(e, 51)).toEqual({ how: 'numero', candidates: [{ parish: 'Santo António', lat: 38.72, lng: -9.14 }] });
    expect(resolveEntry(e, 151)?.candidates[0].parish).toBe('Avenidas Novas');
    // an even number is in no odd stretch: back to the set
    expect(resolveEntry(e, 50)?.how).toBe('candidatas');
  });

  it('two stretches of one parish far apart give the parish without a point', () => {
    const e: StreetEntry = { stretches: [
      { parity: 'A', from: 1, to: 50, parish: 'Estrela', lat: 38.7, lng: -9.1 },
      { parity: 'A', from: 1, to: 50, parish: 'Estrela', lat: 38.72, lng: -9.12 },
    ] };
    expect(resolveEntry(e, 10)).toEqual({ how: 'numero', candidates: [{ parish: 'Estrela', lat: null, lng: null }] });
  });

  it('rules out the parishes farther from the pickup than the trip is long, never all of them', () => {
    const cands = [
      { parish: 'Estrela', lat: 38.715, lng: -9.165 },
      { parish: 'Benfica', lat: 38.75, lng: -9.2 },
      { parish: 'Alvalade', lat: null, lng: null },
    ];
    const from = { lat: 38.716, lng: -9.163 };
    expect(filterByTrip(cands, from, 1.5).map((c) => c.parish)).toEqual(['Estrela', 'Alvalade']); // Benfica is 5 km away
    expect(filterByTrip(cands, from, 15)).toEqual(cands);
    // all the parishes with a point are too far: the one with no point is the only one left
    expect(filterByTrip(cands, { lat: 38, lng: -8 }, 0.01).map((c) => c.parish)).toEqual(['Alvalade']);
    // all of them have a point and all are too far: nothing is ruled out
    expect(filterByTrip(cands.slice(0, 2), { lat: 38, lng: -8 }, 0.01)).toEqual(cands.slice(0, 2));
    expect(filterByTrip(cands, null, 1)).toEqual(cands);
    expect(filterByTrip([cands[0]], from, 0.001)).toEqual([cands[0]]);
  });
});
