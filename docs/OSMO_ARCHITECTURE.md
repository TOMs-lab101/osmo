# OSMO Architecture

**Product:** OSMO  
**Package:** `ai.osmo`  
**Platform:** Android (minSdk 28, compileSdk 36)  
**UI:** Jetpack Compose (single Activity)

This document describes the OSMO application architecture. It reflects the **actual implemented code**, not the long-term vision. Where a capability is planned but not yet built, it is noted.

---

## 1. High-level architecture

OSMO is a single-Activity Android application built with Jetpack Compose. It is layered into three main concerns:

1. **UI layer** — Compose screens, ViewModels, theme, and a decorative "spirit" canvas animation.
2. **Runtime / AI layer** — provider registry, conversation runtime, model adapters (OpenAI-compatible, Gemini, Anthropic), and strict JSON handling.
3. **Control layer** — natural-language command parsing, action policy, typed-approval coordination, guarded task execution, and an Android accessibility-service bridge.

```
┌─────────────────────────────────────────────────────────────┐
│                      UI (Compose)                            │
│  OsmoApp → OsmoScreen / ConversationArea / InputBar          │
│  SettingsScreen + SettingsViewModel                          │
│  OsmoTheme + OsmoSpirit (canvas animation)                   │
└──────────────────┬───────────────────────────────────────────┘
                   │ ViewModels hold application-scoped OsmoApplication state
┌──────────────────▼───────────────────────────────────────────┐
│               Runtime: ProviderRegistry + AiRuntime            │
│  Adapters: OpenAI-compatible • Gemini • Anthropic             │
│  Models: LlmProvider, ToolRegistry, ProviderStreamEvent       │
└──────────────────┬───────────────────────────────────────────┘
                   │ provider-neutral models + tool-call requests/results
┌──────────────────▼───────────────────────────────────────────┐
│                     Control layer                             │
│  CommandParser → PhoneTask → ActionPolicy verdict            │
│  ControlToolGateway (P0GuardedToolExecutionGateway bridge)   │
│  ControlCoordinator (typed approval, TTL + fingerprint bind) │
│  TaskExecutor → NodeFinder → SensitiveScreenGuard            │
│  → ScreenSession (OsmoAccessibilityService)                  │
└─────────────────────────────────────────────────────────────┘
```

---

## 2. Frontend (UI)

- **Single Activity:** `MainActivity` (exported, launcher, theme `Theme.Osmo`, `adjustResize`).
- **Single Compose root:** `OsmoApp` hosts `OsmoScreen`, which renders either the **conversation** or the **settings** screen.
- **Conversation UI** (`OsmoApp.kt`):
  - `ConversationHeader` — "OSMO" / "PHONE ASSISTANT".
  - `ConversationArea` — scrollable message list; messages rendered as bubbles via `MessageRow`/`MessageBubble`.
  - `MessageBody` / `MessageFormatting` — plain text and fenced code-block segmentation (`Text` / `Code` segments); unclosed fences stay visible as text.
  - `SystemNotice` — honest system notices (e.g. no model selected, auth error).
  - `InputBar` — text send + `MicrophoneButton` in state `MicrophoneUiState.UNAVAILABLE` with `onClick = null` (**voice is a stub**).
  - `OsmoSpirit` — decorative infinite Canvas animation (LinearEasing / RepeatMode).
- **Settings UI** (`SettingsScreen.kt`, `SettingsViewModel.kt`):
  - Full-screen provider registry: add / edit / remove providers.
  - Masked API-key input (`PasswordVisualTransformation`, `CharArray`, zeroize on edit).
  - Connection probes: "Test connection" / "Load models".
  - Manual model entries; model selection handed to `ConversationViewModel`.
