import { describe, expect, it } from 'vitest';
import { completeWindows } from '@/server/advisor/advisor-service';

describe('completeWindows', () => {
  it('reads day windows from the environment value', () => {
    expect(completeWindows('2026-01-04..2026-09-27')).toEqual([{ from: '2026-01-04', to: '2026-09-27' }]);
    expect(completeWindows('2026-07-23..2026-08-16, 2026-09-13..2026-09-27')).toHaveLength(2);
  });

  it('ignores malformed windows and an empty value', () => {
    expect(completeWindows('2026-1-4..2026-09-27,julho')).toEqual([]);
    expect(completeWindows('')).toEqual([]);
  });
});
