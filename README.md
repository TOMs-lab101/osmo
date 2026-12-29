# OSMO

**OSMO** is an AI-powered mobile operating environment — a personal AI assistant for Android that connects AI models, personal context, tools, and smartphone capabilities through a single, unified interface.

OSMO is the continuation and evolution of the earlier **Anibus** project. The codebase and identity have been rebranded from `ai.anibus` / "Anibus" to `ai.osmo` / "OSMO" (see `docs/CHANGELOG.md` and `docs/OSMO_REBRANDING_REPORT.md`).

---

## What OSMO is

OSMO is not just another chatbot. It is an **orchestration layer** that lets a user interact with AI naturally and delegate supported tasks to an agent that can use authorized tools on the device — such as opening apps, navigating system settings (e.g. Wi-Fi), opening URLs, searching the web, tapping on-screen controls, scrolling, and typing into focused fields — all gated by an explicit typed approval flow ("approve" / "approve all" / "deny" / "cancel").

## Why it exists

- AI should be **useful**, not just conversational.
- AI should be **accessible beyond expensive flagship devices**, running well on modest hardware.
- Different AI models should be **interchangeable** — OSMO is not locked to one provider.
- **Local and cloud intelligence** should coexist.
- Users should **retain control** over their devices and data — no action runs without explicit user approval.
- Complex capabilities should be **modular** and extensible.

> These are guiding principles and long-term goals. Not all of them are fully implemented yet. See `docs/FEATURES.md` and `docs/ROADMAP.md` for what is actually built today versus what is planned.

## Main capabilities (current implementation)

- **AI chat** with interchangeable model providers: OpenAI-compatible, Google Gemini, and Anthropic (text + streaming + tool calling).
- **Provider registry** in Settings: add, edit, and remove providers; enter and test API keys; load available models; select a model per conversation.
- **Agentic phone control** via Android accessibility services: parse natural-language commands (open app, open settings, open URL, web search, find-and-tap, scroll, home, back, type text), enforce an action policy (forbidden / needs-approval / granted), run tasks through a guarded accessibility bridge, and verify outcomes by re-checking the screen tree before and after each action.
- **Sensitive-screen guard**: fail-closed blocking of banking/financial/UPI/PIN/password/masked/unlabeled input surfaces, plus guards against the app's own window and mismatched trees.
- **Keystore-backed secret storage**: API keys encrypted with AES-GCM via the Android Keystore.
- **Strict typed command grammar** and a tool-calling loop that feeds results back to the model, with replay protection and structured error handling.

## What is NOT implemented yet

- Voice input (microphone button is a stub — disabled).
- Voice output / text-to-speech.
- Instrumented/UI tests (`androidTest` source set is missing).
- Offline / local model inference (all current providers are cloud APIs).
- Notifications handling.

See `docs/FEATURES.md` for a complete status inventory and `docs/ROADMAP.md` for the planned build order.

## Technology stack

- **Language:** Kotlin
- **UI:** Jetpack Compose (Material3), Compose BOM 2025.01.00
- **Runtime:** Android, minSdk 28, compileSdk 36, targetSdk unset (AGP default = compileSdk)
- **Build:** Android Gradle Plugin 9.4.1, Gradle 9.8.1, Kotlin Compose compiler plugin 2.3.21
- **Concurrency:** kotlinx-coroutines 1.9.0
- **Networking:** `java.net.HttpURLConnection` (no OkHttp/Retrofit)
- **Testing:** JUnit 4.13.2, kotlinx-coroutines-test 1.9.0 (unit tests only)
- **Security:** Android Keystore (AES-GCM 256) for API-key encryption; SharedPreferences for non-secret config

See `docs/TECH_STACK.md` for full dependency details.

## Project structure

```
OSMO/
├── README.md
├── ANIBUS_CODEBASE_AUDIT.md          (historical Phase-1 audit of the Anibus codebase)
├── AI Architecture Deliverable ...   (historical research report, pre-rebrand)
├── docs/
│   ├── OSMO_VISION.md
│   ├── OSMO_ARCHITECTURE.md
│   ├── FEATURES.md
│   ├── TECH_STACK.md
│   ├── AI_SYSTEM.md
│   ├── ANDROID_INTEGRATION.md
│   ├── ROADMAP.md
│   ├── DEVELOPMENT.md
│   ├── CHANGELOG.md
│   └── OSMO_REBRANDING_REPORT.md
├── android/
│   ├── build.gradle.kts
│   ├── settings.gradle.kts
│   ├── gradle.properties
│   ├── gradle/wrapper/ (Gradle 9.8.1)
│   └── app/
│       ├── build.gradle.kts
│       ├── src/main/AndroidManifest.xml
│       ├── src/main/kotlin/ai/osmo/  (package ai.osmo)
│       │   ├── MainActivity.kt
│       │   ├── OsmoApplication.kt
│       │   ├── OsmoApp.kt
│       │   ├── data/Message.kt
│       │   ├── conversation/ (ConversationViewModel, ConversationEngine, AiRuntime)
│       │   ├── provider/ (LlmProvider + OpenAI/Gemini/Anthropic adapters, WireJson, Keystore store, HttpTransport, ProviderRuntime)
│       │   ├── control/ (ScreenSession, OsmoAccessibilityService, TaskExecutor, CommandParser, ActionPolicy, ControlCoordinator, ControlToolGateway, ...)
│       │   ├── ui/ (OsmoApp, ConversationStates, MessageFormatting, SettingsScreen, SettingsViewModel, theme, spirit)
│       │   └── res/ (values, drawable, mipmap, xml)
│       └── src/test/kotlin/ai/osmo/  (unit tests + fakes)
└── graphify-out/                     (generated knowledge-graph cache)
```

## Installation and development

See `docs/DEVELOPMENT.md` for setup, build, and test instructions.

## Roadmap

See `docs/ROADMAP.md` for the staged plan:
1. Foundation and rebranding (complete — this phase)
2. Reliable AI chat
3. Tool calling and action verification
4. Voice input/output
5. Multimodal support
6. Local model integration
7. Resource-efficient operation
8. Specialized experiences (OSMO Learn, OSMO Krishi, OSMO Vision, OSMO Agent)

---

**License / scope:** This is a personal student project. No subscriptions, no GPU, CPU-only local development is supported; heavier training can use Kaggle's free GPU tier. See `docs/DEVELOPMENT.md`.
