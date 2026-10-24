import { describe, expect, it } from 'vitest';
import { dayType, season, timeBand, zoneFromAddress } from '@/domain/advisor/zones';
import { afterDropoffs, onCompleteDays, statsByZone, type HistoryTrip } from '@/domain/advisor/history';

describe('zoneFromAddress', () => {
  it('reads the CP4 and groups by municipality (Uber style)', () => {
    expect(zoneFromAddress('R. Xavier de Araújo, 1600-226 Lisboa, Portugal')).toEqual({ cp4: '1600', label: 'Lisboa', locality: 'Lisboa' });
    expect(zoneFromAddress('Rua do Bocage, 2815-686 Almada, PRT')).toEqual({ cp4: '2815', label: 'Almada', locality: 'Almada' });
  });

  it('reads the locality before the postal code (Bolt style) and maps it to its municipality', () => {
    expect(zoneFromAddress('Av Sintra, Casal de Cambra 2605-871, Portugal')).toEqual({ cp4: '2605', label: 'Sintra', locality: 'Casal de Cambra' });
  });

  it('groups small places by municipality using the postal code', () => {
    expect(zoneFromAddress('Rua X, 2620-001 Olival Basto, PT')?.label).toBe('Odivelas');
    expect(zoneFromAddress('Rua Y, 1495-001 Algés, PT')?.label).toBe('Oeiras');
    expect(zoneFromAddress('Rua Z, 2775-001 Carcavelos, PT')?.label).toBe('Cascais');
    expect(zoneFromAddress('Rua W, 2650-186 Amadora, PT')?.label).toBe('Amadora');
    expect(zoneFromAddress('Rua V, 2635-001 Rio de Mouro, PT')?.label).toBe('Sintra');
    expect(zoneFromAddress('Rua U, 2645-001 Alcabideche, PT')?.label).toBe('Cascais');
    expect(zoneFromAddress('Rua T, 2710-517 Sintra, PT')?.label).toBe('Sintra');
    expect(zoneFromAddress('Rua S, 2725-001 Mem Martins, PT')?.label).toBe('Sintra');
    expect(zoneFromAddress('Rua R, 2720-413 Amadora, PT')?.label).toBe('Amadora');
    expect(zoneFromAddress('Rua Q, 2660-001 Santo Antão do Tojal, PT')?.label).toBe('Loures');
    expect(zoneFromAddress('Rua P, 2665-001 Malveira, PT')?.label).toBe('Mafra');
  });

  it('handles short codes and addresses without a code', () => {
    expect(zoneFromAddress('Avenida de Brasília, 1350 Lisbon, PRT')).toEqual({ cp4: '1350', label: 'Lisboa', locality: 'Lisboa' });
    expect(zoneFromAddress('Rua Romulo de Carvalho, Queluz, Portugal')).toEqual({ cp4: 'nome:Queluz', label: 'Sintra', locality: 'Queluz' });
  });

  it('normalises foreign spellings of Lisboa and returns null without enough information', () => {
    expect(zoneFromAddress('Rua Actor Taborda, 1000-007 Lisbonne, PRT')?.label).toBe('Lisboa');
    expect(zoneFromAddress('Lisbon, Portugal')).toBeNull();
    expect(zoneFromAddress('Rua Romulo de Carvalho, Queluz, Португалија')?.label).toBe('Sintra');
    expect(zoneFromAddress('Av. da Liberdade, Lisboa, Portogallo')?.label).toBe('Lisboa');
    expect(zoneFromAddress(null)).toBeNull();
    // Bolt writes the airport with no municipality.
    expect(zoneFromAddress('Terminal 1 - Partidas - Kiss&Fly, Aeroporto de Lisboa (LIS)')?.label).toBe('Lisboa');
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

  it('treats the longest midday stop of 30+ min as lunch, not waiting', () => {
    // Wednesday: drop-off 13:00 in Odivelas, next trip 13:45 (45 min, under the 60-min limit).
    const day = [
      trip('uber', '2026-10-07T11:40:00Z', '2026-10-07T12:00:00Z', 800, 'Rua E, 2675-300 Odivelas, Portugal'),
      trip('bolt', '2026-10-07T12:45:00Z', '2026-10-07T13:05:00Z', 900, 'Rua F, 1600-100 Lisboa, Portugal'),
      trip('uber', '2026-10-07T13:40:00Z', '2026-10-07T14:00:00Z', 700, 'Rua G, 1600-100 Lisboa, Portugal'),
      trip('uber', '2026-10-07T14:10:00Z', '2026-10-07T14:30:00Z', 600, 'Rua H, 1600-100 Lisboa, Portugal'),
    ];
    const kept = afterDropoffs(day);
    // The 45-min stop at 13:00 is lunch; the 35-min one at 14:05 is the second longest, so it is waiting.
    expect(kept.map((a) => [a.zoneLabel, a.waitMin])).toEqual([
      ['Lisboa', 35],
      ['Lisboa', 10],
    ]);
    expect(afterDropoffs(day, 60, null)).toHaveLength(3);
  });

  it('records what really came in the hour after each drop-off, or null when the driver stopped', () => {
    const day = [
      trip('uber', '2026-10-07T08:00:00Z', '2026-10-07T08:20:00Z', 700, 'Rua A, 2780-100 Oeiras, Portugal'),
      trip('bolt', '2026-10-07T08:30:00Z', '2026-10-07T08:50:00Z', 900, 'Rua B, 1600-200 Lisboa, Portugal'),
      trip('uber', '2026-10-07T09:00:00Z', '2026-10-07T09:30:00Z', 800, 'Rua C, 1600-300 Lisboa, Portugal'),
      trip('uber', '2026-10-07T09:40:00Z', '2026-10-07T10:00:00Z', 500, 'Rua D, 1600-300 Lisboa, Portugal'),
    ];
    const after = afterDropoffs(day, 60, null);
    // From 08:20: the trips started before 09:20 paid 9 € + 8 €.
    expect(after[0].nextHour).toEqual({ cents: 1700, km: 0, trips: 2 });
    // From 09:30 the day ends at 10:00, inside the hour: no full hour to measure.
    expect(after[2].nextHour).toBeNull();
  });

  it('keeps only days where every platform history is complete', () => {
    const kept = onCompleteDays(trips, [{ from: '2026-10-06', to: '2026-10-06' }]);
    expect(kept).toHaveLength(0);
    expect(onCompleteDays(trips, [{ from: '2026-10-07', to: '2026-10-07' }])).toHaveLength(4);
    expect(onCompleteDays(trips, [])).toHaveLength(4);
  });

  it('aggregates by zone', () => {
    const s = statsByZone(after);
    expect(s.map((z) => [z.zone, z.samples, z.medianWaitMin, z.shareWithin10Min])).toEqual([
      ['2780', 1, 6, 1],
      ['1600', 1, 0, 1],
    ]);
  });
});
