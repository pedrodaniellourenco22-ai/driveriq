// Shift facts derived only from what the driver recorded. No estimates here.

/** Duration of a finished shift in seconds. Null while open or if the times are inconsistent. */
export function shiftDurationSeconds(startedAt: Date, endedAt: Date | null | undefined): number | null {
  if (!endedAt) return null;
  const s = Math.round((endedAt.getTime() - startedAt.getTime()) / 1000);
  return s >= 0 ? s : null;
}

/** Total distance driven from the odometer, in metres. Null when either reading is missing or inconsistent. */
export function odometerDistanceMetres(startM: number | null | undefined, endM: number | null | undefined): number | null {
  if (startM == null || endM == null) return null;
  const d = endM - startM;
  return d >= 0 ? d : null;
}
