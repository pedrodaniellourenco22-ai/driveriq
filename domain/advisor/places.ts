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

/** Central Lisbon (Marquês de Pombal): where "far" is measured from. */
export const LISBON_CENTRE: Point = { lat: 38.7253, lng: -9.15 };
/** A drop-off farther than this from central Lisbon (Setúbal, Mafra, Sesimbra…) is "far": coming back is a long empty drive. */
export const FAR_KM = 25;
/** Road distance from a straight line (the same factor as Rules.ROAD_FACTOR in the app). */
export const ROAD_FACTOR = 1.3;

export function isFar(p: Point): boolean {
  return distanceKm(p, LISBON_CENTRE) > FAR_KM;
}

/**
 * Empty km driven back after a long wait at a far place when the next pickup is not known: the driver
 * does not go straight home, he goes where work is, typically 10–15 km (history: 9 and 23 km).
 */
export const DEFAULT_RETURN_KM = 15;

/** Empty km to drive back by road from [from] to the next pickup [to]; [DEFAULT_RETURN_KM] when it is not known. */
export function driveBackKm(from: Point, to: Point | null): number {
  return to ? Math.round(distanceKm(from, to) * ROAD_FACTOR * 10) / 10 : DEFAULT_RETURN_KM;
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

  /** Parish of a point that has no postal code, from the parish boundaries (see parishes.ts); else the nearest known place decides. */
  private parishAt: ((lat: number, lng: number) => string | null) | null = null;

  useParishes(parishAt: (lat: number, lng: number) => string | null): this {
    this.parishAt = parishAt;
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
    const freguesia = byCode?.freguesia ?? this.parishAt?.(at.lat, at.lng) ?? this.nearest(at)?.freguesia ?? null;
    return { lat: at.lat, lng: at.lng, freguesia };
  }
}
