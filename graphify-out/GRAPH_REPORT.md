# Graph Report - Anibus AI  (2026-11-02)

## Corpus Check
- 68 files · ~55,465 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 19 file(s) not represented in the graph (top: .xml 8, .log 5, .properties 2)

## Summary
- 1233 nodes · 3480 edges · 65 communities (22 shown, 43 thin omitted)
- Extraction: 90% EXTRACTED · 10% INFERRED · 0% AMBIGUOUS · INFERRED: 340 edges (avg confidence: 0.86)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `82bf5fad`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- AnibusSpirit.kt
- OpenAiProvider
- WireJson
- .node
- AGENTS.md
- AnibusAccessibilityService
- ControlCoordinator
- CommandParserTest
- JsonValue
- GeminiProvider
- SecretKeystoreStore.kt
- ControlCoordinatorTest
- AnthropicProvider
- HttpTransportTest
- Text
- AnibusTheme.kt
- OpenAiProviderTest
- ProviderErrorCode
- Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture
- ConversationViewModel
- ConversationViewModelTest.kt
- ToolCallId
- messageSegments
- Composable
- MicrophoneUiState
- ToolCardStatus
- JsonValue
- HttpTransport.kt
- ToolDefinition
- CountingInputStream
- FinishReason
- CountingInputStream
- UiNode
- ScreenSession
- SettingsViewModel
- FakeScreenSession
- ProviderRuntime
- MainActivity.kt
- ProviderRequest
- LlmProvider
- CountingInputStream
- PhoneToolCatalogTest.kt
- ApiProtocol
- UiNode
- AnibusApplication

## God Nodes (most connected - your core abstractions)
1. `JsonValue` - 54 edges
2. `TaskExecutorTest` - 41 edges
3. `OpenAiProviderTest` - 41 edges
4. `ConversationViewModel` - 38 edges
5. `ProviderRequest` - 38 edges
6. `ProviderRuntime` - 37 edges
7. `PhoneTask` - 35 edges
8. `OpenAiProvider` - 33 edges
9. `ToolDefinition` - 33 edges
10. `WireJsonTest` - 33 edges

## Surprising Connections (you probably didn't know these)
- `B7. Memory / persistence` --references--> `SecretKeystoreStore`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/provider/SecretKeystoreStore.kt
- `PART C — Existing vs. Missing Implementation Table` --references--> `AnibusAccessibilityService`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/AnibusAccessibilityService.kt
- `G1. Automated tests (no live network)` --references--> `PhoneTask`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/Commands.kt
- `PART F — Staged Implementation Roadmap` --references--> `ControlCoordinator`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/ControlCoordinator.kt
- `PART C — Existing vs. Missing Implementation Table` --references--> `NodeFinder`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/NodeFinder.kt

## Import Cycles
- None detected.

## Communities (65 total, 43 thin omitted)

### Community 6 - ".node"
Cohesion: 0.08
Nodes (8): Allowed, Blocked, SensitiveScreenGuard, Verdict, TestTrees, NodeFinderTest, SensitiveScreenGuardTest, TaskExecutorTest

### Community 19 - "ControlCoordinator"
Cohesion: 0.06
Nodes (32): B3. The tool-call bridge: LLM → phone control (the key integration), PART C — Existing vs. Missing Implementation Table, ActionPolicy, PolicyVerdict, FORBIDDEN, GRANTED, NEEDS_APPROVAL, CommandParser (+24 more)

### Community 23 - "SecretKeystoreStore.kt"
Cohesion: 0.06
Nodes (5): CredentialStore, InMemoryCredentialStore, SecretKeystoreStore, Utf8SecretCodec, Utf8SecretCodecTest

### Community 25 - "AnthropicProvider"
Cohesion: 0.21
Nodes (3): AnthropicProvider, ToolAssembly, HttpRequest

### Community 27 - "Text"
Cohesion: 0.27
Nodes (15): AnibusApp(), AnibusScreen(), CodeBlock(), ConversationArea(), ConversationHeader(), EmptyConversation(), InputBar(), MessageBody() (+7 more)

### Community 29 - "OpenAiProviderTest"
Cohesion: 0.13
Nodes (4): TokenUsage, FakeHttpServer, RecordedRequest, OpenAiProviderTest

### Community 30 - "ProviderErrorCode"
Cohesion: 0.12
Nodes (17): ProviderErrorCode, AUTHENTICATION, BAD_RESPONSE, INVALID_REQUEST, NETWORK, NOT_CONFIGURED, RATE_LIMITED, SERVER (+9 more)

### Community 32 - "Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture"
Cohesion: 0.06
Nodes (34): A1. What Needle 3 is (verified from primary sources), A2. C API surface (single header `needle.h`), A3. Android platform support (verified from HF repo tree), A4. Whistle (speech-to-text via the same engine, verified), A5. Risks / open questions for the POC (must be answered before committing), Add later (phase-gated), Add now (required for Stage R1–R2), Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture (+26 more)

