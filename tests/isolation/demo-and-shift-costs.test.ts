// DEMO data stays separate from real data, and shift costs follow the same
// isolation rules as the other repositories.

import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { prisma } from '@/lib/prisma';
import { DemoService } from '@/server/demo/demo-service';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { TripsRepository } from '@/server/db/trips-repository';
import { ShiftCostsRepository } from '@/server/db/shift-costs-repository';
import { VehiclesRepository } from '@/server/db/vehicles-repository';
import { OwnershipError } from '@/server/db/ownership';

let userA: string;
let userB: string;
let realShiftA: string;
let realTripA: string;

beforeAll(async () => {
  const stamp = Date.now();
  userA = (await prisma.user.create({ data: { email: `demo-a-${stamp}@test.local`, passwordHash: 'x' } })).id;
  userB = (await prisma.user.create({ data: { email: `demo-b-${stamp}@test.local`, passwordHash: 'x' } })).id;
  realShiftA = (await new ShiftsRepository(userA).create({ startedAt: new Date() })).id;
  realTripA = (await new TripsRepository(userA).create({ shiftId: realShiftA, startedAt: new Date(), grossFareCents: 1000 })).id;
});

afterAll(async () => {
  await prisma.user.deleteMany({ where: { id: { in: [userA, userB] } } });
  await prisma.$disconnect();
});

describe('DEMO data', () => {
  it('is loaded flagged as DEMO and leaves real records untouched', async () => {
    const demo = new DemoService(userA);
    await demo.load(new Date('2026-10-23T12:00:00Z'));

    expect(await demo.hasDemo()).toBe(true);
    const demoTrips = await prisma.trip.count({ where: { userId: userA, isDemo: true } });
    expect(demoTrips).toBeGreaterThan(20);

    const real = await prisma.trip.findMany({ where: { userId: userA, isDemo: false } });
    expect(real.map((t) => t.id)).toEqual([realTripA]);
  });

  it('every DEMO trip, shift, cost and vehicle is flagged', async () => {
    const where = { userId: userA, isDemo: false };
    expect(await prisma.vehicle.count({ where })).toBe(0);
    expect(await prisma.costItem.count({ where })).toBe(0);
    expect(await prisma.shiftCost.count({ where })).toBe(0);
    expect(await prisma.shift.count({ where })).toBe(1); // the real one
  });

  it('a real trip cannot be attached to a DEMO shift', async () => {
    const demoShift = await prisma.shift.findFirst({ where: { userId: userA, isDemo: true } });
    await expect(
      new TripsRepository(userA).create({ shiftId: demoShift!.id, startedAt: new Date() }),
    ).rejects.toBeInstanceOf(OwnershipError);
  });

  it('a real shift cannot use the DEMO vehicle', async () => {
    const demoVehicle = await prisma.vehicle.findFirst({ where: { userId: userA, isDemo: true } });
    await expect(
      new ShiftsRepository(userA).create({ vehicleId: demoVehicle!.id, startedAt: new Date() }),
    ).rejects.toBeInstanceOf(OwnershipError);
  });

  it('filters keep real and DEMO lists apart', async () => {
    const realOnly = await new ShiftsRepository(userA).findAll({ demo: false });
    expect(realOnly.every((s) => !s.isDemo)).toBe(true);
    const demoOnly = await new TripsRepository(userA).findAll({ demo: true });
    expect(demoOnly.length).toBeGreaterThan(0);
    expect(demoOnly.every((t) => t.isDemo)).toBe(true);
    expect(await new VehiclesRepository(userA).findAll({ demo: false })).toHaveLength(0);
  });

  it("another user's clear does not touch A's DEMO data", async () => {
    await new DemoService(userB).clear();
    expect(await new DemoService(userA).hasDemo()).toBe(true);
  });

  it('clear removes all DEMO rows and keeps the real ones', async () => {
    await new DemoService(userA).clear();
    const where = { userId: userA, isDemo: true };
    for (const n of await Promise.all([
      prisma.trip.count({ where }),
      prisma.shift.count({ where }),
      prisma.shiftCost.count({ where }),
      prisma.costItem.count({ where }),
      prisma.vehicle.count({ where }),
      prisma.platform.count({ where }),
    ])) {
      expect(n).toBe(0);
    }
    expect(await new TripsRepository(userA).findById(realTripA)).not.toBeNull();
  });
});

describe('shift costs isolation', () => {
  it("B cannot add a cost to A's shift", async () => {
    await expect(
      new ShiftCostsRepository(userB).create({ shiftId: realShiftA, category: 'portagem', amountCents: 200 }),
    ).rejects.toBeInstanceOf(OwnershipError);
  });

  it("B cannot list or delete A's shift costs", async () => {
    const cost = await new ShiftCostsRepository(userA).create({ shiftId: realShiftA, category: 'portagem', amountCents: 200 });
    expect(await new ShiftCostsRepository(userB).findByShift(realShiftA)).toHaveLength(0);
    expect(await new ShiftCostsRepository(userB).delete(cost.id)).toBe(false);
    expect(await new ShiftCostsRepository(userA).findByShift(realShiftA)).toHaveLength(1);
  });

  it("B cannot read A's shift detail", async () => {
    expect(await new ShiftsRepository(userB).findDetail(realShiftA)).toBeNull();
  });
});
