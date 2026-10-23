// Financial engine for a period. Pure: no database, no UI.
//
// Ratios (€/hora, €/km) use only closed shifts whose trips all have a known
// "Recebido", so earnings and worked time cover exactly the same work. Nothing unknown is counted as 0:
// every gap is reported in `missing`, and estimated parts are kept separate.

import { tripEarningsCents, resolveTripValue, type TripAmounts } from '@/domain/trips/value';
import { workTime, type PauseInterval } from '@/domain/shifts/worktime';
import { odometerDistanceMetres } from '@/domain/shifts';
import {
  ENERGY_CATEGORIES,
  estimateEnergyCents,
  perKmCosts,
  timeCostsForDays,
  type CostLine,
  type VehicleEnergy,
} from './costs';
import { confidence, type ConfidenceLevel, type ConfidenceReason } from '@/domain/quality/confidence';

export type EngineTrip = TripAmounts & {
  tipsCents: number | null;
  distanceM: number | null;
  shiftId: string | null;
};

export type EngineShift = {
  id: string;
  startedAt: Date;
  endedAt: Date | null;
  odometerStartM: number | null;
  odometerEndM: number | null;
  vehicle: VehicleEnergy | null;
  pauses: PauseInterval[];
  shiftCosts: { category: string; amountCents: number; source: string }[];
};

export type EngineInput = {
  trips: EngineTrip[];
  shifts: EngineShift[];
  costItems: CostLine[];
  /** Lisbon calendar days of the period (see lisbonDays). */
  days: string[];
  now: Date;
};

export type MissingKey =
  | 'recebido'
  | 'custos-fixos'
  | 'energia'
  | 'km-conta-km'
  | 'custos-por-km'
  | 'viagens-sem-turno'
  | 'valores-incoerentes';

export type PeriodFinance = {
  earnings: { totalCents: number | null; trips: number; withValue: number; derived: number };
  workedSeconds: number;
  pausedSeconds: number;
  closedShifts: number;
  openShifts: number;
  km: {
    totalM: number | null;
    shiftsWithOdometer: number;
    passengerM: number | null;
    /** Odometer km − trip km, only for shifts where both are complete. Always an estimate. */
    emptyEstimatedM: number | null;
  };
  costs: {
    shiftRecordedCents: number;
    fixedKnownCents: number;
    fixedEstimatedCents: number;
    perKmKnownCents: number;
    perKmEstimatedCents: number;
    energyEstimatedCents: number;
    knownCents: number;
    estimatedCents: number;
  };
  /** Recebido − all costs (known + estimated). Null when there is no earnings data. */
  resultBeforeTaxCents: number | null;
  perHourCents: number | null;
  /** Closed shifts used for the ratios (all their trips have a known Recebido). */
  ratioShifts: number;
  /** Earnings per km driven (odometer), only over shifts with odometer readings. */
  perKmCents: number | null;
  inconsistentTrips: number;
  tripsWithoutShift: number;
  missing: MissingKey[];
  confidence: { level: ConfidenceLevel; reasons: ConfidenceReason[] };
};

const isEnergy = (category: string) => (ENERGY_CATEGORIES as readonly string[]).includes(category);