- **Theme** (`theme/OsmoTheme.kt`): dark Material3 color scheme; near-black slate background, glass surfaces, teal accent (`osmo_teal` #5EEAD4).

### Known UI limitation
- `MicrophoneButton(state = MicrophoneUiState.UNAVAILABLE, onClick = null)` — voice input exists only as a disabled placeholder. No microphone permission, no recognition pipeline, no TTS.

---

## 3. Business logic / conversation runtime

Located in `ai.osmo.conversation` and `ai.osmo.provider`.

### Provider abstraction (`LlmProvider`)
A provider-neutral adapter boundary with:
- `complete`, `stream`, `listModels`
- Capabilities: `supportsStreaming`, `supportsModelDiscovery`, `supportsToolCalling`, `supportsUsageReporting`, `supportsDeviceLogin`, `supportsStructuredOutput`
- Stream events: `Started`, `ContentDelta`, `ToolCallDelta`, `ToolCallReady`, `UsageReported`, `Completed`
- Models: `JsonValue`, `MessageContent`, `ConversationMessage`, `ToolCallRequest`, `ToolCallResult` with invariants (e.g. TOOL role must carry `toolResult`; only ASSISTANT may request tools).

### Adapters
| Adapter | Auth | Notes |
|---|---|---|
| `OpenAiProvider` | Bearer token | OpenAI-compatible chat completions, SSE streaming, tool calls, usage, model list |
| `GeminiProvider` | `x-goog-api-key` | `generateContent`, function declarations, SSE streaming with byte cap, STOP→TOOL_CALLS finishReason mapping |
| `AnthropicProvider` | `x-api-key` + `anthropic-version 2023-06-01` | messages API, `tool_use` / `input_json_delta`, role alternation, `message_stop` end signal |

> `AnthropicProvider` exists in code (691 lines) but **has no dedicated unit tests** — its behavior is UNVERIFIED by tests.

### Runtime (`AiRuntime`)
- `ProviderRegistry` keyed by `providerId + accountId`, requiring unique identities; `find(id)` convenience for single-account providers.
- `ModelCatalog` queries only live adapter model discovery; never invents a model list; validates provider ownership and distinct model ids.
- `ConversationRuntime` manages turns; provider errors become structured terminal events; cancellation reaches provider streams; completion fallback for non-streaming providers; replayed tool-call ids are rejected.

### Secrets
- `CredentialStore` interface + `SecretKeystoreStore` (AES-GCM 256-bit in Android Keystore, alias per provider `osmo-p<providerId>`, Base64 ciphertext in a SharedPreferences file).
- Non-secret config persisted in SharedPreferences; version bump on config change.
- `Utf8SecretCodec` validates UTF-8 (rejects malformed/truncated input and unpaired surrogates).

### JSON (`WireJson`)
Hand-rolled strict RFC 8259 parser/serializer with node/nesting budgets, duplicate-key last-wins, control-character escaping, and `renderGeminiSchema` (strips `additionalProperties`, keeps enum/bounds).

---

## 4. AI orchestration & tool calling

The conversation loop:
1. User text → `ConversationViewModel` → `ConversationEngine` (submissions, turn/message ids).
2. `AiRuntime` registry/runtime → adapter `complete`/`stream` → `ProviderStreamEvent`s → message list.
3. Model-requested tool calls → `ToolRegistry` → `ToolExecutionGateway`.
4. The P0 boundary is the sealed `ai.osmo.control.P0GuardedToolExecutionGateway`; the concrete bridge is `ControlToolGateway`.
5. `ControlToolGateway` maps tool names to `PhoneTask`s, consults `ActionPolicy`, and either refuses (FORBIDDEN), parks (NEEDS_APPROVAL), or executes (GRANTED) via `ControlCoordinator`.
6. Executed tool results are fed back to the model; replayed tool-call ids rejected; invalid/unknown calls returned as tool results; provider/stream errors become structured terminal events; cancellation propagates into provider streams.

Generated phone tools (`PhoneToolCatalog`): `open_app`, `open_settings`, `open_url`, `web_search`, `find_and_tap`, `scroll`, `home`, `back`, `type_text`.

---

## 5. Action policy (`ActionPolicy`)

Verdicts: `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`.

- **Forbidden keywords** (checked first, whole-word/phrase boundary): `uninstall`, `delete`, `pay`, `transfer`, `reset`, `erase`, `send message`, `send a message`, `send sms`, `send text`, `message`.
- **Safe apps** (granted without approval): settings, calculator, clock, calendar, search, statusbar, system, system settings, modernized settings.
- Defaults: `home`/`back`/`scroll` → GRANTED; `open` of unknown app → NEEDS_APPROVAL; `open_settings`/`open_url`/`web_search`/`find_and_tap`/`type_text` → forbidden check then NEEDS_APPROVAL.

---

## 6. Typed approval (`ControlCoordinator`)

State machine over approval keywords only: `approve`, `approve all`, `deny`, `cancel`.

- A pending run binds: task + remaining tasks + bound foreground + tree fingerprint + expiry (monotonic clock; default TTL **120 s**).
- `approvalStillValid` checks TTL, foreground binding, and screen fingerprint (chat re-render tolerance: an unchanged self-rooted tree is accepted while the foreground stays the app's own package).
- Approval is single-use; unrelated chat text while a run is pending keeps it pending; deny cancels; closing clears pending.
- Compound runs pause once and re-ask for every remaining step.

---

## 7. Device task execution (`TaskExecutor` + `OsmoAccessibilityService`)

`TaskExecutor` P0 protocol:
1. `findAndTap` / type / scroll → seek node → staleness re-capture (`TreeSignature`) → `SensitiveScreenGuard` → dispatch → settle → after-signature compare.
2. Outcome: `Success` / `Failed` / `NoVisibleChange`.
3. `TreeSignature` — order-stable per-node encoding (package, text, contentDescription, className, state flags: clickable/enabled/selected/focused/editable/password), bracket-delimited.
4. Wi-Fi tasks require positive destination evidence (strong markers "wlan"/"saved networks"/"available networks"/"add network", or whole-word `wifi`/`wlan` newly appearing).
5. `openApp` waits for foreground to leave the app's own package; verifies settings launches against real settings packages (`com.android.settings`, `com.android.settings.intelligence`, `com.miui.securitycenter`, prefix `com.android.settings.`).
6. `typeText` requires a focused editable node (positive evidence only), guard + re-capture + signature check before dispatch.

`OsmoAccessibilityService` implements `ScreenSession` over the live Android accessibility tree:
- `currentForegroundApp()`, `captureTree()` (deep-copied `UiNode`: text, contentDescription, clickable, className, packageName, bounds, enabled, selected, focused, editable, password, children).
- Tap via coordinate stroke (horizontal line); scroll via drag with clamped endpoints.
- `goHome`/`goBack` via global actions.
- `openAppByLabel` — chrome/browser aliases → `com.android.chrome`; "settings"-containing labels → `ACTION_SETTINGS`; else launcher intent match (exact → substring label → substring package).
- `openSettingsPage` — `wifi`/`wi-fi`/`wlan` → `ACTION_WIFI_SETTINGS`.
- `openUrl` — `ACTION_VIEW`.
- `typeText` — targets only the **focused** editable node via `ACTION_SET_TEXT` (no broader fallback).
- Service config: `typeWindowStateChanged`, `flagDefault`, `canPerformGestures=true`, `canRetrieveWindowContent=true`, `notificationTimeout=100`.

---

## 8. Data flow

```
User text
  │
  ▼
InputBar → ConversationViewModel
  │
  ▼
ConversationEngine (turn + message ids)
  │
  ▼
AiRuntime / ProviderRegistry
  │
  ├──────────────► Adapter (OpenAI / Gemini / Anthropic) ──► Provider (cloud API)
  │                                                   │
  │                                                   ▼
  │                                          ProviderStreamEvent
  │                                                   │
  │                                                   ▼
  │                                         Message list (UI)
  │
  └─► Model requests tool call ──► ToolRegistry ──► ToolExecutionGateway
                                               │
                                               ▼
                                         ControlToolGateway
                                               │
                                     ActionPolicy verdict
                          FORBIDDEN ─────► refuse (never execute)
                          NEEDS_APPROVAL ──► ControlCoordinator (typed approve/deny, TTL+fingerprint)
                          GRANTED ─────────► execute via TaskExecutor
                                               │
                                               ▼
                                         ScreenSession (accessibility)
                                               │
                                         device side effect
                                               │
                                         ToolCallResult → back to model
```

---

## 9. Android integration

See `docs/ANDROID_INTEGRATION.md` for permissions, accessibility service, intents, and restrictions.

---

## 10. Accuracy statement

This document describes implemented code. Capabilities marked as stubs (voice) or missing (TTS, offline/local AI, UI tests, notifications) are **not** present. No capability is claimed solely because a class exists; each claim is traceable to source or tests.
