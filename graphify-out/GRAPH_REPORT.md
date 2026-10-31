# Graph Report - Anibus AI  (2026-10-31)

## Corpus Check
- 53 files · ~34,500 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 19 file(s) not represented in the graph (top: .xml 8, .log 5, .properties 2)

## Summary
- 834 nodes · 2051 edges · 41 communities (18 shown, 23 thin omitted)
- Extraction: 89% EXTRACTED · 11% INFERRED · 0% AMBIGUOUS · INFERRED: 230 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `e3075da3`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- AnibusSpirit.kt
- ConversationEngine
- Core.kt
- .node
- AGENTS.md
- AnibusAccessibilityService
- PhoneTask
- CommandParserTest
- .verdict
- ConversationViewModelTest.kt
- SecretKeystoreStore.kt
- ControlCoordinatorTest
- CredentialStore
- ProviderException
- Text
- AnibusTheme.kt
- FakeHttpServer
- ProviderErrorCode
- ConversationViewModel
- Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture
- ConversationViewModel.kt
- ToolExecutionStatus
- MainActivity.kt
- messageSegments
- Composable
- MicrophoneUiState
- ToolCardStatus
- MessageRole

## God Nodes (most connected - your core abstractions)
1. `TaskExecutorTest` - 41 edges
2. `ConversationViewModel` - 33 edges
3. `AnibusAccessibilityService` - 26 edges
4. `PhoneTask` - 25 edges
5. `ControlCoordinator` - 24 edges
6. `FakeProvider` - 23 edges
7. `TaskExecutor` - 22 edges
8. `UiNode` - 22 edges
9. `ProviderRegistry` - 21 edges
10. `CommandParserTest` - 21 edges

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

## Communities (41 total, 23 thin omitted)

### Community 2 - "ConversationEngine"
Cohesion: 0.17
Nodes (7): ConversationEngine, Message, MessageRole, AGENT, SYSTEM, USER, ConversationEngineTest

### Community 3 - "Core.kt"
Cohesion: 0.07
Nodes (53): P0GuardedToolExecutionGateway, AssistantMessage, ConversationRuntime, Key, ModelCatalog, ModelUpdate, ProviderRegistry, RuntimeEvent (+45 more)

### Community 6 - ".node"
Cohesion: 0.08
Nodes (8): Allowed, Blocked, SensitiveScreenGuard, Verdict, TestTrees, NodeFinderTest, SensitiveScreenGuardTest, TaskExecutorTest

### Community 19 - "PhoneTask"
Cohesion: 0.06
Nodes (24): B3. The tool-call bridge: LLM → phone control (the key integration), Back, FindAndTap, Home, OpenApp, PhoneTask, Scroll, ScrollDirection (+16 more)

### Community 21 - ".verdict"
Cohesion: 0.18
Nodes (7): PART C — Existing vs. Missing Implementation Table, ActionPolicy, PolicyVerdict, FORBIDDEN, GRANTED, NEEDS_APPROVAL, ActionPolicyTest

### Community 22 - "ConversationViewModelTest.kt"
Cohesion: 0.07
Nodes (34): ArrayValue, BooleanValue, FinishReason, CANCELLED, CONTENT_FILTER, ERROR, LENGTH, STOP (+26 more)

### Community 23 - "SecretKeystoreStore.kt"
Cohesion: 0.09
Nodes (3): SecretKeystoreStore, Utf8SecretCodec, Utf8SecretCodecTest

### Community 26 - "ProviderException"
Cohesion: 0.08
Nodes (17): PART F — Staged Implementation Roadmap, Api, Auth, BadResponse, InvalidRequest, Network, NotConfigured, ProviderException (+9 more)

### Community 27 - "Text"
Cohesion: 0.34
Nodes (12): AnibusApp(), AnibusScreen(), CodeBlock(), ConversationArea(), ConversationHeader(), EmptyConversation(), InputBar(), MessageBody() (+4 more)

### Community 30 - "ProviderErrorCode"
Cohesion: 0.17
Nodes (12): ProviderErrorCode, AUTHENTICATION, BAD_RESPONSE, INVALID_REQUEST, NETWORK, NOT_CONFIGURED, RATE_LIMITED, SERVER (+4 more)

### Community 31 - "ConversationViewModel"
Cohesion: 0.26
Nodes (3): ConversationViewModel, TurnContext, inlineCodeAnnotatedString()

### Community 32 - "Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture"
Cohesion: 0.06
Nodes (34): A1. What Needle 3 is (verified from primary sources), A2. C API surface (single header `needle.h`), A3. Android platform support (verified from HF repo tree), A4. Whistle (speech-to-text via the same engine, verified), A5. Risks / open questions for the POC (must be answered before committing), Add later (phase-gated), Add now (required for Stage R1–R2), Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture (+26 more)

### Community 34 - "ToolExecutionStatus"
Cohesion: 0.25
Nodes (8): ToolExecutionStatus, CANCELLED, DENIED, FAILED, INVALID_ARGUMENTS, REQUIRES_APPROVAL, SUCCEEDED, UNKNOWN_TOOL

### Community 36 - "messageSegments"
Cohesion: 0.30
Nodes (4): Code, MessageSegment, messageSegments(), MessageFormattingTest

### Community 37 - "Composable"
Cohesion: 0.42
Nodes (8): ApprovalCard(), ConversationErrorCard(), MicrophoneButton(), MicrophoneGlyph(), ProcessingIndicator(), StateEyebrow(), StateSurface(), ToolExecutionCard()

### Community 38 - "MicrophoneUiState"
Cohesion: 0.40
Nodes (5): MicrophoneUiState, LISTENING, PROCESSING, READY, UNAVAILABLE

### Community 39 - "ToolCardStatus"
Cohesion: 0.40
Nodes (5): ToolCardStatus, AWAITING_APPROVAL, COMPLETED, FAILED, RUNNING

### Community 40 - "MessageRole"
Cohesion: 0.40
Nodes (5): MessageRole, ASSISTANT, SYSTEM, TOOL, USER

## Knowledge Gaps
- **69 isolated node(s):** `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`, `TypeText`, `UP` (+64 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 258 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **23 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ConversationViewModel` connect `ConversationViewModel` to `Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture`, `ConversationViewModel.kt`, `ConversationEngine`, `Core.kt`, `AnibusApp.kt`, `AnibusAccessibilityService`, `PhoneTask`, `ConversationViewModelTest.kt`, `Text`?**
  _High betweenness centrality (0.173) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `ConversationViewModel` (e.g. with ``conversation/` (orchestration — R2)` and `ConversationRuntime`) actually correct?**
  _`ConversationViewModel` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED` to the rest of the system?**
  _69 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AnibusApp.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.06451612903225806 - nodes in this community are weakly interconnected._
- **Why does `ControlCoordinator` connect `PhoneTask` to `AnibusSpirit.kt`, `ConversationViewModel.kt`, `.verdict`, `ControlCoordinatorTest`, `ProviderException`, `ConversationViewModel`?**
  _High betweenness centrality (0.158) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `PhoneTask` (e.g. with `B3. The tool-call bridge: LLM → phone control (the key integration)` and `G1. Automated tests (no live network)`) actually correct?**
  _`PhoneTask` has 2 INFERRED edges - model-reasoned connections that need verification._
- **Should `AnibusSpirit.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.09956709956709957 - nodes in this community are weakly interconnected._