import { cn } from '@/lib/utils';

export function Panel({ title, action, children, className }: { title?: string; action?: React.ReactNode; children: React.ReactNode; className?: string }) {
  return (
    <section className={cn('rounded-xl border border-border bg-card', className)}>
      {(title || action) && (
        <div className="flex items-center justify-between gap-3 px-4 pt-4">
          {title && <h2 className="font-semibold">{title}</h2>}
          {action}
        </div>
      )}
      <div className="p-4">{children}</div>
    </section>
  );
}

/** A collapsible form section, closed by default to keep lists visible on phones. */
export function Disclosure({ summary, children, open }: { summary: string; children: React.ReactNode; open?: boolean }) {
  return (
    <details open={open} className="group rounded-xl border border-border bg-card">
      <summary className="cursor-pointer list-none px-4 py-3 touch-target flex items-center justify-between font-medium text-primary">
        {summary}
        <span className="text-muted-foreground transition-transform group-open:rotate-45 text-xl leading-none">+</span>
      </summary>
      <div className="px-4 pb-4">{children}</div>
    </details>
  );
}

export function EmptyHint({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="rounded-xl border border-dashed border-border p-6 text-center">
      <p className="font-medium">{title}</p>
      {children && <div className="text-sm text-muted-foreground mt-1">{children}</div>}
    </div>
  );
}
