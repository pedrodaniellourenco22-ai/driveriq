'use server';

import { revalidatePath } from 'next/cache';
import { requireUserId } from '@/server/auth/session';
import { ProfileRepository } from '@/server/db/profile-repository';
import { DemoService } from '@/server/demo/demo-service';
import { fail, ok, text, toFailure, type ActionResult } from './result';

function revalidateAll() {
  for (const p of ['/dashboard', '/turno', '/viagens', '/custos', '/definicoes']) revalidatePath(p);
}

export async function updateProfile(fd: FormData): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const name = text(fd, 'displayName');
    if (name && name.length > 60) return fail('O nome é demasiado longo.');
    await new ProfileRepository(userId).updateDisplayName(name);
    revalidatePath('/definicoes');
    return ok('Perfil atualizado.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function loadDemoData(): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    await new DemoService(userId).load();
    revalidateAll();
    return ok('Dados DEMO carregados. Escolha "DEMO" no Painel, Turno ou Viagens para os ver.');
  } catch (e) {
    return toFailure(e);
  }
}

export async function clearDemoData(): Promise<ActionResult> {
  try {
    const userId = await requireUserId();
    const n = await new DemoService(userId).clear();
    revalidateAll();
    return ok(`Dados DEMO apagados (${n} viagens fictícias). Os seus dados reais não foram alterados.`);
  } catch (e) {
    return toFailure(e);
  }
}
