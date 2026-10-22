# DriverIQ — Database

## Schema overview

See `prisma/schema.prisma` for the source of truth.

Key tables: users, profiles, platforms, vehicles, cost_items, shifts, trips, shift_costs, import_batches, import_mappings.

## Migrations

Using `prisma db push` for schema sync (Phase 0). Versioned migrations will be added in Phase 1.

## Export and restore (standard PostgreSQL)

```bash
# Export
pg_dump --no-owner --no-acl $DATABASE_URL > driveriq_backup.sql

# Restore to another PostgreSQL
psql $NEW_DATABASE_URL < driveriq_backup.sql
```

## Migrating to Supabase or external PostgreSQL

1. Create a new PostgreSQL database (e.g. on Supabase)
2. Export with `pg_dump` as above
3. Restore to the new database
4. Update `DATABASE_URL` in `.env`
5. Run `npx prisma generate`
6. Optionally add RLS policies for Supabase (`user_id = auth.uid()`)

The schema uses standard PostgreSQL types and enums only. No proprietary extensions.
