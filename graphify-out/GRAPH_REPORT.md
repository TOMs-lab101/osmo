# Graph Report - Anibus AI  (2026-11-01)

## Corpus Check
- 57 files · ~40,915 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 19 file(s) not represented in the graph (top: .xml 8, .log 5, .properties 2)

## Summary
- 999 nodes · 2636 edges · 49 communities (26 shown, 23 thin omitted)
- Extraction: 89% EXTRACTED · 11% INFERRED · 0% AMBIGUOUS · INFERRED: 278 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `49c01828`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- AnibusSpirit.kt
- ConversationEngine
- ProviderRequest
- .node
- AGENTS.md
- AnibusAccessibilityService
- PhoneTask
- CommandParserTest
- JsonValue
- FakeProvider
- SecretKeystoreStore.kt
- ControlCoordinatorTest
- CredentialStore
- ProviderException
- Text
- AnibusTheme.kt
- OpenAiProviderTest
- ProviderErrorCode
- ConversationViewModel.kt
- Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture
- ConversationViewModelTest.kt
- ToolExecutionStatus
- FakeProvider
- messageSegments
- Composable
- MicrophoneUiState
- ToolCardStatus
- AiRuntime.kt
- HttpTransport.kt
- OpenAiProvider
- ToolCallRequest
- .stream
- FinishReason
- PART B — Proposed Complete AI Architecture (provider-independent)
- PART D — Recommended Dependency List
- CountingInputStream

## God Nodes (most connected - your core abstractions)
1. `TaskExecutorTest` - 41 edges
2. `OpenAiProviderTest` - 41 edges
3. `JsonValue` - 34 edges
4. `ConversationViewModel` - 33 edges
5. `OpenAiProvider` - 32 edges
6. `WireJsonTest` - 30 edges
7. `ProviderRequest` - 27 edges
8. `AnibusAccessibilityService` - 26 edges
9. `PhoneTask` - 25 edges
10. `ControlCoordinator` - 24 edges

## Surprising Connections (you probably didn't know these)
- `B4. Hybrid routing policy (on-device first, cloud escalate)` --references--> `LlmProvider`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/provider/LlmProvider.kt
- `B7. Memory / persistence` --references--> `SecretKeystoreStore`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/provider/SecretKeystoreStore.kt
- `PART C — Existing vs. Missing Implementation Table` --references--> `AnibusAccessibilityService`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/AnibusAccessibilityService.kt
- `B3. The tool-call bridge: LLM → phone control (the key integration)` --references--> `CommandParser`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/CommandParser.kt
- `PART C — Existing vs. Missing Implementation Table` --references--> `CommandParser`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/CommandParser.kt

## Import Cycles
- None detected.

## Communities (49 total, 23 thin omitted)

### Community 2 - "ConversationEngine"
Cohesion: 0.17
Nodes (7): ConversationEngine, Message, MessageRole, AGENT, SYSTEM, USER, ConversationEngineTest

### Community 3 - "ProviderRequest"
Cohesion: 0.13
Nodes (14): B2. Provider contract — already exists, extend minimally, ModelUpdate, ProviderResponse, RequestId, Completed, ContentDelta, LlmProvider, ProviderRequest (+6 more)

### Community 6 - ".node"
Cohesion: 0.06
Nodes (12): NodeFinder, Allowed, Blocked, SensitiveScreenGuard, Verdict, TreeSignature, IntBounds, UiNode (+4 more)

### Community 19 - "PhoneTask"
Cohesion: 0.06
Nodes (27): B3. The tool-call bridge: LLM → phone control (the key integration), PART C — Existing vs. Missing Implementation Table, ActionPolicy, PolicyVerdict, FORBIDDEN, GRANTED, NEEDS_APPROVAL, Back (+19 more)

### Community 21 - "JsonValue"
Cohesion: 0.06
Nodes (20): ArrayValue, BooleanValue, JsonValue, NullValue, NumberValue, ObjectValue, StringValue, JsonSchema (+12 more)

### Community 22 - "FakeProvider"
Cohesion: 0.40
Nodes (4): ModelInfo, ProviderCapabilities, ConversationViewModelTest, FakeProvider

### Community 23 - "SecretKeystoreStore.kt"
Cohesion: 0.09
Nodes (3): SecretKeystoreStore, Utf8SecretCodec, Utf8SecretCodecTest

### Community 26 - "ProviderException"
Cohesion: 0.14
Nodes (12): Api, Auth, BadResponse, InvalidRequest, Network, NotConfigured, ProviderException, RateLimited (+4 more)

### Community 27 - "Text"
Cohesion: 0.33
Nodes (10): AnibusApp(), AnibusScreen(), ConversationArea(), ConversationHeader(), EmptyConversation(), InputBar(), MessageBody(), MessageBubble() (+2 more)

### Community 29 - "OpenAiProviderTest"
Cohesion: 0.13
Nodes (4): TokenUsage, FakeHttpServer, RecordedRequest, OpenAiProviderTest

### Community 30 - "ProviderErrorCode"
Cohesion: 0.17
Nodes (12): ProviderErrorCode, AUTHENTICATION, BAD_RESPONSE, INVALID_REQUEST, NETWORK, NOT_CONFIGURED, RATE_LIMITED, SERVER (+4 more)

### Community 31 - "ConversationViewModel.kt"
Cohesion: 0.10
Nodes (10): ConversationUiState, ConversationViewModel, DenyAllToolGateway, TurnContext, MessageRole, ASSISTANT, SYSTEM, TOOL (+2 more)

