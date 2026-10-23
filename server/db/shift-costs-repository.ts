// User-scoped shift cost repository (fuel, charging, tolls, parking for one shift).
// See vehicles-repository.ts for the pattern.

import { prisma } from '@/lib/prisma';
import type { ShiftCost, Source } from '@prisma/client';
import { OwnershipError } from './ownership';

export type ShiftCostInput = {
  shiftId: string;
  category: string;
  amountCents: number;
  source?: Source;
};

export class ShiftCostsRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('ShiftCostsRepository requires an authenticated userId');
  }

  async findByShift(shiftId: string): Promise<ShiftCost[]> {
    return prisma.shiftCost.findMany({ where: { shiftId, userId: this.userId }, orderBy: { createdAt: 'asc' } });
  }

  /** Shift costs of shifts that started in the period. */
  async findInPeriod(filter: { demo?: boolean; from?: Date }): Promise<ShiftCost[]> {
    return prisma.shiftCost.findMany({
      where: { userId: this.userId, isDemo: filter.demo, shift: { startedAt: { gte: filter.from } } },
    });
  }

  async create(data: ShiftCostInput): Promise<ShiftCost> {
    const shift = await prisma.shift.findFirst({ where: { id: data.shiftId, userId: this.userId }, select: { isDemo: true } });
    if (!shift) throw new OwnershipError('Turno');
    // A cost on a DEMO shift is DEMO too, so it is removed with the rest of the DEMO data.
    return prisma.shiftCost.create({ data: { ...data, userId: this.userId, isDemo: shift.isDemo } });
  }

  async delete(id: string): Promise<boolean> {
    const { count } = await prisma.shiftCost.deleteMany({ where: { id, userId: this.userId } });
    return count > 0;
  }
}
