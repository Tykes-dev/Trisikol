# Database blueprint and test plan

The current Neon profile uses the PostgreSQL migrations in `db/postgresql`. The relationship diagram also applies to PostgreSQL. See [Neon setup](NEON_SETUP.md) for the PostgreSQL test runner and its results. The MySQL sections below record the earlier validation.

This describes the schema through Flyway V14. It is a review and testing guide, not evidence that the latest migrations have run in Aiven. Never reset a real database to make a test pass.

## Relationships

```mermaid
erDiagram
    app_users ||--o| driver_profiles : vehicle
    terminals ||--o{ driver_profiles : membership
    app_users ||--o| queue_entries : waits
    terminals ||--o{ queue_entries : queue
    terminals ||--o{ fare_policies : revisions
    terminals ||--o{ fare_quotes : origin
    app_users ||--o{ fare_quotes : owns
    fare_policies ||--o{ fare_quotes : prices
    fare_quotes ||--o| rides : booking
    terminals ||--o{ rides : dispatch
    app_users o|--o{ rides : passenger_or_driver
    rides ||--o{ ride_events : transitions
    rides ||--o| cash_ledger : settlement
    app_users ||--o{ cash_ledger : driver
    rides ||--o| ride_feedback : rating_or_skip
    rides ||--o{ notifications : updates
    ride_events ||--o{ notifications : trigger
    app_users ||--o{ notifications : recipient
    app_users ||--o| account_avatars : photo
    app_users ||--o{ account_email_tokens : email_actions
    app_users ||--o{ password_resets : owner_recovery
    app_users ||--o| portfolio_test_accounts : managed_fixture
    app_users ||--o{ owner_account_events : owner_audit
    app_users ||--o{ account_security_events : actor_or_target
```

There are **17 application tables plus `flyway_schema_history`**. The diagram combines passenger/driver references and actor/target references for readability; these are separate foreign keys in SQL. `flyway_schema_history` records migration versions and checksums and has no application relationship.

## Storage and invariants

| Tables | Responsibility and important constraints |
| --- | --- |
| `app_users` | Unique mobile; ADMIN/DRIVER/PASSENGER role CHECK; password hash, credential revision, temporary-password expiry; unique verified email. Pending email does not prove inbox ownership. |
| `account_avatars`, `driver_profiles` | Account primary key gives at most one row per account. Driver profile references its terminal; role/vehicle eligibility also requires service checks. |
| `terminals`, `fare_policies` | Terminal coordinates; append-only pricing revisions in the normal application flow. Policy includes service and pickup fee settings. |
| `queue_entries` | Unique driver prevents simultaneous membership in multiple queues; account and terminal foreign keys. |
| `fare_quotes` | UUID primary key; account, policy and terminal foreign keys; server-calculated fare and route snapshots, creation and expiry. Route JSON is stored as text. |
| `rides`, `ride_events` | Unique quote permits at most one ride per quote; passenger/driver/terminal references and transition history. Valid ownership, roles and state transitions are service rules. |
| `cash_ledger` | Unique ride permits at most one cash settlement; driver reference and fixed-decimal collected/net/platform amounts. |
| `ride_feedback` | Ride primary key allows one response; CHECK accepts either integer 1–5 or skip with NULL stars. |
| `notifications` | Unique recipient/event pair prevents duplicate delivery records for the same event. References recipient, event and ride. |
| `account_email_tokens`, `password_resets` | Hashed tokens, expiry and use state; email actions have a unique account/purpose pair and credential revision. Expiry/revision validation happens in services. |
| `portfolio_test_accounts`, `owner_account_events` | Managed fixture registry and authenticated database-owner maintenance audit. No public test-seeding endpoint. |
| `account_security_events` | Admin actor and target foreign keys, reason and timestamp. Unique actor/request key prevents a committed recovery action being repeated. Historical/queue-removal rows may have NULL request keys. |

Foreign keys use restrictive deletion rather than cascading away trip or audit history. An account with protected references cannot simply be deleted; use recovery. Database foreign keys alone do not prove that a referenced account has the correct role or owns a trip.

Money uses `DECIMAL(10,2)`; fare distances/settings use fixed decimals, while map coordinates use their schema-specific numeric types. Normal cash accounting is:

`cash_collected = driver_net + platform_due`

Platform due includes the app service fee and platform pickup fee. Walk-ins currently have neither platform fee. The pickup placeholder is PHP 1 per started 500 m after the first 100 m free; admin policy revisions can change it. Quote snapshots preserve historical pricing.

**Limit:** the current schema does not CHECK every cash equation, nonnegative amount or valid ride status. Services calculate/validate these, and tests check outcomes. Add any stronger constraints using a new migration after scanning existing data; do not rewrite historical migrations or silently repair records. Direct database access is therefore a privileged operation.

## Verification matrix

| Check | What it verifies | This run |
| --- | --- | --- |
| Schema contracts | All V1–V14 migrations, repeated migrate without extra versions, expected tables, unique mobile/queue/quote/cash/email/token/request keys, role/rating CHECKs, foreign keys and restrictive deletes | H2 and disposable MySQL verified |
| Transaction contract | A failed later statement can be rolled back without retaining the earlier account change | H2 and disposable MySQL verified |
| Injection regressions | SQL-looking login inputs cannot authenticate or alter accounts; prepared JDBC parameters treat an injection string as literal data | Isolated local HTTP/H2 and MySQL verified |
| Trip races | Concurrent duplicate booking, queue join, walk-in, lifecycle/completion and cancellation/start; one ledger/event set and no duplicate earnings | Isolated H2 and MySQL with stub routing verified |
| Recovery retries | Same admin request key cannot reset twice/send a second replacement request; missing/malformed keys rejected; fresh reauthentication required | Isolated HTTP/H2 and MySQL verified |
| Session/privacy | Stale credentials, missing CSRF, role boundaries, account-private resources and rate limits | Full H2 regression and selected MySQL HTTP suites verified |
| Aiven upgrade, restart persistence and hosted interaction | Actual cloud connection/TLS, production proxy/cookies, real delivery and phone workflow | Not run in this review |

H2 is useful for fast regressions but cannot establish MySQL locking, dialect or collation behavior. By default the MySQL runner exercises schema contracts; `-IncludeFlows` also runs the trip idempotency, admin recovery, login security and account/photo HTTP suites on the disposable database. A previous cloud flow pass does not verify the new V14 change.

## Commands and safe environments

From the workspace PowerShell, run the fast schema suite:

```powershell
cd .\trisikol-backend
.\mvnw.cmd -Dtest=DatabaseContractTests test
cd ..
```

This creates temporary in-process H2 databases using synthetic fixtures. It does not read the app's Aiven credentials. Use a configured JDK for Maven.

For actual MySQL contracts, start Docker Desktop's Linux engine, then:

```powershell
.\scripts\test-mysql-contracts.ps1
# Also exercise the real local HTTP application against MySQL:
.\scripts\test-mysql-contracts.ps1 -IncludeFlows
```

Each command may download the official `mysql:8.4` image. It creates a uniquely named container and disposable database, binds only to `127.0.0.1`, generates ephemeral credentials, runs the selected tests and removes only that container afterward, including on failure. No persistent volume or Aiven configuration is used. Test-only loopback JDBC disables TLS for this disposable container; production verified TLS is unchanged. The schema test and HTTP datasource override reject non-loopback URLs and databases without the disposable name prefix. Do not set their environment variables to real credentials. Without the runner's environment, HTTP suites keep their original isolated H2 configuration.

Follow-up verification: Docker Desktop was started and **33 tests passed on disposable MySQL 8.4.13**, including nine schema contracts and the selected real HTTP/concurrency suites, with REPEATABLE_READ isolation. The container and synthetic database were removed afterward. See [upgrade acceptance evidence](MYSQL_BOOT_ACCEPTANCE.md) for the exact scope and remaining cloud/manual checks.

For the complete isolated backend regression and packaged application:

```powershell
cd .\trisikol-backend
.\mvnw.cmd package
cd ..
```

Before cloud release: back up the database, review/apply additive migrations through normal startup, verify Flyway checksums and the V14 unique index, rerun the authorized labelled cloud workflow including restart, and inspect receipts/reports across roles. Keep passwords, tokens, precise personal coordinates and full SQL error logs out of shared test evidence. Never disable TLS, foreign keys, CSRF or validation to obtain a passing result.
