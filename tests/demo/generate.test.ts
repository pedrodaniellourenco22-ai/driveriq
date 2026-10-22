import { describe, expect, it } from 'vitest';
import { generateDemoData } from '@/server/demo/generate';

const now = new Date('2026-10-23T12:00:00Z');

describe('generateDemoData', () => {
  it('is deterministic for the same seed and date', () => {
    expect(generateDemoData(now)).toEqual(generateDemoData(now));
  });

  it('uses a DEMO platform name, never a real platform', () => {
    const d = generateDemoData(now);
    expect(d.platformName).toContain('DEMO');
    expect(d.vehicle.name).toContain('DEMO');
  });

  it('keeps every trip inside its shift and in the past', () => {
    for (const s of generateDemoData(now).shifts) {
      expect(s.endedAt.getTime()).toBeLessThan(now.getTime());
      for (const t of s.trips) {
        expect(t.startedAt.getTime()).toBeGreaterThanOrEqual(s.startedAt.getTime());
        expect(t.endedAt.getTime()).toBeLessThanOrEqual(s.endedAt.getTime());
      }
    }
  });

  it('has consistent odometer readings when present', () => {
    for (const s of generateDemoData(now).shifts) {
      if (s.odometerStartM != null && s.odometerEndM != null) {
        expect(s.odometerEndM).toBeGreaterThan(s.odometerStartM);
      }
    }
  });

  it('leaves some values unknown on purpose', () => {
    const trips = generateDemoData(now).shifts.flatMap((s) => s.trips);
    expect(trips.some((t) => t.platformFeeCents === null)).toBe(true);
    expect(trips.some((t) => t.platformFeeCents !== null)).toBe(true);
  });
});
