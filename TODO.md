# TODO

Planned work, grouped by area.

## Accounts & Security

- **Device integrity check.** Detect rooted and jailbroken devices, report it to the server and warn the user; add Play Integrity and App Attest later to enforce it server-side.
- **Encrypted local database.** Encrypt the local database.
- **Biometrics.** A shortcut for the password login on one device, that stops working after a logout.

## NFC & Time Punches

- **Background tag reading on iPhone.** Run a tag's instruction with the app closed, through universal-link records on the tags.
- **Hours per building.** Report the hours worked in each building.
- **Far-from-building flag.** Mark time punches made far from their building.
- **User punches.** Show a user's time punches on the user detail screen.
- **Clock-in reminder.** Notify a user who is still clocked in after a number of hours, opening the Dashboard.
- **Screen tags.** An option on the NFC screen to write tags that open a screen, such as the Dashboard or Sync Status.

## Sync & Notifications

- **Failed changes notification.** Notify the user when their changes could not be saved, opening Sync Status, with a toggle in the notification preferences that applies to all their devices.
- **Screen deep links.** A link type for screens that are not tied to an entity, used by the notification and the tags above.
- **Silence pending notifications.** Silence the pending notifications of a type on the server when the user turns that type off.
- **Registry size.** Keep only recent registries on the device, fetch an item's history when it is opened, and load older entries on demand.
- **Duplicate notifications.** Show each notification once, in the background or after a reconnect.

## Server

- **File storage backend.** Store file contents in S3-compatible object storage, hosted or self-hosted.
- **Client self-hosted servers.** Run several client installs: copies of the scheduled backups on another machine the client owns, an admin backup button, servers that update themselves, schema migrations and health monitoring.

## UI

- **Tutorial or help screens.** A first-run tutorial, per-feature help, or both.
- **Activity section.** Show an item's change history on its detail screen, with the names of linked items and the fields each change made, in the registry list and detail too.
- **Split screen without list.** Detail and report screens opened without their list show the list's filters and add button on wide windows.
- **New list defaults for saved filters.** New default visible properties reach users who already saved their list filters.
- **Design components.** A FAB menu, a split button and a typography review.
- **Global design changes.** Color, shape and later typography changes apply to every user, not only to the device they were made on.
- **Hardware screens.** A system screen for every piece of hardware: a device location provider screen with its status and availability, and a sensors screen (accelerometer, magnetometer and others).
- **Files screen.** List, upload, share and download files, compressing photos and videos before the upload.
- **Task attachments.** Attach files to a task and show them on its detail screen.
- **File previews.** Small photo and video previews in the files list.

## Build & Project

- **macOS sandbox.** Ship the native libraries inside the signed desktop app.
- **Android Gradle Plugin 10.** Move to the new Android plugin setup and remove the opt-out flags.

