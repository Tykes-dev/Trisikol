# Tricycle GPS and TODA tracking

TODA pins represent saved pickup locations. With terminal presence checks enabled, the driver sends one browser location reading when joining the queue. The backend checks the reading's time, accuracy, and distance from the assigned terminal. The desktop test preview simulates presence.

The backend now uses a common `LocationFix` type for coordinates, accuracy in metres, and capture time. `TerminalLocationPolicy` consumes it through the existing queue join flow. A hardware adapter can translate its readings into that type and reuse the validation and distance calculation. The queue policy currently accepts readings up to 30 seconds old, tolerates five seconds of clock skew, and requires reported accuracy within 50 metres and distance within 100 metres of the terminal.

Continuous vehicle tracking, device pairing, a TODA fleet map, and background phone updates are pending. Phone readings can be spoofed. The existing trip map displays pickup, destination, and saved routing.

## Connecting a tracker later

1. Choose a tracker and confirm whether it posts directly to your server or sends updates through a provider. Capture a sample payload and confirm its timestamp, units, reporting interval, and whether it reports accuracy. Preserve missing accuracy as unknown.
2. Add an administrator-managed pairing from an authenticated tracker identity to a vehicle. Resolve its TODA from the enrolled vehicle assignment on the server. Support revoking and replacing a tracker.
3. Authenticate provider messages or tracker credentials before converting the payload to a `LocationFix`. Store the latest accepted reading, keep capture and receipt times distinct, and reject duplicate or older readings so delayed reports cannot move a vehicle backward in time.
4. Add a TODA fleet view with last-update time and stale/offline status. Restrict fleet positions to authorized staff and limit any passenger view to its assigned driver during the active trip. Decide on retention and visibility before storing trip history.
5. Test with simulated readings first, then with hardware near the terminal and along a trip. Confirm reconnect behavior and verify that tracker downtime does not block the existing booking workflow.
