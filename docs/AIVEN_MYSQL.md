# Aiven MySQL setup and desktop application testing

The Aiven MySQL free tier was retired. TrisiKol now uses [Neon Free for the combined preview](NEON_SETUP.md). This guide describes the legacy Aiven tools.

The first stage checks credentials and verified TLS before running any application
migrations. It does not start Spring Boot, modify the existing H2 database, copy
accounts, write cash records, or publish a deployment. Hosting and migration
verification remain separate steps. The user reported a successful authenticated
probe on 2026-10-16; full MySQL application verification is still pending.

## Private local files

Download the CA certificate from the Aiven service's Overview page and save it
as `secrets/aiven-ca.pem`. Create `secrets/aiven-connection.json` with exactly:

```json
{
  "host": "COPY_HOST_ONLY",
  "port": 0,
  "database": "trisikol",
  "username": "COPY_USERNAME_ONLY"
}
```

Replace the host, port and username with the database connection details. The
port must be a number from 1 to 65535, not zero. Use the separate `trisikol`
database created in Aiven, not `defaultdb`. Do not add a password or full URL.
The repository's existing `secrets/` rule excludes these new files from Git.

## Check and connect

From the workspace root in your own PowerShell terminal:

```powershell
.\scripts\test-aiven-connection.ps1 -CheckSetup
```

This checks the configuration, CA validity and project MySQL driver without
requesting a password or connecting to the cloud. Java 17+ is required; the
wrapper also checks the VS Code Java extension's bundled JDK. Maven resolves the
backend runtime dependencies; the first run may need network access. Generated
classpath and temporary truststore files are under ignored `artifacts/`.

Then run:

```powershell
.\scripts\test-aiven-connection.ps1
```

Enter the Aiven **database** user's password at the hidden prompt, not your Aiven
website account password. It is not saved in JSON, command arguments or logs.
It is passed to the short-lived Java process through its environment, then the
wrapper restores the previous environment. As with normal process credentials,
protect your Windows account and do not share environment dumps/transcripts.

Expected success:

```text
TLS certificate and hostname verification: PASS
Read-only MySQL connection: PASS
Tables currently visible in trisikol: 0
No tables, accounts or trip records were created or changed. Migrations were NOT run.
```

The count can differ if the database already has tables; review that before any
migration. This is a metadata probe, not proof the full application works on
MySQL. It only queries TLS status, the selected database and a schema table count.

The probe forces Connector/J `sslMode=VERIFY_IDENTITY`, trusts the supplied CA,
disables fallback to the system truststore and bounds connection/query timeouts.
A temporary PKCS12 truststore holds only public CA certificates and is removed
after the attempt. Do not fix TLS errors by disabling certificate verification.
Wrong passwords, missing databases and TLS errors return safe messages rather
than raw exceptions/connection strings.

## Local helper tests

The helper now includes 33 local safety checks; PowerShell syntax
validation passes, and the user's private JSON, downloaded CA validity and
project MySQL driver pass `-CheckSetup -Offline`. Git ignores the private files
and generated artifacts. The user confirmed the authenticated probe passed.
Cloud migrations and deployment have not been verified by these local checks.

```powershell
.\scripts\test-aiven-connection.ps1 -SelfTest
```

This exercises hostname/port/database/username validation, TLS properties and
safe error classification without credentials or cloud access. `-Offline` can
be added to other modes once the Maven runtime dependencies are cached.

## Start the actual application against Aiven

This is a separate, explicitly writable stage. It does **not** move any existing
H2 accounts or trips. Use only synthetic accounts in the dedicated `trisikol`
database. Never run these desktop scripts as your public deployment setup.

In terminal 1, from the workspace root:

```powershell
.\scripts\start-aiven-backend.ps1 -BootstrapAdmin
```

The launcher:

1. Builds the backend jar (tests are not rerun on every launch).
2. Validates the existing private JSON, CA and MySQL driver.
3. Asks for a synthetic first-admin mobile, a new **application** password, and
   your Aiven **database** password. Both password prompts are hidden. Keep these
   two passwords distinct. Bootstrap only creates an admin when none exists;
   it does not reset existing passwords or create additional admins.
4. Rechecks the cloud connection with verified TLS using read-only queries.
   A nonempty database without Flyway history is rejected. Stop on migration or
   checksum errors: do not clean, baseline, repair or delete tables to bypass them.
5. Launches the packaged app with `aiven-desktop`, loopback address `127.0.0.1`
   and port `8082`. Flyway applies the eight existing migrations on an empty schema;
   later runs validate history and apply only pending migrations. Seeded terminal
   and fare values are still demo placeholders.

The app uses the same verified-TLS options as the probe through Hikari, with a
maximum of three pool connections and one minimum idle connection. The probe
connection is closed before application startup. The temporary truststore holds
only the public CA; its random password and the DB/app secrets are passed through
process memory/environment, not files or command arguments. The launcher stops
its child process and attempts store cleanup on shutdown; an abrupt kill may
leave an ignored public-CA store under `artifacts/`.

