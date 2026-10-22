# DriverIQ — Security

## Authentication

- Email + password, hashed with bcrypt (12 rounds)
- Server-side JWT sessions via Auth.js (next-auth v5)
- httpOnly secure cookies, SameSite=lax
- No secrets in localStorage

## Data isolation

- Every table has `user_id`
- All DB access through user-scoped repositories
- `userId` is derived from the server session, never from client input
- Automated tests verify cross-user isolation

## Privacy (RGPD/GDPR)

- Location data is optional
- No passenger names or contact details
- Import files are processed and discarded (raw uploads not retained)
- User-initiated data export planned (Phase 6)
- User-initiated delete-all-data planned

## Secrets

- `.env` is in `.gitignore`, never committed
- DATABASE_URL, AUTH_SECRET stored as environment variables only
- No secrets in code or logs
