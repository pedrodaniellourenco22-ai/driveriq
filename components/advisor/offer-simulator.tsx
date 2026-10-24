'use client';

import { useState, useTransition } from 'react';
import { Field, FieldGrid, MoneyField, SelectField } from '@/components/forms/fields';
import { formatMoney } from '@/i18n/pt-PT';
import type { SimulateResult } from '@/server/actions/advisor';
import type { Forecast } from '@/domain/advisor/simulate';
import { cn } from '@/lib/utils';

const LIGHT = {
  verde: { label: 'Compensa', cls: 'border-emerald-500/50 bg-emerald-500/10 text-emerald-300', dot: '🟢' },
  amarelo: { label: 'No limite', cls: 'border-amber-500/50 bg-amber-500/10 text-amber-300', dot: '🟡' },
  vermelho: { label: 'Não compensa', cls: 'border-red-500/50 bg-red-500/10 text-red-300', dot: '🔴' },
  'sem-dados': { label: 'Sem dados suficientes', cls: 'border-border bg-card text-muted-foreground', dot: '⚪' },
} as const;

const EVIDENCE = {
  rua: 'esta rua (até 1 a 3 km)',
  freguesia: 'esta freguesia',
  freguesias: 'estas freguesias',
  zona: 'esta zona (código postal)',
  localidade: 'este concelho',
  longe: 'destinos longe do centro',
  geral: 'todo o seu histórico',
  'sem-dados': 'sem dados',
} as const;

function Range({ title, f }: { title: string; f: Forecast }) {
  return (
    <div className="rounded-lg border border-border p-3 min-w-0">
      <p className="text-xs uppercase tracking-wide text-muted-foreground">{title}</p>
      <p className="text-xl font-semibold tabular-nums">
        {formatMoney(f.p25)} – {formatMoney(f.p75)}
      </p>
      <p className="text-xs text-muted-foreground">
        Típico {formatMoney(f.p50)} · nova viagem em ≤10 min: {Math.round(f.pNextWithin10 * 100)}%
      </p>
      <p className="text-xs text-muted-foreground">
        ~{f.km50.toLocaleString('pt-PT')} km · depois do custo dos km: {formatMoney(f.net50)}
      </p>
      <p className="text-xs text-muted-foreground">
        Espera típica {Math.round(f.firstWait50)} min · parado mais de 30 min: {Math.round(f.pWaitOver30 * 100)}%
        {f.pReturn != null && ` · a seguinte volta para onde está: ${Math.round(f.pReturn * 100)}%`}
      </p>
      <p className="text-xs text-muted-foreground">
        Base: {EVIDENCE[f.evidence.level]} ({f.evidence.samples} fins de viagem)
      </p>
      {f.evidence.samples < 10 && <p className="text-xs text-amber-400 mt-1">Pouca evidência: trate como indicação, não como certeza.</p>}
    </div>
  );
}

export function OfferSimulator({
  localities,
  parishes,
  action,
}: {
  localities: { label: string; samples: number }[];
  /** Parishes with past drop-offs, for a street-level search (optional). */
  parishes: { name: string; locality: string; samples: number }[];
  action: (fd: FormData) => Promise<SimulateResult>;
}) {
  const [result, setResult] = useState<SimulateResult | null>(null);
  const [pending, start] = useTransition();
  const options = localities.map((l) => ({ value: l.label, label: `${l.label} (${l.samples})` }));
  const parishOptions = [
    { value: '', label: 'Qualquer (só o concelho)' },
    ...parishes.map((p) => ({ value: p.name, label: `${p.name.replace(/^União das freguesias d[eoa]s? /, '')} — ${p.locality} (${p.samples})` })),
  ];

  return (
    <div className="space-y-4">
      <form
        className="space-y-4"
        onSubmit={(e) => {
          e.preventDefault();
          const fd = new FormData(e.currentTarget);
          start(async () => setResult(await action(fd)));
        }}
      >
        <FieldGrid>
          <SelectField label="Destino da proposta" name="destination" options={options} />
          <SelectField label="Freguesia do destino" name="destinationParish" options={parishOptions} />
          <SelectField label="Onde está agora" name="current" options={options} />
          <SelectField label="Freguesia onde está" name="currentParish" options={parishOptions} />
          <MoneyField label="Valor que vai receber" name="value" required hint="Sem gorjeta nem portagem." />
          <Field label="Minutos até à recolha" name="pickupMin" type="number" min={0} max={60} defaultValue={5} />
          <Field label="Duração da viagem (min)" name="tripMin" type="number" min={1} max={180} defaultValue={20} />
          <Field label="Km até à recolha" name="pickupKm" type="number" min={0} max={50} step="0.1" defaultValue={1.5} />
          <Field label="Km da viagem" name="tripKm" type="number" min={0} max={200} step="0.1" defaultValue={8} />
        </FieldGrid>
        <button
          type="submit"
          disabled={pending}
          className="w-full sm:w-auto px-5 py-3 rounded-lg font-semibold text-sm touch-target bg-primary text-primary-foreground disabled:opacity-50"
        >
          {pending ? 'A simular…' : 'Simular próximas 2 horas'}
        </button>
      </form>

      {result && !result.ok && <p className="text-sm text-destructive bg-destructive/10 px-3 py-2 rounded-lg">{result.error}</p>}
      {result?.ok && (
        <div className={cn('rounded-xl border p-4 space-y-3', LIGHT[result.advice.light].cls)}>
          <p className="text-lg font-semibold">
            {LIGHT[result.advice.light].dot} {LIGHT[result.advice.light].label}
          </p>
          {result.advice.stuckRisk && (
            <p className="text-sm font-semibold text-orange-400">
              ⚠️ Cuidado: zona sem retorno — em {Math.round(result.advice.accept.pWaitOver30 * 100)}% dos casos parecidos ficou mais de 30 min parado.
            </p>
          )}
          {result.advice.light !== 'sem-dados' && (
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3 text-foreground">
              <Range title="Aceitar · ganho em 2 h" f={result.advice.accept} />
              <Range title="Recusar e ficar · ganho em 2 h" f={result.advice.decline} />
            </div>
          )}
          <p className="text-xs text-muted-foreground">
            Estimativa a partir do que lhe aconteceu no passado em situações parecidas (simulação). Não é uma garantia.
          </p>
        </div>
      )}
    </div>
  );
}
