# OSMO — Roadmap

**Product:** OSMO  
**Status:** Phase 1 (Foundation & rebranding) complete — this is the continuation of the earlier Anibus codebase, rebranded to OSMO.

The roadmap is staged and realistic. Each phase lists what is **completed**, **in progress**, and **planned**. Capabilities are not claimed unless implemented and tested.

---

## Phase 1 — Foundation and rebranding ✅ COMPLETED

- Rebrand `ai.anibus` / "Anibus" → `ai.osmo` / "OSMO" (package, namespace, applicationId, class names, resources, strings, theme).
- Migrate all Kotlin sources under `ai/osmo` (main + test).
- Update Manifest, resources (strings, colors, themes, accessibility-service XML, icons), Gradle files.
- Create documentation suite: `README.md`, `docs/OSMO_VISION.md`, `docs/OSMO_ARCHITECTURE.md`, `docs/FEATURES.md`, `docs/TECH_STACK.md`, `docs/AI_SYSTEM.md`, `docs/ANDROID_INTEGRATION.md`, `docs/ROADMAP.md`, `docs/DEVELOPMENT.md`, `docs/CHANGELOG.md`, `docs/OSMO_REBRANDING_REPORT.md`.
- Verify: no residual `anibus` references in source; debug build succeeds; unit tests run.

> No new AI features were added in this phase. Only identity, packaging, and documentation changed.

---

## Phase 2 — Reliable AI chat 🔲 PLANNED

- Harden the OpenAI-compatible and Gemini chat paths (edge cases, malformed responses, empty choices).
- Add `AnthropicProviderTest` (provider exists but is untested).
- Add unit tests for `SettingsScreen` / `SettingsViewModel` (currently missing).
- Persist last-selected provider/model across app restarts.
- Improve streaming UX (cancellation, partial-output handling already present; polish).
- Fix known code warnings: `ScreenSession` override parameter names (`screenHeightPx`), deprecated `quadraticBezierTo` → `quadraticTo` in `OsmoSpirit`.

---

## Phase 3 — Tool calling and action verification 🔲 PLANNED

- Fix the `ControlToolGateway.refusalMessage` quote-nesting bug for `find_and_tap` and `type_text`.
- Expand `TaskExecutor` integration coverage (tests currently use `FakeScreenSession`, not the real accessibility service).
- Add more device tasks (e.g. toggle-type actions, app-specific deep links) — each gated by `ActionPolicy`.
- Strengthen `SensitiveScreenGuard` detection (reduce false positives/negatives).
- Run accessibility end-to-end flows on a real device/emulator (requires user to enable the accessibility service).

---

## Phase 4 — Voice input/output 🔲 PLANNED

- Replace the microphone stub: `MicrophoneButton(state = MicrophoneUiState.UNAVAILABLE, onClick = null)` → live voice input.
- Add `android.permission.RECORD_AUDIO` and a speech-recognition path.
- Add text-to-speech (TTS) for reading model replies aloud.
- Voice is currently **absent**; this is a new feature, not a bug fix.

---

## Phase 5 — Multimodal support 🔲 PLANNED

- Image input / camera input.
- Image understanding via a multimodal-capable provider.
- Audio understanding.

> Not started. No image/camera/audio code exists. Multimodal support is a long-term direction (objective E in `docs/OSMO_VISION.md`), not a near-term commitment.

---

## Phase 6 — Local model integration 🔲 PLANNED (research)

- Investigate lightweight models, quantization, and efficient inference.
- Evaluate on-device inference on constrained hardware (CPU-only, limited RAM).
- Decide whether local models can meet quality/latency bars; cloud APIs remain the default.

> Does **not** promise offline operation on a 2 GB RAM smartphone. Research-led; may remain cloud-default.

---

## Phase 7 — Resource-efficient operation 🔲 PLANNED

- Optimize for modest devices: smaller Compose layouts, reduced overdraw, efficient coroutine use, byte-limited HTTP bodies (already present in `HttpTransport`).
- Test on older/resource-constrained Android devices.
- Enable minification for release builds (currently `isMinifyEnabled = false`).

---

## Phase 8 — Specialized experiences 🔲 PLANNED (future product directions)

- OSMO Learn — educational assistance.
- OSMO Krishi — agricultural assistance.
- OSMO Vision — image understanding.
- OSMO Agent — tool-based task execution.

> These are future product directions, not existing modules. No work has begun.

---

## Summary: completed vs planned

| Phase | Name | Status |
|---|---|---|
| 1 | Foundation and rebranding | ✅ Completed |
| 2 | Reliable AI chat | 🔲 Planned |
| 3 | Tool calling and action verification | 🔲 Planned |
| 4 | Voice input/output | 🔲 Planned |
| 5 | Multimodal support | 🔲 Planned |
| 6 | Local model integration | 🔲 Planned (research) |
| 7 | Resource-efficient operation | 🔲 Planned |
| 8 | Specialized experiences | 🔲 Planned (future) |
