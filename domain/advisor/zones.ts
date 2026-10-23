// Zones from Portuguese addresses. A zone is the 4-digit postal-code prefix
// (CP4), which is stable and fine enough for waiting-time statistics, plus a
// readable locality label. Pure functions, no network.

export type Zone = { cp4: string; label: string };

const CP_RE = /\b(\d{4})-\d{3}\b/;

/**
 * Extracts the zone from addresses such as
 * "R. Xavier de Araújo, 1600-226 Lisboa, Portugal" or "Av Sintra, Casal de Cambra 2605-871, Portugal".
 * Returns null when there is no postal code.
 */
export function zoneFromAddress(address: string | null | undefined): Zone | null {
  if (!address) return null;
  const m = CP_RE.exec(address);
  if (!m) return null;
  const cp4 = m[1];
  // Locality: the words right after the postal code, or right before it.
  const after = address.slice(m.index + m[0].length).split(',')[0].trim();
  const beforeParts = address.slice(0, m.index).split(',');
  const before = beforeParts[beforeParts.length - 1].trim();
  const label = (after && !/^(PT|PRT|Portugal)$/i.test(after) ? after : before) || cp4;
  return { cp4, label: normaliseLocality(label) };
}

function normaliseLocality(s: string): string {
  return s.replace(/^Lisbonne$/i, 'Lisboa').replace(/^Lisbon$/i, 'Lisboa');
}

export type TimeBand = 'madrugada' | 'manha' | 'almoco' | 'tarde' | 'final-tarde' | 'noite';

/** Coarse time bands, so each zone has enough samples. Hour in Lisbon time. */
export function timeBand(hour: number): TimeBand {
  if (hour < 6) return 'madrugada';
  if (hour < 11) return 'manha';
  if (hour < 14) return 'almoco';
  if (hour < 17) return 'tarde';
  if (hour < 20) return 'final-tarde';
  return 'noite';
}

export type DayType = 'util' | 'fim-de-semana';

/** 0 = Sunday … 6 = Saturday. */
export function dayType(weekday: number): DayType {
  return weekday === 0 || weekday === 6 ? 'fim-de-semana' : 'util';
}

export type Season = 'verao' | 'escolar' | 'natal';

/** Season of a date (month 1–12, day 1–31). */
export function season(month: number, day: number): Season {
  if ((month === 12 && day >= 20) || (month === 1 && day <= 6)) return 'natal';
  if (month === 7 || month === 8 || (month === 9 && day <= 15) || (month === 6 && day >= 20)) return 'verao';
  return 'escolar';
}
