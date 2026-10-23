// DriverIQ — European Portuguese (pt-PT) string catalog
// All user-facing text lives here. Code and docs may use English.

export const ptPT = {
  app: {
    name: 'DriverIQ',
    tagline: 'Inteligência financeira e operacional para motoristas TVDE.',
  },
  nav: {
    painel: 'Painel',
    turno: 'Turno',
    viagens: 'Viagens',
    analises: 'Análises',
    mapa: 'Mapa',
    custos: 'Custos',
    relatorios: 'Relatórios',
    importar: 'Importar',
    definicoes: 'Definições',
    perfil: 'Perfil',
    mais: 'Mais',
    sair: 'Sair',
  },
  auth: {
    entrar: 'Entrar',
    registar: 'Criar conta',
    email: 'Email',
    password: 'Palavra-passe',
    nome: 'Nome',
    semConta: 'Ainda não tem conta?',
    jaConta: 'Já tem conta?',
    erroCredenciais: 'Email ou palavra-passe incorretos.',
    erroGenerico: 'Ocorreu um erro. Tente novamente.',
    bemVindo: 'Bem-vindo ao DriverIQ',
    criarConta: 'Crie a sua conta para começar.',
    entrarConta: 'Entre na sua conta.',
  },
  provenance: {
    imported: 'Importado',
    manual: 'Manual',
    calculated: 'Calculado',
    estimated: 'Estimado',
    unknown: 'Desconhecido',
  },
  common: {
    emBreve: 'Em breve',
    fase: 'fase',
    dadosInsuficientes: 'Dados insuficientes para uma conclusão fiável.',
    demo: 'DEMO',
    guardar: 'Guardar',
    cancelar: 'Cancelar',
    eliminar: 'Eliminar',
    editar: 'Editar',
    adicionar: 'Adicionar',
    pesquisar: 'Pesquisar',
    carregando: 'A carregar...',
    erro: 'Erro',
    sucesso: 'Sucesso',
    confirmacao: 'Tem a certeza?',
    semDados: 'Sem dados',
  },
  pages: {
    painel: { title: 'Painel', desc: 'Visão geral da sua atividade.' },
    turno: { title: 'Turno', desc: 'Registe e acompanhe os seus turnos.' },
    viagens: { title: 'Viagens', desc: 'Histórico de viagens realizadas.' },
    analises: { title: 'Análises', desc: 'Análise financeira e operacional.' },
    mapa: { title: 'Mapa', desc: 'Mapa de origens, destinos e áreas.' },
    custos: { title: 'Custos', desc: 'Gestão de custos fixos e variáveis.' },
    relatorios: { title: 'Relatórios', desc: 'Relatórios detalhados.' },
    importar: { title: 'Importar', desc: 'Importe dados de ficheiros CSV.' },
    definicoes: { title: 'Definições', desc: 'Configurações da sua conta e perfil.' },
  },
  labels: {
    fuelType: { electric: 'Elétrico', hybrid: 'Híbrido', petrol: 'Gasolina', diesel: 'Gasóleo' },
    costKind: { fixed: 'Fixo', variable: 'Variável' },
    costPeriod: {
      per_day: 'por dia',
      per_week: 'por semana',
      per_month: 'por mês',
      per_year: 'por ano',
      per_km: 'por km',
      one_off: 'pontual',
    },
    costCategory: {
      seguro: 'Seguro',
      aluguer: 'Aluguer / prestação',
      iuc: 'IUC',
      manutencao: 'Manutenção',
      pneus: 'Pneus',
      inspecao: 'Inspeção',
      limpeza: 'Limpeza',
      comunicacoes: 'Telemóvel / dados',
      licenca: 'Licença TVDE / formação',
      outro: 'Outro',
    },
    shiftCostCategory: {
      combustivel: 'Combustível',
      carregamento: 'Carregamento',
      portagem: 'Portagem',
      estacionamento: 'Estacionamento',
      lavagem: 'Lavagem',
      outro: 'Outro',
    },
    shiftStatus: { active: 'Em curso', completed: 'Terminado', cancelled: 'Cancelado' },
    period: { hoje: 'Hoje', '7d': '7 dias', '30d': '30 dias', tudo: 'Tudo' },
    view: { real: 'Os meus dados', demo: 'DEMO' },
  },
} as const;

// pt-PT number/currency/date formatters
export function formatMoney(cents: number | null | undefined): string {
  if (cents == null) return '—';
  const euros = cents / 100;
  return euros.toLocaleString('pt-PT', {
    style: 'currency',
    currency: 'EUR',
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
    // pt-PT only groups from 5 digits by default; the product shows 1 234,56 € consistently.
    useGrouping: 'always',
  });
}

export function formatDistance(metres: number | null | undefined): string {
  if (metres == null) return '—';
  if (metres < 1000) return `${metres} m`;
  const km = metres / 1000;
  return `${km.toLocaleString('pt-PT', { minimumFractionDigits: 1, maximumFractionDigits: 1, useGrouping: 'always' })} km`;
}

export function formatDate(date: Date | string | null | undefined): string {
  if (date == null) return '—';
  const d = typeof date === 'string' ? new Date(date) : date;
  return d.toLocaleDateString('pt-PT', { day: '2-digit', month: '2-digit', year: 'numeric', timeZone: 'Europe/Lisbon' });
}

export function formatTime(date: Date | string | null | undefined): string {
  if (date == null) return '—';
  const d = typeof date === 'string' ? new Date(date) : date;
  return d.toLocaleTimeString('pt-PT', { hour: '2-digit', minute: '2-digit', hour12: false, timeZone: 'Europe/Lisbon' });
}

export function formatDateTime(date: Date | string | null | undefined): string {
  if (date == null) return '—';
  return `${formatDate(date)} ${formatTime(date)}`;
}

export function formatDuration(seconds: number | null | undefined): string {
  if (seconds == null) return '—';
  const h = Math.floor(seconds / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  if (h > 0) return `${h}h ${m}min`;
  return `${m}min`;
}

export function formatNumber(n: number | null | undefined, decimals = 1): string {
  if (n == null) return '—';
  return n.toLocaleString('pt-PT', { minimumFractionDigits: decimals, maximumFractionDigits: decimals, useGrouping: 'always' });
}
