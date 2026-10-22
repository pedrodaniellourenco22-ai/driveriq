# DriverIQ — Database

PostgreSQL via Prisma. `prisma/schema.prisma` is the source of truth.

Tables: users, accounts, sessions, profiles, platforms, vehicles, cost_items, shifts, trips,
shift_costs, import_batches, import_mappings.

## Migrations

Versioned migrations live in `prisma/migrations/` and are committed.

```bash
npm run db:migrate -- --name <change>   # development: create and apply a migration
npm run db:deploy                      # production / CI: apply pending migrations
```

Never use `prisma db push` against a shared or production database.

## Design notes

- Every user-owned table has `user_id` with a foreign key to `users` and `ON DELETE CASCADE`.
- `trips.fingerprint` is **indexed, not unique**: potential duplicates are kept and flagged for the
  user to review (Phase 3), never rejected or merged silently.
- Money in integer cents, distance in metres. `NULL` means unknown, never 0.

## Export and restore (standard PostgreSQL tools)

```bash
pg_dump --no-owner --no-acl --format=custom "$DATABASE_URL" -f driveriq.dump
pg_restore --no-owner --no-acl -d "$NEW_DATABASE_URL" driveriq.dump
```

## Moving to Supabase or another PostgreSQL

1. Create the new database.
2. Either restore a dump (above) or run `npm run db:deploy` against it for an empty schema.
3. Update `DATABASE_URL`.
4. Optionally add RLS policies as a second isolation layer (see `docs/security.md`).

The schema uses only standard PostgreSQL types and enums. No proprietary extensions.
