import Link from 'next/link';
import { notFound } from 'next/navigation';
import { ArrowLeft } from 'lucide-react';
import { PageHeader } from '@/components/layouts/page-header';
import { Disclosure, EmptyHint, Panel } from '@/components/layouts/card';
import { ActionForm } from '@/components/forms/action-form';
import { Field, FieldGrid, MoneyField, SelectField, TextAreaField } from '@/components/forms/fields';
import { DemoBanner } from '@/components/data/demo-banner';
import { DataBadge } from '@/components/data/data-badge';
import { MetricCard, missingNote } from '@/components/data/metric-card';
import { TripFields } from '@/components/trips/trip-fields';
import { formatDate, formatDistance, formatDuration, formatMoney, formatTime, ptPT } from '@/i18n/pt-PT';
import { requireUserId } from '@/server/auth/session';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { PlatformsRepository } from '@/server/db/platforms-repository';
import { VehiclesRepository } from '@/server/db/vehicles-repository';
import { addShiftCost, deleteShift, deleteShiftCost, updateShift } from '@/server/actions/shifts';
import { createTrip } from '@/server/actions/trips';
import { summarizeRecorded } from '@/domain/summary/recorded';
import { odometerToInputValue, toLisbonInputValue } from '@/domain/input/parse';

const costCategoryOptions = Object.entries(ptPT.labels.shiftCostCategory).map(([value, label]) => ({ value, label }));

