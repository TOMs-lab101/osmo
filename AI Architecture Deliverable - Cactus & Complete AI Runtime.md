# Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture

**Date:** 2026-10-30
**Scope:** Research + architecture deliverables ONLY. No source code was modified. This report waits for Codex's independent P0 review; all implementation starts only after authorization.

---

## PART A — Cactus Compatibility Report

### A1. What Needle 3 is (verified from primary sources)

| Property | Value (verified) |
|---|---|
| License | **Apache-2.0** (engine and weights, verified from repo `LICENSE`) |
| Model | Compact "foundation model," 2-bit **CQ2** quantised, Laddered Simple Attention Network (LSAN) |
| Depth rungs | 2–20 layers; **29–121M parameters**; **8–29 MB** per-depth binaries |
| Full 20-layer weights (`needle3.cact` on HF) | ≈ **35.3 MB** |
| Capabilities | **Tool calling** (OpenAI-style function wrappers), **grammar-constrained structured JSON extraction**, **text embeddings**, and **ASR** via Whistle sharing the same engine |
| What it is NOT | **Not a chat/reasoning model.** No open-ended conversation-answering quality. Do not integrate it as the general conversational model. |
| Conversation model | Engine owns a **process-global model + conversation state** → strictly **one worker per loaded model** |

### A2. C API surface (single header `needle.h`)

`needle_load`, `needle_init`, `needle_complete`, `needle_transcribe`, `needle_embed`, `needle_models`, `needle_set_audio`.

Response metadata available for decision-making: `confidence` (floor 0.1 — calls below the floor land in `suppressed_calls`; this is the designed hook for confidence routing), `reasoning`, `prefill_tps`, `decode_tps`, `peak_ram_mb`.

Design consequence: because the native layer is process-global and single-conversation, the Kotlin side must serialize all calls to one loaded model behind a dedicated worker (e.g., a single-threaded dispatcher / `Mutex`-guarded channel). No concurrency across two callers of the same model instance.

### A3. Android platform support (verified from HF repo tree)

Prebuilt platform folders on Hugging Face exist for:
- `android-arm64` (arm64-v8a)
- `android-armv7` (armeabi-v7a)
- `android-riscv64` (irrelevant for this app)

Each Android folder ships only: `needle` (CLI), `libneedle.a` (static lib), `needle.h`.

**There is no AAR, no Maven artifact, no Kotlin/Java bindings.** The engine itself is < 1 MB and is separate from the weights. Consequences:

