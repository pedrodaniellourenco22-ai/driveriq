# DriverIQ

Financial and operational analytics for TVDE drivers in Portugal.

DriverIQ helps a driver understand how much they earn per hour and per kilometre, what it costs to work,
how much time and distance they lose between trips, and how each shift compares with previous ones —
without ever presenting an estimate as a fact.

Interface in European Portuguese (pt-PT), currency EUR.

## Stack

Next.js · React · TypeScript · PostgreSQL · Prisma · Auth.js · Tailwind · Vitest

## Getting started

Requirements: Node.js 20.9+, PostgreSQL 15+.

```bash
npm install
cp .env.example .env          # fill in DATABASE_URL and AUTH_SECRET (npx auth secret)
npm run db:deploy             # apply migrations
npm run dev                   # http://localhost:3000
```

## Checks

```bash
npm run typecheck
npm run lint
npm test                      # needs PostgreSQL; uses a separate *_test database
```

## Status

| Phase | Scope | Status |
|---|---|---|
| 0 | Foundation: schema, migrations, auth, isolation, shell, docs, tests | ✅ |
| 1 | Dashboard, shifts, trips, vehicle & costs, DEMO data | ✅ |
| 2 | Financial engine ("Recebido" first), work-time counter with pauses, data-quality/confidence | Next |
| 2b | Installed Android app (Capacitor) with background GPS: km with/without passenger | Planned |
| 3 | Generic CSV importer | — |
| 4 | Historical analytics | — |
| 5 | Map (OpenStreetMap, historical only) | — |
| 6 | Reports and export | — |

## Documentation

- [Architecture](docs/architecture.md)
- [Database](docs/database.md)
- [Security](docs/security.md)
- [Testing](docs/testing.md)
- [Finance definitions](docs/finance-definitions.md)
