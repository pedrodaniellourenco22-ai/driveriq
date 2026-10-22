'use client';
import { useState } from 'react';
import { signIn } from 'next-auth/react';
import { useRouter } from 'next/navigation';
import Link from 'next/link';
import { UserPlus, Eye, EyeOff } from 'lucide-react';
import { ptPT } from '@/i18n/pt-PT';

export default function RegisterPage() {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [showPw, setShowPw] = useState(false);
  const [error, setError] = useState('');
  const [loading, setLoading] = useState(false);
  const router = useRouter();

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    setLoading(true);
    try {
      const res = await fetch('/api/signup', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ email: email?.trim()?.toLowerCase(), password, name: name?.trim() }) });
      const data = await res.json();
      if (!res.ok) { setError(data?.error || ptPT.auth.erroGenerico); return; }
      const loginRes = await signIn('credentials', { email: email?.trim()?.toLowerCase(), password, redirect: false });
      if (loginRes?.error) { router.replace('/entrar'); } else { router.replace('/dashboard'); }
    } catch { setError(ptPT.auth.erroGenerico); } finally { setLoading(false); }
  };

  return (
    <div className="min-h-screen flex items-center justify-center bg-background p-4">
      <div className="w-full max-w-md space-y-8">
        <div className="text-center">
          <h1 className="text-3xl font-bold tracking-tight text-primary">DriverIQ</h1>
          <p className="mt-2 text-sm text-muted-foreground">{ptPT.auth.criarConta}</p>
        </div>
        <form onSubmit={handleSubmit} className="space-y-4 bg-card p-6 rounded-xl border border-border">
          {error && <div className="text-sm text-destructive bg-destructive/10 p-3 rounded-lg">{error}</div>}
          <div><label className="block text-sm font-medium mb-1">{ptPT.auth.nome}</label><input type="text" value={name} onChange={(e) => setName(e.target.value)} className="w-full px-4 py-3 rounded-lg bg-secondary border border-input text-foreground placeholder:text-muted-foreground focus:ring-2 focus:ring-ring outline-none touch-target" placeholder="João Silva" /></div>
          <div><label className="block text-sm font-medium mb-1">{ptPT.auth.email}</label><input type="email" required value={email} onChange={(e) => setEmail(e.target.value)} className="w-full px-4 py-3 rounded-lg bg-secondary border border-input text-foreground placeholder:text-muted-foreground focus:ring-2 focus:ring-ring outline-none touch-target" placeholder="nome@email.com" /></div>
          <div><label className="block text-sm font-medium mb-1">{ptPT.auth.password}</label><div className="relative"><input type={showPw ? 'text' : 'password'} required minLength={8} value={password} onChange={(e) => setPassword(e.target.value)} className="w-full px-4 py-3 rounded-lg bg-secondary border border-input text-foreground placeholder:text-muted-foreground focus:ring-2 focus:ring-ring outline-none touch-target pr-12" placeholder="Mín. 8 caracteres" /><button type="button" onClick={() => setShowPw(!showPw)} className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground">{showPw ? <EyeOff size={18}/> : <Eye size={18}/>}</button></div></div>
          <button type="submit" disabled={loading} className="w-full py-3 rounded-lg bg-primary text-primary-foreground font-semibold hover:opacity-90 transition-opacity disabled:opacity-50 touch-target flex items-center justify-center gap-2"><UserPlus size={18} />{loading ? ptPT.common.carregando : ptPT.auth.registar}</button>
          <p className="text-center text-sm text-muted-foreground">{ptPT.auth.jaConta}{' '}<Link href="/entrar" className="text-primary hover:underline">{ptPT.auth.entrar}</Link></p>
        </form>
      </div>
    </div>
  );
}
