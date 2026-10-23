import { describe, expect, it } from 'vitest';
import { lisbonInstant, mapBolt, mapUber } from '@/importers/history/map';
import { resolveTripValue } from '@/domain/trips/value';

describe('lisbonInstant', () => {
  it('handles summer and winter time', () => {
    expect(lisbonInstant('2026-09-27', '16:39').toISOString()).toBe('2026-09-27T15:39:00.000Z');
    expect(lisbonInstant('2026-11-10', '16:39').toISOString()).toBe('2026-11-10T16:39:00.000Z');
  });
});

describe('mapBolt', () => {
  // Fictional row shaped like a Bolt detail screen.
  const row = {
    date: '2026-09-27',
    startTime: '16:39',
    pickupTime: '16:43',
    dropoffTime: '17:29',
    distanceKm: 34.2,
    durationMin: 46,
    receivedCents: 2286,
    baseFareCents: 2359,
    tollCents: 340,
    tipCents: null,
    commissionCents: -413,
    pickup: 'Rua A, 1000-001 Lisboa',
    dropoff: 'Rua B, 1250-147 Lisboa',
  };
  const t = mapBolt(row);

  it('excludes the toll reimbursement from Recebido and keeps it apart', () => {
    expect(t.netReceivedCents).toBe(1946);
    expect(t.tollsCents).toBe(340);
  });

  it('stores base fare and commission so the values add up', () => {
    expect(t.grossFareCents).toBe(2359);
    expect(t.platformFeeCents).toBe(413);
    expect(resolveTripValue(t).inconsistent).toBe(false);
  });

  it('uses the real drop-off time and handles trips past midnight', () => {
    expect(t.endedAt?.toISOString()).toBe('2026-09-27T16:29:00.000Z');
    const late = mapBolt({ ...row, startTime: '23:50', dropoffTime: '00:20' });
    expect(late.endedAt!.getTime() - late.startedAt.getTime()).toBe(30 * 60_000);
  });

  it('excludes tips from Recebido', () => {
    expect(mapBolt({ ...row, receivedCents: 2486, tipCents: 200 }).netReceivedCents).toBe(1946);
  });

  it('gives the same external reference for the same trip (deduplication)', () => {
    expect(mapBolt(row).externalRef).toBe(t.externalRef);
    expect(mapBolt({ ...row, startTime: '16:40' }).externalRef).not.toBe(t.externalRef);
  });
});

describe('mapUber', () => {
  const row = {
    date: '2026-09-27',
    startTime: '12:11',
    receivedCents: 1284,
    durationSec: 34 * 60,
    distanceKm: 20.8,
    tollCents: 225,
    tipCents: null,
    pickup: 'Rua C, 2815-686 Almada',
    dropoff: 'Terminal 1, 1700-111 Lisboa',
  };
  const t = mapUber(row);

  it('derives the end from start + duration and keeps distance in metres', () => {
    expect(t.endedAt!.getTime() - t.startedAt.getTime()).toBe(34 * 60_000);
    expect(t.distanceM).toBe(20800);
  });

  it('keeps the listed value as Recebido (it already excludes the toll) and leaves gross/commission unknown', () => {
    expect(t.netReceivedCents).toBe(1284);
    expect(t.tollsCents).toBe(225);
    expect(mapUber({ ...row, tipCents: 100, receivedCents: 1384 }).netReceivedCents).toBe(1284);
    expect(t.grossFareCents).toBeNull();
    expect(t.platformFeeCents).toBeNull();
  });

  it('keeps pickup and drop-off coordinates when collected', () => {
    const c = mapUber({ ...row, pickupLat: 38.64, pickupLng: -9.18, dropoffLat: 38.77, dropoffLng: -9.13 });
    expect([c.originLat, c.originLng, c.destLat, c.destLng]).toEqual([38.64, -9.18, 38.77, -9.13]);
    expect(t.destLat).toBeNull();
  });

  it('keeps the original screen values', () => {
    expect(t.originalValues).toMatchObject({ receivedCents: 1284, tollCents: 225 });
  });
});
