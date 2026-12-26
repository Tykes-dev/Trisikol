# Notifications, sound and account settings

## Notifications

All three roles share the redesigned inbox: All/Unread filters, a readable timestamp in Manila time, unread dots, single-item read actions and Mark all read. Only the latest 50 alerts are listed; the unread total can include older records. This is still polling while the app is open, not background push, SMS or an emergency-alert service.

Sound is off by default. Enable it under Notifications → Sound preferences and use Test sound. The preference is local to that account/browser. A short generated two-note chime plays only for newly observed `Trip completed` notifications while the page is visible. First-load history, repeated polls and read-state updates do not trigger it. Browsers require an interaction to unlock audio after reopening. OS mute, browser policy and background suspension may prevent playback; visual updates do not depend on sound. Audio-context initialization never receives account details or sends data externally.

## Profile and security

Every role can change its display name and upload/remove its own photo. Passenger header, drawer and profile use the photo, with initials as fallback. Driver/admin mobile profile buttons also use avatars. Passenger drawer and page animations use damped springs and honor reduced-motion preferences.

- JPEG/PNG source files up to 5 MB are centre-cropped and re-encoded in the browser to 512×512 JPEG before upload.
- Server multipart limits are 512 KB/file and 600 KB/request. The server detects the actual image format, rejects SVG/invalid images and dimensions above 2048×2048, then creates a fresh 256×256 JPEG without the source metadata. Stored output is capped at 60 KB.
- Migration V10 adds avatar metadata and the account-owned image table. Image bytes are not included in account JSON. GET `/api/auth/avatar` returns only the current user's photo, with `no-store` and `nosniff`; PUT/DELETE require session authentication and CSRF. No arbitrary image URL fetching or public file path is supported.
- POST `/api/auth/password` requires the correct current password and a different new password of at least 12 characters, maximum 72 UTF-8 bytes. BCrypt remains in use. It increments the durable credential revision, invalidates the current session and revokes other sessions on their next request.
- Password changes and avatar uploads share a separate profile-update allowance of 30 attempts per 15 minutes, checked against both the authenticated account and peer IP. This does not consume the login/signup/recovery allowance. Limits remain single-instance/in-memory, not distributed.
- Mobile numbers and roles cannot be self-changed through the profile endpoint. Email verification/recovery now has a separately tested flow, with real sending disabled; see `EMAIL_VERIFICATION_AND_RECOVERY.md`. Phone verification, government-ID verification, trusted contacts, public driver-avatar sharing and emergency dispatch are not implemented. A profile photo does not prove identity.

## Activate and test

Stop the existing backend with Ctrl+C, then launch `Start-TrisiKol.cmd` and enter the database password privately. Startup applies additive migrations, including V9 if still pending and V10 for photos. Refresh the client. Do not clean/reset the database.

1. Open Notifications in passenger, driver and admin accounts. Check filters, timestamps, empty states and read actions.
2. Enable sound using a tap, test it, and complete a synthetic trip. Confirm one chime, with no replay on subsequent polls/reload. Test muted/reduced-motion settings on a real phone as well.
3. Open/close the passenger menu and profile using touch and keyboard. Check focus return and reduced-motion behavior.
4. Upload a non-personal JPEG/PNG; verify the header/profile after refresh. Remove it and verify initials return. Test invalid/oversized files.
5. Change only a disposable test account's password using its current password. Confirm old sessions and old-password login fail, new-password login works, and role/mobile stay unchanged. Save the new password privately.

Automated and browser checks use isolated H2 fixtures; Aiven migration activation, physical-phone layout and speaker audibility require separate verification. No cloud passwords or profile photos were changed during implementation testing.

## MySQL avatar mapping compatibility (2026-10-19)

The owner-provided Aiven startup log confirmed verified TLS, database access and a schema already at V11, but Hibernate startup failed because the default `@Lob byte[]` length selected MySQL `TINYBLOB` while V10 creates `BLOB`. The entity now explicitly maps `image_data` with length 65,535, matching that existing BLOB and the normalized-image limit of 60,000 bytes. V10 is unchanged; no schema reset, migration repair or disabled validation is required. `AccountAvatarMappingTests` generates MySQL DDL offline to guard this exact type selection; the separate account-settings tests exercise private upload/download/removal against H2. A successful Aiven restart must still be checked independently.
