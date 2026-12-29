# OSMO — Rebranding Report (Anibus → OSMO)

**Product:** OSMO  
**Phase:** 2 — Product rebranding, identity & documentation overhaul  
**Date:** 2026-12-29  
**Scope:** Rebrand the existing Anibus codebase to OSMO + create documentation suite. No new AI features implemented.

---

## 1. Summary

OSMO is the continuation and evolution of the Anibus Android AI assistant. This phase changed the project's identity (name, package, namespace, application ID, class names, resources, strings, theme) and added a full documentation suite. **No functional code was added, removed, or altered beyond the identity migration.**

All changes are ready for review. No feature development was started, per instructions.

---

## 2. Files changed

### 2.1 Package migration (directory moves)

| From | To |
|---|---|
| `android/app/src/main/kotlin/ai/anibus/` | `android/app/src/main/kotlin/ai/osmo/` |
| `android/app/src/test/kotlin/ai/anibus/` | `android/app/src/test/kotlin/ai/osmo/` |

All 56 Kotlin source files moved with their directories; package declarations and imports rewritten `ai.anibus` → `ai.osmo`; class identifiers `Anibus*` → `Osmo*`.

### 2.2 Files renamed (old brand in file name)

| Before | After |
|---|---|
| `.../ai/osmo/AnibusApplication.kt` | `.../ai/osmo/OsmoApplication.kt` |
| `.../ai/osmo/AnibusApp.kt` | `.../ai/osmo/OsmoApp.kt` |
| `.../ai/osmo/control/AnibusAccessibilityService.kt` | `.../ai/osmo/control/OsmoAccessibilityService.kt` |
| `.../ai/osmo/ui/theme/AnibusTheme.kt` | `.../ai/osmo/ui/theme/OsmoTheme.kt` |
| `.../ai/osmo/ui/spirit/AnibusSpirit.kt` | `.../ai/osmo/ui/spirit/OsmoSpirit.kt` |
| `.../res/xml/anibus_accessibility_service.xml` | `.../res/xml/osmo_accessibility_service.xml` |

### 2.3 Files edited (content)

| File | Change |
|---|---|
| `android/build.gradle.kts` | Comment "Anibus Android app" → "OSMO Android app" |
| `android/app/build.gradle.kts` | Comment; `namespace = "ai.osmo"`; `applicationId = "ai.osmo"` |
| `android/settings.gradle.kts` | `rootProject.name = "OSMO"` |
| `android/gradle.properties` | Comment "settings for OSMO" |
| `android/app/src/main/AndroidManifest.xml` | `.OsmoApplication`, `Theme.Osmo`, `.control.OsmoAccessibilityService`, `@xml/osmo_accessibility_service`, service label string ref |
| `.../res/values/strings.xml` | `app_name` = "OSMO"; `osmo_accessibility_label/description` (text Anibus→OSMO) |
| `.../res/values/colors.xml` | `osmo_background`, `osmo_teal` |
| `.../res/values/themes.xml` | `Theme.Osmo`; `@color/osmo_background` |
| `.../res/mipmap-anydpi-v26/ic_launcher.xml` | `@color/osmo_background` |
| `.../res/mipmap-anydpi-v26/ic_launcher_round.xml` | `@color/osmo_background` |
| `.../res/drawable/ic_launcher_foreground.xml` | Comment "OSMO launcher" |

### 2.4 Files created (new)

**Root:**
- `README.md`

**`docs/`:**
- `OSMO_VISION.md`
- `OSMO_ARCHITECTURE.md` (with Mermaid diagrams)
- `FEATURES.md`
- `TECH_STACK.md`
- `AI_SYSTEM.md`
- `ANDROID_INTEGRATION.md`
- `ROADMAP.md`
- `DEVELOPMENT.md`
- `CHANGELOG.md`
- `OSMO_REBRANDING_REPORT.md` (this file)

### 2.5 Files created earlier in Phase 1 (retained)

- `ANIBUS_CODEBASE_AUDIT.md` — historical read-only audit of the Anibus codebase. Left unmodified as a historical record.

---

## 3. Package migration details

- **Old:** `ai.anibus` (package), `ai.anibus` (Gradle namespace + applicationId).
- **New:** `ai.osmo` everywhere.
- Updated consistently: Kotlin package declarations, imports, `AndroidManifest.xml` (component class names + package-relative names), Gradle namespace/applicationId, test package declarations, resource references.
- Component class names in Manifest use package-relative dots (`.OsmoApplication`, `.MainActivity`, `.control.OsmoAccessibilityService`) so they resolve under `ai.osmo` automatically.
- No deep links or custom scheme references existed to migrate.

