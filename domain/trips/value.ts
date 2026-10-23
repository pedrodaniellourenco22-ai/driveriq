// Trip value: "Recebido" (net, after commission) is the primary value.
// When two of {recebido, pago pelo cliente, comissão} are known, the third is
// derived and flagged as calculated. A typed value is never overwritten.

export type Amount = { cents: number | null; derived: boolean };

export type TripAmounts = {
  netReceivedCents: number | null;
  grossFareCents: number | null;
  platformFeeCents: number | null;
};

export type ResolvedTripValue = {
  net: Amount;
  gross: Amount;
  fee: Amount;
  /** All three were typed and do not add up (gross − fee ≠ net, beyond 1 cent). */
  inconsistent: boolean;
};

const typed = (cents: number | null): Amount => ({ cents, derived: false });
const derived = (cents: number): Amount => ({ cents, derived: true });

export function resolveTripValue(t: TripAmounts): ResolvedTripValue {
  const { netReceivedCents: net, grossFareCents: gross, platformFeeCents: fee } = t;
  const r: ResolvedTripValue = { net: typed(net), gross: typed(gross), fee: typed(fee), inconsistent: false };

  if (net == null && gross != null && fee != null && gross - fee >= 0) r.net = derived(gross - fee);
  else if (gross == null && net != null && fee != null) r.gross = derived(net + fee);
  else if (fee == null && net != null && gross != null && gross - net >= 0) r.fee = derived(gross - net);

  if (net != null && gross != null && fee != null) r.inconsistent = Math.abs(gross - fee - net) > 1;
  return r;
}

/**
 * What the driver earned on the trip: recebido (typed or derived) plus the tip when known.
 * Null when recebido is unknown — never treated as 0. An unknown tip adds nothing.
 */
export function tripEarningsCents(t: TripAmounts & { tipsCents: number | null }): number | null {
  const net = resolveTripValue(t).net.cents;
  if (net == null) return null;
  return net + (t.tipsCents ?? 0);
}
