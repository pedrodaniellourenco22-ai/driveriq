// Totals of recorded facts for a period. Each total also reports how many
// records had the value missing, so the UI can show completeness instead of
// silently treating unknown values as zero. Ratios (€/h, €/km) belong to the
// Phase 2 financial engine and are deliberately not computed here.

import { odometerDistanceMetres, shiftDurationSeconds } from '@/domain/shifts';

export type KnownTotal = {
  /** Sum of the known values, or null when no record had the value. */
  total: number | null;
  /** Records that had the value. */
  known: number;
  /** Records where the value is unknown. */
  missing: number;
};

export type TripFacts = {
  grossFareCents: number | null;
  tipsCents: number | null;
  platformFeeCents: number | null;
  distanceM: number | null;
};

export type ShiftFacts = {
  startedAt: Date;
  endedAt: Date | null;
  odometerStartM: number | null;
  odometerEndM: number | null;
};

export type RecordedSummary = {
  tripCount: number;
  fares: KnownTotal;
  tips: KnownTotal;
  platformFees: KnownTotal;
  passengerDistanceM: KnownTotal;
  shiftCount: number;
  openShiftCount: number;
  shiftSeconds: KnownTotal;
  odometerDistanceM: KnownTotal;
};

export function knownTotal(values: (number | null | undefined)[]): KnownTotal {
  let total = 0;
  let known = 0;
  for (const v of values) {
    if (v == null) continue;
    total += v;
    known++;
  }
  return { total: known > 0 ? total : null, known, missing: values.length - known };
}

export function summarizeRecorded(trips: TripFacts[], shifts: ShiftFacts[]): RecordedSummary {
  const closed = shifts.filter((s) => s.endedAt != null);
  return {
    tripCount: trips.length,
    fares: knownTotal(trips.map((t) => t.grossFareCents)),
    tips: knownTotal(trips.map((t) => t.tipsCents)),
    platformFees: knownTotal(trips.map((t) => t.platformFeeCents)),
    passengerDistanceM: knownTotal(trips.map((t) => t.distanceM)),
    shiftCount: shifts.length,
    openShiftCount: shifts.length - closed.length,
    shiftSeconds: knownTotal(closed.map((s) => shiftDurationSeconds(s.startedAt, s.endedAt))),
    odometerDistanceM: knownTotal(closed.map((s) => odometerDistanceMetres(s.odometerStartM, s.odometerEndM))),
  };
}
