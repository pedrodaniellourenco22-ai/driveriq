// User-scoped cost item repository. See vehicles-repository.ts for the pattern.

import { prisma } from '@/lib/prisma';
import type { CostItem, CostKind, CostPeriod, Source } from '@prisma/client';
import { assertVehicleOwned } from './ownership';

export type CostItemInput = {
  vehicleId?: string | null;
  category: string;
  costKind: CostKind;
  amountCents: number;
  period: CostPeriod;
  source?: Source;
  validFrom?: Date | null;
  validTo?: Date | null;
  notes?: string | null;
};

export class CostItemsRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('CostItemsRepository requires an authenticated userId');
  }

  async findAll(filter: { demo?: boolean } = {}) {
    return prisma.costItem.findMany({
      where: { userId: this.userId, isDemo: filter.demo },
      include: { vehicle: { select: { id: true, name: true } } },
      orderBy: { createdAt: 'desc' },
    });
  }

  async findById(id: string): Promise<CostItem | null> {
    return prisma.costItem.findFirst({ where: { id, userId: this.userId } });
  }

  async create(data: CostItemInput): Promise<CostItem> {
    await assertVehicleOwned(prisma, this.userId, data.vehicleId, { demo: false });
    return prisma.costItem.create({ data: { ...data, userId: this.userId } });
  }

  async update(id: string, data: Partial<CostItemInput>): Promise<CostItem | null> {
    await assertVehicleOwned(prisma, this.userId, data.vehicleId, { demo: false });
    const { count } = await prisma.costItem.updateMany({ where: { id, userId: this.userId }, data });
    return count === 0 ? null : this.findById(id);
  }

  async delete(id: string): Promise<boolean> {
    const { count } = await prisma.costItem.deleteMany({ where: { id, userId: this.userId } });
    return count > 0;
  }
}
