# DriverIQ — Architecture

See `/home/ubuntu/driveriq_architecture.md` for the full approved proposal.

## Layers

1. **UI** (`app/`, `components/`) — thin, composes features
2. **Domain** (`src/domain/`) — pure TypeScript, all calculations, fully tested
3. **Server** (`src/server/`) — auth, user-scoped repositories
4. **Database** — PostgreSQL via Prisma ORM

Layers only talk downward. The domain layer has no React, no database, no network.

## Data isolation

Every database table has `user_id`. All access goes through repositories that require an authenticated `userId` derived from the server session. Client-supplied user IDs are never trusted.

## Key conventions

- Money: integer cents (`amount_cents`)
- Distance: metres (`distance_m`)
- Duration: seconds
- All user-facing text: `src/i18n/pt-PT.ts`
- Provenance: `Source` enum (imported, manual, calculated, estimated, unknown)
- NULL = unknown, never 0
