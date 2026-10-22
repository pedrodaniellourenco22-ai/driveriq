// Domain types — pure TypeScript, no React, no database.

export type ProvenanceSource = 'imported' | 'manual' | 'calculated' | 'estimated' | 'unknown';

export interface LabelledValue<T> {
  value: T;
  source: ProvenanceSource;
}

export type MoneyCents = number; // integer cents, never float euros
export type DistanceMetres = number;
export type DurationSeconds = number;
