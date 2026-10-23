'use server';

import { revalidatePath } from 'next/cache';
import { redirect } from 'next/navigation';
import { z } from 'zod';
import { requireUserId } from '@/server/auth/session';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { ShiftCostsRepository } from '@/server/db/shift-costs-repository';
import { parseEurosToCents, parseLisbonDateTime, parseOdometerKmToMetres } from '@/domain/input/parse';
import { fail, ok, text, toFailure, type ActionResult } from './result';

const shiftCostCategories = ['combustivel', 'carregamento', 'portagem', 'estacionamento', 'lavagem', 'outro'] as const;

function revalidateShifts(id?: string) {
  revalidatePath('/turno');
  revalidatePath('/dashboard');
  if (id) revalidatePath(`/turno/${id}`);
}

export async function startShift(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const repo = new ShiftsRepository(userId);
    if (await repo.findOpen()) return fail('Já tem um turno em curso. Termine-o antes de iniciar outro.');
    const startedAt = parseLisbonDateTime(text(fd, 'startedAt'));
    const odometer = parseOdometerKmToMetres(text(fd, 'odometerStart'));
    if (!startedAt.ok) return fail(startedAt.error);
    if (!odometer.ok) return fail('Leitura do conta-quilómetros inválida.');
    const shift = await repo.create({
      startedAt: startedAt.value ?? new Date(),
      odometerStartM: odometer.value,
      vehicleId: text(fd, 'vehicleId'),
      status: 'active',
    });
    revalidateShifts(shift.id);
    return ok('Turno iniciado.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function endShift(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const repo = new ShiftsRepository(userId);
    const id = text(fd, 'id');
    const shift = id ? await repo.findById(id) : null;
    if (!shift) return fail('Turno não encontrado.');
    const endedAt = parseLisbonDateTime(text(fd, 'endedAt'));
    const odometer = parseOdometerKmToMetres(text(fd, 'odometerEnd'));
    if (!endedAt.ok) return fail(endedAt.error);
    if (!odometer.ok) return fail('Leitura do conta-quilómetros inválida.');
    const end = endedAt.value ?? new Date();
    if (end < shift.startedAt) return fail('O fim do turno não pode ser antes do início.');
    if (odometer.value != null && shift.odometerStartM != null && odometer.value < shift.odometerStartM) {
      return fail('A leitura final do conta-quilómetros é menor do que a inicial.');
    }
    await repo.update(shift.id, { endedAt: end, odometerEndM: odometer.value, status: 'completed' });
    revalidateShifts(shift.id);
    return ok('Turno terminado.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function updateShift(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const id = text(fd, 'id');
    const startedAt = parseLisbonDateTime(text(fd, 'startedAt'));
    const endedAt = parseLisbonDateTime(text(fd, 'endedAt'));
    const odoStart = parseOdometerKmToMetres(text(fd, 'odometerStart'));
    const odoEnd = parseOdometerKmToMetres(text(fd, 'odometerEnd'));
    if (!startedAt.ok || !startedAt.value) return fail('Indique o início do turno.');
    if (!endedAt.ok) return fail(endedAt.error);
    if (!odoStart.ok || !odoEnd.ok) return fail('Leitura do conta-quilómetros inválida.');
    if (endedAt.value && endedAt.value < startedAt.value) return fail('O fim do turno não pode ser antes do início.');
    if (odoStart.value != null && odoEnd.value != null && odoEnd.value < odoStart.value) {
      return fail('A leitura final do conta-quilómetros é menor do que a inicial.');
    }
    const updated = id
      ? await new ShiftsRepository(userId).update(id, {
          startedAt: startedAt.value,
          endedAt: endedAt.value,
          odometerStartM: odoStart.value,
          odometerEndM: odoEnd.value,
          status: endedAt.value ? 'completed' : 'active',
          notes: text(fd, 'notes'),
          vehicleId: text(fd, 'vehicleId'),
        })
      : null;
    if (!updated) return fail('Turno não encontrado.');
    revalidateShifts(updated.id);
    return ok('Alterações guardadas.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function deleteShift(fd: FormData): Promise<ActionResult> {
  const id = text(fd, 'id');
  try {
    const userId = await requireUserId();
    if (!id || !(await new ShiftsRepository(userId).delete(id))) return fail('Turno não encontrado.');
    revalidateShifts();
  } catch (e) {
    return toFailure(e);
  }
  redirect('/turno');
}

export async function addShiftCost(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const shiftId = text(fd, 'shiftId');
    const category = z.enum(shiftCostCategories).safeParse(text(fd, 'category'));
    const amount = parseEurosToCents(text(fd, 'amount'));
    if (!shiftId) return fail('Turno não encontrado.');
    if (!category.success) return fail('Escolha a categoria.');
    if (!amount.ok) return fail(amount.error);
    if (amount.value == null || amount.value < 0) return fail('Indique um valor válido.');
    await new ShiftCostsRepository(userId).create({ shiftId, category: category.data, amountCents: amount.value });
    revalidateShifts(shiftId);
    return ok('Custo adicionado ao turno.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function deleteShiftCost(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const id = text(fd, 'id');
    if (!id || !(await new ShiftCostsRepository(userId).delete(id))) return fail('Custo não encontrado.');
    revalidateShifts(text(fd, 'shiftId') ?? undefined);
    return ok();
  } catch (e) {
    return toFailure(e);
  }
}
