'use server';

import { revalidatePath } from 'next/cache';
import { z } from 'zod';
import { requireUserId } from '@/server/auth/session';
import { VehiclesRepository } from '@/server/db/vehicles-repository';
import { CostItemsRepository } from '@/server/db/cost-items-repository';
import { parseEurosToCents } from '@/domain/input/parse';
import { fail, ok, text, toFailure, type ActionResult } from './result';

const fuelTypes = ['electric', 'hybrid', 'petrol', 'diesel'] as const;
const costKinds = ['fixed', 'variable'] as const;
const periods = ['per_day', 'per_week', 'per_month', 'per_year', 'per_km', 'one_off'] as const;

/** "16,5" kWh or L per 100 km → integer Wh or ml per 100 km. Empty → null. */
function parseConsumption(raw: string | null): { ok: true; value: number | null } | { ok: false } {
  if (raw == null) return { ok: true, value: null };
  const s = raw.replace(',', '.');
  if (!/^\d+(\.\d{1,2})?$/.test(s)) return { ok: false };
  return { ok: true, value: Math.round(Number(s) * 1000) };
}

function readVehicle(fd: FormData) {
  const name = text(fd, 'name');
  const fuelType = z.enum(fuelTypes).safeParse(text(fd, 'fuelType'));
  const consumption = parseConsumption(text(fd, 'consumption'));
  const energy = parseEurosToCents(text(fd, 'energyCost'));
  if (!name) return fail('Indique um nome para o veículo.');
  if (name.length > 80) return fail('O nome é demasiado longo.');
  if (!fuelType.success) return fail('Escolha o tipo de energia.');
  if (!consumption.ok) return fail('Consumo inválido (use, por exemplo, 16,5).');
  if (!energy.ok) return fail('Preço da energia inválido (use, por exemplo, 0,22).');
  return { name, fuelType: fuelType.data, consumptionPer100km: consumption.value, energyCostDefault: energy.value };
}

export async function createVehicle(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const data = readVehicle(fd);
    if ('ok' in data) return data;
    await new VehiclesRepository(userId).create(data);
    revalidatePath('/custos');
    return ok('Veículo adicionado.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function updateVehicle(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const id = text(fd, 'id');
    const data = readVehicle(fd);
    if ('ok' in data) return data;
    if (!id || !(await new VehiclesRepository(userId).update(id, data))) {
      return fail('Veículo não encontrado.');
    }
    revalidatePath('/custos');
    return ok('Alterações guardadas.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function deleteVehicle(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const id = text(fd, 'id');
    if (!id || !(await new VehiclesRepository(userId).delete(id))) return fail('Veículo não encontrado.');
    revalidatePath('/custos');
    return ok();
  } catch (e) {
    return toFailure(e);
  }
}

export async function createCostItem(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const category = text(fd, 'category');
    const costKind = z.enum(costKinds).safeParse(text(fd, 'costKind'));
    const period = z.enum(periods).safeParse(text(fd, 'period'));
    const amount = parseEurosToCents(text(fd, 'amount'));
    const estimated = fd.get('estimated') === 'on';
    if (!category) return fail('Escolha a categoria.');
    if (!costKind.success) return fail('Escolha se o custo é fixo ou variável.');
    if (!period.success) return fail('Escolha o período.');
    if (!amount.ok) return fail(amount.error);
    if (amount.value == null) return fail('Indique o valor.');
    if (amount.value < 0) return fail('O valor não pode ser negativo.');
    await new CostItemsRepository(userId).create({
      category,
      costKind: costKind.data,
      period: period.data,
      amountCents: amount.value,
      vehicleId: text(fd, 'vehicleId'),
      source: estimated ? 'estimated' : 'manual',
      notes: text(fd, 'notes'),
    });
    revalidatePath('/custos');
    return ok('Custo adicionado.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function deleteCostItem(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const id = text(fd, 'id');
    if (!id || !(await new CostItemsRepository(userId).delete(id))) return fail('Custo não encontrado.');
    revalidatePath('/custos');
    return ok();
  } catch (e) {
    return toFailure(e);
  }
}
