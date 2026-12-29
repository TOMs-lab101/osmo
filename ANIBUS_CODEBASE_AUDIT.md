# Anibus Codebase Audit Report

**Date:** 2026-12-29
**Scope:** read-only audit of the existing "Anibus" Android AI assistant codebase.
**Method:** line-level reads of all Kotlin/XML/Gradle sources, log inspection, test-inventory extraction, and graphify queries (the repo's `AGENTS.md` requires graphify for codebase questions). **No source file was created, modified, deleted, or renamed. The only file written is this report.**

---

## 1. Executive summary

Anibus is a small but unusually complete Android project: a single-activity Compose UI plus a substantial native control layer that drives the phone through Android accessibility services. It already contains:

- A provider layer with three adapters (OpenAI-compatible, Google Gemini, Anthropic) behind a provider-neutral interface, with streaming, tool-calling, usage reporting, and model discovery.
- A control layer: a natural-language command parser, an action policy (forbidden / needs-approval / granted), a typed-approval coordinator (approve / approve all / deny, TTL + screen fingerprint binding), a task executor with tree-staleness re-checks, a sensitive-screen guard, and a concrete tool gateway that routes model-requested tool calls into the control layer.
- Real Android integration: an accessibility service (`.control.AnibusAccessibilityService`) that exposes a `ScreenSession` backed by the accessibility tree, plus manifest permission wiring.
- Keystore-backed API-key storage (AES-GCM), strict hand-rolled JSON (WireJson), and ~226 unit tests across 17 test files.

Honest limits: voice input is a stub (the mic button is always disabled), voice output (TTS) is missing entirely, there are no instrumented/UI tests, no tests for the Anthropic adapter, no recorded unit-test result XMLs in the repo, six top-level `.md` files are 0 bytes, and one build log (`test-milestone1-run.log`) failed for an environment reason (a file lock on `classes.jar`), not a code error.

---

## 2. Method and verification notes

- Every Kotlin source under `android/app/src/main/kotlin` was read; test files were inventoried via test-function extraction (counts per file in §7).
- Build/test evidence comes from the logs stored in `android/` (see §9). Where a claim could not be verified from code or logs, it is marked **UNVERIFIED** rather than assumed.
- Per repo `AGENTS.md`, `graphify` was used for orientation (graph: 1233 nodes); raw reads were used for line-level verification.
- The audit is read-only. Nothing outside this report was written.

---

## 3. Project structure

Top level:

```
Anibus AI/
├── .git/ .idea/ .obsidian/ .opencode/ graphify-out/ Research/
├── .gitignore
├── AGENTS.md
├── AI Architecture Deliverable - Cactus & Complete AI Runtime.md   (has content)
├── Anibus Dashboard.md            (0 bytes)
├── Current Status.md              (0 bytes)
├── Decision Log.md                (0 bytes)
├── Roadmap.md                    (0 bytes)
├── System Overview.md             (0 bytes)
└── android/
    ├── settings.gradle.kts, build.gradle.kts, gradle.properties
    ├── gradle/wrapper/ (Gradle 9.8.1)
    ├── local.properties (sdk.dir)
    ├── *.log (assemble-debug, assemble-m1-final, assemble-review-run, test-milestone1-run, test-review-run)
    ├── build/reports/problems/problems-report.html
    └── app/
        ├── build.gradle.kts
        └── src/
            ├── main/
            │   ├── AndroidManifest.xml
            │   ├── kotlin/ai/anibus/  (37 files)
            │   └── res/ (values, mipmap-anydpi-v26, drawable, xml)
            └── test/ (19 files: 17 unit tests + 2 fakes)
```

Main Kotlin sources by package (`android/app/src/main/kotlin/ai/anibus/`):

| Package | Files |
|---|---|
| *(root)* | `MainActivity.kt`, `AnibusApplication.kt` |
| `conversation` | `ConversationViewModel.kt`, `ConversationEngine.kt`, `AiRuntime.kt` |
| `data` | `Message.kt` |
| `provider` | `Core.kt`, `LlmProvider.kt`, `WireJson.kt`, `Tools.kt`, `CredentialStore.kt`, `SecretKeystoreStore.kt`, `ProviderRuntime.kt`, `HttpTransport.kt`, `OpenAiProvider.kt`, `GeminiProvider.kt`, `AnthropicProvider.kt` |
| `ui` | `AnibusApp.kt`, `ConversationStates.kt`, `MessageFormatting.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`, `theme/AnibusTheme.kt`, `spirit/AnibusSpirit.kt` |
| `control` | `UiNode.kt`, `TaskExecutor.kt`, `SensitiveScreenGuard.kt`, `ScreenSession.kt`, `PhoneToolCatalog.kt`, `P0GuardedToolExecutionGateway.kt`, `NodeFinder.kt`, `ControlToolGateway.kt`, `ControlCoordinator.kt`, `Commands.kt`, `CommandParser.kt`, `AnibusAccessibilityService.kt`, `ActionPolicy.kt` |

Total: 37 main Kotlin files, 19 test Kotlin files (17 test classes + fakes).

---

## 4. Build configuration

Root `android/build.gradle.kts`: AGP `9.4.1`; Kotlin Compose compiler plugin `2.3.21`; deliberately no `org.jetbrains.kotlin.android` (comment: AGP 9 ships built-in Kotlin support).

App `android/app/build.gradle.kts`:
- plugins: `com.android.application`, `org.jetbrains.kotlin.plugin.compose`
- namespace / applicationId: `ai.anibus`
- compileSdk 36, minSdk 28, versionCode 1, versionName "0.1.0"
- Java 11 source/target compatibility
- `targetSdk` is **not set explicitly**; the file comment says AGP 9 defaults it to compileSdk (36)
- release build: minify disabled; proguard files: default optimize file + `proguard-rules.pro`
- Dependencies: activity-compose 1.11.0, core-ktx 1.17.0, lifecycle-runtime-ktx 2.10.0, lifecycle-viewmodel-compose 2.10.0, kotlinx-coroutines-core 1.9.0, Compose BOM 2025.01.00 (ui, ui-graphics, foundation, material3)
- Test deps: junit 4.13.2, kotlinx-coroutines-test 1.9.0

`gradle.properties`: jvmargs `-Xmx2048m -Dfile.encoding=UTF-8`, parallel, caching, `android.useAndroidX=true`, nonTransitiveRClass, jetifier off.
`gradle/wrapper/gradle-wrapper.properties`: Gradle 9.8.1.
`local.properties`: `sdk.dir=C:/Users/Welcome/AppData/Local/Android/Sdk` (machine-specific; present in repo).

---

## 5. Android integration (manifest, service, resources)

`AndroidManifest.xml`:
- Permission: only `android.permission.INTERNET`.
- Application: `android:name=".AnibusApplication"`, allowBackup=true, icon `@mipmap/ic_launcher`, label `@string/app_name`, theme `@style/Theme.Anibus`.
- Activity `.MainActivity`: exported, launcher intent filter, theme `Theme.Anibus`, `windowSoftInputMode="adjustResize"`.
- Service `.control.AnibusAccessibilityService`: exported=true, permission `android.permission.BIND_ACCESSIBILITY_SERVICE`, action `android.accessibilityservice.AccessibilityService`, meta-data resource `@xml/anibus_accessibility_service`.
- `<queries>` block for MAIN/LAUNCHER package visibility.

Service config `res/xml/anibus_accessibility_service.xml`: `accessibilityEventTypes="typeWindowStateChanged"`, `accessibilityFlags="flagDefault"`, `canPerformGestures="true"`, `canRetrieveWindowContent="true"`, `notificationTimeout="100"`.

Values: app_name "Anibus"; accessibility label "Anibus Phone Control"; colors anibus_background #0B0F14, anibus_teal #5EEAD4; theme `Theme.Anibus` (dark, parent `android:Theme.Material.NoActionBar`). Icon resources only in `mipmap-anydpi-v26` and one `drawable/ic_launcher_foreground.xml`. No other layouts, no assets, no fonts.

`AnibusAccessibilityService` implements `ScreenSession` over the real accessibility tree: `currentForegroundApp()`, `captureTree()` (UiNode projection incl. enabled/selected/focused/editable/password), tap via coordinates, scroll via drag, goHome/goBack via global actions, openAppByLabel (chrome/browser aliases, settings intent, launcher intent match), openSettingsPage (wifi/wi-fi/wlan), openUrl (ACTION_VIEW), typeText (only the focused editable node via ACTION_SET_TEXT). Events sampled on demand.

---

## 6. Architecture and execution paths

### 6.1 Layering

```
┌─────────────────────────────────────────────────────────┐
│ UI (Compose)                                             │
│ AnibusApp → AnibusScreen / ConversationArea / InputBar  │
│ SettingsScreen + SettingsViewModel                      │
└──────────────┬──────────────────────────────────────────┘
               │ ViewModels (application-scoped ProviderRuntime)
┌──────────────▼──────────────────────────────────────────┐
│ Runtime: ProviderRegistry + ConversationRuntime (AiRuntime) │
│ Adapters: OpenAiProvider, GeminiProvider, AnthropicProvider │
└──────────────┬──────────────────────────────────────────┘
               │ provider-neutral models: LlmProvider, ToolRegistry,
               │ ProviderStreamEvent, JsonValue, MessageContent, ToolCallRequest/Result
┌──────────────▼──────────────────────────────────────────┐
│ Control layer                                                │
│ CommandParser → PhoneTask → ActionPolicy verdict           │
│ ControlToolGateway (P0GuardedToolExecutionGateway bridge)  │
│ ControlCoordinator (typed approval, TTL/fingerprint bind) │
│ TaskExecutor → NodeFinder → SensitiveScreenGuard →       │
│            ScreenSession (AnibusAccessibilityService)     │
└─────────────────────────────────────────────────────────┘
```

### 6.2 LLM conversation path

User text (InputBar) → `ConversationViewModel` → `ConversationEngine` (submissions, turn/message ids) → `AiRuntime` registry/runtime → adapter `complete`/`stream` → `ProviderStreamEvent`s (Started, ContentDelta, ToolCallDelta, ToolCallReady, UsageReported, Completed) → message list. Model-requested tool calls → `ToolRegistry` → `ToolExecutionGateway`. The P0 boundary is the sealed `ai.anibus.control.P0GuardedToolExecutionGateway`; the concrete bridge is `ControlToolGateway`, which maps tool names to `PhoneTask`s, consults `ActionPolicy`, and either refuses (FORBIDDEN), parks (NEEDS_APPROVAL), or executes (GRANTED) via `ControlCoordinator`. Executed tool results are fed back to the model; replayed tool call ids are rejected; invalid/unknown calls are returned as tool results; provider/stream errors become structured terminal events; cancellation propagates into provider streams.

### 6.3 Typed command path

Natural language → `CommandParser` (strict grammar; "and"-split only if every chunk parses; bare `open wifi/wi-fi/wlan` → OpenSettings("wifi"); `open <url>` → OpenUrl; `search <query>` → WebSearch; `find <label> and tap`; `tap <label>`; `scroll up/down`; `home`; `back`; `type <text>`) → `ActionPolicy.verdict` (forbidden word/phrase list first; safeApps list; defaults: home/back/scroll granted; find_and_tap, type_text, open_url, web_search, open of unknown app → NEEDS_APPROVAL; destructive keywords → FORBIDDEN) → `ControlCoordinator` typed approval (only "approve", "approve all", "deny", "cancel" unlock; TTL default 120 s; bindings: task, remaining tasks, bound foreground, tree fingerprint; chat re-render tolerance only while the own window stays foreground).

### 6.4 Device task execution path

TaskExecutor: find node (NodeFinder: case-insensitive substring on text/contentDescription, Unicode dash folding, own package never matches, tap target walks to clickable ancestor) → SensitiveScreenGuard (fail-closed; blocks own app, null tree/foreground, mismatch, unreadable text, banking/financial/UPI/PIN/password/masked/unlabeled) → staleness re-check (TreeSignature: order-stable per-node encoding incl. package, text, contentDescription, className and state flags; before/after comparisons) → dispatch via ScreenSession (tap, scroll drag, home, back, openAppByLabel, openSettingsPage, openUrl, typeText→focused editable only) → settle → after-signature compare → outcome Success / Failed / NoVisibleChange. Wi-Fi tasks require positive destination evidence (strong markers: "wlan", "saved networks", "available networks", "add network", or whole-word wifi/wlan newly appearing).

Mermaid diagrams:

```mermaid
flowchart LR
    UI["Compose UI<br/>AnibusApp / Settings / Conversation"] --> VM["ViewModels"]
    VM --> RT["ProviderRuntime / ProviderRegistry"]
    RT --> AD["Adapters: OpenAI-compatible, Gemini, Anthropic"]
    AD --> NET["HTTP"]
    CP["CommandParser -> PhoneTask"] --> AP["ActionPolicy"]
    CP --> CC["ControlCoordinator typed approval"]
    AP -->|FORBIDDEN / NEEDS_APPROVAL / GRANTED| CC
    CC --> TX["TaskExecutor"]
    TX --> NF["NodeFinder"]
    NF --> SS["ScreenSession (AnibusAccessibilityService)"]
    TX --> SG["SensitiveScreenGuard"]
    TX --> SIG["TreeSignature staleness re-check"]
    GW["ControlToolGateway<br/>(P0GuardedToolExecutionGateway bridge)"] -.-> CC
```

```mermaid
sequenceDiagram
    participant M as Model (provider)
    participant R as ToolRegistry / AiRuntime
    participant G as ControlToolGateway
    participant C as ControlCoordinator
    participant T as TaskExecutor
    participant S as ScreenSession (accessibility)
    M)->>R: tool call (name + args)
    R->>G: ToolCallRequest
    G->>G: map to PhoneTask; ActionPolicy.verdict
    G->>C: executeTask(task)
    C-->>G: REQUIRES_APPROVAL if NEEDS_APPROVAL (TTL/fingerprint bound)
    C->>T: run task if GRANTED
    T->>S: find node, dispatch tap/scroll/home/back/open/type
    S-->>T: outcome + tree signature
    T-->>C: Success/Failed/NoVisibleChange
    C-->>G: ToolCallResult (fed back to model)
    Note over M,R: replayed tool call ids are rejected; invalid calls return as tool results
```

---

## 7. Feature inventory

Status legend (as used in the table):
- **IMPLEMENTED** — code present and covered by unit tests.
- **PARTIAL** — code present, some paths untested.
- **STUB** — placeholder; non-functional by design.
- **MISSING** — no implementation found.
- **UNVERIFIED** — implementation present but no tests found.

| # | Feature | Status | Evidence / notes |
|---|---|---|---|
| 1 | Provider registry UI: add/edit/remove providers, manual model entries | IMPLEMENTED | `SettingsScreen.kt`, `SettingsViewModel.kt` (form with add/edit; remove button; "Test connection", "Load models") |
| 2 | API key input (masked, CharArray, zeroize) | IMPLEMENTED | PasswordVisualTransformation + zeroize on edit (`SettingsViewModel.kt`) |
| 3 | Keystore-backed key storage (AES-GCM 256, alias per provider, Base64 ciphertext in SharedPreferences file) | IMPLEMENTED | `SecretKeystoreStore.kt`, `CredentialStore.kt`; tests in `Utf8SecretCodecTest.kt` |
| 4 | OpenAI-compatible adapter (chat completions, SSE streaming, tool calls, usage, model list) | IMPLEMENTED | `OpenAiProvider.kt`; 27 tests in `OpenAiProviderTest.kt` |
| 5 | Gemini adapter (generateContent, function declarations, SSE streaming, tool calls, usage, finishReason mapping, schema conversion) | IMPLEMENTED | `GeminiProvider.kt`; 6 tests in `GeminiProviderTest.kt` |
| 6 | Anthropic adapter (messages API, tool_use/input_json_delta, role alternation, message_stop) | UNVERIFIED | code present (691 lines) but **no test file** |
| 7 | Provider streaming (Started/ContentDelta/ToolCallDelta/ToolCallReady/UsageReported/Completed) | PARTIAL | OpenAI + Gemini tested; Anthropic unverified |
| 8 | Strict JSON (WireJson RFC 8259 parser/serializer, node/nesting budgets, duplicate keys last-wins) | IMPLEMENTED | `WireJson.kt`; 30 tests in `WireJsonTest.kt` |
| 9 | Tool schema → Gemini schema conversion (renderGeminiSchema) | IMPLEMENTED | `WireJson.kt`; tests in `WireJsonTest.kt` |
| 10 | Voice input (mic) | STUB | `AnibusApp.kt:381`: `MicrophoneButton(state = MicrophoneUiState.UNAVAILABLE, onClick = null)` |
| 11 | Voice output (TTS) | MISSING | no TTS code found |
| 12 | Natural-language command parsing (open/tap/find and tap/scroll up/down/home/back/type/search/open url/open wifi/wi-fi/wlan) | IMPLEMENTED | `CommandParser.kt`; 25 tests in `CommandParserTest.kt` |
| 13 | Action policy (forbidden keywords, safeApps list, approval defaults) | IMPLEMENTED | `ActionPolicy.kt`; 7 tests in `ActionPolicyTest.kt` |
| 14 | Typed-approval state machine (approve/approve all/deny/cancel, TTL 120 s, foreground + screen fingerprint binding, single-use, chat re-render tolerance) | IMPLEMENTED | `ControlCoordinator.kt`; 16 tests in `ControlCoordinatorTest.kt` |
| 15 | Model-requested tool execution loop (tool → gateway → task → result back to model; replay protection; invalid/unknown → tool results; cancellation propagation) | IMPLEMENTED | `Core.kt`/`Tools.kt` invariants + `AiRuntime.kt` + tests in `AiRuntimeTest.kt` |
| 16 | Accessibility-driven task execution (find_and_tap, scroll, home, back, open_app, open_settings, open_url, web_search, type_text via `ScreenSession`) | IMPLEMENTED | `TaskExecutor.kt`, `AnibusAccessibilityService.kt`; unit tests use `FakeScreenSession` |
| 17 | Sensitive screen guard (banking/financial/UPI/PIN/password/masked/unlabeled; fail-closed on null tree/foreground/mismatch/own app) | IMPLEMENTED | `SensitiveScreenGuard.kt`; 14 tests in `SensitiveScreenGuardTest.kt` |
| 18 | Tree staleness re-check (TreeSignature; seek → re-capture → guard → dispatch → settle → compare) | IMPLEMENTED | `TaskExecutor.kt`; tests in `TaskExecutorTest.kt` |
| 19 | Wi-Fi destination evidence gating | IMPLEMENTED | tests in `TaskExecutorTest.kt` (saved networks / available networks / stock AOSP markers) |
| 20 | Settings app opening incl. wifi/wi-fi/wlan and lookalike-package rejection | IMPLEMENTED | `AnibusAccessibilityService.openSettingsPage`; tests in `TaskExecutorTest.kt` |
| 21 | Message rendering (plain text, fenced code blocks with language label, unclosed fence as text, multiple fences) | IMPLEMENTED | `MessageFormatting.kt`; 4 tests in `MessageFormattingTest.kt` |
| 22 | Spirit (Canvas) background animation | IMPLEMENTED | `ui/spirit/AnibusSpirit.kt` (deprecation warning, see §10) |
| 23 | SettingsScreen / SettingsViewModel unit tests | MISSING | no test files for these UI classes |
| 24 | Instrumented/UI tests (androidTest) | MISSING | no `androidTest` source set found |
| 25 | AnthropicProvider unit tests | MISSING | no test file (see #6) |

Unit test files and counts (17 test files + 2 fakes):

| Test file | Tests |
|---|---:|
| `ConversationEngineTest` | 3 |
| `MessageFormattingTest` | 4 |
| `ActionPolicyTest` | 7 |
| `TaskExecutorTest` | 39 |
| `SensitiveScreenGuardTest` | 14 |
| `PhoneToolCatalogTest` | 2 |
| `NodeFinderTest` | 11 |
| `ControlToolGatewayTest` | 4 |
| `ControlCoordinatorTest` | 16 |
| `CommandParserTest` | 25 |
| `ConversationViewModelTest` | 8 |
| `AiRuntimeTest` | 13 |
| `WireJsonTest` | 30 |
| `Utf8SecretCodecTest` | 7 |
| `OpenAiProviderTest` | 27 |
| `HttpTransportTest` | 10 |
| `GeminiProviderTest` | 6 |
| **Total** | **226** |

Fakes: `control/FakeScreenSession.kt`, `provider/FakeHttpServer.kt`.

---

## 8. Markdown documentation index

| File | Size | Content |
|---|---:|---|
| `AI Architecture Deliverable - Cactus & Complete AI Runtime.md` | 31,226 | Has content: research report on "Cactus" (Needle 3) + complete AI architecture proposal |
| `Anibus Dashboard.md` | 0 | empty |
| `Current Status.md` | 0 | empty |
| `Decision Log.md` | 0 | empty |
| `Roadmap.md` | 0 | empty |
| `System Overview.md` | 0 | empty |
| `Vision.md` | 0 | empty |
| `AGENTS.md` | 2,399 | auto-loaded agent notes (persona, graphify rules) |

Note: the "AI Architecture Deliverable" doc says implementation starts only after authorization, while substantial code already exists — a documentation/code contradiction worth resolving.

---

## 9. Dependencies

Runtime (app `build.gradle.kts`): activity-compose 1.11.0, core-ktx 1.17.0, lifecycle-runtime-ktx 2.10.0, lifecycle-viewmodel-compose 2.10.0, kotlinx-coroutines-core 1.9.0, Compose BOM 2025.01.00 (ui, ui-graphics, foundation, material3).
Test: junit 4.13.2, kotlinx-coroutines-test 1.9.0.
Build: AGP 9.4.1, Kotlin Compose plugin 2.3.21, Gradle wrapper 9.8.1.

No other third-party libraries (no OkHttp/Retrofit/etc.; HTTP uses `HttpURLConnection` via `HttpTransport` with injectable transport for tests).

---

## 10. Build and test results (from logs in `android/`)

| Log | Result | Details |
|---|---|---|
| `assemble-debug.log` | BUILD SUCCESSFUL | 8 s; 36 actionable tasks: 3 executed, 33 up-to-date |
| `assemble-m1-final.log` | BUILD SUCCESSFUL | 4 s; 36 actionable tasks: all up-to-date |
| `assemble-review-run.log` | BUILD SUCCESSFUL | 38 s; 36 actionable tasks: 36 executed |
| `test-review-run.log` | BUILD SUCCESSFUL | 3 s; 24 actionable tasks: 1 from cache, 23 up-to-date |
| `test-milestone1-run.log` | BUILD FAILED | 59 s; 19 actionable tasks: 19 executed; failure: `:app:bundleDebugClassesToRuntimeJar` → `FileSystemException`: classes.jar "is being used by another process" — environment file lock, not a code error |

No unit-test result XMLs exist under `android/build/test-results/` in this checkout, so individual test pass/fail counts are not recorded in the repo. `android/build/reports/problems/problems-report.html` exists.

Compiler warnings observed (in `assemble-review-run.log` and `test-milestone1-run.log`):
- `AnibusAccessibilityService.kt:94:29` and `:107:27`: "The corresponding parameter in the supertype 'ScreenSession' is named 'screenHeightPx'" — override parameter names in `AnibusAccessibilityService` differ from the interface.
- `AnibusSpirit.kt:167:21`: `quadraticBezierTo` is deprecated; use `quadraticTo()`.

---

## 11. Known bugs and limitations

1. **Quote-nesting bug in `ControlToolGateway.refusalMessage`** (`ControlToolGateway.kt:118` for FindAndTap, `:122` for TypeText): messages render as `I can't do "find and tap "LABEL"" — ...` (nested quotes) instead of a cleanly quoted command. Also inconsistent separators: most messages use " - " while Scroll/Home/Back use " — ".
2. **Voice input is a stub** (`AnibusApp.kt:381`): the mic button is always `UNAVAILABLE` with `onClick = null`; no mic permission, no recognition, no voice pipeline.
3. **targetSdk is unset** (defaults to compileSdk 36 under AGP 9) — should be set explicitly for clarity/future proofing.
4. **Six top-level `.md` files are 0 bytes** (Anibus Dashboard, Current Status, Decision Log, Roadmap, System Overview, Vision).
5. **No tests for the Anthropic adapter** (code exists, untested).
6. **No UI/instrumented tests** (no `androidTest` source set; SettingsScreen/SettingsViewModel not unit-tested).
7. **No recorded unit-test results** in the repo (no test-results XMLs).
8. **`test-milestone1-run.log` failure is environmental** (classes.jar file lock), not a compile/test failure.
9. **Kotlin warnings** listed in §10 (ScreenSession override param names; deprecated `quadraticBezierTo`).
10. Documentation/code contradiction: the architecture deliverable says implementation waits for authorization; code is already extensive.
11. Only `INTERNET` permission is declared; the accessibility service has `canRetrieveWindowContent="true"` (privacy-sensitive by design, mitigated by the SensitiveScreenGuard, but the service itself can read the tree).

---

## 12. Missing features (beyond stubs/limitations)

- Voice input (mic) — stub.
- Voice output / text-to-speech.
- Instrumented/UI tests.
- Unit tests for the Anthropic adapter and for Settings/ConversationViewModel UI behavior beyond the existing ViewModel tests.
- Explicit `targetSdk`.
- Structured-output enforcement (a `supportsStructuredOutput` capability flag exists in `Core.kt`; no adapter test or implementation found).
- Notification support (no POST_NOTIFICATIONS permission or code).
- Release minification is disabled (release build currently unminified).

---

## 13. Security observations

- Only `INTERNET` permission; no storage or SMS permissions.
- API keys: stored via Android Keystore (AES-GCM 256) and zeroized on edit; non-secret config in SharedPreferences; `Utf8SecretCodec` rejects malformed/truncated UTF-8 and unpaired surrogates.
- `HttpTransport` enforces byte-based body limits (tests: oversized body rejected by BYTE count).
- `WireJson` enforces node/nesting budgets (test: node budget exceeded) and rejects trailing content, unterminated strings/objects, invalid numbers.
- `SensitiveScreenGuard` fails closed and blocks banking/financial/UPI/PIN/password/masked/unlabeled surfaces; task execution re-checks the tree between capture and dispatch (`TaskExecutor`).
- Approval gating: destructive/unknown actions are refused or parked; only typed "approve"/"approve all" unlocks (no natural-language auto-grant).
- Manifest declares `allowBackup="true"` (app data backup; consider opting out if not needed).

---

## 14. Performance observations

- Tree-signature comparisons are order-stable and package-aware; used to detect any tree change before/after dispatches (staleness checks reduce tap/type misfires).
- TaskExecutor re-captures the tree (seek → staleness re-capture → guard → dispatch → settle → compare) instead of trusting a stale snapshot.
- Wi-Fi tasks require positive destination evidence, avoiding false "success" from a tap on a Wi-Fi toggle without evidence.
- WireJson has hard node/nesting budgets (DoS guard).
- HttpTransport has byte limits on bodies and read timeouts.
- Gemini streaming is SSE with a byte cap; OpenAI-compatible streaming emits deltas.

---

## 15. Recommendations (prioritized)

1. Re-run the milestone test in a clean environment (the `test-milestone1-run.log` failure was a file lock, not code) and commit the test-result XMLs so results are auditable.
2. Fix the `refusalMessage` quote nesting for `find_and_tap` and `type_text` in `ControlToolGateway.kt`.
3. Align the override parameter names in `AnibusAccessibilityService` with the `ScreenSession` interface to clear the Kotlin warnings.
4. Replace deprecated `quadraticBezierTo` with `quadraticTo` in `ui/spirit/AnibusSpirit.kt`.
5. Add `AnthropicProviderTest`; consider UI tests for `SettingsScreen`/`SettingsViewModel`.
6. Fill or remove the six 0-byte top-level `.md` files; reconcile the architecture deliverable with reality.
7. Set `targetSdk` explicitly (36) in `android/app/build.gradle.kts`.
8. If voice is a goal: replace the mic stub (feature 10) and add TTS (feature 11).
9. Consider enabling minify for release (currently disabled).
10. After any future code change, run `graphify update .` per repo AGENTS.md.

---

*End of report.*