### Community 32 - "Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture"
Cohesion: 0.09
Nodes (22): A1. What Needle 3 is (verified from primary sources), A2. C API surface (single header `needle.h`), A3. Android platform support (verified from HF repo tree), A4. Whistle (speech-to-text via the same engine, verified), A5. Risks / open questions for the POC (must be answered before committing), Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture, `camera/` (R6) — `camera/FrameSource.kt`, `camera/FrameToMessage.kt`, `conversation/` (orchestration — R2) (+14 more)

### Community 33 - "ConversationViewModelTest.kt"
Cohesion: 0.15
Nodes (16): Key, TurnRequest, TurnStarted, AccountId, ConversationId, ConversationMessage, Json, MessageContent (+8 more)

### Community 34 - "ToolExecutionStatus"
Cohesion: 0.25
Nodes (8): ToolExecutionStatus, CANCELLED, DENIED, FAILED, INVALID_ARGUMENTS, REQUIRES_APPROVAL, SUCCEEDED, UNKNOWN_TOOL

### Community 35 - "FakeProvider"
Cohesion: 0.40
Nodes (8): ConversationRuntime, ModelCatalog, ProviderRegistry, ToolCallId, ToolCallResult, ToolExecutionGateway, AiRuntimeTest, FakeProvider

### Community 36 - "messageSegments"
Cohesion: 0.24
Nodes (6): CodeBlock(), Code, inlineCodeAnnotatedString(), MessageSegment, messageSegments(), MessageFormattingTest

### Community 37 - "Composable"
Cohesion: 0.49
Nodes (9): ApprovalCard(), ConversationErrorCard(), MicrophoneButton(), MicrophoneGlyph(), ProcessingIndicator(), StateEyebrow(), StateSurface(), ToolExecutionCard() (+1 more)

### Community 38 - "MicrophoneUiState"
Cohesion: 0.40
Nodes (5): MicrophoneUiState, LISTENING, PROCESSING, READY, UNAVAILABLE

### Community 39 - "ToolCardStatus"
Cohesion: 0.40
Nodes (5): ToolCardStatus, AWAITING_APPROVAL, COMPLETED, FAILED, RUNNING

### Community 40 - "AiRuntime.kt"
Cohesion: 0.16
Nodes (13): P0GuardedToolExecutionGateway, AssistantMessage, RuntimeEvent, Terminal, ToolFinished, ToolStarted, TurnTerminal, TurnTerminalStatus (+5 more)

### Community 41 - "HttpTransport.kt"
Cohesion: 0.16
Nodes (4): PART F — Staged Implementation Roadmap, HttpResponse, HttpTransport, HttpUrlTransport

### Community 43 - "ToolCallRequest"
Cohesion: 0.26
Nodes (6): ToolCallRequest, ToolDefinition, ToolRegistry, ToolSafety, PROTECTED_ACTION, SIDE_EFFECT_FREE

### Community 45 - "FinishReason"
Cohesion: 0.25
Nodes (8): FinishReason, CANCELLED, CONTENT_FILTER, ERROR, LENGTH, STOP, TOOL_CALLS, UNKNOWN

### Community 46 - "PART B — Proposed Complete AI Architecture (provider-independent)"
Cohesion: 0.33
Nodes (6): B1. Layered runtime, B4. Hybrid routing policy (on-device first, cloud escalate), B5. Voice pipeline (distinguishing real-time streaming from request-response), B6. Camera pipeline, B7. Memory / persistence, PART B — Proposed Complete AI Architecture (provider-independent)

### Community 47 - "PART D — Recommended Dependency List"
Cohesion: 0.40
Nodes (5): Add later (phase-gated), Add now (required for Stage R1–R2), Build-time only (Needle integration), Deliberately avoid (for now), PART D — Recommended Dependency List

## Knowledge Gaps
- **69 isolated node(s):** `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`, `TypeText`, `UP` (+64 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 269 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **23 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ConversationViewModel` connect `ConversationViewModel.kt` to `Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture`, `ConversationViewModelTest.kt`, `ConversationEngine`, `FakeProvider`, `AnibusApp.kt`, `ToolCallRequest`, `AnibusAccessibilityService`, `PhoneTask`, `JsonValue`, `FakeProvider`, `Text`?**
  _High betweenness centrality (0.145) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `ConversationViewModel` (e.g. with ``conversation/` (orchestration — R2)` and `ConversationRuntime`) actually correct?**
  _`ConversationViewModel` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED` to the rest of the system?**
  _69 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AnibusApp.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.06451612903225806 - nodes in this community are weakly interconnected._
- **Why does `PART C — Existing vs. Missing Implementation Table` connect `PhoneTask` to `Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture`, `ConversationViewModelTest.kt`, `ProviderRequest`, `.node`, `AnibusAccessibilityService`, `CommandParserTest`, `FakeProvider`, `ProviderException`?**
  _High betweenness centrality (0.133) - this node is a cross-community bridge._
- **Should `AnibusSpirit.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.09956709956709957 - nodes in this community are weakly interconnected._
- **Why does `ControlCoordinator` connect `PhoneTask` to `ControlCoordinatorTest`, `HttpTransport.kt`, `ConversationViewModel.kt`?**
  _High betweenness centrality (0.108) - this node is a cross-community bridge._