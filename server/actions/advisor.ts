'use server';

import { requireUserId } from '@/server/auth/session';
import { loadHistory, situationAt } from '@/server/advisor/advisor-service';
import { adviseOffer, type Advice } from '@/domain/advisor/simulate';
import { parseEurosToCents } from '@/domain/input/parse';
import { text, toFailure } from './result';

/** Running cost per km for the advisor (fuel/energy and wear), from ADVISOR_COST_PER_KM_CENTS; 10 cents by default. */
function costPerKmCents(): number {
  const v = Number(process.env.ADVISOR_COST_PER_KM_CENTS ?? 10);
  return Number.isFinite(v) && v >= 0 ? v : 10;
}

export type SimulateResult = { ok: true; advice: Advice } | { ok: false; error: string };

export async function simulateOffer(fd: FormData): Promise<SimulateResult> {
  try {
    const userId = await requireUserId();
    const destination = text(fd, 'destination');
    const current = text(fd, 'current');
    const value = parseEurosToCents(text(fd, 'value'));
    const pickupMin = Number(text(fd, 'pickupMin') ?? '');
    const tripMin = Number(text(fd, 'tripMin') ?? '');
    if (!destination || !current) return { ok: false, error: 'Escolha o destino e onde está agora.' };
    if (!value.ok || value.value == null || value.value <= 0) return { ok: false, error: 'Indique o valor da proposta (o que vai receber).' };
    if (!Number.isFinite(pickupMin) || pickupMin < 0 || pickupMin > 60) return { ok: false, error: 'Minutos até à recolha inválidos.' };
    if (!Number.isFinite(tripMin) || tripMin <= 0 || tripMin > 180) return { ok: false, error: 'Duração da viagem inválida.' };
    const pickupKm = Number((text(fd, 'pickupKm') ?? '0').replace(',', '.'));
    const tripKm = Number((text(fd, 'tripKm') ?? '0').replace(',', '.'));
    if (!Number.isFinite(pickupKm) || pickupKm < 0 || pickupKm > 50) return { ok: false, error: 'Km até à recolha inválidos.' };
    if (!Number.isFinite(tripKm) || tripKm < 0 || tripKm > 200) return { ok: false, error: 'Km da viagem inválidos.' };

    const { after } = await loadHistory(userId);
    const now = new Date();
    const advice = adviseOffer(
      after,
      { earningsCents: value.value, pickupMin, tripMin, pickupKm, tripKm, destination: situationAt(destination, now) },
      situationAt(current, now),
      { costPerKmCents: costPerKmCents() },
    );
    return { ok: true, advice };
  } catch (e) {
    const f = toFailure(e);
    return { ok: false, error: f.ok ? 'Erro' : f.error };
  }
}
