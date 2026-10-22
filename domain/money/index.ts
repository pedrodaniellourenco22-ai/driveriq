// Money helpers — pure functions, no side effects.

/** Add two cent values, treating null as unknown (returns null if either is null) */
export function addCents(a: number | null | undefined, b: number | null | undefined): number | null {
  if (a == null || b == null) return null;
  return a + b;
}

/** Subtract cents: a - b. Null if either is null. */
export function subtractCents(a: number | null | undefined, b: number | null | undefined): number | null {
  if (a == null || b == null) return null;
  return a - b;
}

/** Safe division returning null if divisor is 0 or either is null */
export function divideCents(cents: number | null | undefined, divisor: number | null | undefined): number | null {
  if (cents == null || divisor == null || divisor === 0) return null;
  return cents / divisor;
}
