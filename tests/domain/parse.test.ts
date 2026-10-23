import { describe, expect, it } from 'vitest';
import {
  centsToInputValue,
  metresToKmInputValue,
  parseEurosToCents,
  parseKmToMetres,
  parseOdometerKmToMetres,
  parseLisbonDateTime,
  toLisbonInputValue,
} from '@/domain/input/parse';

describe('parseEurosToCents', () => {
  it.each([
    ['12,50', 1250],
    ['12.50', 1250],
    ['7', 700],
    ['0', 0],
    ['1 234,56', 123456],
    ['1.234,56', 123456],
    ['€ 9,9', 990],
    ['0,05', 5],
  ])('%s → %i cents', (input, cents) => {
    expect(parseEurosToCents(input)).toEqual({ ok: true, value: cents });
  });

  it('treats an empty field as unknown, not zero', () => {
    expect(parseEurosToCents('')).toEqual({ ok: true, value: null });
    expect(parseEurosToCents('   ')).toEqual({ ok: true, value: null });
    expect(parseEurosToCents(undefined)).toEqual({ ok: true, value: null });
  });

  it('rejects malformed values', () => {
    for (const bad of ['abc', '12,345', '1,2,3', '12..5']) {
      expect(parseEurosToCents(bad).ok).toBe(false);
    }
  });
});

describe('parseKmToMetres', () => {
  it('converts kilometres with comma or dot', () => {
    expect(parseKmToMetres('12,3')).toEqual({ ok: true, value: 12300 });
    expect(parseKmToMetres('0.85')).toEqual({ ok: true, value: 850 });
  });

  it('keeps empty as unknown and rejects negatives and text', () => {
    expect(parseKmToMetres('')).toEqual({ ok: true, value: null });
    expect(parseKmToMetres('-3').ok).toBe(false);
    expect(parseKmToMetres('dez').ok).toBe(false);
  });
});

describe('parseOdometerKmToMetres', () => {
  it('reads whole km with pt-PT thousands separators', () => {
    expect(parseOdometerKmToMetres('48250')).toEqual({ ok: true, value: 48_250_000 });
    expect(parseOdometerKmToMetres('48.250')).toEqual({ ok: true, value: 48_250_000 });
    expect(parseOdometerKmToMetres('48 250')).toEqual({ ok: true, value: 48_250_000 });
  });

  it('keeps empty as unknown and rejects decimals or text', () => {
    expect(parseOdometerKmToMetres('')).toEqual({ ok: true, value: null });
    expect(parseOdometerKmToMetres('48250,5').ok).toBe(false);
    expect(parseOdometerKmToMetres('abc').ok).toBe(false);
  });
});

describe('Lisbon date-time handling', () => {
  it('reads form values as Lisbon wall-clock time in winter (UTC+0)', () => {
    const r = parseLisbonDateTime('2026-01-15T08:30');
    expect(r).toEqual({ ok: true, value: new Date('2026-01-15T08:30:00Z') });
  });

  it('reads form values as Lisbon wall-clock time in summer (UTC+1)', () => {
    const r = parseLisbonDateTime('2026-07-15T08:30');
    expect(r).toEqual({ ok: true, value: new Date('2026-07-15T07:30:00Z') });
  });

  it('round-trips through toLisbonInputValue', () => {
    for (const v of ['2026-01-15T23:45', '2026-07-01T00:10', '2026-10-25T03:30']) {
      const r = parseLisbonDateTime(v);
      expect(r.ok && toLisbonInputValue(r.value)).toBe(v);
    }
  });

  it('keeps empty as null and rejects malformed values', () => {
    expect(parseLisbonDateTime('')).toEqual({ ok: true, value: null });
    expect(parseLisbonDateTime('23/10/2026 08:30').ok).toBe(false);
  });
});

describe('form default helpers', () => {
  it('formats cents and metres for inputs, empty for unknown', () => {
    expect(centsToInputValue(1250)).toBe('12,50');
    expect(centsToInputValue(null)).toBe('');
    expect(metresToKmInputValue(12300)).toBe('12,3');
    expect(metresToKmInputValue(null)).toBe('');
  });
});
