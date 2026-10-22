'use client';
import { ptPT } from '@/i18n/pt-PT';
import type { Source } from '@prisma/client';

const styles: Record<string, { bg: string; text: string; border?: string }> = {
  imported: { bg: 'bg-primary/10', text: 'text-primary' },
  manual: { bg: 'bg-blue-500/10', text: 'text-blue-400' },
  calculated: { bg: 'bg-purple-500/10', text: 'text-purple-400' },
  estimated: { bg: 'bg-amber-500/10', text: 'text-amber-400', border: 'border border-dashed border-amber-500/50' },
  unknown: { bg: 'bg-muted', text: 'text-muted-foreground' },
};

export function DataBadge({ source }: { source: Source | string }) {
  const s = styles[source] ?? styles.unknown;
  const label = (ptPT.provenance as any)[source] ?? ptPT.provenance.unknown;
  return (
    <span className={`inline-flex items-center px-2 py-0.5 rounded text-xs font-medium ${s.bg} ${s.text} ${s.border ?? ''}`}>
      {label}
    </span>
  );
}
