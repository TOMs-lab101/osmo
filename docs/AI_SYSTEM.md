# OSMO — AI system

## Overview

OSMO is a cloud-backed Android AI client with a guarded phone-action layer.

The selected model runs on the provider's remote infrastructure. The Android app manages provider configuration, conversation state, streaming, tool requests, approval, and Android actions. There is no on-device model runtime or offline inference mode.

## Model-provider boundary

The provider abstraction is defined by the ai.osmo.provider.LlmProvider interface. It separates provider-specific request/response formats from the conversation runtime.

Implemented adapters:
- OpenAI-compatible chat completions.
- Google Gemini.
- Anthropic Messages API.

Provider features vary. Streaming, model discovery, tool calling, and usage reporting are not necessarily supported identically by every provider. Anthropic's implementation currently lacks dedicated unit tests.

## Conversation flow

1. The user submits a message.
2. The conversation runtime sends the request to the selected cloud provider.
3. The provider response is streamed or returned as a completion.
4. If the model requests a registered tool, OSMO validates and routes the request.
5. The action policy decides whether the request is forbidden, requires approval, or may proceed.
6. If approval is required, the user must approve or deny it.
7. An allowed action is executed through the Android control layer.
8. The result is returned to the model, which can then respond to the user.

Provider errors and cancellation are surfaced as errors or terminal states rather than being disguised as successful model replies.

## Phone-action boundary

The tool gateway maps a limited catalog of model-requested tools to Android tasks. The action policy and approval coordinator are separate from provider adapters. Provider responses cannot directly bypass the action gateway.

The accessibility executor operates on the visible Android interface. It is not a general privileged system API and cannot guarantee that every app or screen is controllable.

## Context and storage

- Conversation messages are held in in-memory conversation state.
- There is no persistent conversation database, vector store, or retrieval-augmented generation system.
- Non-secret provider configuration is stored locally.
- API keys are stored using Android Keystore-backed encryption.

## Connectivity and inference

- Model inference: cloud provider.
- Internet: required for model responses.
- API credentials: user-configured provider keys.
- Offline model responses: unsupported.
- On-device language-model inference: not included.

## Current gaps

Voice input, text-to-speech, image/camera input, audio understanding, notification handling, and persistent conversation history are not implemented. See [FEATURES.md](FEATURES.md).
