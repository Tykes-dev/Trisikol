# TrisiKol

TrisiKol is a mobile-first tricycle booking and TODA terminal management application for the Philippines. It connects passengers, drivers and administrators through road-based fare quotes, terminal queues, cash-trip tracking and reporting.

Built as a full-stack portfolio project, it demonstrates how a ride request moves between roles and becomes a persistent trip, receipt and financial record.

> **Project status:** PostgreSQL compatibility is verified locally. Manual role testing can begin after the Neon Free connection is configured and readiness passes. Public deployment and real email delivery still need verification. Fare rules are configurable portfolio placeholders, not an approved LGU or TODA tariff.

[Features](#current-capabilities) · [Setup](#local-setup) · [Testing](#testing) · [Architecture](#architecture) · [Limitations](#known-limitations) · [Documentation](#documentation)

## Current implementation

| Area | Status |
| --- | --- |
| Passenger, driver and administrator interfaces | Implemented as a responsive web application |
| API and persistent storage | Spring Boot API with PostgreSQL integration and Flyway migrations |
| Database verification | 33 schema and selected HTTP/concurrency tests passed on disposable PostgreSQL 17 |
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
| Database | Neon PostgreSQL for cloud preview and hosting; MySQL and H2 for legacy and local use |
| Migrations | Flyway, currently V1–V14 |
| Email | Spring Mail / optional Gmail SMTP |
| Verification | JUnit/Spring Boot HTTP tests, Node.js test runner, ESLint, disposable PostgreSQL and MySQL |
| Deployment preparation | Docker Java API image and Vercel frontend API proxy |

## Architecture

```mermaid
flowchart LR
    Users[Passenger / Driver / Admin] --> Web[React mobile web UI]
    Web -->|Cookie session + CSRF| API[Spring Boot API /api]
    API --> Services[Application services]
    Services --> Persistence[JPA repositories / JDBC]
    Persistence --> DB[(PostgreSQL)]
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
- A Neon Free project only for the cloud-backed desktop preview.
- Docker Desktop's Linux engine for disposable database tests or local container workflows.
- A dedicated Gmail sender and app password only when testing real verification/recovery email.

## Local setup

### Run the local test app on Windows

Use this path to try the passenger, driver, and admin flows on your PC. It uses a local H2 database and sample routes. You need a JDK 17 or newer, Node.js and npm. Neon, Docker and Gmail are optional for other workflows.

Open the cloned repository in VS Code. In a PowerShell terminal at the repository root, install the frontend dependencies once:

```powershell
cd trisikol-web
npm ci
cd ..
```

Start the test backend in that terminal:

```powershell
.\scripts\start-ui-tests.ps1
```

Once the backend starts on port `8081`, open a second PowerShell terminal at the repository root:

```powershell
.\scripts\start-local-test-web.ps1
```

Keep both terminals open and visit [the local test login](http://127.0.0.1:5175/login).

| Role | Mobile |
| --- | --- |
| Admin | `09170009001` |
| Driver | `09170009003` |
| Passenger | `09170009002` |

On first use, the test backend prompts you to choose a password for the fixture accounts. Use separate browser profiles for the three roles.

1. As **admin**, open the driver roster. Set a synthetic body number, plate, and model, enable the driver, and select **Demo TODA Terminal**.
2. As **driver**, join that terminal's queue.
3. As **passenger**, select the same terminal, pick a destination, review the fare, and book.
4. As **driver**, accept, start, and confirm cash received. Check the passenger's rating prompt and the completed trip receipt.

The database lives in the Git-ignored `trisikol-backend/data/ui-tests/` folder. Test records persist between runs. Press **Ctrl+C** in both terminals to stop them. You can run this preview alongside the Neon preview using their separate ports.

### Develop with your own local accounts

For a persistent local database with your own admin and real routing requests, use the ordinary H2 development profile on port `8080`. The [local authentication guide](docs/AUTHENTICATION.md#run-locally-on-windows) covers starting the backend, bootstrapping an admin, and connecting Vite.

### Run the Neon-backed preview

Follow the [Neon Free setup guide](docs/NEON_SETUP.md) to configure the database, launch both services and create your first admin. The preview opens at `http://127.0.0.1:5176`.

## Configuration

| Setting | Purpose |
| --- | --- |
| `NEON_HOST`, `NEON_DATABASE`, `NEON_ROLE`, `NEON_PASSWORD` | Hosted Neon connection, configured on the backend |
| `TRISIKOL_PUBLIC_BASE_URL` | Frontend origin used in verification/recovery links |
| `TRISIKOL_EMAIL_ENABLED`, `TRISIKOL_EMAIL_FROM` | Explicit email activation and sender identity |
| `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` | Backend mail transport |
| `TRISIKOL_DEV_API_TARGET` | Local Vite server's backend proxy destination; set by the preview launcher |

The desktop launcher supplies its connection and certificate settings through the existing private setup. Hosted deployments use the backend host's secret settings; see [the environment template](deployment/backend.env.example) for the complete hosted inputs. Do not put database or SMTP credentials in frontend `VITE_*` values.

## Testing

[GitHub CI](docs/CI.md) defines two pull request checks for `main`: **Frontend checks** and **Backend checks**. See the guide for what each job runs and how to require both before merging.

### Latest recorded verification

| Check | Recorded result |
| --- | --- |
| Backend regression suite and production package | 150 tests passed |
| Disposable PostgreSQL schema and selected HTTP/concurrency suites | 33 tests passed |
| Frontend helper/API tests | 59 tests passed |
| Frontend lint and production build | Passed |
| Deployment configuration tests | 4 tests passed |
| Mocked readiness scenarios | 8 scenarios passed |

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
| Repository root | `.\scripts\test-postgres-contracts.ps1` | Run schema and selected HTTP tests on disposable local PostgreSQL |
| Repository root | `node --test scripts/deployment.test.mjs` | Check deployment configuration contracts |
| Repository root | `node scripts/check-release-secrets.mjs` | Scan release-candidate text files for credential patterns |

The database runners create loopback-only containers with temporary credentials and remove synthetic records afterward. The older [cloud test runner](docs/CLOUD_E2E_AND_MOBILE.md) targets Aiven MySQL. Use the [manual role checklist](docs/MANUAL_ROLE_QA.md) on Neon.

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
- Verified database TLS in the Neon/production profiles; production configuration rejects unsafe overrides.

The [security review](docs/IDEMPOTENCY_SECURITY_REVIEW.md) and [database blueprint](docs/DATABASE_BLUEPRINT.md) distinguish SQL constraints from application rules and list remaining risks. Passing injection tests or an advisory scan is not proof that every security issue is resolved. Secret-pattern scanning does not inspect all Git history or recognize every possible credential.

## Known limitations

- **Portfolio operating policy:** fares, fees, discounts, service areas and terminal-presence rules need LGU/TODA validation.
- **Cash only:** no electronic payments or fee remittance. Reports show recorded cash and platform amounts due, not bank reconciliation or settled profit. Receipts are not tax invoices.
- **Routing coverage:** OSRM/OpenStreetMap data can miss local access rules or choose unsuitable tricycle routes. Suggestions are not live nearest-driver matching or approved service-area routing.
- **Identity and location:** a verified email does not verify a phone number, passenger identity, driver licence or discount entitlement. Desktop mode simulates terminal presence.
- **GPS tracking is unfinished:** TODAs have saved map pins. TrisiKol can check a driver phone's location at queue entry when enabled. Continuous tricycle tracking, tracker pairing, and live TODA fleet maps are pending. The [GPS integration notes](docs/GPS_TRACKING.md) describe the shared location validation and the work needed to connect hardware later.
- **Mobile delivery:** physical-phone GPS, installation, background push and native packaging are not fully validated. The offline fallback does not support offline booking.
- **Availability and scale:** sessions, rate limits and mail budgets/queues are process-local. Multiple replicas and reliable background delivery require additional infrastructure.
- **Release acceptance:** Neon startup and restart, real mailbox delivery, owner flow testing and deployed HTTPS/proxy/cookie checks remain separate release gates.

## Deployment

The prepared topology is **Vercel frontend → HTTPS Java API → Neon PostgreSQL**, with email sent only by the backend. The Java hosting provider has not been selected or provisioned in this repository's verified setup.

The Vercel API destination intentionally starts with an unreachable placeholder. Configure the real backend URL and server-side secrets using the [deployment checklist](docs/DEPLOYMENT.md) before publishing. A hosted application must not depend on this PC or its local preview launcher being open.

## Documentation

| Guide | Purpose |
| --- | --- |
| [Manual role QA](docs/MANUAL_ROLE_QA.md) | Ordered passenger, driver and admin acceptance flow |
| [Preview launcher](docs/START_PREVIEW.md) | Combined startup, credentials and troubleshooting |
| [Neon setup](docs/NEON_SETUP.md) | Free plan, private connection, recovery and preview setup |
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
