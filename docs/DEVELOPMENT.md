# OSMO — Development

**Product:** OSMO  
**Package:** `ai.osmo`  
**Platform:** Android (minSdk 28, compileSdk 36)

---

## Prerequisites

- Android Studio or the Android command-line SDK tools.
- Android SDK installed (this machine: `C:/Users/Welcome/AppData/Local/Android/Sdk`).
- JDK 11 or newer (project targets Java 11).
- No subscriptions, no paid services, no GPU required for development (CPU-only).
- Network access required to reach cloud model providers (OpenAI-compatible, Gemini, Anthropic) — API keys are user-supplied.

---

## Project layout

```
android/
├── build.gradle.kts            (AGP 9.4.1, Compose plugin 2.3.21, apply false)
├── settings.gradle.kts         (rootProject.name = "OSMO", include :app)
├── gradle.properties           (JVM args, caching, AndroidX)
├── gradle/wrapper/             (Gradle 9.8.1)
├── local.properties            (sdk.dir — machine-specific, present in repo)
└── app/
    ├── build.gradle.kts        (namespace/applicationId = ai.osmo, minSdk 28, compileSdk 36)
    ├── src/main/
    │   ├── AndroidManifest.xml
    │   ├── kotlin/ai/osmo/     (main source, package ai.osmo)
    │   └── res/                (values, drawable, mipmap-anydpi-v26, xml)
    └── src/test/kotlin/ai/osmo/ (unit tests + fakes)
```

---

## Build

From the `android/` directory:

```bash
# Debug build (APK)
./gradlew :app:assembleDebug

# Release build (unsigned, minify disabled)
./gradlew :app:assembleRelease

# Clean
./gradlew clean
```

Known build behavior from this checkout:
- `assembleDebug`: **BUILD SUCCESSFUL** (~8 s).
- `assembleReviewRun`: **BUILD SUCCESSFUL** (~38 s).
- Compiler warnings (non-blocking):
  - `OsmoAccessibilityService.kt:94` and `:107` — override parameter named `screenHeightPx` differs from the `ScreenSession` interface supertype; may cause issues with named arguments.
  - `OsmoSpirit.kt:167` — `quadraticBezierTo` is deprecated; use `quadraticTo()`.

`local.properties` contains a machine-specific `sdk.dir`. If you clone on another machine, regenerate it via Android Studio or set `sdk.dir` to your SDK path.

---

## Tests

Unit tests (JVM, JUnit 4 + kotlinx-coroutines-test):

```bash
# Run all unit tests
./gradlew :app:testDebugUnitTest

# Run a specific test class
./gradlew :app:testDebugUnitTest --tests "ai.osmo.provider.OpenAiProviderTest"
```

Test inventory (from source):
- 17 unit test files + 2 fakes
- 226 test functions
- Coverage: providers (OpenAI, Gemini, WireJson, HttpTransport, secret codec), control (ActionPolicy, CommandParser, TaskExecutor, SensitiveScreenGuard, NodeFinder, ControlCoordinator, ControlToolGateway, PhoneToolCatalog), conversation (ConversationViewModel, AiRuntime, ConversationEngine), UI (MessageFormatting)

**Missing:**
- No `androidTest` (instrumented/UI) source set — no Espresso or Compose UI tests.
- `SettingsScreen`/`SettingsViewModel` have no unit tests.
- `AnthropicProvider` has no dedicated tests.

There are **no committed unit-test result XMLs** in the repo (`android/build/test-results/` is empty), so per-test pass/fail counts are not recorded in this checkout. The `test-milestone1-run.log` failure was an environment file-lock (`classes.jar` in use by another process), **not** a code or test failure.

---

## Debugging

- Compiler warnings above are safe to ignore for now but should be cleaned up (parameter names + deprecated API).
- `graphify-out/` is a generated knowledge-graph cache. After changing code, regenerate it per repo guidance (`graphify update .`) if the `graphify` CLI is available. Do not commit cache churn unless intended.
- Sensitive operations (accessibility-driven taps) are guarded by `SensitiveScreenGuard`; test with ordinary screens first, never banking/financial/password screens.

---

## Code style & constraints (this phase)

- **Do not** upgrade dependencies.
- **Do not** refactor unrelated code.
- **Do not** implement new AI features.
- Keep Kotlin package `ai.osmo` consistent across main + test.
- Keep resource names consistent (`osmo_*`).

---

## Environment notes (this machine)

- Windows 11, AMD Ryzen 5 5600GT (6C/12T), 15.4 GB RAM, AMD Radeon iGPU (512 MB VRAM), ~100 GB free C:, ~140 GB free D:.
- CPU-only local development; heavier training → Kaggle free GPU (T4/P100, ~30 h/week, phone-verified).
- `org.gradle.jvmargs=-Xmx2048m` set in `gradle.properties`.
