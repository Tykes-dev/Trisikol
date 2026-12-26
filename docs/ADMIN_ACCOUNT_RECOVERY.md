# Administrator-assisted passenger and driver recovery

## Scope

Admin -> **User accounts** on desktop, or **More -> User accounts** on phones. Search by name/mobile, filter passenger/driver and page through 25 records at a time. Admin listings show email status and a password-change flag, never password hashes, existing passwords or recovery tokens. The current ADMIN role is platform-wide across TODAs; this is not a tenant-scoped operator permission model.

This module does not delete accounts or change mobile numbers, roles, vehicle eligibility, fares, trips or earnings. Other administrator accounts are excluded. Existing owner CLI recovery is separate; old deletion tooling still refuses accounts with protected references.

## Password reset

1. Independently establish the requesting user's identity. The app cannot establish ownership of an unverified legacy phone number just because somebody knows the number or name. The reason field records the administrator's decision, not proof of identity.
2. Select the exact target, check the name, role, mobile and account ID, then choose Reset password.
3. Enter a 10–250-character recovery/identity-check reason and **your current administrator app password**. Do not include passwords, tokens or private documents in the reason.
4. Confirm. Active trips prevent the operation. A waiting driver's queue entry is removed under the dispatch lock, with a separate audit entry, to prevent new assignments during recovery. This resolves the forgotten-password/driver-cannot-leave-queue dead end without cancelling an active trip.
5. Copy the random temporary password privately from the result. It is displayed only in that response/dialog and expires after 30 minutes; only its BCrypt hash is stored. Closing/losing the response means it cannot be retrieved. Check audit history before repeating an uncertain request; a repeat creates a different password and invalidates the previous one. Requests are never automatically replayed.
6. Deliver it privately to the verified requester. Sign in with the same mobile and temporary password. The backend and UI permit only current-account/CSRF reads, password replacement and logout while the change is required; trip/history/profile/email operations are blocked. Choosing a different private password signs the user out. Sign in again, then rejoin the driver queue if applicable.

The reset increments the durable credential version, removes outstanding local/email reset/verification tokens and preserves the account ID, email status, quote/trip/ledger/vehicle history. Old sessions fail on their next protected request. In-flight queue joins/bookings recheck credential version/change-required state after acquiring the dispatch mutex. Expired temporary credentials cannot sign in or keep using an existing restricted session; request another admin reset instead. A verified-email reset remains an independent legitimate recovery route.

## Replacement email

After the user has chosen their own password, select Replace email, record a reason and reauthenticate as admin. Real email delivery must be configured. Active trips/queued drivers block this operation; resolve those states first. A replacement already verified by another account is rejected.

The replacement is **pending**, never automatically verified. A purpose-bound link is queued to its inbox and must be explicitly confirmed by its recipient. The prior verified recovery email remains active until confirmation; entering an admin password does not establish mailbox ownership. This also means an already-compromised old mailbox needs a separate operator security response, not a claim that a pending replacement instantly secures it.

Existing sender cooldowns, quotas and after-commit dispatch apply. Accepted means queued, not guaranteed delivery. SMTP failures are sanitized; requests may be lost on process restart because the email queue is still in-memory. No passwords are sent by email in this module.

## Protection and audit

- Both Spring endpoint authorization and service role checks require ADMIN; passenger/driver and anonymous attempts are rejected.
- Every sensitive change requires admin password confirmation and a bounded reason. CSRF stays enabled. Admin recovery writes share the per-account/IP profile rate limit (30 per 15-minute process-local window).
- `account_security_events` stores actor ID, target ID, event type, reason and timestamp. Latest 50 events are shown per managed account. It contains no generated-password column or bearer-link column.
- Failed reauthentication, invalid targets/reasons, unavailable delivery, conflicts or transaction failures do not commit partial account/audit/queue changes. No public owner maintenance endpoint or role-promotion feature is added.
- The application does not log/reset-response passwords intentionally. Host/proxy request/response-body capture must stay disabled or redact these endpoints. Do not copy screenshots containing a temporary password into issue reports.
- Audit rows are application-level records, not a tamper-proof external audit service. Single global admin privileges, independent identity-check procedures, durable email delivery and stronger admin MFA/approval policy remain production considerations.

## Activate and test on Aiven

Implementation/testing did **not** reset the owner's account, send real emails or apply V13 to Aiven. The currently running old backend must be stopped by its owner, then restarted normally:

```powershell
.\Start-TrisiKol.cmd -EnableEmail
```

Enter sender/app/database credentials privately. Startup applies additive **V13__admin_account_security.sql**: two user-security columns and an audit table. Existing users are not forced to change passwords by the migration; only a later explicit admin reset enables that restriction. Do not clean/reset the database.

Sign in as administrator, search the owner's requested account by mobile and perform the reset through the UI yourself. Its saved quotes do not prevent a reset; active trips do. Use the temporary password in a separate browser session and choose a new private password. Then add/verify a recovery email so future Forgot password works without administrator assistance.

For acceptance, use disposable passenger and driver accounts first. Verify old-session rejection, temporary-password gate, wrong admin password, passenger/driver permission denial, original trip/ledger preservation, queue removal/rejoin, pending email verification and matching audit entries. Expiry is covered by isolated HTTP tests; do not wait 30 minutes repeatedly or edit cloud timestamps to force it.

## Evidence boundaries

Final local regression: **134 backend tests passed**, including eight admin-recovery HTTP/service tests and the existing owner-maintenance tests. Production jar packaging succeeded. **56 frontend tests**, lint/build and performance byte budgets passed. Evidence: ignored `artifacts/admin-recovery-regression.log` and `artifacts/admin-recovery-frontend-tests.log`. The synthetic mobile dialog screenshot is `artifacts/ui/admin-recovery-dialog-mobile.png`. Temporary UI servers were stopped and browser sizing restored after inspection.

Backend tests use isolated H2, synthetic accounts and a fake email capture sender, not Aiven/Gmail. Browser checks use the separate UI-test backend on 8081 and frontend on 5182, not normal preview 5176. At 390x844/320x568, the account screen and recovery dialogs have no horizontal page overflow and reset confirmation is reachable with keyboard focus. Forms were opened but no credential reset/replacement was submitted through the browser: browser credential changes require manual entry/submission. Physical-phone behavior and real operator identity checks remain manual.
