// Zones from Portuguese addresses. `cp4` is the fine zone (4-digit postal-code
// prefix, or the locality name when there is no code); `label` is the coarse
// zone (municipality when it can be derived) used to pool samples; `locality`
// is the place name as written. Pure functions, no network.

import { concelhoFromCp4, concelhoFromName } from './concelhos';

export type Zone = { cp4: string; label: string; locality: string };

const CP_FULL = /\b(\d{4})-\d{3}\b/;
const CP_SHORT = /\b(\d{4})\s+([A-Za-zÀ-ÿ][^,]*)/; // "1350 Lisbon"
// "Portugal" as some Bolt addresses write it, in the passenger's language.
const COUNTRY = /^(PT|PRT|Portugal|Portugália|Portugalia|Portogallo|Португалија|Португалия|Портуґалія|Португалія|פורטוגל|葡萄牙|ポルトガル)$/i;

function normaliseLocality(s: string): string {
  return s.replace(/^(Lisbonne|Lisbon|Lissabon)$/i, 'Lisboa').trim();
}

/**
 * Extracts the zone from addresses such as
 * "R. Xavier de Araújo, 1600-226 Lisboa, Portugal", "Av Sintra, Casal de Cambra 2605-871, Portugal",
 * "Avenida de Brasília, 1350 Lisbon, PRT" or "Rua Romulo de Carvalho, Queluz, Portugal".
 */
export function zoneFromAddress(address: string | null | undefined): Zone | null {
  if (!address) return null;
  const parts = address.split(',').map((p) => p.trim()).filter((p) => p && !COUNTRY.test(p));

  let cp4: string | null = null;
  let locality: string | null = null;
  const full = CP_FULL.exec(address);
  if (full) {
    cp4 = full[1];
    const after = address.slice(full.index + full[0].length).split(',')[0].trim();
    const beforeParts = address.slice(0, full.index).split(',');
    const before = beforeParts[beforeParts.length - 1].trim();
    locality = after && !COUNTRY.test(after) ? after : before;
  } else {
    const short = parts.map((p) => CP_SHORT.exec(p)).find(Boolean);
    if (short) {
      cp4 = short[1];
      locality = short[2];
    } else if (parts.length >= 2) {
      locality = parts[parts.length - 1]; // "…, Queluz, Portugal"
    }
  }
  if (!locality && !cp4) return null;

  const loc = normaliseLocality(locality || cp4 || '');
  const concelho = (cp4 && concelhoFromCp4(cp4)) || concelhoFromName(loc);
  return { cp4: cp4 ?? `nome:${loc}`, label: concelho ?? loc, locality: loc };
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
