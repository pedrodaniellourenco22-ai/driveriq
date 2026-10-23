'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import { requireUserId } from '@/server/auth/session';
import { TripsRepository, type TripInput } from '@/server/db/trips-repository';
import { parseEurosToCents, parseKmToMetres, parseLisbonDateTime } from '@/domain/input/parse';
import { fail, ok, text, toFailure, type ActionResult } from './result';

function revalidateTrips(shiftId?: string | null) {
  revalidatePath('/viagens');
  revalidatePath('/dashboard');
  revalidatePath('/turno');
  if (shiftId) revalidatePath(`/turno/${shiftId}`);
}

/** Reads a manual trip. Empty money/distance fields stay unknown (null), never 0. */
function readTrip(fd: FormData): { data: TripInput } | { error: string } {
  const startedAt = parseLisbonDateTime(text(fd, 'startedAt'));
  const endedAt = parseLisbonDateTime(text(fd, 'endedAt'));
  const distance = parseKmToMetres(text(fd, 'distance'));
  const fare = parseEurosToCents(text(fd, 'fare'));
  const tips = parseEurosToCents(text(fd, 'tips'));
  const fee = parseEurosToCents(text(fd, 'fee'));
  const tolls = parseEurosToCents(text(fd, 'tolls'));

  if (!startedAt.ok || !startedAt.value) return { error: 'Indique a data e hora de início da viagem.' };
  if (!endedAt.ok) return { error: endedAt.error };
  if (endedAt.value && endedAt.value < startedAt.value) return { error: 'O fim da viagem não pode ser antes do início.' };
  for (const [r, label] of [[distance, 'Distância'], [fare, 'Tarifa'], [tips, 'Gorjeta'], [fee, 'Comissão'], [tolls, 'Portagens']] as const) {
    if (!r.ok) return { error: `${label}: ${r.error}` };
    if (r.value != null && r.value < 0) return { error: `${label}: o valor não pode ser negativo.` };
  }
  if (!distance.ok || !fare.ok || !tips.ok || !fee.ok || !tolls.ok) return { error: 'Dados inválidos.' };

  return {
    data: {
      startedAt: startedAt.value,
      endedAt: endedAt.value,
      distanceM: distance.value,
      grossFareCents: fare.value,
      tipsCents: tips.value,
      platformFeeCents: fee.value,
      tollsCents: tolls.value,
      platformId: text(fd, 'platformId'),
      shiftId: text(fd, 'shiftId'),
      source: 'manual',
    },
  };
}

export async function createTrip(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const r = readTrip(fd);
    if ('error' in r) return fail(r.error);
    await new TripsRepository(userId).create(r.data);
    revalidateTrips(r.data.shiftId);
    return ok('Viagem registada.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function updateTrip(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const id = text(fd, 'id');
    const r = readTrip(fd);
    if ('error' in r) return fail(r.error);
    const repo = new TripsRepository(userId);
    const existing = id ? await repo.findById(id) : null;
    if (!existing || existing.isDemo) return fail('Viagem não encontrada.');
    // Imported values are preserved the first time a user corrects an imported trip.
    const originalValues =
      existing.source === 'imported' && existing.originalValues == null
        ? {
            startedAt: existing.startedAt.toISOString(),
            endedAt: existing.endedAt?.toISOString() ?? null,
            distanceM: existing.distanceM,
            grossFareCents: existing.grossFareCents,
            tipsCents: existing.tipsCents,
            platformFeeCents: existing.platformFeeCents,
            tollsCents: existing.tollsCents,
          }
        : undefined;
    await repo.update(existing.id, {
      ...r.data,
      source: existing.source === 'imported' ? 'imported' : 'manual',
      originalValues,
    });
    revalidateTrips(r.data.shiftId ?? existing.shiftId);
    return ok('Alterações guardadas.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function deleteTrip(fd: FormData): Promise<ActionResult> {
  const id = text(fd, 'id');
  try {
    const userId = await requireUserId();
    if (!id || !(await new TripsRepository(userId).delete(id))) return fail('Viagem não encontrada.');
    revalidateTrips(text(fd, 'shiftId'));
  } catch (e) {
    return toFailure(e);
  }
  redirect(text(fd, 'returnTo') === 'turno' && text(fd, 'shiftId') ? `/turno/${text(fd, 'shiftId')}` : '/viagens');
}
