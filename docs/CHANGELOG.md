# OSMO — Changelog

## 2026-12-30 — Documentation cleanup

- Rewrote the project overview around the current cloud-backed Android assistant.
- Removed outdated historical migration narrative from the active documentation.
- Clarified that model inference runs through cloud providers.
- Removed on-device inference and offline AI from the product roadmap.
- Separated implemented features from incomplete and unverified work.
- Clarified that unit-test inventory is not proof of a passing test run.

## Current implementation baseline

- Kotlin Android application with Jetpack Compose.
- Cloud-provider adapters for OpenAI-compatible APIs, Gemini, and Anthropic.
- Text conversation, streaming, provider settings, and tool calling.
- Guarded Accessibility-based phone actions with typed approval.
- API-key encryption using Android Keystore.

## Known gaps

Voice input, text-to-speech, image/camera/audio input, notification handling, persistent conversation storage, Android instrumentation tests, dedicated Anthropic tests, and broad real-device validation remain incomplete.
