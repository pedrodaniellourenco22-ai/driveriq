// Loads the postal-code places (CP7 → centroid, parish, concelho) prepared by
// tools/collect/geo-fetch.mjs and geo-parishes.mjs into the postal_places reference table.
// Usage: npx tsx --require dotenv/config scripts/import-postal-places.ts ../data/geo-cp7.json

import { readFileSync } from 'node:fs';
import { prisma } from '@/lib/prisma';

type Text = string | string[] | null | undefined;
type Entry = { ok: boolean; lat?: number; lng?: number; freguesia?: Text; concelho?: Text; localidade?: Text };

/** GeoAPI.pt sometimes gives several names for one postal code: keep them all, joined. */
const text = (v: Text): string | null => (Array.isArray(v) ? v.join(' / ') : (v ?? null));

async function main() {
  const file = process.argv[2] ?? '../data/geo-cp7.json';
  const data: Record<string, Entry> = JSON.parse(readFileSync(file, 'utf8'));
  const rows = Object.entries(data)
    .filter(([cp7, e]) => /^\d{4}-\d{3}$/.test(cp7) && e.ok && e.lat != null && e.lng != null)
    .map(([cp7, e]) => ({ cp7, lat: e.lat!, lng: e.lng!, freguesia: text(e.freguesia), concelho: text(e.concelho), localidade: text(e.localidade) }));
  for (let i = 0; i < rows.length; i += 200) {
    await prisma.$transaction(rows.slice(i, i + 200).map((r) => prisma.postalPlace.upsert({ where: { cp7: r.cp7 }, create: r, update: r })));
  }
  console.log(`${rows.length} códigos postais carregados (${rows.filter((r) => r.freguesia).length} com freguesia)`);
  await prisma.$disconnect();
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
