# OSMO — Technology stack

## Application

| Component | Technology |
|---|---|
| Platform | Android |
| Language | Kotlin |
| UI | Jetpack Compose / Material 3 |
| Minimum Android API | 28 |
| Compile SDK | 36 |
| Concurrency | Kotlin coroutines |
| Networking | java.net.HttpURLConnection |
| AI providers | OpenAI-compatible, Google Gemini, Anthropic |
| Phone integration | Android Accessibility Service |
| Secret storage | Android Keystore with AES-GCM |
| Non-secret settings | SharedPreferences |
| Unit testing | JUnit 4 and kotlinx-coroutines-test |

## Build tooling

The current Gradle configuration uses:
- Android Gradle Plugin 9.4.1.
- Gradle wrapper 9.8.1.
- Compose compiler plugin 2.3.21.
- Java source/target compatibility 11.

The app module's build.gradle.kts is the source of truth for dependency versions and Android SDK settings. Check it before changing build tooling.

## Runtime model

OSMO sends model requests to configured cloud-provider APIs. The Android app does not bundle a language model or local inference engine. Network access and a valid provider API key are required for AI responses.

No TensorFlow Lite, MediaPipe, ExecuTorch, llama.cpp, or other on-device language-model runtime is configured.

## Testing

JVM unit tests live under android/app/src/test/kotlin/ai/osmo/. There is currently no Android instrumentation test source set. Unit-test presence does not prove that tests pass; run the commands in DEVELOPMENT.md.

## Security-relevant components

- API keys are encrypted using Android Keystore-backed AES-GCM.
- The app declares internet access.
- The Accessibility service must be manually enabled by the user.
- The service can inspect visible window content to perform supported actions; this requires careful handling and device testing.

See ANDROID_INTEGRATION.md for the Android permission and accessibility details.
