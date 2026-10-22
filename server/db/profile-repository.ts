// User-scoped profile repository.

import { prisma } from '@/lib/prisma';

export class ProfileRepository {
  constructor(private readonly userId: string) {
    if (!userId) throw new Error('ProfileRepository requires an authenticated userId');
  }

  async get() {
    return prisma.user.findUnique({
      where: { id: this.userId },
      select: { email: true, name: true, profile: true },
    });
  }

  async updateDisplayName(displayName: string | null) {
    await prisma.profile.upsert({
      where: { userId: this.userId },
      update: { displayName },
      create: { userId: this.userId, displayName },
    });
  }
}