export default async function ShiftDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const userId = await requireUserId();
  const shift = await new ShiftsRepository(userId).findDetail(id);
  if (!shift) notFound();

  const [platforms, vehicles] = await Promise.all([
    new PlatformsRepository(userId).findAll({ demo: shift.isDemo }),
    new VehiclesRepository(userId).findAll({ demo: false }),
  ]);
  const s = summarizeRecorded(shift.trips, [shift]);
  const readOnly = shift.isDemo;
  const lastTripEnd = shift.trips.at(-1)?.endedAt;
  const costsTotal = shift.shiftCosts.reduce((sum, c) => sum + c.amountCents, 0);

  return (
    <div className="space-y-6 max-w-4xl">
      {readOnly && <DemoBanner />}
      <Link href={readOnly ? '/turno?dados=demo' : '/turno'} className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground touch-target">
        <ArrowLeft size={16} /> Turnos
      </Link>
      <PageHeader
        title={`Turno de ${formatDate(shift.startedAt)}`}
        description={`${formatTime(shift.startedAt)} – ${shift.endedAt ? formatTime(shift.endedAt) : 'em curso'}${shift.vehicle ? ` · ${shift.vehicle.name}` : ''}`}
      />

      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <MetricCard label="Duração" value={formatDuration(s.shiftSeconds.total)} note={shift.endedAt ? undefined : 'Turno em curso'} />
        <MetricCard label="Viagens" value={String(s.tripCount)} />
        <MetricCard
          label="Tarifas registadas"
          value={formatMoney(s.fares.total)}
          warning={missingNote(s.fares.missing, s.tripCount, 'viagens')}
        />
        <MetricCard
          label="Km do turno (conta-km)"
          value={formatDistance(s.odometerDistanceM.total)}
          note={`Com passageiro: ${formatDistance(s.passengerDistanceM.total)}`}
          warning={missingNote(s.passengerDistanceM.missing, s.tripCount, 'viagens')}
        />
      </div>

      <Panel title={`Viagens (${shift.trips.length})`}>
        <div className="space-y-2">
          {shift.trips.length === 0 && <EmptyHint title="Ainda sem viagens neste turno." />}
          {shift.trips.map((t) => {
            const row = (
              <div className="flex items-center justify-between gap-3 rounded-lg border border-border p-3">
                <div className="min-w-0">
                  <p className="font-medium tabular-nums">
                    {formatTime(t.startedAt)}
                    {t.endedAt ? `–${formatTime(t.endedAt)}` : ''} · {t.platform?.name ?? 'Plataforma —'}
                  </p>
                  <p className="text-sm text-muted-foreground tabular-nums">
                    {formatDistance(t.distanceM)} · comissão {formatMoney(t.platformFeeCents)}
                  </p>
                </div>
                <div className="text-right shrink-0">
                  <p className="font-semibold tabular-nums">{formatMoney(t.grossFareCents)}</p>
                  <DataBadge source={t.source} />
                </div>
              </div>
            );
            return readOnly ? (
              <div key={t.id}>{row}</div>
            ) : (
              <Link key={t.id} href={`/viagens/${t.id}`} className="block hover:opacity-90">
                {row}
              </Link>
            );
          })}
        </div>
      </Panel>

      {!readOnly && (
        <Disclosure summary="Registar viagem neste turno" open={shift.endedAt == null && shift.trips.length === 0}>
          <ActionForm action={createTrip} submitLabel="Registar viagem">
            <TripFields platforms={platforms} fixedShiftId={shift.id} defaultStart={lastTripEnd ?? shift.startedAt} />
          </ActionForm>
        </Disclosure>
      )}

      <Panel title="Custos do turno">
        <div className="space-y-2">
          {shift.shiftCosts.length === 0 && <EmptyHint title="Sem custos registados neste turno.">Combustível, carregamento, portagens, estacionamento…</EmptyHint>}
          {shift.shiftCosts.map((c) => (
            <div key={c.id} className="flex items-center justify-between gap-3 rounded-lg border border-border p-3">
              <span className="flex items-center gap-2">
                {(ptPT.labels.shiftCostCategory as Record<string, string>)[c.category] ?? c.category}
                <DataBadge source={c.source} />
              </span>
              <span className="flex items-center gap-2">
                <span className="font-semibold tabular-nums">{formatMoney(c.amountCents)}</span>
                {!readOnly && (
                  <ActionForm action={deleteShiftCost} submitLabel="✕" variant="secondary" pendingLabel="…" confirm="Eliminar este custo?">
                    <input type="hidden" name="id" value={c.id} />
                    <input type="hidden" name="shiftId" value={shift.id} />
                  </ActionForm>
                )}
              </span>
            </div>
          ))}
          {shift.shiftCosts.length > 0 && (
            <p className="text-sm text-muted-foreground text-right">
              Total registado: <span className="font-semibold text-foreground tabular-nums">{formatMoney(costsTotal)}</span>
            </p>
          )}
        </div>
        {!readOnly && (
          <div className="mt-4 pt-4 border-t border-border">
            <ActionForm action={addShiftCost} submitLabel="Adicionar custo">
              <input type="hidden" name="shiftId" value={shift.id} />
              <FieldGrid>
                <SelectField label="Categoria" name="category" options={costCategoryOptions} />
                <MoneyField label="Valor" name="amount" required />
              </FieldGrid>
            </ActionForm>
          </div>
        )}
      </Panel>

      {!readOnly && (
        <Disclosure summary="Editar turno">
          <div className="space-y-6">
            <ActionForm action={updateShift} submitLabel="Guardar alterações" resetOnSuccess={false}>
              <input type="hidden" name="id" value={shift.id} />
              <FieldGrid>
                <Field label="Início" name="startedAt" type="datetime-local" required defaultValue={toLisbonInputValue(shift.startedAt)} />
                <Field label="Fim" name="endedAt" type="datetime-local" defaultValue={toLisbonInputValue(shift.endedAt)} hint="Vazio = turno em curso." />
                <Field label="Conta-km no início" name="odometerStart" inputMode="numeric" suffix="km" defaultValue={odometerToInputValue(shift.odometerStartM)} />
                <Field label="Conta-km no fim" name="odometerEnd" inputMode="numeric" suffix="km" defaultValue={odometerToInputValue(shift.odometerEndM)} />
                <SelectField
                  label="Veículo"
                  name="vehicleId"
                  options={[{ value: '', label: 'Sem veículo' }, ...vehicles.map((v) => ({ value: v.id, label: v.name }))]}
                  defaultValue={shift.vehicleId ?? ''}
                />
                <TextAreaField label="Notas" name="notes" maxLength={500} defaultValue={shift.notes ?? ''} />
              </FieldGrid>
            </ActionForm>
            <ActionForm
              action={deleteShift}
              submitLabel="Eliminar turno"
              variant="danger"
              confirm="Eliminar este turno? As viagens ficam no histórico, sem turno associado. Os custos do turno são apagados."
            >
              <input type="hidden" name="id" value={shift.id} />
            </ActionForm>
          </div>
        </Disclosure>
      )}
    </div>
  );
}
