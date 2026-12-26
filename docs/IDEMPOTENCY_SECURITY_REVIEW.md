# Idempotency and security review

Follow-up: [Spring Boot/MySQL acceptance](MYSQL_BOOT_ACCEPTANCE.md) records the completed 4.2.1 upgrade, 151-test regression, 33 passing MySQL checks and manual testing handoff. Historical 4.0.11 results below describe the initial review; the follow-up supersedes its pending local MySQL/upgrade items.

## Acceptance checklist for this run

- Preserve the existing demo/mobile UI, quote/fee snapshots and role workflow.
- Duplicate/concurrent bookings produce one ride per owned quote; walk-ins consume one queue entry.
- Duplicate/concurrent completion produces one cash ledger row, one completion event and no duplicate notifications or earnings.
- Repeated admin recovery requests cannot rotate credentials or dispatch replacement email twice for the same request key; generated passwords must not be stored/replayed as plaintext.
- Invalid/unauthorized/CSRF-free requests, stale sessions, cross-account access and conflicting rating retries remain blocked.
- Test failure/retry paths and concurrent state transitions using isolated H2/stub routing, not Aiven, real Gmail or personal GPS.
- Run backend/frontend regression, build/lint, secret-pattern checks and dependency-advisory queries. Distinguish code findings, advisory matches and actually exercised behavior.
- Do not deploy, push, alter real accounts or claim live MySQL/hosted/phone verification from local tests.

## Changes made

The previous work was administrator-assisted account recovery, verified email/recovery and deployment preparation. This review retains that work and the mobile UI.

- Added V14's unique `(actor_id, request_key)` recovery index, UUID request header validation and locking lookup. The frontend retains one key per recovery dialog, including manual retries.
- Recovery obtains the dispatch mutex and reloads/reauthenticates the admin under a row lock. Successful audit and password/email changes share the transaction.
- Repeated committed recovery requests return **409 without a second side effect**. The original temporary password is never stored or replayed as plaintext. If its original response was lost, review history and deliberately open a new recovery request; the old key cannot retrieve the password.
- Driver leave/transition recheck credential revision inside the dispatch lock, covering an old request already in flight during a password reset.
- Updated compatible frontend dependency resolutions and Spring Boot 4.0.6 to 4.0.11. Replaced the unversioned external icon stylesheet with exact local `@tabler/icons-webfont` 3.62.0. No forced npm major upgrade or individual Spring dependency override was used.
- Added the [database blueprint and verification matrix](DATABASE_BLUEPRINT.md), nine schema contracts, concurrent trip/recovery regressions and a disposable loopback MySQL runner.

## Retry and concurrency contract

| Operation | Protection | Observed result |
| --- | --- | --- |
| App booking | Owned quote ID, dispatch lock, unique ride quote | Concurrent/repeated same quote returns one ride, including retry after quote expiry once booked. |
| Queue join / walk-in | Driver membership, quote, dispatch lock | No duplicate membership; concurrent walk-in creates one ride and consumes one queue entry. |
| Accept / start / complete | Lifecycle under dispatch lock | Same-state retry returns current state; one event/recipient notification set and one cash row. |
| Cancel vs start | Serialized state validation | One wins; conflicting action returns 409, cancelled trip cannot be resurrected. |
| Admin password / email recovery | Actor and UUID key, transaction and unique index | Same key rejected after commit, including changed target/payload; no additional rotation/email token/audit action. |
| Rating or skip | Ride primary key and payload comparison | One response; conflicting retries remain rejected by existing feedback tests. |

This is at-most-once committed mutation protection, not a generic response-cache system. A newly generated key represents a new admin action. Notification/email network delivery is not guaranteed exactly once.

## Evidence from this run

| Check | Result |
| --- | --- |
| Full backend `mvnw.cmd package` | **151 passed**, zero failures/errors/skips; packaged jar built. |
| Explicit repeated migration assertion, rerun after full suite | **9 database contracts passed** on isolated H2. |
| Frontend `node --test` | **59 passed**, zero failures/skips. |
| ESLint / frontend production build | Passed. Vite needed execution outside the filesystem sandbox after an EPERM module-resolution rejection. |
| Deployment configuration tests | **4 passed**; not hosted verification. |
| npm advisory query | **0 reported**, previously 16 affected package entries; compatible lockfile updates without `--force`. |
| OSV runtime Maven query | Initially **0/96** after 4.0.11; follow-up **0/94** after 4.2.1. Previously 19 matched versions. Only package coordinates/versions sent. |
| Release-candidate pattern scan | **320 text files, zero findings**; ignored files and Git history not scanned. |
| PowerShell parsing / diff whitespace | Passed; Git emitted line-ending normalization warnings. |
| Login performance budget | 249,449 bytes JS, 15,888-byte logo; passed, not real-phone timing. |
| Packaged jar | Contains V14; inspected database/trip test classes absent. |
| Real MySQL | Follow-up **33 passed** on disposable MySQL 8.4.13; container removed. See acceptance report for initial failures investigated. |

Ignored local evidence: `artifacts/idempotency-security-regression.log`, `database-contract-tests.log`, `security-npm-audit-clean.json` and `security-backend-osv.json`. Backend tests include SQL-looking login strings, intact fixture accounts/roles, CSRF, authorization, oversized input, credential revocation, rate limits and account-private resources. Prepared query parameters treat the tested SQL payloads as values. This is not an exhaustive audit or proof of immunity to every attack.

Flyway warns that the installed H2 version is newer than its verified compatibility range; migrations and contracts passed, but the warning reinforces the need for the separate MySQL check.

## Activation and remaining release work

1. Review/restart the updated backend through the normal launcher to apply additive V14 to the intended database; no cloud migration ran here. Reload the matching frontend so recovery sends its request key. Back up before cloud migration and retain existing history.
2. Disposable MySQL schema/HTTP/concurrency checks are now complete through `scripts/test-mysql-contracts.ps1 -IncludeFlows`; Aiven upgrade/restart and hosted checks remain separate. Existing cloud successes predate these changes.
3. Supported-line upgrade completed to **Spring Boot 4.2.1** with a passing full regression and production build. Keep monitoring releases/advisories; a clean query alone is insufficient maintenance.
4. Rotate previously exposed credentials privately; verify deployed HTTPS, trusted proxy configuration, cookies, recovery URLs, SMTP delivery, least-privilege database access, backups and restore. No hosting or real email checks ran here.
5. Sessions, rate limits and mail budgets have process/single-instance limits. Verify shared enforcement before adding replicas. Cash arithmetic and some ownership/state rules still rely on application validation rather than comprehensive SQL CHECK constraints.

No real account, trip or financial record was changed. No commit, push or deployment was performed. Local automated checks passed; public deployment still has pending checks above. Advisory results are point-in-time version matches, not exploitability analysis or a guarantee of safety.
