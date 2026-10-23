// Imports trips collected from the Uber/Bolt history screens into a user's account.
// Local development tool: the data files stay on this computer, outside the repository.
//
// Usage:
//   npx tsx --require dotenv/config scripts/import-history.ts --email you@example.com \
//     --uber ../data/uber-trips.json --bolt ../data/bolt-trips.json

import { readFileSync } from 'node:fs';
import { prisma } from '@/lib/prisma';
import { mapBolt, mapUber, type BoltRow, type UberRow } from '@/importers/history/map';
import { importHistory } from '@/server/import/history-import';

function arg(name: string): string | undefined {
  const i = process.argv.indexOf(`--${name}`);
  return i > 0 ? process.argv[i + 1] : undefined;
}

async function main() {
  const email = arg('email')?.toLowerCase();
  if (!email) throw new Error('Missing --email');
  const user = await prisma.user.findUnique({ where: { email }, select: { id: true } });
  if (!user) throw new Error(`No user with email ${email}`);

  const uberFile = arg('uber');
  const boltFile = arg('bolt');
  if (uberFile) {
    const rows: UberRow[] = JSON.parse(readFileSync(uberFile, 'utf8'));
    const r = await importHistory(user.id, uberFile, rows.map(mapUber));
    console.log(`Uber: ${r.imported} imported, ${r.skippedDuplicates} already present`);
  }
  if (boltFile) {
    const rows: BoltRow[] = JSON.parse(readFileSync(boltFile, 'utf8'));
    const r = await importHistory(user.id, boltFile, rows.map(mapBolt));
    console.log(`Bolt: ${r.imported} imported, ${r.skippedDuplicates} already present`);
  }
}

main()
  .catch((e) => {
    console.error(e instanceof Error ? e.message : e);
    process.exit(1);
  })
  .finally(() => prisma.$disconnect());
