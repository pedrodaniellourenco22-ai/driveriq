// Resolves the authenticated user's id on the server.
// The id always comes from the session, never from client input.

import { auth } from '@/auth';

export class UnauthorizedError extends Error {
  constructor() {
    super('Não autorizado');
    this.name = 'UnauthorizedError';
  }
}

/** Returns the session user id, or null when there is no authenticated session. */
export async function getSessionUserId(): Promise<string | null> {
  const session = await auth();
  const id = (session?.user as { id?: string } | undefined)?.id;
  return id ?? null;
}

/** Returns the session user id or throws UnauthorizedError. */
export async function requireUserId(): Promise<string> {
  const id = await getSessionUserId();
  if (!id) throw new UnauthorizedError();
  return id;
}
