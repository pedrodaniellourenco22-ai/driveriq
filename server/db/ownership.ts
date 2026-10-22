// Ownership checks for records referenced by id from client input.
// A foreign id (vehicle, shift, platform, import batch) is only accepted
// when it belongs to the same authenticated user.

import type { PrismaClient } from '@prisma/client';

export class OwnershipError extends Error {
  constructor(entity: string) {
    super(`${entity} não encontrado`);
    this.name = 'OwnershipError';
  }
}

/** demo: when set, the referenced record must have this DEMO flag, so real and DEMO data never mix. */
export type RefOptions = { demo?: boolean };

type Db = Pick<PrismaClient, 'vehicle' | 'shift' | 'platform' | 'importBatch'>;

export async function assertVehicleOwned(db: Db, userId: string, vehicleId: string | null | undefined, opts: RefOptions = {}) {
  if (vehicleId == null) return;
  const found = await db.vehicle.findFirst({ where: { id: vehicleId, userId, isDemo: opts.demo }, select: { id: true } });
  if (!found) throw new OwnershipError('Veículo');
}

export async function assertShiftOwned(db: Db, userId: string, shiftId: string | null | undefined, opts: RefOptions = {}) {
  if (shiftId == null) return;
  const found = await db.shift.findFirst({ where: { id: shiftId, userId, isDemo: opts.demo }, select: { id: true } });
  if (!found) throw new OwnershipError('Turno');
}

export async function assertPlatformOwned(db: Db, userId: string, platformId: string | null | undefined, opts: RefOptions = {}) {
  if (platformId == null) return;
  const found = await db.platform.findFirst({ where: { id: platformId, userId, isDemo: opts.demo }, select: { id: true } });
  if (!found) throw new OwnershipError('Plataforma');
}

export async function assertImportBatchOwned(db: Db, userId: string, batchId: string | null | undefined) {
  if (batchId == null) return;
  const found = await db.importBatch.findFirst({ where: { id: batchId, userId }, select: { id: true } });
  if (!found) throw new OwnershipError('Importação');
}
