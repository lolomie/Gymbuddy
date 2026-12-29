# GYM.OS native iOS core (first increment)

Swift Package product/module `GymCore`, Swift tools 5.9, iOS 17 / macOS 13 minimum. Foundation-only; no SwiftUI dependency, network, account, cloud, telemetry, app signing or paid service.

## API for native SwiftUI
- `GymStore.openDefault()` opens one app-private actor-managed JSON vault with the bundled 1,167 exercise IDs. Open only one production store instance and inject it into the app.
- `await store.snapshot()`, `try await store.update { ... }` for transactions, `try await store.replace(with: ...)` only with appropriate user confirmation when replacing prior data.
- `GymSnapshot.startWorkout`, `addWorkoutExercise`, `confirmWorkoutSet`, `finishWorkout` create stable IDs, explicitly confirmed rows and no unfinished rows in completed history. Timer metadata is persisted but notifications are not yet scheduled.
- `GymMetrics.volume` counts only confirmed work, dropset and superset rows; excludes warm-up and unconfirmed. `estimated1RM` is measured load for one repetition, Epley for 2–12, nil beyond that. Historical methods exclude live and skipped movements.
- `GymCatalog.bundled()` provides exact Android catalog IDs and display values generated from `app/src/main/java/de/gymos/Catalog.kt` and `app/src/main/resources/strength.tsv` at commit `cddcae48a993adda729746ef0f8e4c86f58a5a64`; preserve them across updates.
- `GymBackup.encode/decode` and actor export/restore use native format `gymos-ios-core` version 1. Validate complete new state before an atomic write; bounded reads, no resetting corrupt existing files, explicit null fields. iOS storage uses Data Protection after first user authentication and Application Support marked excluded from automatic backup. User-exported JSON is **not encrypted**; only export intentionally.

## Android transfer boundary
Android `Models.kt`, `Store.kt` and `Analysis.kt` reviewed at the pinned revision. Android backup is bare JSON Snapshot version 4, not the iOS native envelope. `GymBackup.importAndroidV4/exportAndroidV4` use the shared training core (exercises/plans/days/targets/sessions/moves/sets/goal/light), Android stable identifiers, epoch milliseconds, exact German equipment/set strings, explicit nulls, and decimal load/step values with .0 for integral doubles. Required fields and references are validated. Android v2/v3 migrations, real Android full-backup transfer, profile/phase/weight/schedule/decision/settings/log/planUndo and unknown metadata are **not implemented yet**. Nonempty unsupported sections fail explicitly before replacing local state; do not strip them or ask a user to import a destructive partial file. Many current Android real-user backups contain such sections. Cross-platform end-to-end import/export must be tested with Android's actual decoder before describing this as compatible for real migration. Preserve original backups separately.

## Verification
```sh
cd ios/GymCore
swift test
```
Tests use synthetic data only: metrics, catalog stability, strict missing/unsupported backup field rejection, transaction validation, live workout lifecycle and atomic persistence/reopening. Test against Swift 5.9+ on Linux/macOS, then use an iOS Simulator/physical device to check platform file protection and explicit user backup workflow. Swift toolchain was absent on implementation computer; no build or device parity claim. No network or user data needed. Public-repo CI standard Linux runner with preinstalled Swift can execute package tests, no Xcode signing needed.
