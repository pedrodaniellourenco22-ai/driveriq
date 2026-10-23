// Form field primitives: labelled, 44px touch targets, dark theme.

import { cn } from '@/lib/utils';

const inputClass =
  'w-full px-3 py-3 rounded-lg bg-secondary border border-input text-foreground placeholder:text-muted-foreground focus:ring-2 focus:ring-ring outline-none touch-target tabular-nums';

export function Field({
  label,
  name,
  hint,
  suffix,
  className,
  ...props
}: React.InputHTMLAttributes<HTMLInputElement> & { label: string; name: string; hint?: string; suffix?: string }) {
  const id = `f-${name}`;
  return (
    <div className={className}>
      <label htmlFor={id} className="block text-sm font-medium mb-1">
        {label}
      </label>
      <div className="relative">
        <input id={id} name={name} className={cn(inputClass, suffix && 'pr-12')} {...props} />
        {suffix && (
          <span className="absolute right-3 top-1/2 -translate-y-1/2 text-sm text-muted-foreground pointer-events-none">{suffix}</span>
        )}
      </div>
      {hint && <p className="text-xs text-muted-foreground mt-1">{hint}</p>}
    </div>
  );
}

/** Euro amount typed with a decimal comma. Empty = unknown. */
export function MoneyField(props: Omit<React.ComponentProps<typeof Field>, 'suffix' | 'inputMode'>) {
  return <Field inputMode="decimal" autoComplete="off" placeholder="0,00" suffix="€" {...props} />;
}

export function SelectField({
  label,
  name,
  options,
  hint,
  className,
  ...props
}: React.SelectHTMLAttributes<HTMLSelectElement> & {
  label: string;
  name: string;
  options: { value: string; label: string }[];
  hint?: string;
}) {
  const id = `f-${name}`;
  return (
    <div className={className}>
      <label htmlFor={id} className="block text-sm font-medium mb-1">
        {label}
      </label>
      <select id={id} name={name} className={inputClass} {...props}>
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
      {hint && <p className="text-xs text-muted-foreground mt-1">{hint}</p>}
    </div>
  );
}

export function TextAreaField({
  label,
  name,
  className,
  ...props
}: React.TextareaHTMLAttributes<HTMLTextAreaElement> & { label: string; name: string }) {
  const id = `f-${name}`;
  return (
    <div className={className}>
      <label htmlFor={id} className="block text-sm font-medium mb-1">
        {label}
      </label>
      <textarea id={id} name={name} rows={2} className={inputClass} {...props} />
    </div>
  );
}

/** Responsive grid for fields: one column on phones, two from sm. */
export function FieldGrid({ children }: { children: React.ReactNode }) {
  return <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">{children}</div>;
}
