# OSMO — AI System

**Product:** OSMO  
**Package:** `ai.osmo`  
**Scope:** model abstraction, provider integrations, conversation management, tool calling, agent orchestration, context management, local vs cloud AI

---

## 1. Model abstraction

OSMO exposes a **provider-neutral adapter boundary** (`ai.osmo.provider.LlmProvider`) so any text/chat model can be swapped in without changing the conversation runtime.

**Interface surface:**
- `complete(request)` — non-streaming completion; returns content, usage, finish reason.
- `stream(request)` — streaming completion; emits `ProviderStreamEvent`s.
- `listModels()` — queries the provider's live model list; never invents models.

**Capabilities bitmask** (per provider):
- `supportsStreaming`
- `supportsModelDiscovery`
- `supportsToolCalling`
- `supportsUsageReporting`
- `supportsDeviceLogin`
- `supportsStructuredOutput`

> `supportsStructuredOutput` is declared as a capability flag but no adapter test or implementation path exercises it — treat as **planned / unverified**.

**Shared data models** (`provider/Core.kt`, `provider/Tools.kt`):
- `JsonValue` — hand-rolled strict RFC 8259 JSON value (`WireJson.kt`) with node/nesting budgets.
- `MessageContent` — `Text` / `Code` segments.
- `ConversationMessage` — role + content.
- `ToolCallRequest` / `ToolCallResult`.
- Invariants: TOOL role must carry `toolResult`; only ASSISTANT may request tools.

---

## 2. Provider integrations

Three cloud providers are implemented. All require user-supplied API keys stored in the Android Keystore.

| Provider | Auth | Endpoint style | Key capabilities |
|---|---|---|---|
| **OpenAI-compatible** | Bearer token | `/v1/chat/completions`, SSE `/v1/chat/completions` | Streaming, tool calls, usage, model list |
| **Google Gemini** | `x-goog-api-key` | `/v1beta` root, `generateContent`, SSE | Function declarations, byte-capped streaming, STOP→TOOL_CALLS mapping, cached-input usage checks |
| **Anthropic** | `x-api-key` + `anthropic-version: 2023-06-01` | `/v1/messages` | `tool_use`/`input_json_delta`, role alternation grouping, `message_stop` end signal, `max_tokens` required (default 1024) |

**Adapter maturity:**
- OpenAI: implemented + 27 unit tests.
- Gemini: implemented + 6 unit tests.
- Anthropic: implemented (691 lines) but **zero unit tests** — behavior is **UNVERIFIED**.

**Transport:** `provider/HttpTransport.kt` — `HttpURLConnection`-based, injectable for tests, byte-based body limits, status-code → error mapping (400 InvalidRequest, 401 Auth, 429 RateLimited with Retry-After, 500 server error).

---

## 3. Prompt construction

Prompts are built from the conversation history (`ConversationMessage` list) plus system/tooling context, serialized per-provider:
- OpenAI: standard `messages` array + optional `tools` array.
- Gemini: `contents` with `parts` (text / functionCall / functionResponse); `tools` with `functionDeclarations`; schema rendered via `WireJson.renderGeminiSchema` (strips `additionalProperties`, keeps enum/bounds).
- Anthropic: `messages` with `role` alternation; consecutive TOOL messages grouped; `system` handled separately; `tools` with `input_schema`.

No hardcoded default system prompt is applied by the runtime; the provider/model's default behavior governs. There is **no prompt-template library** and no user-editable prompt editor.

---

## 4. Conversation management

- `ConversationEngine` (`conversation/ConversationEngine.kt`): handles user submissions, assigns turn IDs and message IDs, preserves order, records user words plus honest system notices (e.g. "no model selected").
- `ConversationViewModel` (`conversation/ConversationViewModel.kt`): Compose ViewModel holding the message list, live streaming draft, selected model/provider, and turn state.
- `AiRuntime` (`conversation/AiRuntime.kt`):
  - `ProviderRegistry` keyed by `providerId + accountId` (unique identities enforced).
  - `ConversationRuntime` orchestrates turns: stream → assemble → tool execution → feed result back → final text.
  - Provider errors become **structured terminal events** (never fake replies).
  - Cancellation reaches the provider stream and reports a cancelled terminal state.
  - Completion fallback used for providers that don't support streaming.
  - Replayed tool-call IDs are rejected before a second execution.

