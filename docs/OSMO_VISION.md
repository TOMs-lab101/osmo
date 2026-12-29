# OSMO — Product direction

## What OSMO is

OSMO is an Android AI assistant that connects cloud-hosted language models to a mobile interface and a permission-controlled set of phone actions.

The Android app handles the interface, provider configuration, conversation flow, approval process, and supported device interactions. AI inference happens on the selected provider's servers.

## Product principles

- **Useful, not just conversational:** connect model responses to practical, user-approved phone actions.
- **Provider choice:** allow users to configure supported model providers instead of locking the app to one provider.
- **User control:** make device actions visible and require approval where policy says it is needed.
- **Modular design:** keep provider, conversation, and Android-control responsibilities separated.
- **Honest capability claims:** clearly distinguish working features from incomplete or planned features.

## Intended experience

A user chats with a configured cloud model. When a request can be handled by a supported phone action, the model may request that action. OSMO checks the request against its action policy, asks for typed approval when required, executes an allowed action through Android Accessibility, and returns the result to the conversation.

## Platform and connectivity

OSMO is an Android application, not a replacement Android operating system. It requires internet access and a configured cloud AI provider for model responses. It does not include an on-device model runtime or offline AI mode.

Compatibility with older phones must be tested on real devices. Android version, available memory, vendor restrictions, network quality, and accessibility implementation can all affect the experience. OSMO does not guarantee that it will run well on every low-end phone.

## Current scope

Implemented today:
- Text chat with supported cloud providers.
- Provider and model configuration.
- Tool calling for a limited set of phone actions.
- Policy checks and typed approval.
- Android Accessibility-based execution.

Not implemented today:
- Voice input or speech output.
- Image, camera, or audio understanding.
- Notification management.
- Offline AI or on-device model inference.

See [FEATURES.md](FEATURES.md) for the detailed status.
