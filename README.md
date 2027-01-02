# App Builder

A ready-to-go, **offline-first Compose Multiplatform** starter kit for building full-stack apps fast.
Everything is pre-wired, so you can skip the boilerplate and ship to every platform from a single codebase.

| Area                                                 | What you get                                                                                                                        |
|------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------|
| **[Kotlin Multiplatform](#how-it-works)**            | One Compose Multiplatform client for Android, iOS, Windows, macOS, Linux and Web, with native platform APIs wherever you need them. |
| **[Offline-first](#offline-engine)**                 | A persistent job queue with per-entity chains, backoff and startup recovery.                                                        |
| **[Sync correctness](#delta-sync)**                  | Keyset-paginated delta sync, with push routed through the job scheduler.                                                            |
| **[Distributed time](#clock-trust)**                 | Detection of untrustworthy device clocks from NTP-style offset measurements and OS clock changes.                                   |
| **[Real-time delivery](#push-notifications)**        | FCM, WebSocket and SSE push merged into one de-duplicated stream.                                                                   |
| **[Backend and scaling](#multi-instance-scaling)**   | A Ktor server with no per-instance state, coordinated through a pluggable cross-instance signal.                                    |
| **[Security](#cryptography)**                        | Encryption backed by each platform's native cryptography.                                                                           |
| **[Device hardware](#device-hardware)**              | Audio, Camera, NFC and Location controllers.                                                                                        |
| **[Accounts and sessions](#accounts--sessions)**     | Accounts, sessions and per-entity permissions.                                                                                      |
| **[Design system](#design-system--showcase)**        | A configurable design system with an in-app catalog of every component.                                                             |
| **[Translations](#translations)**                    | Server-stored editable translations, that update live, with a bundled offline fallback.                                             |
| **[Feature flags](#feature-flags--remote-configs)**  | Typed flags and remote configs shared by client and server, with no third-party service.                                            |
| **[Telemetry](#telemetry-hub)**                      | One logging API fanning out to pluggable engines, so any telemetry service can be added.                                            |
| **[UI architecture](#ui-store--navigation)**         | An MVI Store plus Navigation scene strategies.                                                                                      |
| **[Testing](#testing)**                              | Unit, UI and server tests from one hermetic harness.                                                                                |
| **[Build and release](#versioning--release-builds)** | Convention plugins, one-command version bumps and notarised packaging.                                                              |

> [!NOTE]
> The project is licensed **Apache-2.0**. You can build on it, including in closed-source apps and services, as long as you keep the copyright notice. See [License](#license).

## Contents

1. [Getting Started](#getting-started)
2. [How It Works](#how-it-works)
3. [Offline Engine](#offline-engine)
4. [Push Notifications](#push-notifications)
5. [Device Hardware](#device-hardware)
6. [Security & Storage](#security--storage)
7. [Development Guide](#development-guide)
8. [Configuration & Deployment](#configuration--deployment)
9. [Noteworthy Code](#noteworthy-code)
10. [Reference](#reference)
11. [FAQ](#faq)
12. [About](#about)

<details>
<summary>Expand for all sections</summary>

* [Getting Started](#getting-started)
* [How It Works](#how-it-works)
    * [Platforms & Tech Stack](#platforms--tech-stack)
    * [Modules](#modules)
    * [Layers](#layers)
    * [Dependency Injection](#dependency-injection)
    * [HTTP Stack](#http-stack)
* [Offline Engine](#offline-engine)
    * [Lifecycle of an Offline Edit](#lifecycle-of-an-offline-edit)
    * [Job](#job)
    * [Conflict Policies](#conflict-policies)
    * [Chains](#chains)
    * [Dispatch Gating](#dispatch-gating)
    * [Retry & Failure Handling](#retry--failure-handling)
    * [Startup Recovery](#startup-recovery)
    * [Delta Sync](#delta-sync)
    * [Turning the Engine Off](#turning-the-engine-off)
* [Push Notifications](#push-notifications)
    * [Delivery Guarantees](#delivery-guarantees)
    * [Client Side](#client-side)
    * [Client Connection Lifecycle](#client-connection-lifecycle)
    * [Multi-Instance Scaling](#multi-instance-scaling)
* [Device Hardware](#device-hardware)
    * [Audio](#audio)
    * [Camera](#camera)
    * [NFC](#nfc)
    * [Device Location](#device-location)
* [Security & Storage](#security--storage)
    * [Cryptography](#cryptography)
    * [Persisted Storage](#persisted-storage)
    * [Backup Exclusion](#backup-exclusion)
* [Development Guide](#development-guide)
    * [Adding a Feature](#adding-a-feature)
    * [Registries](#registries)
    * [UI: Store & Navigation](#ui-store--navigation)
    * [Design System & Showcase](#design-system--showcase)
    * [Translations](#translations)
    * [Feature Flags & Remote Configs](#feature-flags--remote-configs)
    * [Permissions](#permissions)
    * [Platform-Specific Code](#platform-specific-code)
    * [Telemetry Hub](#telemetry-hub)
    * [Testing](#testing)
    * [Accounts & Sessions](#accounts--sessions)
* [Configuration & Deployment](#configuration--deployment)
    * [Environment](#environment)
    * [Development vs Production](#development-vs-production)
    * [Server Image](#server-image)
    * [Self-Hosting](#self-hosting)
    * [Firebase Setup](#firebase-setup)
    * [Versioning & Release Builds](#versioning--release-builds)
        * [Minimum App Version](#minimum-app-version)
* [Noteworthy Code](#noteworthy-code)
* [Reference](#reference)
    * [API Routes](#api-routes)
    * [Platform Implementations](#platform-implementations)
    * [Package Index](#package-index)
    * [Module Index](#module-index)
* [FAQ](#faq)
    * [Getting Going](#getting-going)
    * [Building Features](#building-features)
    * [Design Decisions](#design-decisions)
    * [Push & Scaling](#push--scaling)
* [About](#about)
    * [Shameless Plug](#shameless-plug)
    * [Do You Use AI?](#do-you-use-ai)
    * [Roadmap](#roadmap)
    * [License](#license)

</details>

# Getting Started

Everything below works with no project configuration: no Firebase project, no Postgres, no `local.properties`, and no env vars beyond the `JAVA_HOME` that desktop needs.

**Prerequisites**

* **JDK 25.** Gradle comes from the wrapper, but no toolchain resolver is configured, so Gradle will not download a JDK for you.
* **Android**: the Android SDK.
* **iOS**: Xcode and CocoaPods.
* **Desktop**: `JAVA_HOME` set to JDK 25.
* **Web**: nothing else.

**Run it**

1. **Start the server**: `./gradlew :server:run`. It boots on `http://localhost:8080` with a full dev environment, including an admin account.
2. **Run a client**. Dev builds target `http://localhost:8080` automatically.

   | Target  | Command                                                                  |
   |---------|--------------------------------------------------------------------------|
   | Desktop | `./gradlew :clientApp:run`                                               |
   | Web     | `./gradlew :clientApp:wasmJsBrowserDevelopmentRun`                       |
   | Android | `./gradlew :clientApp:installDebug :clientApp:adbReverse`                |
   | iOS     | `./gradlew :clientApp:podInstall`, then open `iosApp/iosApp.xcworkspace` |

3. **Log in** with `admin`/`admin_password`. The account is seeded with all permissions, so it can create further users and accounts from inside the app.

`.run/` holds shared IDE run configurations for all four clients and for every test suite, so each command above has a click-to-run equivalent.

<details>
<summary>What is pre-wired, and what breaks if you change only one half of it</summary>

* The server port falls back to the same `URL.DEV_PORT` constant the client's `URL.DEV_HOST` is built from, so both sides agree on `8080` by construction.
* The web dev server's `8010` is in the server's development CORS allowlist. Change the port and browser API calls start failing CORS.
* `adbReverse` forwards port `8080` of every connected Android device to your machine, so the app's `localhost:8080` reaches the dev server.
The `androidApp` run configuration runs it before each launch. Its port is `devServerPort` in `build-logic`, which has to match `URL.DEV_PORT`.
* `podInstall` regenerates `clientApp.podspec` and then runs `pod install` in `iosApp/`. Both CocoaPods podspecs are committed, so a plain `cd iosApp && pod install` also resolves on a fresh clone without Gradle.
Either way it pulls the `Firebase` pods, so the first run needs a network connection.

</details>

# How It Works

A **Kotlin Multiplatform** project following a **layered Clean Architecture** with a **unidirectional dependency flow**.

## Platforms & Tech Stack

| Source Set    | Platform                       |
|---------------|--------------------------------|
| `commonMain`  | All                            |
| `androidMain` | Android API 26+                |
| `appleMain`   | iOS 16+                        |
| `desktopMain` | JVM 25 (Windows, macOS, Linux) |
| `webMain`     | WASM-JS                        |
| `server`      | JVM 25                         |

* **UI**: [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform)
* **Client database**: [SQLDelight](https://sqldelight.github.io/sqldelight)
* **Server database**: [Exposed](https://www.jetbrains.com/exposed/)
* **Networking**: [Ktor](https://ktor.io/)
* **Code coverage**: [Kover](https://github.com/Kotlin/kotlinx-kover)

## Modules

| Module        | Purpose                                                                                            |
|---------------|----------------------------------------------------------------------------------------------------|
| `shared`      | Code reused by every target, client and server: domain models, flags, the HTTP registry.           |
| `sharedTest`  | Test fixtures, base test cases and mocks reused by every other module's tests.                     |
| `design`      | The design system: every UI component, each with its own showcase.                                 |
| `appCore`     | Reusable Compose Multiplatform app infrastructure: offline engine, push, media, navigation.        |
| `clientApp`   | The end-user app for Android, iOS, Desktop and Web.                                                |
| `server`      | The Ktor backend.                                                                                  |
| `build-logic` | App identity, versions, target configuration and build-time code generation, as a composite build. |

Production dependencies form a single graph with `shared` at the bottom and nothing ever pointing back up.
Arrows point from a module to the modules that use it:

```mermaid
flowchart LR
    shared --> design --> appCore --> clientApp
    shared --> server
```

`sharedTest` sits outside that graph: every other module pulls it in from its own `commonTest`.

## Layers

Every module uses the same packages, and dependencies only point down the stack:

| Package  | Responsibility                                                    | May depend on            |
|----------|-------------------------------------------------------------------|--------------------------|
| `core`   | Business-agnostic foundations: platform APIs, security, telemetry | nothing                  |
| `data`   | Persistence and retrieval: network, database, storage             | `core`                   |
| `domain` | Business workflows, rules and the domain models                   | `data`, `core`           |
| `ui`     | Presentation                                                      | `domain`, `data`, `core` |
| `test`   | Annotations and fake data shared across test source sets          | all of the above         |

Not every module has every package. See [Package Index](#package-index) and [Module Index](#module-index) for the full breakdown.

## Dependency Injection

Dependencies are wired by hand. KMP support in popular DI frameworks adds complexity and limitations on every target, and generated code is especially troublesome on WASM.

* **Client**: `Dependency.AppGraph` holds everything that exists before login (`SqlDriver`, `HttpClient`, `Scheduler`, push and translation services, a default guest account).
`Dependency.UserGraph` is built per authenticated user on top of it, cached by user uuid, so switching accounts swaps only the authenticated half.
It holds the user's account as a live value: when the stored account changes, the same graph takes the new one, so its gateways apply the latest permissions on every call, the lists being observed are queried again, and a full sync is requested.
Screens already open keep their stores.
* **Server**: `Dependency` receives an already-built `R2dbcDatabase` and wires the `UseCases` through `Gateways`.

## HTTP Stack

A Ktor client built from small plugins. The interceptor fails fast when networking is flag-disabled or the device is offline, stamps every request with correlation, device and app metadata, 
converts non-2xx responses into typed exceptions, stops every request once the server refuses the [app version](#minimum-app-version), and measures the round trip that feeds [clock trust](#clock-trust).
Around it sit token refresh, content negotiation, encoding, caching, SSE and WebSocket, the shared `URL`/`Header`/`Query` registry, and an `HttpResult` sealed type so callers pattern-match instead of catching.

> [!IMPORTANT]
> The interceptor is installed **before** `Auth` and validates on the **send** pipeline. On the send pipeline the first plugin installed is the outermost, so the interceptor wraps the retry `Auth` performs after a refresh and only sees the final outcome.
> Installed after `Auth`, or validating on the response pipeline, it would raise on the first 401 before any refresh: the token would never renew, and every request after expiry would fail.

# Offline Engine

The offline engine is what makes the app offline-first: a persistent, fault-tolerant job queue in the database that keeps background work safe while connectivity is down, and resumes on its own when it returns.

Every background operation is modeled as a `Job` before it touches the network:

```mermaid
stateDiagram-v2
    [*] --> PENDING: queue(job)
    PENDING --> CANCELED: replaced by a newer duplicate
    PENDING --> RUNNING: dispatched
    RUNNING --> COMPLETE: Success or NoOp
    RUNNING --> PENDING: Retry with backoff, or app killed mid-run
    RUNNING --> FAILED: Error, or attempts exhausted
    FAILED --> PENDING: retried by the user, attempts exhausted only
```

## Lifecycle of an Offline Edit

1. **Optimistic local write**: the entity is saved to SQLite in one transaction. Screens only render database flows, so the UI updates instantly.
2. **Enqueue**: a `Job(entityType, type = POST, entityUuid)` is queued, the [conflict policy](#conflict-policies) is applied, and it is persisted as `PENDING`.
3. **Gating**: nothing dispatches while the device is offline or its [clock is untrusted](#clock-trust). No work is lost.
4. **Dispatch**: once both gates open, the oldest job in its [chain](#chains) is marked `RUNNING` and resolved by `JobProvider` into the feature's `Repository` call.
5. **Execution**: the repository `POST`s the entity. The server's copy is merged back only if `remote.modifiedAt >= local.modifiedAt`, and the job becomes `COMPLETE`.
6. **Release**: the chain is freed and the terminal state written inside a `NonCancellable` block, so a shutdown mid-flight cannot strand the chain. Once that state is saved the loop is woken, so a job the chain held back is dispatched even when the pending jobs are unchanged.
7. **Read-back**: the UI recomposes from the database. Any background `GET` sync for that entity type waits until every pending mutation has been pushed.

## Job

| Property         | Meaning                                                                                   |
|------------------|-------------------------------------------------------------------------------------------|
| `uuid`           | The job's own identity and primary key.                                                   |
| `userUuid`       | The user that created it. Part of the chain key, so two accounts never block each other.  |
| `utc`            | Creation time, and the ordering key: within a chain the oldest job runs first.            |
| `entityType`     | The domain entity the job operates on.                                                    |
| `entityUuid`     | The specific entity, or `null` for a whole-collection sync.                               |
| `type`           | `GET`, `POST` or `DELETE`.                                                                |
| `conflictPolicy` | How to treat duplicates. Defaults to `IGNORE` for `GET` and `APPEND` for `POST`/`DELETE`. |
| `payload`        | JSON execution parameters.                                                                |
| `state`          | `PENDING` → `RUNNING` → `COMPLETE` / `FAILED` / `CANCELED`.                               |
| `attempt`        | Zero-indexed retry counter.                                                               |
| `nextAttemptAt`  | Earliest time a retried job may run again.                                                |

## Conflict Policies

Applied when a job is queued, before anything is written:

| Policy    | Behaviour                                          | Default for      |
|-----------|----------------------------------------------------|------------------|
| `APPEND`  | Enqueue alongside any pending duplicates           | `POST`, `DELETE` |
| `REPLACE` | Cancel pending duplicates, then enqueue            | —                |
| `IGNORE`  | Drop the new job if a duplicate is already pending | `GET`            |

Two jobs are **duplicates** when they share `userUuid`, `entityType`, `entityUuid` and `type`, and the existing one is still `PENDING`. **`payload` is not compared.**

* A `GET` means "bring me up to date", so extra syncs collapse into the one already waiting, which pulls whatever is newest when it runs.
* A `POST` or `DELETE` carries a distinct user intent, so collapsing two would silently drop an edit. `APPEND` keeps both and replays them in order.
* `REPLACE` is for last-write-wins work, where only the final state matters.

> [!TIP]
> If two `GET`s for the same entity type need different parameters, use `APPEND`: `IGNORE` would discard the second.

## Chains

Jobs are grouped into **chains** keyed by `(userUuid, entityType, entityUuid)`.
Only the oldest pending job in a chain runs at a time, so mutations to one entity stay in order while unrelated entities run in parallel.
If that oldest job is waiting out a retry backoff, the whole chain waits with it.

There are two kinds of job:

* **Targeted** (`entityUuid != null`): a `POST`, `DELETE`, or the `GET` of one entity.
* **Global** (`entityUuid == null`): a full collection sync that reads and rewrites the whole table.

They are **mutually exclusive per entity type**, in both directions:

* A global sync won't start while any targeted job for that type is pending or running, so a pull can never overwrite a local write that hasn't been pushed.
* A targeted job won't start while a global sync for that type is active, so a mutation never interleaves with a half-applied bulk read.

Per `(user, entityType)`, the engine is doing either one full sync or any number of per-entity chains, never both. Different entity types proceed in parallel.

<details>
<summary>Why the active chains are also tracked in memory</summary>

The dispatch loop is reactive: a new database emission can arrive while earlier jobs are still running.
A mutex-guarded in-memory set stops the loop from dispatching the same chain twice.

</details>

## Dispatch Gating

```mermaid
flowchart LR
    J[Pending jobs] --> G{Online and<br/>clock trusted?}
    N[Network] --> G
    C[Clock trust] --> G
    T[Retry timer or<br/>released chain] --> G
    G -- no --> E[Dispatch nothing]
    G -- yes --> D[Oldest due job<br/>per chain] --> R[JobProvider → Repository]
```

The scheduler combines these streams with its feature flag and the [required update](#minimum-app-version). When a gate is closed it substitutes an empty list instead of stopping, so the loop stays subscribed and resumes the moment any source emits again.
A database access failure becomes an empty emission, so the scheduler stays up but dispatches nothing until the database recovers.

### Clock Trust

`ClockService` answers one question as a `StateFlow<Boolean>`: can the device clock be trusted? Three signals feed it:

* An **NTP-style offset**, recalculated from the round trip of every successful HTTP response and compared against `clockDriftTolerance`.
* **OS clock-change notifications**, which revoke trust as soon as the clock is changed.
* A **probe loop** that runs only while trust is lost, re-measuring until the offset is back within tolerance.

While trust is lost, nothing dispatches: a device with a wrong clock must not arbitrate `modifiedAt`-based conflict resolution against other devices.

> [!NOTE]
> This is still a trust-based system. It catches drifting and changed clocks, not a client that has been tampered with to lie.

## Retry & Failure Handling

Each execution returns a `JobResult`:

| Result             | Outcome                                                                                         |
|--------------------|-------------------------------------------------------------------------------------------------|
| `Success` / `NoOp` | `COMPLETE`                                                                                      |
| `Retry`            | Back to `PENDING` with a backoff deadline, or `FAILED` once `schedulerMaxAttempts` is reached   |
| `Unauthorized`     | Back to `PENDING` after `schedulerMaxRetryDelay`, without spending an attempt                   |
| `UpdateRequired`   | Back to `PENDING`, without spending an attempt, see [Minimum App Version](#minimum-app-version) |
| `Error`            | `FAILED`                                                                                        |

`Throwable.toJobResult()` decides which failures are retryable. A failure is **transient** if the same job can succeed unchanged later:
`InternetDisabledException`, any `IOException` (timeouts, dropped connections), and `408`, `429` or `5xx` responses.
Validation, permission and serialization failures would fail identically every time, so they are terminal. Retrying a request that may already have reached the server is safe because upserts are idempotent.

A job that ended `FAILED` by using up `schedulerMaxAttempts` is `Job.retriable`: the user can run it again, and `Scheduler.retry` puts it back to `PENDING` with its attempts and deadline cleared. A job that ended on `Error` is not, since it would fail identically.

A refused credential maps to `Unauthorized`, so the job waits for its user to log in again however long that takes. A job whose user's session is [expired](#tokens--refresh) or missing returns it without making a request. Jobs of the guest and logouts always run.

**Backoff** starts at `schedulerRetryDelay` and doubles each attempt up to `schedulerMaxRetryDelay`. The loop skips jobs that aren't due yet and arms a single timer for the earliest one.

<details>
<summary>Edge cases of a backed-off job</summary>

* It still counts as pending for the sync exclusion, so a mutation awaiting retry keeps holding back a full sync of its entity type.
* It still counts as pending for the conflict policy, so while a `GET` backs off, `IGNORE` drops identical `GET`s such as a manual refresh. Nothing is lost, but the refresh lands at the deadline instead of immediately.
* A deadline further ahead than `schedulerMaxRetryDelay` can only come from a changed device clock, so such a job is treated as due immediately.
* If connectivity returns before the deadline, the job still waits out the remainder.

</details>

**Safety properties**

* **Failure is the default.** Before running, the job is staged as `FAILED`, and only an explicit result overwrites that. An escaped exception lands on `FAILED`, never on a stuck `RUNNING` that would block the queue forever.
* **Terminal writes are non-cancellable.** If the scheduler is cancelled mid-execution, the chain is still released. A job still executing is deliberately left `RUNNING` so [startup recovery](#startup-recovery) requeues it.

## Startup Recovery

`RUNNING` is a claim held in the database, but the coroutine holding it lives only in memory. If the OS kills the app mid-run, the job would look claimed forever.

On every startup, before the dispatch loop subscribes, every `RUNNING` row is reset to `PENDING` in one statement. It is safe precisely because no worker exists yet.
The cost is that a job killed after reaching the server runs twice, which is harmless: upserts are keyed by entity uuid and guarded by the `modifiedAt` comparison.

On the same startup, every `COMPLETE` and `CANCELED` row is deleted. No query reads them again, and they would otherwise pile up, with every finished `POST` keeping a copy of its entity in `payload`.
`FAILED` rows are kept: they are lost work, and a [retriable](#retry--failure-handling) one can still be run again.

## Delta Sync

Two complementary paths keep the local database current:

* **Collection sync**: periodically catches a device up on everything it missed.
* **Push-triggered entity sync**: fetches a single entity as soon as the device is told it changed.

Both write through the same `modifiedAt`-guarded upsert, so an older copy can never overwrite a newer local one.

A collection sync is requested when a session starts, and again each time a screen is shown, while the `syncOnShow` flag is on.
A `GET` job already pending for the same entity type absorbs the new one.

### Collection Sync

A paginated fetch shaped by two independent bounds:

* A fixed **watermark** (`last_sync_utc`): everything the server stored before it is already synced. It never moves during a sync.
* A walking **keyset cursor** (`cursor_utc`, `cursor_uuid`), taken from the last row of each page.

Both are measured on `receivedAt`, which the server stamps with its own clock on every write. `modifiedAt` stays the device's time of the change and only decides conflicts.
A row edited offline and uploaded hours later keeps its old `modifiedAt` but gets a fresh `receivedAt`, so every other device still picks it up.

The server orders by `receivedAt DESC, uuid DESC`. The uuid is a tiebreaker: rows stored in the same instant would otherwise have no stable order, and the cursor could skip or repeat rows at a page boundary.
Newest-first means the freshest changes arrive in the very first page of a large backlog. The page size is clamped server-side.

Each page is committed in its own transaction before the next is requested, and paging stops on the first short page.
Within a page, the `modifiedAt` comparison runs in memory against the local rows, fetched in chunks of `batchSize` to stay under SQLite's bound-parameter limit, and only the rows that are actually outdated are written, in one atomic transaction.

The new watermark comes from the server's data, never the device clock: it is the latest `receivedAt` the sync received, less `syncOverlapMillis`.
The overlap re-fetches rows whose transaction committed just after a later row was already read; re-fetching is harmless because upserts are idempotent.
It is **persisted only after every page succeeds**, and a sync that received nothing leaves it where it was.
If any page fails, the watermark is left untouched and the next attempt restarts from the last known-good point.

A missing `READ` permission is checked before the request and is a terminal failure.
An account that reads only its own rows syncs them under a watermark per user, so one that is granted `READ` on every row later starts from the beginning and receives every user's.
Accounts without `USER` `READ` fetch only their own user.

### Tombstones

A deleted row stays as a tombstone, with `deletedAt` set, so delta sync can tell other devices about the deletion and accounts with `EDIT` can restore it (`DELETE` for a type that has no `EDIT`, as device locations).

* **Server purge**: every `ServerConfigs.tombstonePurgeInterval`, each instance deletes the tombstones whose `receivedAt` is older than `ServerConfigs.tombstoneRetention`. A purged user takes its account, sessions, device tokens, connections, tickets and notifications with it, and a purged file its content. After that, the row can't be restored.
* **Expired watermark**: a delta sync whose `last_sync_utc` is older than the retention may have missed purged tombstones, so the server answers **410 Gone**. The device then runs a full sync and deletes the local rows it didn't receive. Domains synced in the `MINE` scope only sweep the user's own rows.
* **Device purge**: after every collection sync, the device deletes its local rows deleted longer than the retention ago.

Rows with a pending or running job are never deleted on the device, so unsent work survives both.

### Push-Triggered Entity Sync

1. When an entity is upserted, the server sends a `PushPayload.EntityNotification` carrying its `entityType` and `entityUuid`. A plain `PushPayload.Notification` triggers no sync.
2. The client shows the notification, then queues a targeted `GET` job for that entity.
3. The scheduler runs it with the usual chain rules and gating, fetching `GET /api/{feature}/{uuid}`.

Routing through the scheduler means a push received offline becomes a persisted job instead of a missed update.
And because the payload is only a *signal* to re-fetch, never the data itself, an out-of-order, duplicated or stale push cannot corrupt local state.

The follow-up fetch is gated by the `pushSync` flag, separately from the push channel flags, so notifications can stay visible without the background re-fetch.

### Push-Requested Full Sync

A `PushPayload.Sync`, sent from the Notifications screen, asks a device to sync everything rather than one entity. It shows no notification.

1. The client queues the `GET` jobs for the feature flags, the remote configs and the translations. These are fetched as the guest, so they run even with nobody logged in.
2. It then queues the collection sync of the users, the accounts and every entity whose client flag is on, as a delta from each watermark.
3. The data synced is that of the user the payload targets, if their account is stored on the device, or of the logged-in user for a broadcast. With no such user, step 2 is skipped.

Unlike the entity fetch above, this sync ignores the `pushSync` flag: it is sent on purpose by an administrator.

## Turning the Engine Off

* **`scheduler` flag disabled**: `queue(job)` stops queueing and runs the job immediately on a background coroutine. Everything still executes, but eagerly, once, with no persistence, retries, ordering or gating. Work issued offline simply fails.
Useful for debugging a misbehaving queue, or for a build with no offline requirement.
* **Running fully disconnected**: swap `HttpClientEngine` for `NoOpHttpClientEngine` (answers every request with `204`), or disable the `http` client flag (every request fails immediately).
The first exercises the success path, the second the failure path. Neither keeps the engine useful: the no-op engine's responses carry no server time, so the clock is never trusted and jobs wait forever, while the disabled flag fails every job.
The client test harness uses the same seam, substituting `createMockHttpEngine()` for scripted responses.

# Push Notifications

Two server services each deliver over two channels, and the client merges everything into one stream:

```mermaid
flowchart LR
    subgraph Server
        B[BroadcastService]
        P[PushService]
    end
    B -- SSE --> PP
    B -- FCM topic --> PP
    P -- WebSocket --> PP
    P -- FCM --> PP
    PP["PushProvider<br/>(dedup by uuid)"] --> PM[PayloadManager]
    PP --> SN[System notification] -- tap --> DL[DeepLink]
```

* **Broadcast** (`BroadcastService`) sends to every listener, over the SSE stream and the FCM broadcast topic.
* **Push** (`PushService`) sends to one user's devices: over their live WebSocket connections, and over FCM to devices that have none.

Each channel has its own flag, and a service is off when both of its channels are.
On the server and on the client, `broadcastStream` switches the SSE stream and `broadcastFirebase` the FCM topic, `pushSocket` switches the WebSocket and `pushFirebase` the Firebase installation IDs.
With a persistent connection off, its service delivers over FCM only, so a device without a Firebase installation ID receives nothing from it.
The client FCM flags only stop new registrations: a token already registered or subscribed keeps receiving until the server flag is off.

Each user chooses, per entity type, whether its notifications are shown. The choices are `NotificationPreference` rows stored on the server, so they apply to every device of the user and the server sends a silent sync in place of a hidden notification.

## Delivery Guarantees

* **Direct sends** (`POST /api/push`) are best-effort. If a WebSocket send fails after the FCM exclusion list was computed, that one notification can be missed until the next one triggers a fresh presence check.
* **Entity-triggered notifications** are durable. `NotificationsGateway.saveNotification` persists the payload to `NotificationTable` before delivery.
The instance that saved it sends it once over FCM, and every instance holding a socket of its user observes that table and redelivers over the socket on every change.
A row is deleted only when the client acknowledges it over the socket, so a device that reconnects gets its whole unacknowledged backlog: **at-least-once** delivery.
With `pushSocket` off there is no acknowledgement, so the row is deleted once it is sent over FCM: **at-most-once** delivery.

Duplicates are dropped client-side. `PushProvider` keeps a mutex-guarded ring of recently handled payload uuids, capped at `maxHandledPayloads`.
A bounded ring is enough because it only needs to span the gap between the same payload arriving over FCM and over the socket; a set that remembered every uuid would leak for the lifetime of the process.

<details>
<summary>Why not fall back to FCM when a WebSocket send fails?</summary>

It would mean computing the exclusion list up front, then coordinating concurrent per-device sends to re-send only the failed subset in one batched FCM call.
The narrower gap is accepted instead, because the [client lifecycle](#client-connection-lifecycle) only keeps a socket open while the OS says the app is reachable, so failures are rare and short-lived.

</details>

## Client Side

* `PushManager` mints a single-use ticket, opens the WebSocket and reconnects with exponential backoff, gated on network availability so a dead network does not spin the loop.
* `BroadcastManager` does the same for the SSE stream, without a ticket since broadcasts are not user-scoped.
* `PushProvider` emits every payload on a single `pushPayloads` flow, collected by the client's `PayloadManager`. `NotificationProvider.showNotification` renders the native notification, and a tap becomes a `DeepLink` for the navigation layer.

## Client Connection Lifecycle

`RegisterPushLifecycle` and `RegisterBroadcastLifecycle` decide what happens to the WebSocket and SSE connections when the app is backgrounded:

| Platform          | In the background                            | Why                                                                                                                                                                       |
|-------------------|----------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Android / iOS** | Connections close; FCM is the only channel   | The OS suspends idle sockets soon after backgrounding anyway (Doze, iOS limits). FCM/APNs exist to wake a backgrounded or killed app, at far lower battery and data cost. |
| **Web**           | Connections stay open while the tab is open  | An FCM service worker covers background delivery.                                                                                                                         |
| **Desktop**       | Connections stay open for the app's lifetime | There is no FCM client SDK for JVM desktop apps, so Desktop never registers a token. Notifications still render through the `SystemTray`.                                 |

On every platform, the push connection and the Firebase installation ID registration also wait while the user's session is [expired](#tokens--refresh).

## Multi-Instance Scaling

The server holds no state that only one instance can see, so it runs correctly behind any number of instances.
A ticket request and its WebSocket upgrade can land on different instances, and a notification can be sent from an instance holding none of the recipient's sockets.

* **Connection tickets** (`TicketTable`): persisted, not held in memory, so a ticket minted by one instance is redeemable on any other. Consumption is atomic, so a ticket can never be redeemed twice.
* **Connection presence** (`ConnectionTable`): which device is connected to which instance lives in the database. Each instance holding connections heartbeats its own rows and sweeps rows left by crashed instances, so the "skip FCM, it's connected" decision is correct globally.
* **Cross-instance signaling** (`InstanceSignal`): a `notify`/`observe` abstraction that wakes the instance holding the socket.
Production uses `PostgresSignal` (`LISTEN`/`NOTIFY`), with dedicated connections outside the regular pool: one self-healing connection per observed channel, shared by all of its observers, plus one for publishing; development uses the in-process `LocalSignal`.
An instance delivers to its own SSE sessions directly and skips its own echo, so a signal failure never blacks out the sessions it holds.

Signals are fire-and-forget. Anything that must survive a missed delivery, like the notification or connection presence, is already in the database.

`SINGLE_INSTANCE=true` selects `LocalSignal` in production too, so the server holds no `LISTEN` connections and, with no client connected, makes no database calls.

> [!WARNING]
> Never enable `SINGLE_INSTANCE` on a multi-instance deployment. Although the server will boot successfully, it will lose cross-instance functionality.

> [!IMPORTANT]
> **Device ownership.** `deviceUuid` comes from a request header, so the client picks it. Every per-device table is therefore keyed on `(userUuid, deviceUuid)`, never on `deviceUuid` alone, or one account could claim another's row and hijack or kill its push delivery.
New per-device tables must follow the same rule.
> The one exception is moving a Firebase installation ID between users on a shared device, matched on the ID alone because it is the only value an attacker cannot guess.

<details>
<summary>Why Postgres <code>LISTEN</code>/<code>NOTIFY</code> is the default signal</summary>

Postgres is the default database, so `LISTEN`/`NOTIFY` covers "wake whichever instance holds this socket" without another piece of infrastructure to run or monitor.
If it ever becomes necessary to have a very high fan-out, cross-region, durable ordered delivery, that is when a real broker earns its keep, and `InstanceSignal` should be implemented on top of it.

</details>

### Using Another Database

Postgres can be swapped for another engine supported by Exposed's R2DBC driver. Three places need to change:

1. **Connection factory**: replace `DatabaseFactory.getPostgresConnectionFactory()`.
2. **Dialect**: add the engine to `DatabaseFactory.dialect()`, which only knows H2 and PostgreSQL.
3. **Signal**: add the engine to the `instanceSignal` selection in `Application.kt`, with an `InstanceSignal` implementation for it.

> [!WARNING]
> If not implemented, step 3 fails **silently**. Any connection factory other than Postgres falls back to `LocalSignal`, so the server boots fine but loses cross-instance delivery as soon as it runs on more than one instance.

Not every engine has built-in pub/sub. Oracle has `DBMS_ALERT` and Advanced Queuing, and SQL Server has Service Broker, but MySQL and MariaDB have nothing equivalent.
For those, poll a small signal table (at the cost of the poll interval in latency), or back `InstanceSignal` with an external broker such as Redis or NATS.
A single-instance deployment can keep `LocalSignal`, which `SINGLE_INSTANCE=true` also selects on Postgres.

# Device Hardware

**Audio**, **Camera**, **NFC** and **Location** share one shape. Each is an `open class` holding its state machine in common code, exposed as a `StateFlow`.
Every entry point checks a feature flag and an `available` hardware flag (plus a runtime permission where relevant), and wraps the platform call so a failure is reported to `Telemetry` instead of thrown.
Construction falls back to the inert base class if the platform factory throws, and a single composable creates the instance and registers its foreground/background lifecycle.

## Audio

`appCore/.../core/media/MusicPlayer.kt` · `SoundEffects.kt` · `ui/media/MusicPlayer.kt` · `SoundEffects.kt`

Two classes gated by the `audio` flag: `MusicPlayer` streams tracks of any length, `SoundEffects` plays short sounds from memory.
A device without a usable audio stack degrades to silence.

**Music player**: an `Idle`/`Playing`/`Paused` state machine driven by `setPlaylist(playlist, loop, shuffle)`, `play()`, `pause()`, `stop()` and `dispose()`.
Setting a playlist always stops and reloads, so set it once rather than on every recomposition.
`rememberMusicPlayer()` pauses playback on background and resumes it on foreground.

**Sound effects**: sounds decoded into memory by `load(sound)`, played by `play(sound)` and released by `unload(sound)`.
It holds no state: a sound plays over whatever is already playing, including itself, and is never paused or resumed.
A sound loaded by several callers stays loaded until each of them unloads it.
WAV files is right now the only format every platform decodes. Keep them a few seconds long at most.

**Platforms**:

| Platform | Music player         | Sound effects    |
|----------|----------------------|------------------|
| Android  | `ExoPlayer`          | `SoundPool`      |
| Apple    | `AVPlayer`           | `AVAudioPlayer`  |
| Desktop  | `JavaFX MediaPlayer` | `SourceDataLine` |
| Web      | `HTMLAudioElement`   | `Web Audio`      |

## Camera

`appCore/.../core/media/Camera.kt` · `ui/media/Camera.kt`

An `Idle`/`Previewing`/`Recording` state machine driven by `startPreview()`, `stopPreview()`, `capturePhoto(onResult)`, `startRecording(onResult)`, `stopRecording()` and `toggleFacing()`, gated by the `camera` flag and the camera permission.
Captures come back through the `onResult` passed at the call site, carrying the capture's location (a file path, or a data URL on Web), or `null` for a failed photo, so each caller receives exactly the capture it asked for.
Illegal transitions are dropped by the base class, so no platform has to re-derive what is valid from where.
`CameraPreview` is an `expect` composable, so the preview surface is the only piece of UI that varies.

**Platforms**: CameraX with `ImageCapture` on Android, `AVCaptureSession` on Apple, `getUserMedia` with a canvas grab on Web.
Desktop is unavailable, since there is no standard JVM webcam API without native libraries. Its `CameraPreview` renders a "not supported" placeholder, so the degradation is visible rather than a blank surface.

## NFC

`appCore/.../core/nfc/NfcController.kt` · `ui/nfc/NfcController.kt`

An `Idle`/`Scanning`/`Writing` state machine driven by `read(dispatch, onResult)`, `write(records, onResult)` and `stop()`, gated by the `nfc` flag.
Reads don't arrive on the controller's own `state`. Each call reports its outcome once through `onResult`, and a read with `dispatch = true` also sends the tag to the module-level `TagProvider.tags` flow.
That flow exists because Android can hand a tag to the app while it is backgrounded, with no live controller to receive it.
`TagManager` collects that flow and turns each tag's `NfcRecord`s into a deep link or a use case.
While the [app version](#minimum-app-version) is refused it ignores every tag, and a notification asks the user to update the app.

**Registered tags.** With the `registeredCodes` flags on, the NFC screen can register the tag it writes: its chip serial number, what its instruction does and, optionally, the coordinates of the place it stays in.
Registrations are `RegisteredCode` rows, synced to every signed-in user, and generic over the kind of code so other kinds can be added next to NFC.
Once an instruction has registered tags, a tap of it is checked: the chip must be one of them and, when it has a place, the device must be within `ServerConfigs.registeredCodeRadius` of it.

* **A login** from a chip that isn't registered is refused, by the server or, without a connection, against the registrations stored on the device. One from the registered chip away from its place, or at an unknown place, is accepted, and the server records it in the registry as such.
* **Any other instruction** still runs, and the user is shown a notification.

**Platforms**: `NfcAdapter` reader mode with NDEF read/write on Android, backed by a transparent `NfcActivity` that catches tags carrying this app's mime type when the app isn't in the foreground; `NFCNDEFReaderSession` on Apple.
Desktop and Web expose no generic NFC API, so the controller honestly reports itself unavailable.

## Device Location

`appCore/.../core/devicelocation/DeviceLocationProvider.kt` · `ui/devicelocation/DeviceLocationProvider.kt`

An `Idle`/`Active` state machine driven by `startUpdate()` and `stopUpdate()`, with the latest fix in `deviceLocation: StateFlow<DeviceLocation?>`, gated by the `locationCapture` flag and the location permission.
The update loop exists only to keep the platform's location cache warm: `getLastKnownLocation()` prefers a fresh platform query and falls back to the loop's last fix, so a caller gets an answer immediately instead of waiting on a cold GPS fix.
`ProvideDeviceLocationProvider()` stops capture on background and restarts it on foreground only if it was `Active` before, so backgrounding never promotes an idle provider into a running one.

**Platforms**: the Fused Location Provider on Android, falling back to `LocationManager` without Google Play Services; `CLLocationManager` on Apple; `navigator.geolocation` on Web. Desktop is unavailable.

# Security & Storage

## Cryptography

Backed by real platform keystores, never a bundled key. Strings in and out: Base64 for ciphertext, hex for hashes.

| Platform | Backing                                                     |
|----------|-------------------------------------------------------------|
| Android  | AES-GCM with an Android Keystore key                        |
| iOS      | `CCCrypt` with the key held in the iOS Keychain             |
| Desktop  | AES-GCM key in a PKCS12 `KeyStore` file in the app data dir |
| Web      | WebCrypto with a non-extractable key in IndexedDB           |

**Desktop** has no keystore of its own, so rather than ship a hardcoded password for `security.p12`, it unlocks it with a random secret held by the OS for the current user: DPAPI on Windows, the login keychain on macOS, the Secret Service via `secret-tool` on Linux.
Without a secret store it falls back to the machine identity (`machine-id`, `MachineGuid` or `IOPlatformUUID`), and a keystore opened that way is re-locked under the stored secret once one exists.

This is the layer [`JsonFile`](#persisted-storage) builds on to make encryption at rest a per-file boolean.

**[Offline login](#offline-login)** uses `deriveKey`, a PBKDF2-HMAC-SHA256 derivation. The local `Session` table stores a `username`, a random per-session `salt` and an encrypted `verifier = deriveKey(password, salt)`; offline login decrypts it and compares it in constant time.
The verifier is derived after the session is saved and stored only if the session still has the salt it was derived for, so a logout, a new login or a password change in the meantime discards it.
The username ties a match to one user, so two accounts with the same password can't log each other in; the per-session salt means identical passwords look different on disk and no precomputed table breaks every install.
The verifier only authenticates the offline login and is never used as a key.
The same row keeps the session's access and refresh tokens, encrypted with `encrypt`, and `expiredAt`, set once the server refuses the session (see [Tokens & Refresh](#tokens--refresh)).

## Persisted Storage

A `JsonFile<T>` declares a file of the app's own small data as a typed object: path, serializer, `encrypted`, and `cache`. `save` and `load` turn the payload into JSON, encrypt and touch the file system in one step.

* With `encrypted = true`, the default, the payload is encrypted with [`encrypt`](#cryptography) before it is written and decrypted when read, so the file is unreadable without this device's key. A payload that fails to decrypt reads as absent. Use `encrypted = false` only for files that hold nothing sensitive.
* With `cache = true`, it lazily hydrates a mutex-guarded `StateFlow` and rolls the cached value back if a disk write fails, so the cache never holds a payload the file system rejected. Use `cache = false` for files that are read rarely or written from outside the app.
* **Saving `null` deletes the file** so absence has one representation on disk and `reset()` and "save null" converge.

**Web database**: on web, the local database is stored in the browser's Origin Private File System, by the official SQLite WASM build running in a worker. The page asks the browser to keep that storage when space runs low.

### User Files

The files users add, like photos and documents, never go through `JsonFile`, which holds its whole payload in memory. `readContent` and `writeContent` move them in chunks, so a large video doesn't fill the memory.

* **Adding** a file copies it from the picker, `rememberFilePicker`, to `AppDirectory.uploads` in the data directory and computes its SHA-256 checksum. The file and its content are then sent in one `POST` job, and the copy is deleted once the server has the content.
* **Opening or downloading** a file first fetches it to `AppDirectory.files` in the cache directory, where it is used again while it matches the file's checksum.
* **Open** hands the file to another app. `isOpenable` lists the extensions it accepts, so a program or a script is never launched.
* **Download** saves a copy outside the app with `exportContent`.

Their content is not encrypted by the app, unlike a `JsonFile`.

The **Device Files** screen lists every file of the data and cache directories, each with an icon for its kind.

* **File**: a file in `AppDirectory.uploads`.
* **Cache file**: a photo or video of the camera, or a file in `AppDirectory.files`.
* **System file**: everything else in both directories, like the `JsonFile`s and what libraries keep there. It cannot be opened or deleted.

The screen shows the files of every user of the device, so besides the `deviceFiles` client flag an account needs `USE` on the `DEVICE_FILE` permission to open it.

| Platform | Kept in                 | Download saves to                         |
|----------|-------------------------|-------------------------------------------|
| Android  | App data and cache dirs | The Downloads folder, on Android 10 or up |
| iOS      | App data and cache dirs | The place the user picks                  |
| Desktop  | App data and cache dirs | The Downloads folder                      |
| Web      | IndexedDB               | The browser's downloads                   |

## Backup Exclusion

For security, the app data directory and the local database are kept out of device backups. A backup is a copy of the user's data that leaves the device and its protections. A restored device therefore starts logged out with an empty database.

| Platform | Exclusion                                                                                                                                          |
|----------|----------------------------------------------------------------------------------------------------------------------------------------------------|
| Android  | `allowBackup="false"`, and every domain excluded from cloud backup and device transfer                                                             |
| iOS      | The data and database directories are flagged as excluded from backup; the Keychain key is device-only                                             |
| Desktop  | macOS: excluded from Time Machine. Linux: marked with `CACHEDIR.TAG` and `.deja-dup-ignore`. Windows: kept in `AppData\Local`, which does not roam |
| Web      | Browser storage is not part of any backup                                                                                                          |

# Development Guide

## Adding a Feature

Gate every new feature behind a flag, and give it the flag before its first screen.

**Shared**

1. Add the domain models to the `domain/{feature}` package.
2. Add the entity to `EntityType` for offline support.
3. Add the client and server flags: `val {feature}: Boolean`.

**Design**

1. Add `ui/feature/{feature}` with `{Feature}Item`, `{Feature}List` and `{Feature}Card`.
2. Add `ui/showcase/feature/{feature}/{Feature}Showcase` and list it in `FeaturesShowcase`.

**Client App**

1. **Components**: `ui/component/{component}` with `{Component}`, `{Component}StateAction` and `{Component}Store`.
2. **Feature**: `ui/feature/{feature}` with `{Feature}Filters` and, when other features link to it, `{Feature}LinkPicker`.
3. **Screen**: `ui/navigation/{feature}` with `{Feature}Screen`, `{Feature}ScreenStateAction`, `{Feature}ScreenStore` and the feature's `{Feature}EntryProvider`.
4. **Gateway**: `domain/gateway/{feature}` with a `{Feature}Gateway` implementing `{Feature}UseCases` and/or `{Feature}Repository`, mappers between the domain model and the SQLDelight schema, and the `.sq` files under `sqldelight`. Register it in `Gateways`, and its interfaces in `UseCases` and/or `Repositories`.
5. **Scheduler**: handle the entity in `domain/scheduler/JobProvider`, which switches on `EntityType` and `Job.Type` and delegates to the feature's **`Repository`**.
6. **Navigation**: add the screen to `Screen`, its route to the feature's entry provider, and link it in `AuthenticatedNavigation`, gated by the flag.
For a navigation bar item, add a `NavigationRoute` with its `NavigationSection`, label, icon, screen, flag and permission type, and gate the entry provider by the route's `permits` instead.

**Server**

1. **Database**: add the table to `data/database/table` and to the table list in `Database`.
2. **Use cases**: add them to `domain/usecase` and register them in `UseCases` and `Gateways`.
3. **Routes**: add them to `domain/route/provider` and link them in `Routing`, gated by the flag. Validate access and log request telemetry.

### Linking Features

A link between two features is an entity of its own, so one side can be read or synced without the other.

* **Shared**: a model holding both UUIDs and any value the link carries, such as a quantity, with its own `EntityType` and flag, and the link action of the entity that holds it as its permission. Its `uuid` is derived from the pair with `uuidOf`, so a pair has one row.
* **Gateway and server**: its own `domain/gateway/{link}`, table and routes, like any feature. Unlinking is a soft delete of the link.
* **Design**: `LinkSection` lists the linked entities on a detail card. A `LinkItem` can carry a `LinkExtra`, shown after its name and editable while editing.
* **Client UI**: `ui/component/link` holds what every link shares.

| Piece                              | Purpose                                                                                              |
|------------------------------------|------------------------------------------------------------------------------------------------------|
| `Link`                             | A linked entity in a detail screen's state: its UUID, name and optional quantity as typed.           |
| `linkChanges(edited, stored)`      | The links to upsert and to remove when the detail screen is saved.                                   |
| `linkPermissions`                  | Whether an account can read and edit the links, from the link's flag and both entities' permissions. |
| `LinkPickerStore` and `LinkPicker` | The dialog to tick the entities to link, generic over the entity and its list row.                   |
| `{Feature}LinkPicker`              | In `ui/feature/{feature}`: binds the picker to that feature's use cases, list filters and list rows. |

A detail store keeps the edited and stored links of its entity and saves them after the entity itself.
Its state also holds `writable` for the entity and one `LinkPermissions` per link, which the screen uses to show and unlock the card and each `LinkSection`.
The picker has its own store, created in the entry provider, and hands the ticked entities back through `onConfirm`.

### UseCases vs Repositories

They are not "domain logic" vs "data access". They are two consumer contracts on the **same** gateway:

* **`UseCases`**: the UI-facing write API, used by screens. Writing through it enqueues jobs.
* **`Repository`**: the read/sync API, used by other gateways and the scheduler. Going through `UseCases` from the scheduler would re-enqueue work and loop.

Each consumer gets the narrowest surface it needs, while one concrete gateway per feature avoids duplicated implementation or state.

### Sharing Models with the Server

Domain models in `shared` are `@Serializable` and sent over the wire as-is, with no DTO layer.
The only mapping is to each side's persistence schema, kept next to the feature: the gateway's mappers on the client, the `Exposed` table on the server.
Adding a field is one change in `shared` plus the two mappers that persist it.

## Registries

Every resource, endpoint and screen has one registry that owns it, and code uses the registry entry instead of a raw string.
Adding something is a compile-time change in one known place, and removing it breaks the build instead of failing at runtime.

**Assets** (sealed classes carrying the relative path)

| Type        | Drop the file in                                     | Register it in                | Read it with                             |
|-------------|------------------------------------------------------|-------------------------------|------------------------------------------|
| Audio track | `clientApp/src/commonMain/resources/tracks`          | `data/resource/AudioResource` | `MusicPlayer`, `SoundEffects`            |
| Image       | `clientApp/src/commonMain/composeResources/drawable` | `data/resource/ImageResource` | `ImageResource.X.drawable`               |
| JSON file   | `clientApp/src/commonMain/composeResources/files`    | `data/resource/JsonResource`  | `loadResource<T>(json = JsonResource.X)` |

**Everything else**

| Adding            | Register it in                                                                                                       |
|-------------------|----------------------------------------------------------------------------------------------------------------------|
| Entity type       | `shared/domain/EntityType`                                                                                           |
| Endpoint          | `shared/data/http/URL`                                                                                               |
| HTTP header       | `shared/data/http/Header`                                                                                            |
| Query parameter   | `shared/data/http/Query`                                                                                             |
| Push payload type | `shared/domain/push/PushPayload`, then handle it in `clientApp/domain/push/PayloadManager`                           |
| Feature toggle    | `ClientFlags` and `ServerFlags`                                                                                      |
| Tunable value     | `ClientConfigs` and `ServerConfigs`                                                                                  |
| Translation       | A new key in `server/src/main/resources/static/translations.json`                                                    |
| Persisted file    | A `JsonFile` in `CoreFile` (`appCore`) or `AppFile` (`clientApp`), plus that index's `all` list                      |
| Screen            | `ui/navigation/Screen` with a stable `@SerialName`, an entry in `ui/navigation/{feature}` and the `Navigation` graph |
| Background job    | `domain/scheduler/JobProvider`                                                                                       |
| Permission        | `ui/permission/Permission`, then each platform's `PermissionManager`                                                 |
| Telemetry engine  | `Telemetry.engines`                                                                                                  |
| Server table      | `data/database/table`, plus the table list in `Database`                                                             |
| Server route      | `domain/route/provider`, plus the link in `Routing`                                                                  |
| Test fixture      | A `FakeData` value in `sharedTest` and a branch in `createMockHttpEngine`, not a mock per test                       |

`ImageResource` also pairs the path with the generated `Res.drawable` reference, so the UI never touches generated identifiers.
Persisted files are never opened by path: `Files.kt` concatenates every module index into `files`, which a full wipe iterates over, and `logFiles()` warns at startup when two files claim the same path.

## UI: Store & Navigation

### Store

Screens use a custom **MVI Store**: each has a `{Screen}Store` and a `{Screen}Screen` composable.
`Store<State, Action>` extends `ViewModel`, and UI state uses `kotlinx.collections.immutable` so it stays stable for Compose.

| Member                                       | Purpose                                                                                                                                                         |
|----------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `stateFlow`                                  | The single source of truth the composable observes.                                                                                                             |
| `state`                                      | A non-reactive snapshot, for reads inside a reducer.                                                                                                            |
| `send(action)` → `reducer(state, action)`    | The only entry point for UI events.                                                                                                                             |
| `updateState { }`                            | The only way to mutate state, applied atomically.                                                                                                               |
| `launch(id, replace, context) { }`           | Work keyed by id. `replace = true` (default) cancels the previous run; `false` ignores the new request while one is in flight: a search box vs a submit button. |
| `Flow<T>.observe(id) { }`                    | Collects only while the UI is subscribed, pausing after a five-second grace period, so a rotation or quick back-and-forth never restarts it.                    |
| `Flow<T>.toStateFlow(started, initialValue)` | Shares a cold flow into `viewModelScope` as state.                                                                                                              |

### Navigation

`Router.navigate(screen, option)` takes a `NavOption` strategy. Matching is by screen **class**, not equality, so "go back to the task list" works without the original arguments.

| Option                           | Effect                                                                           |
|----------------------------------|----------------------------------------------------------------------------------|
| `ADD`                            | Push on top.                                                                     |
| `CLEAR`                          | Wipe the backstack, then push.                                                   |
| `REPLACE_FIRST` / `REPLACE_LAST` | Remove the first/last instance of that class and everything above it, then push. |
| `SWAP`                           | Move the last instance of that class to the top, keeping its state.              |
| `POP`                            | Pop back to the last instance of that class, discarding the one passed in.       |
| `IGNORE`                         | Push only if that class isn't already on top.                                    |

`Router.set(screens)` replaces the whole backstack, as a deep link does. The backstack is changed only through `back`, `navigate` and `set`.
`Navigator`, the `Router` implementation, runs one call at a time and reads the backstack from a read-only snapshot, so stores can navigate from any thread.

`Navigation` (in `Routing.kt`) hosts the display and wires the system back gesture and mouse-back button.
A screen without a registered entry, whether restored from a saved backstack or no longer registered because a flag or permission changed while it is shown, shows the fallback screen's content in its place.
The backstack is left as it is, so the screen shows its own content again once it is registered.

**Scene strategies** decide how backstack entries become what's on screen. `ListDetailSceneStrategy` shows a detail entry beside the list entry of its group in a side-by-side `ListDetailScene`,
when the top entry is marked as a detail, the list of the same group is below it with only details of that group in between, and `LocalSplitScreen` says the window is wide enough.
The same navigation code produces a stacked flow on a phone and a list-detail layout on a tablet or desktop.

`App` picks between `LoadingNavigation`, `UnauthenticatedNavigation` and `AuthenticatedNavigation` based on app state, or shows `UpdateRequiredScreen` in their place when the [app version](#minimum-app-version) is refused.
The `splash`, `home` and `error` screens are thin placeholders, so replacing one means editing its composable, not wiring a new destination.

* Each of the three gets its own router, starting on its start screen, so logging in or out starts a new backstack. The authenticated router is also tied to the user, so another user never inherits it.
* `AuthenticatedNavigation` registers each screen by its client flag alone. The navigation bar shows only the routes `NavigationRoute.permits` grants the account.
* **No access.** `PermissionGate` wraps every authenticated screen: when the account can't see what the screen shows (`READ` or `USE` in any scope), it shows a "no access" page with only a back button in place of the content.
A permission revoked while a screen is open takes effect there at once, and the back button leaves every screen of that permission below it.

### Host Stores

A plain `viewModel` inside an entry is scoped to that backstack entry: it is created when the entry appears and cleared when it is popped.
Stores that several screens share live one level up, in the navigation host, so a list and its detail in a split scene see the same instance and navigating between them never recreates it.

* `HostViewModelStoreOwner(key)` wraps each host and provides `LocalHostViewModelStoreOwner`.
* `hostViewModel(key)` gets or creates a store in the host under `key`. The entry that runs first creates it, and every other entry asking for the same key gets that instance.

## Design System & Showcase

The `design` module splits into:

* **`core`**: building blocks with no knowledge of the app's domain, which could be lifted into an unrelated project unchanged.
* **`component`**: composite components built from those blocks, which also know nothing about the app's domain.
* **`feature`**: the UI of each domain entity, one package per entity. Each has an item wrapping the domain object, used by both its list and its card.
* **`showcase`**: a catalog of every core component, color, shape and typography style, mirroring the `core` package one to one, and of each feature's UI, one showcase per feature.
* **`data`**: the theme and translation caches the UI reads from.

Apart from those caches, nothing in the module holds state or talks to a gateway: components take data and callbacks as parameters, which is why the whole module is previewable.

The showcase is a section of the app rather than a separate target, so it runs on every platform.

* `DesignComponentsScreen`, `DesignFeaturesScreen`, `DesignColorsScreen`, `DesignShapesScreen` and `DesignTypographyScreen` each have their own `Screen.Design{Section}` key and handle only their own back action, which clears the stack to `Screen.Home`.
* The colors and shapes screens share `DesignScreenStore`, which persists the customized theme.
* The `design` client flag turns the whole section on and off, and an account needs `USE` on the `DESIGN` permission to open it.
* The screens show the design section of the app's navigation bar, whose `App` entry returns to the app's landing screen. Both directions use `NavOption.CLEAR`, like every navigation bar entry.

The theme is configurable at runtime. `ThemeCache` holds a `CustomTheme`: a `ThemeMode` (`SYSTEM`, `LIGHT` or `DARK`) plus per-role color overrides for each scheme and per-role corner radius overrides, applied on top of the defaults by `Colors.kt` and `Shapes.kt`.
The colors and shapes showcases edit it in place, `DesignScreenStore` saves each change to the `AppFile.Theme` file, and `Application` loads it back on startup, so the whole app restyles live and keeps the result.

## Translations

* **Source of truth**: the server's `translation` table, served by `GET /api/translations`, fetched at runtime by `TranslationService` and cached in `TranslationCache`.
* **Revalidation**: the list carries an `ETag` and `Cache-Control: no-cache`. The client's `HttpCache` sends the tag back in `If-None-Match`, and while nothing changed the server answers `304 Not Modified` with no body, so a sync only downloads the list after an edit. The cache lives in memory, so the first sync after the app starts downloads it in full.
* **Seed**: the server's `main/resources/static/translations.json`. On every startup the server inserts the entries whose language and key are not stored yet and leaves the stored ones untouched, so a new key reaches an existing database without overwriting an edited value.
* **Offline fallback**: the same seed file, bundled in the client as `files/translations.json` by the `generateComposeResources` Gradle task, so a cold start with no network still renders text. It is the only translations file: the client has no copy of its own.

The file groups its keys by the screen or component that shows them, one key per line, and each key maps an ISO 639-1 code to its value, so a new language is a new code on each line, not a new file:

```json
{
  "login": {
    "login_username": { "en": "Username", "pt": "Nome de utilizador" },
    "login_submit":   { "en": "Login", "pt": "Iniciar sessão" }
  },
  "push": {
    "push_sent": { "en": "Sent %1$s", "pt": "Enviadas: %1$s" }
  }
}
```

A key is looked up by its own name, starts with the name of its group and belongs to one place only: the same word on two screens is two keys with the same value (`color_picker_apply` and `language_dialog_apply`), never one shared key. A group reads in the order of its screen.

Read them in a composable with `getTranslation(key, default, args)`. The language is resolved automatically; `args` fills positional placeholders and must be passed by name since it follows `default`:

```kotlin
getTranslation(key = "push_sent", args = *arrayOf("3"))
// Sent 3
```

In a composable, always call `getTranslation` rather than `TranslationCache.get`: it reads `LocalTranslationState`, so a language change or a fresh fetch recomposes every string with no restart, while a direct cache read returns a value that never updates.
`InjectTranslations(translations)` seeds the cache directly, which is handy for previews and tests.

Date-times follow the same rule: in a composable, call `getDateTime` rather than `getLocalDateTime`. It observes the selected language and rebuilds when it changes, so every date-time is reformatted with no restart. `getLocalDateTime` reads the selected language once and is meant for non-UI code.

Both format in the device's time zone and take a `DateTimeParts` naming the parts to include: year, month, day, hour and minute, all included by default. The language decides their order, their separators and the 12-hour or 24-hour clock.

Call both as late as possible:

* Stores and state hold keys and UTC timestamps, never the text made from them, which would stop following the language.
* `core` components show their text as given.
* The `component` composables and the screens resolve a key or a timestamp on the line that hands it to a `core` component, and build combined text from the resolved pieces.
* A `String` parameter of a `component` composable is shown as given unless its KDoc says it is translated or shown as a date-time, in which case the caller passes the key or the timestamp as is.
* User data, such as names, identifiers and typed values, is never resolved.

Values can be edited by any account with `TRANSLATION` `EDIT` (also offline like any other entity). Keys and languages are not: they only come from the seed.
After each update the server broadcasts a `PushPayload.Translations`, and every client that receives it syncs its translations again.

## Feature Flags & Remote Configs

**Flags** are `Boolean` on/off switches; **configs** are tunable numbers and texts. **Client** variants govern the app, **Server** variants govern the backend:

* `ClientFlags`: features and screens, plus kill switches such as `http` and `scheduler`.
* `ClientConfigs`: layout, inline edit debounce, HTTP timeouts, clock drift, scheduler retries, push and broadcast backoff, etc.
* `ServerFlags`: route groups, which return 404 when off, plus the broadcast and push services and their Firebase delivery.
* `ServerConfigs`: token lifetimes, rate limits, connection caps, ping intervals, the minimum app version and update links, etc.

`ClientFlags`, `ServerFlags`, `ClientConfigs`, `ServerConfigs` are plain data classes whose companions extend `StateHolder`.

* They are shared types: the server serves exactly what the client consumes.
* The client persists the client flags and configs as encrypted files and hot-reloads them, so flipping a flag server-side takes effect without a release. A push payload can also trigger an immediate re-sync.
* Turning a feature off across the whole vertical slice takes its `ClientFlags` entry (navigation entry, screen, background jobs) and its `ServerFlags` entry (routes) together.
* Tunable numbers live in the configs rather than as constants.

Adding a toggle is one field plus its default. No schema, no console, no third-party service.

### Runtime Changes

Every flag and config applies while the app and the server are running, with no restart and no release.

* **Server**: an update is written to the database and signaled to every instance, which reloads the changed record.
* **Client**: the fetched values are saved into disk and replace the in-memory ones. A flag turning off stops whatever it gates, and turning on starts it again.

## Permissions

Call `grantPermission(permission)` on the `PermissionManager` from `LocalPermissionManager`. It:

1. checks the feature flag that owns the permission, so a disabled feature never raises a system dialog
2. returns early if the permission is already held
3. otherwise requests it, deduplicating concurrent requests so two screens asking at once get one prompt

In-flight requests live in the manager's own `SupervisorJob` scope, so a caller leaving the screen mid-prompt doesn't cancel it for the other waiters.

To add a permission, add the `Permission` enum entry and implement it in each platform's `PermissionManager`.
Platforms without a permission model inherit a base that denies everything, so call sites never branch on target.
Manifests are still yours: `AndroidManifest.xml` on Android, the usage-description key in `Info.plist` on iOS.

## Platform-Specific Code

KMP lets you drop to native code wherever you need it. Declare the contract with `expect` in `commonMain` and implement it in `androidMain`, `appleMain`, `desktopMain` or `webMain`,
each calling its platform APIs directly (the JVM ecosystem, UIKit and Core Foundation through Kotlin/Native interop, or JavaScript).

The convention the codebase follows:

> An open base class or interface in common code holds the entire state machine, the platform supplies only the primitives it alone can provide, and every platform call is wrapped so a failure degrades instead of crashing.
> A missing capability yields a no-op instance, never an exception.

See [Platform Implementations](#platform-implementations) for every declaration that resolves per source set.
On Android, use the `applicationContext` captured by `KInitializer` instead of injecting a `Context`.

## Telemetry Hub

`Telemetry` is a three-method fan-out (`info`, `error`, `feedback`) over a mutable list of `TelemetryEngine`s: a native console logger, `ServerLogger`, Sentry, and a mock for tests.
Any component can report a failure without knowing where logs go, and tests capture output by swapping in a `MockLogger`.

`Console` is an in-memory circular buffer, synchronized through a single-threaded dispatcher instead of a lock, that backs the in-app log viewer without risking unbounded memory.

## Testing

Tests mirror the source tree, and should live in `commonTest` wherever possible. Fixtures, fake data and mocks come from `sharedTest` and are reused by every module.

Each module's `TestCase` (built on `SharedTestCase` and `PlatformTestCase`) provides a hermetic harness, with an in-memory database and a mock HTTP engine so no test touches a real socket or file:

* `runUnitTest { }`: plain coroutine tests.
* `runUITest { }`: Compose UI tests. `setUI { }` renders under `AppTheme` with a mock lifecycle and navigation.
* `runServerTest { }`: Ktor routes end to end, against in-memory H2 with the same injected environment as `./gradlew :server:run`.

All three point `Dispatcher.Main`, `Default` and `IO` at one `UnconfinedTestDispatcher`, turn every flag off, reset every config to its default, and swap telemetry for a `MockLogger`, so no test inherits state from another.
Each runs `beforeTest()`, the test body, then `afterTest()`, cancelling the scope and restoring the dispatchers even when the test fails.

A test creates a store with `store { }` rather than calling the constructor on its own.
The `TestCase` then owns the store and clears it at the end of the test, before the data is reset, so its collectors never outlive the test.

`PlatformTestCase` is an `expect abstract class` between `SharedTestCase` and each module's `TestCase`. Its Android actual runs under `RobolectricTestRunner` and stubs connectivity, while the other targets are one-liners, which is what lets Android tests live in `commonTest` too.

| Module     | Command                                |
|------------|----------------------------------------|
| Shared     | `./gradlew clean testSharedAndReport`  |
| App Core   | `./gradlew clean testAppCoreAndReport` |
| Client App | `./gradlew clean testClientAndReport`  |
| Server     | `./gradlew clean testServerAndReport`  |

> [!WARNING]
> Kover verifies a minimum of **90% coverage per module**, and a run below that **fails the build**.
> Mark genuinely untestable code with `@ExcludeFromTesting` rather than listing paths in Gradle. Generated code, `@Serializable` classes and `@Preview` composables are excluded automatically.

### Mock HTTP Engine

Ktor's stock `MockEngine` declares no capabilities, so code that opens a WebSocket, an SSE stream or sets a timeout can't be tested against it.
`TestEngine` declares `HttpTimeoutCapability`, `WebSocketCapability`, `WebSocketExtensionsCapability` and `SSECapability`, and re-runs the response adapter `MockEngine` skips, so typed responses survive the round trip.

On top sit `respondMock`, `badRequest`, `notFound`, `respondSse`, and a hand-rolled `respondWebSocket` that fabricates a session over channels.
The entire push stack, reconnection loops included, is tested with no server and no sockets.

## Accounts & Sessions

A `User` is a person, with a name and an avatar, that other entities can refer to whether or not it can log in.
An `Account` is what lets a user log in: its username, password hash and permissions live in the server's `user_account` table, and its sessions in `user_session`.
The server seeds one admin account with every permission on boot when it doesn't exist yet (`admin`/`admin_password` in development, the `ADMIN_*` values in production).
After that it is an account like any other: the boot leaves it unchanged, and other accounts that can edit accounts can change, disable or reset it.
An account change that would leave no active account able to edit accounts is refused.

Authorization is a matrix: for each `PermissionType`, an account holds the scope each `PermissionAction` is granted in, and an action that isn't listed isn't granted.
Every protected route checks the action it performs, and `PermissionType.actions` is the one table of what can be granted, which draws the account screen and makes the server refuse anything else.

| Permission type                | Actions (`M` = mine, `A` = all)                                                                        |
|--------------------------------|--------------------------------------------------------------------------------------------------------|
| `BUILDING`                     | `READ` M/A, `CREATE` A, `EDIT` M/A, `DELETE` M/A, `LINK` (equipments and materials) M/A, `LINK_USER` A |
| `EQUIPMENT`                    | `READ` M/A, `CREATE` A, `EDIT` M/A, `DELETE` M/A, `LINK_USER` A                                        |
| `MATERIAL`, `ACCOUNT`          | `READ`, `CREATE`, `EDIT`, `DELETE` A                                                                   |
| `TASK`, `TIME_PUNCH`, `FILE`   | `READ`, `CREATE`, `EDIT`, `DELETE` M/A                                                                 |
| `DEVICE_LOCATION`              | `READ` M/A, `CREATE` M, `DELETE` M/A                                                                   |
| `REGISTRY`                     | `READ` M/A                                                                                             |
| `USER`                         | `READ` A, `CREATE` A, `EDIT` M/A, `DELETE` A                                                           |
| `CONFIG`, `TRANSLATION`        | `READ` A, `EDIT` A                                                                                     |
| `PUSH`                         | `SEND` A, `BROADCAST` A                                                                                |
| `NFC`, `DESIGN`, `DEVICE_FILE` | `USE` A                                                                                                |

* **Scopes.** `ALL` covers every row and includes `MINE`. `MINE` covers the rows that hold the account's user (tasks, time punches, device locations, registries, files, the user itself) and the buildings and equipments linked to that user. Reading files in `MINE` also covers every public file.
* **Links grant nothing by themselves.** A building user or equipment user link only says who is in a building or uses an equipment; a permission may use it as its `MINE` scope. Linking users is `ALL` only, since it decides who sees the row.
A link between a building and an equipment or material takes `LINK` on the building and `READ` on the other side.
* **Creating under `MINE`.** An account that reads only its own buildings or equipments is linked to the ones it creates, so it keeps seeing them.
* **Writes.** A write of a row that isn't stored is a `CREATE`, one that deletes it is a `DELETE`, and any other, restoring included, is an `EDIT`. A type without `EDIT`, as device locations, restores with `DELETE`.
* **Fixed floor.** An account always reads its own user and its own account, and changes its own password and PIN, whatever it is granted.
* Creating an account sends a password, so it is an online call that opens no session.
* A user changes their own password from the profile, giving the current one. It is an online call that ends the account's sessions on other devices, which show as expired until they log in again.
* A user can't be deleted while its account is active: disable the account first.
* An account can't change its own permissions or disabled state.

The server filters lists and checks single-item fetches by scope, and the client applies the same rule to its queries.
When a user is linked to a building or an equipment, the server stamps that row and its links again, so the delta sync of the newly linked user receives them.

### Roles

A `Role` is a name, an optional description and a permission matrix, kept in a synced table that every account reads and that accounts with `ACCOUNT` `EDIT` save and delete.
An account stores only its permissions: the role shown on the account screen is the one whose matrix equals them, and `Custom` when none does.
Picking a role copies its matrix into the account, and changing any checkbox afterwards goes back to `Custom`.
Saving asks for a name and a description, warns when the name exists, which confirming overwrites, and when another role holds the same permissions.
The server seeds six roles from `static/roles.json` while its role table is empty: Admin, Manager, Worker, Timekeeper, Auditor and Developer. They are rows like any other and can be overwritten or deleted.

Logging in without a connection is covered in [Offline Login](#offline-login).

### Shared Devices

Several users can log in on the same device, one at a time. What is kept on the device is either shared by all of them or kept per user:

* **Shared by the device**: the database holds one copy of the server data, and every query filters it by the current user's permissions.
* **Per user**: the watermarks of syncs that read only the user's own rows, and list preferences, stored in one encrypted file per list, keyed by user UUID.

### No Auth

It is easier to strip down authentication than to build it.
If you don't need accounts, move the routes and screens into `UnauthenticatedNavigation`, or grant all permissions to the guest account in the `Dependency` graph.

### Tokens & Refresh

Logging in returns a short-lived **access token** and a long-lived **refresh token** that `POST /api/refresh-tokens` trades for a new pair.
Every refresh rotates the refresh token. If a rotation's response fails to arrive, the replaced token stays accepted for a brief grace period, so the client can have the opportunity to recover instead of losing its session.
A replaced token presented after the grace period means two parties hold the same session, so the server deletes that session and both have to log in again.

If the server refuses the refresh token, the session is marked **expired** rather than deleted, so no queued work is lost. A warning joins the status icons in the top bar, asking the user to log out and log in again.
Until then, nothing that needs the session reaches the server: no refresh is attempted, the user's jobs wait without a request, and the push connection stays closed. Logging in again clears it and everything resumes.

### Changing the Password

`POST /api/change-password` takes the session's refresh token, the current password and the new one. A successful change ends the account's sessions on every other device.
Wrong current passwords are counted per session: the one that reaches `ServerConfigs.maxPasswordAttempts` ends the session, so the user has to log in again before trying further. A successful change clears the count.

### Resetting a Password

Accounts hold no email or phone, so a user who forgets their password asks someone who can edit accounts.
`POST /api/reset-password` takes the user's UUID and answers with a generated temporary password, shown once on the account screen and never stored in plain text.
It needs `ACCOUNT` `EDIT`, and is refused on the caller's own account, which changes its password instead. The reset ends every session of the account, clears the lock of its username and notifies the user.

A login with the temporary password opens no session: the server answers `409 Conflict`, and the login screen asks for a new password.
`POST /api/set-password` takes the username, the temporary password and the new one, without a session, and the app then logs in with the new password.
Wrong temporary passwords count as failed logins of the username. Once `ServerConfigs.temporaryPasswordValidity` passes, the temporary password stops working and the password has to be reset again.

### Login Methods

Each account carries the set of ways it may log in, `Account.loginMethods`: with its password, with an NFC Tag, or both, which is the default.
A user with `ACCOUNT` `EDIT` switches them per account, never leaving it without one, and not on its own account. A login with a method the account lacks is refused, online and offline.

### Logging in with an NFC Tag

An account has at most one login tag. `POST /api/create-tag` generates a random secret for it, which the NFC screen writes to the tag together with the user's UUID; the server keeps only its hash.
Creating a tag again replaces the secret, so the previous tag stops working, and `POST /api/remove-tag` removes it, along with the PIN.

Tapping the tag sends `POST /api/login/tag`, which opens a session like a password login does. The tag works on any device and after a logout, until it is replaced or removed.

* **Tiers.** `Account.minTagLoginTier` is the least a tag login asks for: the tag alone, or the tag and a PIN. An account with a PIN set is always asked for it.
* **PIN.** Six digits, set from the profile with `POST /api/pin`. The first PIN needs no proof, and changing or removing it takes the current one. It can't be removed while the tier requires it.
* **Wrong PINs** are counted per account. Reaching `ServerConfigs.maxPinAttempts` refuses every login with the tag until the account logs in with its password, or a user with `ACCOUNT` `EDIT` resets the PIN with `POST /api/reset-pin`, which answers with a temporary one.
* **Another user's session is never replaced.** A tag tapped while a different user is logged in on the device is ignored.
* **Offline**, the tag and its PIN are checked against verifiers stored by the last online login with that tag, under the same rules as [Offline Login](#offline-login). Wrong PINs are counted on the device too, which forgets the tag on the last one.

A tag can also be [registered](#nfc), so a login is only accepted from that chip, and one away from the place of the tag is recorded.

### Offline Login

A user who logged out can log back in without a connection, as long as their session is still on the device. That is the case while the logout hasn't reached the server yet: logging out offline queues it, and the session is only deleted once it runs.

* **It is a local check only.** The password is compared with the verifier stored with the session (see [Cryptography](#cryptography)). It is never stored or queued, so it only reaches the server in an online login.
* **It counts only when the server gives no answer**: no connection, the network disabled or a timeout. The local check starts together with the login request, so its result is ready sooner, but it is discarded once the server answers. A refused login fails whatever the check found, whatever the status, so a changed password or a server error can't be bypassed with what the device remembers.
* **A match cancels the user's pending logout**, so the session they already had carries on and their queued work syncs when the connection returns.
* **It opens no new session.** A session that is [expired](#tokens--refresh) stays expired until the user logs in online.
* **It needs the verifier of the last online login.** An online login or a password change saves the session with a new salt and no verifier, then derives the verifier in the background, in memory only. Until that finishes, a few seconds on slow phones, offline login refuses; if the app closes first, it refuses until the next online login.

### Account Deletion

Disabling an account is a soft delete: the account's `deletedAt` is set and the row stays, so other devices see the change the next time they fetch that account. A disabled account:

* **cannot log in again**. The password still verifies, so this check is the only thing stopping a new session;
* **keeps refreshing the session it already had** until `ServerConfigs.deletedAccountSessionValidity` after the deletion, then the session ends;
* **may only write work created before the deletion**, judged by the request header's UTC. This covers every non-`GET` call, including updating its own user, which needs no permission;
* **cannot read anything** its permissions used to reach, register a device or open a push stream. Its device tokens are deleted;
* **can still read its own account**, and is notified of the change over a push stream it already has open. A device that sees its current user's account disabled signs that user out, keeping the session so the pending work is still sent.

#### Why not revoke the session?

A device that was offline at the moment of deletion would lose the field work it is holding.
Keeping the session alive for a set time and judging each write by when it was created preserves that work. Request headers carry both when a job was created and when it was sent.
The set time bounds how long a lost or stolen device of a disabled account can keep writing. A device offline for longer than that loses its unsent work.

<details>
<summary>Enforcement details and trust assumptions</summary>

* Only `ACCOUNT` `EDIT` may clear an account's `deletedAt` or change its permissions. Otherwise, a disabled account could backdate a write to its own record and lift every restriction.
* Enforcement is served from a permission cache, so it applies on every instance at once, and is written into the access token at the next refresh.
* An instance that has no cached entry for the account loads it from the database instead of trusting the access token, so the restriction holds before any refresh.
* Header timestamps are client-supplied and only bounded against the future, so a tampered client can backdate. It is the same trust assumption as [Clock Trust](#clock-trust).

</details>

# Configuration & Deployment

## Environment

**Clients and build** read signing keys and secrets from an optional `local.properties` in the project root.
Every key falls back to an empty default, so a missing file costs you signed release builds and Sentry reporting, not a working dev environment.

| Purpose           | Keys                                                                                                    |
|-------------------|---------------------------------------------------------------------------------------------------------|
| Android signing   | `android.storeFile`, `android.keyAlias`, `android.keyPassword`, `android.storePassword`                 |
| Mac notarization  | `mac.sign.identity`, `mac.notarization.appleId`, `mac.notarization.teamId`, `mac.notarization.password` |
| Sentry            | `sentryDsn`                                                                                             |
| Web push          | `web.vapidKey`, `web.firebaseConfig`                                                                    |
| Production server | `server.host`                                                                                           |

**The server** reads OS environment variables via `Env.kt`:

| Purpose       | Variables                                                                |
|---------------|--------------------------------------------------------------------------|
| Server        | `DEVELOPMENT`, `SINGLE_INSTANCE`, `PORT`, `SENTRY_DSN`, `CORS_HOSTS`     |
| Admin         | `ADMIN_UUID`, `ADMIN_USERNAME`, `ADMIN_PASSWORD`                         |
| Database      | `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `DB_SSL_MODE` |
| JWT           | `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_SECRET`                               |
| Push          | `GCP_PROJECT_ID`                                                         |
| Rate limiting | `TRUSTED_PROXY_HOPS`                                                     |

Rate limits are keyed on the user of a bearer token that passes JWT verification, so devices sharing a public address each keep their own bucket. A forged or expired token is ignored.
Other calls are keyed on the caller's address: the socket address by default, or the `X-Forwarded-For` entry `TRUSTED_PROXY_HOPS` hops back. Behind a proxy without it, every unauthenticated caller shares one bucket.

Most have no default. What makes `./gradlew :server:run` work with none set is the `localEnv` map in `server/build.gradle.kts`, injected into both the `run` task and every `Test` task:

```properties
DEVELOPMENT=true
ADMIN_UUID=FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF
ADMIN_USERNAME=admin
ADMIN_PASSWORD=admin_password
JWT_ISSUER=jwt_issuer
JWT_AUDIENCE=jwt_audience
JWT_SECRET=jwt_secret
```

> [!WARNING]
> The dev environment belongs to the **Gradle task**, not the code. Launching the fat jar directly starts in production mode and expects a real Postgres, JWT secret and `ADMIN_*` values.

**Production server host**: set `server.host` in `local.properties`, which the build generates into `ServerConfig.HOST`. Dev builds ignore it and use `URL.DEV_HOST`. On the server, list the same host, plus any web app hosts, in `CORS_HOSTS`.

## Development vs Production

The switch is `Env.developmentMode`, from the `DEVELOPMENT` variable.

| Concern               | Development                           | Production                                                       |
|-----------------------|---------------------------------------|------------------------------------------------------------------|
| Database              | In-memory H2, reset on restart        | Postgres                                                         |
| Signal                | `LocalSignal` (in-process)            | `PostgresSignal`, or `LocalSignal` if single                     |
| FCM                   | `NoOpFcmService`                      | `FcmManager`, when fully configured                              |
| JWT                   | HMAC512 with the injected secret      | HMAC512 with the real `JWT_SECRET`                               |
| Telemetry             | Console `ServerLogger`                | Console, plus Sentry if `SENTRY_DSN` is set                      |
| CORS                  | `localhost:8080` and `localhost:8010` | HTTPS only, from `CORS_HOSTS`                                    |
| Future-dated requests | Allowed                               | Rejected                                                         |
| Rate limiting         | Per user, else one shared bucket      | Per user, else per caller address if `TRUSTED_PROXY_HOPS` is set |
| Seeded account        | `admin`/`admin_password`              | The `ADMIN_*` values                                             |
| Seeded entities       | `static/seed.json`                    | None                                                             |

> [!NOTE]
> FCM needs **all** of: production mode, Google Application Default Credentials, and `GCP_PROJECT_ID`.
> If any is missing the server falls back to `NoOpFcmService` instead of failing to boot, so a misconfigured deployment silently delivers over WebSocket and SSE only.
> The service account of those credentials needs the **Firebase Cloud Messaging API Admin** role to subscribe devices to the broadcast topic.
> The `pushFirebase` and `broadcastFirebase` server flags then switch delivery on and off while the server runs.
> The signal, by contrast, follows the database: a Postgres connection factory yields `PostgresSignal` unless `SINGLE_INSTANCE` is set, anything else `LocalSignal`. See [Using Another Database](#using-another-database).

## Server Image

The `server/Dockerfile` is a server image that holds the Java runtime and the fat jar.
Memory is tuned through the standard `JAVA_TOOL_OPTIONS` variable, which the JVM reads on start:

* **Unset**: the JVM sizes itself from the memory the container is given, with the heap at a quarter of it. This is right for a machine with memory to spare.
* **Set**: on a small instance with a fixed memory limit, cap every region explicitly. Otherwise, the regions outside the heap can grow past the limit and the host kills the container without a Java error.

Values for a 512 MB instance with a fraction of a vCPU:

```properties
JAVA_TOOL_OPTIONS=-Xmx220m -Xss512k -XX:MaxMetaspaceSize=112m -XX:ReservedCodeCacheSize=48m -XX:MaxDirectMemorySize=32m -XX:+UseSerialGC -XX:TieredStopAtLevel=1 -XX:+ExitOnOutOfMemoryError -Dfile.encoding=UTF-8
```

| Flag                            | Effect                                                                                |
|---------------------------------|---------------------------------------------------------------------------------------|
| `-Xmx220m`                      | Heap ceiling.                                                                         |
| `-XX:MaxMetaspaceSize=112m`     | Ceiling for loaded classes.                                                           |
| `-XX:ReservedCodeCacheSize=48m` | Ceiling for compiled code.                                                            |
| `-XX:MaxDirectMemorySize=32m`   | Ceiling for off-heap network buffers.                                                 |
| `-Xss512k`                      | Stack size of each thread.                                                            |
| `-XX:+UseSerialGC`              | Single-threaded garbage collector, which adds no threads of its own.                  |
| `-XX:TieredStopAtLevel=1`       | Light compilation only, since full optimisation costs more CPU than a fraction gives. |
| `-XX:+ExitOnOutOfMemoryError`   | Exits on the first out-of-memory error, so the host restarts the server.              |

The four ceilings add up to 412 MB. Thread stacks and the JVM's own memory are outside them, which is what the remaining 100 MB is for.
On a larger instance, raise the ceilings in proportion and drop `-XX:+UseSerialGC` and `-XX:TieredStopAtLevel=1`.

> [!IMPORTANT]
> The flags live on the host, not in the image. An instance started without `JAVA_TOOL_OPTIONS` runs uncapped.

## Self-Hosting

`deploy/compose/docker-compose.yml` runs the whole production backend on one machine with Docker Compose.

| Service    | Image                          | Role                                                                                                 |
|------------|--------------------------------|------------------------------------------------------------------------------------------------------|
| `database` | `postgres:17-alpine`           | Postgres, stored in the `database` volume. Not published outside the compose network.                |
| `server`   | Built from `server/Dockerfile` | The Ktor server in production mode, on port `8080` inside the network.                               |
| `proxy`    | `caddy:2-alpine`               | Listens on `80` and `443`, obtains the HTTPS certificate for `SERVER_HOST` and forwards to `server`. |
| `backup`   | `postgres:17-alpine`           | Runs `backup-scripts/backup.sh`: dumps the database into a folder on a schedule, deletes old dumps.  |

Production clients only speak `https` and `wss`, so the proxy is not optional.
There is no certificate to buy or install: Caddy requests a free one from Let's Encrypt on first start and renews it on its own, as long as the prerequisites below are in place.

### Before You Deploy

You need:

* **A machine with a public address** and Docker installed.
* **A domain pointing at the machine**: an `A` record, and `AAAA` if you use IPv6, for the host you set as `SERVER_HOST`. A connection with a changing address also needs dynamic DNS.
* **Ports `80` and `443` open** in the firewall and at the provider. Let's Encrypt validates the domain through them, so the certificate fails if either is blocked.
* **Your own secrets**: the database password, JWT secret and admin credentials in `.env`.
* **Client distribution**: signing keys, store accounts, and somewhere to host the web build.
* **A Firebase project**, only if you want background push. See [Firebase Setup](#firebase-setup).
* **Off-machine backup storage**: another machine reachable over SSH, a pen drive, or both. The stack itself only writes dumps to the machine's own disk. See [Backups](#backups).

### Deploying

1. **Build the fat jar**: `./gradlew :server:buildFatJar`. The image copies it from `server/build/libs`, so build it on the machine or copy the repository there with the jar in place.
2. **Fill in the environment**: copy `deploy/compose/.env.example` to `deploy/compose/.env`, which is git-ignored, and set the values.

| Variable                                         | Value                                                                              |
|--------------------------------------------------|------------------------------------------------------------------------------------|
| `SERVER_HOST`                                    | Your domain, without scheme.                                                       |
| `DB_PASSWORD`                                    | Password for the bundled Postgres. `openssl rand -hex 32`                          |
| `JWT_SECRET`                                     | Token signing secret. `openssl rand -base64 64`                                    |
| `ADMIN_UUID`, `ADMIN_USERNAME`, `ADMIN_PASSWORD` | The seeded admin account. `uuidgen` for the uuid.                                  |
| `CORS_HOSTS`                                     | Optional, defaults to `SERVER_HOST`. Add the web app's host if it lives elsewhere. |
| `DB_NAME`, `DB_USER`                             | Optional, default to `appbuilder`.                                                 |
| `JWT_ISSUER`, `JWT_AUDIENCE`                     | Optional, default to `SERVER_HOST`.                                                |
| `SENTRY_DSN`                                     | Optional.                                                                          |
| `JAVA_TOOL_OPTIONS`                              | Optional JVM flags. See [Server Image](#server-image).                             |
| `BACKUP_DIR`                                     | Optional, defaults to `deploy/compose/backups`.                                    |
| `BACKUP_INTERVAL_HOURS`, `BACKUP_KEEP_DAYS`      | Optional, default to `24` and `7`.                                                 |

3. **Start it**: `docker compose -f deploy/compose/docker-compose.yml up -d --build`. The server creates its tables on first boot.
4. **Build the clients** with `server.host` in `local.properties` set to the same `SERVER_HOST`. See [Versioning & Release Builds](#versioning--release-builds).

To update, pull the code, rebuild the fat jar and run the same `up -d --build` command. `docker compose -f deploy/compose/docker-compose.yml logs -f server` follows the server log.

The compose file fixes the rest of the [Environment](#environment) for this layout: `SINGLE_INSTANCE=true` because there is one server container, `TRUSTED_PROXY_HOPS=1` because Caddy is the only proxy, and `DB_SSL_MODE=disable` because the database is only reachable inside the compose network.

> [!NOTE]
> The stack does not serve the web client and does not configure FCM. Host the `wasmJsBrowserDistribution` output on any static host and list it in `CORS_HOSTS`.
> Without Google credentials the server delivers push over WebSocket and SSE only.

### Backups

The `backup` service runs `deploy/compose/backup-scripts/backup.sh`, which calls `pg_dump` when the service starts and every `BACKUP_INTERVAL_HOURS` after that, writing `<database>-<date>-<time>.dump` files into `BACKUP_DIR` and deleting those older than `BACKUP_KEEP_DAYS`.
`docker compose -f deploy/compose/docker-compose.yml logs backup` shows whether each run succeeded.

The dumps sit on the same disk as the database and hold all of its data unencrypted, password hashes included. Copy the dumps off the machine with the scripts below, and protect the copies like the database itself.

The scripts in `deploy/compose/backup-scripts/` copy and restore the dumps:

| Script                      | Runs on            | What it does                                                                                                                                                                        |
|-----------------------------|--------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `restore.sh <file>`         | The server machine | Asks for confirmation, stops `server`, saves the current database as a `<database>-pre-restore-<date>-<time>.dump`, restores the dump in one transaction and starts `server` again. |
| `restore-from-local.sh`     | The server machine | Lists the dumps in `BACKUP_DIR` newest first and restores the chosen one with `restore.sh`.                                                                                         |
| `backup-to-pen.sh [dev]`    | The server machine | Mounts the pen drive partition (default `/dev/sda1`), copies the dumps to `appbuilder-backups/` on it, compares each copy with its original and unmounts it.                        |
| `restore-from-pen.sh [dev]` | The server machine | Mounts the pen drive, lists its dumps newest first, restores the chosen one with `restore.sh` and unmounts it.                                                                      |
| `pull-backups.sh`           | The backup machine | Copies new dumps from the server over SSH and deletes local ones older than `KEEP_DAYS` (default `30`). Fails when no local dump is newer than two days.                            |
| `restore-from-machine.sh`   | The backup machine | Lists the local dumps, copies the chosen one to the server and restores it there with `restore.sh`.                                                                                 |

The server machine scripts need a user in the `docker` group with `sudo` for mounting. The pen scripts refuse a partition on the disk the system runs from, and the drive keeps older dumps than the server does.

The backup machine scripts read `BACKUP_SSH_HOST`, the repository path on the server and `LOCAL_DIR` from a `backup-machine.env` next to them, copied from `backup-machine.env.example`, then from the environment or their defaults. Copy them to the backup machine, give it key-based SSH login to the server, and pull once a day from cron:

```shell
ssh-copy-id BACKUP_SSH_HOST
crontab -e
# 0 4 * * * /path/to/pull-backups.sh >> "$HOME/appbuilder-pull.log" 2>&1
```

The backup machine pulls rather than the server pushing, so the server holds no login to the backup machine and cannot delete its copies.

### Risks

A managed host takes care of backups, patching and availability. Self-hosting trades that for control and lower cost, and leaves these with you:

* **Data loss.** Everything lives in the `database` volume on one disk. The `backup` service covers a mistaken `docker compose down -v`, but its dumps are on the same disk, so a disk failure loses both unless you copy them off the machine with `pull-backups.sh` or `backup-to-pen.sh`.
* **Security patching.** The OS, Docker, and the Postgres and Caddy images only get fixes when you update them. The server is public, so it is scanned and probed constantly.
* **Secrets in a plain file.** Anyone who can read `.env` or get onto the machine has the database password and the JWT secret, and the JWT secret is enough to forge a login for any user. Restrict SSH to keys.
* **Single point of failure.** A crash, a reboot, or a power or internet outage takes the service down. Clients keep working offline and sync afterwards, but login and push stop.
* **No monitoring.** Nothing reports that the server is down or the disk is full unless you add it. `SENTRY_DSN` covers application errors only.
* **Home exposure.** Hosting at home makes your home address public and brings attack traffic onto your own network.
* **Legal responsibility.** The server stores accounts, time punches and device locations. With other people using it, you are responsible for that personal data under laws such as GDPR, breaches included.

## Firebase Setup

Only needed for end-to-end FCM delivery. WebSocket and SSE work without any Firebase project.
The commands assume the [Firebase CLI](https://firebase.google.com/docs/cli) is installed and logged in (`firebase login`).

1. Create or reuse a Firebase project and register one app per platform: `firebase apps:create ANDROID <appId>`, `firebase apps:create IOS <appId>`, `firebase apps:create WEB "<appName>"`.
2. **Android**: save `firebase apps:sdkconfig ANDROID <appId>` as `clientApp/google-services.json`.
3. **iOS**: save `firebase apps:sdkconfig IOS <appId>` as `iosApp/iosApp/GoogleService-Info.plist`. Then in Xcode, open `iosApp/iosApp.xcworkspace` → `iosApp` target → **Signing & Capabilities** → pick a Team → **+ Capability** → **Push Notifications**.
Adding the capability registers it on the App ID and wires the existing `iosApp.entitlements` through the `CODE_SIGN_ENTITLEMENTS` build setting.
`Info.plist` already declares `UIBackgroundModes: remote-notification`, which silent payloads need to reach a backgrounded app. Visible payloads are rendered by iOS itself from the APNs `alert` field and don't need it.
4. **Web**: set `firebase apps:sdkconfig WEB <appId>`, minified to one line, as `web.firebaseConfig` in `local.properties`. Then generate a VAPID key in Firebase Console → Project Settings → Cloud Messaging → Web configuration → **Generate key pair** (there is no CLI for this) and set it as `web.vapidKey`.

## Versioning & Release Builds

Bump every version in one command:

```shell
./gradlew bumpVersion [-PnewVersion=x.y.z] [-PnewCode=x] [-PnewServerVersion=x.y.z]
```

`newVersion` without `newCode` adds 1 to the current code, since the [minimum app version](#minimum-app-version) compares it.
It updates `appVersion`, `appVersionNumber` and `appServerVersion` in `build-logic/convention/src/main/kotlin/Shared.kt`, and `MARKETING_VERSION` and `CURRENT_PROJECT_VERSION` in `iosApp/iosApp.xcodeproj/project.pbxproj`.

| Target  | Command                                                           |
|---------|-------------------------------------------------------------------|
| iOS     | Xcode archive                                                     |
| Android | `./gradlew clean :clientApp:bundleRelease`                        |
| macOS   | `./gradlew clean :clientApp:notarizeDmg --no-configuration-cache` |
| Windows | `./gradlew clean :clientApp:packageMsi`                           |
| Linux   | `./gradlew clean :clientApp:packageDeb`                           |
| Web     | `./gradlew clean :clientApp:wasmJsBrowserDistribution`            |
| Server  | `./gradlew :server:buildFatJar`                                   |

Always module-qualify tasks: several modules share the same unqualified task names.

### Minimum App Version

`ServerConfigs.minClientVersion` is the number of the oldest app version the server answers. Any request with a smaller `X-App-Version-Number` is refused with **426 Upgrade Required**, carrying the update link of the app's operating system (`X-Update-Link`).

* **The whole app is blocked.** The refusal sets `RequiredUpdate`, which turns `Application.State` to `UPDATE_REQUIRED`: `UpdateRequiredScreen` replaces the navigation, and no request is sent until the app starts again.
* **Queued jobs are kept.** The scheduler pauses, and a job the server refused for the version goes back to `PENDING` without spending an attempt.
* **The button** opens the update link, one `ServerConfigs.updateLink*` per platform, and is hidden when it is empty. On the web it reloads the page, and the `Cache-Control: no-cache` header in `firebase.json` makes the browser check for the new version.
* **What can be saved**: a minimum version no newer than the app saving it, and links that are empty or an `https` web address. The Configs screen and the server apply the same check.
* A request without an app version number is answered. A browser can't add headers to a WebSocket, but the ticket it needs is requested over HTTP, which is checked.
* A device that is offline isn't checked until it reconnects.

> [!WARNING]
> Raise the minimum only once the new version can be downloaded on every platform.

# Noteworthy Code

Most of this repository is scaffolding for the app it builds, but some pieces are self-contained enough to publish as standalone libraries, or drop into another Kotlin project with little more than a package rename.
They follow the [platform convention](#platform-specific-code), which is why they travel well.

| Piece                                             | Where                                                               | In one line                                                                    |
|---------------------------------------------------|---------------------------------------------------------------------|--------------------------------------------------------------------------------|
| [Offline job scheduler](#offline-engine)          | `appCore/.../domain/scheduler/`                                     | Persistent job queue with chains, backoff, gating and startup recovery.        |
| [Clock trust service](#clock-trust)               | `appCore/.../domain/clock/`                                         | Can the device clock be trusted? Needed by any last-write-wins offline system. |
| [Push suite](#push-notifications)                 | `appCore/.../domain/push/` · `server/.../domain/push/`              | FCM, WebSocket and SSE as one de-duplicated stream.                            |
| [Instance signaling](#multi-instance-scaling)     | `server/.../data/signal/`                                           | Cross-instance wake-ups over Postgres `LISTEN`/`NOTIFY`.                       |
| [MVI Store](#store)                               | `appCore/.../ui/store/Store.kt`                                     | MVI in one file, with keyed jobs and subscription-aware collection.            |
| [Router & scenes](#navigation)                    | `appCore/.../ui/navigation/`                                        | Named backstack strategies and adaptive split layouts.                         |
| [Translation pipeline](#translations)             | `appCore/.../domain/translation/` · `design/.../ui/Translations.kt` | Server-stored, editable, reactive, with a bundled fallback.                    |
| [Permission manager](#permissions)                | `appCore/.../ui/permission/`                                        | Flag-aware, deduplicated permission requests.                                  |
| [Flags & configs](#feature-flags--remote-configs) | `shared/.../core/config/`                                           | Typed, shared, hot-reloaded toggles with no third-party service.               |
| [Test harness](#testing)                          | `sharedTest/.../test/SharedTestCase.kt`                             | Unit, Compose UI and Ktor server tests from `commonTest`.                      |
| [Mock HTTP engine](#mock-http-engine)             | `sharedTest/.../data/http/MockHttp.kt`                              | A `MockEngine` that supports WebSocket, SSE and timeouts.                      |
| [Audio](#audio)                                   | `appCore/.../core/media/MusicPlayer.kt` · `SoundEffects.kt`         | Playlist playback paused with the app, and short sounds played from memory.    |
| [Camera](#camera)                                 | `appCore/.../core/media/Camera.kt`                                  | Preview, photo and video capture, with per-call results.                       |
| [NFC](#nfc)                                       | `appCore/.../core/nfc/NfcController.kt`                             | NDEF read and write, including tags delivered while backgrounded.              |
| [Device location](#device-location)               | `appCore/.../core/devicelocation/`                                  | Location fixes answered instantly from a warm cache.                           |
| [Cryptography](#cryptography)                     | `appCore/.../core/security/Cryptography.kt`                         | Encryption backed by real platform keystores.                                  |
| [Persisted storage](#persisted-storage)           | `appCore/.../data/storage/`                                         | Typed JSON files, optionally encrypted and cached.                             |
| [HTTP stack](#http-stack)                         | `appCore/.../data/http/` · `shared/.../data/http/`                  | A Ktor client whose interceptor ordering is load-bearing.                      |
| [Telemetry hub](#telemetry-hub)                   | `shared/.../core/telemetry/`                                        | One logging API over pluggable engines.                                        |

`...` stands for `src/commonMain/kotlin/com/app/builder` or `src/main/kotlin/com/app/builder` on the server.

## Honourable Mentions

* **`Dispatcher`**: mutable `Main`/`Default`/`IO`, the one change that lets the whole codebase run on a test dispatcher without injecting scopes everywhere.
* **`StateHolder`**: a value read synchronously, observed as a `StateFlow`, mutated atomically and reset to a default. The base of the flags, configs and caches, and why tests can reset them all.
* **`LazyData`**: a suspending `lazy {}`, computed exactly once no matter how many coroutines race for it. It is what lets `Application` and every `TestCase` declare a full dependency graph that is only built by the code that touches it.
* **`loop`**: a suspending interval loop, so polling code stops open-coding `while (true) { …; delay() }` and stays cancellable.
* **`platform`**: OS, version, brand and model as one data object, for request headers and platform branching.
* **No-op implementations**: `NoOpRouter`, `NoOpJobFactory`, `NoOpTranslationStore`, `NoOpSqlDriver`, `NoOpHttpClientEngine`, `NoOpFcmService`. Optional subsystems without nullability spreading through their callers.
* **`build-logic`**: convention plugins for target configuration and the desktop packaging and notarization pipeline, plus `bumpVersion`. Kover verification is driven by `@ExcludeFromTesting` instead of Gradle path lists.

# Reference

## API Routes

Every route shares a global rate limit; those marked *rate-limited* have a stricter one.
Every route refuses an app older than the [minimum version](#minimum-app-version) with `426`.
Most groups are also gated by a `ServerFlags` flag, checked on every request; the flags/configs and `Registry` routes are installed unconditionally.
Paths come from the shared `URL` registry.

| Method & Path                                              | Purpose                                                 | Auth                                   | Flag                                     |
|------------------------------------------------------------|---------------------------------------------------------|----------------------------------------|------------------------------------------|
| `GET /`                                                    | Liveness text                                           | —                                      | —                                        |
| `HEAD /api/probe`                                          | Health check                                            | — (rate-limited)                       | `probe`                                  |
| `GET /api/clientflags` · `/api/clientconfigs`              | Serve client flags/configs                              | —                                      | —                                        |
| `POST /api/clientflags` · `/api/clientconfigs`             | Update client flags/configs                             | JWT, `CONFIG` `EDIT`                   | —                                        |
| `GET`/`POST /api/serverflags` · `/api/serverconfigs`       | Read/update server flags/configs                        | JWT, `CONFIG` `READ`/`EDIT`            | —                                        |
| `GET /api/registry`                                        | Delta-sync the request audit log (*2)                   | JWT, `REGISTRY` `READ` by scope        | —                                        |
| `GET /api/translations`                                    | Serve translations                                      | —                                      | `translations`                           |
| `POST /api/translations`                                   | Update the value of a translation                       | JWT, `TRANSLATION` `EDIT`              | `translations`                           |
| `POST /api/register`                                       | Create an account for a user                            | JWT, `ACCOUNT` `CREATE`                | `authentication`                         |
| `POST /api/login`                                          | Log in                                                  | —                                      | `authentication`                         |
| `POST /api/logout` · `/api/refresh-tokens`                 | Log out / rotate tokens                                 | Refresh token                          | `authentication`                         |
| `POST /api/change-password`                                | Change the account's password                           | Refresh token, current password        | `authentication`                         |
| `POST /api/reset-password`                                 | Replace another account's password with a temporary one | JWT, `ACCOUNT` `EDIT`, not itself      | `authentication`                         |
| `POST /api/set-password`                                   | Replace a temporary password                            | Username, temporary password           | `authentication`                         |
| `POST /api/login/tag`                                      | Log in with an NFC Tag                                  | Tag secret, PIN when required          | `authentication`                         |
| `POST /api/create-tag`                                     | Create or replace the login tag of an account           | JWT, `ACCOUNT` `EDIT`                  | `authentication`                         |
| `POST /api/remove-tag`                                     | Remove the login tag of an account and its PIN          | JWT, its own or `ACCOUNT` `EDIT`       | `authentication`                         |
| `POST /api/pin`                                            | Set, change or remove the account's PIN                 | Refresh token, current PIN when set    | `authentication`                         |
| `POST /api/reset-pin`                                      | Replace another account's PIN with a temporary one      | JWT, `ACCOUNT` `EDIT`, not itself      | `authentication`                         |
| `GET (SSE) /api/broadcast`                                 | Broadcast stream                                        | — (rate-limited)                       | `broadcastStream`                        |
| `POST /api/broadcast/subscribe`                            | FCM topic subscribe                                     | — (rate-limited)                       | `broadcastFirebase`                      |
| `POST /api/broadcast`                                      | Send a broadcast                                        | JWT, `PUSH` `BROADCAST`                | `broadcastStream` or `broadcastFirebase` |
| `POST /api/device-tokens`                                  | Register a Firebase installation ID                     | JWT, account not deleted               | `pushFirebase`                           |
| `GET`/`POST /api/notification-preferences`                 | Read/update the user's notification preferences         | JWT                                    | `pushSocket` or `pushFirebase`           |
| `POST /api/tickets`                                        | Mint a WebSocket ticket                                 | JWT, account not deleted               | `pushSocket`                             |
| `WS /api/push`                                             | Push connection; inbound frames are acknowledgements    | Ticket                                 | `pushSocket`                             |
| `POST /api/push`                                           | Send a targeted push                                    | JWT, `PUSH` `SEND`                     | `pushSocket` or `pushFirebase`           |
| `GET /api/users`                                           | Delta-sync users                                        | JWT, `USER` `READ`                     | `users`                                  |
| `GET /api/users/{uuid}`                                    | Fetch one user (*2)                                     | JWT, itself or `USER` `READ`           | `users`                                  |
| `POST /api/users`                                          | Upsert a user (*1)                                      | JWT, `USER` action by scope            | `users`                                  |
| `GET /api/accounts/{userUuid}`                             | Fetch one account (*2)                                  | JWT, its own or `ACCOUNT` `READ`       | `users`                                  |
| `POST /api/accounts`                                       | Update an account's username, permissions or state (*4) | JWT, `ACCOUNT` action                  | `users`                                  |
| `GET /api/roles` · `/api/roles/{uuid}`                     | Delta-sync roles / fetch one                            | JWT                                    | `accounts`                               |
| `POST /api/roles`                                          | Save or delete a role                                   | JWT, `ACCOUNT` `EDIT`                  | `accounts`                               |
| `GET /api/device-location` · `/api/device-location/{uuid}` | Delta-sync device locations / fetch one (*2)            | JWT, `DEVICE_LOCATION` `READ` by scope | `deviceLocations`                        |
| `POST /api/device-location`                                | Report a device location fix (*2)                       | JWT, `DEVICE_LOCATION` action by scope | `deviceLocations`                        |
| `GET /api/time-punches` · `/api/time-punches/{uuid}`       | Delta-sync time punches / fetch one (*2)                | JWT, `TIME_PUNCH` `READ` by scope      | `timePunches`                            |
| `POST /api/time-punches`                                   | Upsert a time punch (*2)                                | JWT, `TIME_PUNCH` action by scope      | `timePunches`                            |
| `GET /api/registered-code` · `/api/registered-code/{uuid}` | Delta-sync registered codes / fetch one                 | JWT                                    | `registeredCodes`                        |
| `POST /api/registered-code`                                | Register or unregister a code (*5)                      | JWT, `NFC` `USE`                       | `registeredCodes`                        |
| `GET /api/files` · `/api/files/{uuid}`                     | Delta-sync file metadata / fetch one (*3)               | JWT, `FILE` `READ` by scope            | `files`                                  |
| `GET /api/files/{uuid}/content`                            | Download the content of a file (*3)                     | JWT, `FILE` `READ` by scope            | `files`                                  |
| `POST /api/files`                                          | Upsert a file, with its content when it is new (*3)     | JWT, `FILE` action by scope            | `files`                                  |
| `GET /api/[entity]` · `/api/[entity]/{uuid}`               | Delta-sync a entity / fetch one                         | JWT, `ENTITY` `READ` by scope          | Feature flag                             |
| `POST /api/[entity]`                                       | Upsert a feature entity                                 | JWT, `ENTITY` action by scope          | Feature flag                             |

(*1) `CREATE`, `EDIT` and `DELETE` on `USER` cover any user, and `EDIT` in the `MINE` scope only the account's own, keeping its stored `deletedAt`. Deleting a user with an active account is refused.
Disabled accounts are narrowed further, see [Account Deletion](#account-deletion).

(*2) The [scopes](#accounts--sessions): an action in the `ALL` scope covers every user's rows, and one in the `MINE` scope only the account's own. An account always fetches its own user and account.
A row sent again unchanged counts as a `CREATE`.

(*3) A file is sent as JSON, or with its content as `multipart/form-data`: the JSON in the first part, the bytes in the second. A new file must come with its content, and a later change sends only the JSON.
The device sets `checksum`, the SHA-256 of the content, and the server sets `size`. Content that is missing or doesn't match is refused with `400` and changes nothing, and content the server already has is ignored.
Replacing the content takes `EDIT`, with the new `checksum` and the new content in the same request.
The content of a deleted file can't be downloaded, and stays stored until the [tombstone](#tombstones) is purged.

(*4) A user can change neither the permissions nor the disabled state of its own account. Such a request is refused with `403`.

(*5) Writing a registered code takes `USE` on the permission of its kind of code, `NFC` for a tag, and also `ACCOUNT` `EDIT` when it logs in to an account. Registering a code replaces its earlier registration.

## Platform Implementations

Declarations that resolve to a distinct implementation per source set:

| Declaration                | What it does                                                    |
|----------------------------|-----------------------------------------------------------------|
| `SqlDriver`                | SQLDelight async database driver                                |
| `HttpClientEngine`         | Ktor HTTP engine                                                |
| `NetworkClientEngine`      | Ktor engine for the design module's image loader                |
| `Network`                  | Connectivity check plus a `Flow<Boolean>` of changes            |
| `File`                     | Reading, saving, listing, opening and exporting files           |
| `FilePicker`               | The system's file picker                                        |
| `AppPath`                  | Absolute data and cache directory paths                         |
| `Development`              | Debug mode flag                                                 |
| `Cryptography`             | Encrypt, decrypt, hash and key derivation                       |
| `PlatformLogger`           | `TelemetryEngine` writing to the native console                 |
| `MusicPlayer`              | Platform music player                                           |
| `SoundEffects`             | Platform player of short in-memory sounds                       |
| `Camera` / `CameraPreview` | Platform camera controller and preview surface                  |
| `NfcController`            | Platform NFC reader/writer and its lifecycle                    |
| `DeviceLocationProvider`   | Platform location capture                                       |
| `Locale`                   | System language and a `Flow` of locale changes                  |
| `LocalDateTime`            | Locale-aware date and time formatting in the device's time zone |
| `Clock`                    | Emits when the OS reports a system clock change                 |
| `NotificationProvider`     | Renders a push payload as a native notification                 |
| `Lifecycle`                | Foreground/background callbacks                                 |
| `PermissionManager`        | Platform permission manager                                     |
| `Platform`                 | OS name, version, brand and model                               |
| `Dispatcher`               | The IO `CoroutineDispatcher`                                    |
| `VerticalScrollBar`        | Styled scrollbar for a `LazyList`                               |
| `WebPage`                  | Web page with opt-in JavaScript and navigation limited by host  |
| `PlatformTestCase`         | Platform-specific test setup                                    |

## Package Index

<details>
<summary>Every package, across all modules</summary>

**core**

* **config**: Remote configs with containers for feature flags and configurations.
* **flow**: Coroutine dispatchers and suspending primitives.
* **locale**: Localization and date/time formatting.
* **platform**: OS-specific APIs.
* **media**: Media implementations.
* **devicelocation**: Device location capture.
* **nfc**: NFC reading and writing.
* **security**: Cryptography and UUID utilities.
* **telemetry**: Logging and crash reporting.

**data**

* **device**: Device-specific code.
* **http**: `Ktor` configuration and network logic.
* **serializer**: JSON parsing and serialization.
* **database**: `SQLDelight` or `Exposed` implementations, tables and drivers.
* **resource**: Resource index.
* **signal**: Cross-instance signaling for push delivery.
* **storage**: File system access.
* **theme**: Runtime theme overrides.
* **translation**: Translation tools.

**domain** (each domain model sits in the package of its feature, `EntityType` at the package root)

* **clock**: Clock services.
* **deeplink**: Deep link dispatch.
* **push**: Broadcast and push services.
* **nfc**: NFC tag interpretation.
* **scheduler**: The offline job scheduler.
* **translation**: Translation service.
* **gateway**: Per-feature use cases, repositories and their gateway implementation.
* **usecase**: Server business workflows.
* **permission**: Per-user permission tracking.
* **route**: Server routing endpoints.

**ui**

* **core**: Building blocks like `Text` or `Button`.
* **component**: Composite components.
* **lifecycle**: Platform-aware lifecycle observers.
* **push**: Push composables.
* **media**: Media composables.
* **devicelocation**: Device location composables.
* **nfc**: NFC composables.
* **modifier**: Modifier extensions.
* **navigation**: Routing logic.
* **permission**: System permissions management.
* **screen**: The `Screen` wrapper every screen is built on.
* **store**: The MVI `Store` base class.
* **web**: Web page composable.
* **showcase**: The design system catalog.

**test**: Testing suites, fake data and annotations.

</details>

## Module Index

<details>
<summary>Shared</summary>

**core**

* **config**: `ClientFlags`, `ClientConfigs`, `ServerFlags`, `ServerConfigs`.
* **coroutine**
    * `Dispatcher`: `Main`, `Default` and `IO` as mutable properties so tests can substitute them.
    * `LazyData`: Suspending, mutex-protected, compute-once lazy loader.
    * `StateHolder`: Synchronous, observable, atomically mutable value with a restorable default.
    * `Retry`: Repeats a failing suspending block with a growing, capped and randomly spread wait.
* **kotlin**
    * `Enum`: Case-insensitive lookup of an enum entry by name.
    * `Collection`: Adds an element to a list or removes it when present.
    * `Pattern`: Regex and pattern matching helpers.
* **locale**
    * `DateTime`: Time utilities, e.g. the current time in UTC/ISO 8601.
    * `LocalDateTime`: Locale-aware formatting.
    * `Language`: The language selected for the app.
* **platform**
    * `Platform`: Sealed snapshot of the current execution environment.
    * `Loop`: Suspending, non-blocking polling loop.
    * `System`: Environment variables and system properties.
* **location**
    * `Distance`: Distance between two places over the surface of the Earth.
    * `Coordinates`: Latitude and longitude range checks and rounding.
* **security**
    * `Uuid`: UUID generation via the best available platform algorithm.
    * `ConstantTime`: String comparison in a time that does not depend on where the strings differ.
* **telemetry**
    * `TelemetryEngine`: Interface implemented by every logging backend.
    * `Telemetry`: Hub dispatching logs, errors and feedback to every engine.
    * `Console`: In-memory circular log buffer engine.
    * `SentryLogger`: Sentry engine.

**data**

* **http**
    * `Header`, `Query`, `URL`: Sealed registries of header keys, query keys and endpoints.
    * `HttpRequest`: An HTTP request with its metadata.
* **serializer**
    * `Json`: Encoding/decoding helpers.

**domain**: Every domain model, `@Serializable` and sent over the wire as-is, each in the package of its feature.

* `EntityType`: Every syncable entity. The offline engine, permission map and push payloads key off it.
* `PermissionType`, `PermissionAction`, `PermissionScope`: the actions an account is granted on a permission type, each in a scope, forming its `Permissions` map.
* `User`, `Account`, `UserCredentials`, `RegistrationForm`, `PasswordChange`, `Authentication`, `BearerToken`: People, their accounts and permissions, login and password change input and tokens.
* `LoginMethod`, `TagLoginTier`, `TagLogin`, `PinChange`, `PinFailure`, `PasswordFailure`, `TemporaryPasswordChange`: The ways an account logs in, the tag login and PIN bodies, and why a PIN or password was refused.
* `DeviceToken`: A registered Firebase installation ID.
* `PushPayload`: The push envelope for WebSocket, SSE and FCM alike.
* `Registry`: A request audit entry.
* `DeviceLocation`: A captured location fix.
* `TimePunch`: A point in time at which a user punched the clock, with its source and warning.
* `RegisteredCode`, `RegisteredCodeCheck`: A registered physical code, such as an NFC Tag, and the check of a code against the registered ones.
* `NotificationPreference`: A user's choice of whether the notifications of an entity type are shown.
* `Translation`: A `languageIso`/`key`/`value` triple with its `modifiedAt`.
* Sample feature entities.

**test**: Annotations that exclude code from coverage.

**root**: `AndroidExtensions`, `AppleExtensions`.

</details>

<details>
<summary>Shared Test</summary>

**core**

* **locale** `MockClock`: A `Clock` driven by the test scheduler's virtual time.
* **telemetry** `MockLogger`: A mock `TelemetryEngine`.

**data**

* **http** `MockHttp`: `TestEngine`, a Ktor `MockEngine`, plus response helpers.

**ui**

* **lifecycle** `OverridableLifecycleOwner`: A `LifecycleOwner` that can be set to any state.

**test**

* `FakeData`: Fake data for tests.
* `SharedTestCase`: The hermetic harness for unit, UI and server tests.
* `PlatformTestCase`: Extends `SharedTestCase` with platform-specific setup.
* `FakeAndroidKeyStore` / `FakeKeychain` / `FakeDesktopKeyStore`: In-memory Android KeyStore, Apple Keychain and desktop keystore fakes.
* `SecretKey`: Makes the secret key fail to load, for tests of the failure path.
* `Extensions`: Test helper extensions.

</details>

<details>
<summary>Design</summary>

**data**

* **http** `createNetworkEngine`: Engine factory for the module's own `HttpClient`, used by `ImageLoader`.
* **theme** `ThemeCache`, `CustomTheme`, `ThemeMode`: The runtime theme overrides.
* **translation** `TranslationCache`: The translation cache.

**ui**

* `Colors`, `Typography`, `Shapes`: `LocalColorScheme` (light and dark), `LocalTypography`, `LocalShapes`.
* `Translations`: Composable helpers over `TranslationCache`. Provides `LocalTranslationState`.
* `DateTime`: Composable date-time formatting that follows the selected language.
* `Theme`: The app theme. Also provides `LocalSplitScreen` and registers the image loader.
* `Preview`: Applies the theme for accurate previews.
* **core**, **component**, **feature**, **showcase**: See [Design System & Showcase](#design-system--showcase).

</details>

<details>
<summary>App Core</summary>

**core**

* **media**: `Camera`, `MusicPlayer`, `SoundEffects`.
* **devicelocation**: `DeviceLocationProvider`, `DeviceLocation`.
* **nfc**: `NfcController`, `NfcTag`, `TagProvider`.
* **locale**
    * `Language`: The default language and a `Flow` of the app language.
    * `Locale`: System language and a `Flow` of locale changes.
    * `Clock`: System clock change observer.
* **platform**
    * `Development`: Development mode flag.
    * `AppPath`: `appDataPath` and `appCachePath`.
* **security**
    * `Cryptography`: Encrypt/decrypt, hashing and key derivation.
    * `Keychain`: OS secret store holding the keystore password.
* **telemetry** `PlatformLogger`: Native console engine.

**domain**

* **clock** `ClockService`: Clock trust, implemented by `ClockManager`.
* **deeplink** `DeepLink`: Sealed deep link intents. One is pending at a time, until the client's navigation consumes it to rebuild the backstack.
* **push**
    * `BroadcastService` / `PushService`: Listen for broadcast and user pushes. Implemented by `BroadcastManager` and `PushManager`.
    * `PushProvider`: Collects the push token, deduplicates and dispatches payloads, triggers notifications, turns taps into `DeepLink`s.
    * `NotificationProvider`: Renders a payload as a native notification.
* **scheduler**
    * `Job`, `JobResult`: The unit of work and its outcome.
    * `JobFactory`: Turns jobs into executable actions. `NoOpJobFactory` is the fallback.
    * `JobStore`: Persistence contract. `LocalJobStore` is the in-memory fallback.
    * `Scheduler`: Dispatch orchestration, implemented by `JobScheduler`.
* **translation**
    * `TranslationStore`: Persistence contract. `NoOpTranslationStore` is the fallback.
    * `TranslationService`: Monitors locale and translations, implemented by `TranslationManager`.

**data**

* **device** `Device`: Generates and fetches the installation uuid.
* **http**
    * **plugin**: Ktor plugins.
    * `HttpClientFactory`, `HttpClientEngine`, `NoOpHttpClientEngine` (204 for everything).
    * `Network`: Network status helpers.
    * `RequiredUpdate`: The update asked for by a server that refused the app version.
    * `Http`, `HttpResult`: Type-safe requests returning a sealed `Success`/`Error`.
    * `MultipartContent`: The request body that sends a JSON and a content together.
* **database**: `SqlDriver`, `NoOpSqlDriver`, `SqlIO` query helpers.
* **storage**
    * `File`: File models and file functions, with what the platforms with a file system share.
    * `PlatformFile`: The part of the file functions that depends on the platform.
    * `JsonFile`: Typed file with optional encryption and cache.
    * `CoreFile`: Index of the module's files.

**ui**

* **devicelocation**, **media**, **nfc**: Composable providers with registered lifecycles, plus `CameraPreview`.
* **file** `FilePicker`: Remembers a function that opens the system's file picker.
* **lifecycle** `Lifecycle`: Foreground/background callbacks with an optional recomposition key.
* **modifier**: `PointerListener` (taps and clicks), `KeyListener` (keys and key sequences).
* **navigation**: `Router`, `Navigator`, `NoOpRouter`, `Routing` (provides `LocalRouter`), and **scene** strategies like `ListDetailScene`.
* **push** `Push`: Lifecycle registers for the push and broadcast managers.
* **permission** `PermissionManager`: Checks and requests `Permission`s. Provides `LocalPermissionManager`.
* **screen** `Screen`: Foundational wrapper. Provides `LocalScaffold`.
* **store** `Store`: The MVI base class.
* **web** `WebPage`: Shows a web page, with opt-in JavaScript and navigation limited by host.
* `AppCore`: Wraps content in every provider the module owns, so an app opts in with one call.

**root**

* `App`: Id, name and version of the consuming app.
* `KInitializer`: Android startup initializer capturing `applicationContext`.

</details>

<details>
<summary>Client App</summary>

**data**

* **database**: **adapter** type adapters, `DatabaseFactory` (builds `AppDatabase`), `Database` schema aliases and helpers.
* **resource**: `AudioResource`, `ImageResource`, `JsonResource`, `ResourceLoader`.
* **storage**: `Files` (every app file), the `AppFile` index and the `AppDirectory` index.

**domain**

* **push** `PayloadService` / `PayloadManager`: Collects payloads from `PushProvider` and routes them.
* **nfc** `TagService` / `TagManager`: Collects tags from `TagProvider` and acts on their `NfcRecord`s.
* **scheduler**: `JobProvider` (implements `JobFactory`), `JobSchedulerStore` (implements `JobStore`), `Mappers`.
* **gateway**: One sub-package per feature, plus `UseCases`, `Repositories` and `Gateways` aggregating them.

**ui**

* `App`: Top-level composable. Provides `LocalApplicationState`, `LocalRouter`, `LocalPermissionManager`, `LocalMusicPlayer`, `LocalSoundEffects`, `LocalCamera` and `LocalNfcController`. The web entry point provides `LocalReloadApp`, which reloads the app.
* **navigation**: The `Screen` sealed interface, the `Navigation` graph, and one sub-package per feature with its screens, their stores and its entry provider.
* **component**: Pieces shared between screens, each a sub-package and one per feature for its list filters and link picker.

**root**

* `Dependency`: `AppGraph` and `UserGraph`, see [Dependency Injection](#dependency-injection).
* `Application`: Initializes the graph and app services, exposing `Flow`s to observe initialization.

**platform entry points**

* `MainActivity` (Android), `MainViewController` (iOS), `main` (Desktop and Web).
* `NfcActivity` (Android): Transparent activity that receives tags when `MainActivity` isn't in the foreground.
* `FcmMessagingService` (Android), `FcmMessaging` (iOS, Web): Forward FCM messages into `PushProvider`.

</details>

<details>
<summary>Server</summary>

**core**

* **platform**: `Env` (environment variables), `Property`, `Resource` (classpath resource reader).
* **security**: `Cryptography` (password hashing), `Access` (JWT and refresh tokens).
* **telemetry** `ServerLogger`.

**data**

* **database**: **table** definitions, `DatabaseFactory` (builds an `R2dbcDatabase`), `Database` helpers.
* **http**: **plugin** Ktor plugins, `HttpServerFactory`.
* **signal**: `InstanceSignal`, `LocalSignal`, `PostgresSignal`.

**domain**

* **permission**: `PermissionService` / `PermissionManager`, `AccessToken`, `UserAccess`.
* **push**: `BroadcastService`, `PushService` (with acknowledgement), `FcmService` / `FcmManager` / `NoOpFcmService`.
* **route**: **provider** routes, `Routing`, `Request` and `Response` for reading and answering calls, `Access` for permission validation, and `RegistryHeaders` for request-audit logging.
* **usecase**: One sub-package per use case, aggregated by `Gateways`.

**test**: `TestCase` and fixtures.

**root**

* `Dependency`: Manual dependency injection.
* `Application`: Builds the database, the graph and services, and seeds the super-user on every boot.

</details>

# FAQ

## Getting Going

### Do I need Postgres or Firebase to develop locally?

No. `./gradlew :server:run` uses in-memory H2, an in-process signal, a no-op FCM service and a seeded admin. See [Development vs Production](#development-vs-production).

### Can I use the client without the bundled server?

Yes: point it at your own backend, or run it [fully disconnected](#turning-the-engine-off).

### Where do I change the production server host?

Set `server.host` in `local.properties`, and list the same host in the server's `CORS_HOSTS`. Dev builds ignore it and always target `localhost:8080`. See [Environment](#environment).

### Do I need user and session management?

Not necessarily. It is easier to strip down authentication than to build it. Move the routes and screens, or grant every permission to the guest account. See [Accounts & Sessions](#accounts--sessions).

## Building Features

### How do I add offline support for a new operation?

Write the local change first, then queue a `Job` handled in `JobProvider`. See [Adding a Feature](#adding-a-feature) and [Offline Engine](#offline-engine).

### Where are the Splash, Home and Error screens?

Already in `clientApp`'s `ui/navigation/` as thin placeholders (`splash`, `home`, `error`), so replacing one means editing its composable. See [Navigation](#navigation).

### How do I handle platform-specific permissions?

Call `grantPermission(permission)` from `LocalPermissionManager`. It checks the owning flag, skips held permissions and deduplicates concurrent prompts. Manifest entries are still yours. See [Permissions](#permissions).

### How do I add a new translation or language?

Add a key for the place that shows the text to its group in the server's `translations.json`, with one value per language, and mirror it into the client's bundled copy; do not reuse a key of another screen. A new language is a new ISO code on each key.
The server stores the new entries on its next start. You can change the value of an existing key. See [Translations](#translations).

### How do I turn a feature off?

Flip its flag. See [Feature Flags & Remote Configs](#feature-flags--remote-configs).

### Can I drop down to native platform code if KMP lacks a feature?

Yes. Declare it with `expect` in `commonMain` and implement it per source set. See [Platform-Specific Code](#platform-specific-code).

### Why does the build fail on coverage?

A module dropped below 90%. See [Testing](#testing).

## Design Decisions

### Why is dependency injection done by hand instead of with a framework?

KMP support in DI frameworks adds complexity and limitations on every target, and generated code is especially troublesome on WASM. Manual wiring keeps the initialization path explicit. See [Dependency Injection](#dependency-injection).

### Why share domain models with the server instead of using DTOs?

One `@Serializable` model in `shared` is the API contract for both sides, so adding a field is one change plus the two persistence mappers. See [Sharing Models with the Server](#sharing-models-with-the-server).

### How are sync conflicts resolved?

Last write wins on `modifiedAt`: a remote copy is saved only if `remote.modifiedAt >= local.modifiedAt`, which is why [clock trust](#clock-trust) gates every dispatch. Queue-level duplicates follow the [conflict policies](#conflict-policies).

### What happens to a deleted user's un-synced work?

It still syncs. See [Account Deletion](#account-deletion).

## Push & Scaling

### Why do Android and iOS close their WebSocket/SSE connections in the background?

The OS suspends idle sockets soon after backgrounding, and FCM/APNs wake a backgrounded or killed app far more efficiently. See [Client Connection Lifecycle](#client-connection-lifecycle).

### Why doesn't Desktop use FCM?

There is no FCM client SDK for JVM desktop apps. See [Client Connection Lifecycle](#client-connection-lifecycle).

### Why doesn't a failed WebSocket send fall back to FCM?

It would need coordinated per-device resends for a gap the client lifecycle already keeps rare and short-lived. Entity notifications are persisted and redelivered anyway. See [Delivery Guarantees](#delivery-guarantees).

### Why are tickets and connection presence in the database instead of memory?

So any instance can serve any client. See [Multi-Instance Scaling](#multi-instance-scaling).

### Why Postgres `LISTEN`/`NOTIFY` instead of Redis or a message broker?

Postgres is already the database, so it needs no extra infrastructure. `InstanceSignal` is pluggable if you outgrow it or use another engine. See [Multi-Instance Scaling](#multi-instance-scaling) and [Using Another Database](#using-another-database).

# About

## Shameless Plug

For me, writing code is like writing poetry. It's about crafting logic for humans, not just making the machine understand, and expressing complex ideas with rhythm, economy and elegance.
This project is a labor of love, and I would deeply appreciate any feedback you might have. Feel free to open an issue or start a discussion.

## Do You Use AI?

As an assistant, not as the author.
Nothing goes in that I can't explain or wouldn't have written myself.

My usual loop is iterative. I write the baseline, have AI review it, adjust, have it review again, and repeat until I'm happy with the result.
Sometimes the roles flip: AI drafts a piece, and I read it, rework it and make it fit the project's patterns.
The same loop applies to the documentation.

Tests are where AI works most autonomously. They are still reviewed, just less strictly, because they check the code rather than shape it.

The architecture, the trade-offs and the decisions documented here are mine. AI helped me get there faster, and sometimes it pointed out something I had missed. It never chose the direction.

I keep a clear boundary between what is foundational and what is repeatable. AI does well on isolated, pattern-following work like UI components or feature boilerplate, as long as the patterns already exist and a human reviews the result.
The foundational layer is where I think human ownership matters most, because that's where the architectural drift starts.

## Roadmap

Planned work is listed in [TODO.md](TODO.md).

## License

Copyright 2024-2026 Vitor Ribeiro.

Licensed under the **Apache License, Version 2.0**. See [LICENSE](LICENSE) for the full text.

You are free to use, modify and distribute this project, including in closed-source apps and services.
If you redistribute it, keep the copyright notice, the license and the [NOTICE](NOTICE) file, and state which files you changed.
