# Platform terminal-to-pickup fee

## Agreed placeholder policy

For app bookings, the passenger pays a separate platform pickup fee based on road distance from the selected TODA terminal to their pickup pin. The first 100 metres of **road distance** are free; the charge is PHP 1 per started 500 metres beyond that allowance. This is not a geographic straight-line/geofence radius.

`pickup fee = ceil(max(0, terminal-to-pickup road km - free km) / step km) × rate`

Defaults: rate PHP 1.00, step 0.500 km, free allowance 0.100 km. All three are admin-editable per TODA through an audited new fare revision. Rate 0 disables pickup charging and skips the extra route lookup. Existing app-fee-per-km settings are unchanged.

Examples: 100 m → PHP 0; 101 m → PHP 1; 600 m → PHP 1; 601 m → PHP 2; 1,100 m → PHP 2. Provider road distances are rounded up to a metre, as with existing routed distances. Identical terminal/pickup coordinates cost zero without a routing lookup; a valid zero-length snapped approach also costs zero. Passenger trip routes still require positive distance.

## Accounting

- Passenger cash fare = discounted matrix fare + app service fee + platform pickup fee.
- Driver net = discounted matrix fare. Neither platform fee is driver earnings.
- Platform fees due = app service fee + pickup fee. These are obligations from cash collection, not proof of remittance or platform profit.
- The app service fee and matrix fare use **pickup → destination** distance only. Approach distance is not added to that distance or charged a second app fee.
- Walk-ins use the terminal pickup and have **no app fee or pickup fee**.
- Demo category discounts continue to apply only to the matrix fare. No legal discount/fee-compliance claim is made.
- The platform keeps this pickup fee; it does not compensate the driver for reaching the passenger.

The backend calculates both road legs and all prices. Client-submitted fee/distance values are not accepted. An unreachable terminal-to-pickup leg blocks quoting with a specific error: no straight-line or fabricated-price fallback. The passenger sees the new fee and its distance/rule before confirming. OSRM's driving data is not a verified tricycle-specific network.

## Persistence and reporting

V11 adds pickup settings and quote snapshots. Historic quotes get a zero pickup fee, without changing their totals or existing cash entries. Historic policies retain pickup charging disabled; one new SYSTEM-labelled placeholder revision is inserted for each TODA's latest policy. New TODAs copy all pickup settings from the template policy. Requests omitting the new policy fields preserve the current values instead of silently disabling charging.

Quotes retain their pickup rate/step/allowance/distance/fee until expiry even if the policy changes. Cash completion remains idempotent. Receipts include separate app and pickup fee lines. Reports include both components in combined platform fees due, with separate totals and CSV columns. Historical snapshots never recalculate from today's policy. A disabled legacy policy can have an unrecorded approach distance; it must not be presented as a measured zero distance.

## Activate

Stop the existing backend with Ctrl+C, then start `Start-TrisiKol.cmd` and enter the database password privately. The launcher reuses a running backend, so opening it without stopping that backend will not load Java changes. Startup applies V11 (and any earlier pending additive migrations). Refresh the passenger/admin pages. No database reset, account reset or Git push is needed.

## Test

Use a synthetic passenger and registered driver in separate browser sessions. Test a pickup at the terminal, within 100 routed metres, and on both sides of 600/1,100-metre boundaries. Review the fee breakdown before booking. Complete the cash trip and compare cash collected, unchanged driver matrix-fare earnings, both platform fees, receipt and admin exports. Repeat completion: no duplicate ledger entry. Test a walk-in: both platform fees stay zero. Revise pickup settings as admin after quoting and confirm the old quote keeps its snapshot. Invalid/zero billing steps and passenger edits must fail. An unreachable approach must not create a quote.

Automated verification and UI fixtures are isolated H2/stub routing. Aiven migration activation, real routing for additional user-chosen pins, and physical-phone testing still need verification after backend restart. No cloud trips, fares or accounts were edited by implementation tests.
