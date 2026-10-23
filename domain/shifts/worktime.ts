// Worked time = shift duration − pauses. Pauses are clipped to the shift and
// overlapping pauses are merged, so time is never subtracted twice.

export type PauseInterval = { startedAt: Date; endedAt: Date | null };

export type WorkTime = {
  /** Seconds from shift start to end (or to `now` while open). */
  elapsedSeconds: number;
  pausedSeconds: number;
  workedSeconds: number;
  /** A pause is currently open. */
  onPause: boolean;
};

export function workTime(startedAt: Date, endedAt: Date | null, pauses: PauseInterval[], now: Date): WorkTime {
  const end = (endedAt ?? now).getTime();
  const start = startedAt.getTime();
  const elapsed = Math.max(0, end - start);

  const clipped = pauses
    .map((p) => [Math.max(start, p.startedAt.getTime()), Math.min(end, (p.endedAt ?? new Date(end)).getTime())] as const)
    .filter(([a, b]) => b > a)
    .sort((x, y) => x[0] - y[0]);

  let paused = 0;
  let curA = -1;
  let curB = -1;
  for (const [a, b] of clipped) {
    if (a > curB) {
      if (curB > curA) paused += curB - curA;
      curA = a;
      curB = b;
    } else {
      curB = Math.max(curB, b);
    }
  }
  if (curB > curA) paused += curB - curA;

  const onPause = endedAt == null && pauses.some((p) => p.endedAt == null);
  return {
    elapsedSeconds: Math.round(elapsed / 1000),
    pausedSeconds: Math.round(paused / 1000),
    workedSeconds: Math.round((elapsed - paused) / 1000),
    onPause,
  };
}
