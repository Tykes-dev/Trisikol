# MySQL and Spring Boot upgrade acceptance

## Scope

- Upgrade the existing Boot 4.0.11 parent to a current stable supported line, using its managed dependencies.
- Preserve fare rules, mobile UI, authentication, recovery, trip idempotency and audit history.
- Run all existing backend tests, build the production jar, and refresh the runtime advisory scan.
- Execute V1–V14 schema contracts against a uniquely named disposable local MySQL, never the Aiven database.
- Exercise real MySQL application transactions and repeated/concurrent requests where feasible; keep fixture records separate from real accounts.
- Check that the latest preview can be started for passenger/driver/admin manual testing; distinguish automated readiness from actual user acceptance and public deployment.
- Never stop unrelated servers, print credentials, commit/push, deploy, reset Aiven, or send real verification mail as part of these automated checks.

## Sources and results

Selected Spring Boot 4.2.1 after consulting Context7, the official [release announcement](https://spring.io/blog/2026/12/17/spring-boot-4-2-1-available-now/), and the [4.1](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.1-Release-Notes) and [4.2 migration notes](https://github.com/spring-projects/spring-boot/wiki/Spring-Boot-4.2-Release-Notes).

The parent now manages the upgraded dependency set. The production profile uses `server.request.header.forwarded.strategy=none`, replacing the deprecated configuration name while keeping forwarding untrusted. The Java compilation target remains 17; this run used the installed JDK 25. No fare rules or mobile layouts changed.

| Acceptance check | Result |
| --- | --- |
| Full isolated backend regression and production jar | **151 passed**, zero failures/errors/skips; `mvnw.cmd -Pproduction-package package` succeeded. |
| Real MySQL schema and HTTP suites | **33 passed**, zero failures/errors/skips on MySQL **8.4.13**, with logged **REPEATABLE_READ** isolation. |
| Schema contracts (part of the 33) | Nine tests passed: V1–V14, repeated migrations, constraints, foreign keys, uniqueness and rollback. |
| MySQL account/photo flow | Four tests passed: private normalized photos, invalid/oversized upload rejection, current-password requirement, session revocation and prevention of role/mobile edits. |
| MySQL admin recovery | Twelve tests passed, including concurrent same-key reset, one committed credential revision/audit, pending-email verification, active-trip restrictions and lost-response retry handling. Mail is captured; no real inbox delivery claimed. |
| MySQL login security | Four tests passed, including injection-style credentials, CSRF, private credential fields, oversized passwords and filter-chain rate limits. |
| MySQL trip races | Four tests passed: duplicate bookings/joins/walk-ins, repeated lifecycle/completion, cancellation/start race and stale actors; one cash row and expected event/notification counts. Routing is stubbed. |
| Updated runtime advisory query | **0 matched versions out of 94** through OSV; a point-in-time advisory match, not proof of no vulnerabilities. |
| Deployment/readiness tooling | Four deployment configuration tests and seven mocked readiness scenarios passed. These are not hosted/provider checks. |
| Jar inspection | Contains Spring Boot 4.2.1 and V14; inspected fixture/test classes absent. |
| Actual preview probes | Backend and frontend were **stopped**, so no claim that a live Aiven preview was already ready. |

Local ignored evidence: `artifacts/boot421-final-regression.log`, `mysql-boot421-flows.log`, `boot421-advisories.log` and `security-backend-osv.json`.

## Failures investigated

- The first full upgrade run had one photo HTTP timeout. The unchanged test passed on MySQL and on the fresh full H2 rerun; its timeout/assertions were not relaxed.
- A fresh Docker MySQL initialization exceeded the original short health allowance. The runner now permits a longer first start while still requiring healthy MySQL before Maven runs. Failed containers were removed.
- Combining fixtures in one MySQL database exposed a test assumption that only passenger and driver receive notifications. Production correctly also notifies every admin. The test now checks the exact passenger + driver + admin count, retaining the one-event and one-cash assertions. The first MySQL run passed 32/33; the corrected complete rerun passed 33/33.

## Manual testing handoff

**Code and automated checks are ready for manual role-flow acceptance.** This is not a public deployment approval or a claim that Aiven/SMTP have been retested after the upgrade. No Aiven accounts, migrations, trips or financial records were changed here. Disposable fixtures were removed, not copied into the real database.

1. Keep Aiven Running. If an older preview is open, stop its own backend terminal with Ctrl+C first.
2. From the workspace, run `Start-TrisiKol.cmd -EnableEmail`. Enter the dedicated Gmail sender/app password and Aiven database password privately when prompted. This builds the current backend, starts both services and may apply pending additive migrations to Aiven; back up before a cloud schema change.
3. In another terminal, run `scripts/test-preview-readiness.ps1 -RequireEmail`. Continue when `ReadyForManualRoleTest` and `EmailConfigured` are both `True`.
4. Follow [Manual role QA](MANUAL_ROLE_QA.md) using three separate browser cookie sessions. Verify driver setup/queue → passenger quote/booking → driver acceptance/start/cash completion → passenger rating/reset → receipt/report/export. Then cancellation, walk-in, remote-pickup fee and recovery/email scenarios.

Remaining before public deployment: the owner's manual acceptance, real Aiven upgrade/restart and email delivery checks, rotation of exposed credentials, and deployed HTTPS/proxy/cookie/secret/backup verification. In-memory sessions/rate limits/mail budgets still need shared enforcement if replicas are added. See [Deployment](DEPLOYMENT.md). No commit, push or deployment was performed.
