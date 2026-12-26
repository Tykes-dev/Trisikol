# Portfolio deployment: Vercel frontend + Java API + Aiven

## Status

Prepared, not deployed. No provider subscription, deployment, cloud migration or real email was performed during preparation. Local Windows launchers remain development tools.

Phone/QR -> HTTPS Vercel frontend -> `/api/*` proxy -> HTTPS Java API -> verified TLS -> Aiven. Only the backend talks to Gmail. Browser API calls remain relative to `/api`, preserving first-party cookie sessions and CSRF. Do not point `VITE_API_BASE_URL` at a separate API domain or add permissive CORS as a shortcut.

## Before publishing

- Rotate the Aiven database password previously shared; replace backend secrets, never source. Where supported use a schema-restricted application user rather than broad admin privileges. Startup needs migration permissions.
- Review pending tracked and untracked files. Run `node scripts/check-release-secrets.mjs`, then review `git diff --cached` before committing. Pattern scans do not cover every secret or Git history; ignore rules alone prove nothing.
- Confirm Aiven is Running, take a backup with supported provider tools and inspect pending migrations. Startup applies additive Flyway migrations, not a clean/reset or H2 copy. Rolling back a jar does not undo migrations.
- Confirm real email verification/recovery using your own mailbox. Configuration availability does not prove delivery. Keep real personal/payment data out of the portfolio. Fares remain placeholders, not evidence of LGU/TODA approval.

## Backend hosting

Choose a Docker-capable Java host after checking its **current** free-plan, card, sleep and outbound SMTP rules. No backend host is selected/provisioned here; Vercel stays the frontend host. Do not enable paid services or attach a card unless intended.

Docker context: workspace root. Build:

```powershell
docker build -t trisikol-api .
```

The multi-stage image copies main sources only, excludes desktop configuration from its context, runs non-root and includes no test fixtures, local database or secret files. It skips tests because test sources are excluded: run the regression suite separately first. Never pass passwords as build arguments.

Use [backend.env.example](../deployment/backend.env.example) for setting names; enter real values only in the **backend host's secret settings**. Supply the Aiven CA using a mounted file (`AIVEN_CA_FILE`) or multiline backend secret (`AIVEN_CA_PEM`). The entrypoint creates a private temporary certificate-only PKCS12 truststore without printing credentials or interactive prompts.

The `production` profile binds `0.0.0.0:$PORT`, uses a maximum of three database connections, secure HttpOnly host-only SameSite=Lax cookies, cookie-only session tracking and clean-disabled/non-baselining Flyway. A pre-context guard rejects missing credentials, unsafe JDBC/TLS overrides, insecure cookies, non-HTTPS email origins, local recovery outbox and mixed desktop profiles before migration. Do not override these using ad-hoc `SPRING_*` settings.

Set the host readiness path to `/api/health`. It executes `SELECT 1`, returns only `UP` or generic `DOWN`/503 and exposes no schema/exception details. Protect availability with provider-level request limits. Use HTTPS at the host's edge.

Use one API instance initially: sessions, rate limits and email budgets/queue are process-local. Restarts sign users out and can lose queued mail, while account/trip records remain in MySQL. Shared sessions/limits and durable email delivery are later production work.

Forwarded headers remain disabled until the selected host's proxy trust configuration is known. Do not trust arbitrary client `X-Forwarded-For` or all proxies. Visitors may otherwise share an edge IP for IP limits; configure and test the trusted proxy chain before opening access broadly. Do not weaken rate limiting to hide the problem.

Production requires driver location verification; desktop mode simulated terminal presence. Retest driver queueing on a physical phone near the configured terminal. Do not silently disable location enforcement to make a demo appear verified.

## Vercel setup

After the backend has a public HTTPS URL, run from the workspace root:

```powershell
node scripts/configure-vercel.mjs https://YOUR-BACKEND-HOST
```

This changes only the public API destination in `trisikol-web/vercel.json`; it makes no network request or deployment. Its initial `.example.invalid` destination intentionally cannot reach a backend. Review and commit the updated URL yourself. API rewriting precedes SPA fallback; API errors must not become HTML pages.

