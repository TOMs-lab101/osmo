# OSMO — Android Integration

**Product:** OSMO  
**Package:** `ai.osmo`  
**Platform:** Android (minSdk 28, compileSdk 36)

---

## 1. Manifest overview (`android/app/src/main/AndroidManifest.xml`)

- **Permission:** only `android.permission.INTERNET`. No storage, SMS, contacts, location, or microphone permissions are declared.
- **Application:** `android:name=".OsmoApplication"`, `allowBackup="true"`, theme `Theme.Osmo`, icon `@mipmap/ic_launcher`.
- **Activity:** `.MainActivity` — exported, launcher intent filter (`MAIN`/`LAUNCHER`), theme `Theme.Osmo`, `windowSoftInputMode="adjustResize"`.
- **Service:** `.control.OsmoAccessibilityService` — `exported="true"`, permission `android.permission.BIND_ACCESSIBILITY_SERVICE`, action `android.accessibilityservice.AccessibilityService`, meta-data `@xml/osmo_accessibility_service`.
- **Queries:** `<queries>` block for MAIN/LAUNCHER (package visibility for launching other apps).
- `<uses-permission android:name="android.permission.INTERNET" />` is the only declared permission.

> Accessibility interaction is **not** a manifest permission; it requires the user to manually enable the OSMO accessibility service in Android Settings. Until enabled, screen reading and device control do not work.

---

## 2. Accessibility service (`control/OsmoAccessibilityService.kt`)

Implements `ai.osmo.control.ScreenSession` over the live Android accessibility tree.

**Service config** (`res/xml/osmo_accessibility_service.xml`):
- `accessibilityEventTypes="typeWindowStateChanged"`
- `accessibilityFlags="flagDefault"`
- `canPerformGestures="true"`
- `canRetrieveWindowContent="true"`
- `notificationTimeout="100"`

**Capabilities** (`ScreenSession` interface):
- `currentForegroundApp()` — foreground package label.
- `captureTree()` — deep-copied `UiNode` tree (text, contentDescription, clickable, className, packageName, bounds, enabled, selected, focused, editable, password, children).
- `tap(x, y)` — coordinate stroke (tap = horizontal line).
- `screenDown`/`screenUp(screenHeightPx)` — scroll drag with clamped endpoints.
- `goHome()` / `goBack()` — Android global actions.
- `openAppByLabel(label)` — chrome/browser aliases → `com.android.chrome`; "settings"-containing labels → `ACTION_SETTINGS`; else launcher intent match (exact → substring label → substring package).
- `openSettingsPage(page)` — `wifi`/`wi-fi`/`wlan` → `ACTION_WIFI_SETTINGS`.
- `openUrl(url)` — `ACTION_VIEW` in the device browser.
- `typeText(text)` — targets **only the focused editable node** via `ACTION_SET_TEXT`; no broader fallback.

**Important:** The service can retrieve window content (`canRetrieveWindowContent="true"`). This is privacy-sensitive by design and is mitigated by `SensitiveScreenGuard`, which fails closed on banking/financial/UPI/PIN/password/masked/unlabeled surfaces and blocks the app's own window and mismatched trees.

---

## 3. System settings integration

`openSettingsPage` supports `wifi` / `wi-fi` / `wlan` → `ACTION_WIFI_SETTINGS`. This **opens** the Wi-Fi settings screen; it does **not** directly toggle Wi-Fi or read saved networks. Any change requires the user (or a subsequent accessibility tap) to interact with the opened screen.

`openAppByLabel` can launch Settings and other apps via launcher intents, with lookalike-package rejection in `TaskExecutor` (verifies against real settings packages: `com.android.settings`, `com.android.settings.intelligence`, `com.miui.securitycenter`, prefix `com.android.settings.`).

---

## 4. Intents used

| Action | Purpose |
|---|---|
| `android.intent.action.MAIN` + `CATEGORY_LAUNCHER` | App entry point |
| `android.accessibilityservice.AccessibilityService` | Accessibility service binding |
| `android.settings.ACTION_WIFI_SETTINGS` | Open Wi-Fi settings |
| `android.intent.action.VIEW` | Open a URL in browser |
| Android global actions | `goHome`, `goBack` |
| `ACTION_SET_TEXT` | Type into focused editable node |

---

## 5. Foreground services / notifications

- **No foreground service** is declared or used.
- **No notification handling** is implemented (no `POST_NOTIFICATIONS` permission, no notification channel, no listener).
- Notifications are a **missing** feature (see `docs/FEATURES.md`).

---

## 6. System restrictions & assumptions

- Accessibility service must be **manually enabled by the user** in Settings before any screen reading or control works.
- `typeText` works only on the **currently focused** editable node; there is no fallback to find an editable field.
- `openAppByLabel` falls back through exact → substring label → substring package matching; ambiguous labels may open the wrong app.
- The app targets `compileSdk 36` with `targetSdk` unset (AGP defaults to compileSdk); behavior on future Android versions is unverified.
- `allowBackup="true"` means app data is includible in backups; consider `android:allowBackup="false"` for a release build.

---

## 7. Accuracy statement

All intents, permissions, and service behaviors above are traceable to `AndroidManifest.xml`, `res/xml/osmo_accessibility_service.xml`, and `control/OsmoAccessibilityService.kt`. Capabilities described as "open settings" mean opening the settings **screen**, not directly changing system state.
