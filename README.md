# OSMO

OSMO is a native Android AI assistant that connects cloud-hosted language models to a mobile interface and a permission-controlled set of phone actions.

OSMO does not run language models on the phone. AI responses require an internet connection and a configured cloud AI provider.

## What it does today

- Chat with configured OpenAI-compatible, Google Gemini, and Anthropic providers.
- Stream model responses and support provider tool/function calls.
- Add, configure, test, and select model providers in Settings.
- Let the model request supported phone actions through Android Accessibility.
- Require typed approval for actions that are not automatically permitted.
- Store provider API keys using Android Keystore encryption.

## Phone actions

The current action layer supports a limited set of operations, including opening apps, opening selected Settings screens, opening URLs, web search, tapping visible controls, scrolling, navigating Home/Back, and typing into the focused text field.

Phone control requires the user to enable OSMO's Accessibility service in Android Settings. Actions are restricted by policy and approval checks. This is not unrestricted control of the device.

## Current limitations

- Internet access and a provider API key are required for AI responses.
- No on-device model inference or offline AI.
- Voice input is not implemented; the microphone control is disabled.
- Text-to-speech is not implemented.
- Image, camera, and audio understanding are not implemented.
- Notifications are not handled.
- Conversation history and selected-model persistence need improvement.
- Automated UI/instrumentation tests are not present.
- The Anthropic adapter does not yet have dedicated unit tests.
- Real-device end-to-end behavior still needs broader validation.

OSMO's ability to run on a particular phone depends on its Android version, memory, manufacturer restrictions, and the performance of its accessibility service. The project does not promise support for every low-end device.

## Technology

- Kotlin
- Android / Jetpack Compose
- Android Accessibility Service
- OpenAI-compatible, Gemini, and Anthropic API adapters
- Kotlin coroutines
- Android Keystore
- Gradle

See [Technology stack](docs/TECH_STACK.md), [Architecture](docs/OSMO_ARCHITECTURE.md), and [Android integration](docs/ANDROID_INTEGRATION.md).

## Build and test

Development instructions: [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

From PowerShell, run:

```powershell
cd android
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:testDebugUnitTest
```

## Project status

OSMO is an early-stage student project. The current implementation is a cloud-backed chat client with a guarded Android action layer. Voice, multimodal input, notifications, and broader device validation remain future work.

See [Features](docs/FEATURES.md) for implementation status and [Roadmap](docs/ROADMAP.md) for planned work.
