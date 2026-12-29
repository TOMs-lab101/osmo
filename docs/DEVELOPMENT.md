# OSMO — Development

## Requirements

- Windows, macOS, or Linux.
- Android Studio with a compatible Android SDK installation.
- JDK compatible with the project's Gradle/Android Gradle Plugin configuration.
- Internet access to download Gradle and Android dependencies.

Use the Gradle wrapper committed in the repository. Do not install a separate Gradle version unless there is a specific reason.

## Open the project

Open the repository's android/ directory in Android Studio, or use a terminal:

```powershell
cd C:\dev\OSMO\android
```

The path above is an example for the developer's local checkout. Your actual folder can be different.

## Build

PowerShell:

```powershell
.\gradlew.bat :app:assembleDebug
```

macOS/Linux:

```bash
./gradlew :app:assembleDebug
```

The debug APK is normally written under:

```text
android/app/build/outputs/apk/debug/
```

## Run unit tests

PowerShell:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

macOS/Linux:

```bash
./gradlew :app:testDebugUnitTest
```

No Android instrumentation/UI test source set currently exists. A successful JVM unit-test run does not prove that the Accessibility service works on a physical phone.

## Configure AI providers

Launch OSMO and open Settings. Add a supported provider endpoint, API key, and model. API requests require internet access. Model availability, pricing, rate limits, and supported tool features depend on the provider.

Do not commit API keys, local configuration containing secrets, signing credentials, or machine-specific SDK paths.

## Before submitting changes

1. Keep changes scoped to the requested feature.
2. Add or update unit tests for changed logic.
3. Run the debug build.
4. Run the JVM unit-test suite.
5. Test Accessibility behavior on a physical device when changing the Android control layer.
6. Update FEATURES.md if implementation status changes.

## Current constraints

- Model inference is cloud-based; no local model runtime or offline AI mode exists.
- Voice, speech output, image/camera input, audio understanding, and notification handling are not implemented.
- Android behavior varies by device manufacturer and OS version.
