// User-scoped trip repository. See vehicles-repository.ts for the pattern.
// Referenced shift, platform and import batch must belong to the same user.

import { prisma } from '@/lib/prisma';
import type { Prisma, Source, Trip } from '@prisma/client';
import { assertImportBatchOwned, assertPlatformOwned, assertShiftOwned } from './ownership';
import type { PeriodFilter } from './shifts-repository';

export type TripInput = {
  shiftId?: string | null;
  platformId?: string | null;
  importBatchId?: string | null;
  startedAt: Date;
  endedAt?: Date | null;
  distanceM?: number | null;
  grossFareCents?: number | null;
  tipsCents?: number | null;
  platformFeeCents?: number | null;
  tollsCents?: number | null;
  externalRef?: string | null;
  fingerprint?: string | null;
  source?: Source;
  originalValues?: Prisma.InputJsonValue;
  netReceivedCents?: number | null;
  originLabel?: string | null;
  destLabel?: string | null;
  originLat?: number | null;
  originLng?: number | null;
  destLat?: number | null;
  destLng?: number | null;
  fieldSources?: Prisma.InputJsonValue;
};

export class TripsRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('TripsRepository requires an authenticated userId');
  }

  private async assertReferencesOwned(data: Partial<TripInput>) {
    await assertShiftOwned(prisma, this.userId, data.shiftId, { demo: false });
    await assertPlatformOwned(prisma, this.userId, data.platformId, { demo: false });
    await assertImportBatchOwned(prisma, this.userId, data.importBatchId);
  }

  async findAll(filter: PeriodFilter = {}) {
    return prisma.trip.findMany({
      where: { userId: this.userId, isDemo: filter.demo, startedAt: { gte: filter.from, lt: filter.to } },
      include: { platform: { select: { id: true, name: true } } },
      orderBy: { startedAt: 'desc' },
      take: filter.take,
    });
  }

  async findById(id: string): Promise<Trip | null> {
    return prisma.trip.findFirst({ where: { id, userId: this.userId } });
  }

  async create(data: TripInput): Promise<Trip> {
    await this.assertReferencesOwned(data);
    return prisma.trip.create({ data: { ...data, userId: this.userId } });
  }

  async update(id: string, data: Partial<TripInput>): Promise<Trip | null> {
    await this.assertReferencesOwned(data);
    const { count } = await prisma.trip.updateMany({ where: { id, userId: this.userId }, data });
    return count === 0 ? null : this.findById(id);
  }

  async delete(id: string): Promise<boolean> {
    const { count } = await prisma.trip.deleteMany({ where: { id, userId: this.userId } });
    return count > 0;
  }
}
