// Cross-user isolation: user B must never read, change or delete user A's data,
// and must never attach their records to A's vehicles, shifts, platforms or imports.

import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { prisma } from '@/lib/prisma';
import { VehiclesRepository } from '@/server/db/vehicles-repository';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { TripsRepository } from '@/server/db/trips-repository';
import { CostItemsRepository } from '@/server/db/cost-items-repository';
import { OwnershipError } from '@/server/db/ownership';

let userA: string;
let userB: string;
let vehicleA: string;
let shiftA: string;
let tripA: string;
let costA: string;
let platformA: string;
let batchA: string;

async function createUser(email: string) {
  const user = await prisma.user.create({
    data: { email, passwordHash: 'not-a-real-hash', platforms: { create: [{ name: 'Uber' }] } },
    include: { platforms: true },
  });
  return user;
}

beforeAll(async () => {
  const a = await createUser(`a-${Date.now()}@test.local`);
  const b = await createUser(`b-${Date.now()}@test.local`);
  userA = a.id;
  userB = b.id;
  platformA = a.platforms[0].id;

  vehicleA = (await new VehiclesRepository(userA).create({ name: 'Carro A', fuelType: 'electric' })).id;
  shiftA = (await new ShiftsRepository(userA).create({ vehicleId: vehicleA, startedAt: new Date() })).id;
  batchA = (await prisma.importBatch.create({ data: { userId: userA, filename: 'a.csv' } })).id;
  tripA = (
    await new TripsRepository(userA).create({
      shiftId: shiftA,
      platformId: platformA,
      importBatchId: batchA,
      startedAt: new Date(),
      grossFareCents: 1250,
    })
  ).id;
  costA = (
    await new CostItemsRepository(userA).create({
      vehicleId: vehicleA,
      category: 'seguro',
      costKind: 'fixed',
      amountCents: 9000,
      period: 'per_month',
    })
  ).id;
});

afterAll(async () => {
  await prisma.user.deleteMany({ where: { id: { in: [userA, userB] } } });
  await prisma.$disconnect();
});

describe('repositories refuse to run without a user', () => {
  it('throws when constructed with an empty userId', () => {
    expect(() => new VehiclesRepository('')).toThrow();
    expect(() => new ShiftsRepository('')).toThrow();
    expect(() => new TripsRepository('')).toThrow();
    expect(() => new CostItemsRepository('')).toThrow();
  });
});

describe('user B cannot read user A data', () => {
  it('vehicles', async () => {
    const repo = new VehiclesRepository(userB);
    expect(await repo.findById(vehicleA)).toBeNull();
    expect((await repo.findAll()).map((v) => v.id)).not.toContain(vehicleA);
  });

  it('shifts', async () => {
    const repo = new ShiftsRepository(userB);
    expect(await repo.findById(shiftA)).toBeNull();
    expect((await repo.findAll()).map((s) => s.id)).not.toContain(shiftA);
  });

  it('trips', async () => {
    const repo = new TripsRepository(userB);
    expect(await repo.findById(tripA)).toBeNull();
    expect((await repo.findAll()).map((t) => t.id)).not.toContain(tripA);
  });

  it('cost items', async () => {
    const repo = new CostItemsRepository(userB);
    expect(await repo.findById(costA)).toBeNull();
    expect((await repo.findAll()).map((c) => c.id)).not.toContain(costA);
  });
});

describe('user B cannot modify or delete user A data', () => {
  it('vehicles', async () => {
    const repo = new VehiclesRepository(userB);
    expect(await repo.update(vehicleA, { name: 'hacked' })).toBeNull();
    expect(await repo.delete(vehicleA)).toBe(false);
    const still = await new VehiclesRepository(userA).findById(vehicleA);
    expect(still?.name).toBe('Carro A');
  });

  it('shifts', async () => {
    const repo = new ShiftsRepository(userB);
    expect(await repo.update(shiftA, { notes: 'hacked' })).toBeNull();
    expect(await repo.delete(shiftA)).toBe(false);
    expect((await new ShiftsRepository(userA).findById(shiftA))?.notes).toBeNull();
  });

  it('trips', async () => {
    const repo = new TripsRepository(userB);
    expect(await repo.update(tripA, { grossFareCents: 1 })).toBeNull();
    expect(await repo.delete(tripA)).toBe(false);
    expect((await new TripsRepository(userA).findById(tripA))?.grossFareCents).toBe(1250);
  });

  it('cost items', async () => {
    const repo = new CostItemsRepository(userB);
    expect(await repo.update(costA, { amountCents: 1 })).toBeNull();
    expect(await repo.delete(costA)).toBe(false);
    expect((await new CostItemsRepository(userA).findById(costA))?.amountCents).toBe(9000);
  });
});

describe('user B cannot attach records to user A data', () => {
  it('a shift cannot use A\'s vehicle', async () => {
    await expect(
      new ShiftsRepository(userB).create({ vehicleId: vehicleA, startedAt: new Date() }),
    ).rejects.toBeInstanceOf(OwnershipError);
  });

  it('a trip cannot use A\'s shift, platform or import batch', async () => {
    const repo = new TripsRepository(userB);
    await expect(repo.create({ shiftId: shiftA, startedAt: new Date() })).rejects.toBeInstanceOf(OwnershipError);
    await expect(repo.create({ platformId: platformA, startedAt: new Date() })).rejects.toBeInstanceOf(OwnershipError);
    await expect(repo.create({ importBatchId: batchA, startedAt: new Date() })).rejects.toBeInstanceOf(OwnershipError);
  });

  it('a cost item cannot use A\'s vehicle', async () => {
    await expect(
      new CostItemsRepository(userB).create({
        vehicleId: vehicleA,
        category: 'seguro',
        costKind: 'fixed',
        amountCents: 100,
        period: 'per_month',
      }),
    ).rejects.toBeInstanceOf(OwnershipError);
  });

  it('B cannot move their own trip into A\'s shift via update', async () => {
    const repo = new TripsRepository(userB);
    const own = await repo.create({ startedAt: new Date() });
    await expect(repo.update(own.id, { shiftId: shiftA })).rejects.toBeInstanceOf(OwnershipError);
  });
});

describe('deleting a user removes all of their data (RGPD)', () => {
  it('cascades to trips and cost items', async () => {
    const c = await createUser(`c-${Date.now()}@test.local`);
    await new TripsRepository(c.id).create({ startedAt: new Date() });
    await new CostItemsRepository(c.id).create({ category: 'x', costKind: 'variable', amountCents: 1, period: 'one_off' });
    await prisma.user.delete({ where: { id: c.id } });
    expect(await prisma.trip.count({ where: { userId: c.id } })).toBe(0);
    expect(await prisma.costItem.count({ where: { userId: c.id } })).toBe(0);
  });
});
