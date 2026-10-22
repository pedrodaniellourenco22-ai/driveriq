// User-scoped shift repository. See vehicles-repository.ts for the pattern.

import { prisma } from '@/lib/prisma';
import type { Shift, ShiftStatus } from '@prisma/client';
import { assertVehicleOwned } from './ownership';

export type PeriodFilter = { demo?: boolean; from?: Date; to?: Date; take?: number };

export type ShiftInput = {
  vehicleId?: string | null;
  startedAt: Date;
  endedAt?: Date | null;
  odometerStartM?: number | null;
  odometerEndM?: number | null;
  status?: ShiftStatus;
  notes?: string | null;
};

export class ShiftsRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('ShiftsRepository requires an authenticated userId');
  }

  async findAll(filter: PeriodFilter = {}) {
    return prisma.shift.findMany({
      where: { userId: this.userId, isDemo: filter.demo, startedAt: { gte: filter.from, lt: filter.to } },
      include: { vehicle: { select: { id: true, name: true } }, _count: { select: { trips: true } } },
      orderBy: { startedAt: 'desc' },
      take: filter.take,
    });
  }

  async findById(id: string): Promise<Shift | null> {
    return prisma.shift.findFirst({ where: { id, userId: this.userId } });
  }

  /** The shift with its vehicle, trips and shift costs, or null if it is not this user's. */
  async findDetail(id: string) {
    return prisma.shift.findFirst({
      where: { id, userId: this.userId },
      include: {
        vehicle: { select: { id: true, name: true } },
        trips: { include: { platform: { select: { name: true } } }, orderBy: { startedAt: 'asc' } },
        shiftCosts: { orderBy: { createdAt: 'asc' } },
      },
    });
  }

  /** The currently open shift, if any. */
  async findOpen() {
    return prisma.shift.findFirst({ where: { userId: this.userId, endedAt: null, status: 'active' }, orderBy: { startedAt: 'desc' } });
  }

  async create(data: ShiftInput): Promise<Shift> {
    await assertVehicleOwned(prisma, this.userId, data.vehicleId, { demo: false });
    return prisma.shift.create({ data: { ...data, userId: this.userId } });
  }

  async update(id: string, data: Partial<ShiftInput>): Promise<Shift | null> {
    await assertVehicleOwned(prisma, this.userId, data.vehicleId, { demo: false });
    const { count } = await prisma.shift.updateMany({ where: { id, userId: this.userId }, data });
    return count === 0 ? null : this.findById(id);
  }

  async delete(id: string): Promise<boolean> {
    const { count } = await prisma.shift.deleteMany({ where: { id, userId: this.userId } });
    return count > 0;
  }
}
