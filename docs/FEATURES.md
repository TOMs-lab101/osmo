# OSMO — Feature Inventory

**Product:** OSMO  
**Package:** `ai.osmo`  
**Source of truth:** `android/app/src/main/kotlin/ai/osmo/` and `android/app/src/test/kotlin/ai/osmo/`  
**Baseline:** Phase-1 codebase audit (`ANIBUS_CODEBASE_AUDIT.md`)

---

## Status definitions

| Status | Meaning |
|---|---|
| **IMPLEMENTED** | Code present and covered by unit tests. |
| **PARTIAL** | Code present, but some paths or providers are untested. |
| **STUB** | Placeholder present; non-functional by design. |
| **MISSING** | No implementation found. |
| **UNVERIFIED** | Implementation present but no dedicated tests found. |

---

## Feature table

| # | Feature | Status | Description | Implementation location | Dependencies | Limitations | Future improvements |
|---|---|---:|---|---|---|---|---|
| 1 | Provider registry UI (add / edit / remove providers) | IMPLEMENTED | Full-screen settings form for providers; save & test; remove button | `ui/SettingsScreen.kt`, `ui/SettingsViewModel.kt` | `ProviderRuntime`, `CredentialStore` | No UI tests exist | Add Settings unit tests + UI tests |
| 2 | Masked API-key input + zeroize | IMPLEMENTED | `PasswordVisualTransformation`, `CharArray`, zeroed on edit | `ui/SettingsViewModel.kt` | — | None known | — |
| 3 | Connection probes ("Test connection", "Load models") | IMPLEMENTED | Provider connection test and model discovery trigger | `ui/SettingsScreen.kt` | Provider adapters | — | — |
| 4 | Manual model entries + model selection | IMPLEMENTED | Free-form model entry; selection handed to ConversationViewModel | `ui/SettingsScreen.kt`, `conversation/ConversationViewModel.kt` | — | — | Persist last-selected model |
| 5 | OpenAI-compatible provider | IMPLEMENTED | Chat completions, SSE streaming, tool calls, usage, model list | `provider/OpenAiProvider.kt` | `HttpTransport`, `WireJson` | Cloud API only; requires key | — |
| 6 | OpenAI provider tests | IMPLEMENTED | 27 tests | `provider/OpenAiProviderTest.kt` | `FakeHttpServer` | — | — |
| 7 | Gemini provider | IMPLEMENTED | `generateContent`, function declarations, SSE streaming (byte cap), STOP→TOOL_CALLS mapping, usage, schema conversion | `provider/GeminiProvider.kt` | `HttpTransport`, `WireJson` | Cloud API only; requires key | 6 tests only; expand coverage |
| 8 | Gemini provider tests | IMPLEMENTED | 6 tests | `provider/GeminiProviderTest.kt` | `FakeHttpServer` | Limited coverage | Add more cases |
| 9 | Anthropic provider | UNVERIFIED | messages API, tool_use/input_json_delta, role alternation, message_stop | `provider/AnthropicProvider.kt` | `HttpTransport`, `WireJson` | **No tests** — behavior unverified | Add `AnthropicProviderTest` |
| 10 | Provider streaming (events) | PARTIAL | Started/ContentDelta/ToolCallDelta/ToolCallReady/UsageReported/Completed | `provider/LlmProvider.kt`, adapters | `HttpTransport` | OpenAI+Gemini tested; Anthropic not | Unify streaming test coverage |
| 11 | Model discovery | IMPLEMENTED | `ModelCatalog` queries live adapter discovery; never invents list | `conversation/AiRuntime.kt` | Providers | Cloud-dependent | Cache discovered models |
| 12 | Strict JSON (WireJson RFC 8259) | IMPLEMENTED | Parser/serializer, node/nesting budgets, duplicate keys last-wins, Gemini schema render | `provider/WireJson.kt` | — | Hand-rolled; budget limits | — |
| 13 | WireJson tests | IMPLEMENTED | 30 tests | `provider/WireJsonTest.kt` | — | — | — |
| 14 | Keystore-backed secret storage | IMPLEMENTED | AES-GCM 256 in Android Keystore, alias per provider, Base64 ciphertext in SharedPreferences | `provider/SecretKeystoreStore.kt`, `provider/CredentialStore.kt` | Android Keystore | Keystore-bound to device | Key rotation / backup |
| 15 | Secret codec tests | IMPLEMENTED | UTF-8 validation, rejects malformed/truncated/unpaired surrogates | `provider/Utf8SecretCodecTest.kt` | — | — | — |
| 16 | LLM conversation runtime | IMPLEMENTED | Turn/message ids, streaming draft, cancellation preserves partial output, auth errors surfaced honestly | `conversation/AiRuntime.kt`, `conversation/ConversationViewModel.kt`, `conversation/ConversationEngine.kt` | Providers, gateway | — | — |
| 17 | ConversationViewModel tests | IMPLEMENTED | 8 tests (no-model notice, not-configured, streaming, cancellation, auth error, tool call, approval) | `conversation/ConversationViewModelTest.kt` | Fakes | — | — |
| 18 | AiRuntime tests | IMPLEMENTED | 13 tests (registry, catalog, schema, tool loop, approval, replay protection, errors, cancellation) | `conversation/AiRuntimeTest.kt` | `FakeProvider`, `FakeHttpServer` | — | — |
| 19 | Voice input (microphone) | STUB | `MicrophoneButton(state = MicrophoneUiState.UNAVAILABLE, onClick = null)` — always disabled | `ui/OsmoApp.kt` (InputBar) | — | No mic permission, no recognition, no pipeline | Implement voice input |
| 20 | Voice output / TTS | MISSING | No TTS code found | — | — | Entirely absent | Add TTS |
| 21 | Natural-language command parsing | IMPLEMENTED | Strict grammar: open/tap/find-and-tap/scroll up-down/home/back/type/search/open-url/open-wifi | `control/CommandParser.kt` | — | Text-only commands | Voice-triggered commands |
| 22 | Command parser tests | IMPLEMENTED | 25 tests | `control/CommandParserTest.kt` | — | — | — |
| 23 | Action policy | IMPLEMENTED | Forbidden keywords, safe-apps list, verdicts FORBIDDEN/NEEDS_APPROVAL/GRANTED | `control/ActionPolicy.kt` | — | Keyword-based (not ML) | Refine policy |
| 24 | Action policy tests | IMPLEMENTED | 7 tests | `control/ActionPolicyTest.kt` | — | — | — |
| 25 | Typed-approval state machine | IMPLEMENTED | approve/approve all/deny/cancel, TTL 120 s, foreground + fingerprint binding, single-use, re-render tolerance | `control/ControlCoordinator.kt` | `TaskExecutor`, `ScreenSession` | — | — |
| 26 | Approval coordinator tests | IMPLEMENTED | 16 tests | `control/ControlCoordinatorTest.kt` | `FakeScreenSession` | — | — |
| 27 | Model-requested tool execution | IMPLEMENTED | Tool → gateway → task → result back to model; replay protection; invalid→tool result; cancellation | `provider/Core.kt`, `provider/Tools.kt`, `conversation/AiRuntime.kt`, `control/ControlToolGateway.kt` | Control layer | — | — |
| 28 | Tool gateway tests | IMPLEMENTED | 4 tests (forbidden, needs-approval, granted, unmapped) | `control/ControlToolGatewayTest.kt` | — | — | Fix refusalMessage quote nesting |
| 29 | Phone tool catalog | IMPLEMENTED | 9 generated tools + capability instructions | `control/PhoneToolCatalog.kt` | `ActionPolicy` | — | — |
| 30 | Tool catalog tests | IMPLEMENTED | 2 tests | `control/PhoneToolCatalogTest.kt` | — | — | — |
| 31 | Accessibility-driven task execution | IMPLEMENTED | find_and_tap, scroll, home, back, open_app, open_settings, open_url, web_search, type_text via ScreenSession | `control/TaskExecutor.kt`, `control/OsmoAccessibilityService.kt` | Android accessibility service | Requires accessibility permission granted by user | Expand task set |
| 32 | Task executor tests | IMPLEMENTED | 39 tests (staleness, guard, wifi evidence, settings packages, type-text focus) | `control/TaskExecutorTest.kt` | `FakeScreenSession` | Tests use fakes, not real service | Add integration tests |
| 33 | Sensitive-screen guard | IMPLEMENTED | Fail-closed: banking/financial/UPI/PIN/password/masked/unlabeled; blocks own app + mismatched trees | `control/SensitiveScreenGuard.kt` | `UiNode` | Heuristic keyword detection | Improve detection |
| 34 | Guard tests | IMPLEMENTED | 14 tests | `control/SensitiveScreenGuardTest.kt` | — | — | — |
| 35 | NodeFinder (tap-target resolution) | IMPLEMENTED | Case-insensitive substring match, dash folding, own-package exclusion, clickable-ancestor walk | `control/NodeFinder.kt` | `UiNode` | Substring matching can false-positive | Tighter matching |
| 36 | NodeFinder tests | IMPLEMENTED | 11 tests | `control/NodeFinderTest.kt` | — | — | — |
| 37 | Message rendering (code fences, plain text) | IMPLEMENTED | Fenced-code segmentation, unclosed fence visible, multiple fences | `ui/MessageFormatting.kt` | — | — | — |
| 38 | Message formatting tests | IMPLEMENTED | 4 tests | `ui/MessageFormattingTest.kt` | — | — | — |
| 39 | Conversation engine | IMPLEMENTED | Submissions, turn/message ids, ordering | `conversation/ConversationEngine.kt`, `data/Message.kt` | — | — | — |
| 40 | Conversation engine tests | IMPLEMENTED | 3 tests | `ConversationEngineTest.kt` | — | — | — |
| 41 | Spirit canvas animation | IMPLEMENTED | Decorative infinite Compose Canvas animation | `ui/spirit/OsmoSpirit.kt` | Compose | Deprecated `quadraticBezierTo` API warning | Replace with `quadraticTo` |
| 42 | HttpTransport | IMPLEMENTED | `HttpURLConnection`-based, injectable for tests, byte limits, status→error mapping | `provider/HttpTransport.kt` | — | No OkHttp/retries | — |
| 43 | HttpTransport tests | IMPLEMENTED | 10 tests | `provider/HttpTransportTest.kt` | `FakeHttpServer` | — | — |
| 44 | Fakes (ScreenSession, HttpServer) | IMPLEMENTED | In-process test doubles | `control/FakeScreenSession.kt`, `provider/FakeHttpServer.kt` | — | Test-only | — |
| 45 | Instrumented / UI tests | MISSING | No `androidTest` source set | — | — | No device/emulator testing | Add Espresso/Compose tests |
| 46 | Settings UI tests | MISSING | No tests for SettingsScreen/SettingsViewModel | — | — | Settings logic untested | Add unit tests |
| 47 | Notifications | MISSING | No notification handling | — | — | Absent | Add if needed |
| 48 | Offline / local AI | MISSING | All providers are cloud APIs | — | — | Requires network + API keys | Investigate local models |

---

## Totals

- Unit test files: **17** (plus 2 fakes)
- Unit test functions: **226**
- Instrumented test files: **0**
