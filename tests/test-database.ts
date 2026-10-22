// Integration tests never touch the development database.
// They use TEST_DATABASE_URL, or DATABASE_URL with the database name suffixed "_test".

import 'dotenv/config';

export function testDatabaseUrl(): string {
  if (process.env.TEST_DATABASE_URL) return process.env.TEST_DATABASE_URL;
  const base = process.env.DATABASE_URL;
  if (!base) throw new Error('Set DATABASE_URL or TEST_DATABASE_URL to run the integration tests.');
  const url = new URL(base);
  const name = url.pathname.replace(/^\//, '') || 'driveriq';
  url.pathname = `/${name.endsWith('_test') ? name : `${name}_test`}`;
  return url.toString();
}
