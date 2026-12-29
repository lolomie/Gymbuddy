# Stage 1: shared-control localization foundation (not a language release)

Exact review base: `1403fe253f8f839d5e666f12804e98ebfc692cf2` (v20). Only shared shell controls are wired here. German strings remain unchanged. The English resources live outside main/debug resource directories; they enter an explicitly requested debug build only (`-PlocalePilot=true`). Stable debug/release do not include the English pilot resources; release always has `LOCALE_PILOT=false`. There is **no** language switch, system locale change, setting, persistence, activity recreation, network or database change. The internal Compose override is used by instrumentation only. Other languages remain unavailable; do not distribute a pilot as a fully translated app.

## Verify in an isolated standard runner

- `./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest`
- `./gradlew -PlocalePilot=true :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest`
- Run `de.gymos.SharedUiLocaleDeviceTest` (two tests) on each separate fresh standard emulator APK; use actual 320dp / 200% font and wide viewport as appropriate. Ordinary debug tests assert the override cannot activate EN; the pilot asserts explicit EN and default DE, 5 stable navigation routes, both themes, cancel/close/back, and close after scrolling. No real data, model, backend or account. Existing navigation, workout/recovery and accessibility tests remain relevant.
- Inspect stable APK resources and manifest: no English pilot strings or localeConfig, no INTERNET permission; pilot has its 13 matching EN keys, still no INTERNET. Release must build without pilot resources independent of `-PlocalePilot=true`.
- Static XML test: default and pilot name sets match; no missing/mismatched placeholders, current strings are static. Translation `‹  Fortschritt` quotes preserve its original two spaces. These are source proposals until actual Gradle and instrumentation execution.

## Next, before EN can be released

1. Extract entire navigation, setup, Workout, Planning, Goals, Cardio, Reports, Coach, Settings, CREW screens and all sheets, semantics, dialogs, loading/error/empty states, notifications/widgets, notification channels and user-facing share/export UI. Use stable IDs and localized presentation functions; test locale-specific fallback and whole-sentence plurals.
2. Localize catalog display by stable ID (existing English aliases), gear/muscle labels, sets/goals/status labels, but preserve canonical persisted values, custom/renamed text, schedule/plan data, JSON/CSV wire and clock/date keys. Use existing `LocaleFormats` at presentation boundaries, never change global `Locale`.
3. Localize deterministic question intent/safety/topic matching, public evidence registry wording (retain source IDs), impulses/voice, model prompts/filters, errors. Do not silently use cloud or claim local generation in an unreleased locale. Restore/backup/cross-locale import and source links tested.
4. Release only after complete DE+EN parity, actual Android API26/30/35 locale/app lifecycle, accessibility at large text, physical ARM if releasing generated EN, and OS-level per-app language integration. Later SV FR ES NL IT JA KO AR one at a time (Arabic RTL/numerals and bidi mixed text), same acceptance gates.
