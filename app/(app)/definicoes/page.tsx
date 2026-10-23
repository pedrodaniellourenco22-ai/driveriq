import { PageHeader } from '@/components/layouts/page-header';
import { Panel } from '@/components/layouts/card';
import { ActionForm } from '@/components/forms/action-form';
import { Field } from '@/components/forms/fields';
import { requireUserId } from '@/server/auth/session';
import { ProfileRepository } from '@/server/db/profile-repository';
import { DemoService } from '@/server/demo/demo-service';
import { clearDemoData, loadDemoData, updateProfile } from '@/server/actions/settings';

export default async function DefinicoesPage() {
  const userId = await requireUserId();
  const [profile, hasDemo] = await Promise.all([new ProfileRepository(userId).get(), new DemoService(userId).hasDemo()]);

  return (
    <div className="space-y-6 max-w-2xl">
      <PageHeader title="Definições" description="Conta, perfil e dados de demonstração." />

      <Panel title="Perfil">
        <p className="text-sm text-muted-foreground mb-4">{profile?.email}</p>
        <ActionForm action={updateProfile} submitLabel="Guardar" resetOnSuccess={false}>
          <Field
            label="Nome a mostrar"
            name="displayName"
            maxLength={60}
            defaultValue={profile?.profile?.displayName ?? profile?.name ?? ''}
          />
        </ActionForm>
        <p className="text-xs text-muted-foreground mt-4">Idioma: português (Portugal) · Moeda: euro (€) · Fuso horário: Lisboa</p>
      </Panel>

      <Panel title="Dados DEMO">
        <div className="space-y-3 text-sm text-muted-foreground mb-4">
          <p>
            Os dados DEMO são <strong className="text-foreground">fictícios</strong>: duas semanas de turnos e viagens numa
            &ldquo;Plataforma DEMO&rdquo;, para ver como a aplicação funciona. Não representam valores reais de nenhuma plataforma.
          </p>
          <p>
            Ficam sempre separados dos seus dados: só aparecem quando escolhe &ldquo;DEMO&rdquo; no Painel, Turnos, Viagens ou Custos,
            e nunca entram nos totais dos seus registos.
          </p>
        </div>
        <div className="flex flex-col sm:flex-row gap-3">
          <ActionForm action={loadDemoData} submitLabel={hasDemo ? 'Recriar dados DEMO' : 'Carregar dados DEMO'} pendingLabel="A gerar…" />
          {hasDemo && (
            <ActionForm
              action={clearDemoData}
              submitLabel="Apagar dados DEMO"
              variant="danger"
              pendingLabel="A apagar…"
              confirm="Apagar todos os dados DEMO? Os seus dados reais não são afetados."
            />
          )}
        </div>
      </Panel>
    </div>
  );
}
