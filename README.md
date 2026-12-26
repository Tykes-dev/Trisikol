# TrisiKol

Hosting preparation: [Vercel + Java API deployment checklist](docs/DEPLOYMENT.md). Configuration is prepared; no public deployment or hosted acceptance test has been completed.

Admin-assisted passenger/driver recovery: [User accounts, temporary passwords and verified-email replacement](docs/ADMIN_ACCOUNT_RECOVERY.md). Requires a normal backend restart to apply V13; no cloud account was reset during implementation.

Email verification/recovery is implemented with isolated fake-sender tests; real
sending is opt-in with `Start-TrisiKol.cmd -EnableEmail` (private credential prompts; delivery still needs a real mailbox check). See [email verification and recovery](docs/EMAIL_VERIFICATION_AND_RECOVERY.md)
for behavior, security limits, activation and what has not been verified.

TrisiKol is a portfolio project for tricycle bookings and TODA terminal management,
using a React/Vite client and a Spring Boot API. It is under active development.
The current client is a responsive web application; it is not a Flutter or native
mobile build.

## Workspace layout

- `trisikol-web/` — React client application
- `trisikol-backend/` — Spring Boot API
- `docs/` — architecture and API documentation
- `docker-compose.yml` — local service dependencies

## Current milestone

For a double-click local preview, use **Start-TrisiKol.cmd** in this folder.
It opens the default browser and prompts privately if the Aiven API needs starting.
See [launcher instructions](docs/START_PREVIEW.md); this is local preview, not public hosting.

The current milestone is a tested **multi-terminal cash-trip portfolio flow**:

- Passenger signup, session login/logout, role authorization and admin-created driver accounts.
- Database-backed fare revisions with administrator identity and change reasons.
- Server-side road-route quotes, a FIFO terminal queue, booking and trip transitions.
- Walk-in trips with no app service fee, and a cash ledger that records app fees separately from driver earnings.
- Connected passenger, driver and administrator screens; vehicle registration and profile-name editing.
- Mobile manifest and a tested public offline fallback; physical-device installation still needs verification.
- Saved account-private ride notifications, with read/unread actions.
- Manual TODA selection, separate queues/fare policies and driver assignment.
- Pickup-pin-based nearby TODA suggestions, ranked by approximate straight-line proximity. Selecting a TODA keeps both trip pins and requests a fresh road-route fare quote.
- Restored demo-style administrator UI with responsive cards, bottom navigation and scrollable dialogs.
- Driver mobile navigation, action-first trip controls, searchable history and separate earnings/vehicle screens.
- Private completed-trip cash receipts with HTML download and browser print/PDF controls (not tax invoices).
- Administrator date/TODA-filtered cash analytics with daily/source/TODA breakdowns and snapshot-consistent analytics/trip CSV exports.
- Local-demo password recovery: expiring one-use codes and old-session revocation. Delivery uses a private local outbox, not SMS.

Verification: 70 backend tests (including owner recovery and managed test accounts), 27 frontend helper tests, frontend
lint/build and backend packaging passed. Browser checks covered admin setup,
passenger booking, driver acceptance/start/completion, fee-free walk-ins, history,
profile editing, repeat bookings, persisted cash records after restart, and the
production offline fallback. UI checks used an isolated test database and fixture
routes. A separate OSRM check using approved demo pins returned a real road quote.
This is a portfolio milestone, not a production transport release.

Prices, discount handling, dispatch timeouts and location thresholds are portfolio
placeholders, not an approved LGU/TODA operating policy. Electronic payments,
fee remittance, verified discounts, production SMS recovery, background push, approved service-area matching, live driver tracking and public
deployment remain unfinished. Local H2 development has been exercised; MySQL and
physical-device behavior still need validation.

See [authentication setup](docs/AUTHENTICATION.md) for startup commands,
first-admin setup and database options, [testing](docs/TESTING.md) for module
checks, and [progress](docs/PROGRESS.md) for the remaining work.

For cloud MySQL setup, see the [Aiven connection and desktop testing guide](docs/AIVEN_MYSQL.md).
The read-only probe is separate from the opt-in application launcher, which
preflights verified TLS, then runs migrations against Aiven on local API port 8082.
Use `scripts/start-aiven-backend.ps1 -BootstrapAdmin` and, in a second terminal,
`scripts/start-aiven-web.ps1` for the isolated cloud-database preview on port 5176.
The user confirmed the connection probe passed; full cloud application tests and
public deployment remain pending. This does not transfer existing H2 data.

For forgotten admin credentials and repeatable accounts for all three roles, use
the [private owner recovery/test-user guide](docs/ACCOUNT_RECOVERY.md).
`scripts/manage-aiven-accounts.ps1 -Action SetupTestUsers` generates credentials
only when explicitly run; reruns never silently overwrite existing passwords.
Writable owner commands apply additive V8 account-registry/audit migrations.

Quick start from the workspace root:

```powershell
.\scripts\start-backend.ps1
```

In a second terminal:

```powershell
cd trisikol-web
npm ci
npm run dev -- --host 127.0.0.1 --port 5174 --strictPort
```

Open http://127.0.0.1:5174/login and create a passenger account. Local development uses an ignored H2 database file; MySQL is configured separately. There are no default admin passwords.

Local database files, environment secrets, backups, private keys, business
documents and local tool settings are excluded from version control. Supply your
own local configuration; never place private credentials in frontend `VITE_*` values.

## Feature delivery branch

The combined delivery branch `codex/driver-receipts-reports` contains the
admin mobile UI, nearby TODA suggestions, driver mobile UI, trip receipts and
admin analytics/reporting commits, preserving their original history.
The individual feature branches remain available locally. Merging the combined
pull request incorporates all five features; separate merges of its constituent
branches are not needed. Check GitHub for the pull request's current status.

Saved notifications, multiple TODAs, local-demo recovery and the current trip
flow are retained. Proximity is not coverage approval or fare distance. Reports
are saved cash records, not verified payments, revenue settlement or profit.

See [recovery implementation, tests and limitations](docs/PASSWORD-RECOVERY.md),
[TODA behavior](docs/MULTIPLE-TODAS.md) and
[saved notification behavior](docs/RIDE-NOTIFICATIONS.md). See
[nearby TODA checks](docs/NEARBY-TODAS.md) and [admin UI checks](docs/ADMIN_UI.md)
for the earlier local changes. New module guides:
[driver UI](docs/DRIVER_MOBILE.md), [receipts](docs/TRIP_RECEIPTS.md) and
[admin analytics/exports](docs/ADMIN_REPORTS.md), including tests and limitations.

See [cloud E2E, mobile booking and loading checks](docs/CLOUD_E2E_AND_MOBILE.md)
for the new test runner, current verified/pending checks, private setup steps and performance budgets.
