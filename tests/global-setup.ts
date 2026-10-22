import { execSync } from 'node:child_process';
import { testDatabaseUrl } from './test-database';

// Creates the test database if needed and applies all versioned migrations to it.
export default function setup() {
  execSync('npx prisma migrate reset --force --skip-seed --skip-generate', {
    stdio: 'inherit',
    env: { ...process.env, DATABASE_URL: testDatabaseUrl() },
  });
}
