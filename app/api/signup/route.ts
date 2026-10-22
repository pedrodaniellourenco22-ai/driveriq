export const dynamic = 'force-dynamic';
import { NextRequest, NextResponse } from 'next/server';
import bcrypt from 'bcryptjs';
import { prisma } from '@/lib/prisma';

export async function POST(req: NextRequest) {
  try {
    const body = await req.json();
    const email = (body?.email as string)?.toLowerCase()?.trim();
    const password = body?.password as string;
    const name = body?.name as string;

    if (!email || !password) {
      return NextResponse.json({ error: 'Email e palavra-passe são obrigatórios.' }, { status: 400 });
    }
    if (password.length < 8) {
      return NextResponse.json({ error: 'A palavra-passe deve ter pelo menos 8 caracteres.' }, { status: 400 });
    }

    const existing = await prisma.user.findUnique({ where: { email } });
    if (existing) {
      return NextResponse.json({ error: 'Este email já está registado.' }, { status: 409 });
    }

    const passwordHash = await bcrypt.hash(password, 12);
    const user = await prisma.user.create({
      data: {
        email,
        name: name || null,
        passwordHash,
        profile: {
          create: {
            displayName: name || null,
            locale: 'pt-PT',
            currency: 'EUR',
            timezone: 'Europe/Lisbon',
          },
        },
        platforms: {
          createMany: {
            data: [
              { name: 'Uber', isCustom: false },
              { name: 'Bolt', isCustom: false },
            ],
          },
        },
      },
    });

    return NextResponse.json({ ok: true, userId: user.id }, { status: 201 });
  } catch (error: any) {
    // Log only the error type: the full error may contain request data.
    console.error('Signup error:', error?.name ?? 'unknown');
    return NextResponse.json({ error: 'Ocorreu um erro. Tente novamente.' }, { status: 500 });
  }
}
