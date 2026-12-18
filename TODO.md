# TODO

Planned work, grouped by area.

## Accounts & Security

- **Device integrity check.** Detect rooted and jailbroken devices, report it to the server and warn the user; add Play Integrity and App Attest later to enforce it server-side.
- **Encrypted local database.** Encrypt the local database on every platform.

## NFC & Time Punches

- **Registered tags.** Register NFC tags by chip ID and flag punches made away from the tag's place.
- **Background tag reading on iPhone.** Run a tag's instruction with the app closed, through universal-link records on the tags.

## Server

- **File storage backend.** Set up an object storage, Postgres or a volume.

## UI

- **Tutorial or help screens.** A first-run tutorial, per-feature help, or both.
- **Deep links to any screen.** A link type for screens that are not tied to an entity, such as home and profile.

## Code Structure

- **Portable hardware controllers.** Controllers depend on `Hardware` and `ClientFlags`, so one cannot be reused alone.
- **Translation key placement.** Agree on one place for enum translation keys.
