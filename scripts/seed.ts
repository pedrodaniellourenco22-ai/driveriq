import { PrismaClient } from '@prisma/client';
import bcrypt from 'bcryptjs';

const prisma = new PrismaClient();

// Development-only seed. Credentials come from the environment, never from source code.
async function main() {
  if (process.env.NODE_ENV === 'production') {
    console.log('Seed skipped in production.');
    return;
  }

  const email = process.env.SEED_USER_EMAIL?.toLowerCase().trim();
  const password = process.env.SEED_USER_PASSWORD;
  if (!email || !password) {
    console.log('Seed skipped: set SEED_USER_EMAIL and SEED_USER_PASSWORD to create a development user.');
    return;
  }

  const hash = await bcrypt.hash(password, 12);

  await prisma.user.upsert({
    where: { email },
    update: {},
    create: {
      email,
      name: 'Test Driver',
      passwordHash: hash,
      profile: {
        create: {
          displayName: 'Test Driver',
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

  console.log('Seed complete.');
}

main()
  .catch((e) => { console.error(e); process.exit(1); })
  .finally(() => prisma.$disconnect());
