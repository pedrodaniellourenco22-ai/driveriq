// Maps trips read from the Uber Driver and Bolt Driver history screens into
// DriverIQ trips. Pure functions (no database), so the rules are testable.
//
// Value rules (docs/finance-definitions.md):
// - netReceivedCents = what the driver earns for the ride, EXCLUDING tips and toll
//   reimbursements (tolls are paid by the driver and passed through).
// - tollsCents keeps the reimbursed toll; tipsCents keeps the tip, for reference only.
// - Values not shown by the platform stay null (unknown), never 0.

import { createHash } from 'node:crypto';

export type ImportedTrip = {
  platform: 'Uber' | 'Bolt';
  startedAt: Date;
  endedAt: Date | null;
  distanceM: number | null;
  netReceivedCents: number | null;
  grossFareCents: number | null;
  platformFeeCents: number | null;
  tipsCents: number | null;
  tollsCents: number | null;
  originLabel: string | null;
  destLabel: string | null;
  originLat?: number | null;
  originLng?: number | null;
  destLat?: number | null;
  destLng?: number | null;
  externalRef: string;
  fieldSources: Record<string, 'imported' | 'calculated'>;
  originalValues: Record<string, unknown>;
};

/** Collected Uber row (from the "Atividade de rendimentos" list). */
export type UberRow = {
  date: string; // YYYY-MM-DD (Lisbon)
  startTime: string; // HH:MM (Lisbon)
  receivedCents: number; // value shown on the list
  durationSec: number;
  distanceKm: number;
  tollCents: number | null;
  tipCents: number | null;
  pickup: string | null;
  dropoff: string | null;
  product?: string;
  /** Coordinates from the Uber trip detail map, when collected. */
  pickupLat?: number | null;
  pickupLng?: number | null;
  dropoffLat?: number | null;
  dropoffLng?: number | null;
};

/** Collected Bolt row (from the trip detail screen). */
export type BoltRow = {
  date: string;
  startTime: string;
  pickupTime: string | null;
  dropoffTime: string | null;
  distanceKm: number | null;
  durationMin: number | null;
  receivedCents: number; // "Ganhos": base fare + toll − commission (+ tip)
  baseFareCents: number | null;
  tollCents: number | null;
  tipCents: number | null;
  commissionCents: number | null; // shown as a negative amount
  pickup: string | null;
  dropoff: string | null;
  category?: string | null;
};

const LISBON = 'Europe/Lisbon';

/** Lisbon wall-clock date + time → instant (handles summer/winter time). */
export function lisbonInstant(date: string, hhmm: string): Date {
  const guess = new Date(`${date}T${hhmm}:00Z`);
  const offsetMin = (d: Date) => {
    const p = new Intl.DateTimeFormat('en-GB', {
      timeZone: LISBON,
      hourCycle: 'h23',
      year: 'numeric',
      month: '2-digit',
      day: '2-digit',
      hour: '2-digit',
      minute: '2-digit',
    }).formatToParts(d);
    const g = (t: string) => Number(p.find((x) => x.type === t)?.value);
    return (Date.UTC(g('year'), g('month') - 1, g('day'), g('hour'), g('minute')) - d.getTime()) / 60000;
  };
  return new Date(guess.getTime() - offsetMin(guess) * 60000);
}

const ref = (platform: string, ...parts: (string | number | null)[]) =>
  `${platform.toLowerCase()}:` + createHash('sha256').update(parts.join('|')).digest('hex').slice(0, 24);

export function mapUber(r: UberRow): ImportedTrip {
  const startedAt = lisbonInstant(r.date, r.startTime);
  // The listed value is "Os seus rendimentos": it already excludes the toll reimbursement
  // (shown apart as "Reembolsos"; "Saldo da viagem" = rendimentos + reembolsos), confirmed on
  // the Uber trip detail screen. Tips are excluded from Recebido.
  const net = r.receivedCents - (r.tipCents ?? 0);
  return {
    platform: 'Uber',
    startedAt,
    endedAt: new Date(startedAt.getTime() + r.durationSec * 1000),
    distanceM: Math.round(r.distanceKm * 1000),
    netReceivedCents: net,
    grossFareCents: null,
    platformFeeCents: null,
    tipsCents: r.tipCents,
    tollsCents: r.tollCents,
    originLabel: r.pickup,
    destLabel: r.dropoff,
    originLat: r.pickupLat ?? null,
    originLng: r.pickupLng ?? null,
    destLat: r.dropoffLat ?? null,
    destLng: r.dropoffLng ?? null,
    externalRef: ref('uber', r.date, r.startTime, r.receivedCents, r.distanceKm),
    fieldSources: { netReceived: 'calculated', distance: 'imported', startedAt: 'imported', endedAt: 'calculated' },
    originalValues: { ...r, detailTexts: undefined },
  };
}

export function mapBolt(r: BoltRow): ImportedTrip {
  const startedAt = lisbonInstant(r.date, r.startTime);
  let endedAt = r.dropoffTime ? lisbonInstant(r.date, r.dropoffTime) : null;
  if (endedAt && endedAt < startedAt) endedAt = new Date(endedAt.getTime() + 24 * 3600_000); // past midnight
  const fee = r.commissionCents != null ? Math.abs(r.commissionCents) : null;
  const net = r.receivedCents - (r.tollCents ?? 0) - (r.tipCents ?? 0);
  return {
    platform: 'Bolt',
    startedAt,
    endedAt,
    distanceM: r.distanceKm != null ? Math.round(r.distanceKm * 1000) : null,
    netReceivedCents: net,
    grossFareCents: r.baseFareCents,
    platformFeeCents: fee,
    tipsCents: r.tipCents,
    tollsCents: r.tollCents,
    originLabel: r.pickup,
    destLabel: r.dropoff,
    externalRef: ref('bolt', r.date, r.startTime, r.receivedCents),
    fieldSources: { netReceived: 'calculated', grossFare: 'imported', platformFee: 'imported', distance: 'imported', startedAt: 'imported', endedAt: 'imported' },
    originalValues: { ...r },
  };
}
