# Email verification and password recovery

## Status and scope

Implemented and tested with an isolated fake sender. **Real Gmail sending is now available through explicit launcher opt-in; it is disabled by default.** No Gmail credentials, real recipients or Aiven records were used during implementation. No domain/subscription/card setup is required to run its isolated tests. Actual mailbox delivery and physical-phone behavior still require verification.

Existing sign-in remains mobile number + password. A verified email is a recovery channel, not phone-number, driver or identity verification. Existing accounts are grandfathered and are not locked out by migration V12. Default disabled-mail demo signup still works without an email; the UI explicitly labels the disabled state.

When a sender is available, new passenger registrations require an email and set a server-owned verification requirement. They may sign in to manage the address, but cannot request fare quotes or book until verified. The frontend shows a dedicated first-ride gate; the backend independently enforces the rule. Driver/admin accounts keep their existing creation flow and can add a recovery email in Account settings.

If email verification is enabled but sender configuration is unavailable, new signup fails closed (503) and the UI pauses signup. It must not silently create a booking-capable unverified account. This differs from the explicitly disabled portfolio-demo mode, where grandfathered/no-email accounts remain supported.

## User flow

1. Email-enabled passenger signup queues a verification link. Sign in and open the inbox link; opening the page alone changes nothing.
2. Press **Confirm email address**. Links expire after 15 minutes, work once and are purpose-bound. Refresh verification status in the original application tab if the link opened elsewhere.
3. Account settings shows verified and pending addresses separately. Adding/changing an address requires the current password. The old verified recovery address remains active until the replacement is confirmed.
4. Forgot password uses the verified email when email delivery is available. The same accepted message is returned for known, unknown, unverified and throttled recipients; unknown/unverified addresses are not sent recovery mail.
5. The recovery link opens a separate password form. Resetting revokes all existing sessions through the durable credential version. It does not automatically sign the user in. Old links and links tied to a replaced email cannot reset the account.

The old local-outbox recovery module is retained only for explicit local testing; it is not real email/SMS delivery. Email recovery uses separate `/api/auth/email/*` endpoints/tokens, so a local reset code cannot be mistaken for an email-verification token.

## Security and limits

- Random 256-bit URL-safe tokens; only SHA-256 hashes are stored in `account_email_tokens`.
- Token snapshots bind account, purpose, address, credential revision and expiry. Issuance/redemption serializes on the account. A concurrent redemption cannot consume a token twice.
- Resending replaces that account/purpose's old token. A persisted 60-second issuance cooldown remains effective across backend restarts.
- An additional in-memory sending budget allows at most 5 requests per recipient and 50 globally per day on one backend instance. Unknown reset addresses also consume budget. These limits reset with the process and are not distributed or provider billing guarantees.
- Existing IP authentication limits cover public verify/reset requests. Authenticated email changes/resends also use the separate account/IP profile-update limits.
- Tokens are in URL fragments, not query strings. The page removes the fragment from the address/history entry and keeps it only in component memory. It requires an explicit POST with CSRF before changing anything. Reloading the cleaned URL requires reopening the original inbox link. Same-tab hash navigation restores the correct form.
- Links use a configured HTTPS origin (HTTP only for loopback). Request Host/Origin headers never determine the link destination. Inputs reject header-injection control characters.
- Verified email uniqueness is enforced in the database. A pending claim cannot replace somebody else's verified address. Client-forged roles/verification fields are ignored.
- Email content is plain text. SMTP debug is not enabled; SMTP exception details, recipient addresses and bearer links are not logged by the sender.
- A bounded 50-slot, single-worker, in-memory queue dispatches only after commit. Rolled-back account changes send no email. Delivery failures are logged generically; users must request a new link after cooldown. This is **not a durable delivery queue**: a process crash can lose queued mail, and provider delivery can fail after an accepted response. Durable encrypted outbox/retries and monitoring are future production work.

## Enable real Gmail sending locally

1. Stop the existing backend using Ctrl+C in its terminal. The launcher will not stop it automatically or reuse an email-disabled backend when email was requested.
2. At the workspace root, run:

   ```powershell
   .\Start-TrisiKol.cmd -EnableEmail
   ```

   Equivalent: `.\scripts\start-preview.ps1 -EnableEmail`. This starts frontend and backend together.
3. Enter the dedicated Gmail sender address, its **app password** at the hidden prompt, then the Aiven **database password** when requested. Do not use your normal Gmail password. Credentials remain process-local, are not saved by the launcher and are not passed as Java command-line arguments. Close the run when finished.
4. Keep Aiven Running. Startup rebuilds the application and applies pending additive migrations, including V12; it does not reset the database. This implementation run did not apply V12 to Aiven.
5. In Account settings, add an email address you control using your current **TrisiKol app password**, then request verification. Check inbox/spam, open the newest link and press Confirm email address. Confirm the account shows the address as verified.
6. To test recovery, sign out after the cooldown, request a reset for that verified address, follow the new inbox link and set a new disposable test password. Check the old password fails and the new one works. Never share the inbox links.

The default link origin is `http://127.0.0.1:5176`: links work only on this PC, not a visitor's phone. For a future public deployment configure the real HTTPS frontend origin, server-side SMTP secrets and production session settings. Merely passing a public origin does not deploy the local server. The backend-only launcher also accepts `-EnableEmail -PublicBaseUrl 'https://your-frontend.example'`.

