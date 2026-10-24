import { describe, expect, it } from 'vitest';
import { PlaceIndex, distanceKm } from '@/domain/advisor/places';
import { afterDropoffs, type AfterDropoff, type HistoryTrip } from '@/domain/advisor/history';
import { forecast, type Situation } from '@/domain/advisor/simulate';

// Fictional places around Cascais and Lisbon.
const places = new PlaceIndex([
  { cp7: '2750-001', lat: 38.6979, lng: -9.4215, freguesia: 'Cascais e Estoril', concelho: 'Cascais' },
  { cp7: '2765-001', lat: 38.7057, lng: -9.3977, freguesia: 'Cascais e Estoril', concelho: 'Cascais' },
  { cp7: '2645-001', lat: 38.7318, lng: -9.4307, freguesia: 'Alcabideche', concelho: 'Cascais' },
  { cp7: '1600-226', lat: 38.7531, lng: -9.1725, freguesia: 'São Domingos de Benfica', concelho: 'Lisboa' },
]);

describe('places', () => {
  it('measures distances in km around Lisbon', () => {
    const d = distanceKm({ lat: 38.6979, lng: -9.4215 }, { lat: 38.7057, lng: -9.3977 });
    expect(d).toBeGreaterThan(2.1);
    expect(d).toBeLessThan(2.3);
  });

  it('places a Bolt address by its postal code and a Uber drop-off by its GPS point', () => {
    expect(places.locate('Perto de Av. Marginal, Estoril 2765-001, Portugal', null)).toEqual({ lat: 38.7057, lng: -9.3977, freguesia: 'Cascais e Estoril' });
    // GPS a few hundred metres from Alcabideche's postal code, no code in the address.
    expect(places.locate('Rua X, Alcabideche, Portugal', { lat: 38.733, lng: -9.428 })).toEqual({ lat: 38.733, lng: -9.428, freguesia: 'Alcabideche' });
    expect(places.locate('Rua sem código', null)).toBeNull();
    expect(places.nearest({ lat: 40, lng: -8 })).toBeNull();
  });

  it('tells the parish of a GPS point from the parish boundaries when it has them, else from the nearest postal code', () => {
    const point = { lat: 38.733, lng: -9.428 };
    const withBoundaries = new PlaceIndex([{ cp7: '2645-001', lat: 38.7318, lng: -9.4307, freguesia: 'Alcabideche', concelho: 'Cascais' }]).useParishes((lat) => (lat > 38.7 ? 'Cascais e Estoril' : null));
    expect(withBoundaries.locate('Rua X, Cascais', point)?.freguesia).toBe('Cascais e Estoril');
    // outside every boundary: the nearest postal code decides, as before
    expect(withBoundaries.locate('Rua X, Cascais', { lat: 38.6, lng: -9.4 })?.freguesia ?? null).toBeNull();
    expect(places.locate('Rua X, Alcabideche, Portugal', point)?.freguesia).toBe('Alcabideche');
    // a postal code in the address still wins over the boundaries
    expect(withBoundaries.locate('Rua X, 2645-001 Alcabideche', point)?.freguesia).toBe('Alcabideche');
  });

  it('adds point and parish to each drop-off and to where the next trip ended', () => {
    const trip = (start: string, end: string, dropoff: string): HistoryTrip => ({
      platform: 'bolt',
      start: new Date(start),
      end: new Date(end),
      earningsCents: 800,
      distanceKm: 10,
      pickup: null,
      dropoff,
    });
    const after = afterDropoffs(
      [
        trip('2026-10-07T08:00:00Z', '2026-10-07T08:30:00Z', 'Rua A, 2750-001 Cascais, Portugal'),
        trip('2026-10-07T08:40:00Z', '2026-10-07T09:10:00Z', 'Rua B, 1600-226 Lisboa, Portugal'),
      ],
      60,
      null,
      places,
    );
    expect(after[0]).toMatchObject({ lat: 38.6979, lng: -9.4215, freguesia: 'Cascais e Estoril', next: { freguesia: 'São Domingos de Benfica' } });
  });
});

describe('street and parish levels in the forecast', () => {
  const drop = (lat: number, lng: number, freguesia: string, waitMin: number): AfterDropoff => ({
    zone: '2750',
    zoneLabel: 'Cascais',
    band: 'manha',
    day: 'util',
    season: 'escolar',
    lat,
    lng,
    freguesia,
    waitMin,
    next: { earningsCents: 900, durationMin: 20, distanceKm: 10, zone: '2750', zoneLabel: 'Cascais', platform: 'uber' },
  });
  // 8 drop-offs right at Cascais centre (long waits), 8 in Alcabideche, 4 km away (short waits).
  const hist = [...Array.from({ length: 8 }, () => drop(38.698, -9.4215, 'Cascais e Estoril', 40)), ...Array.from({ length: 8 }, () => drop(38.7318, -9.4307, 'Alcabideche', 3))];
  const at = (extra: Partial<Situation>): Situation => ({ zone: '2750', zoneLabel: 'Cascais', band: 'manha', day: 'util', season: 'escolar', ...extra });

  it('uses the drop-offs within 1 km of the point first', () => {
    const f = forecast(hist, at({ lat: 38.6979, lng: -9.4215, freguesia: 'Cascais e Estoril' }));
    expect(f.evidence).toEqual({ level: 'rua', samples: 8, far: false });
    expect(f.pWaitOver30).toBe(1);
  });

  it('falls back to the parish, then to the postal-code area', () => {
    const parish = forecast(hist, at({ freguesia: 'Alcabideche' }));
    expect(parish.evidence).toEqual({ level: 'freguesia', samples: 8, far: false });
    expect(parish.pWaitOver30).toBe(0);
    expect(forecast(hist, at({})).evidence).toEqual({ level: 'zona', samples: 16, far: false });
  });
});

describe('far from Lisbon', () => {
  it('counts a place as far from 25 km from central Lisbon', async () => {
    const { isFar, FAR_KM } = await import('@/domain/advisor/places');
    expect(FAR_KM).toBe(25);
    expect(isFar({ lat: 38.94, lng: -9.33 })).toBe(true); // Mafra, ~28 km
    expect(isFar({ lat: 38.52, lng: -8.89 })).toBe(true); // Setúbal, ~31 km
    expect(isFar({ lat: 38.7, lng: -9.42 })).toBe(false); // Cascais, ~24 km
    expect(isFar({ lat: 38.8, lng: -9.38 })).toBe(false); // Sintra, ~22 km
  });
});