Expected startup with the current source: Flyway reports migrations through **v8**,
Hibernate schema validation succeeds, and Tomcat starts on **8082**. Review the
whole startup: a Tomcat message alone is not proof that the admin bootstrap
completed. If startup fails, leave the schema in place and diagnose the error;
there is no automatic cleanup/repair. Do not publish raw database logs without
checking them for private details.

In terminal 2:

```powershell
.\scripts\start-aiven-web.ps1
```

Open **http://127.0.0.1:5176/login** in a private browser window. This preview
explicitly proxies to port 8082, not the old local database API on 8080. Install
frontend dependencies with `npm ci` in `trisikol-web` first if needed. These are
desktop-only HTTP settings: cookies remain HttpOnly/SameSite, but Secure is false
for loopback HTTP. Password recovery delivery is disabled; no local recovery
outbox is enabled. Presence checks are skipped for desktop demonstration.
None of those desktop exceptions should be used for public hosting.

## Test accounts and restart persistence

In terminal 3:

```powershell
.\scripts\test-aiven-app.ps1
```

Choose and remember a new synthetic passenger **app** password at the hidden
prompt. This helper creates one synthetic passenger, verifies missing-CSRF
rejection, signs in, saves a unique profile name, reads the seeded fare policy,
checks that passenger sessions cannot access driver/admin resources, and signs
out. It does not call OSRM, create trips or copy local data. It prints the
synthetic mobile. A private ignored marker stores only its id, mobile and expected
profile name, not its password or cookies. The synthetic account remains saved.

Stop terminal 1 with Ctrl+C. Restart without first-admin bootstrap:

```powershell
.\scripts\start-aiven-backend.ps1
```

When the backend is ready, in terminal 3:

```powershell
.\scripts\test-aiven-app.ps1 -AfterRestart
```

Enter the **same passenger app password**. Expected: login succeeds and the saved
account id/name/mobile match. This is persistence evidence only if the backend
was genuinely restarted. Sessions themselves are in-memory and require a new
login after restart. For a separate new test account, use `-CheckName second`
in both runs rather than overwriting an earlier check marker.

Then perform the actual role-to-role checks in the preview:

| Check | Expected |
| --- | --- |
| Admin login with the bootstrap app credentials | Admin dashboard opens; the DB password is not an app login |
| Admin creates a synthetic driver and assigns a vehicle/TODA | Driver can sign in in a separate browser session |
| Passenger signup/sign-in and profile edit | New cloud account and name persist after restart |
| Driver queues; passenger books approved demo pins; driver accepts/starts/completes | Shared trip transitions appear for both roles; routing sends those demo pins to OSRM |
| Passenger receipt, driver earnings, admin reports | All refer to the same completed trip; app fee is separated from driver net |
| Restart, sign back in and inspect trip/history/reports | Saved trip and cash records remain; restart does not duplicate the ledger |

Use only demo map pins and synthetic records. The automated passenger helper
does not verify the cloud driver/trip/report flow; that remains a separate manual
test. Do not reuse old local credentials unless you deliberately create matching
new cloud accounts.

## Verification boundaries (2026-10-16)

- 70 backend tests passed (including Aiven profile and owner recovery/test-user tests).
- 33 standalone Java helper safety checks passed; all PowerShell scripts parsed.
- Backend packaging passed. The profile test confirms that the exact Connector/J
  TLS property names, CA placeholders and pool settings bind through Hikari.
- Both passenger smoke phases passed against a **separate H2 fixture database**
  on port 8081, including an actual process stop/restart. This validates the test
  procedure, not MySQL migrations or Aiven persistence. The fixture server was
  stopped afterward. Its synthetic data remain only under ignored `artifacts/`.
- User-reported: Aiven read-only authenticated probe passed. Pending: first
  cloud app startup, MySQL schema validation, cloud bootstrap/login/restart and
  role-to-role trips/reports. No public deployment, OTP or paid plan was created.

Update on 2026-10-18: live terminal output confirmed verified TLS, MySQL 8.4,
successful schema validation through V7 and the API running on 8082. A synthetic
passenger signup/login and role boundary check also passed through the 5176 proxy.
The original notes above predate that evidence. Full cloud trip/restart testing
and the new V8 owner operations remain pending. For lost admin credentials and
managed three-role accounts, see [ACCOUNT_RECOVERY.md](ACCOUNT_RECOVERY.md).

## Still required before hosting

- MySQL migration/schema validation and real role/trip tests using synthetic
  records, with explicit separation from existing local data.
- An appropriate database user/privilege plan; never ship credentials in frontend
  `VITE_*` variables, source code or GitHub.
- Container/deployment configuration, persistent session strategy, HTTPS and
  cookie/proxy verification, rate-limit behavior, secrets and cost checks.
- An isolated or restricted public demo; do not expose unrestricted real admin
  credentials or personal trip data. Real OTP delivery is not part of this stage.

References: [Aiven TLS certificates](https://aiven.io/docs/platform/concepts/tls-ssl-certificates)
and [Connector/J TLS properties](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-security.html).
