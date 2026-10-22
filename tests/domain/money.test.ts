import { describe, expect, it } from 'vitest';
import { addCents, divideCents, subtractCents } from '@/domain/money';

describe('money helpers', () => {
  it('adds and subtracts integer cents', () => {
    expect(addCents(1050, 250)).toBe(1300);
    expect(subtractCents(1050, 250)).toBe(800);
  });

  it('propagates unknown values instead of treating them as zero', () => {
    expect(addCents(1050, null)).toBeNull();
    expect(addCents(undefined, 250)).toBeNull();
    expect(subtractCents(null, 250)).toBeNull();
  });

  it('keeps zero as a known value', () => {
    expect(addCents(0, 0)).toBe(0);
    expect(subtractCents(0, 500)).toBe(-500);
  });

  it('returns null when dividing by zero or by an unknown value', () => {
    expect(divideCents(1000, 0)).toBeNull();
    expect(divideCents(1000, null)).toBeNull();
    expect(divideCents(1000, 4)).toBe(250);
  });
});