1. We must write an **own JNI/CMake wrapper** that compiles a thin `.so` linking `libneedle.a` (static libs can't go straight into `jniLibs`).
2. The weights (`.cact` file) have **no Maven distribution path** — they live in HF platform folders (Git-compressed). Distribution options (decision needed):
   - (a) Bundle `.cact` in `assets/` — simple, private, offline by default, but adds 35.3 MB (20L) or ~8–15 MB (lower depth) to APK/AAB size;
   - (b) On-demand download on first run (INTERNET permission already exists) with checksum pinning and a cache in `filesDir`.
   - Recommendation: **bundle a small-depth rung first** (e.g., 8–10L), keep the option to fetch deeper rungs later.

Build compatibility check: minSdk 28 (Android 9) — fine for `libneedle.a` (a plain static lib) and CMake/NDK via AGP 9. `android-armv7` support is optional; given this is a quality-focused phone agent, shipping **arm64-v8a only** first is reasonable (armv7 phones at API 28+ are a shrinking minority). Decide with a device audit.

### A4. Whistle (speech-to-text via the same engine, verified)

| Property | Value |
|---|---|
| Size | **16.9 MB** |
| Languages | EN, DE, FR, ES, IT, NL, PL (7) |
| Audio format | 16 kHz mono; ≤ 30 s per pass, windowed/stitched beyond that |
| Output | Words + word timestamps; **live transcription via `needle.stream(chunks)`** (words commit once two successive passes agree) |
| Extras | Speech embeddings (one vector per 80 ms frame); keyword biasing via Aho-Corasick lists |
| Benchmarks (published) | 11.1 ms time-to-first-token @ 10 s clip; 1,319 tok/s decode — **Apple M4 Pro CPU. Not Android.** |
| Uniform path | The **same binary** can `needle_complete` on audio → transcribe **and** answer with tool calls (`audio_`-prefixed fields). Encoder always runs all 8 blocks; decoder depth laddered via `--audio-depth`. |

### A5. Risks / open questions for the POC (must be answered before committing)

| # | Risk | Mitigation |
|---|---|---|
| 1 | **Telemetry is ON by default.** Official disable path is environment variables (`NEEDLE_TELEMETRY=0`, `DO_NOT_TRACK=1`), but the engine reportedly reads no env vars at runtime — on Android, process env vars are awkward (only settable pre-`)` via JNI `setenv()` before the first engine load, or via `android.os.SystemProperties`-style hack — none guaranteed). | POC step 1: verify telemetry behavior and that `setenv` from JNI works before `needle_load`. If it cannot be disabled reliably, do not ship (Anibus is a privacy-first agent). May require raising an issue upstream or using a build where telemetry is compiled out. |
| 2 | **No Android performance numbers published.** All benchmarks are Pi 5 / Apple M4 Pro. | Device benchmark suite (Part G). Decision gate before integration. |
| 3 | Process-global single-conversation engine. | Single-worker serialization in the Kotlin wrapper; document as a hard constraint. |
| 4 | 35.3 MB full-depth weights are above the "little sidecar" promise. | Ship lower depth rung; benchmark quality/size trade; deep rung via download. |
| 5 | No official bindings → wrapper maintenance burden (ABI breakage between Needle versions). | Pin Needle release; flake wrapper against `needle.h` header snapshot in CI. |
| 6 | ASR quality on real Android mics (16 kHz mono, 7 languages, 30 s windows) unknown. | Benchmark against Android SpeechRecognizer in the device lab (Part G, B-voice section). |

**Compatibility verdict:** technically compatible (minSdk 28, arm64, Apache-2.0, CPU-only, no runtime deps), but with **two hard gates**: telemetry disablement verification and Android device benchmarks. It is a strong fit for the *agent plumbing* roles (tool calling, structured extraction, embeddings, offline ASR) — explicitly not for conversation.

---

## PART B — Proposed Complete AI Architecture (provider-independent)

Guiding principles inherited from the existing code: capability-honest adapters (never fake streaming or success), device-to-provider direct (no developer proxy), hardware-backed secrets, every action verified and approval-gated. The new runtime keeps all of them.

### B1. Layered runtime

```
┌─────────────────────────────────────────────────────────────┐
│  UI (Compose — UNCHANGED, no redesign in this scope)        │
│    • transcript, spirit, approval prompts (+ later mic/cam) │
├─────────────────────────────────────────────────────────────┤
│  ConversationOrchestrator (extends ConversationEngine)      │
│    • turn loop: build context → route to an LlmProvider     │
│    • tool-call arbitration → ControlCoordinator (authoritative) │
│    • hybrid router: on-device first, cloud escalate         │
├──────────────┬──────────────────────────┬───────────────────┤
│ VOICE/ A     │ LlmProvider implementations │ MEMORY/P        │
│  • AudioCapture (AudioRecord, 16 kHz mono) │  • persistence  │
│  • VAD (energy MVP; pluggable)              │  • app settings │
│  • ASR: SpeechRecognizer | Whistle | cloud  │  • context prune│
│  • TTS: android.speech.tts (MVP)            │                 │
│  • Barge-in: VAD while TTS speaks           │                 │
├──────────────┤                                              │
│ CAMERA/ B    │                                              │
│  • CameraX ImageAnalysis → single frame on demand           │
│  • frame → base64 data URL → vision-capable cloud provider  │
├──────────────┴──────────────┬───────────────────────────────┤
│ ON-DEVICE (Cactus)          │ CLOUD                         │
│  NeedleProvider (tool calls,│  OpenAI / Anthropic / Gemini  │
│  structured JSON, embeds)   │  streaming SSE adapters       │
│  WhistleProvider (ASR)      │  (+ later: OpenAI Realtime,   │
│  via our JNI wrapper        │   Gemini Live for full-duplex)│
└─────────────────────────────────────────────────────────────┘
```

### B2. Provider contract — already exists, extend minimally

The existing `LlmProvider` interface (`complete()`, `stream(): Flow<StreamEvent>`, `listModels()`, `capabilities`) is provider-independent and correct. Two extensions needed (small, additive):

1. **Tool calling types** — `ToolSpec(name, description, parametersJson)` and `ToolCall(id, name, argumentsJson)` on the ChatMessage wire vocabulary. Needle accepts OpenAI-style function wrappers, and OpenAI/Anthropic/Gemini all express tools in JSON-schema terms — one canonical Kotlin shape with per-adapter mapping keeps this provider-independent. Extend `ProviderCapabilities` with `supportsTools: Boolean` and `supportsVision: Boolean`.
2. **Honest streaming.** Needle is a blocking native call: `NeedleProvider.stream()` emits the full result as a single `ContentDelta` and reports `capabilities.streaming = false` — never fake token streaming. Cloud adapters do real SSE.

### B3. The tool-call bridge: LLM → phone control (the key integration)

This is where Needle shines and where the architecture becomes an *agent*, not a chatbot:

- The app exposes **one tool per existing `PhoneTask` type** (`open_app`, `find_and_tap`, `scroll`, `go_home`, `go_back`, `type_text`) with JSON-schema parameters mirroring the `CommandParser` grammar, plus a `memo`-style extraction tool for structured data tasks.
- **Every tool call — regardless of origin (typed text via CommandParser, cloud LLM, Needle, or voice transcript feeding either) — goes through the same authoritative path:** `ActionPolicy.verdict` → `SensitiveScreenGuard.inspect` → `ControlCoordinator` approval state machine → `TaskExecutor` verified execution. **The LLM layer cannot bypass, weaken, or pre-approve anything.** Approval prompts render through the existing chat UI exactly as typed commands do today.
- Needle's `confidence` field maps to the routing policy (B4); `suppressed_calls` are surfaced honestly ("I'm not confident enough to act on that") rather than auto-escalated into actions.

### B4. Hybrid routing policy (on-device first, cloud escalate)

```
user input (text|voice transcript)
  → if phone-control intent: Needle (offline, free, fast) does tool-call extraction
      → confidence ≥ threshold: execute locally via control plane
      → below threshold: escalate to cloud LLM (if available) → re-run same
        extraction; if cloud also absent/low: honest response, no action
  → if open-ended conversation/explanation: cloud LLM only (Needle is NOT
      a chat model); if offline: honest notice
  → embeddings/extraction/keyword routing: always local (Needle)
```

Rationale: Needle is free, private, instant, and made exactly for tool calls; cloud carries the conversation. This is provider-independent by construction — cloud is "any `LlmProvider` with streaming."

### B5. Voice pipeline (distinguishing real-time streaming from request-response)

Two fundamentally different modes; the architecture names them separately and never conflates them:

**Mode 1 — push-to-talk /.TRANSCRIPT then act (trustworthy MVP):**
mic tap → record 16 kHz mono PCM → (VAD end-of-speech) → ASR → text → same turn loop as typed input. This is ordinary request-response; every provider supports it.

- **ASR choice:** (a) Android `SpeechRecognizer` — free, on-device capable on modern ROMs, no extra MBs, but depends on Google app availability and language coverage; (b) **Whistle via Needle** — 16.9 MB, fully offline, 7 languages, keyword biasing (`keyword lists` boost "open", "scroll", etc. — cheap accuracy win for an agent), benchmarkable; (c) cloud STT — best accuracy, network latency + privacy cost. MVP: `SpeechRecognizer`; POC gate decides Whistle (A5 #6).
- **TTS choice:** `android.speech.tts.TextToSpeech` system engine MVP (free, zero-size, offline voices on most devices). Higher-quality cloud TTS (ElevenLabs/OpenAI TTS) is a later, optional lane.
- **Barge-in:** while TTS speaks, the mic keeps running through VAD; sustained speech energy → pause TTS immediately, drain pending speech queue, return to listening. Requires `AudioFocusRequest` handling and echo-cancellation awareness (audio routing through speaker → mic echo must be filtered, else TTS self-triggers; on most devices `USAGE_MEDIA` voice channel avoids AEC surprises; verify per-device).

**Mode 2 — live duplex (real-time streaming; later stage, behind a flag):**
- **OpenAI Realtime API** — audio in/out over WebSocket or WebRTC, speech-to-speech with function calling; auth via **ephemeral session tokens** (client requests a short-lived key from the backend → passes to the endpoint). Note: modalities/pricing must be re-verified at implementation time — not confirmed this session.
- **Gemini Live API** — bidirectional WebSocket audio streaming with server-native tool calls; verify current free-tier limits and Android client shape at implementation time — not confirmed this session.
- **Anthropic** — has **no realtime audio API**: text streaming only. Voice over Anthropic = Mode 1 (separate ASR → text stream → TTS). The architecture must not presume every provider supports duplex audio; on the capabilities map Anthropic gets `realtimeAudio = false`.

### B6. Camera pipeline

- CameraX `ImageAnalysis` analyzer → single JPEG capture on user intent ("what do you see?," tool `capture_frame`) — **no video streaming** initially.
- Frame → downscale → base64 data-URI message part → **vision-capable cloud provider only** (Gemini/OpenAI/Anthropic vision). **Needle 3 has no vision capability**; the router never sends frames on-device.
- Permission flow mirrors the existing honest-notice pattern: `CAMERA` permission requested at first use, honest refusal message if denied.

### B7. Memory / persistence

- Conversation persistence: file-based via `kotlinx-serialization-json` (keeps the dependency-light philosophy; Room only if query needs grow).
- Context pruning: rolling window + embeddings-based retrieval (Needle `needle_embed`) when history exceeds the window — on-device, free, private.
- Secrets: existing `SecretKeystoreStore` untouched.

---

## PART C — Existing vs. Missing Implementation Table

Codebase inventory (two independent explorations, consistent): single `:app` module, minSdk 28 / compileSdk 36, AGP 9.4.1 built-in Kotlin 2.3.21, Gradle 9.8.1, **deliberately dependency-light** (no OkHttp/Retrofit/Ktor/Hilt/Koin/Room/DataStore/serialization; HTTP via `HttpURLConnection`).

| Capability | Exists today (file) | Missing |
|---|---|---|
| Provider contract | ✅ `provider/LlmProvider.kt` (`LlmProvider`, `ChatOptions`, `StreamEvent`) | Implementations (P1b/P1c planned in code comments) |
| Domain types / error taxonomy | ✅ `provider/Core.kt` (`ChatMessage`, `ProviderCapabilities`, `Usage`, sealed `ProviderException` ×8) | Tool-spec/tool-call types; vision flags |
| Transport | ✅ `provider/HttpTransport.kt` — streaming-capable raw `HttpURLConnection`, central exception mapping | SSE/event-stream decoder (belongs in adapters) |
| Credential storage | ✅ `provider/SecretKeystoreStore.kt` (AES-256-GCM, AndroidKeyStore), `CredentialStore.kt` + in-memory test store | No callers yet; no settings UI |
| Conversation state | ✅ `conversation/ConversationEngine.kt` (honest no-provider notice), `ConversationViewModel.kt` | Provider wiring; persistence; context windowing |
| Phone control (P0) | ✅ Full stack: `Commands`, `CommandParser`, `ActionPolicy`, `SensitiveScreenGuard`, `ControlCoordinator`, `TaskExecutor`, `NodeFinder`, `ScreenSession`+`AnibusAccessibilityService` — verification-tested, 6 suites / 70 tests green | Tool-call bridge so LLMs can *express* the same tasks safely (parsing stays authoritative) |
| UI | ✅ Compose transcript, spirit, approval prompts; honest "no mic affordance yet" | Mic button, capture/permission plast, provider/settings screen (when authorized; NOT part of this report's scope of edits) |
| Cloud AI (any vendor) | — | **All of it:** auth header composition, SSE parsing, request/response mapping, tools, model discovery |
| On-device AI | — | **All of it:** JNI/CMake wrapper, model distribution, NeedleProvider, Whistle ASR |
| Voice | — | **Everything:** `RECORD_AUDIO` permission, capture, VAD, ASR, TTS, barge-in, audio focus |
| Camera | — | **Everything:** `CAMERA` permission, CameraX, frame plumbing |
| Native layer | — | No NDK/CMake config, no `.cpp`/`.c`, no `System.loadLibrary` anywhere |
| Settings / Onboard UX | — | Provider pick, key entry, model selection screens |
| Usage tracking | Modeled data only (`Usage`, `UsageReported`) | Any tracking/aggregation |

---

## PART D — Recommended Dependency List

Philosophy: match the project's existing dependency-free stance. Add only what the JNI wrapper and protocol scale demand.

### Add now (required for Stage R1–R2)

| Dependency | Why |
|---|---|
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` (explicit) | `Flow`/`suspend` used everywhere already; make it a declared dep |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | SSE/JSON protocol work, tool-schema emission (or keep hand-rolled JSON; decide at R1 — serialization makes adapter code shorter and safer) |
| `kotlinx-coroutines-test` (test) | already needed for adapter tests |
| `app.cash.turbine:turbine` (test, ~50 KB) | Flow (`StreamEvent`) assertions in tests |

### Add later (phase-gated)

| Dependency | Phase | Why |
|---|---|---|
| CameraX (`androidx.camera:camera-*`) | R6 | Frame capture only; skip until camera lands |
| Room / DataStore | only if | conversation history grows into querying (B7 default is file-based) |
| Any speech SDK beyond platform | only if | `SpeechRecognizer`/Whistle benchmark decides |

### Deliberately avoid (for now)

- **OkHttp / Retrofit / Ktor** — `HttpUrlTransport` is streaming-capable and complete; swapping would churn P0-reviewed code for no capability.
- **Hilt / Koin** — no DI need yet; manual injection matches existing Chrome code.
- **Any Cloud SDK** (OpenAI Java SDK, Firebase AI, etc.) — the `LlmProvider` contract exists precisely to own protocols in-house.
- **WASM/common-javascript Needle packages** — wrong platform.

### Build-time only (Needle integration)

- Android **NDK + CMake** via AGP `externalNativeBuild` (no runtime cost)
- `libneedle.a` per ABI + `needle.h` downloaded from HF at build setup (committed or scripted fetch)
- `needle3.cact` (chosen depth) as an asset, or fetched on first run

---

## PART E — File Ownership Plan

New files only; **no edits to P0-reviewed files until Codex's review is in and authorized** (additive extension points noted where existing files will eventually need small, safe additions).

### `provider/` (cloud adapters — R1)

```
provider/ToolCalling.kt           NEW  ToolSpec, ToolCall, capability additions
provider/openai/OpenaiProvider.kt      NEW  adapter + auth + request mapping
provider/openai/OpenAiSse.kt           NEW  SSE → StreamEvent decoder
provider/anthropic/AnthropicProvider.kt NEW
provider/anthropic/AnthropicSse.kt     NEW
provider/gemini/GeminiProvider.kt      NEW  (R2; different wire shape: no SSE parity)
provider/ProviderFactory.kt            NEW  id → provider registry wiring
provider/sse/SseLine.kt                NEW  shared SSE frame splitter
```

### `conversation/` (orchestration — R2)

```
conversation/ConversationOrchestrator.kt  NEW  turn loop, tool arbitration, router
conversation/ToolBridge.kt                NEW  LLM tool calls → PhoneTask (validated) → ControlCoordinator
```
(Employee modems; `ConversationEngine`/`ConversationViewModel` get **one wiring hook** each when authorized — additive only.)

### `needle/` (on-device — R3, after POC passes)

```
needle/NeedleProvider.kt          NEW  LlmProvider impl (streaming=false, honest)
needle/NeedleEngine.kt            NEW  process lifecycle: load/init/close, single-worker channel
needle/NeedleTelemetryGuard.kt    NEW  env/teelemetry gate (verifiable, fails closed)
needle/jni/CMakeLists.txt         NEW  links libneedle.a into libanibus_needle.so
needle/jni/needle_jni.c           NEW  thin JNI over needle.h (no logic)
needle/jni/NeedleJni.kt           NEW  Kotlin side of JNI symbols
needle/assets/needle3-<depth>.cact     asset (bundled) or download module
needle/WhistleProvider.kt         NEW  ASR impl, keyword biasing lists
```

### `voice/` (R4)

```
voice/AudioCapture.kt             NEW  AudioRecord 16 kHz mono, permission flow
voice/Vad.kt                      NEW  energy-based MVP
voice/SpeechToText.kt             NEW  interface; SpeechRecognizerAsrImpl, (later) WhistleAsr
voice/TtsPlayer.kt                NEW  TextToSpeech wrapper + audio focus
voice/BargeInMonitor.kt           NEW  VAD-while-speaking pipeline
voice/MicButton hooks in ui/      NEW  (only when UI work is authorized — out of scope today)
```

### `camera/` (R6) — `camera/FrameSource.kt`, `camera/FrameToMessage.kt`

### `memory/` (R2/R3) — `memory/ConversationStore.kt` (file-based), `memory/ContextWindow.kt`

### Tests mirror everything: `provider/*Test.kt`, `needle/*Test.kt` (device), `voice/*Test.kt`, `conversation/*Test.kt`.

### Existing files that will eventually need (small, additive) touches

| File | Would touch | Only after authorization |
|---|---|---|
| `provider/Core.kt` | add tool-call model types (or keep in `ToolCalling.kt` untouched-core) | yes |
| `conversation/ConversationEngine.kt` | inject orchestrator hook | yes |
| `AndroidManifest.xml` | `RECORD_AUDIO`, `CAMERA`, foreground-audio note | per phase (R4/R6) |
| `android/app/build.gradle.kts` | libs from Part D, `externalNativeBuild` | per phase |
| `ui/AnibusApp.kt` | settings entry + mic/capture affordances | R2/R4/R6 only |

---

## PART F — Staged Implementation Roadmap

Each stage ends green and is independently shippable. Gates reference Part G.

| Stage | Scope | Gate to proceed |
|---|---|---|
| **R0 (standing)** | Wait for Codex P0 review; touch nothing. | Review complete → authorization |
| **R1a** | Cloud adapter POC: OpenAI **+ Anthropic** on the existing `LlmProvider` (`complete()` first), wire a manual smoke through `ConversationEngine` behind a debug switch. | adapter unit tests (fake `HttpTransport`) |
| **R1b** | Streaming: shared SSE decoder → `StreamEvent` flows; `listModels()`; rate-limit/auth/error mapping tests. | fixture suite |
| **R2** | Settings surface: provider pick + key entry via `SecretKeystoreStore`; conversation persistence; usage counters; coroutines/serialization deps. | never store a plain-text key; persistence roundtrip tests |
| **R3-POC** | **Cactus POC:** NDK+CMake skeleton linking `libneedle.a` (arm64), load `needle3.cact` (10L) from assets, `needle_complete` with one `open_app` tool schema, `needle_transcribe` on bundled 10 s PCM, telemetry-disable verification (A5 #1). | POC gates (G2) |
| **R3** | `NeedleProvider` + `NeedleEngine` single-worker; tool-call bridge to `ControlCoordinator`; embeddings service; depth rung chosen. | offline tool-execution e2e on device |
| **R4** | Voice: `RECORD_AUDIO`, push-to-talk MVP (`SpeechRecognizer` + TTS), mic affordance in chat, same approval gates; barge-in MVP. | Latency + approval-flow tests, battery check |
| **R5** | Hybrid router: on-device-first tool extraction with confidence routing + cloud escalation; memory/context pruning. | routing matrix tests |
| **R6** | Camera: `CAMERA`, CameraX single-frame → vision-capable cloud. | permission denial path; frame-downscale memory test |
| **R7** | Live duplex (flagged, lab only): OpenAI Realtime / Gemini Live feasibility spike, Channel isolation, ephemeral-token flow; **no public rollout** until evaluated. | latency + cost cap evidence |
| **R8** | Hardening: benchmark releases (Part G), telemetry audit, memory pressure tests, provider-cost dashboards. | release checklist |

Ordering notes: R3-POC can start in parallel with R1a/R2 (separate `git` branch/module boundary: `needle/`), since the two lanes touch different code. Voice (R4) intentionally comes **after** the adapter story so voice input lands onto a working LLM, not stub silence.

---

## PART G — Testing & Device Benchmark Plan

### G1. Automated tests (no live network)

| Suite | Type | Strategy |
|---|---|---|
| `provider/sse/*` | JVM unit | **Recorded/reconstructed SSE fixtures** (authored JSON lines, no network): content deltas, usage events, error payloads, 401/429/Retry-After paths, malformed frame resilience, mid-stream cancellation |
| `provider/openai|anthropic|gemini` | JVM unit | Fake `HttpTransport` records requests → assert path/headers/body shape (Bearer key, JSON-RPC-shaped usage, tool schema emission); response → typed events |
| `conversation/ToolBridge` | JVM unit | LLM tool calls → `PhoneTask` validation cases incl. forbidden/nonsense tool names (must become honest replies, never actions) |
| `conversation/Orchestrator` | JVM unit | Routing matrix: command / question / offline / low-confidence / approval flow |
| `needle/*` (Kotlin part) | JVM unit | Single-worker channel contention, telemetry guard fail-closed |
| `needle/jni` | Instrumented (device) | Load/init/complete/transcribe/embed smoke; load/unload memory stability over ≥100 cycles |
| `voice/*` | JVM unit + instrumented | Vad thresholds via recorded PCM fixtures; ASR/TTS e2e via `Espresso`/mockable abstractions |
| `camera/*` | Instrumented | Permission denial, downscale memory, `ImageAnalysis` frame budget |

Approach note: since project uses raw `HttpURLConnection` deliberately, the fake transport records request bytes → real assertions against the wire contract, exactly matching how existing suites test pure logic.

### G2. Cactus POC decision gates (R3-POC exit criteria — thresholds are *proposed*, to be ratified)

All measured via Needle's own telemetry (`prefill_tps`, `decode_tps`, `peak_ram_mb`) plus stopwatch:

1. **Decode throughput:** ≥ target tokens/s on the reference device for the chosen rung (propose: ≥ 40 tok/s decode on a mid-range phone; ≥ 15 tok/s on a budget phone). Below → try lower depth / reconsider.
2. **Tool-call quality:** Needle picks `open_app` correctly and fills the app argument in ≥ 90% of 30 scripted utterances on-device.
3. **Load time:** model init ≤ 500 ms cold from asset on mid-range hardware.
4. **RAM budget:** `peak_ram_mb` for chosen rung ≤ agreed handset budget (propose ≤ 120 MB) with app baseline; Whistle adds ≤ 60 MB.
5. **Telemetry:** verified off (A5 #1) — **hard gate**, non-negotiable.
6. **Thermals:** sustained 3-min tool-call loop without throttling-dominant decode collapse (> 45 s at stable tok/s ≥ 50% of initial).

### G3. Device benchmark matrix (voice/camera + Needle)

Devices (proposed pairing): 1 flagship (high-end, e.g., recent Pixel), 1 mid-range (largest popdensity ≈ Android 14/15), 1 budget + 1 legacy (API 28-31 tier, arm64). Optional armv7 if that ABI is chosen.

Each device × scenario records a JSON scorecard row; scenarios:

**Needle / extraction**
- Cold load (ms), init, first tool-call latency (ms), 5-min sustained decode (tok/s), peak RAM
- Rung comparison: 2L / 8L / 12L / 20L (quality/size/speed triples)

**Voice**
- Push-to-talk end-to-end latency: mic release → transcript (SpeechRecognizer vs Whistle vs cloud STT)
- ASR WER on a 50-word agent-command script (compound commands, app names)
- Barge-in: fake voice over TTS — false positive and false negative rates
- Battery: 20-min scripted voice session delta (BatteryManager / %measured)
- Whistle-specific: 16 kHz mono, 30 s windows live mode word-commit lag

**Camera**
- Frame capture → provider-request-ready ms at 720p single-shot
- Downscale memory footprint

**Hybrid routing**
- p50/p90 E2E decision latency: on-device-first path vs immediate cloud path over 20 scripted agent-intent utterances
- Confidence-threshold calibration: ROC over the 30-utterance scripted set (choose threshold before R5)

**Full-stream cloud comparison (R7 only, lab)**
- OpenAI Realtime vs Gemini Live: TTFA (time-to-first-audio), word-delta render, tool-call interruption behavior, token cost per minute

### G4. Regression protection

- ` чувство` graph keep-current: after code changes, `graphify update .`.
- Paper comparison table persists as a repo doc (`Benchmark Results.md`, created when benchmarks start — not today).
- Every POC gate result recorded with device model + Android version + battery state (charging vs unplugged affects clocks).

---

## Summary of What This Report Recommends

1. **Needle 3 is integration-ready *architecturally*** — it is exactly the "on-device agent plumbing" model (tool calls, extraction, embeddings, offline ASR via Whistle) Anibus wants, and explicitly **not** the conversation model. Its single-process/windows worker + telemetry + no-official-Android-bindings + no-Android-benchmarks mean: **POC first, integration second.**
2. **The existing provider substrate is clean and complete enough** that Everything missing is additive: adapters + SSE, orchestration, tool bridge, memory, voice, camera, Needle provider. Nothing in the plan requires redesigning P0 code.
3. **Safety continuity is architectural, not procedural:** the tool bridge funnels *all* AI-originated actions through the same `ActionPolicy → SensitiveScreenGuard → ControlCoordinator → verified TaskExecutor` chain regardless of which brain produced them (cloud LLM, Needle, voice transcript). The AI layer never becomes a trust boundary of its own.
4. **Streaming is honored, not faked:** cloud adapters stream via SSE; Needle reports `streaming = false` and single-shot results; OpenAI Realtime / Gemini Live are a flagged later lane (Anthropic has no realtime audio lane at all).
5. **Two hard POC gates** before any Needle commit lands: telemetry-disablement verification, and device benchmark thresholds (decode throughput, tool-call quality, RAM, latency, thermals).

**Nothing in Anibus source was modified for this report. Awaiting Codex P0 review and authorization before Stage R1a.**
