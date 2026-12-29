# OSMO — Technology Stack

**Product:** OSMO  
**Package:** `ai.osmo`  
**Platform:** Android  
**Source:** `android/app/build.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/wrapper/gradle-wrapper.properties`

---

## Build tooling

| Component | Version | Role |
|---|---|---|
| Android Gradle Plugin (AGP) | 9.4.1 | Android build / packaging |
| Gradle wrapper | 9.8.1 | Build runtime |
| Kotlin Compose compiler plugin | 2.3.21 | Compose compilation |
| Kotlin language | bundled by AGP 9 (built-in) | Application & test source |
| Java compatibility | 11 (source/target) | JVM target |
| `compileSdk` | 36 | Compile target |
| `minSdk` | 28 | Minimum device API level |
| `targetSdk` | unset (AGP default = compileSdk 36) | Runtime target (should be set explicitly) |

Note: AGP 9 ships built-in Kotlin support; the project deliberately does **not** apply `org.jetbrains.kotlin.android`. The root `build.gradle.kts` applies the Compose plugin version matching the KGP line AGP 9.4 supports.

## Runtime dependencies (app module)

| Dependency | Version | Responsibility |
|---|---|---|
| `androidx.activity:activity-compose` | 1.11.0 | Compose Activity integration |
| `androidx.core:core-ktx` | 1.17.0 | Core Android KTX utilities |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.10.0 | Lifecycle-aware coroutines |
| `androidx.lifecycle:lifecycle-viewmodel-compose` | 2.10.0 | ViewModel + Compose integration |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | 1.9.0 | Concurrency / async |
| `androidx.compose:compose-bom` | 2025.01.00 | Compose BOM version alignment |
| `androidx.compose.ui:ui` | (BOM) | Compose UI core |
| `androidx.compose.ui:ui-graphics` | (BOM) | Graphics |
| `androidx.compose.foundation:foundation` | (BOM) | Foundation layouts |
| `androidx.compose.material3:material3` | (BOM) | Material Design 3 theming/components |

No OkHttp, Retrofit, Room, Dagger/Hilt, or other third-party libraries are used. HTTP is implemented with `java.net.HttpURLConnection` via `provider/HttpTransport.kt`.

## Test dependencies

| Dependency | Version | Responsibility |
|---|---|---|
| `junit:junit` | 4.13.2 | Unit test framework |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` | 1.9.0 | Coroutine testing (`runTest`, `runBlocking`) |

Test source set: `android/app/src/test/kotlin/ai/osmo/` (JVM unit tests). No `androidTest` (instrumented) source set.

## Gradle configuration

| File | Key settings |
|---|---|
| `android/gradle.properties` | `-Xmx2048m`, UTF-8, parallel builds, caching, AndroidX, nonTransitiveRClass, jetifier disabled |
| `android/settings.gradle.kts` | `rootProject.name = "OSMO"`; includes `:app`; repositories (Google, Maven Central, Gradle Plugin Portal) |
| `android/build.gradle.kts` | AGP 9.4.1 + Compose plugin 2.3.21 (both `apply false`) |
| `android/app/build.gradle.kts` | `com.android.application` + Compose plugin; namespace/applicationId `ai.osmo`; release minify disabled |

## Local build environment (this machine)

- Windows 11, AMD Ryzen 5 5600GT (6C/12T), 15.4 GB RAM, AMD Radeon iGPU (512 MB VRAM)
- CPU-only ML; heavier training → Kaggle free GPU (T4/P100, ~30 h/week, phone-verified)
- Android SDK at `C:/Users/Welcome/AppData/Local/Android/Sdk`
- No subscriptions, no GPU locally, no paid services

## Security-relevant tech

- **Android Keystore** + AES-GCM 256 for API-key encryption (`provider/SecretKeystoreStore.kt`)
- `CharArray` + zeroize for in-memory secrets (`ui/SettingsViewModel.kt`)
- `SharedPreferences` for non-secret provider config (version-bumped on change)
- Only `android.permission.INTERNET` declared; accessibility service requires user-granted accessibility permission (not a manifest permission)
- `allowBackup="true"` (consider opting out for release)

## What is NOT in the stack

- No local / on-device model runtime (no TensorFlow Lite, MediaPipe, ExecuTorch, etc.)
- No speech-recognition or TTS library
- No dependency-injection framework
- No networking library beyond `HttpURLConnection`
- No crash/analytics SDK