Import the GitHub repository into Vercel:

- Root Directory: `trisikol-web`
- Framework: Vite
- Build: `npm run build`
- Output: `dist`
- Leave `VITE_API_BASE_URL` unset (defaults to `/api`) or set exactly `/api`.
- Never put database/Gmail credentials in Vercel frontend variables.

Set backend `TRISIKOL_PUBLIC_BASE_URL` to the stable assigned HTTPS **frontend** origin before sending emails. Do not use localhost or the backend URL. Prefer separate staging backend/database for Vercel previews, rather than accidentally sharing production accounts and email links.

Vercel config sets API/CDN no-store policies, blocks framing, prevents MIME sniffing, suppresses referral leakage and permits geolocation only for this origin. Service-worker caching remains public-offline-page-only, not user/API data. Hosted cookie forwarding still needs verification.

## Hosted staging checks — not yet passed

1. Load/refresh `/login`, `/passenger`, `/driver`, `/admin` and `/account-email`. SPA routes load while unauthorized API calls remain 401/403. Unknown API paths must not return index.html.
2. Check `/api/health` through Vercel returns JSON `UP`, not cached HTML. Inspect cookies: Secure, HttpOnly, SameSite=Lax, no backend Domain. Verify login, refresh, CSRF and logout/session invalidation.
3. Register a disposable passenger using your mailbox. Booking is blocked until verified. Receive/confirm email; test recovery, expiry/reuse rejection and old-session revocation. Never log/share bearer links.
4. Using separate devices/sessions, test booking -> driver acceptance/location -> completion -> cash -> rating/skip -> map reset. Check receipts, pickup/platform fees and admin exports. Confirm no duplicate fees/completion.
5. Restart API and verify persisted Aiven data remains. Test mobile menus, avatar/profile changes, geolocation and notification sounds on a physical phone. Browser audio may require interaction.
6. Test actual proxy rate limits, cold starts, SMTP delivery and routing failures. Public OSRM/map tiles are external dependencies, not a commercial transport SLA.
7. Only then generate a QR for the public frontend URL. Include a portfolio-demo disclaimer and disposable non-admin role accounts; never publish admin/database credentials.

Rollback using the previous compatible image/frontend deployment; keep backups. Never Flyway-clean or delete cloud records to fix deployment. Prior binaries must remain compatible with already-applied migrations.

## Local checks

```powershell
node --test scripts/deployment.test.mjs
node scripts/check-release-secrets.mjs
npm --prefix trisikol-web run lint
npm --prefix trisikol-web run build
node scripts/check-web-performance.mjs
cd trisikol-backend
.\mvnw.cmd -B -Pproduction-package package
```

The separate `target/trisikol-api.jar` avoids overwriting the active desktop jar. These checks do not prove Docker startup, Vercel proxy cookies, email delivery or hosted migrations.

### Verification for this preparation

- Full backend suite: **122 tests passed**, no failures/errors/skips; separate executable production jar packaged successfully. Evidence: ignored `artifacts/deployment-backend-tests.log`.
- Packaged-jar smoke test: production startup with an intentionally missing synthetic password was rejected by the registered environment guard before database initialization. No Aiven connection was attempted. Test API/UI fixtures are absent from the jar.
- Frontend: **55 tests passed**, lint/build and byte budgets passed. Deployment configuration: **4 Node tests passed** (origin validation, rewrite ordering/API exclusion, cache policies and image-source policy).
- Secret-pattern scan: **0 findings** across 299 candidate text files at the time of the check. This is not a Git-history audit or proof that no secret exists.
- Docker is not installed on the current development PC, so the image was **not built/run here**. Hosted cookie/proxy behavior, proxy trust configuration, physical-phone flow, SMTP delivery and public deployment remain unverified.

References: [Vercel rewrites](https://vercel.com/docs/routing/rewrites), [Vite SPA routing](https://vercel.com/docs/frameworks/frontend/vite), [cache control](https://vercel.com/docs/caching/cache-control-headers), [Spring proxy trust](https://docs.spring.io/spring-boot/how-to/deployment/cloud.html).
