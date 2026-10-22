import { testDatabaseUrl } from './test-database';

// Point the shared Prisma client at the test database before any test imports it.
process.env.DATABASE_URL = testDatabaseUrl();
