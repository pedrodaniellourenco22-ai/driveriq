import { redirect } from 'next/navigation';
import { auth } from '@/auth';
import { AppShell } from '@/components/layouts/app-shell';

export default async function AppLayout({ children }: { children: React.ReactNode }) {
  const session = await auth();
  if (!session?.user) {
    redirect('/entrar');
  }
  return <AppShell>{children}</AppShell>;
}