Messages are rendered by `ui/MessageFormatting.kt`: plain text preserved; fenced code blocks separated with language label trimmed; unclosed fences remain visible as text; multiple code fences preserve intervening text.

---

## 5. Tool / function calling

- `ToolRegistry` maps registered tool names to `PhoneTask`s.
- The P0 boundary is the sealed `ai.osmo.control.P0GuardedToolExecutionGateway`; provider adapters **cannot** claim to be the P0 authority.
- Concrete bridge: `control/ControlToolGateway.kt` maps tool calls (`open_app`, `open_settings`, `open_url`, `web_search`, `find_and_tap`, `scroll`, `home`, `back`, `type_text`) to `PhoneTask`s.
- `ActionPolicy` returns FORBIDDEN / NEEDS_APPROVAL / GRANTED:
  - FORBIDDEN → refused, never executed.
  - NEEDS_APPROVAL → parked in `ControlCoordinator`; returns `REQUIRES_APPROVAL` so the runtime ends the turn awaiting typed approval.
  - GRANTED → executed through the coordinator.
- Tool results are fed back to the model so it can answer after acting. Replayed tool-call IDs are rejected. Invalid/unknown calls are returned as tool results (not executed).

Generated tools (`control/PhoneToolCatalog.kt`) encode approval requirements in their descriptions; `capabilityInstructions` derived from generated `ToolDefinition`s.

---

## 6. Agent orchestration

The agent loop lives in `ConversationRuntime` + `ControlCoordinator`:

1. User text → turn created.
2. Model streams a response; if it requests a tool, the turn pauses.
3. Tool call → `ControlToolGateway` → policy verdict:
   - Forbidden → turn ends with refusal (no side effect).
   - Needs approval → turn ends awaiting user's typed "approve"/"deny".
   - Granted → `TaskExecutor` performs the accessibility action.
4. Tool result (Success/Failed/NoVisibleChange) → fed to model → model answers → turn completes.

Approvals bind to: task, remaining tasks, bound foreground app, screen fingerprint, and a monotonic-clock TTL (default 120 s). Approval is single-use and invalidated if the foreground app or screen changes (with chat re-render tolerance only while the app's own window stays foreground).

---

## 7. Context management

- Conversation history is held in the `ConversationViewModel` (in-memory, Compose state).
- No persistent conversation database, no summarization, no sliding window, no vector store, no RAG.
- Provider config (non-secret) in SharedPreferences; API keys in Keystore.
- Context is limited to the current session's message list.

---

## 8. Local vs cloud AI

| Aspect | Current state |
|---|---|
| Model hosting | **Cloud only** — OpenAI-compatible, Gemini, Anthropic APIs |
| Inference device | Remote servers |
| Local model runtime | **None** |
| Offline operation | **Not supported** — requires network + API keys |
| Quantization / local inference | Not investigated in code |

Local/on-device AI is a **long-term research direction** (see `docs/OSMO_VISION.md`, objective F), not implemented. OSMO does **not** promise offline model operation on low-RAM devices.

---

## 9. Future multimodal support

Long-term (objective E): text, voice, images, camera input, audio understanding.

Current reality: **text only**. Voice input is a stub (disabled microphone button); there is no image/camera/audio handling and no TTS. Multimodal support is planned, not built.

---

## 10. Accuracy statement

Every capability above is traceable to source code or unit tests. Nothing is claimed merely because a class exists. Untested providers (Anthropic), stubs (voice), and missing features (TTS, local AI, multimodal) are explicitly marked.
