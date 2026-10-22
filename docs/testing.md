# DriverIQ — Testing

## Stack

- Vitest, tests in `tests/`
- Integration tests run against a real PostgreSQL **test** database, never the development one:
  `TEST_DATABASE_URL`, or `DATABASE_URL` with `_test` appended to the database name.
- Before the run, `tests/global-setup.ts` resets the test database and applies all migrations.

## What is tested (Phase 0)

| File | Covers |
|---|---|
| `tests/isolation/repositories.test.ts` | User B cannot read, update, delete or reference user A's vehicles, shifts, trips, cost items, platforms or import batches. Deleting a user cascades. |
| `tests/domain/money.test.ts` | Cent arithmetic; unknown (`null`) propagates and is never treated as 0. |
| `tests/i18n/formatters.test.ts` | pt-PT money, distance, duration, date and time (Europe/Lisbon, 24 h); `—` for unknown. |

## Running

```bash
npm test            # all tests
npm run test:watch  # watch mode
npm run typecheck   # tsc --noEmit
npm run lint        # eslint
```

## Rule

Every new repository or query on user data needs an isolation test in `tests/isolation/`.
