# Neon Free setup and manual testing

Choose the Free plan in [Neon Console](https://console.neon.tech/) and create a new project for TrisiKol. The [Free plan](https://neon.com/pricing) has no card requirement or trial expiry. Its compute and transfer quotas can pause access until the next billing period.

In **Connect**, turn off connection pooling. Keep the direct hostname, database name, role and database password available privately. Use an empty database for the first setup. TrisiKol stores its own accounts and does not need Neon Auth.

If you linked the project with the Neon CLI, the launcher reads the direct connection from `DATABASE_URL_UNPOOLED` in the ignored root `.env.local` or `.env` file. Without a linked file, the launcher prompts for connection details. Keep these files private.

Stop any older TrisiKol preview first. In PowerShell, from the repository root:

```powershell
cd trisikol-web
npm ci
cd ..
.\Start-TrisiKol.cmd -BootstrapAdmin
```

Enter the Neon details at the prompts and choose a first administrator's mobile and app password for the new database. The launcher starts the API and frontend, applies PostgreSQL migrations, and opens http://127.0.0.1:5176/login. The password prompt is hidden. Later, run the same launcher without `-BootstrapAdmin`. Add `-EnableEmail` when you are ready to test Gmail delivery using your dedicated sender.

Check readiness in a second PowerShell window:

```powershell
.\scripts\test-preview-readiness.ps1
```

After it reports `ReadyForManualRoleTest = True`, sign in as admin, create a synthetic driver and register a synthetic passenger. Configure the driver's vehicle and assign a TODA. Use separate browser sessions to run the [trip checklist](MANUAL_ROLE_QA.md). Add `-RequireEmail` to the readiness command when testing verification and recovery.

## Recovery and verification

The new database receives the application schema and demo seeds. It has no old cloud records unless an independently recovered export is imported. Existing local H2 files contain local data and are separate from Aiven. The [Aiven retirement guide](https://aiven.io/docs/products/mysql/howto/mysql-free-tier-migration-options) says exporting a powered-off service requires a paid upgrade while it still exists. A pre-existing export can be evaluated for a separate import, including row counts, references and identity sequence resets, before writing to Neon.

The PostgreSQL migrations live in `db/postgresql`. Historical MySQL and H2 migrations retain their original checksums. The desktop and deployment profiles verify the server certificate and hostname through the JVM trust store. Use `scripts/test-postgres-contracts.ps1` with a configured JDK and Docker Desktop to run the schema and selected HTTP/security tests against disposable local PostgreSQL. Actual Neon readiness and Gmail inbox delivery can be verified after the private startup above.

The local PostgreSQL 17 run passed 33 tests across schema, HTTP account settings, admin recovery, login security and trip concurrency. The test runner removed the container and its temporary database after the run. The full backend regression passed 150 tests and the production jar built successfully. The PostgreSQL and H2 photo flow tests exercise the new binary storage path, replacing the old test for Hibernate-generated MySQL BLOB DDL.
