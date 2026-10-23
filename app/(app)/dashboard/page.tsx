import Link from 'next/link';
import { ChevronRight, Info, PlayCircle } from 'lucide-react';
import { PageHeader } from '@/components/layouts/page-header';
import { EmptyHint, Panel } from '@/components/layouts/card';
import { DemoBanner } from '@/components/data/demo-banner';
import { MetricCard, missingNote } from '@/components/data/metric-card';
import { DemoTag, PeriodSwitch, ViewSwitch } from '@/components/data/filters';
import { formatDate, formatDistance, formatDuration, formatMoney, formatTime, ptPT } from '@/i18n/pt-PT';
import { pageContext, type SearchParams } from '@/server/page-context';
import { periodStart, withParams } from '@/server/view';
import { ShiftsRepository } from '@/server/db/shifts-repository';
import { TripsRepository } from '@/server/db/trips-repository';
import { ShiftCostsRepository } from '@/server/db/shift-costs-repository';
import { ProfileRepository } from '@/server/db/profile-repository';
import { summarizeRecorded } from '@/domain/summary/recorded';
import { shiftDurationSeconds } from '@/domain/shifts';

export default async function DashboardPage({ searchParams }: { searchParams: SearchParams }) {
  const ctx = await pageContext(searchParams);
  const from = periodStart(ctx.period);
  const shiftsRepo = new ShiftsRepository(ctx.userId);
  const [trips, shifts, shiftCosts, open, profile] = await Promise.all([
    new TripsRepository(ctx.userId).findAll({ demo: ctx.demo, from }),
    shiftsRepo.findAll({ demo: ctx.demo, from }),
    new ShiftCostsRepository(ctx.userId).findInPeriod({ demo: ctx.demo, from }),
    ctx.demo ? null : shiftsRepo.findOpen(),
    new ProfileRepository(ctx.userId).get(),
  ]);

  const s = summarizeRecorded(trips, shifts);
  const shiftCostsTotal = shiftCosts.length ? shiftCosts.reduce((sum, c) => sum + c.amountCents, 0) : null;
  const name = profile?.profile?.displayName ?? profile?.name;
  const periodLabel = ptPT.labels.period[ctx.period].toLowerCase();
  const noData = s.tripCount === 0 && s.shiftCount === 0;

  return (
    <div className="space-y-6 max-w-5xl">
      {ctx.demo && <DemoBanner />}
      <PageHeader
        title={name ? `Olá, ${name.split(' ')[0]}` : 'Painel'}
        description={ctx.demo ? 'Exemplo com dados fictícios.' : 'O que registou, sem estimativas.'}
      />

      {open && (
        <Link
          href={`/turno/${open.id}`}
          className="flex items-center gap-3 rounded-xl border border-primary/40 bg-primary/10 p-4 hover:bg-primary/15 transition-colors"
        >
          <PlayCircle className="text-primary shrink-0" />
          <div className="flex-1">
            <p className="font-semibold">Turno em curso</p>
            <p className="text-sm text-muted-foreground">Desde {formatTime(open.startedAt)} de {formatDate(open.startedAt)}</p>
          </div>
          <ChevronRight className="text-muted-foreground" />
        </Link>
      )}

      <div className="flex flex-wrap gap-2">
        <PeriodSwitch base="/dashboard" view={ctx.view} period={ctx.period} />
        <ViewSwitch base="/dashboard" view={ctx.view} period={ctx.period} hasDemo={ctx.hasDemo} />
      </div>

      {noData ? (
        <EmptyHint title={`Sem registos (${periodLabel}).`}>
          <p>
            <Link href="/turno" className="text-primary hover:underline">
              Inicie um turno
            </Link>{' '}
            ou{' '}
            <Link href="/viagens" className="text-primary hover:underline">
              registe uma viagem
            </Link>
            .{!ctx.hasDemo && (
              <>
                {' '}Para ver um exemplo, carregue dados DEMO em{' '}
                <Link href="/definicoes" className="text-primary hover:underline">
                  Definições
                </Link>
                .
              </>
            )}
          </p>
        </EmptyHint>
      ) : (
        <>
          <section className="grid grid-cols-2 lg:grid-cols-3 gap-3">
            <MetricCard
              label="Tarifas registadas"
              value={formatMoney(s.fares.total)}
              note="Valor bruto, como foi introduzido"
              warning={missingNote(s.fares.missing, s.tripCount, 'viagens')}
            />
            <MetricCard
              label="Gorjetas registadas"
              value={formatMoney(s.tips.total)}
              warning={missingNote(s.tips.missing, s.tripCount, 'viagens')}
            />
            <MetricCard
              label="Comissões registadas"
              value={formatMoney(s.platformFees.total)}
              warning={missingNote(s.platformFees.missing, s.tripCount, 'viagens')}
            />
            <MetricCard label="Viagens" value={String(s.tripCount)} />
            <MetricCard
              label="Horas em turno"
              value={formatDuration(s.shiftSeconds.total)}
              note={`${s.shiftCount - s.openShiftCount} ${s.shiftCount - s.openShiftCount === 1 ? 'turno terminado' : 'turnos terminados'}`}
              warning={s.openShiftCount ? `${s.openShiftCount} em curso não contam` : null}
            />
            <MetricCard
              label="Custos de turno registados"
              value={formatMoney(shiftCostsTotal)}
              note="Combustível, carregamento, portagens…"
            />
            <MetricCard
              label="Km com passageiro"
              value={formatDistance(s.passengerDistanceM.total)}
              warning={missingNote(s.passengerDistanceM.missing, s.tripCount, 'viagens')}
            />
            <MetricCard
              label="Km totais (conta-km)"
              value={formatDistance(s.odometerDistanceM.total)}
              warning={missingNote(s.odometerDistanceM.missing, s.shiftCount - s.openShiftCount, 'turnos')}
            />
          </section>

          <div className="flex gap-3 rounded-xl border border-border bg-card/60 p-4 text-sm text-muted-foreground">
            <Info size={18} className="shrink-0 mt-0.5" />
            <p>
              Estes valores são somas do que registou. Ganho por hora, por km e o resultado depois de custos chegam com o motor
              financeiro (fase 2), que vai indicar sempre o que é estimado e o que falta.
            </p>
          </div>

          <Panel
            title="Últimos turnos"
            action={
              <Link href={withParams('/turno', { dados: ctx.view, periodo: ctx.period }, {})} className="text-sm text-primary hover:underline">
                Ver todos
              </Link>
            }
          >
            <div className="space-y-2">
              {shifts.length === 0 && <p className="text-sm text-muted-foreground">Sem turnos neste período.</p>}
              {shifts.slice(0, 5).map((sh) => (
                <Link
                  key={sh.id}
                  href={`/turno/${sh.id}`}
                  className="flex items-center justify-between gap-3 rounded-lg border border-border p-3 hover:border-primary/40"
                >
                  <span className="font-medium flex items-center gap-2">
                    {formatDate(sh.startedAt)} · {formatTime(sh.startedAt)}
                    {sh.isDemo && <DemoTag />}
                  </span>
                  <span className="text-sm text-muted-foreground tabular-nums">
                    {sh._count.trips} {sh._count.trips === 1 ? 'viagem' : 'viagens'} ·{sh.endedAt ? formatDuration(shiftDurationSeconds(sh.startedAt, sh.endedAt)) : 'em curso'}
                  </span>
                </Link>
              ))}
            </div>
          </Panel>
        </>
      )}
    </div>
  );
}
