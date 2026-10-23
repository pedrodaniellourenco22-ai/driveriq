// A recorded fact with its completeness. Unknown is shown as "—", never as 0.

import { cn } from '@/lib/utils';

export function MetricCard({
  label,
  value,
  note,
  warning,
  className,
}: {
  label: string;
  /** Already formatted value; pass "—" for unknown. */
  value: string;
  /** Short context line under the value. */
  note?: string;
  /** Data-quality warning (e.g. "falta em 3 de 12 viagens"). */
  warning?: string | null;
  className?: string;
}) {
  const unknown = value === '—';
  return (
    <div className={cn('rounded-xl border border-border bg-card p-4 flex flex-col gap-1 min-w-0', className)}>
      <span className="text-xs font-medium text-muted-foreground uppercase tracking-wide">{label}</span>
      <span className={cn('text-2xl font-semibold tabular-nums truncate', unknown && 'text-muted-foreground')}>{value}</span>
      {note && <span className="text-xs text-muted-foreground">{note}</span>}
      {warning && <span className="text-xs text-amber-400">{warning}</span>}
    </div>
  );
}

/** "falta em 3 de 12 viagens" style completeness warning, or null when complete. */
export function missingNote(missing: number, total: number, noun: 'viagens' | 'turnos'): string | null {
  if (total === 0 || missing === 0) return null;
  const word = total === 1 ? (noun === 'viagens' ? 'viagem' : 'turno') : noun;
  return `Sem registo em ${missing} de ${total} ${word}`;
}
