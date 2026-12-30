# Your manual quality test: passenger, driver and administrator

## Start here

Follow the [Neon setup guide](NEON_SETUP.md) to start the preview, create synthetic role accounts and check readiness. Open `http://127.0.0.1:5176/login` in three separate browser sessions for the admin, driver and passenger.

## Test in this order

| Step / role | What you do | Expected result |
| --- | --- | --- |
| 1. Admin setup | Check the intended Del Rosario TODA saved pin, fare policy and driver assignment. Set synthetic body/plate/model if missing; enable driver eligibility. | Saved configuration reloads. Do not alter a terminal while a driver is queued or a trip is active. Use clearly labelled portfolio data, not fabricated real registration claims. |
| 2. Driver readiness | Open Vehicle, confirm details/TODA, join queue once. | Queue position appears; repeated tapping does not duplicate membership. Desktop mode simulates physical presence; this is not GPS enforcement evidence. |
| 3. Passenger quote | Choose the same TODA, terminal pickup and a reachable nearby road destination; review fare. | Labels/pins match selection, road route appears, current quote is required. Terminal pickup fee is zero. No available route means booking stays blocked, not an invented fare. |
| 4. Booking | Confirm cash booking once. Switch promptly to driver. | One trip/offer, correct passenger route and fare. Driver assignment follows terminal queue, not nearest GPS vehicle. Respond within the displayed offer deadline. |
| 5. Driver trip | Accept offer, start trip, then confirm cash received only at completion. | Passenger/admin see each server-confirmed status. One completed trip and one cash record, not duplicate earnings from repeated taps. |
| 6. Passenger finish | Watch completion notification/sound, select 1–5 stars and submit. | Rating is saved once; trip route/destination clear and map returns to selected terminal. History/receipt remains available. Sound can require prior interaction/browser permission. |
| 7. Driver/admin reconciliation | Open receipt, Earnings, admin trip/events/report for today's Manila dates and correct TODA. Export analytics/trip CSV. | Passenger total cash = driver net + platform fees due. Pickup/platform fees are not counted as driver income. Receipt/report use the saved quote, not later policy edits. Export matches displayed snapshot. |
| 8. Second completion | Driver rejoins; repeat a new booking and choose Skip instead of rating. | Skip does not create a zero-star rating; prompt does not immediately repeat, route clears and a fresh booking works. |
| 9. Remote pickup | Rejoin, passenger changes pickup away from terminal, then review breakdown before booking. | Pickup within 100 m free radius has no pickup fee. Outside it, current policy charges the platform's pickup component in started 500 m units after the allowance. Confirm the configured rule and fee shown; driver net excludes platform fees. Pin proximity is not proof a road is accessible. |
| 10. Walk-in | With no active trip, driver rejoins and records a walk-in destination. Complete cash flow. | Pickup is assigned terminal; no app fee and no pickup platform fee. One receipt/ledger entry. No passenger rating prompt for an unrelated walk-in. |
| 11. Cancel/decline | Create a disposable booking, test cancellation before trip start; separately decline/miss an offer. | Both roles eventually show server-confirmed final state, no cash income for uncompleted trip, and driver must rejoin when required. Cancellation is not offered mid-trip. |

Changing fare settings affects future quotes. Test policy revision on a separate labelled TODA if you want to verify an already-issued quote stays unchanged; do not accidentally change your main test baseline.

## Accounts, security and resilience

- Admin-assisted recovery is now available in User accounts (More on phones). Follow [the recovery checklist](ADMIN_ACCOUNT_RECOVERY.md): reset a disposable passenger/driver, verify forced password replacement and old-session rejection, then verify pending email replacement and audit history. Restart the latest backend to apply V13 before testing. This replaces neither real identity checks nor existing verified-email recovery.

- Existing managed accounts are grandfathered. Add a recovery email via Account settings using that account's **current app password**. Confirm the newest inbox link. The email address is a recovery channel, not proof of mobile-number/driver identity.
- Test **new** passenger signup with your own disposable mailbox: first booking must be blocked until verified. Check spam, expired/used link errors and resend. Mailbox limits/cooldowns apply; do not spam the sender.
- For recovery, sign out, request a reset for the verified address, open the inbox link and submit a new disposable password yourself. Old password/session must fail; new login must work. Never paste links or passwords into a bug report.
- Rename profile/upload a small JPEG/PNG, refresh and check persistence. Wrong current password or unsupported/oversized photo should fail without overwriting the old details. Role/mobile changes are not ordinary profile-edit actions.
- Open `/admin` from a passenger session: it must not grant admin capabilities. Check logout blocks protected data; do not treat a visible HTML route alone as permission.
- Disconnect while reviewing a quote: confirmation must disable. Reconnect and refresh saved trips before retrying an uncertain submission. Do not assume a failed network response means no booking was saved.
- Restart the backend, sign in again and check completed trip/receipt/report/profile persistence. A restart invalidates in-memory sessions and can lose queued email, while PostgreSQL retains saved records.

## Mobile and deployment boundary

Resize to 390 px and 320 px widths. Check map taps, bottom sheet, menu/profile animation, dialogs, keyboard scrolling and action reachability. Resizing is not a physical-phone test.

This localhost preview cannot be opened from another person's phone using a QR code. Both services currently bind to the PC's loopback interface. Physical-phone geolocation, production queue eligibility, HTTPS cookie/proxy behavior and actual deployment must be tested on hosted staging; see [deployment checklist](DEPLOYMENT.md). You do not need to finish hosting before testing role interactions on this PC.

## Record a problem

For each step record **PASS / FAIL / NOT TESTED**. Include role, step, trip ID, time, expected result, actual result and a screenshot cropped to hide personal details. Do not include passwords, cookies, email links, database logs or real passenger locations. If a fare/status is wrong, stop that trip and report it rather than modifying the database to force the expected result.
