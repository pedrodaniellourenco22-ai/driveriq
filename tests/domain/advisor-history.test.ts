import { describe, expect, it } from 'vitest';
import { dayType, season, timeBand, zoneFromAddress } from '@/domain/advisor/zones';
import { afterDropoffs, statsByZone, type HistoryTrip } from '@/domain/advisor/history';

describe('zoneFromAddress', () => {
  it('reads the CP4 and the locality after the postal code (Uber style)', () => {
    expect(zoneFromAddress('R. Xavier de Araújo, 1600-226 Lisboa, Portugal')).toEqual({ cp4: '1600', label: 'Lisboa' });
    expect(zoneFromAddress('Rua do Bocage, 2815-686 Almada, PRT')).toEqual({ cp4: '2815', label: 'Almada' });
  });

  it('reads the locality before the postal code (Bolt style)', () => {
    expect(zoneFromAddress('Av Sintra, Casal de Cambra 2605-871, Portugal')).toEqual({ cp4: '2605', label: 'Casal de Cambra' });
  });

  it('normalises foreign spellings of Lisboa and returns null without a postal code', () => {
    expect(zoneFromAddress('Rua Actor Taborda, 1000-007 Lisbonne, PRT')?.label).toBe('Lisboa');
    expect(zoneFromAddress('Lisbon, Portugal')).toBeNull();
    expect(zoneFromAddress(null)).toBeNull();
  });
});

describe('time bands, day types and seasons', () => {
  it('maps hours to coarse bands', () => {
    expect([3, 7, 12, 15, 18, 22].map(timeBand)).toEqual(['madrugada', 'manha', 'almoco', 'tarde', 'final-tarde', 'noite']);
  });

  it('separates weekends and seasons', () => {
    expect(dayType(0)).toBe('fim-de-semana');
    expect(dayType(3)).toBe('util');
    expect(season(8, 10)).toBe('verao');
    expect(season(9, 20)).toBe('escolar');
    expect(season(12, 24)).toBe('natal');
  });
});

describe('afterDropoffs', () => {
  const trip = (platform: HistoryTrip['platform'], start: string, end: string, earningsCents: number, dropoff: string | null): HistoryTrip => ({
    platform,
    start: new Date(start),
    end: new Date(end),
    earningsCents,
    distanceKm: null,
    pickup: null,
    dropoff,
  });

  // Fictional session on a Wednesday in October (Lisbon = UTC+1).
  const trips = [
    trip('uber', '2026-10-07T08:00:00Z', '2026-10-07T08:20:00Z', 900, 'Rua A, 2780-100 Oeiras, Portugal'),
    trip('bolt', '2026-10-07T08:26:00Z', '2026-10-07T08:50:00Z', 1200, 'Rua B, 1600-200 Lisboa, Portugal'),
    trip('uber', '2026-10-07T08:48:00Z', '2026-10-07T09:10:00Z', 700, 'Rua C, 1600-300 Lisboa, Portugal'), // overlaps
    trip('uber', '2026-10-07T12:00:00Z', '2026-10-07T12:30:00Z', 1500, 'Rua D, 2780-400 Oeiras, Portugal'), // after a long break
  ];
  const after = afterDropoffs(trips);

  it('merges platforms in one timeline and measures the wait to the next trip', () => {
    expect(after[0]).toMatchObject({ zone: '2780', zoneLabel: 'Oeiras', waitMin: 6, band: 'manha', day: 'util', next: { earningsCents: 1200, platform: 'bolt', zone: '1600' } });
  });

  it('treats overlapping trips as zero wait', () => {
    expect(after[1]).toMatchObject({ zone: '1600', waitMin: 0, next: { platform: 'uber' } });
  });

  it('does not count long gaps as waiting (break or offline)', () => {
    expect(after).toHaveLength(2);
  });

  it('aggregates by zone', () => {
    const s = statsByZone(after);
    expect(s.map((z) => [z.zone, z.samples, z.medianWaitMin, z.shareWithin10Min])).toEqual([
      ['2780', 1, 6, 1],
      ['1600', 1, 0, 1],
    ]);
  });
});
