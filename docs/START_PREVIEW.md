# Double-click local preview

**Current launcher:** The combined preview now uses Neon PostgreSQL. Follow the [Neon Free setup guide](NEON_SETUP.md) for first startup and credentials. The Aiven details below are retained as historical reference.

Double-click `Start-TrisiKol.cmd` in the workspace root. It runs from its own folder regardless of where you opened it, reuses healthy services and opens `http://127.0.0.1:5176/login` in your default browser.

This is the **combined frontend + backend launcher**. You do not need to run `start-aiven-backend.ps1` or `start-aiven-web.ps1` separately. From a stopped state, the launcher starts the frontend in the background, starts the backend in the same visible console, and opens the browser after both are ready. The private database password is still requested for local backend startup; it is not an application login or a prompt visitors should receive.

## Local preview versus public hosting

For optional real Gmail verification/recovery, first stop an email-disabled backend with Ctrl+C, then run `Start-TrisiKol.cmd -EnableEmail` from PowerShell. The same launcher prompts locally for the dedicated Gmail sender, its hidden app password and the Aiven database password. It saves none of them. Default double-click startup keeps sending disabled for a newly started backend. See [email setup and mailbox checks](EMAIL_VERIFICATION_AND_RECOVERY.md). Local inbox links work only on this PC; this is not public email-enabled hosting.

The frontend serves the screens; the backend handles login, permissions, booking, and database access. They can start in either order, but a functioning application needs both available. The launcher waits for both to avoid opening a broken login page.

For a public deployment, both the frontend and backend must be hosted, with the backend's database credentials configured as server-side secrets. Visitors only open the public application URL and use application accounts. You do not start your PC or this launcher for each visitor. Hosting the frontend alone while leaving the backend on localhost is not a complete deployment. A hosted backend must remain available; sleep/cold-start behavior depends on the selected hosting plan.

## Startup details

If the API is stopped, backend build output and the private Aiven **database** password prompt appear **in the same launcher window**. The frontend starts hidden, with diagnostic logs under ignored `artifacts/preview/`. No separate password window is launched. Aiven must be Running. Existing TLS validation, migrations and application startup are reused. No accounts are bootstrapped or passwords reset by the launcher. Use the test-user owner command separately when needed.

If the API was already running and only the frontend needs starting, the launcher hosts the frontend in the foreground instead. A background readiness watcher opens the browser after API/HTML/proxy checks pass; it waits while you build or enter the password rather than applying a blind startup delay. Keep the launcher window open. Ctrl+C stops the foreground service and cleans up only a hidden frontend process tree created by that invocation. An API/frontend already running before launch is never terminated. When both were already running, the launcher only opens the browser and exits.

Prerequisites: Node/npm, frontend dependencies (`npm ci` in `trisikol-web`), the existing JDK/backend setup, ignored `secrets/aiven-connection.json` and `secrets/aiven-ca.pem`. The launcher does not install missing software, store database credentials, expose a LAN/public port or deploy the application online. Its PowerShell execution-policy override applies only to the launched process, not a permanent user/machine policy change.

Unrecognized services occupying 5176/8082 are not stopped or replaced. Frontend startup has a 45-second readiness check; backend startup stays visible, with no arbitrary timeout while you enter credentials. Errors remain in the main window. A running API is recognized by its normal CSRF endpoint; this is a readiness check, not a new verification of database identity or full cloud workflow.

Read-only diagnostics (does not start services/open a browser or request a password):

```powershell
.\scripts\start-preview.ps1 -CheckOnly
```

The launcher now requires database health and the current email endpoint contract, not just a responding login/CSRF endpoint. It refuses to reuse a stale backend; stop the old backend using Ctrl+C and rerun to rebuild. For a detailed read-only result before manual QA, run `scripts/test-preview-readiness.ps1 -RequireEmail`; see [the role-flow checklist](MANUAL_ROLE_QA.md). An email configuration pass still needs an actual inbox test.

To run without automatically opening a browser, use `-NoBrowser`. The preview remains a local responsive web application backed by Aiven, not a public deployment or native mobile package.
