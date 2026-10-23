import { PageHeader } from '@/components/layouts/page-header';
import { Disclosure, EmptyHint, Panel } from '@/components/layouts/card';
import { ActionForm } from '@/components/forms/action-form';
import { Field, FieldGrid, MoneyField, SelectField } from '@/components/forms/fields';
import { DemoBanner } from '@/components/data/demo-banner';
import { DataBadge } from '@/components/data/data-badge';
import { DemoTag, ViewSwitch } from '@/components/data/filters';
import { ptPT, formatMoney } from '@/i18n/pt-PT';
import { pageContext, type SearchParams } from '@/server/page-context';
import { VehiclesRepository } from '@/server/db/vehicles-repository';
import { CostItemsRepository } from '@/server/db/cost-items-repository';
import { createCostItem, createVehicle, deleteCostItem, deleteVehicle, updateVehicle } from '@/server/actions/vehicles';
import { centsToInputValue } from '@/domain/input/parse';
import type { FuelType, Vehicle } from '@prisma/client';

const L = ptPT.labels;
const fuelOptions = Object.entries(L.fuelType).map(([value, label]) => ({ value, label }));
const kindOptions = Object.entries(L.costKind).map(([value, label]) => ({ value, label }));
const periodOptions = Object.entries(L.costPeriod).map(([value, label]) => ({ value, label }));
const categoryOptions = Object.entries(L.costCategory).map(([value, label]) => ({ value, label }));

const isElectric = (f: FuelType) => f === 'electric';
const consumptionUnit = (f: FuelType) => (isElectric(f) ? 'kWh/100 km' : 'L/100 km');
const energyUnit = (f: FuelType) => (isElectric(f) ? '€/kWh' : '€/L');

function consumptionInput(v: number | null) {
  return v == null ? '' : String(v / 1000).replace('.', ',');
}

function VehicleFields({ v }: { v?: Vehicle }) {
  return (
    <FieldGrid>
      <Field label="Nome" name="name" required maxLength={80} placeholder="Ex.: Tesla Model 3" defaultValue={v?.name} />
      <SelectField label="Energia" name="fuelType" options={fuelOptions} defaultValue={v?.fuelType ?? 'electric'} />
      <Field
        label="Consumo médio"
        name="consumption"
        inputMode="decimal"
        placeholder="Ex.: 16,5"
        hint="kWh/100 km (elétrico) ou L/100 km. Deixe vazio se não souber."
        defaultValue={v ? consumptionInput(v.consumptionPer100km) : undefined}
      />
      <MoneyField
        label="Preço da energia"
        name="energyCost"
        hint="Por kWh ou por litro. Deixe vazio se não souber."
        defaultValue={v ? centsToInputValue(v.energyCostDefault) : undefined}
      />
    </FieldGrid>
  );
}

