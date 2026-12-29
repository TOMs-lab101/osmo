# OSMO — Post-Migration Verification Report

**Product:** OSMO  
**Package:** `ai.osmo`  
**Phase:** Post-rebranding verification (Anibus → OSMO)  
**Date:** 2026-12-29  
**Verification environment:** `C:\dev\OSMO` (copied outside OneDrive)

---

## Summary

The OSMO repository was copied from its original OneDrive location (`C:\Users\Welcome\OneDrive\Desktop\MY PROJECTS\Anibus AI`) to `C:\dev\OSMO`, excluding regeneratable build caches (`android/app/build/`, `android/build/`, `.gradle/`, `graphify-out/cache/`, gradle home caches). The original repository was **left untouched**.

**Build:** `:app:assembleDebug` — **BUILD SUCCESSFUL**  
**Tests:** `:app:testDebugUnitTest` — **BUILD SUCCESSFUL**, all **226 tests passed, 0 failed, 0 skipped**  
**APK:** `android/app/build/outputs/apk/debug/app-debug.apk` (25,165,015 bytes) produced

**Migration regressions: none.** The package rename (`ai.anibus` → `ai.osmo`) caused no failures.

---

## 1. Repository copy

### Source
`C:\Users\Welcome\OneDrive\Desktop\MY PROJECTS\Anibus AI`

### Destination
`C:\dev\OSMO`

### Exclusions (regeneratable build caches, not copied)
- `android/app/build/`
- `android/build/`
- `.gradle/`
- `graphify-out/cache/`
- Android gradle home caches (`.android-user-home`, `.gradle-user-home`, `.kotlin`, `.runtime-home`)
- `*.tmp` files

### What was copied (all preserved)
- All Kotlin sources under `ai/osmo` (37 main + 19 test files)
- `AndroidManifest.xml`, resources (`res/`), Gradle files, `gradlew`/`gradlew.bat`, `local.properties`
- `docs/` (10 OSMO documentation files), `README.md`, `ANIBUS_CODEBASE_AUDIT.md`
- `.git/` history preserved

### Original repository
**Untouched** — no source files were modified, deleted, or renamed in the OneDrive location during this verification.

---

## 2. Build status

| Task | Result | Time |
|---|---|---|
| `:app:assembleDebug` | **BUILD SUCCESSFUL** | ~55s |

Output: `C:\dev\OSMO\android\app\build\outputs\apk/debug/app-debug.apk` (25,165,015 bytes)

### Compiler warnings (pre-existing, not regressions)
- `OsmoAccessibilityService.kt:99` and `:112` — override parameter `screenHeightPx` differs from `ScreenSession` interface supertype (named-argument caution only)
- `OpenAiProvider.kt:350` — unnecessary cast
- `OsmoSpirit.kt:179` — deprecated `quadraticBezierTo`; use `quadraticTo()`

---

## 3. Test results

| Task | Result | Time |
|---|---|---|
| `:app:testDebugUnitTest` | **BUILD SUCCESSFUL** | ~21s |

### Actual counts (parsed from 17 TEST-*.xml result files)

| Metric | Count |
|---|---:|
| Total tests executed | **226** |
| Passed | **226** |
| Failed | **0** |
| Skipped | **0** |

### Test files executed (17)

| Test file | Status |
|---|---|
| `ai.osmo.control.ActionPolicyTest` | passed |
| `ai.osmo.control.CommandParserTest` | passed |
| `ai.osmo.control.ControlCoordinatorTest` | passed |
| `ai.osmo.control.ControlToolGatewayTest` | passed |
| `ai.osmo.control.NodeFinderTest` | passed |
| `ai.osmo.control.PhoneToolCatalogTest` | passed |
| `ai.osmo.control.SensitiveScreenGuardTest` | passed |
| `ai.osmo.control.TaskExecutorTest` | passed |
| `ai.osmo.conversation.AiRuntimeTest` | passed |
| `ai.osmo.conversation.ConversationViewModelTest` | passed |
| `ai.osmo.ConversationEngineTest` | passed |
| `ai.osmo.provider.GeminiProviderTest` | passed |
| `ai.osmo.provider.HttpTransportTest` | passed |
| `ai.osmo.provider.OpenAiProviderTest` | passed |
| `ai.osmo.provider.Utf8SecretCodecTest` | passed |
| `ai.osmo.provider.WireJsonTest` | passed |
| `ai.osmo.ui.MessageFormattingTest` | passed |

### Result files
`C:\dev\OSMO\android\app\build\test-results/testDebugUnitTest/TEST-*.xml` (17 files, all green)

---

## 4. Migration regression check

### Zero regressions found

Evidence:
- `:app:compileDebugKotlin` and `:app:testDebugUnitTest` both succeed under `ai.osmo`.
- All 226 tests pass — the same 226 that existed pre-rebrand (per the Phase-1 audit inventory).
- A case-insensitive search for `ai.anibus` / `Anibus` / `Theme.Anibus` / `anibus_*` across all copied source, resources, Gradle, and docs (excluding `.git/` history and generated caches) returned **zero matches** in active code.

