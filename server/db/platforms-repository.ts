// User-scoped platform repository. See vehicles-repository.ts for the pattern.

import { prisma } from '@/lib/prisma';

export class PlatformsRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('PlatformsRepository requires an authenticated userId');
  }

  async findAll(filter: { demo?: boolean } = {}) {
    return prisma.platform.findMany({
      where: { userId: this.userId, isDemo: filter.demo },
      orderBy: { name: 'asc' },
    });
  }
}
