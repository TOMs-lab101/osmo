# OSMO verification handoff (OpenCode / Windows)

Branch: `work/release-readiness` (never main). Tip at handoff: see git log.

## Run
```
git fetch && git checkout work/release-readiness && git pull
cd android
gradlew :app:testDebugUnitTest
gradlew :app:assembleDebug
```
Install on AVD, then check:
1. Add provider (preset quick-add), save key, load models, select model. Restart app: model still selected, history restored.
2. Edit provider, leave key blank, save: key preserved (test connection still works).
3. Enable accessibility service. Typed: `open settings`, `scroll down`, `go home`, `go back`. Each result shows verified evidence.
4. Agent task with tool-capable model: "open settings and tell me what you see" — observe_screen + verified actions, timeline visible, Stop works mid-turn.
5. Settings → Allow screenshot observation → grant consent. Agent task on a screen with little accessibility text: timeline shows screenshot attached (vision model) or skipped (non-vision model). Deny consent: accessibility-only message.
6. Kill/restart during history: conversations + task runs persist (Room).

## Known unverified risks
- Room 2.8.5 + KSP 2.3.13 with AGP 9.4.1 (first build will confirm).
- MediaProjection FGS type on API 34+; notification permission.
- Provider vision payloads (OpenAI/Gemini/Anthropic) not yet exercised live.
- No auto-switch to a different vision model yet: screenshots are skipped, with timeline note, if selected model is not vision-capable.

Report exact Gradle/test errors back; do not silently change versions.
