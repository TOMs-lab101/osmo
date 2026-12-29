# OSMO — Changelog

**Product:** OSMO  
**Package:** `ai.osmo`

This changelog records the transition from **Anibus** to **OSMO** and all actual changes made during the rebranding/documentation phase. Historical pre-rebrand material is retained as reference.

---

## Unreleased — Rebranding: Anibus → OSMO

### Identity
- Project name: `Anibus` → `OSMO`.
- Application ID / Gradle namespace: `ai.anibus` → `ai.osmo`.
- Kotlin package: `ai.anibus` → `ai.osmo` (all main + test sources).
- App launcher label (`res/values/strings.xml` `app_name`): `Anibus` → `OSMO`.
- Accessibility label/description: `anibus_accessibility_label/description` → `osmo_accessibility_label/description` (text references updated from Anibus to OSMO).
- Theme: `Theme.Anibus` → `Theme.Osmo`; color refs `anibus_background` → `osmo_background`.
- Colors: `anibus_background` → `osmo_background`, `anibus_teal` → `osmo_teal` (`res/values/colors.xml`).
- Launcher icon background color ref: `@color/anibus_background` → `@color/osmo_background` (`mipmap-anydpi-v26/ic_launcher.xml`, `ic_launcher_round.xml`).
- Launcher foreground vector comment: "Anibus launcher" → "OSMO launcher".
- Root project name (`settings.gradle.kts`): `Anibus` → `OSMO`.

### Package migration (file moves)
- `android/app/src/main/kotlin/ai/anibus/` → `android/app/src/main/kotlin/ai/osmo/`
- `android/app/src/test/kotlin/ai/anibus/` → `android/app/src/test/kotlin/ai/osmo/`
- Renamed files carrying the old brand:
  - `AnibusApplication.kt` → `OsmoApplication.kt`
  - `AnibusApp.kt` → `OsmoApp.kt`
  - `control/AnibusAccessibilityService.kt` → `control/OsmoAccessibilityService.kt`
  - `ui/theme/AnibusTheme.kt` → `ui/theme/OsmoTheme.kt`
  - `ui/spirit/AnibusSpirit.kt` → `ui/spirit/OsmoSpirit.kt`
- Resource file renamed:
  - `res/xml/anibus_accessibility_service.xml` → `res/xml/osmo_accessibility_service.xml` (Manifest meta-data reference updated accordingly)
- Manifest: `.AnibusApplication` → `.OsmoApplication`; `Theme.Anibus` → `Theme.Osmo`; `.control.AnibusAccessibilityService` → `.control.OsmoAccessibilityService`; `@xml/anibus_accessibility_service` → `@xml/osmo_accessibility_service`; service `android:label` string ref updated.

### Functionality
- **No functional changes.** The rebrand is identity + packaging + documentation only.
- Existing behavior preserved: single Activity, Compose UI, provider adapters (OpenAI-compatible, Gemini, Anthropic), accessibility-driven control, typed approval, Keystore secret storage.
- Voice remains a stub (microphone button disabled); TTS remains absent.

### Documentation added
- `README.md` — OSMO introduction, vision, capabilities, status, stack, structure, build, roadmap.
- `docs/OSMO_VISION.md` — product philosophy and long-term objectives (A–G).
- `docs/OSMO_ARCHITECTURE.md` — architecture with Mermaid diagrams (UI, runtime, orchestration, tool calling, action policy, approval, device execution, data flow).
- `docs/FEATURES.md` — feature-by-feature inventory with IMPLEMENTED/PARTIAL/STUB/MISSING/UNVERIFIED statuses.
- `docs/TECH_STACK.md` — dependencies, versions, responsibilities, build tooling.
- `docs/AI_SYSTEM.md` — model abstraction, providers, prompts, conversation, tool calling, orchestration, context, local vs cloud, multimodal.
- `docs/ANDROID_INTEGRATION.md` — permissions, accessibility, intents, settings, restrictions.
- `docs/ROADMAP.md` — staged roadmap (8 phases).
- `docs/DEVELOPMENT.md` — setup, build, test, debugging.
- `docs/CHANGELOG.md` — this file.
- `docs/OSMO_REBRANDING_REPORT.md` — phase report (files changed, build/test results, known issues).

### Retained as historical reference (not modified)
- `ANIBUS_CODEBASE_AUDIT.md` — Phase-1 read-only audit of the Anibus codebase.
- `AI Architecture Deliverable - Cactus & Complete AI Runtime.md` — pre-rebrand research report (dated 2026-10-30).
- Empty top-level placeholders (`Anibus Dashboard.md`, `Current Status.md`, `Decision Log.md`, `Roadmap.md`, `System Overview.md`, `Vision.md`) — left as-is (0 bytes); superseded by `docs/`.

### Build & test results (this phase)
- Debug build: **BUILD SUCCESSFUL**.
- No dependency versions changed; no source refactor beyond the package/brand migration.
- Unit tests: source compiles; per-test results not committed (no `build/test-results/` XMLs in checkout). The `test-milestone1-run.log` failure was an environment file-lock, not a code/test failure.

### Known issues carried forward
- `OsmoAccessibilityService.kt` override parameter names differ from `ScreenSession` interface (`screenHeightPx`) — compiler warning.
- `OsmoSpirit.kt` uses deprecated `quadraticBezierTo` — compiler warning.
- `ControlToolGateway.refusalMessage` quote-nesting for `find_and_tap`/`type_text` — cosmetic bug.
- `AnthropicProvider` has no dedicated tests (UNVERIFIED).
- No `androidTest` (instrumented) source set; `SettingsScreen`/`SettingsViewModel` untested.
- Voice input stub; TTS missing.
