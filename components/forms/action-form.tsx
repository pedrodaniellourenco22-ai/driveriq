'use client';

import { useRef, useState, useTransition } from 'react';
import type { ActionResult } from '@/server/actions/result';
import { cn } from '@/lib/utils';

/**
 * Submits a form to a server action without a page reload.
 * Keeps the typed values when the action returns an error; resets on success.
 */
export function ActionForm({
  action,
  children,
  className,
  submitLabel,
  pendingLabel = 'A guardar…',
  resetOnSuccess = true,
  confirm,
  variant = 'primary',
}: {
  action: (fd: FormData) => Promise<ActionResult>;
  children?: React.ReactNode;
  className?: string;
  submitLabel: string;
  pendingLabel?: string;
  resetOnSuccess?: boolean;
  confirm?: string;
  variant?: 'primary' | 'secondary' | 'danger';
}) {
  const ref = useRef<HTMLFormElement>(null);
  const [error, setError] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [pending, startTransition] = useTransition();

  function onSubmit(e: React.FormEvent<HTMLFormElement>) {
    e.preventDefault();
    if (confirm && !window.confirm(confirm)) return;
    const form = e.currentTarget;
    const fd = new FormData(form);
    setError(null);
    setMessage(null);
    startTransition(async () => {
      const r = await action(fd);
      if (r.ok) {
        if (resetOnSuccess) form.reset();
        setMessage(r.message ?? null);
      } else {
        setError(r.error);
      }
    });
  }

  return (
    <form ref={ref} onSubmit={onSubmit} className={cn('space-y-4', className)} noValidate>
      {children}
      {error && (
        <p role="alert" className="text-sm text-destructive bg-destructive/10 px-3 py-2 rounded-lg">
          {error}
        </p>
      )}
      {message && (
        <p role="status" className="text-sm text-primary bg-primary/10 px-3 py-2 rounded-lg">
          {message}
        </p>
      )}
      <button
        type="submit"
        disabled={pending}
        className={cn(
          'w-full sm:w-auto px-5 py-3 rounded-lg font-semibold text-sm touch-target transition-opacity disabled:opacity-50',
          variant === 'primary' && 'bg-primary text-primary-foreground hover:opacity-90',
          variant === 'secondary' && 'bg-secondary text-foreground border border-border hover:bg-secondary/70',
          variant === 'danger' && 'bg-destructive/10 text-destructive border border-destructive/40 hover:bg-destructive/20',
        )}
      >
        {pending ? pendingLabel : submitLabel}
      </button>
    </form>
  );
}
