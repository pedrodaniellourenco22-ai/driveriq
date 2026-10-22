export const dynamic = 'force-dynamic';
import { NextRequest, NextResponse } from 'next/server';
import { auth } from '@/auth';
import { VehiclesRepository } from '@/server/db/vehicles-repository';

export async function GET() {
  const session = await auth();
  if (!session?.user) return NextResponse.json({ error: 'Não autorizado' }, { status: 401 });
  const userId = (session.user as any)?.id;
  if (!userId) return NextResponse.json({ error: 'Não autorizado' }, { status: 401 });
  const repo = new VehiclesRepository(userId);
  const vehicles = await repo.findAll();
  return NextResponse.json(vehicles);
}

export async function POST(req: NextRequest) {
  const session = await auth();
  if (!session?.user) return NextResponse.json({ error: 'Não autorizado' }, { status: 401 });
  const userId = (session.user as any)?.id;
  if (!userId) return NextResponse.json({ error: 'Não autorizado' }, { status: 401 });
  try {
    const body = await req.json();
    const repo = new VehiclesRepository(userId);
    const vehicle = await repo.create({
      name: body?.name,
      fuelType: body?.fuelType,
      consumptionPer100km: body?.consumptionPer100km ?? null,
      energyCostDefault: body?.energyCostDefault ?? null,
    });
    return NextResponse.json(vehicle, { status: 201 });
  } catch (error: any) {
    return NextResponse.json({ error: 'Erro ao criar veículo.' }, { status: 500 });
  }
}
