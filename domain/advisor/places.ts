// Street-level places: each full postal code (CP7) seen in the driver's trips, with its
// centroid and parish (freguesia), from GeoAPI.pt (looked up once, by postal code only).
// Used to give every drop-off a point and a parish, and to find past drop-offs near a place.

export type PostalPlace = { cp7: string; lat: number; lng: number; freguesia: string | null; concelho: string | null };

export type Point = { lat: number; lng: number };

const CP7 = /\b(\d{4}-\d{3})\b/;

/**
 * Distance in km, flat-earth approximation scaled for Lisbon's latitude (good to a few metres at
 * these distances). Only + − × and √, so the Kotlin copy gives exactly the same result.
 */
export function distanceKm(a: Point, b: Point): number {
  const dy = a.lat - b.lat;
  const dx = (a.lng - b.lng) * 0.7804; // cos(38.7°)
  return 111.2 * Math.sqrt(dx * dx + dy * dy);
}

/** Lookup of places by postal code and by proximity. */
export class PlaceIndex {
  private byCode = new Map<string, PostalPlace>();
  /** Places a street name without postal code (see streets.ts), when set. */
  private streets: ((address: string) => { lat: number; lng: number; freguesia: string } | null) | null = null;

  useStreets(finder: (address: string) => { lat: number; lng: number; freguesia: string } | null): this {
    this.streets = finder;
    return this;
  }

  constructor(places: PostalPlace[]) {
    for (const p of places) this.byCode.set(p.cp7, p);
  }

  get size(): number {
    return this.byCode.size;
  }

  /** The place of the full postal code written in an address, if known. */
  fromAddress(address: string | null | undefined): PostalPlace | null {
    const m = address ? CP7.exec(address) : null;
    return m ? (this.byCode.get(m[1]) ?? null) : null;
  }

  /** The nearest known place within `maxKm` (for points without a postal code, e.g. GPS). */
  nearest(p: Point, maxKm = 1.5): PostalPlace | null {
    let best: PostalPlace | null = null;
    let bestKm = maxKm;
    for (const q of this.byCode.values()) {
      const d = distanceKm(p, q);
      if (d <= bestKm) {
        best = q;
        bestKm = d;
      }
    }
    return best;
  }

  /**
   * Point and parish of a drop-off: its own coordinates when it has them (Uber), else the
   * centroid of its postal code (Bolt); the parish from the postal code, else the nearest one.
   */
  locate(address: string | null | undefined, point: Point | null): { lat: number; lng: number; freguesia: string | null } | null {
    const byCode = this.fromAddress(address);
    // No postal code and no point: the street may still be one the history knows for sure.
    if (!byCode && !point && address && this.streets) return this.streets(address);
    const at = point ?? (byCode ? { lat: byCode.lat, lng: byCode.lng } : null);
    if (!at) return null;
    const freguesia = byCode?.freguesia ?? this.nearest(at)?.freguesia ?? null;
    return { lat: at.lat, lng: at.lng, freguesia };
  }
}
