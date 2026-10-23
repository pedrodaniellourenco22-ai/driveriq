// Common context for the protected pages: the session user and the URL filters.

import { requireUserId } from '@/server/auth/session';
import { DemoService } from '@/server/demo/demo-service';
import { readPeriod, readView, type PeriodKey } from '@/server/view';

export type SearchParams = Promise<Record<string, string | string[] | undefined>>;

export async function pageContext(searchParams: SearchParams, defaultPeriod: PeriodKey = '7d') {
  const params = await searchParams;
  const userId = await requireUserId();
  const hasDemo = await new DemoService(userId).hasDemo();
  const view = hasDemo ? readView(params) : 'real';
  return { userId, hasDemo, view, demo: view === 'demo', period: readPeriod(params, defaultPeriod) };
}
