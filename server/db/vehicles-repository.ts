// User-scoped vehicle repository — example pattern for all entities.
// EVERY database access MUST go through a repository that requires userId.
// userId is ALWAYS derived from the server session, NEVER from client input.

import { prisma } from '@/lib/prisma';
import type { Vehicle, FuelType } from '@prisma/client';

export class VehiclesRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('VehiclesRepository requires an authenticated userId');
  }

  async findAll(): Promise<Vehicle[]> {
    return prisma.vehicle.findMany({
      where: { userId: this.userId },
      orderBy: { createdAt: 'desc' },
    });
  }

  async findById(id: string): Promise<Vehicle | null> {
    return prisma.vehicle.findFirst({
      where: { id, userId: this.userId },
    });
  }

  async create(data: {
    name: string;
    fuelType: FuelType;
    consumptionPer100km?: number | null;
    energyCostDefault?: number | null;
  }): Promise<Vehicle> {
    return prisma.vehicle.create({
      data: {
        ...data,
        userId: this.userId,
      },
    });
  }

  async update(id: string, data: Partial<{
    name: string;
    fuelType: FuelType;
    consumptionPer100km: number | null;
    energyCostDefault: number | null;
    active: boolean;
  }>): Promise<Vehicle | null> {
    // Verify ownership first
    const existing = await this.findById(id);
    if (!existing) return null;
    return prisma.vehicle.update({ where: { id }, data });
  }

  async delete(id: string): Promise<boolean> {
    const existing = await this.findById(id);
    if (!existing) return false;
    await prisma.vehicle.delete({ where: { id } });
    return true;
  }
}
