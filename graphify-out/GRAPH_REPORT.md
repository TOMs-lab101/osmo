# Graph Report - Anibus AI  (2026-10-30)

## Corpus Check
- 47 files · ~28,152 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 19 file(s) not represented in the graph (top: .xml 8, .log 5, .properties 2)

## Summary
- 699 nodes · 1541 edges · 42 communities (19 shown, 23 thin omitted)
- Extraction: 89% EXTRACTED · 11% INFERRED · 0% AMBIGUOUS · INFERRED: 172 edges (avg confidence: 0.87)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `052f07d4`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- AnibusSpirit.kt
- ConversationViewModel
- Core.kt
- UiNode
- ProviderException
- .node
- AGENTS.md
- AnibusAccessibilityService
- PhoneTask
- CommandParserTest
- .verdict
- JsonValue
- SecretKeystoreStore.kt
- ControlCoordinatorTest
- CredentialStore
- HttpTransportTest
- AnibusApp
- AnibusTheme.kt
- FakeHttpServer
- ProviderErrorCode
- HttpTransport.kt
- Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture
- FinishReason
- ToolExecutionStatus
- MainActivity.kt
- PART A — Cactus Compatibility Report
- PART B — Proposed Complete AI Architecture (provider-independent)
- TurnTerminalStatus
- PART D — Recommended Dependency List
- MessageRole
- HttpUrlTransport

## God Nodes (most connected - your core abstractions)
1. `TaskExecutorTest` - 31 edges
2. `AnibusAccessibilityService` - 27 edges
3. `PhoneTask` - 25 edges
4. `ControlCoordinator` - 24 edges
5. `TaskExecutor` - 22 edges
6. `UiNode` - 22 edges
7. `FakeProvider` - 22 edges
8. `CommandParserTest` - 21 edges
9. `AiRuntimeTest` - 20 edges
10. `ProviderRegistry` - 18 edges

## Surprising Connections (you probably didn't know these)
- `B4. Hybrid routing policy (on-device first, cloud escalate)` --references--> `LlmProvider`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/provider/LlmProvider.kt
- `B7. Memory / persistence` --references--> `SecretKeystoreStore`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/provider/SecretKeystoreStore.kt
- `PART C — Existing vs. Missing Implementation Table` --references--> `ActionPolicy`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/ActionPolicy.kt
- `PART C — Existing vs. Missing Implementation Table` --references--> `AnibusAccessibilityService`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/AnibusAccessibilityService.kt
- `B3. The tool-call bridge: LLM → phone control (the key integration)` --references--> `CommandParser`  [INFERRED]
  AI Architecture Deliverable - Cactus & Complete AI Runtime.md → android/app/src/main/kotlin/ai/anibus/control/CommandParser.kt

## Import Cycles
- None detected.

## Communities (42 total, 23 thin omitted)

### Community 2 - "ConversationViewModel"
Cohesion: 0.08
Nodes (18): `camera/` (R6) — `camera/FrameSource.kt`, `camera/FrameToMessage.kt`, `conversation/` (orchestration — R2), Existing files that will eventually need (small, additive) touches, `memory/` (R2/R3) — `memory/ConversationStore.kt` (file-based), `memory/ContextWindow.kt`, `needle/` (on-device — R3, after POC passes), PART E — File Ownership Plan, `provider/` (cloud adapters — R1), Tests mirror everything: `provider/*Test.kt`, `needle/*Test.kt` (device), `voice/*Test.kt`, `conversation/*Test.kt`. (+10 more)

### Community 3 - "Core.kt"
Cohesion: 0.08
Nodes (50): B2. Provider contract — already exists, extend minimally, PART C — Existing vs. Missing Implementation Table, AssistantMessage, ConversationRuntime, Key, ModelCatalog, ModelUpdate, ProviderRegistry (+42 more)

### Community 4 - "UiNode"
Cohesion: 0.07
Nodes (9): NodeFinder, ScreenSession, Allowed, Blocked, SensitiveScreenGuard, Verdict, IntBounds, UiNode (+1 more)

### Community 5 - "ProviderException"
Cohesion: 0.17
Nodes (11): Api, Auth, BadResponse, InvalidRequest, Network, NotConfigured, ProviderException, RateLimited (+3 more)

### Community 6 - ".node"
Cohesion: 0.13
Nodes (3): TestTrees, NodeFinderTest, TaskExecutorTest

### Community 19 - "PhoneTask"
Cohesion: 0.10
Nodes (20): B3. The tool-call bridge: LLM → phone control (the key integration), Back, FindAndTap, Home, OpenApp, PhoneTask, Scroll, ScrollDirection (+12 more)

### Community 21 - ".verdict"
Cohesion: 0.18
Nodes (6): ActionPolicy, PolicyVerdict, FORBIDDEN, GRANTED, NEEDS_APPROVAL, ActionPolicyTest