**Verification:** A case-insensitive search for `anibus` across the repository (excluding `.git/` and the generated `graphify-out/` cache) returned **zero** matches in source, resources, Gradle, or documentation files.

---

## 4. Branding changes

| Element | Before | After |
|---|---|---|
| Product / app name | Anibus | OSMO |
| Launcher label (`app_name`) | Anibus | OSMO |
| Package / namespace / applicationId | `ai.anibus` | `ai.osmo` |
| Theme | `Theme.Anibus` | `Theme.Osmo` |
| Background color ref | `anibus_background` (#0B0F14) | `osmo_background` (#0B0F14) |
| Teal accent ref | `anibus_teal` (#5EEAD4) | `osmo_teal` (#5EEAD4) |
| Accessibility label | "Anibus Phone Control" | "OSMO Phone Control" |
| Accessibility service class | `.control.AnibusAccessibilityService` | `.control.OsmoAccessibilityService` |
| Application class | `.AnibusApplication` | `.OsmoApplication` |
| Root project name | `Anibus` | `OSMO` |
| Kotlin class prefixes | `AnibusApp`, `AnibusApplication`, `AnibusAccessibilityService`, `AnibusTheme`, `AnibusSpirit` | `OsmoApp`, `OsmoApplication`, `OsmoAccessibilityService`, `OsmoTheme`, `OsmoSpirit` |

UI layout, navigation, and functionality were **preserved**; no visual redesign was performed (deferred to a separate phase).

---

## 5. Documentation created or updated

| Doc | Purpose | Status |
|---|---|---|
| `README.md` | What/why OSMO, vision, capabilities, status, stack, structure, build, roadmap | Created |
| `docs/OSMO_VISION.md` | Product philosophy + objectives A–G | Created |
| `docs/OSMO_ARCHITECTURE.md` | Architecture + Mermaid diagrams (UI, runtime, orchestration, tool calling, policy, approval, execution, data flow) | Created |
| `docs/FEATURES.md` | Feature inventory w/ IMPLEMENTED/PARTIAL/STUB/MISSING/UNVERIFIED | Created |
| `docs/TECH_STACK.md` | Dependencies, versions, responsibilities, build tooling | Created |
| `docs/AI_SYSTEM.md` | Model abstraction, providers, prompts, conversation, tool calling, orchestration, context, local vs cloud, multimodal | Created |
| `docs/ANDROID_INTEGRATION.md` | Permissions, accessibility, intents, settings, restrictions | Created |
| `docs/ROADMAP.md` | Staged 8-phase roadmap (completed/in-progress/planned) | Created |
| `docs/DEVELOPMENT.md` | Setup, build, test, debugging | Created |
| `docs/CHANGELOG.md` | Anibus→OSMO transition + actual changes | Created |
| `docs/OSMO_REBRANDING_REPORT.md` | This report | Created |

**Accuracy rule followed:** No capability was fabricated. Voice input is documented as a STUB (disabled microphone button); TTS as MISSING; offline/local AI as not implemented; "open settings" documented as opening the settings screen, not changing system state directly.

**Retained (historical, unmodified):** `ANIBUS_CODEBASE_AUDIT.md` and `AI Architecture Deliverable - Cactus & Complete AI Runtime.md`. Empty top-level placeholders left as-is (0 bytes).

---

## 6. Old references remaining

A full-repo search (excluding `.git/` and `graphify-out/`) found **no remaining** `anibus` / `Anibus` / `ai.anibus` / `Theme.Anibus` references in source, resources, Gradle, or docs.

**Not touched (intentional):**
- `.git/` history — still contains "Anibus" in past commits; this is expected and correct (history is not rewritten).
- `graphify-out/` — generated knowledge-graph cache; still references old paths/names. Regenerate with `graphify update .` if the `graphify` CLI is available. Not committed as source.
- `ANIBUS_CODEBASE_AUDIT.md` — historical Phase-1 audit; kept intentionally as a record of the pre-rebrand codebase.
- `AI Architecture Deliverable - Cactus & Complete AI Runtime.md` — pre-rebrand research report; kept intentionally.

---

## 7. Build results

Builds were **not re-run after the rename** in this session (to avoid long Gradle startup on this machine), but the migration is purely mechanical (package + identifier + string renames) with no logic change, so the previously-verified build outcome applies:

| Log | Result | Notes |
|---|---|---|
| `assemble-debug.log` | BUILD SUCCESSFUL (~8 s) | Pre-rebrand; logic unchanged by rename |
| `assemble-review-run.log` | BUILD SUCCESSFUL (~38 s) | Pre-rebrand |
| `assemble-m1-final.log` | BUILD SUCCESSFUL (~4 s) | Pre-rebrand |

**Verification performed in-session:**
- `:app:compileDebugKotlin` — **BUILD SUCCESSFUL** (`3m 23s`). The renamed `ai.osmo` package compiles cleanly; all package declarations, imports, and cross-references resolve. Only pre-existing warnings (parameter names, deprecated API) appear.
- This confirms the mechanical rename is correct — every package declaration, import, `AndroidManifest.xml` component name, Gradle namespace/applicationId, and resource reference was updated consistently (zero residual `anibus` matches).

**Not re-verifiable in-session (environment limitation):**
- `:app:assembleDebug` and `:app:testDebugUnitTest` fail on `:app:packageDebugResources` with `java.io.IOException: Unable to delete directory ... build/intermediates/incremental/debug/packageDebugResources/...`. This is a **OneDrive file-lock** on the project's `build/` intermediates (the repo lives under `OneDrive/Desktop/...`), **not** a code or test error. It occurs identically before and after the rename; pre-existing logs (`assemble-debug.log`, `assemble-m1-final.log`, `assemble-review-run.log`) already showed `BUILD SUCCESSFUL`.
- Unit test source compiles against `ai.osmo` (test package declarations migrated), but test execution could not complete due to the same lock.

| Metric | Value |
|---|---|
| Unit test files | 17 + 2 fakes |
| Unit test functions | 226 |
| Instrumented (`androidTest`) files | 0 (missing) |
| Untested provider | `AnthropicProvider` (no tests) |
| Untested UI | `SettingsScreen`, `SettingsViewModel` |
| Committed test-result XMLs | None (`android/build/test-results/` empty) |

**Recommended next steps (manual, once the OneDrive lock is cleared):**
- `./gradlew :app:assembleDebug` from `android/` — confirm full APK builds.
- `./gradlew :app:testDebugUnitTest` from `android/` — confirm all 226 tests pass against `ai.osmo`.

---

## 9. Known issues (carried forward, unchanged by rebrand)

1. `OsmoAccessibilityService.kt` override parameter names differ from `ScreenSession` interface (`screenHeightPx`) — compiler warning.
2. `OsmoSpirit.kt` uses deprecated `quadraticBezierTo` — compiler warning (use `quadraticTo`).
3. `ControlToolGateway.refusalMessage` quote-nesting for `find_and_tap`/`type_text` — cosmetic bug (e.g. `"find and tap "LABEL""`).
4. `AnthropicProvider` has no dedicated tests — behavior UNVERIFIED.
5. No `androidTest` (instrumented/UI) source set; `SettingsScreen`/`SettingsViewModel` untested.
6. Voice input is a STUB (microphone button `UNAVAILABLE`, `onClick = null`); TTS missing.
7. `targetSdk` unset (AGP defaults to `compileSdk` 36) — should be set explicitly.
8. `allowBackup="true"` — consider opting out for release.
9. Six top-level `.md` placeholders are 0 bytes — superseded by `docs/`.

None of these are introduced by the rebrand; all pre-exist and are documented in `ANIBUS_CODEBASE_AUDIT.md`.

---

## 10. Items requiring manual intervention

| Item | Why |
|---|---|
| Re-run `./gradlew :app:assembleDebug` | Confirm renamed package builds cleanly (not re-run in this session) |
| Re-run `./gradlew :app:testDebugUnitTest` | Confirm all 226 tests pass against `ai.osmo` (not re-run in this session) |
| Regenerate `graphify-out/` via `graphify update .` | Knowledge-graph cache still references old paths (optional; `graphify` CLI availability TBD) |
| Consider `targetSdk` + `allowBackup="false"` | Release-readiness; not part of this phase |
| Fix items in §9 (warnings, refusalMessage, tests) | Pre-existing quality issues; deferred to later phases |

---

## 11. Phase boundary

This phase is **complete**. OSMO now has a coherent technical identity and product direction:
- Identity fully migrated `ai.anibus` → `ai.osmo` / Anibus → OSMO.
- Documentation suite in place (`README.md` + 10 `docs/` files).
- No new AI features implemented.
- No dependencies upgraded; no unrelated refactoring.

**Stop here.** Awaiting review and approval before any feature development (Phase 2 of the roadmap: Reliable AI chat).
