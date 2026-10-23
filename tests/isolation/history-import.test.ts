import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { prisma } from '@/lib/prisma';
import { importHistory } from '@/server/import/history-import';
import { mapBolt, mapUber } from '@/importers/history/map';

let userA: string;
let userB: string;

// Fictional rows.
const bolt = mapBolt({
  date: '2026-09-20', startTime: '10:00', pickupTime: '10:04', dropoffTime: '10:30', distanceKm: 9, durationMin: 26,
  receivedCents: 1000, baseFareCents: 1200, tollCents: null, tipCents: null, commissionCents: -200,
  pickup: 'Rua X, 1000-001 Lisboa', dropoff: 'Rua Y, 2780-001 Oeiras',
});
const uber = mapUber({
  date: '2026-09-20', startTime: '11:00', receivedCents: 800, durationSec: 900, distanceKm: 6,
  tollCents: null, tipCents: null, pickup: 'Rua Y, 2780-001 Oeiras', dropoff: 'Rua Z, 1600-001 Lisboa',
});

beforeAll(async () => {
  const s = Date.now();
  userA = (await prisma.user.create({ data: { email: `imp-a-${s}@test.local`, passwordHash: 'x' } })).id;
  userB = (await prisma.user.create({ data: { email: `imp-b-${s}@test.local`, passwordHash: 'x' } })).id;
});

afterAll(async () => {
  await prisma.user.deleteMany({ where: { id: { in: [userA, userB] } } });
  await prisma.$disconnect();
});

describe('importHistory', () => {
  it('imports trips as real, imported records with platforms', async () => {
    const r = await importHistory(userA, 'test.json', [bolt, uber]);
    expect(r).toMatchObject({ imported: 2, skippedDuplicates: 0 });
    const trips = await prisma.trip.findMany({ where: { userId: userA }, include: { platform: true }, orderBy: { startedAt: 'asc' } });
    expect(trips.map((t) => [t.platform?.name, t.source, t.isDemo, t.netReceivedCents])).toEqual([
      ['Bolt', 'imported', false, 1000],
      ['Uber', 'imported', false, 800],
    ]);
  });

  it('skips trips already imported instead of duplicating them', async () => {
    const r = await importHistory(userA, 'again.json', [bolt, uber]);
    expect(r).toMatchObject({ imported: 0, skippedDuplicates: 2 });
    expect(await prisma.trip.count({ where: { userId: userA } })).toBe(2);
  });

  it("another user's import is independent and does not see A's trips", async () => {
    const r = await importHistory(userB, 'b.json', [bolt]);
    expect(r).toMatchObject({ imported: 1, skippedDuplicates: 0 });
    expect(await prisma.trip.count({ where: { userId: userA } })).toBe(2);
    expect(await prisma.trip.count({ where: { userId: userB } })).toBe(1);
  });
});
