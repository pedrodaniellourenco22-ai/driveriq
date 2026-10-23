import { PageHeader } from '@/components/layouts/page-header';
import { EmptyHint, Panel } from '@/components/layouts/card';
import { OfferSimulator } from '@/components/advisor/offer-simulator';
import { formatMoney, formatNumber } from '@/i18n/pt-PT';
import { requireUserId } from '@/server/auth/session';
import { costPerKmCents, knownLocalities, knownParishes, loadHistory, situationAt } from '@/server/advisor/advisor-service';
import { rankZones } from '@/domain/advisor/simulate';
import { simulateOffer } from '@/server/actions/advisor';
import { statsByZone } from '@/domain/advisor/history';
import type { TimeBand } from '@/domain/advisor/zones';

const BANDS: { key: TimeBand; label: string }[] = [
  { key: 'manha', label: 'Manhã (6–11h)' },
  { key: 'almoco', label: 'Almoço (11–14h)' },
  { key: 'tarde', label: 'Tarde (14–17h)' },
  { key: 'final-tarde', label: 'Fim de tarde (17–20h)' },
  { key: 'noite', label: 'Noite (20h–)' },
  { key: 'madrugada', label: 'Madrugada' },
];

const MIN_SAMPLES = 3;

export default async function AnalisesPage() {
  const userId = await requireUserId();
  const { trips, after, windows } = await loadHistory(userId);
  const localities = knownLocalities(after);
  const byLocality = statsByZone(after, () => true, 'locality');
  const now = situationAt('', new Date());
  const cost = costPerKmCents();
  const ranking = rankZones(after, now, { costPerKmCents: cost, runs: 1000 });

  return (
    <div className="space-y-6 max-w-5xl">
      <PageHeader
        title="Estratégia"
        description="O que lhe acontece depois de cada viagem, e se uma proposta compensa nas 2 horas seguintes."
      />

      {after.length === 0 ? (
        <EmptyHint title="Ainda não há histórico suficiente.">
          Importe o histórico da Uber e da Bolt (ou registe viagens com hora de fim e destino) para ver esta análise.
        </EmptyHint>
      ) : (
        <>
          <p className="text-sm text-muted-foreground">
            Baseado em {trips.length} viagens reais (Uber e Bolt juntas) e {after.length} fins de viagem seguidos de outra viagem
            em menos de 60 minutos{windows.length > 0 && ` (só nos dias em que o histórico de todas as plataformas está completo: ${windows.map((w) => `${w.from.split('-').reverse().join('/')}–${w.to.split('-').reverse().join('/')}`).join(', ')})`}. Valores sem gorjetas nem portagens.
          </p>

          <Panel title="Simular uma proposta">
            <OfferSimulator localities={localities} parishes={knownParishes(after)} action={simulateOffer} />
          </Panel>

          <Panel title="Onde rende mais agora">
            <p className="text-sm text-muted-foreground mb-3">
              Se ficasse livre agora ({BANDS.find((b) => b.key === now.band)?.label ?? now.band}, {now.day === 'util' ? 'dia útil' : 'fim de semana'}), o ganho
              típico das 2 horas seguintes em cada zona, já sem o custo dos km ({formatMoney(cost)}/km).
            </p>
            {ranking.length === 0 ? (
              <p className="text-sm text-muted-foreground">Ainda não há zonas com histórico suficiente.</p>
            ) : (
              <ol className="space-y-1 text-sm tabular-nums">
                {ranking.slice(0, 8).map((r, i) => (
                  <li key={r.zoneLabel} className="flex justify-between gap-3 border-t border-border py-1.5 first:border-t-0">
                    <span className="min-w-0 truncate">
                      {i + 1}. {r.zoneLabel} <span className="text-muted-foreground">({r.samples} casos)</span>
                    </span>
                    <span className="font-medium">{formatMoney(r.forecast.net50)}</span>
                  </li>
                ))}
              </ol>
            )}
          </Panel>

          <Panel title="Depois de deixar o passageiro — por localidade">
            <div className="overflow-x-auto -mx-4 px-4">
              <table className="w-full text-sm tabular-nums">
                <thead className="text-left text-muted-foreground">
                  <tr>
                    <th className="py-2 pr-3 font-medium">Localidade</th>
                    <th className="py-2 pr-3 font-medium">Amostras</th>
                    <th className="py-2 pr-3 font-medium">Espera típica</th>
                    <th className="py-2 pr-3 font-medium">Nova viagem ≤10 min</th>
                    <th className="py-2 font-medium">Viagem seguinte (típica)</th>
                  </tr>
                </thead>
                <tbody>
                  {byLocality.map((z) => (
                    <tr key={z.zone} className="border-t border-border">
                      <td className="py-2 pr-3">{z.zoneLabel}</td>
                      <td className="py-2 pr-3">{z.samples}</td>
                      {z.samples < MIN_SAMPLES ? (
                        <td colSpan={3} className="py-2 text-muted-foreground">
                          Dados insuficientes
                        </td>
                      ) : (
                        <>
                          <td className="py-2 pr-3">{formatNumber(z.medianWaitMin, 0)} min</td>
                          <td className="py-2 pr-3">{Math.round(z.shareWithin10Min * 100)}%</td>
                          <td className="py-2">{formatMoney(z.medianNextEarningsCents)}</td>
                        </>
                      )}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Panel>

          <Panel title="Por faixa horária (todas as localidades)">
            <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-3">
              {BANDS.map((b) => {
                const s = statsByZone(after, (a) => a.band === b.key, 'locality');
                const n = s.reduce((sum, z) => sum + z.samples, 0);
                const all = after.filter((a) => a.band === b.key);
                const quick = all.filter((a) => a.waitMin <= 10).length;
                return (
                  <div key={b.key} className="rounded-lg border border-border p-3">
                    <p className="text-xs uppercase tracking-wide text-muted-foreground">{b.label}</p>
                    {n < MIN_SAMPLES ? (
                      <p className="text-sm text-muted-foreground mt-1">Dados insuficientes ({n})</p>
                    ) : (
                      <>
                        <p className="text-xl font-semibold">{Math.round((quick / all.length) * 100)}%</p>
                        <p className="text-xs text-muted-foreground">com nova viagem em ≤10 min · {n} amostras</p>
                      </>
                    )}
                  </div>
                );
              })}
            </div>
          </Panel>
        </>
      )}
    </div>
  );
}
