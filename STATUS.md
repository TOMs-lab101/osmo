# OSMO status (work/release-readiness)

## Implemented (code committed, build/device verification pending)
- Chat + agent loop with tool calling, approval parking, Stop/cancel, timeline card, quick tasks
- Phone tools: open app/settings/url, web search, find+tap, scroll, swipe (typed + gateway-ready; catalog pending OpenCode), home, back, type, observe_screen
- Verified execution: observe-act-verify with before/after evidence to model and UI
- Screen observation: accessibility summary (password nodes excluded), event-driven change signal incl. same-app content changes
- Vision: MediaProjection consent + FGS capture (half res, quarter on low-RAM), stale-frame rejection, image content in OpenAI/Gemini/Anthropic adapters, never sent to non-vision models
- Providers: presets (11 OpenAI-compatible), edit-preserves-key, selected-model persistence, ModelRouter + fallback on provider failure, known-vision detection
- Room history: conversations/messages/task runs, history screen with empty/unavailable states
- Voice input via system speech recognition with permission flow and honest errors
- Floating assistant bubble with overlay permission fallback, stops on task removal
- Permissions/settings UI: accessibility status, screenshot consent, floating toggle
- minSdk 26 (Android 8)
- Capture consent auto-stop after 5 min (battery)

## Fixed from OpenCode diagnosis (unverified until test run)
- P0 Room conversation data loss: REPLACE upsert cascaded message deletion; now IGNORE insert + touch updatedAt (891bddf)
- P0 ControlCoordinator no-op sleeper: production default now Thread.sleep (8960cac)
- org.json JVM tests: real org.json test dependency (2a631b0)
- Task history: finish only from RUNNING, stable ordering (58886f3)

## Partially implemented
- Vision auto-switch to a different configured vision model (currently skip-with-note)
- Swipe not yet in PhoneToolCatalog (OpenCode boundary)
- Routing preference UI, capability probing from model discovery
- Cleartext LAN endpoints, Gemini probe honesty (pre-existing)

## Unverified
- Gradle build, unit tests, AVD/device runs (no SDK in agent environment; OpenCode/Windows)
- Room 2.8.5 + KSP 2.3.13 on AGP 9.4.1; API 26 runtime behavior; MediaProjection FGS on API 34+
- Provider vision payloads live; accessibility reliability per OEM

## Reference projects
- Freedive (LarryWg/freedive, MIT, Android 12+ control): floating Pip, opt-in agent/screenshot sharing, approval for edits
- MiniSkydive (MiG-NJU/MiniSkydive, Apache-2.0, Android 11+): floating controls, offline speech
- skyphone (qybaihe/skyphone, Android 11+): overlay captions, bounded scroll + retry
- Droid (AlexanderDetkov/droid, GPL-3.0, Android 13+): virtual display via wireless debugging; license + API floor incompatible with OSMO API 26 goal, not copied
- Skyfall (MuhammadAashirAslam/Skyfall, Android 11+): floating island, tier-0 local router; OSMO typed-command path covers local routing

## Provider/tool compatibility
- Phone-control layer is provider-independent: accessibility, gestures, typing, app launch, verification run on-device regardless of model.
- Native tool calling: OpenAI-compatible, Gemini, Anthropic adapters each translate the same tool catalog; verified execution evidence returns as tool results.
- Models known not to support tools are blocked from agent tasks with an honest notice (no fake execution); typed deterministic commands still work without any model.
- Structured-action fallback for non-tool models: not yet implemented.
- Screenshot vision: only sent to vision-capable models; otherwise skipped with timeline note.
