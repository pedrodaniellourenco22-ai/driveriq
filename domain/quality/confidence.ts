// Confidence of a period result. Thresholds are named constants so they can be
// reviewed and tuned; they do not claim statistical significance.

export const CONFIDENCE_THRESHOLDS = {
  /** Closed shifts needed for "média". */
  minShiftsMedium: 3,
  /** Closed shifts needed for "alta" (the configurable analytics minimum). */
  minShiftsHigh: 10,
  /** Share of trips with a known "Recebido" needed for "média". */
  minCompletenessMedium: 0.8,
  /** Share of trips with a known "Recebido" needed for "alta". */
  minCompletenessHigh: 0.95,
  /** Max share of costs that may be estimated for "alta". */
  maxEstimatedShareHigh: 0.25,
} as const;

export type ConfidenceLevel = 'insuficiente' | 'baixa' | 'media' | 'alta';

export type ConfidenceInput = {
  closedShifts: number;
  tripsWithShift: number;
  /** Trips (in closed shifts) with a known Recebido. */
  tripsWithEarnings: number;
  /** Some cost category could not be determined (unknown, not estimated). */
  hasUnknownCosts: boolean;
  /** Estimated costs / total costs, 0..1. */
  estimatedShare: number;
};

export type ConfidenceReason =
  | 'sem-turnos'
  | 'sem-recebido'
  | 'poucos-turnos'
  | 'recebido-incompleto'
  | 'custos-desconhecidos'
  | 'muitas-estimativas';

export function confidence(i: ConfidenceInput): { level: ConfidenceLevel; reasons: ConfidenceReason[] } {
  const T = CONFIDENCE_THRESHOLDS;
  if (i.closedShifts === 0) return { level: 'insuficiente', reasons: ['sem-turnos'] };
  if (i.tripsWithEarnings === 0) return { level: 'insuficiente', reasons: ['sem-recebido'] };

  const completeness = i.tripsWithShift === 0 ? 0 : i.tripsWithEarnings / i.tripsWithShift;
  const reasons: ConfidenceReason[] = [];
  if (i.closedShifts < T.minShiftsHigh) reasons.push('poucos-turnos');
  if (completeness < T.minCompletenessHigh) reasons.push('recebido-incompleto');
  if (i.hasUnknownCosts) reasons.push('custos-desconhecidos');
  if (i.estimatedShare > T.maxEstimatedShareHigh) reasons.push('muitas-estimativas');

  if (i.closedShifts < T.minShiftsMedium || completeness < T.minCompletenessMedium || i.hasUnknownCosts) {
    return { level: 'baixa', reasons };
  }
  if (reasons.length > 0) return { level: 'media', reasons };
  return { level: 'alta', reasons };
}
