# DriverIQ — Testing

## Stack

- Vitest, tests in `tests/`
- Integration tests run against a real PostgreSQL **test** database, never the development one:
  `TEST_DATABASE_URL`, or `DATABASE_URL` with `_test` appended to the database name.
- Before the run, `tests/global-setup.ts` resets the test database and applies all migrations.

## What is tested

| File | Covers |
|---|---|
| `tests/isolation/repositories.test.ts` | User B cannot read, update, delete or reference user A's vehicles, shifts, trips, cost items, platforms or import batches. Deleting a user cascades. |
| `tests/isolation/demo-and-shift-costs.test.ts` | DEMO rows are flagged and never mixed with real records (real rows cannot reference DEMO rows); clearing DEMO removes only that user's DEMO rows. Shift-cost isolation. |
| `tests/domain/money.test.ts` | Cent arithmetic; unknown (`null`) propagates and is never treated as 0. |
| `tests/domain/parse.test.ts` | pt-PT input: euros, km, odometer ("48.250"), Lisbon wall-clock times across DST. Empty input stays unknown. |
| `tests/domain/summary.test.ts` | Shift duration, odometer distance and period totals that count missing values. |
| `tests/demo/generate.test.ts` | The DEMO generator is deterministic, uses a DEMO platform and keeps trips inside their shifts. |
| `tests/i18n/formatters.test.ts` | pt-PT money, distance, duration, date and time (Europe/Lisbon, 24 h); `—` for unknown; thousands grouping. |

## Running

```bash
npm test            # all tests
npm run test:watch  # watch mode
npm run typecheck   # tsc --noEmit
npm run lint        # eslint
```

## Rule

Every new repository or query on user data needs an isolation test in `tests/isolation/`.
