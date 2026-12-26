# TrisiKol

TrisiKol is a mobile-first tricycle booking and TODA terminal management application for the Philippines. It connects passengers, drivers and administrators through road-based fare quotes, terminal queues, cash-trip tracking and reporting.

Built as a full-stack portfolio project, it demonstrates how a ride request moves between roles and becomes a persistent trip, receipt and financial record.

> **Project status:** Ready for manual role-flow acceptance after local setup. Automated backend and disposable MySQL checks have passed. Public deployment, hosted security checks and real email delivery acceptance remain pending. Fare rules are configurable portfolio placeholders, not an approved LGU or TODA tariff.

[Features](#current-capabilities) · [Setup](#local-setup) · [Testing](#testing) · [Architecture](#architecture) · [Limitations](#known-limitations) · [Documentation](#documentation)

## Current implementation

| Area | Status |
| --- | --- |
| Passenger, driver and administrator interfaces | Implemented as a responsive web application |
| API and persistent storage | Spring Boot API with MySQL integration and Flyway migrations |
| Database verification | Schema and selected HTTP/concurrency suites passed on disposable MySQL 8.4.13 |
| Email verification and recovery | Implemented; real Gmail SMTP is opt-in and requires a mailbox delivery check |
| Mobile delivery | Web manifest and public offline fallback; native packaging and physical-device acceptance remain pending |
| Hosting | Vercel frontend and separate Java API configuration prepared; no verified public deployment |

TrisiKol currently runs in a browser. It is not a Flutter, Android or iOS native build. A future portfolio QR code would open its hosted HTTPS application URL.

## Current capabilities

### Passenger experience

- Passenger registration, mobile-number/password sign-in and account settings.
- Map-based pickup and destination selection, manual TODA selection and nearby-terminal suggestions.
- Server-calculated road-route quotes with fare, discount and platform-fee breakdowns.
- Cash bookings, trip status updates, cancellation and saved history.
- Completion notifications, optional notification sound, driver ratings or skip, and booking-map reset.
- Account-private completed-trip receipts with download and browser print/PDF controls.
- Profile name/photo updates, authenticated password changes, and verified-email recovery when enabled.

### Driver experience

- Administrator-created accounts with vehicle details and TODA assignment.
- Terminal queue membership, ride offers and accept/start/complete controls.
- Walk-in trip recording from the assigned terminal.
- Trip history, cash receipts and separate driver earnings/platform amounts due.
- Mobile navigation for terminal, trips, earnings, vehicle and account screens.

### Administrator experience

- Multiple TODAs with map-based terminal location editing and separate queues.
- Driver registration, vehicle management, eligibility and terminal assignment.
- Fare-policy revisions with administrator identity and change reasons.
- Trip oversight, transition history and saved notifications.
- Date/TODA-filtered cash analytics, breakdowns and CSV exports.
- Audited passenger/driver recovery with administrator reauthentication, temporary passwords and verified-email replacement.

### Fare and transaction rules

- Fare quotes use road routing; nearby TODA suggestions use approximate straight-line proximity. Suggestions do not establish legal coverage or fare distance.
- App bookings charge passenger-paid platform fees. The pickup-fee placeholder allows the first 100 m free, then PHP 1 per started 500 m beyond that allowance; administrators can revise the policy.
- Platform service and pickup fees are recorded as owed to the platform, separate from driver net earnings. Walk-ins currently have neither platform fee.
- Historical quotes preserve their pricing snapshot. Later policy edits do not reprice completed trips.
- Repeated booking/completion requests must not create duplicate rides, cash records or earnings.

These rules demonstrate the workflow. Local fare approval, driver access restrictions and discount eligibility require validation before real transport use.

## Users and roles

| Role | Responsibility |
| --- | --- |
| Passenger | Request and review trips, manage their account, view their own receipts and submit feedback |
| Driver | Manage queue availability, handle assigned trips and walk-ins, view their vehicle and earnings |
| Admin | Manage TODAs, drivers and pricing; review reports; assist with audited account recovery |

Public registration creates passengers only. Driver creation is administrator-controlled; first-admin and managed test-account setup use private owner tooling.

## Tech stack

| Area | Technology |
| --- | --- |
| Frontend | React 19, JavaScript, Vite 8, React Router |
| Interface | CSS, Framer Motion, locally bundled Tabler icons |
| Maps and routing | Leaflet, React Leaflet, OpenStreetMap tiles/data, OSRM road routing |
| API | Java, Spring Boot 4.2.1, Spring MVC |
| Security | Spring Security, cookie sessions, CSRF protection, BCrypt password hashing |
| Persistence | Spring Data JPA/Hibernate and JDBC for selected operations |
| Database | MySQL 8.4; Aiven cloud integration; H2 for local development and isolated tests |
| Migrations | Flyway, currently V1–V14 |
| Email | Spring Mail / optional Gmail SMTP |
| Verification | JUnit/Spring Boot HTTP tests, Node.js test runner, ESLint, disposable Docker MySQL |
| Deployment preparation | Docker Java API image and Vercel frontend API proxy |

## Architecture

```mermaid
flowchart LR
    Users[Passenger / Driver / Admin] --> Web[React mobile web UI]
    Web -->|Cookie session + CSRF| API[Spring Boot API /api]
    API --> Services[Application services]
    Services --> Persistence[JPA repositories / JDBC]
    Persistence --> DB[(MySQL)]
    Services --> Routing[OSRM routing]
    Services --> Email[Optional SMTP delivery]
```

Controllers handle HTTP requests. Services enforce ownership, role permissions, fare rules, lifecycle transitions and recovery constraints. Repositories and JDBC persist accounts, quotes, queues, trips, cash records and audit history.

The API is authoritative for fares and trip state. Authentication uses server-side sessions rather than frontend-stored JWTs. The intended hosted path keeps browser requests under the frontend's `/api` proxy; database and email credentials remain on the backend.

See the [database blueprint](docs/DATABASE_BLUEPRINT.md) for the entity diagram, constraints, transaction rules and verification matrix.

## Repository structure

```text
Trisikol/
|-- trisikol-web/                 React/Vite application and frontend tests
|   `-- src/
|       |-- components/          Shared interface components
|       |-- features/            Authentication, rides and admin features
|       |-- pages/               Role screens and account flows
|       |-- services/            API client and request helpers
|       `-- styles/              Shared styling
|-- trisikol-backend/
|   |-- src/main/java/           Auth, fare, rides, notifications and deployment
|   |-- src/main/resources/      Configuration and Flyway migrations
|   `-- src/test/                Unit, HTTP, database and fixture tests
|-- scripts/                     Launchers, account tooling and verification
|-- deployment/                  Backend entrypoint and environment template
|-- docs/                        Setup, architecture, module guides and QA
|-- Dockerfile                   Production API image definition
|-- docker-compose.yml           Optional persistent local MySQL service
|-- Start-TrisiKol.cmd            Combined Windows preview launcher
`-- README.md
```

The frontend and backend are separate npm and Maven projects. Private `secrets/`, local databases, `artifacts/`, build outputs and dependency directories are excluded from version control.

## Prerequisites

- Node.js and npm. The installed Vite release declares Node `^20.19.0 || >=22.12.0`.
- A JDK compatible with the project and `JAVA_HOME` configured. The Java compilation target is 17; the latest recorded backend checks used JDK 25. Maven is provided through the wrapper.
- Windows PowerShell for the supplied `.ps1` and `.cmd` launchers.
- A running Aiven MySQL service and its CA certificate for the cloud-backed desktop preview.
- Docker Desktop's Linux engine only for disposable MySQL tests or local container workflows.
- A dedicated Gmail sender and app password only when testing real verification/recovery email.

## Local setup

Run the following from the repository root. The recommended preview runs the UI and API on your PC while storing application data in Aiven.

### 1. Install frontend dependencies

```powershell
cd trisikol-web
npm ci
cd ..
```

### 2. Configure the private database connection

Follow [Aiven setup](docs/AIVEN_MYSQL.md) to create the ignored files:

- `secrets/aiven-connection.json`: host, numeric port, database name and username; no password or full connection URI.
- `secrets/aiven-ca.pem`: the service's CA certificate.

Check the configuration without connecting or running migrations:

```powershell
.\scripts\test-aiven-connection.ps1 -CheckSetup
```

The authenticated read-only probe is `.\scripts\test-aiven-connection.ps1`. It prompts privately for the database password and verifies the connection without creating tables or records.

### 3. Prepare role accounts when needed

For a dedicated portfolio database, the explicit owner command creates managed accounts for all three roles:

```powershell
.\scripts\manage-aiven-accounts.ps1 -Action SetupTestUsers
```

This writes to the selected database after confirmation and may apply additive migrations. Generated app passwords are displayed once; reruns preserve existing passwords. It does not create realistic vehicle registration details. Use synthetic vehicle data and assign the driver to a TODA through the admin UI.

Use the [owner account guide](docs/ACCOUNT_RECOVERY.md) for first-admin recovery and forgotten test passwords. There are no shared default production passwords.

### 4. Start the frontend and backend together

```powershell
.\Start-TrisiKol.cmd
```

To include real verification/recovery sending instead:

```powershell
.\Start-TrisiKol.cmd -EnableEmail
```

Enter database and optional Gmail credentials only in the private local prompts. Keep the launcher open. It starts both services and opens [the local application](http://127.0.0.1:5176/login) after readiness checks pass.

With email enabled and configured, new passengers must verify their address before booking. The explicitly disabled-mail demo mode permits signup without email. See the [email guide](docs/EMAIL_VERIFICATION_AND_RECOVERY.md) for existing-account behavior.

| Service | Local address |
| --- | --- |
| Frontend | `http://127.0.0.1:5176` |
| Backend | `http://127.0.0.1:8082/api` |

Normal backend startup can apply pending Flyway migrations to Aiven. Back up before changing a cloud schema; startup does not copy the old H2 database or reset account history. Restart an older preview before testing newly built code.

### 5. Verify readiness and test the roles

In another PowerShell terminal:

```powershell
.\scripts\test-preview-readiness.ps1
```

Add `-RequireEmail` when using the email-enabled launcher. Follow the [manual role-flow checklist](docs/MANUAL_ROLE_QA.md) once the required readiness fields are `True`. Use separate browser profiles or private sessions for passenger, driver and admin; normal tabs share a login.

Readiness confirms responding services and configuration, not a successful login, role workflow or inbox delivery.

For H2 development and alternative local database setup, see [authentication and local setup](docs/AUTHENTICATION.md). These use different profiles/ports from the primary Aiven preview above.

## Configuration

| Setting | Purpose |
| --- | --- |
| `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | Hosted MySQL connection; backend settings only |
| `AIVEN_CA_PEM` or `AIVEN_CA_FILE` | CA input for the hosted backend entrypoint |
| `TRISIKOL_PUBLIC_BASE_URL` | Frontend origin used in verification/recovery links |
| `TRISIKOL_EMAIL_ENABLED`, `TRISIKOL_EMAIL_FROM` | Explicit email activation and sender identity |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` | Backend mail transport |
| `TRISIKOL_DEV_API_TARGET` | Local Vite server's backend proxy destination; set by the preview launcher |

The desktop launcher supplies its connection and certificate settings through the existing private setup. Hosted deployments use the backend host's secret settings; see [the environment template](deployment/backend.env.example) for the complete hosted inputs. Do not put database or SMTP credentials in frontend `VITE_*` values.

## Testing

### Latest recorded verification

| Check | Recorded result |
| --- | --- |
| Backend regression suite and production package | 151 tests passed |
| Disposable MySQL schema and selected HTTP/concurrency suites | 33 tests passed |
| Frontend helper/API tests | 59 tests passed |
| Frontend lint and production build | Passed |
| Deployment configuration tests | 4 tests passed |
| Mocked readiness scenarios | 7 scenarios passed |

These are milestone results, not continuously updated CI badges. The [Spring Boot/MySQL acceptance report](docs/MYSQL_BOOT_ACCEPTANCE.md) records the latest backend environment, failures investigated and remaining checks. Tests with stub routing or captured email do not prove external provider behavior.

### Verification commands

| Directory | Command | Purpose |
| --- | --- | --- |
| `trisikol-backend` | `.\mvnw.cmd test` | Run isolated backend regressions |
| `trisikol-backend` | `.\mvnw.cmd -Pproduction-package package` | Run tests and build `target/trisikol-api.jar` |
| `trisikol-web` | `node --test` | Run frontend helper/API tests |
| `trisikol-web` | `npm run lint` | Check frontend lint rules |
| `trisikol-web` | `npm run build` | Build the frontend into `dist/` |
| Repository root | `.\scripts\test-mysql-contracts.ps1 -IncludeFlows` | Run schema and selected HTTP tests on disposable local MySQL |
| Repository root | `node --test scripts/deployment.test.mjs` | Check deployment configuration contracts |
| Repository root | `node scripts/check-release-secrets.mjs` | Scan release-candidate text files for credential patterns |

The MySQL runner creates a uniquely named loopback-only container, generates ephemeral credentials and removes its synthetic database afterward. It is separate from Aiven and from the persistent Compose database. Do not override its environment with real database credentials. Cloud end-to-end tooling is a separate, explicit operation that writes labelled records; read [the cloud test guide](docs/CLOUD_E2E_AND_MOBILE.md) before running it.

## API overview

Endpoints are grouped under `/api`, with controller-specific request and response contracts.

| Group | Capabilities |
| --- | --- |
| `/api/health` | Read-only database health |
| `/api/auth/*` | Sessions, account/profile/photo settings, password changes and email verification/recovery |
| `/api/terminals*`, `/api/fares/*` | Authenticated terminal catalogue and current fare policies |
| `/api/passenger/*` | Quotes, bookings, trip history, terminal suggestions, receipts and feedback |
| `/api/driver/*` | Queue membership, trip actions, walk-ins, receipts and earnings-related state |
| `/api/admin/*` | TODAs, drivers, pricing, trip oversight, reports and audited account recovery |
| `/api/notifications/*` | Account-private updates and read state |

See the module guides and controller tests for endpoint-specific request and response contracts.

## Security and data integrity

- Server-enforced role permissions and ownership checks; public signup cannot promote an account.
- HttpOnly session cookies, CSRF-protected mutations and credential-revision checks that revoke old sessions after password changes.
- Parameter-bound database queries, input validation and authentication/profile request limits.
- Purpose-bound, expiring, one-use email tokens stored as hashes.
- Admin recovery requires reauthentication and an audit reason; temporary passwords expire and require a user-chosen replacement.
- Durable recovery request keys, unique quote/ride/cash relationships and transaction locking prevent the tested duplicate side effects.
- Fixed-decimal money fields and historical quote snapshots keep cash reports tied to the recorded fare.
- Verified database TLS in the Aiven/production profiles; production configuration rejects unsafe overrides.

The [security review](docs/IDEMPOTENCY_SECURITY_REVIEW.md) and [database blueprint](docs/DATABASE_BLUEPRINT.md) distinguish SQL constraints from application rules and list remaining risks. Passing injection tests or an advisory scan is not proof that every security issue is resolved. Secret-pattern scanning does not inspect all Git history or recognize every possible credential.

## Known limitations

- **Portfolio operating policy:** fares, fees, discounts, service areas and terminal-presence rules need LGU/TODA validation.
- **Cash only:** no electronic payments or fee remittance. Reports show recorded cash and platform amounts due, not bank reconciliation or settled profit. Receipts are not tax invoices.
- **Routing coverage:** OSRM/OpenStreetMap data can miss local access rules or choose unsuitable tricycle routes. Suggestions are not live nearest-driver matching or approved service-area routing.
- **Identity and location:** a verified email does not verify a phone number, passenger identity, driver licence or discount entitlement. Desktop mode simulates terminal presence.
- **Mobile delivery:** physical-phone GPS, installation, background push and native packaging are not fully validated. The offline fallback does not support offline booking.
- **Availability and scale:** sessions, rate limits and mail budgets/queues are process-local. Multiple replicas and reliable background delivery require additional infrastructure.
- **Release acceptance:** the latest Aiven upgrade/restart, real mailbox delivery, owner flow testing and deployed HTTPS/proxy/cookie checks remain separate release gates.

## Deployment

The prepared topology is **Vercel frontend → HTTPS Java API → Aiven MySQL**, with email sent only by the backend. The Java hosting provider has not been selected or provisioned in this repository's verified setup.

The Vercel API destination intentionally starts with an unreachable placeholder. Configure the real backend URL and server-side secrets using the [deployment checklist](docs/DEPLOYMENT.md) before publishing. A hosted application must not depend on this PC or its local preview launcher being open.

## Documentation

| Guide | Purpose |
| --- | --- |
| [Manual role QA](docs/MANUAL_ROLE_QA.md) | Ordered passenger, driver and admin acceptance flow |
| [Preview launcher](docs/START_PREVIEW.md) | Combined startup, credentials and troubleshooting |
| [Aiven setup](docs/AIVEN_MYSQL.md) | Private connection configuration and verified TLS probe |
| [Owner account tooling](docs/ACCOUNT_RECOVERY.md) | Managed role accounts and owner recovery |
| [Email verification/recovery](docs/EMAIL_VERIFICATION_AND_RECOVERY.md) | Sender activation, verification gates and mailbox checks |
| [Admin recovery](docs/ADMIN_ACCOUNT_RECOVERY.md) | Temporary passwords, email replacement and audit behavior |
| [Database blueprint](docs/DATABASE_BLUEPRINT.md) | Entity relationships, constraints and database test plan |
| [MySQL/Boot acceptance](docs/MYSQL_BOOT_ACCEPTANCE.md) | Latest upgrade and real MySQL verification evidence |
| [Testing](docs/TESTING.md) | Module checks and earlier verification records |
| [Security review](docs/IDEMPOTENCY_SECURITY_REVIEW.md) | Retry guarantees, security evidence and remaining risks |
| [Cloud/mobile checks](docs/CLOUD_E2E_AND_MOBILE.md) | Explicit cloud test runner and mobile/loading verification |
| [Deployment](docs/DEPLOYMENT.md) | Hosting, secret configuration and hosted acceptance checks |

Some module guides include historical snapshots. Use the acceptance reports for their recorded verification scope, the current source/tests for behavior, and your own manual results for release approval.