An already-running email-enabled backend can be reused. Its `/api/auth/email-info` availability response checks configuration only, **not** SMTP authentication or mailbox delivery. A successful real verification and recovery are the delivery acceptance checks. Without `-EnableEmail`, a newly launched backend keeps sending disabled; this option does not persist credentials or change a provider plan.

## Configuration

`TRISIKOL_EMAIL_ENABLED` defaults to `false`. `TRISIKOL_EMAIL_FROM` and the SMTP credentials default empty. `TRISIKOL_PUBLIC_BASE_URL` defaults to loopback `http://127.0.0.1:5176`; a deployment must set its actual HTTPS frontend origin.

The optional `application-email.yml` configures SMTP authentication, mandatory STARTTLS, hostname verification and 5-second connection/read/write timeouts. The Aiven desktop launcher selects it only with `-EnableEmail`, after the base and Aiven TLS configurations. The launcher supplies `smtp.gmail.com:587` and the privately entered sender/app password. Do not enter Gmail passwords/app passwords in frontend configuration, source files, command history or this chat.

Use a dedicated account and follow Google's app-password eligibility and 2-Step Verification requirements; Gmail has sending quotas, not unlimited transactional delivery. References: [Google app passwords](https://support.google.com/accounts/answer/185833), [Gmail sending limits](https://support.google.com/mail/answer/22839), [Spring mail configuration](https://docs.spring.io/spring-boot/reference/io/email.html).

## Tests and evidence

- Gmail opt-in wiring: 35 offline launcher safety checks passed; both PowerShell launchers parse successfully. Six targeted SMTP adapter/Aiven profile tests passed without any network connection, covering message contents, disabled sending, sanitized provider failures and required transport security/timeouts. Real SMTP delivery remains a manual acceptance check.

- Full backend regression: **110 tests passed**, including verification gating, ignored forged fields, single-use/expired/wrong-purpose links, resend invalidation/cooldowns, verified-only recovery, session revocation, address replacement, uniqueness, concurrent redemption, rollback/no-dispatch, disabled-mail behavior and fail-closed signup when enabled mail is misconfigured. Evidence: ignored `artifacts/email-regression-tests.log`.
- Frontend helper suite: **55 tests passed**, including malformed/duplicate/invalid-purpose email-link parsing. Evidence: ignored `artifacts/email-frontend-tests.log`.
- Frontend lint/build and performance budgets passed (login plus static dependencies: 251,648 bytes; logo: 15,888 bytes). These do not prove email delivery or real-phone loading speed.
- Production Boot repackaging was attempted but hit a Windows jar rename/file-lock failure while the normal backend was running. Do not stop a user's active backend automatically or claim a new runnable cloud jar was verified. Stop the old backend and rebuild through the normal launcher before activation.
- Browser checks use a fake sender and an in-memory H2 database on port 8083, frontend 5181. Source `EmailUiTestServer` lives only on the test classpath, not in the production jar. It stores synthetic captured links only in ignored `artifacts/email-ui/`. Normal runtime has no endpoint exposing verification/reset tokens.
- Browser coverage: dedicated verification gate, confirmation layout at emulated 390×844/320×568 widths, reset form layout and malformed-link -> valid-link navigation. Password-reset behavior is verified through isolated backend HTTP/service tests; browser password entry/submission is a separate manual check. Real mailbox delivery, native-phone testing and the V12 Aiven migration still need verification.

Backend targeted test command (from `trisikol-backend`, with a JDK configured):

```powershell
.\mvnw.cmd '-Dtest=AccountEmailTests,EmailSendBudgetTests,EmailDisabledTests' test
```

### Manual fake-email preview

In a PowerShell window at the workspace root:

```powershell
.\scripts\start-ui-tests.ps1 -EmailDemo
```

In a second PowerShell window at the workspace root:

```powershell
$env:TRISIKOL_DEV_API_TARGET='http://127.0.0.1:8083'
cd trisikol-web
npm run dev -- --host 127.0.0.1 --port 5181 --strictPort
```

Open `http://localhost:5181/login`. Fixture-only passenger: `09179999111`, password `Email-ui-only-password-2026!`. These credentials never create a cloud user and are not production defaults. The first-ride gate should appear. The fake sender saves the synthetic verification link in `artifacts/email-ui/verify-link.txt`; open that link in your browser and confirm it yourself, then refresh the gate's status. No real mailbox is contacted. Captured links expire after 15 minutes; use Resend if needed. Each backend restart creates a fresh in-memory database and regenerates the fixture link; other account changes disappear. Stop both test terminals with Ctrl+C when done. The source fixture is excluded from the production jar.

For a full manual recovery check, use a synthetic address, verify it, wait at least 60 seconds after the last email request, sign out, choose Forgot password and enter that verified address. The fake reset link is saved to `artifacts/email-ui/reset-link.txt`; use only the newly generated link, not a file left from an older fixture run. Enter and submit a new disposable password yourself; check that the old password fails and the new password works. Never use your real passwords in this fixture.

To load the disabled feature into the normal preview, stop the old backend then restart `Start-TrisiKol.cmd` or `scripts/start-aiven-backend.ps1`. Startup applies additive V12 when using Aiven; do not reset the database. Existing users keep access, and the UI should say sending is disabled. This implementation run did not start the cloud backend or apply V12 to Aiven.
