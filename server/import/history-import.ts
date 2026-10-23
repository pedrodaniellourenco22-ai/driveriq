// Imports trips collected from the Uber/Bolt history screens for one user.
// Real (non-DEMO) data only. Trips already imported (same external reference)
// are skipped and reported, never duplicated or merged silently.

import { prisma } from '@/lib/prisma';
import { TripsRepository } from '@/server/db/trips-repository';
import type { ImportedTrip } from '@/importers/history/map';

export type HistoryImportResult = { batchId: string; imported: number; skippedDuplicates: number };

export async function importHistory(userId: string, filename: string, trips: ImportedTrip[]): Promise<HistoryImportResult> {
  if (!userId) throw new Error('importHistory requires an authenticated userId');

  // Platforms by name (the user's own, real ones), created when missing.
  const platformIds = new Map<string, string>();
  for (const name of new Set(trips.map((t) => t.platform))) {
    const p = await prisma.platform.upsert({
      where: { userId_name: { userId, name } },
      update: {},
      create: { userId, name, isCustom: false },
    });
    if (p.isDemo) throw new Error(`Platform ${name} is DEMO`);
    platformIds.set(name, p.id);
  }

  const batch = await prisma.importBatch.create({
    data: { userId, filename, status: 'processing', rowCount: trips.length },
  });

  const existing = new Set(
    (
      await prisma.trip.findMany({
        where: { userId, externalRef: { in: trips.map((t) => t.externalRef) } },
        select: { externalRef: true },
      })
    ).map((t) => t.externalRef),
  );

  const repo = new TripsRepository(userId);
  let imported = 0;
  let skipped = 0;
  for (const t of trips) {
    if (existing.has(t.externalRef)) {
      skipped++;
      continue;
    }
    await repo.create({
      platformId: platformIds.get(t.platform) ?? null,
      importBatchId: batch.id,
      startedAt: t.startedAt,
      endedAt: t.endedAt,
      distanceM: t.distanceM,
      netReceivedCents: t.netReceivedCents,
      grossFareCents: t.grossFareCents,
      platformFeeCents: t.platformFeeCents,
      tipsCents: t.tipsCents,
      tollsCents: t.tollsCents,
      originLabel: t.originLabel,
      destLabel: t.destLabel,
      originLat: t.originLat ?? null,
      originLng: t.originLng ?? null,
      destLat: t.destLat ?? null,
      destLng: t.destLng ?? null,
      externalRef: t.externalRef,
      fingerprint: t.externalRef,
      source: 'imported',
      fieldSources: t.fieldSources,
      originalValues: t.originalValues as never,
    });
    existing.add(t.externalRef);
    imported++;
  }

  await prisma.importBatch.update({
    where: { id: batch.id },
    data: { status: 'completed', imported, skipped, summaryJson: { skippedDuplicates: skipped } },
  });
  return { batchId: batch.id, imported, skippedDuplicates: skipped };
}
