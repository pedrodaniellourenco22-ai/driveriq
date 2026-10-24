// Which parish a point is in, from the public parish boundaries saved by tools/collect/geo-parishes.mjs (data/freguesias.json:
// { municipality: [{ nome, polygons: [[outer ring, hole, …], …] }] }, points as [lng, lat]). Pure: no network. Used to give a
// parish to a point that has no postal code (a GPS drop-off, a geocoder answer). The phone has the same thing on simplified outlines
// (ParishLookup.kt).

export type ParishBoundaries = Record<string, { nome: string; polygons: number[][][][] }[]>;

export type ParishAt = { freguesia: string; concelho: string };

type Shape = { name: string; concelho: string; rings: number[][][]; minLat: number; maxLat: number; minLng: number; maxLng: number };

/** Even-odd ray casting; ring points are [lng, lat]. */
function inRing(lat: number, lng: number, ring: number[][]): boolean {
  let inside = false;
  for (let i = 0, j = ring.length - 1; i < ring.length; j = i++) {
    const [xi, yi] = ring[i];
    const [xj, yj] = ring[j];
    if (yi > lat !== yj > lat && lng < ((xj - xi) * (lat - yi)) / (yj - yi) + xi) inside = !inside;
  }
  return inside;
}

export class ParishIndex {
  private shapes: Shape[] = [];

  constructor(data: ParishBoundaries) {
    for (const [concelho, list] of Object.entries(data)) {
      for (const f of list) {
        for (const rings of f.polygons) {
          if (!rings[0] || rings[0].length < 3) continue;
          let minLat = Infinity, maxLat = -Infinity, minLng = Infinity, maxLng = -Infinity;
          for (const [x, y] of rings[0]) {
            minLat = Math.min(minLat, y);
            maxLat = Math.max(maxLat, y);
            minLng = Math.min(minLng, x);
            maxLng = Math.max(maxLng, x);
          }
          this.shapes.push({ name: f.nome, concelho, rings, minLat, maxLat, minLng, maxLng });
        }
      }
    }
  }

  /** The parish whose boundary holds the point (outer ring, not in a hole); where two overlap, the smaller. Null outside all. */
  at(lat: number, lng: number): ParishAt | null {
    let best: Shape | null = null;
    let bestArea = Infinity;
    for (const s of this.shapes) {
      if (lat < s.minLat || lat > s.maxLat || lng < s.minLng || lng > s.maxLng) continue;
      if (!inRing(lat, lng, s.rings[0]) || s.rings.slice(1).some((h) => inRing(lat, lng, h))) continue;
      const area = (s.maxLat - s.minLat) * (s.maxLng - s.minLng);
      if (area < bestArea) {
        best = s;
        bestArea = area;
      }
    }
    return best ? { freguesia: best.name, concelho: best.concelho } : null;
  }
}
