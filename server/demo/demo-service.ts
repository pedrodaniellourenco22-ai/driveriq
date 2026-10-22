// Loads and removes a user's DEMO data. Every query is scoped to the user and
// to isDemo = true, so real records are never read, changed or deleted here.

import { prisma } from '@/lib/prisma';
import { generateDemoData } from './generate';

export class DemoService {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('DemoService requires an authenticated userId');
  }

  async hasDemo(): Promise<boolean> {
    const n = await prisma.shift.count({ where: { userId: this.userId, isDemo: true } });
    return n > 0;
  }

  /** Removes all DEMO rows of this user. Returns the number of trips removed. */
  async clear(): Promise<number> {
    const where = { userId: this.userId, isDemo: true };
    return prisma.$transaction(async (tx) => {
      const trips = await tx.trip.deleteMany({ where });
      await tx.shiftCost.deleteMany({ where });
      await tx.shift.deleteMany({ where });
      await tx.costItem.deleteMany({ where });
      await tx.vehicle.deleteMany({ where });
      await tx.platform.deleteMany({ where });
      return trips.count;
    });
  }

  /** Replaces this user's DEMO data with a freshly generated set. */
  async load(now = new Date()): Promise<void> {
    await this.clear();
    const data = generateDemoData(now);
    const userId = this.userId;

    await prisma.$transaction(async (tx) => {
      const platform = await tx.platform.create({
        data: { userId, name: data.platformName, isCustom: true, isDemo: true },
      });
      const vehicle = await tx.vehicle.create({ data: { userId, ...data.vehicle, isDemo: true } });
      await tx.costItem.createMany({
        data: data.costItems.map((c) => ({ userId, vehicleId: vehicle.id, ...c, isDemo: true })),
      });

      for (const s of data.shifts) {
        const shift = await tx.shift.create({
          data: {
            userId,
            vehicleId: vehicle.id,
            startedAt: s.startedAt,
            endedAt: s.endedAt,
            odometerStartM: s.odometerStartM,
            odometerEndM: s.odometerEndM,
            status: 'completed',
            isDemo: true,
          },
        });
        await tx.trip.createMany({
          data: s.trips.map((t) => ({ userId, shiftId: shift.id, platformId: platform.id, ...t, source: 'manual' as const, isDemo: true })),
        });
        await tx.shiftCost.create({
          data: { userId, shiftId: shift.id, category: 'carregamento', amountCents: s.chargingCents, isDemo: true },
        });
      }
    }, { timeout: 30_000 });
  }
}
