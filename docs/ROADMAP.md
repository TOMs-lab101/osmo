# OSMO — Roadmap

This roadmap separates work that exists from work that remains. A planned item is not an implemented feature.

## Current baseline

OSMO currently provides cloud-backed text chat, provider configuration, model selection, tool calling, and a guarded Android Accessibility action layer.

AI inference is remote. OSMO does not include an on-device model runtime or offline AI mode; local inference is not part of the current product plan.

## Next priorities

### 1. Stabilize the existing app
- Re-run the full debug build and JVM unit-test suite from a clean checkout.
- Add dedicated tests for the Anthropic provider.
- Add tests for Settings state and provider configuration.
- Fix known compiler warnings and the tool-refusal message formatting issue.
- Verify provider error handling and cancellation behavior.

### 2. Validate Android actions on real devices
- Test the accessibility service on supported Android versions and device manufacturers.
- Verify each supported action and its failure behavior.
- Improve action-target matching and sensitive-screen detection.
- Add instrumentation/UI tests for critical flows.
- Document known Android restrictions and unsupported actions.

### 3. Improve the chat experience
- Improve conversation state and provider/model selection persistence.
- Improve loading, cancellation, error, and approval states.
- Improve accessibility and small-screen layout behavior.

### 4. Evaluate voice support
- Decide whether voice input and text-to-speech are practical for the target devices.
- If approved, implement permissions, lifecycle handling, and clear user controls.
- Do not describe voice as available until it is implemented and tested.

### 5. Evaluate multimodal input
- Assess image input and camera integration as separate features.
- Confirm provider support, data handling, permissions, and device compatibility before implementation.
- Do not promise image, camera, or audio understanding until working end-to-end.

## Explicitly out of scope

- Running language models directly on the phone.
- Offline AI inference.
- Claims that OSMO can run every feature on 2 GB or other low-memory phones.
- Replacing Android or acting as an unrestricted device-control system.

These exclusions keep the project focused on a realistic cloud-backed Android assistant.
