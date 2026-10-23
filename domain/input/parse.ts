// Parsing of user-typed values (pt-PT conventions) into storage units.
// Pure functions: an empty field means "unknown" (null), never 0.

export type Parsed<T> = { ok: true; value: T | null } | { ok: false; error: string };

const LISBON = 'Europe/Lisbon';

/** Accepts "12,50", "12.50", "1 234,56", "1.234,56", "€ 7". Empty → null. */
export function parseEurosToCents(raw: string | null | undefined): Parsed<number> {
  const s = (raw ?? '').replace(/[€\s  ]/g, '');
  if (s === '') return { ok: true, value: null };
  let normalised = s;
  if (s.includes(',')) {
    // pt-PT: dots are thousands separators, the comma is the decimal mark.
    normalised = s.replace(/\./g, '').replace(',', '.');
  }
  if (!/^-?\d+(\.\d{1,2})?$/.test(normalised)) {
    return { ok: false, error: 'Valor em euros inválido (use, por exemplo, 12,50).' };
  }
  return { ok: true, value: Math.round(Number(normalised) * 100) };
}

/** Accepts "12,3" or "12.3" kilometres. Empty → null. */
export function parseKmToMetres(raw: string | null | undefined): Parsed<number> {
  const s = (raw ?? '').replace(/\s/g, '').replace(',', '.');
  if (s === '') return { ok: true, value: null };
  if (!/^\d+(\.\d{1,3})?$/.test(s)) {
    return { ok: false, error: 'Distância inválida (use, por exemplo, 12,3).' };
  }
  return { ok: true, value: Math.round(Number(s) * 1000) };
}

/**
 * Odometer reading in whole kilometres. Dots and spaces are thousands separators
 * ("48.250" and "48 250" are 48 250 km). Empty → null.
 */
export function parseOdometerKmToMetres(raw: string | null | undefined): Parsed<number> {
  const s = (raw ?? '').replace(/[\s.  ]/g, '');
  if (s === '') return { ok: true, value: null };
  if (!/^\d{1,7}$/.test(s)) {
    return { ok: false, error: 'Leitura do conta-quilómetros inválida (use km inteiros, por exemplo 48250).' };
  }
  return { ok: true, value: Number(s) * 1000 };
}

/** Offset of Europe/Lisbon from UTC, in minutes, at the given instant. */
function lisbonOffsetMinutes(at: Date): number {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: LISBON,
    hourCycle: 'h23',
    year: 'numeric', month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit', second: '2-digit',
  }).formatToParts(at);
  const get = (t: string) => Number(parts.find((p) => p.type === t)?.value);
  const asUtc = Date.UTC(get('year'), get('month') - 1, get('day'), get('hour'), get('minute'), get('second'));
  return Math.round((asUtc - at.getTime()) / 60000);
}

/** Parses a datetime-local value ("2026-10-23T08:30") as Lisbon wall-clock time. Empty → null. */
export function parseLisbonDateTime(raw: string | null | undefined): Parsed<Date> {
  const s = (raw ?? '').trim();
  if (s === '') return { ok: true, value: null };
  const m = /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2})$/.exec(s);
  if (!m) return { ok: false, error: 'Data e hora inválidas.' };
  const [, y, mo, d, h, mi] = m.map(Number);
  const guess = new Date(Date.UTC(y, mo - 1, d, h, mi));
  // Two passes handle instants next to a daylight-saving change.
  let result = new Date(guess.getTime() - lisbonOffsetMinutes(guess) * 60000);
  result = new Date(guess.getTime() - lisbonOffsetMinutes(result) * 60000);
  return { ok: true, value: result };
}

/** Formats a Date as a datetime-local value in Lisbon time, for form defaults. */
export function toLisbonInputValue(date: Date | null | undefined): string {
  if (!date) return '';
  const local = new Date(date.getTime() + lisbonOffsetMinutes(date) * 60000);
  return local.toISOString().slice(0, 16);
}

/** Cents → "12,50" for form defaults. Null → "". */
export function centsToInputValue(cents: number | null | undefined): string {
  if (cents == null) return '';
  return (cents / 100).toFixed(2).replace('.', ',');
}

/** Odometer metres → whole km for form defaults. Null → "". */
export function odometerToInputValue(metres: number | null | undefined): string {
  return metres == null ? '' : String(Math.round(metres / 1000));
}

/** Metres → "12,3" km for form defaults. Null → "". */
export function metresToKmInputValue(metres: number | null | undefined): string {
  if (metres == null) return '';
  return String(Number((metres / 1000).toFixed(3))).replace('.', ',');
}
