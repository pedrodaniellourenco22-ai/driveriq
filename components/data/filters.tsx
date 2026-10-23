// URL-driven filters shared by the dashboard, shifts and trips pages.

import Link from 'next/link';
import { cn } from '@/lib/utils';
import { ptPT } from '@/i18n/pt-PT';
import { withParams, type DataView, type PeriodKey } from '@/server/view';

function Segmented({ items }: { items: { href: string; label: string; active: boolean }[] }) {
  return (
    <div className="inline-flex rounded-lg border border-border bg-card p-1 gap-1">
      {items.map((i) => (
        <Link
          key={i.href}
          href={i.href}
          aria-current={i.active ? 'page' : undefined}
          className={cn(
            'px-3 py-2 rounded-md text-sm font-medium touch-target flex items-center justify-center',
            i.active ? 'bg-primary/15 text-primary' : 'text-muted-foreground hover:text-foreground',
          )}
        >
          {i.label}
        </Link>
      ))}
    </div>
  );
}

export function PeriodSwitch({ base, view, period }: { base: string; view: DataView; period: PeriodKey }) {
  const keys: PeriodKey[] = ['hoje', '7d', '30d', 'tudo'];
  return (
    <Segmented
      items={keys.map((k) => ({
        href: withParams(base, { dados: view, periodo: period }, { periodo: k }),
        label: ptPT.labels.period[k],
        active: k === period,
      }))}
    />
  );
}

/** Shown only when the user has DEMO data, so real and DEMO are never mixed in one view. */
export function ViewSwitch({ base, view, period, hasDemo }: { base: string; view: DataView; period?: PeriodKey; hasDemo: boolean }) {
  if (!hasDemo && view === 'real') return null;
  return (
    <Segmented
      items={(['real', 'demo'] as DataView[]).map((v) => ({
        href: withParams(base, { dados: view, periodo: period }, { dados: v === 'demo' ? 'demo' : undefined }),
        label: ptPT.labels.view[v],
        active: v === view,
      }))}
    />
  );
}

export function DemoTag() {
  return (
    <span className="inline-flex items-center px-1.5 py-0.5 rounded text-[10px] font-bold tracking-wide bg-amber-500/15 text-amber-400 border border-amber-500/40">
      DEMO
    </span>
  );
}
