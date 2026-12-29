# Optional offline generative Coach
The standard APK retains its existing deterministic coach, no model weights or native AI runtime. Optional APK:
```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
./gradlew -PlocalAiRuntime=true :app:assembleDebug :app:testDebugUnitTest
```
The second build requires Google Maven and an actual Android SDK/JDK. It deliberately isolates LiteRT-LM 0.20.0 in a Java-only Android library, runtimeOnly in the app, with newer Kotlin metadata not available to the app Kotlin compiler. Both builds must be checked in CI before shipping; D8/AGP compatibility of the optional runtime remains a build gate. Verify the optional merged manifest contains non-exported `de.gymos.deviceai.LocalAiService` in `:localai`; the normal manifest must not. Never claim real device compatibility just from successful compilation.

## User flow
Settings → Geräte-KI → Modell herunterladen (opens browser, explicit user action) → Modell importieren, choose the exact public file. A successful pinned SHA-256 and length check prompts the user to enable local generation. Model is stored app-private outside backups; no silent download or transfer. Direct browser download shares normal request metadata with Hugging Face, not the user's GYM.OS data. The file is 614 MB decimal; reserve at least 128 MiB extra room for import (a browser copy may also remain). A validated model may be removed at any time. Download/browser copy may need separate deletion. Guard: Android 26+, arm64 process, non-low-RAM device, at least 5 GiB reported RAM, 2.5 GiB available for inference. These are conservative gates not certification; practical devices with nominal 6 GB RAM or more are candidates. CPU backend only.

The deterministic answer is always shown first. Local generation only adds a short qualitative paragraph from bounded, verified workout evidence (not raw questions, user-provided exercise labels, session names, medication, or body measurements). No numeric claims, links, medical or diet recommendations, tools, or persistent generated conversation. The private-process inference validates weights again, uses bounded context/output, and supports cancellation/timeout/native crash fallback. If local preference is selected, never switch to cloud after local failure. Changing or removing the explicitly preferred local mode pauses existing cloud choices; an authorized user may explicitly select Cloud-KI again. Otherwise deterministic offline remains. Local inference needs no account or API key. Model output may still be inaccurate; deterministic evidence is authoritative.

## Model / license
- Runtime: https://github.com/google-ai-edge/LiteRT-LM (Apache-2.0)
- Android official reference: https://github.com/android/skills/blob/main/device-ai/litert/litert-lm/SKILL.md
- Source model: https://huggingface.co/Qwen/Qwen3-0.6B (Qwen team, Apache-2.0)
- Converted public model: https://huggingface.co/litert-community/Qwen3-0.6B (Apache-2.0, LiteRT Community conversion).
- Artifact revision `e6687177e00897731e7716267eebd4eba0dde7c2`, `Qwen3-0.6B.litertlm`, length `613722264` bytes, SHA-256 `c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108` from public LFS pointer. No model bytes bundled or fetched during implementation.
- License text included at `assets/licenses/device-ai-apache-2.0.txt`. Preserve attribution and original licenses if redistributing runtime or model; model downloaded separately from its original publisher.

## Release gate (physical phone)
1. Standard APK shows model unavailable, no false availability; ordinary training and offline coach remain functional.
2. Optional APK on low-RAM/emulator or non-arm64 shows unsupported. On a suitable phone, install, import wrong file / cancel / insufficient storage; no partial file should be used.
3. Download exact file separately, import, enable; turn airplane mode on. Ask a supported training comparison with workout history; observe deterministic verified response and only then qualitative local explanation. Check initialization/latency/heat, repeat, rotate, leave the sheet, cancel generation, verify no app crash or stale answer. Confirm pain-related questions never generate.
4. Keep online preference previously enabled but select local. Disable network / provoke local failure: only deterministic fallback; verify no cloud request. Remove model and ensure workout data remains; inspect private storage and noBackup behavior.
5. Check TalkBack and large font in Settings/Ask; verify dark/light colors remain inherited from theme and all controls fit. Run native inference twice with an actual supported arm64 phone before describing AI as tested.
