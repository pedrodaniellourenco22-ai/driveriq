export const dynamic = 'force-dynamic';
import { NextRequest, NextResponse } from 'next/server';
import { z } from 'zod';
import { getSessionUserId } from '@/server/auth/session';
import { VehiclesRepository } from '@/server/db/vehicles-repository';

const vehicleSchema = z.object({
  name: z.string().trim().min(1, 'O nome é obrigatório.').max(80),
  fuelType: z.enum(['electric', 'hybrid', 'petrol', 'diesel']),
  consumptionPer100km: z.number().int().nonnegative().nullable().optional(),
  energyCostDefault: z.number().int().nonnegative().nullable().optional(),
});

export async function GET() {
  const userId = await getSessionUserId();
  if (!userId) return NextResponse.json({ error: 'Não autorizado' }, { status: 401 });
  const vehicles = await new VehiclesRepository(userId).findAll();
  return NextResponse.json(vehicles);
}

export async function POST(req: NextRequest) {
  const userId = await getSessionUserId();
  if (!userId) return NextResponse.json({ error: 'Não autorizado' }, { status: 401 });

  const body = await req.json().catch(() => null);
  const parsed = vehicleSchema.safeParse(body);
  if (!parsed.success) {
    return NextResponse.json(
      { error: 'Dados inválidos.', issues: parsed.error.issues.map((i) => ({ field: i.path.join('.'), message: i.message })) },
      { status: 400 },
    );
  }

  try {
    const vehicle = await new VehiclesRepository(userId).create(parsed.data);
    return NextResponse.json(vehicle, { status: 201 });
  } catch {
    console.error('Vehicle create failed');
    return NextResponse.json({ error: 'Erro ao criar veículo.' }, { status: 500 });
  }
}
