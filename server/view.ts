// Reads the shared page filters from the URL: which data set (real or DEMO)
// and which period. Real data is always the default.

import { parseLisbonDateTime } from '@/domain/input/parse';

export type DataView = 'real' | 'demo';
export type PeriodKey = 'hoje' | '7d' | '30d' | 'tudo';

type Params = Record<string, string | string[] | undefined>;

const first = (v: string | string[] | undefined) => (Array.isArray(v) ? v[0] : v);

export function readView(params: Params): DataView {
  return first(params.dados) === 'demo' ? 'demo' : 'real';
}

export function readPeriod(params: Params, fallback: PeriodKey = '7d'): PeriodKey {
  const p = first(params.periodo);
  return p === 'hoje' || p === '7d' || p === '30d' || p === 'tudo' ? p : fallback;
}

/** Start of the period, counted from midnight in Lisbon. Undefined for "tudo". */
export function periodStart(period: PeriodKey, now = new Date()): Date | undefined {
  if (period === 'tudo') return undefined;
  const days = period === 'hoje' ? 0 : period === '7d' ? 6 : 29;
  // Calendar day in Lisbon, `days` days ago, then its local midnight.
  const day = new Date(now.getTime() - days * 24 * 3600_000);
  const lisbonDate = new Intl.DateTimeFormat('en-CA', { timeZone: 'Europe/Lisbon' }).format(day); // YYYY-MM-DD
  const parsed = parseLisbonDateTime(`${lisbonDate}T00:00`);
  return parsed.ok && parsed.value ? parsed.value : undefined;
}

/** Builds a query string keeping the current filters and overriding some. */
export function withParams(base: string, current: { dados?: DataView; periodo?: PeriodKey }, overrides: Record<string, string | undefined>) {
  const q = new URLSearchParams();
  const merged: Record<string, string | undefined> = { dados: current.dados === 'demo' ? 'demo' : undefined, periodo: current.periodo, ...overrides };
  for (const [k, v] of Object.entries(merged)) if (v) q.set(k, v);
  const s = q.toString();
  return s ? `${base}?${s}` : base;
}
