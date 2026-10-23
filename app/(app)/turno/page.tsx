import Link from 'next/link';
import { ChevronRight } from 'lucide-react';
import { PageHeader } from '@/components/layouts/page-header';
import { EmptyHint, Panel } from '@/components/layouts/card';
import { ActionForm } from '@/components/forms/action-form';
import { Field, FieldGrid, SelectField } from '@/components/forms/fields';
import { DemoBanner } from '@/components/data/demo-banner';
import { DemoTag, PeriodSwitch, ViewSwitch } from '@/components/data/filters';
import { formatDate, formatDistance, formatDuration, formatTime } from '@/i18n/pt-PT';
import { pageContext, type SearchParams } from '@/server/page-context';
import { periodStart, withParams } from '@/server/view';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { VehiclesRepository } from '@/server/db/vehicles-repository';
import { endShift, startShift } from '@/server/actions/shifts';
import { odometerDistanceMetres, shiftDurationSeconds } from '@/domain/shifts';
import { odometerToInputValue, toLisbonInputValue } from '@/domain/input/parse';

export default async function TurnoPage({ searchParams }: { searchParams: SearchParams }) {
  const ctx = await pageContext(searchParams, '30d');
  const shiftsRepo = new ShiftsRepository(ctx.userId);
  const [open, shifts, vehicles] = await Promise.all([
    ctx.demo ? null : shiftsRepo.findOpen(),
    shiftsRepo.findAll({ demo: ctx.demo, from: periodStart(ctx.period) }),
    new VehiclesRepository(ctx.userId).findAll({ demo: false }),
  ]);
  const now = new Date();
  const vehicleOptions = [{ value: '', label: 'Sem veículo' }, ...vehicles.filter((v) => v.active).map((v) => ({ value: v.id, label: v.name }))];

  return (
    <div className="space-y-6 max-w-4xl">
      {ctx.demo && <DemoBanner />}
      <PageHeader title="Turnos" description="Inicie, termine e reveja os seus turnos." />

      {!ctx.demo &&
        (open ? (
          <Panel title="Turno em curso" className="border-primary/40">
            <p className="text-sm text-muted-foreground mb-4">
              Desde {formatDate(open.startedAt)} às {formatTime(open.startedAt)}.{' '}
              <Link href={`/turno/${open.id}`} className="text-primary underline-offset-2 hover:underline">
                Ver turno e registar viagens
              </Link>
            </p>
            <ActionForm action={endShift} submitLabel="Terminar turno">
              <input type="hidden" name="id" value={open.id} />
              <FieldGrid>
                <Field label="Fim" name="endedAt" type="datetime-local" defaultValue={toLisbonInputValue(now)} />
                <Field
                  label="Conta-quilómetros no fim"
                  name="odometerEnd"
                  inputMode="numeric"
                  suffix="km"
                  placeholder={open.odometerStartM != null ? `≥ ${odometerToInputValue(open.odometerStartM)}` : 'Opcional'}
                />
              </FieldGrid>
            </ActionForm>
          </Panel>
        ) : (
          <Panel title="Iniciar turno">
            <ActionForm action={startShift} submitLabel="Iniciar turno">
              <FieldGrid>
                <Field label="Início" name="startedAt" type="datetime-local" defaultValue={toLisbonInputValue(now)} />
                <SelectField label="Veículo" name="vehicleId" options={vehicleOptions} defaultValue={vehicleOptions[1]?.value ?? ''} />
                <Field
                  label="Conta-quilómetros no início"
                  name="odometerStart"
                  inputMode="numeric"
                  suffix="km"
                  placeholder="Opcional"
                  hint="Com o início e o fim, sabemos os km totais do turno."
                />
              </FieldGrid>
            </ActionForm>
          </Panel>
        ))}

      <div className="flex flex-wrap gap-2">
        <PeriodSwitch base="/turno" view={ctx.view} period={ctx.period} />
        <ViewSwitch base="/turno" view={ctx.view} period={ctx.period} hasDemo={ctx.hasDemo} />
      </div>

      <div className="space-y-2">
        {shifts.length === 0 && <EmptyHint title="Sem turnos neste período." />}
        {shifts.map((s) => {
          const duration = shiftDurationSeconds(s.startedAt, s.endedAt);
          const km = odometerDistanceMetres(s.odometerStartM, s.odometerEndM);
          return (
            <Link
              key={s.id}
              href={withParams(`/turno/${s.id}`, { dados: ctx.view }, {})}
              className="flex items-center gap-3 rounded-xl border border-border bg-card p-4 hover:border-primary/40 transition-colors"
            >
              <div className="flex-1 min-w-0">
                <p className="font-medium flex flex-wrap items-center gap-2">
                  {formatDate(s.startedAt)} · {formatTime(s.startedAt)}–{s.endedAt ? formatTime(s.endedAt) : 'em curso'}
                  {s.isDemo && <DemoTag />}
                </p>
                <p className="text-sm text-muted-foreground">
                  {s._count.trips} {s._count.trips === 1 ? 'viagem' : 'viagens'} · {formatDuration(duration)} · conta-km{' '}
                  {formatDistance(km)}
                  {s.vehicle ? ` · ${s.vehicle.name}` : ''}
                </p>
              </div>
              <ChevronRight size={18} className="text-muted-foreground shrink-0" />
            </Link>
          );
        })}
      </div>
    </div>
  );
}
