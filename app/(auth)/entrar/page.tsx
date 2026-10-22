'use client';
import { useState } from 'react';
import { signIn } from 'next-auth/react';
import { useRouter } from 'next/navigation';
import Link from 'next/link';
import { LogIn, Eye, EyeOff } from 'lucide-react';
import { ptPT } from '@/i18n/pt-PT';

export default function LoginPage() {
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
      const res = await signIn('credentials', {
        email: email?.trim()?.toLowerCase(),
        password,
        redirect: false,
      });
      if (res?.error) {
        setError(ptPT.auth.erroCredenciais);
      } else {
        router.replace("/dashboard");
      }
    } catch {
      setError(ptPT.auth.erroGenerico);
    } finally {
      setLoading(false);
    }
  };

  return (
    <div className="min-h-screen flex items-center justify-center bg-background p-4">
      <div className="w-full max-w-md space-y-8">
        <div className="text-center">
          <h1 className="text-3xl font-bold tracking-tight text-primary">DriverIQ</h1>
          <p className="mt-2 text-sm text-muted-foreground">{ptPT.auth.entrarConta}</p>
        </div>
        <form onSubmit={handleSubmit} className="space-y-4 bg-card p-6 rounded-xl border border-border">
          {error && <div className="text-sm text-destructive bg-destructive/10 p-3 rounded-lg">{error}</div>}
          <div>
            <label className="block text-sm font-medium mb-1">{ptPT.auth.email}</label>
            <input type="email" required value={email} onChange={(e) => setEmail(e.target.value)} className="w-full px-4 py-3 rounded-lg bg-secondary border border-input text-foreground placeholder:text-muted-foreground focus:ring-2 focus:ring-ring outline-none touch-target" placeholder="nome@email.com" />
          </div>
          <div>
            <label className="block text-sm font-medium mb-1">{ptPT.auth.password}</label>
            <div className="relative">
              <input type={showPw ? 'text' : 'password'} required value={password} onChange={(e) => setPassword(e.target.value)} className="w-full px-4 py-3 rounded-lg bg-secondary border border-input text-foreground placeholder:text-muted-foreground focus:ring-2 focus:ring-ring outline-none touch-target pr-12" placeholder="••••••••" />
              <button type="button" onClick={() => setShowPw(!showPw)} className="absolute right-3 top-1/2 -translate-y-1/2 text-muted-foreground hover:text-foreground"><span>{showPw ? <EyeOff size={18}/> : <Eye size={18}/>}</span></button>
            </div>
          </div>
          <button type="submit" disabled={loading} className="w-full py-3 rounded-lg bg-primary text-primary-foreground font-semibold hover:opacity-90 transition-opacity disabled:opacity-50 touch-target flex items-center justify-center gap-2">
            <LogIn size={18} />{loading ? ptPT.common.carregando : ptPT.auth.entrar}
          </button>
          <p className="text-center text-sm text-muted-foreground">{ptPT.auth.semConta}{' '}<Link href="/registar" className="text-primary hover:underline">{ptPT.auth.registar}</Link></p>
        </form>
      </div>
    </div>
  );
}
