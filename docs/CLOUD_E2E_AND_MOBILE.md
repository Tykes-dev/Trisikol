# Cloud workflow, mobile booking and loading checks

## Pickup fees and feedback validation (2026-10-19)

The workflow runner now requires pickup-fee-capable backend code before creating test records. It creates deterministic fare revisions **only for its newly created synthetic TODA** (PHP 40 base for 1 km, PHP 10 per additional started km, PHP 1 app fee per started km, PHP 1 pickup fee per started 500 m after 100 m free). After quoting, it revises that fixture's app/pickup rates to PHP 2 and verifies that the issued quote, completed receipt and saved accounting retain the original prices. Existing operator policies are untouched.

It checks separate app/pickup fee totals, unchanged driver matrix-fare earnings, zero walk-in fees, rating prompts and 1–5-star validation, driver-role rejection, conflicting rating rejection, cancelled-trip rating rejection, idempotent rating retries, and persistence across an actual backend restart. Evidence JSON has `schemaVersion: 2`, fee components, record IDs and a `remotePickupTested` flag; no passwords, session cookies or mobile numbers are saved.

The isolated runner automatically exercises a **nonzero remote-pickup fee** using stub routing. Cloud mode keeps the original approved forward demo route and terminal pickup by default. `test-cloud-e2e.ps1 -RemotePickup` explicitly opts into both directions between the same two synthetic pins (app pickup at `15.22,120.56`, destination at `15.21608,120.549433`, terminal-to-pickup in the opposite direction). Review/approve those external routing requests before using that switch. A default cloud pass does not prove remote-pickup routing.

For cloud testing, restart the latest backend privately with `scripts/start-aiven-backend.ps1`, then run `scripts/test-cloud-e2e.ps1` in another PowerShell window. The test prompts for the **test administrator's application password**, not the Aiven database password. Keep that window open for its explicit backend-restart checkpoint. A database password is not sufficient to authenticate the role workflow, and the runner never resets account credentials.

Verified on 2026-10-19: 85 backend tests passed; 14 focused frontend receipt/report/feedback tests passed; PowerShell syntax checks and `git diff --check` passed. The updated isolated workflow passed with nonzero pickup fees, a post-quote policy revision and an actual restart. Local evidence: ignored `artifacts/cloud-e2e/335841896427.json` (`ISOLATED_H2`, `schemaVersion: 2`, `remotePickupTested: true`, `restartVerified: true`). No Aiven records were changed during this verification.

This is validation tooling, not public deployment or email verification/recovery. An isolated `ISOLATED_H2` success is not an `AIVEN_MYSQL` success. The cloud run still awaits the owner's private application login and explicit backend restart. Older dated milestones below are historical.

## Verified versus pending (2026-10-18)

- Backend: 71 passing isolated tests from the preceding backend run. Frontend: 44 passing tests, lint and production build after the reliability improvements.
- The PowerShell workflow runner passed again against a **separate file-backed H2 fixture**, including a real process restart and persisted receipts/ledger/reports. Latest evidence: ignored `artifacts/cloud-e2e/be967eb31cce.json` (earlier run: `33bae9dd2df1.json`).
- This fixture uses deterministic routing, not OSRM. It is **not full Aiven end-to-end evidence**. Earlier Aiven connection/startup/passenger login checks passed; the full multi-role cloud/restart run awaits owner account setup and private input.
- Browser checks: 390×844 booking screen; 320×568 picker search/empty state and map-selection cancellation; saved-TODA pickup selection/landmark confirmation; 768×1024 booking screen. Measured document width equals viewport width at 320/768, with no horizontal overflow.
- Additional isolated browser checks: at 390×844, Regular review ₱52; Student change invalidated the old quote, then reviewed/confirmed ₱42. Saved cancellation/history retained that fare. A second ₱52 trip verified the new in-app cancellation screen at the default desktop viewport: Keep my trip preserved it; Yes, cancel trip cancelled it. Stub routing was used; no cloud records were created.
- Physical GPS, actual device offline/reconnection interaction, failed-chunk recovery and native packaging remain manual checks. Offline/visibility and cancellation behavior of the request layer are covered by deterministic tests, not claimed as physical-device evidence.

## Actual Aiven test

From the workspace root in PowerShell:

1. Create managed role accounts:

   ```powershell
   .\scripts\manage-aiven-accounts.ps1 -Action SetupTestUsers
   ```

   Type `CREATE TEST USERS`, enter the Aiven **database** password privately, and save the printed role passwords securely. Test admin mobile: `09990000011`. Reruns do not reset passwords; if lost, follow `ACCOUNT_RECOVERY.md` rather than repeating bootstrap.

2. In the **backend** terminal, Ctrl+C the old backend and restart current code:

   ```powershell
   .\scripts\start-aiven-backend.ps1
   ```

   No `-BootstrapAdmin`. Enter the database password privately and wait for port 8082 startup. This rebuilds and applies migrations, including V8; no local H2 data is copied.

3. In a **second** terminal:

   ```powershell
   .\scripts\test-cloud-e2e.ps1
   ```

   Type `RUN CLOUD TEST`, then enter the test admin's **application** password—not the DB password. When instructed, restart the backend in its own terminal, wait until ready, then enter `RESTARTED` in the test terminal. Keep the test terminal open: per-run fixture passwords live only in memory.