export default async function CustosPage({ searchParams }: { searchParams: SearchParams }) {
  const ctx = await pageContext(searchParams);
  const [vehicles, costs] = await Promise.all([
    new VehiclesRepository(ctx.userId).findAll({ demo: ctx.demo }),
    new CostItemsRepository(ctx.userId).findAll({ demo: ctx.demo }),
  ]);
  const vehicleOptions = [{ value: '', label: 'Geral (sem veículo)' }, ...vehicles.map((v) => ({ value: v.id, label: v.name }))];

  return (
    <div className="space-y-6 max-w-4xl">
      {ctx.demo && <DemoBanner />}
      <PageHeader title="Veículo e custos" description="Configure o veículo e os custos que suporta para trabalhar." />
      <ViewSwitch base="/custos" view={ctx.view} hasDemo={ctx.hasDemo} />

      <Panel title="Veículos">
        <div className="space-y-3">
          {vehicles.length === 0 && <EmptyHint title="Ainda não tem veículos.">Adicione o carro com que trabalha.</EmptyHint>}
          {vehicles.map((v) => (
            <div key={v.id} className="rounded-lg border border-border p-3">
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <p className="font-medium flex items-center gap-2">
                    {v.name} {v.isDemo && <DemoTag />}
                  </p>
                  <p className="text-sm text-muted-foreground">
                    {L.fuelType[v.fuelType]} ·{' '}
                    {v.consumptionPer100km != null ? `${consumptionInput(v.consumptionPer100km)} ${consumptionUnit(v.fuelType)}` : 'consumo —'} ·{' '}
                    {v.energyCostDefault != null ? `${centsToInputValue(v.energyCostDefault)} ${energyUnit(v.fuelType)}` : 'preço —'}
                  </p>
                </div>
              </div>
              {!v.isDemo && (
                <details className="mt-2">
                  <summary className="cursor-pointer text-sm text-primary touch-target inline-flex items-center">Editar</summary>
                  <div className="mt-3 space-y-4">
                    <ActionForm action={updateVehicle} submitLabel={ptPT.common.guardar} resetOnSuccess={false}>
                      <input type="hidden" name="id" value={v.id} />
                      <VehicleFields v={v} />
                    </ActionForm>
                    <ActionForm
                      action={deleteVehicle}
                      submitLabel="Eliminar veículo"
                      variant="danger"
                      confirm={`Eliminar ${v.name}? Os turnos e custos ficam sem veículo associado.`}
                    >
                      <input type="hidden" name="id" value={v.id} />
                    </ActionForm>
                  </div>
                </details>
              )}
            </div>
          ))}
        </div>
      </Panel>

      {!ctx.demo && (
        <Disclosure summary="Adicionar veículo" open={vehicles.length === 0}>
          <ActionForm action={createVehicle} submitLabel="Adicionar veículo">
            <VehicleFields />
          </ActionForm>
        </Disclosure>
      )}

      <Panel title="Custos">
        <p className="text-sm text-muted-foreground mb-3">
          Custos fixos (seguro, aluguer, IUC…) e variáveis (por km). Custos de um turno concreto — combustível, carregamento,
          portagens — registam-se no próprio turno.
        </p>
        <div className="space-y-2">
          {costs.length === 0 && <EmptyHint title="Ainda não registou custos." />}
          {costs.map((c) => (
            <div key={c.id} className="flex items-center justify-between gap-3 rounded-lg border border-border p-3">
              <div className="min-w-0">
                <p className="font-medium flex flex-wrap items-center gap-2">
                  {(L.costCategory as Record<string, string>)[c.category] ?? c.category}
                  <DataBadge source={c.source} />
                  {c.isDemo && <DemoTag />}
                </p>
                <p className="text-sm text-muted-foreground">
                  {L.costKind[c.costKind]} · {c.vehicle?.name ?? 'Geral'}
                </p>
              </div>
              <div className="flex items-center gap-2 shrink-0">
                <span className="tabular-nums font-semibold text-right">
                  {formatMoney(c.amountCents)}
                  <span className="block text-xs font-normal text-muted-foreground">{L.costPeriod[c.period]}</span>
                </span>
                {!c.isDemo && (
                  <ActionForm action={deleteCostItem} submitLabel="✕" variant="secondary" pendingLabel="…" confirm="Eliminar este custo?">
                    <input type="hidden" name="id" value={c.id} />
                  </ActionForm>
                )}
              </div>
            </div>
          ))}
        </div>
      </Panel>

      {!ctx.demo && (
        <Disclosure summary="Adicionar custo">
          <ActionForm action={createCostItem} submitLabel="Adicionar custo">
            <FieldGrid>
              <SelectField label="Categoria" name="category" options={categoryOptions} />
              <SelectField label="Veículo" name="vehicleId" options={vehicleOptions} />
              <MoneyField label="Valor" name="amount" required />
              <SelectField label="Período" name="period" options={periodOptions} defaultValue="per_month" />
              <SelectField label="Tipo" name="costKind" options={kindOptions} />
              <Field label="Notas" name="notes" maxLength={200} placeholder="Opcional" />
            </FieldGrid>
            <label className="flex items-center gap-3 text-sm touch-target">
              <input type="checkbox" name="estimated" className="w-5 h-5 accent-amber-500" />
              É uma estimativa (não tenho o valor exato)
            </label>
          </ActionForm>
        </Disclosure>
      )}
    </div>
  );
}