export function computePeriod(input: EngineInput): PeriodFinance {
  const { trips, shifts, costItems, days, now } = input;
  const missing = new Set<MissingKey>();

  // --- Earnings (all trips in the period) ---
  let earnTotal = 0;
  let withValue = 0;
  let derivedCount = 0;
  let inconsistent = 0;
  for (const t of trips) {
    const r = resolveTripValue(t);
    if (r.inconsistent) inconsistent++;
    const e = tripEarningsCents(t);
    if (e == null) continue;
    earnTotal += e;
    withValue++;
    if (r.net.derived) derivedCount++;
  }
  if (withValue < trips.length) missing.add('recebido');
  if (inconsistent > 0) missing.add('valores-incoerentes');
  const tripsWithoutShift = trips.filter((t) => t.shiftId == null).length;
  if (tripsWithoutShift > 0) missing.add('viagens-sem-turno');

  // --- Shifts: worked time, km, energy ---
  const closed = shifts.filter((s) => s.endedAt != null);
  const closedIds = new Set(closed.map((s) => s.id));
  let worked = 0;
  let paused = 0;
  let odoTotal = 0;
  let odoShifts = 0;
  let passengerTotal = 0;
  let passengerKnown = 0;
  let emptyTotal = 0;
  let emptyShifts = 0;
  let shiftRecorded = 0;
  let energyEstimated = 0;
  let energyUnknown = false;
  let ratioShifts = 0;
  let ratioWorked = 0;
  let ratioEarnings = 0;
  let ratioEarningsOdo = 0;
  let ratioOdoM = 0;

  for (const s of shifts) for (const c of s.shiftCosts) shiftRecorded += c.amountCents;

  for (const s of closed) {
    const wt = workTime(s.startedAt, s.endedAt, s.pauses, now);
    worked += wt.workedSeconds;
    paused += wt.pausedSeconds;

    const sTrips = trips.filter((t) => t.shiftId === s.id);
    const odo = odometerDistanceMetres(s.odometerStartM, s.odometerEndM);
    const sEarn = sTrips.reduce((sum, t) => sum + (tripEarningsCents(t) ?? 0), 0);
    const complete = sTrips.length > 0 && sTrips.every((t) => tripEarningsCents(t) != null);
    if (complete) {
      ratioShifts++;
      ratioWorked += wt.workedSeconds;
      ratioEarnings += sEarn;
    }

    if (odo != null) {
      odoTotal += odo;
      odoShifts++;
      if (complete) {
        ratioEarningsOdo += sEarn;
        ratioOdoM += odo;
      }
      if (sTrips.length > 0 && sTrips.every((t) => t.distanceM != null)) {
        const passenger = sTrips.reduce((sum, t) => sum + (t.distanceM ?? 0), 0);
        emptyTotal += Math.max(0, odo - passenger);
        emptyShifts++;
      }
    }

    // Energy: recorded shift cost wins; otherwise estimate; otherwise unknown.
    if (!s.shiftCosts.some((c) => isEnergy(c.category))) {
      const est = estimateEnergyCents(s.vehicle, odo);
      if (est == null) energyUnknown = true;
      else energyEstimated += est;
    }
  }

  for (const t of trips) {
    if (t.distanceM != null) {
      passengerTotal += t.distanceM;
      passengerKnown++;
    }
  }
  if (closed.length > 0 && odoShifts < closed.length) missing.add('km-conta-km');
  if (energyUnknown) missing.add('energia');

  // --- Period costs ---
  const time = timeCostsForDays(costItems, days);
  if (!costItems.some((c) => c.period !== 'per_km')) missing.add('custos-fixos');
  // Per-km costs need the km of every closed shift; with no shifts there is no driving to cost.
  const drivenM = closed.length === 0 ? 0 : odoShifts === closed.length ? odoTotal : null;
  const perKm = perKmCosts(costItems, drivenM);
  if (perKm == null) missing.add('custos-por-km');

  const knownCosts = shiftRecorded + time.knownCents + (perKm?.knownCents ?? 0);
  const estimatedCosts = time.estimatedCents + (perKm?.estimatedCents ?? 0) + energyEstimated;
  const totalCosts = knownCosts + estimatedCosts;

  const tripsWithShift = trips.filter((t) => t.shiftId != null && closedIds.has(t.shiftId));
  const conf = confidence({
    closedShifts: closed.length,
    tripsWithShift: tripsWithShift.length,
    tripsWithEarnings: tripsWithShift.filter((t) => tripEarningsCents(t) != null).length,
    hasUnknownCosts: missing.has('energia') || missing.has('custos-por-km') || missing.has('custos-fixos'),
    estimatedShare: totalCosts > 0 ? estimatedCosts / totalCosts : 0,
  });

  return {
    earnings: { totalCents: withValue > 0 ? earnTotal : null, trips: trips.length, withValue, derived: derivedCount },
    workedSeconds: worked,
    pausedSeconds: paused,
    closedShifts: closed.length,
    openShifts: shifts.length - closed.length,
    km: {
      totalM: odoShifts > 0 ? odoTotal : null,
      shiftsWithOdometer: odoShifts,
      passengerM: passengerKnown > 0 ? passengerTotal : null,
      emptyEstimatedM: emptyShifts > 0 ? emptyTotal : null,
    },
    costs: {
      shiftRecordedCents: shiftRecorded,
      fixedKnownCents: time.knownCents,
      fixedEstimatedCents: time.estimatedCents,
      perKmKnownCents: perKm?.knownCents ?? 0,
      perKmEstimatedCents: perKm?.estimatedCents ?? 0,
      energyEstimatedCents: energyEstimated,
      knownCents: knownCosts,
      estimatedCents: estimatedCosts,
    },
    resultBeforeTaxCents: withValue > 0 ? earnTotal - totalCosts : null,
    perHourCents: ratioWorked > 0 ? Math.round((ratioEarnings / ratioWorked) * 3600) : null,
    ratioShifts,
    perKmCents: ratioOdoM > 0 ? Math.round((ratioEarningsOdo / ratioOdoM) * 1000) : null,
    inconsistentTrips: inconsistent,
    tripsWithoutShift,
    missing: [...missing],
    confidence: conf,
  };
}
