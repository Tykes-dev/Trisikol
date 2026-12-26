# Pre-launch security checks

## 2026-10-19: authentication and profile abuse controls

Login, registration and password-recovery requests retain their shared **30 attempts per peer IP per 15 minutes** allowance. Authenticated avatar uploads and password changes now use separate **30 attempts per account and 30 per peer IP per 15 minutes** allowances, shared between those two profile endpoints. Profile activity no longer consumes the sign-in allowance. Both successful and unsuccessful requests that reach these filters count; CSRF/authorization rejections earlier in the chain may stop first. A limit rejection returns HTTP 429 with a conservative 900-second Retry-After.

The profile limiter runs after authorization, when the session principal is available. Anonymous requests cannot use an arbitrary claimed account name to fill another user's profile bucket. Account checks also prevent one signed-in account escaping its profile limit by changing peer addresses. The filters do not read X-Forwarded-For. Deployment must separately configure trusted proxy handling; shared NAT/proxy users can still share the peer-IP allowance.

The bounded maps hold at most 10,000 keys each, expire their fixed windows and serialize updates to prevent parallel overuse. Monotonic elapsed time is used rather than wall-clock changes. Limits reset with the process and are not shared across replicas. A shared gateway/limiter and production monitoring remain deployment work; these changes are not a complete denial-of-service defense.

## Verification scope

New isolated tests exercise SQL-injection-style mobile/password strings (`OR`, SQL comments and DROP TABLE text), verify failed sign-ins remain anonymous, and confirm the fixture user table and account role stay intact. The repository uses derived/parameter-bound queries, not string-concatenated credential SQL. Test HTTP clients now URL-encode both credential fields so attacks reach the server as literal parameter values.

Tests also cover oversized ASCII/UTF-8 login passwords returning 401 rather than server errors, CSRF-protected login, account JSON omitting password hashes/credential versions, passenger rejection from admin driver creation, forged forwarding headers, profile/login quota separation, profile account/IP limits, exact window expiry and concurrent requests. A real HTTP-chain test makes 31 invalid authenticated uploads: the first 30 fail validation, the 31st is rate-limited, and a fresh login still succeeds.

These are isolated H2 regression checks, not attacks against Aiven or a hosted service, and not proof of immunity to every injection or authorization flaw. Existing tests separately cover account-private photos/receipts, invalid uploads, password-change session revocation, role boundaries and fare ownership.

Verification: the full backend suite passed **96 tests, zero failures/errors/skips**, including six rate-limit tests and four new HTTP security regressions. Evidence is the ignored `artifacts/security-hardening-regression.log`. `git diff --check` also passed. No frontend UI was changed, and no cloud security run was performed for this module.

## Activation and remaining work

Restart the backend to activate filter changes; no database migration/reset is needed for this module. Re-run the cloud workflow after restart when desired; previous cloud test progress predates this change. The latest reviewed Aiven evidence (`bab2cec2174e.json`) records `BEFORE_RESTART_PASSED`, not the final restart-verified success. Complete the existing test window's restart checkpoint before claiming full cloud persistence verification. Do not publish known exposed database credentials: rotate them privately and update backend secret configuration, never frontend values or Git-tracked files.

Still required before public deployment: deployed HTTPS/proxy/session-cookie verification, secret rotation, provider-aware resource and abuse limits, public recovery delivery, verified email ownership and recovery links, broader security review/dependency scanning and monitoring. Email verification/recovery and loyalty rewards have not been implemented by this module.

Email setup constraint confirmed by the owner: no owned domain and no payment-card requirement. Do not assume that a provider's free allowance permits unrestricted delivery from an unverified sender; confirm sender/domain requirements before connecting real email delivery.
