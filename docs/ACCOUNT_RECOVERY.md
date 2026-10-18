# Owner recovery and managed test users

These are explicit **database-owner commands**, not HTTP endpoints or automatic
startup actions. They reuse the ignored connection JSON and CA, verify TLS, and
ask for the Aiven database password at a hidden prompt. Aiven must be Running,
not Powered off or Rebuilding. Run from a separate terminal in the workspace root.

## Recover an existing admin

If unsure which mobile is an admin, list the administrator mobiles/roles privately:

```powershell
.\scripts\manage-aiven-accounts.ps1 -Action ListAdmins
```

This is read-only and prints no password hashes. It does not run migrations.

To reset a known existing administrator:

```powershell
.\scripts\manage-aiven-accounts.ps1 -Action ResetAdmin -Mobile 09990000001
```

Enter a new **app** password twice, type `RESET ADMIN 09990000001` to confirm the
exact target, then enter the **Aiven database** password. Neither password is
accepted as a command argument, printed, or saved. They are temporarily held in
process memory/environment; the wrapper restores its old environment afterward.

After a read-only connection preflight, writable operations apply pending additive
Flyway migrations. V8 adds the managed test-account registry and owner audit table.
No clean, baseline, repair, database reset or local H2 migration is performed.
The selected account must exist and already be ADMIN; missing/non-admin accounts
are rejected without being created or promoted.

Recovery hashes the new password with BCrypt cost 12, increments the credential
version, deletes that account's outstanding reset codes and writes an owner audit
event in one transaction. Old HTTP sessions fail on their next protected request.
Other users, trips and fares remain unchanged. Sign in normally afterward.

The running Aiven API can remain open: its existing credential-version filter
already supports this reset. Improved bootstrap messages load on the next normal
backend restart. The command compiles the utility without replacing a running jar.

## Create test accounts for all three roles

```powershell
.\scripts\manage-aiven-accounts.ps1 -Action SetupTestUsers
```

Type `CREATE TEST USERS`, then enter the DB password. This creates a separate
test admin, driver and passenger without changing the original admin:

| Role | Reserved synthetic mobile |
| --- | --- |
| Admin | `09990000011` |
| Driver | `09990000012` |
| Passenger | `09990000013` |

Each gets a different cryptographically random app password, printed **once in
your terminal after the whole transaction commits**. Copy them privately. No
plaintext credentials are saved to source or files. Existing passenger
`09990000002`, created separately during cloud testing, is not modified.

Rerunning setup reports `EXISTS; password UNCHANGED`; it does not duplicate users,
invalidate sessions or reset passwords. Reserved mobiles occupied by unmanaged
accounts cause a full rollback of account changes, not adoption or promotion.
The additive schema migration may already have applied before such a failure.

If the managed credentials are lost, explicitly rotate only that set:

```powershell
.\scripts\manage-aiven-accounts.ps1 -Action ResetTestPasswords
```

Type `RESET TEST PASSWORDS` and enter the DB password. All three registered test
accounts must exist with matching roles/mobiles. New passwords print after commit;
their old sessions/codes are revoked. Other accounts, profiles, vehicles and trips
are preserved. No automatic startup seeds users or rotates any password.

## Acceptance tests

Keep the backend on 8082 and preview on 5176 (`scripts/start-aiven-web.ps1`).

1. Reset a signed-in admin. Its next protected request must require sign-in;
   the old password must fail and the new app password must succeed.
2. Run SetupTestUsers and sign in as each generated user in separate browser
   sessions. Expect the matching admin, driver and passenger screen. Tabs in the
   same browser session share cookies and therefore share the current account.
3. Rerun setup: expect unchanged credentials and no duplicate users.
4. The driver gets a profile in demo terminal 1 with **blank vehicle details**.
   Register a synthetic vehicle in the admin UI before queueing. No real plate,
   document verification or vehicle eligibility is fabricated by seeding.
5. Optionally rotate the managed passwords. Old credentials must fail, new ones
   must work, and unrelated accounts must retain their previous credentials.
6. Restart normally; sign back in. Accounts/roles and audit records must remain.

Bootstrap now clearly logs `First administrator CREATED` or
`Admin bootstrap SKIPPED ... supplied password was NOT applied`. It remains
create-first-only. Neither result logs an app password.

## Verified and unfinished

Verified on 2026-10-18: **70 backend tests** passed, including 16 new tests for
bootstrap messages, exact-target recovery, hashed/random test accounts,
collision/mismatch rollback, idempotency, managed rotation, untouched unrelated
accounts, audit records, real HTTP session revocation and role-specific login.
The standalone helper's **33 safety checks** and PowerShell syntax checks pass.
These automated tests use isolated H2 databases, not cloud accounts.

The owner still needs to run the private-prompt command to perform an actual
Aiven reset/setup and apply V8. Source changes alone do not change cloud passwords
or create the managed cloud accounts. Do not publish privileged test credentials.

Public self-service password recovery still needs a real delivery provider and
verified contact ownership. Cloud mode keeps the demo outbox disabled; never
expose it or the owner commands over HTTP. Owner audit events are stored in the
database; a new admin audit-list screen is not part of this module.

Reference: [OWASP recovery guidance](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html).