### Community 33 - "ConversationViewModel"
Cohesion: 0.09
Nodes (14): TurnStarted, ConversationUiState, ConversationViewModel, TurnContext, ConversationId, ConversationMessage, MessageId, MessageRole (+6 more)

### Community 34 - "ConversationViewModelTest.kt"
Cohesion: 0.11
Nodes (23): Key, AccountId, Api, Auth, BadResponse, InvalidRequest, ModelId, ModelIdentity (+15 more)

### Community 35 - "ToolCallId"
Cohesion: 0.14
Nodes (24): P0GuardedToolExecutionGateway, AssistantMessage, ConversationRuntime, ModelCatalog, ModelUpdate, ProviderRegistry, RuntimeEvent, Terminal (+16 more)

### Community 36 - "messageSegments"
Cohesion: 0.27
Nodes (5): Code, inlineCodeAnnotatedString(), MessageSegment, messageSegments(), MessageFormattingTest

### Community 37 - "Composable"
Cohesion: 0.49
Nodes (8): ApprovalCard(), ConversationErrorCard(), MicrophoneButton(), MicrophoneGlyph(), ProcessingIndicator(), StateEyebrow(), StateSurface(), ToolExecutionCard()

### Community 38 - "MicrophoneUiState"
Cohesion: 0.40
Nodes (5): MicrophoneUiState, LISTENING, PROCESSING, READY, UNAVAILABLE

### Community 39 - "ToolCardStatus"
Cohesion: 0.40
Nodes (5): ToolCardStatus, AWAITING_APPROVAL, COMPLETED, FAILED, RUNNING

### Community 40 - "JsonValue"
Cohesion: 0.24
Nodes (7): ArrayValue, BooleanValue, JsonValue, NullValue, NumberValue, ObjectValue, StringValue

### Community 41 - "HttpTransport.kt"
Cohesion: 0.29
Nodes (4): PART F — Staged Implementation Roadmap, HttpResponse, HttpTransport, HttpUrlTransport

### Community 43 - "ToolDefinition"
Cohesion: 0.07
Nodes (29): ControlToolGateway, PhoneToolCatalog, Json, MessageContent, Text, ToolCallRequest, ToolExecutionStatus, CANCELLED (+21 more)

### Community 45 - "FinishReason"
Cohesion: 0.25
Nodes (8): FinishReason, CANCELLED, CONTENT_FILTER, ERROR, LENGTH, STOP, TOOL_CALLS, UNKNOWN

### Community 56 - "ProviderRequest"
Cohesion: 0.16
Nodes (11): ProviderResponse, RequestId, Completed, ContentDelta, ProviderRequest, ProviderStreamEvent, RequestIdGenerator, Started (+3 more)

### Community 57 - "LlmProvider"
Cohesion: 0.22
Nodes (8): B1. Layered runtime, B2. Provider contract — already exists, extend minimally, B4. Hybrid routing policy (on-device first, cloud escalate), B5. Voice pipeline (distinguishing real-time streaming from request-response), B6. Camera pipeline, B7. Memory / persistence, PART B — Proposed Complete AI Architecture (provider-independent), LlmProvider

### Community 61 - "ApiProtocol"
Cohesion: 0.40
Nodes (4): ApiProtocol, ANTHROPIC_NATIVE, GEMINI_NATIVE, OPENAI_COMPATIBLE

## Knowledge Gaps
- **75 isolated node(s):** `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`, `WebSearch`, `TypeText` (+70 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 293 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **43 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ConversationViewModel` connect `ConversationViewModel` to `Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture`, `AnibusApp.kt`, `ConversationViewModelTest.kt`, `ToolCallId`, `ToolDefinition`, `AnibusAccessibilityService`, `ControlCoordinator`, `ProviderRuntime`, `MainActivity.kt`, `Text`?**
  _High betweenness centrality (0.111) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `ConversationViewModel` (e.g. with ``conversation/` (orchestration — R2)` and `ConversationRuntime`) actually correct?**
  _`ConversationViewModel` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED` to the rest of the system?**
  _75 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AnibusApp.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.07407407407407407 - nodes in this community are weakly interconnected._
- **Why does `JsonValue` connect `JsonValue` to `ConversationViewModel`, `OpenAiProvider`, `ConversationViewModelTest.kt`, `WireJson`, `ToolDefinition`, `JsonValue`, `GeminiProvider`, `AnthropicProvider`?**
  _High betweenness centrality (0.085) - this node is a cross-community bridge._
- **Should `AnibusSpirit.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.10476190476190476 - nodes in this community are weakly interconnected._
- **Why does `ProviderRuntime` connect `ProviderRuntime` to `ConversationViewModel`, `ConversationViewModelTest.kt`, `ConversationStates.kt`, `ApiProtocol`, `SettingsViewModel`, `MainActivity.kt`, `SecretKeystoreStore.kt`, `Text`, `AnibusApplication`, `SettingsViewModel.kt`?**
  _High betweenness centrality (0.082) - this node is a cross-community bridge._