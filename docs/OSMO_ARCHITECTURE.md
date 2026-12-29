# OSMO — Architecture

## System overview

OSMO is a single-activity Android application built with Kotlin and Jetpack Compose. Its responsibilities are separated into four areas:

1. **UI:** conversation, settings, approval prompts, and visual components.
2. **Conversation runtime:** manages turns, streaming, provider selection, and tool-call cycles.
3. **Provider adapters:** translate the shared model request format to cloud-provider APIs.
4. **Android control:** validates model-requested actions and executes approved tasks through Accessibility.

## Request flow

```mermaid
flowchart TD
    U[User message] --> UI[Compose UI]
    UI --> C[Conversation runtime]
    C --> P[Selected cloud provider]
    P --> C
    C -->|Text response| UI
    C -->|Tool request| G[Tool gateway]
    G --> A[Action policy]
    A -->|Forbidden| R[Refusal result]
    A -->|Approval required| AP[Typed approval]
    A -->|Permitted| E[Task executor]
    AP -->|Approved| E
    AP -->|Denied or expired| R
    E --> S[Android Accessibility service]
    S --> G
    G --> C
    R --> C
```

## Provider layer

The provider interface isolates the conversation runtime from API-specific formats. Implementations currently exist for OpenAI-compatible APIs, Google Gemini, and Anthropic. Requests are sent over the network; model inference takes place remotely.

## Conversation layer

The conversation runtime:
- Tracks turns and message ordering.
- Handles streaming and non-streaming completions.
- Routes tool requests through the registered tool gateway.
- Returns tool results to the provider conversation.
- Handles cancellation and provider errors.
- Rejects replayed tool-call identifiers.

Conversation history is currently held in memory; there is no persistent conversation database.

## Android control layer

The control layer contains:
- A command/tool catalog.
- A gateway from model tool calls to typed phone tasks.
- An action policy.
- A typed-approval coordinator.
- A task executor.
- A sensitive-screen guard.
- An Accessibility-backed screen session.

The executor supports a limited set of visible UI operations. Accessibility must be enabled by the user. Device behavior varies across Android versions and manufacturers, so real-device testing remains necessary.

## Security boundaries

Provider adapters do not execute Android actions directly. Model-requested actions pass through the tool gateway and action policy. Depending on the policy result, an action is refused, held for user approval, or executed. Approval is time-limited and bound to the relevant task and screen context.

The sensitive-screen guard blocks detected financial, credential, masked, or ambiguous surfaces. It is heuristic protection, not a formal guarantee that every sensitive screen will be detected.

## Inference and connectivity

The model runs on a remote cloud provider. The Android app is the client and orchestration layer. OSMO has no local model runtime and no offline AI mode.

## Known architectural gaps

- No persistent conversation storage.
- No voice or speech pipeline.
- No image, camera, or audio input pipeline.
- No notification integration.
- No Android instrumentation/UI test suite.
- Limited real-device validation.
