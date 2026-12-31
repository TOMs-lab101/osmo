# OSMO verification handoff (OpenCode / Windows PowerShell)

Branch: `work/release-readiness` (never main).

## 1. Full test suite
```powershell
cd C:\dev\OSMO
git fetch; git checkout work/release-readiness; git pull
cd android
.\gradlew.bat :app:testDebugUnitTest
```

## 2. Debug APK
```powershell
.\gradlew.bat :app:assembleDebug
```

## 3. Install on emulator
```powershell
adb devices
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n ai.osmo/.MainActivity
```

## 4. Multiple-message Room persistence
In app: send 3+ messages (mix typed commands and chat). Then:
```powershell
adb shell run-as ai.osmo ls files databases
```
Reopen app: all messages present, in order. History screen shows task runs.

## 5. Force-stop / relaunch
```powershell
adb shell am force-stop ai.osmo
adb shell am start -n ai.osmo/.MainActivity
```
Conversation, selected model, and task history must survive.

## 6. Foreground app detection
Enable Osmo accessibility service. Typed: `open settings`, then `what is on my screen?`
Result must name the real foreground app and visible text, with verified evidence.

## 7. API 26 compatibility
Create an API 26 (Android 8.0) AVD, repeat steps 3-6. Watch for:
foreground-service, notification channel, MediaProjection consent, overlay type.

## Known unverified risks
- Room 2.8.5 + KSP 2.3.13 with AGP 9.4.1 (first build confirms).
- MediaProjection FGS type on API 34+; notification permission.
- Provider vision payloads not yet exercised live.
- No auto-switch to a different vision model: screenshots skipped with note
  if selected model is not vision-capable.

Report exact Gradle/test errors back; do not silently change versions.
Nothing in this file is runtime-verified until OpenCode runs it.
