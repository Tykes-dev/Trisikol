# Post-trip feedback and booking reset

After the driver confirms cash received and the server marks a passenger trip `COMPLETED`, the passenger is offered 1–5 stars or **Skip rating**. Closing the dialog also submits a skip. Nothing changes the trip's cash ledger or fare.

Submitting or skipping successfully clears the local pickup override, destination, selected map pin, pin mode, quote review and cancellation draft. The map returns to the completed trip's terminal using its current saved coordinates. The passenger category remains selected. Completed rides and receipts remain in history.

## Persistence and authorization

- `GET /api/passenger/ratings/pending` returns at most the latest completed passenger trip without feedback, not a backlog of historic prompts.
- `POST /api/passenger/rides/{id}/rating` accepts `{ "stars": 5, "skipped": false }` or `{ "stars": null, "skipped": true }`.
- Session authentication, passenger role and CSRF are required. Only the trip's passenger may submit, and the trip must be completed with an assigned driver.
- Migration `V9__trip_feedback.sql` creates one feedback row per ride. Database constraints distinguish a skip from a 1–5 integer rating. A transaction locks the owned trip to serialize duplicate submissions. Retrying the same payload returns the stored feedback; changing already-recorded feedback returns 409.
- Errors leave the dialog open without claiming the choice was saved. After an uncertain network outcome, retry the same choice. Public driver averages and rating editing are not part of this change.

## Activate in the Aiven preview

The already-running backend does not hot-reload these Java changes. Stop the backend with Ctrl+C in its existing window, then run `Start-TrisiKol.cmd` again. Enter the database password privately when prompted. Normal startup applies the additive V9 migration; do not reset or clean the database. Refresh the passenger page after startup.

## Manual flow test

1. Use separate browser sessions for passenger and driver. Book, accept and start a synthetic trip.
2. Complete the trip through the driver's cash-confirmation action. The passenger should receive the feedback dialog after polling refreshes (normally within a few seconds).
3. Confirm Submit is disabled until a star value is selected. Submit a rating and verify destination, route and old fare clear, with the terminal as the starting location.
4. Reload: the same trip must not prompt again, and history/receipt must remain available.
5. Complete another trip, choose Skip, and repeat the reset/reload checks.
6. An in-progress/cancelled trip, different passenger, driver account, or request without CSRF must not submit a rating. Failures/offline must not be reported as saved feedback.

Verification during implementation: 73 backend tests and 50 frontend tests passed, plus frontend lint/build. Browser checks use the separate H2 UI fixture with stub routing, not Aiven. The V9 cloud migration and physical-phone testing still require verification after restart.
