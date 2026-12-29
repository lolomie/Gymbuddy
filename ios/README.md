# GYM.OS iOS — native shell candidate

Baseline Android `cddcae48a993adda729746ef0f8e4c86f58a5a64`. Navigation follows `app/src/main/java/de/gymos/Shell.kt`: Today, Training, Coach, Progress (History nested under Progress), with CREW and Settings in the header. Master 5.0 palette follows the same source: graphite #101310, surface #1C221C, raised #263025, lime #D8F872, dark on-lime #17210F; accessibility-adjusted light theme uses #3B5C09 for primary actions. Uses native SwiftUI tabs, system text sizing and scrolling, SF Symbols, explicit accessibility labels and headings. On iPad the content measure is limited to 620 points.

This is a native interface and local-training preview, not an iOS release or a feature-complete port. Goal, theme and language settings persist via local UserDefaults. The shell opens GymCore's private local store, selects exercises from the bundled Android catalogue, starts a free workout, validates and confirms weight/repetitions, finishes only with at least one confirmed set, and displays real completed history with computed volume. No account, API, health, photo, privacy permission, analytics or network client is invoked; not even on entering CREW. All pending features are explicit placeholders, not demo metrics. CREW's future sign-in/registration belongs only inside its optional entry. This candidate additionally wires manual local inactive-plan creation, explicit activate/deactivate, due-plan start, optional RIR input and local evidence-based completed-training reviews. Pending: timed rest UI/notifications, automatic plan-generation/AI, existing-plan editing (new draft creation only), advanced set types, weight trends, Coach conversation/weekly review, backup screens and actual CREW. No account is needed.

Do not use the preview as the sole copy of real training data. GymCore has native backup APIs but no user-visible import/export screen in the preview. Its Android v4 transfer codec deliberately handles training core only and refuses unsupported nonempty metadata rather than dropping it; it is not a full cross-platform migration. See [GymCore documentation](GymCore/README.md).

Languages: all 10 planned market locale identifiers are modeled (de/en/sv/fr/es/nl/it/ja/ko/ar), but only German and English are available. System selection chooses the first available preferred locale, with English fallback. The locale/layout-direction environment is explicit for future RTL; Arabic translation availability must be enabled only after validation. Additional languages require a complete Localizable.strings and `isAvailable` update. No language is claimed translated before that.

## Build and verification

Requires macOS, Xcode 15 or newer with iOS 17+ simulator, and XcodeGen (`brew install xcodegen` on an authorized Mac). No Apple Developer login, code signing or paid service is required for simulator testing. From the repository:

```sh
cd ios
xcodegen generate --spec project.yml
xcodebuild -project GymOS.xcodeproj -scheme GymOS -showdestinations
# Substitute an already installed simulator destination from the previous output.
xcodebuild -project GymOS.xcodeproj -scheme GymOS -destination 'platform=iOS Simulator,name=iPhone 15' CODE_SIGNING_ALLOWED=NO test
```

The branch-scoped `ios-plans-review-validation.yml` standard GitHub-hosted macOS runner executes the 17 previously Linux-tested GymCore unit tests, generates the unsigned simulator project, and targets both free workout + completed review persistence and manual inactive plan + explicit activation persistence UI tests, within a 25-minute job limit. It does not publish artifacts or use signing secrets. Workflow is not triggered until the parent reviews and authorizes the runner usage. No CI run has been claimed. Do not deploy or notarize from this candidate. Device installation/TestFlight would need appropriate Apple signing and separate approval; simulator build is not an IPA.

Test plan: source UI tests for four-tab/no-account startup, optional CREW preview entry and exit, German/large Dynamic Type route and a free workout with 62.5 kg × 8 followed by 500 kg volume after relaunch; manually verify Dark/Light/System switching, DE/EN/System switching and relaunch persistence; smallest installed iPhone and iPad portrait/landscape, highest Dynamic Type, VoiceOver headings/tab labels/selection, contrast in light/dark, absence of permission prompts/network. Run the linked local workout lifecycle and persistence test on a simulator, then implement backup screens and remaining training features, then separate Crew consent and authenticated network flows, then device signing. This Linux workspace has no Swift/Xcode/iOS SDK; the SwiftUI build and UI tests have not executed. All 17 core tests passed on Ubuntu commit 3dca6b227cd5a96a9a4bfae4219aab8b0db00888 (run 52573385589); this is not a native iOS build claim. Static key parity check is included in validation below; no render or simulator claim.