The runner creates one labelled TODA, new driver/passenger accounts, two completed cash trips and one cancelled booking. It leaves those synthetic records; no automatic deletion, changes to existing users/driver profiles or changes to existing fare policies. It uses only the approved demo route `15.21608,120.549433` → `15.22,120.56`, with no device GPS or SMS. Desktop presence enforcement must be disabled; it refuses to fabricate physical presence.

Checks cover CSRF, roles, vehicle setup, FIFO dispatch, fare quotes, app lifecycle, repeated-booking/completion idempotency, fee-free walk-in, cancellation, receipts, ledger, reports and saved notifications. Restart checks require old-session rejection, new role logins and persisted results. Authenticated `/api/auth/runtime` returns only an opaque boot ID, engine and Aiven-host flag, not connection details. TLS is separately verified by the launcher.

Ignored `artifacts/cloud-e2e/*.json` contains checks, synthetic record IDs and totals, never passwords/cookies. Only `PASSED` + `AIVEN_MYSQL` + `restartVerified: true` proves the complete cloud run. Interrupted runs cannot resume because credentials are not saved; rerunning adds another fixture. Avoid repeated runs against the 100-terminal portfolio limit.

### Isolated runner test

After backend test compilation and generation of `target/account-tools.classpath` by the account launcher, set `JAVA_HOME` to a JDK and run:

```powershell
.\scripts\test-cloud-runner-fixture.ps1
```

It refuses an occupied port 8081, uses a fresh file DB under `artifacts/cloud-e2e/`, and gracefully restarts/stops only its owned process. Test-classpath seeds and routing stubs are excluded from the production jar. Normal local/cloud databases are untouched; fixture credentials are never real app defaults.

## Mobile booking

Leaflet, road-distance pricing and the original map/bottom-sheet design remain. Readable pickup/destination labels, searchable saved TODAs, explicit map-pin mode, optional user-triggered GPS and a fare review before final cash confirmation are added. Search is the existing TODA catalogue, **not general address geocoding**. Typing a landmark does not move or verify a pin. GPS drafts require confirmation; GPS is not live tracking.

Pickup selection does not silently change the operating TODA. Review requires the current quote; stale/expired quotes, offline status, failed trip polling and in-flight submissions block confirmation. Network transitions close old reviews. Submission failures refresh trips to check uncertain saved bookings. No offline booking or payment gateway is added.

Pending manual checks:

1. Category invalidation/review/confirmation passed in the isolated browser. Repeat with TODA and pin changes on a physical phone.
2. Compare confirmed passenger/driver/admin labels, fare and receipt during the pending full cloud run.
3. Disconnect/reconnect during review/submission; check saved trips before retrying, expiry and server errors.
4. On a physical phone, check permission denial, poor GPS accuracy, touch/keyboard scrolling and dialog focus. Do not send personal GPS pins externally without consent.

## Loading checks

Role pages are lazy-loaded; login no longer eagerly loads map/driver/admin bundles. The original PNG remains; displayed logos use a 512px WebP generated by `scripts/optimize-web-assets.py`.

Production login plus static JS dependencies: **249,492 bytes** after adding recoverable error handling, versus the earlier ~615,000-byte monolith. Logo: **15,888 bytes**, versus **2,895,777 bytes**. These are asset-size measurements, not physical-phone speed timings.

## Reliability follow-up

- Shared GET polling pauses while offline/hidden, aborts pending reads, refreshes immediately on return and backs off failed reads (8/16/30-second delays, maximum 30 seconds). Existing data stays visible but is marked stale until refreshed. Passenger confirmation, driver actions and admin write entry points wait for fresh state.
- Unmounted/changing fare requests cancel their fetch/CSRF work. The API supports caller cancellation and a 15-second total timeout, without requiring newer `AbortSignal.any/timeout` methods. Aborting a fetch does **not** undo server work; failed mutations are never automatically replayed.
- Passenger and driver mutations use a synchronous lock as well as disabled buttons, blocking rapid duplicate events before React rerenders. Uncertain submissions refresh saved state; server idempotency remains essential.
- Selecting a saved place invalidates pending GPS callbacks. Old callbacks cannot replace a newer selection or update an unmounted picker. Unknown/poor accuracy produces a warning; this is not GPS authenticity verification.
- Passenger cancellation now uses the app's focus-managed overlay, not a native browser confirmation. Keep my trip and server-confirmed cancellation were checked in-browser.
- An error boundary offers a readable reload screen for render/lazy-loading failures. Reload does not resubmit a booking; check saved trips before retrying. This fallback compiles but failed-chunk behavior has not yet been exercised on a real device.

Regression tests cover polling cancellation/backoff/disposal, stale GPS results, immediate duplicate locking, CSRF/form encoding, offline mutation rejection, cancellation between CSRF and POST, session expiry and timeout handling. Test artifacts/screenshots remain ignored under `artifacts/`.

```powershell
cd trisikol-web
npm run lint
npm run build
$specs = @(Get-ChildItem src -Recurse -Filter *.test.js | ForEach-Object FullName)
node --test @specs
node ..\scripts\check-web-performance.mjs
```

The budget rejects login JS over 350 KB, logos over 100 KB and eager login dependencies on role/map chunks. Real speed timing still needs deployment/phone testing. These changes do not publicly deploy the application.
