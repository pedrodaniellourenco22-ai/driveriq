// Cost allocation rules (docs/finance-definitions.md):
// - Time-based costs (per day/week/month/year) are spread over Lisbon calendar days.
// - one_off costs count on their date.
// - per_km costs are multiplied by km driven; unknown km → unknown cost.
// - Energy is estimated (consumption × price × km) only for shifts without a recorded energy cost.

export type CostPeriodKey = 'per_day' | 'per_week' | 'per_month' | 'per_year' | 'per_km' | 'one_off';

export type CostLine = {
  amountCents: number;
  period: CostPeriodKey;
  /** 'estimated' costs go to the estimated bucket; anything else is known. */
  source: string;
  validFrom: Date | null;
  validTo: Date | null;
  createdAt: Date;
};

export type Split = { knownCents: number; estimatedCents: number };

const LISBON = 'Europe/Lisbon';
const dayKey = (d: Date) => new Intl.DateTimeFormat('en-CA', { timeZone: LISBON }).format(d); // YYYY-MM-DD

/** Lisbon calendar days touched by [from, to], as YYYY-MM-DD, oldest first. */
export function lisbonDays(from: Date, to: Date): string[] {
  const days: string[] = [];
  const last = dayKey(to);
  // Step by 12h so DST changes never skip a calendar day; dedupe as we go.
  for (let t = from.getTime(); ; t += 12 * 3600_000) {
    const k = dayKey(new Date(t));
    if (days[days.length - 1] !== k) days.push(k);
    if (k === last || t > to.getTime()) break;
  }
  return days;
}

function daysInMonth(day: string): number {
  const [y, m] = day.split('-').map(Number);
  return new Date(Date.UTC(y, m, 0)).getUTCDate();
}

function daysInYear(day: string): number {
  const y = Number(day.slice(0, 4));
  return (y % 4 === 0 && y % 100 !== 0) || y % 400 === 0 ? 366 : 365;
}

/** Cost of one time-based line on one calendar day, in (fractional) cents. */
function dailyCents(c: CostLine, day: string): number {
  switch (c.period) {
    case 'per_day':
      return c.amountCents;
    case 'per_week':
      return c.amountCents / 7;
    case 'per_month':
      return c.amountCents / daysInMonth(day);
    case 'per_year':
      return c.amountCents / daysInYear(day);
    case 'one_off':
      return dayKey(c.validFrom ?? c.createdAt) === day ? c.amountCents : 0;
    case 'per_km':
      return 0;
  }
}

function activeOn(c: CostLine, day: string): boolean {
  if (c.period === 'one_off') return true; // dated by validFrom/createdAt
  if (c.validFrom && day < dayKey(c.validFrom)) return false;
  if (c.validTo && day > dayKey(c.validTo)) return false;
  return true;
}

/** Time-based costs for the given calendar days, split into known and estimated. */
export function timeCostsForDays(costs: CostLine[], days: string[]): Split {
  let known = 0;
  let estimated = 0;
  for (const c of costs) {
    if (c.period === 'per_km') continue;
    let sum = 0;
    for (const d of days) if (activeOn(c, d)) sum += dailyCents(c, d);
    if (c.source === 'estimated') estimated += sum;
    else known += sum;
  }
  return { knownCents: Math.round(known), estimatedCents: Math.round(estimated) };
}

/** Per-km costs for a distance. Null when the distance is unknown and there are per-km costs. */
export function perKmCosts(costs: CostLine[], metres: number | null): Split | null {
  const lines = costs.filter((c) => c.period === 'per_km');
  if (lines.length === 0) return { knownCents: 0, estimatedCents: 0 };
  if (metres == null) return null;
  let known = 0;
  let estimated = 0;
  for (const c of lines) {
    const v = (c.amountCents * metres) / 1000;
    if (c.source === 'estimated') estimated += v;
    else known += v;
  }
  return { knownCents: Math.round(known), estimatedCents: Math.round(estimated) };
}

export type VehicleEnergy = {
  /** Wh (electric) or ml (fuel) per 100 km. */
  consumptionPer100km: number | null;
  /** Cents per kWh or per litre. */
  energyCostDefault: number | null;
};

/** Estimated energy cost for a distance, or null when any input is missing. */
export function estimateEnergyCents(v: VehicleEnergy | null, metres: number | null): number | null {
  if (!v || v.consumptionPer100km == null || v.energyCostDefault == null || metres == null) return null;
  // (Wh|ml per 100 km) / 1000 = kWh|L per 100 km; × km / 100 × price.
  const units = (v.consumptionPer100km / 1000) * (metres / 1000 / 100);
  return Math.round(units * v.energyCostDefault);
}

export const ENERGY_CATEGORIES = ['combustivel', 'carregamento'] as const;
