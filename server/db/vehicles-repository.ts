// User-scoped vehicle repository — the pattern for all entities.
// EVERY database access MUST go through a repository that requires userId.
// userId is ALWAYS derived from the server session, NEVER from client input.
// Writes filter by userId in the same statement, so there is no check-then-act gap.

import { prisma } from '@/lib/prisma';
import type { Vehicle, FuelType } from '@prisma/client';

export type VehicleInput = {
  name: string;
  fuelType: FuelType;
  consumptionPer100km?: number | null;
  energyCostDefault?: number | null;
};

export class VehiclesRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('VehiclesRepository requires an authenticated userId');
  }

  async findAll(filter: { demo?: boolean } = {}): Promise<Vehicle[]> {
    return prisma.vehicle.findMany({
      where: { userId: this.userId, isDemo: filter.demo },
      orderBy: { createdAt: 'desc' },
    });
  }

  async findById(id: string): Promise<Vehicle | null> {
    return prisma.vehicle.findFirst({ where: { id, userId: this.userId } });
  }

  async create(data: VehicleInput): Promise<Vehicle> {
    return prisma.vehicle.create({ data: { ...data, userId: this.userId } });
  }

  async update(id: string, data: Partial<VehicleInput & { active: boolean }>): Promise<Vehicle | null> {
    const { count } = await prisma.vehicle.updateMany({ where: { id, userId: this.userId }, data });
    return count === 0 ? null : this.findById(id);
  }

  async delete(id: string): Promise<boolean> {
    const { count } = await prisma.vehicle.deleteMany({ where: { id, userId: this.userId } });
    return count > 0;
  }
}
