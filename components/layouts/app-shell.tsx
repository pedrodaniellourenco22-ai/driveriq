'use client';
import { useState } from 'react';
import Link from 'next/link';
import { usePathname } from 'next/navigation';
import { signOut } from 'next-auth/react';
import {
  LayoutDashboard, Clock, Car, BarChart3, Map, Wallet,
  FileText, Upload, Settings, MoreHorizontal, LogOut, X, Menu
} from 'lucide-react';
import { ptPT } from '@/i18n/pt-PT';

const mainNav = [
  { href: '/dashboard', label: ptPT.nav.painel, icon: LayoutDashboard },
  { href: '/turno', label: ptPT.nav.turno, icon: Clock },
  { href: '/viagens', label: ptPT.nav.viagens, icon: Car },
  { href: '/analises', label: ptPT.nav.analises, icon: BarChart3 },
  { href: '/mapa', label: ptPT.nav.mapa, icon: Map },
];

const moreNav = [
  { href: '/custos', label: ptPT.nav.custos, icon: Wallet },
  { href: '/relatorios', label: ptPT.nav.relatorios, icon: FileText },
  { href: '/importar', label: ptPT.nav.importar, icon: Upload },
  { href: '/definicoes', label: ptPT.nav.definicoes, icon: Settings },
];

const allNav = [...mainNav, ...moreNav];

export function AppShell({ children }: { children: React.ReactNode }) {
  const pathname = usePathname();
  const [moreOpen, setMoreOpen] = useState(false);

  const isActive = (href: string) => pathname === href || pathname?.startsWith(href + '/');

  return (
    <div className="min-h-screen bg-background flex">
      {/* Desktop sidebar */}
      <aside className="hidden md:flex flex-col w-60 border-r border-border bg-card fixed h-full z-30">
        <div className="p-5 border-b border-border">
          <Link href="/dashboard" className="text-xl font-bold text-primary tracking-tight">DriverIQ</Link>
          <p className="text-xs text-muted-foreground mt-1 leading-tight">{ptPT.app.tagline}</p>
        </div>
        <nav className="flex-1 p-3 space-y-1 overflow-y-auto">
          {allNav.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link key={item.href} href={item.href} className={`flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium transition-colors touch-target ${active ? 'bg-primary/10 text-primary' : 'text-muted-foreground hover:text-foreground hover:bg-secondary'}`}>
                <Icon size={18} />{item.label}
              </Link>
            );
          })}
        </nav>
        <div className="p-3 border-t border-border">
          <button onClick={() => signOut({ redirectTo: '/entrar' })} className="flex items-center gap-3 px-3 py-2.5 rounded-lg text-sm font-medium text-muted-foreground hover:text-destructive hover:bg-destructive/10 w-full transition-colors touch-target">
            <LogOut size={18} />{ptPT.nav.sair}
          </button>
        </div>
      </aside>

      {/* Main content */}
      <div className="flex-1 md:ml-60 flex flex-col min-h-screen">
        {/* Mobile top bar */}
        <header className="md:hidden flex items-center justify-between px-4 py-3 border-b border-border bg-card sticky top-0 z-20">
          <Link href="/dashboard" className="text-lg font-bold text-primary">DriverIQ</Link>
          <button onClick={() => signOut({ redirectTo: '/entrar' })} className="text-muted-foreground hover:text-destructive p-2">
            <LogOut size={18} />
          </button>
        </header>

        <main className="flex-1 p-4 md:p-6 lg:p-8 pb-24 md:pb-8">
          {children}
        </main>

        {/* Mobile bottom navigation */}
        <nav className="md:hidden fixed bottom-0 left-0 right-0 bg-card border-t border-border flex items-center justify-around px-2 py-1 z-30">
          {mainNav.map((item) => {
            const Icon = item.icon;
            const active = isActive(item.href);
            return (
              <Link key={item.href} href={item.href} className={`flex flex-col items-center py-2 px-2 min-w-[56px] touch-target ${active ? 'text-primary' : 'text-muted-foreground'}`}>
                <Icon size={20} /><span className="text-[10px] mt-0.5 font-medium">{item.label}</span>
              </Link>
            );
          })}
          <button onClick={() => setMoreOpen(true)} className="flex flex-col items-center py-2 px-2 min-w-[56px] touch-target text-muted-foreground">
            <MoreHorizontal size={20} /><span className="text-[10px] mt-0.5 font-medium">{ptPT.nav.mais}</span>
          </button>
        </nav>

        {/* More sheet */}
        {moreOpen && (
          <div className="md:hidden fixed inset-0 z-50 flex items-end">
            <div className="absolute inset-0 bg-black/60" onClick={() => setMoreOpen(false)} />
            <div className="relative w-full bg-card rounded-t-2xl border-t border-border p-4 pb-8 space-y-1 animate-in slide-in-from-bottom">
              <div className="flex justify-between items-center mb-3">
                <span className="font-semibold text-foreground">{ptPT.nav.mais}</span>
                <button onClick={() => setMoreOpen(false)} className="p-2 text-muted-foreground"><X size={18} /></button>
              </div>
              {moreNav.map((item) => {
                const Icon = item.icon;
                return (
                  <Link key={item.href} href={item.href} onClick={() => setMoreOpen(false)} className="flex items-center gap-3 px-3 py-3 rounded-lg text-sm font-medium text-muted-foreground hover:text-foreground hover:bg-secondary touch-target">
                    <Icon size={18} />{item.label}
                  </Link>
                );
              })}
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
