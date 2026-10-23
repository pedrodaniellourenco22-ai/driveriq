import { describe, expect, it } from 'vitest';
import { formatDate, formatDistance, formatDuration, formatMoney, formatTime } from '@/i18n/pt-PT';

// Normalise the narrow/non-breaking spaces Intl uses so assertions stay readable.
const plain = (s: string) => s.replace(/[  ]/g, ' ');

describe('pt-PT formatters', () => {
  it('formats euros with a decimal comma and the € sign after the value', () => {
    expect(plain(formatMoney(1234567))).toBe('12 345,67 €');
    expect(plain(formatMoney(5))).toBe('0,05 €');
  });

  it('groups thousands from four digits (1 234,56 €), unlike the pt-PT default', () => {
    expect(plain(formatMoney(158124))).toBe('1 581,24 €');
    expect(plain(formatDistance(1_459_600))).toBe('1 459,6 km');
  });

  it('shows an em dash for unknown values, never €0', () => {
    expect(formatMoney(null)).toBe('—');
    expect(formatMoney(undefined)).toBe('—');
    expect(formatDistance(null)).toBe('—');
    expect(formatDuration(null)).toBe('—');
  });

  it('keeps a known zero as zero', () => {
    expect(plain(formatMoney(0))).toBe('0,00 €');
  });

  it('formats distances in metres and kilometres', () => {
    expect(formatDistance(850)).toBe('850 m');
    expect(formatDistance(12340)).toBe('12,3 km');
  });

  it('formats dates and times in the Europe/Lisbon timezone, 24h', () => {
    // 23:30 UTC on 30 June is 00:30 on 1 July in Lisbon (summer time, UTC+1).
    const d = new Date('2026-06-30T23:30:00Z');
    expect(formatDate(d)).toBe('01/07/2026');
    expect(formatTime(d)).toBe('00:30');
  });

  it('formats durations', () => {
    expect(formatDuration(3 * 3600 + 25 * 60)).toBe('3h 25min');
    expect(formatDuration(45 * 60)).toBe('45min');
  });
});
