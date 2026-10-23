import Link from 'next/link';
import { notFound } from 'next/navigation';
import { ArrowLeft } from 'lucide-react';
import { PageHeader } from '@/components/layouts/page-header';
import { Panel } from '@/components/layouts/card';
import { ActionForm } from '@/components/forms/action-form';
import { DataBadge } from '@/components/data/data-badge';
import { TripFields } from '@/components/trips/trip-fields';
import { formatDate, formatTime } from '@/i18n/pt-PT';
import { requireUserId } from '@/server/auth/session';
import { TripsRepository } from '@/server/db/trips-repository';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { PlatformsRepository } from '@/server/db/platforms-repository';
import { deleteTrip, updateTrip } from '@/server/actions/trips';

export default async function TripDetailPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const userId = await requireUserId();
  const trip = await new TripsRepository(userId).findById(id);
  if (!trip || trip.isDemo) notFound();

  const [platforms, shifts] = await Promise.all([
    new PlatformsRepository(userId).findAll({ demo: false }),
    new ShiftsRepository(userId).findAll({ demo: false, take: 30 }),
  ]);

  return (
    <div className="space-y-6 max-w-3xl">
      <Link
        href={trip.shiftId ? `/turno/${trip.shiftId}` : '/viagens'}
        className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground touch-target"
      >
        <ArrowLeft size={16} /> {trip.shiftId ? 'Turno' : 'Viagens'}
      </Link>
      <PageHeader title="Viagem" description={`${formatDate(trip.startedAt)} às ${formatTime(trip.startedAt)}`} actions={<DataBadge source={trip.source} />} />

      <Panel>
        <ActionForm action={updateTrip} submitLabel="Guardar alterações" resetOnSuccess={false}>
          <input type="hidden" name="id" value={trip.id} />
          <TripFields
            trip={trip}
            platforms={platforms}
            shifts={shifts.map((s) => ({ id: s.id, label: `${formatDate(s.startedAt)} ${formatTime(s.startedAt)}` }))}
          />
        </ActionForm>
      </Panel>

      <ActionForm action={deleteTrip} submitLabel="Eliminar viagem" variant="danger" confirm="Eliminar esta viagem?">
        <input type="hidden" name="id" value={trip.id} />
        {trip.shiftId && <input type="hidden" name="shiftId" value={trip.shiftId} />}
        {trip.shiftId && <input type="hidden" name="returnTo" value="turno" />}
      </ActionForm>
    </div>
  );
}
