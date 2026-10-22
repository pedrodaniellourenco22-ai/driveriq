# DriverIQ — Security

## Authentication

- Auth.js v5 (next-auth) with the credentials provider. No custom auth system.
- Passwords hashed with bcrypt (12 rounds). Minimum length 8, checked on the server.
- JWT session in an httpOnly cookie set by Auth.js (Secure in production, SameSite=Lax).
- No tokens or secrets in `localStorage`.
- The whole `(app)` area is guarded server-side in `app/(app)/layout.tsx`.

## Data isolation

Isolation is enforced **in application code**, not by the database:

- Every user-owned table has `user_id`.
- All reads and writes go through user-scoped repositories in `server/db/`.
  A repository cannot be created without a `userId`.
- `userId` always comes from the server session (`server/auth/session.ts`), never from the request body or URL.
- Updates and deletes filter by `id` **and** `userId` in the same statement (`updateMany`/`deleteMany`),
  so there is no check-then-act gap.
- Any referenced id (vehicle, shift, platform, import batch) is checked to belong to the same user
  before it is stored (`server/db/ownership.ts`).
- `tests/isolation/repositories.test.ts` proves, against a real PostgreSQL database, that user B cannot
  read, change, delete or attach records to user A's data, and that deleting a user removes all their data.

### Limitations of application-level isolation

Without PostgreSQL row-level security (RLS), isolation is only as strong as the code path:

- **Any code that calls `prisma` directly bypasses the repositories.** Route handlers, server actions and
  scripts must never import `@/lib/prisma` for user data. Review every new data access in code review.
- **A bug in a repository affects every user.** The isolation tests must be extended for every new
  repository and every new query.
- **Anyone with the database URL sees all users' data.** Protect `DATABASE_URL` like a password.
- **Aggregate queries** (analytics, reports) are the most likely place to forget a `userId` filter.

Mitigation path: when moving to Supabase or a PostgreSQL role per request, add RLS policies
(`user_id = current_setting('app.user_id')` or `auth.uid()`) as a second layer. The schema already supports it.

A protected route does not by itself make the application secure.

## Not yet implemented

- Rate limiting on login and signup (brute force protection).
- Account lockout, password reset and email verification.
- Security headers (CSP, HSTS) configuration.
- User-initiated data export (Phase 6) and delete-all-data.

## Privacy (RGPD/GDPR)

- Location data is optional. No passenger names or contact details are stored.
- Import files are processed and discarded (raw uploads are not retained).
- Deleting a user cascades to all of their rows (tested).
- No third-party scripts are loaded on app pages.

## Secrets

- `.env` is listed in `.gitignore` and never committed. `.env.example` documents the variables without values.
- `DATABASE_URL` and `AUTH_SECRET` live only in environment variables.
- The development seed reads its user from `SEED_USER_EMAIL`/`SEED_USER_PASSWORD`; no credentials in code.
- Server logs record error types, not request bodies.