### Hidden dependencies verified clean

| Area | Finding |
|---|---|
| ProGuard/R8 rules (`proguard-rules.pro`) | Minimal keep-file comment; no old-package references |
| `AndroidManifest.xml` | Package-relative component names (`.OsmoApplication`, `.MainActivity`, `.control.OsmoAccessibilityService`); service meta-data `@xml/osmo_accessibility_service`; all consistent |
| Gradle `namespace` / `applicationId` | `ai.osmo` — consistent |
| Test package declarations | `ai.osmo` — consistent across all 17 test files |
| Accessibility service config (`res/xml/osmo_accessibility_service.xml`) | References `osmo_accessibility_label/description` — consistent |
| Deep links / custom schemes | None defined |

---

## 5. `applicationId` change impact (`ai.anibus` → `ai.osmo`)

Changing the `applicationId` is a **breaking identity change** from Android's perspective:

| Impact | Detail |
|---|---|
| Installation / upgrades | `ai.osmo` is a **different app** from `ai.anibus`. A device with `ai.anibus` installed will **not** receive `ai.osmo` as an update; it must be uninstalled and `ai.osmo` installed fresh. |
| Stored application data | App-private data (SharedPreferences, databases, internal files) is keyed by applicationId. `ai.anibus` data is **not accessible** to `ai.osmo` and is **not migrated**. |
| Keystore secrets | API keys stored via Android Keystore use per-provider aliases scoped to the calling package. `ai.osmo` cannot access entries created under `ai.anibus`; users must re-enter API keys. |
| Accessibility service permission | The user-granted accessibility setting is package-scoped; the user must re-enable the OSMO accessibility service after installing `ai.osmo`. |

**Recommendation:** Treat `ai.osmo` (version 0.1.0) as a **fresh-install product**, not an upgrade to any prior `ai.anibus` build. Document this in release/installation notes.

---

## 6. Runtime verification (static)

Could not perform device/emulator install/launch in this session (no physical device or emulator was attached/available). Runtime verification is limited to static confirmation:

| Item | Status | Basis |
|---|---|---|
| APK produced | ✅ | `app-debug.apk` (25 MB) in `build/outputs/apk/debug/` |
| Accessibility service wired in Manifest | ✅ | `.control.OsmoAccessibilityService`, `BIND_ACCESSIBILITY_SERVICE`, `@xml/osmo_accessibility_service` |
| `SensitiveScreenGuard`, `TaskExecutor`, `ControlCoordinator`, `CommandParser`, `ActionPolicy`, `ControlToolGateway` | ✅ | All compile and pass unit tests under `ai.osmo` |
| Provider adapters (OpenAI, Gemini) | ✅ | Tests pass (27 + 6 tests) |
| AnthropicProvider | ⚠️ Exists, **no tests** | Pre-existing; not a regression |

To complete runtime verification: install `app-debug.apk` on a device/emulator, launch it, grant the accessibility permission in Android Settings, and exercise AI chat + a tool-calling flow.

---

## 7. Remaining risks (pre-existing, not regressions)

| Risk | Severity | Note |
|---|---|---|
| `targetSdk` unset (AGP defaults to compileSdk 36) | Medium | Set explicitly before release |
| `allowBackup="true"` | Low/Medium | Consider `android:allowBackup="false"` for release |
| `AnthropicProvider` untested | Medium | Add `AnthropicProviderTest` |
| `SettingsScreen`/`SettingsViewModel` untested | Medium | Add unit tests |
| No `androidTest` (instrumented) source set | Medium | Add Espresso/Compose UI tests |
| `ControlToolGateway.refusalMessage` quote-nesting | Low | Cosmetic; nested quotes for `find_and_tap`/`type_text` |
| `screenHeightPx` override param-name warning | Low | Align with `ScreenSession` interface |
| Deprecated `quadraticBezierTo` | Low | Replace with `quadraticTo` |
| Voice input stub / TTS missing | Medium | Feature gap, pre-existing; documented as STUB/MISSING |

---

## 8. Files modified during this verification

**None.** This verification was read-only with respect to source code:
- No source, Gradle, resource, or documentation files were created, modified, deleted, or renamed.
- The only artifacts produced are standard Gradle build outputs under `C:\dev\OSMO/android/build/` (APK, test-result XMLs), which are regeneratable.

### Files created by the build (regeneratable, not source)
- `C:\dev\OSMO\android\app\build\outputs\apk/debug/app-debug.apk`
- `C:\dev\OSMO\android\app\build\test-results/testDebugUnitTest/TEST-*.xml` (17 files)

---

## 9. Conclusion

- The `ai.anibus` → `ai.osmo` rebranding migrated cleanly: package, namespace, applicationId, class names, resources, strings, theme, and Manifest all updated consistently.
- **No migration regressions:** build succeeds and all **226 unit tests pass (0 failed, 0 skipped)**.
- The earlier OneDrive file-lock blocker is resolved by working outside OneDrive (`C:\dev\OSMO`).
- **Roadmap Phase 2 (Reliable AI Chat) is now unblocked** from a build/test standpoint. Awaiting your review and approval before beginning feature development.
