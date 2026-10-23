// Shared result shape and error handling for server actions.

import { UnauthorizedError } from '@/server/auth/session';
import { OwnershipError } from '@/server/db/ownership';

export type ActionResult = { ok: true; message?: string } | { ok: false; error: string };

export const ok = (message?: string): ActionResult => ({ ok: true, message });
export const fail = (error: string): ActionResult => ({ ok: false, error });

/** Maps expected errors to user-facing messages; logs only the error type for the rest. */
export function toFailure(e: unknown): ActionResult {
  if (e instanceof UnauthorizedError) return fail('A sua sessão terminou. Entre novamente.');
  if (e instanceof OwnershipError) return fail(e.message);
  console.error('Action failed:', e instanceof Error ? e.name : 'unknown');
  return fail('Ocorreu um erro. Tente novamente.');
}

/** Reads a trimmed string field; empty → null. */
export function text(fd: FormData, key: string): string | null {
  const v = fd.get(key);
  if (typeof v !== 'string') return null;
  const t = v.trim();
  return t === '' ? null : t;
}
