# OSMO — Android integration

## Application

OSMO is a native Android application using Kotlin and Jetpack Compose. The current minimum SDK is API 28 and the compile SDK is 36.

## Permissions and services

The manifest declares internet access. OSMO's Accessibility service is protected by Android's BIND_ACCESSIBILITY_SERVICE permission and must be manually enabled by the user in Android Settings.

The service is configured to retrieve window content and perform gestures. This enables the limited screen-reading and UI-action features described below. It is a sensitive capability and must remain subject to the app's action policy and approval flow.

## Supported operations

The current accessibility-backed screen session supports:
- Reading the visible accessibility node tree.
- Tapping visible targets.
- Scrolling.
- Home and Back navigation.
- Opening apps through launcher intents.
- Opening selected Settings screens, including Wi-Fi settings.
- Opening URLs.
- Typing into the currently focused editable field.

Opening Wi-Fi settings does not directly toggle Wi-Fi or read saved networks. Typing only targets the focused editable node.

## Safety and limitations

- The user must enable the Accessibility service before screen interaction works.
- The action layer is limited to supported operations; it is not unrestricted device control.
- A target may be unavailable or represented differently across apps and Android versions.
- App labels and substring matching can be ambiguous.
- The sensitive-screen guard uses heuristics and cannot guarantee detection of every sensitive screen.
- Real-device testing is required before claiming broad device compatibility.

## Not implemented

OSMO does not currently handle notifications, SMS, contacts, location, microphone input, image/camera input, or speech output. Do not add permissions for these capabilities until the feature is designed and implemented.

See FEATURES.md for the current feature inventory.
