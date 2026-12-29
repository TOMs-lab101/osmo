# OSMO — Feature status

This file describes the current implementation. A class or placeholder alone does not mean a user-facing feature is complete.

## Available functionality

| Area | Status | Notes |
|---|---|---|
| Android app shell | Implemented | Single-activity Jetpack Compose app. |
| Text conversation | Implemented | Conversation state and streaming response handling. |
| OpenAI-compatible provider | Implemented | Chat completions, streaming, tool calls, usage, and model discovery. |
| Google Gemini provider | Implemented | Text generation, streaming, function calls, and usage parsing. |
| Anthropic provider | Implemented; tests missing | Messages API and tool-use handling exist; dedicated unit tests are absent. |
| Provider settings | Implemented | Add, edit, remove, test providers, and discover models. |
| API-key storage | Implemented | Encrypted using Android Keystore-backed AES-GCM storage. |
| Tool-call loop | Implemented | Model tool calls are mapped to registered phone tasks and results are returned to the model. |
| Action policy | Implemented | Distinguishes forbidden, approval-required, and permitted actions. |
| Typed approval | Implemented | Approval, approve-all, deny, and cancel flow with expiry and screen/foreground binding. |
| Accessibility action layer | Implemented; device validation needed | Supports a limited set of app, settings, URL, search, tap, scroll, navigation, and text-entry actions. |
| Sensitive-screen guard | Implemented; heuristic | Blocks detected sensitive or ambiguous surfaces; detection still needs real-device validation. |
| Message formatting | Implemented | Plain text and fenced code formatting. |

## Missing or incomplete

| Area | Status | Notes |
|---|---|---|
| Voice input | Stub | Microphone control is disabled; no speech-recognition pipeline. |
| Text-to-speech | Missing | No speech output implementation. |
| Image or camera input | Missing | No image/camera pipeline. |
| Audio understanding | Missing | No audio-input pipeline. |
| Notification handling | Missing | No notification listener or management feature. |
| Persistent conversation history | Missing | Conversation state is currently held in memory. |
| On-device AI / offline inference | Not supported | No local model runtime; model inference uses cloud APIs. |
| Android UI/instrumentation tests | Missing | No androidTest source set. |
| Anthropic provider tests | Missing | Provider implementation exists but is not covered by dedicated tests. |
| Real-device end-to-end validation | Incomplete | Unit tests do not replace testing on physical Android devices. |

## Test inventory

The repository documentation records 17 JVM unit-test files. The exact passing test count has not been independently verified from committed test-result reports. Run the test command in [DEVELOPMENT.md](DEVELOPMENT.md) to verify the current checkout.

## Supported phone actions

The current tool/action layer includes opening apps, opening supported Settings screens, opening URLs, web search, finding and tapping visible controls, scrolling, Home/Back navigation, and typing into the focused editable field.

Actions depend on Android Accessibility being enabled by the user. They are subject to action-policy checks, approval requirements, and sensitive-screen protections. This is not unrestricted device control.
