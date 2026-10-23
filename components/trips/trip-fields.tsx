// Manual trip fields, shared by the trips page and the shift detail page.
// Empty money and distance fields are stored as unknown, never as zero.

import { Field, FieldGrid, MoneyField, SelectField } from '@/components/forms/fields';
import { centsToInputValue, metresToKmInputValue, toLisbonInputValue } from '@/domain/input/parse';
import type { Trip } from '@prisma/client';

export function TripFields({
  platforms,
  shifts,
  trip,
  fixedShiftId,
  defaultStart,
}: {
  platforms: { id: string; name: string }[];
  shifts?: { id: string; label: string }[];
  trip?: Trip;
  fixedShiftId?: string;
  defaultStart?: Date;
}) {
  return (
    <>
      {fixedShiftId && <input type="hidden" name="shiftId" value={fixedShiftId} />}
      <FieldGrid>
        <Field
          label="Início"
          name="startedAt"
          type="datetime-local"
          required
          defaultValue={toLisbonInputValue(trip?.startedAt ?? defaultStart)}
        />
        <Field label="Fim" name="endedAt" type="datetime-local" defaultValue={toLisbonInputValue(trip?.endedAt)} />
        <SelectField
          label="Plataforma"
          name="platformId"
          options={[{ value: '', label: 'Não indicada' }, ...platforms.map((p) => ({ value: p.id, label: p.name }))]}
          defaultValue={trip?.platformId ?? ''}
        />
        {shifts && !fixedShiftId && (
          <SelectField
            label="Turno"
            name="shiftId"
            options={[{ value: '', label: 'Sem turno' }, ...shifts.map((s) => ({ value: s.id, label: s.label }))]}
            defaultValue={trip?.shiftId ?? ''}
          />
        )}
        <Field
          label="Distância com passageiro"
          name="distance"
          inputMode="decimal"
          placeholder="Ex.: 8,4"
          suffix="km"
          defaultValue={metresToKmInputValue(trip?.distanceM)}
        />
        <MoneyField
          label="Tarifa"
          name="fare"
          hint="Valor tal como a plataforma o mostra."
          defaultValue={centsToInputValue(trip?.grossFareCents)}
        />
        <MoneyField label="Gorjeta" name="tips" hint="0 se não houve; vazio se não sabe." defaultValue={centsToInputValue(trip?.tipsCents)} />
        <MoneyField label="Comissão da plataforma" name="fee" hint="Vazio se não sabe." defaultValue={centsToInputValue(trip?.platformFeeCents)} />
        <MoneyField label="Portagens" name="tolls" defaultValue={centsToInputValue(trip?.tollsCents)} />
      </FieldGrid>
    </>
  );
}
