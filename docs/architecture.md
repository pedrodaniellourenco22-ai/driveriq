# DriverIQ — Architecture

Next.js (App Router) + React + TypeScript, PostgreSQL via Prisma, Auth.js v5.

## Layers

1. **UI** (`app/`, `components/`) — thin, composes features. Never calculates money.
2. **Domain** (`domain/`) — pure TypeScript, all calculations, fully tested. No React, no database, no network.
3. **Server** (`server/auth/`, `server/db/`) — session helpers and user-scoped repositories.
4. **Database** — PostgreSQL via Prisma (`prisma/schema.prisma`, `prisma/migrations/`).

Layers only talk downward.

## Folders

| Folder | Contents |
|---|---|
| `app/(auth)/entrar`, `registar` | Login and signup |
| `app/(app)/…` | Protected area: painel, turno, viagens, analises, mapa, custos, relatorios, importar, definicoes |
| `app/api/` | Route handlers (auth, signup, vehicles) |
| `domain/` | Money helpers and domain types (finance, quality, shifts arrive in Phase 2) |
| `importers/core/` | Importer interface; `uber/` and `bolt/` stay empty until real export samples exist |
| `server/auth/session.ts` | `requireUserId()` / `getSessionUserId()` |
| `server/db/` | User-scoped repositories and ownership checks |
| `components/data/` | DataBadge, DemoBanner, InsufficientData |
| `components/layouts/` | AppShell (desktop sidebar, mobile bottom nav + "Mais") |
| `i18n/pt-PT.ts` | All user-facing text and pt-PT formatters |
| `tests/` | Vitest unit and isolation tests |
| `docs/` | Architecture, database, security, testing, finance definitions |

## Data isolation

See `docs/security.md`. Every user-owned table has `user_id`; all access goes through repositories that
take the session user id; referenced ids are checked for ownership.

## Phase 1 additions

- `server/actions/` — server actions (vehicles & costs, shifts, trips, settings). Each validates input with the
  pure parsers in `domain/input/parse.ts`, takes the user id from the session and goes through a repository.
- `server/demo/` — deterministic DEMO generator and `DemoService` (load/clear only the user's `is_demo` rows).
- `server/view.ts`, `server/page-context.ts` — URL filters (`?periodo=hoje|7d|30d|tudo`, `?dados=demo`).
- `domain/summary/recorded.ts` — totals of recorded facts that report how many records lack each value.

### DEMO separation

Every user-owned table has `is_demo`. Real records can only reference real records (enforced in
`server/db/ownership.ts`), lists and totals always filter on one side, and DEMO rows are read-only in the UI.

## Conventions

- Money: integer cents. Distance: metres. Duration: seconds.
- `NULL` = unknown, never 0.
- Provenance: `Source` enum (imported, manual, calculated, estimated, unknown) — row level for now.
  Field-level provenance is an open decision for Phase 2 (see `docs/finance-definitions.md`).
