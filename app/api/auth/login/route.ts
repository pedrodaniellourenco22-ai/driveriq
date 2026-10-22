export const dynamic = 'force-dynamic';
import { NextRequest, NextResponse } from 'next/server';
import { signIn } from '@/auth';

export async function POST(req: NextRequest) {
  try {
    const body = await req.json();
    const { email, password } = body ?? {};
    if (!email || !password) {
      return NextResponse.json({ error: 'Email e palavra-passe são obrigatórios.' }, { status: 400 });
    }
    // signIn will throw if credentials are invalid
    await signIn('credentials', { email, password, redirect: false });
    return NextResponse.json({ ok: true });
  } catch (error: any) {
    return NextResponse.json({ error: 'Email ou palavra-passe incorretos.' }, { status: 401 });
  }
}