### Community 22 - "JsonValue"
Cohesion: 0.09
Nodes (23): ArrayValue, BooleanValue, Json, JsonValue, NullValue, NumberValue, ObjectValue, StringValue (+15 more)

### Community 23 - "SecretKeystoreStore.kt"
Cohesion: 0.09
Nodes (3): SecretKeystoreStore, Utf8SecretCodec, Utf8SecretCodecTest

### Community 27 - "AnibusApp"
Cohesion: 0.38
Nodes (7): Text, AnibusApp(), AnibusScreen(), ConversationArea(), InputBar(), MessageBubble(), PresenceHeader()

### Community 30 - "ProviderErrorCode"
Cohesion: 0.17
Nodes (12): ProviderErrorCode, AUTHENTICATION, BAD_RESPONSE, INVALID_REQUEST, NETWORK, NOT_CONFIGURED, RATE_LIMITED, SERVER (+4 more)

### Community 32 - "Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture"
Cohesion: 0.22
Nodes (9): Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture, G1. Automated tests (no live network), G2. Cactus POC decision gates (R3-POC exit criteria — thresholds are *proposed*, to be ratified), G3. Device benchmark matrix (voice/camera + Needle), G4. Regression protection, PART F — Staged Implementation Roadmap, PART G — Testing & Device Benchmark Plan, Summary of What This Report Recommends (+1 more)

### Community 33 - "FinishReason"
Cohesion: 0.25
Nodes (8): FinishReason, CANCELLED, CONTENT_FILTER, ERROR, LENGTH, STOP, TOOL_CALLS, UNKNOWN

### Community 34 - "ToolExecutionStatus"
Cohesion: 0.25
Nodes (8): ToolExecutionStatus, CANCELLED, DENIED, FAILED, INVALID_ARGUMENTS, REQUIRES_APPROVAL, SUCCEEDED, UNKNOWN_TOOL

### Community 36 - "PART A — Cactus Compatibility Report"
Cohesion: 0.33
Nodes (6): A1. What Needle 3 is (verified from primary sources), A2. C API surface (single header `needle.h`), A3. Android platform support (verified from HF repo tree), A4. Whistle (speech-to-text via the same engine, verified), A5. Risks / open questions for the POC (must be answered before committing), PART A — Cactus Compatibility Report

### Community 37 - "PART B — Proposed Complete AI Architecture (provider-independent)"
Cohesion: 0.33
Nodes (6): B1. Layered runtime, B4. Hybrid routing policy (on-device first, cloud escalate), B5. Voice pipeline (distinguishing real-time streaming from request-response), B6. Camera pipeline, B7. Memory / persistence, PART B — Proposed Complete AI Architecture (provider-independent)

### Community 38 - "TurnTerminalStatus"
Cohesion: 0.33
Nodes (6): TurnTerminalStatus, AWAITING_APPROVAL, CANCELLED, COMPLETED, FAILED, LIMIT_REACHED

### Community 39 - "PART D — Recommended Dependency List"
Cohesion: 0.40
Nodes (5): Add later (phase-gated), Add now (required for Stage R1–R2), Build-time only (Needle integration), Deliberately avoid (for now), PART D — Recommended Dependency List

### Community 40 - "MessageRole"
Cohesion: 0.40
Nodes (5): MessageRole, ASSISTANT, SYSTEM, TOOL, USER

## Knowledge Gaps
- **60 isolated node(s):** `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`, `TypeText`, `UP` (+55 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 243 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **23 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `PART C — Existing vs. Missing Implementation Table` connect `Core.kt` to `Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture`, `UiNode`, `ProviderException`, `AnibusAccessibilityService`, `PhoneTask`, `CommandParserTest`, `.verdict`?**
  _High betweenness centrality (0.318) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `PhoneTask` (e.g. with `B3. The tool-call bridge: LLM → phone control (the key integration)` and `G1. Automated tests (no live network)`) actually correct?**
  _`PhoneTask` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED` to the rest of the system?**
  _60 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AnibusApp.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.05405405405405406 - nodes in this community are weakly interconnected._
- **Why does `ControlCoordinator` connect `PhoneTask` to `Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture`, `AnibusSpirit.kt`, `ConversationViewModel`, `Core.kt`, `UiNode`, `ControlCoordinatorTest`?**
  _High betweenness centrality (0.179) - this node is a cross-community bridge._
- **Are the 4 inferred relationships involving `ControlCoordinator` (e.g. with `B3. The tool-call bridge: LLM → phone control (the key integration)` and `PART C — Existing vs. Missing Implementation Table`) actually correct?**
  _`ControlCoordinator` has 4 INFERRED edges - model-reasoned connections that need verification._
- **Should `AnibusSpirit.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.09956709956709957 - nodes in this community are weakly interconnected._