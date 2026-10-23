import Link from 'next/link';
import { PageHeader } from '@/components/layouts/page-header';
import { Disclosure, EmptyHint } from '@/components/layouts/card';
import { ActionForm } from '@/components/forms/action-form';
import { DemoBanner } from '@/components/data/demo-banner';
import { DataBadge } from '@/components/data/data-badge';
import { DemoTag, PeriodSwitch, ViewSwitch } from '@/components/data/filters';
import { TripFields } from '@/components/trips/trip-fields';
import { formatDate, formatDistance, formatMoney, formatTime } from '@/i18n/pt-PT';
import { pageContext, type SearchParams } from '@/server/page-context';
import { periodStart } from '@/server/view';
import { TripsRepository } from '@/server/db/trips-repository';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { PlatformsRepository } from '@/server/db/platforms-repository';
import { createTrip } from '@/server/actions/trips';
import { knownTotal } from '@/domain/summary/recorded';

export default async function ViagensPage({ searchParams }: { searchParams: SearchParams }) {
  const ctx = await pageContext(searchParams);
  const [trips, platforms, recentShifts] = await Promise.all([
    new TripsRepository(ctx.userId).findAll({ demo: ctx.demo, from: periodStart(ctx.period), take: 500 }),
    new PlatformsRepository(ctx.userId).findAll({ demo: false }),
    ctx.demo ? [] : new ShiftsRepository(ctx.userId).findAll({ demo: false, take: 10 }),
  ]);

  const now = new Date();

  // Group by Lisbon calendar day, newest first (trips are already sorted).
  const days = new Map<string, typeof trips>();
  for (const t of trips) {
    const key = formatDate(t.startedAt);
    days.set(key, [...(days.get(key) ?? []), t]);
  }

  return (
    <div className="space-y-6 max-w-4xl">
      {ctx.demo && <DemoBanner />}
      <PageHeader title="Viagens" description="Histórico das viagens registadas." />

      {!ctx.demo && (
        <Disclosure summary="Registar viagem">
          <ActionForm action={createTrip} submitLabel="Registar viagem">
            <TripFields
              platforms={platforms}
              shifts={recentShifts.map((s) => ({ id: s.id, label: `${formatDate(s.startedAt)} ${formatTime(s.startedAt)}` }))}
              defaultStart={now}
            />
          </ActionForm>
        </Disclosure>
      )}

      <div className="flex flex-wrap gap-2">
        <PeriodSwitch base="/viagens" view={ctx.view} period={ctx.period} />
        <ViewSwitch base="/viagens" view={ctx.view} period={ctx.period} hasDemo={ctx.hasDemo} />
      </div>

      {trips.length === 0 && <EmptyHint title="Sem viagens neste período." />}

      {[...days.entries()].map(([day, list]) => {
        const fares = knownTotal(list.map((t) => t.grossFareCents));
        return (
          <section key={day} className="space-y-2">
            <h2 className="flex items-baseline justify-between text-sm font-medium text-muted-foreground px-1">
              <span>{day}</span>
              <span className="tabular-nums">
                {list.length} {list.length === 1 ? 'viagem' : 'viagens'} · {formatMoney(fares.total)}
                {fares.missing > 0 && <span className="text-amber-400"> ({fares.missing} sem tarifa)</span>}
              </span>
            </h2>
            {list.map((t) => {
              const row = (
                <div className="flex items-center justify-between gap-3 rounded-xl border border-border bg-card p-3">
                  <div className="min-w-0">
                    <p className="font-medium flex flex-wrap items-center gap-2 tabular-nums">
                      {formatTime(t.startedAt)}
                      {t.endedAt ? `–${formatTime(t.endedAt)}` : ''} · {t.platform?.name ?? 'Plataforma —'}
                      {t.isDemo && <DemoTag />}
                    </p>
                    <p className="text-sm text-muted-foreground tabular-nums">
                      {formatDistance(t.distanceM)} · gorjeta {formatMoney(t.tipsCents)} · comissão {formatMoney(t.platformFeeCents)}
                    </p>
                  </div>
                  <div className="text-right shrink-0">
                    <p className="font-semibold tabular-nums">{formatMoney(t.grossFareCents)}</p>
                    <DataBadge source={t.source} />
                  </div>
                </div>
              );
              return t.isDemo ? (
                <div key={t.id}>{row}</div>
              ) : (
                <Link key={t.id} href={`/viagens/${t.id}`} className="block hover:opacity-90">
                  {row}
                </Link>
              );
            })}
          </section>
        );
      })}
    </div>
  );
}
