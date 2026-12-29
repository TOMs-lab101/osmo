# Graph Report - OSMO  (2026-12-30)

## Corpus Check
- 84 files · ~72,111 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 19 file(s) not represented in the graph (top: .xml 8, .log 5, .properties 2)

## Summary
- 1495 nodes · 4217 edges · 80 communities (44 shown, 36 thin omitted)
- Extraction: 86% EXTRACTED · 14% INFERRED · 0% AMBIGUOUS · INFERRED: 577 edges (avg confidence: 0.89)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `22ef5106`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- AnibusSpirit.kt
- OpenAiProvider
- .parse
- .node
- AGENTS.md
- FakeSharedPreferences
- PART C — Existing vs. Missing Implementation Table
- ToolDefinition
- OpenAiProviderTest
- ProviderException
- SecretKeystoreStore.kt
- ProviderRequest
- CommandParserTest
- PhoneTask
- TaskExecutor
- Color
- AnthropicProviderTest
- LlmProvider
- ConversationViewModel.kt
- ConversationEngine
- ConversationViewModelTest.kt
- ConversationViewModel
- messageSegments
- GeminiProvider
- SettingsViewModel
- Text
- ConversationViewModelTest
- ProviderRuntime
- OsmoAccessibilityService
- HttpTransport
- Anibus Codebase Audit Report
- OSMO — Post-Migration Verification Report
- OSMO — Rebranding Report (Anibus → OSMO)
- Long-term objectives
- JsonValue
- ScreenSession
- GeminiProviderTest
- .verdict
- ProviderErrorCode
- MainActivity.kt
- SensitiveScreenGuard
- Composable
- Unreleased — Rebranding: Anibus → OSMO
- OSMO
- OSMO — Android Integration
- OSMO — Technology Stack
- FinishReason
- ToolExecutionStatus
- OSMO — Development
- .parseSingle
- OSMO Architecture
- .of
- CountingInputStream
- CountingInputStream
- CountingInputStream
- ApiProtocol
- SettingsUiState
- 1. Repository copy
- MicrophoneUiState
- ToolCardStatus
- SettingsScreen

## God Nodes (most connected - your core abstractions)
1. `JsonValue` - 56 edges
2. `ConversationViewModel` - 43 edges
3. `ProviderRuntime` - 43 edges
4. `TaskExecutorTest` - 43 edges
5. `AnthropicProviderTest` - 43 edges
6. `OpenAiProviderTest` - 43 edges
7. `ProviderRequest` - 40 edges
8. `SettingsViewModel` - 40 edges
9. `AnthropicProvider` - 39 edges
10. `PhoneTask` - 38 edges

## Surprising Connections (you probably didn't know these)
- `1. Executive summary` --references--> `ScreenSession`  [INFERRED]
  ANIBUS_CODEBASE_AUDIT.md → android/app/src/main/kotlin/ai/osmo/control/ScreenSession.kt
- `5. Android integration (manifest, service, resources)` --references--> `ScreenSession`  [INFERRED]
  ANIBUS_CODEBASE_AUDIT.md → android/app/src/main/kotlin/ai/osmo/control/ScreenSession.kt
- `Build` --references--> `ScreenSession`  [INFERRED]
  docs/DEVELOPMENT.md → android/app/src/main/kotlin/ai/osmo/control/ScreenSession.kt
- `Compiler warnings (pre-existing, not regressions)` --references--> `ScreenSession`  [INFERRED]
  docs/OSMO_VERIFICATION_REPORT.md → android/app/src/main/kotlin/ai/osmo/control/ScreenSession.kt
- `3. System settings integration` --references--> `TaskExecutor`  [INFERRED]
  docs/ANDROID_INTEGRATION.md → android/app/src/main/kotlin/ai/osmo/control/TaskExecutor.kt

## Import Cycles
- None detected.

## Communities (80 total, 36 thin omitted)

### Community 1 - "AnibusSpirit.kt"
Cohesion: 0.09
Nodes (3): OsmoSpirit(), 4. Branding changes, Phase 2 — Reliable AI chat 🔲 PLANNED

### Community 2 - "OpenAiProvider"
Cohesion: 0.16
Nodes (4): HttpRequest, HttpResponse, OpenAiProvider, ToolAssembly

### Community 3 - ".parse"
Cohesion: 0.07
Nodes (4): Reader, WireJson, WireJsonException, WireJsonTest

### Community 6 - ".node"
Cohesion: 0.05
Nodes (11): NodeFinder, IntBounds, UiNode, ControlCoordinatorTest, FakeScreenSession, TestTrees, NodeFinderTest, SensitiveScreenGuardTest (+3 more)

### Community 18 - "FakeSharedPreferences"
Cohesion: 0.07
Nodes (5): CredentialStore, InMemoryCredentialStore, FakeEditor, FakeSharedPreferences, SettingsViewModelTest

### Community 19 - "PART C — Existing vs. Missing Implementation Table"
Cohesion: 0.12
Nodes (15): B3. The tool-call bridge: LLM → phone control (the key integration), PART C — Existing vs. Missing Implementation Table, ActionPolicy, PolicyVerdict, FORBIDDEN, GRANTED, NEEDS_APPROVAL, CommandParser (+7 more)

### Community 20 - "ToolDefinition"
Cohesion: 0.08
Nodes (21): ControlToolGateway, P0GuardedToolExecutionGateway, PhoneToolCatalog, JsonSchema, JsonType, ARRAY, BOOLEAN, INTEGER (+13 more)

### Community 22 - "ProviderException"
Cohesion: 0.12
Nodes (13): Api, Auth, BadResponse, InvalidRequest, Network, NotConfigured, ProviderException, RateLimited (+5 more)

### Community 23 - "SecretKeystoreStore.kt"
Cohesion: 0.07
Nodes (6): OsmoApplication, SecretKeystoreStore, Utf8SecretCodec, Utf8SecretCodecTest, 13. Security observations, Secrets

### Community 24 - "ProviderRequest"
Cohesion: 0.17
Nodes (4): AnthropicProvider, ToolAssembly, ProviderResponse, ProviderRequest

### Community 26 - "PhoneTask"
Cohesion: 0.15
Nodes (12): Back, FindAndTap, Home, OpenApp, OpenSettings, OpenUrl, PhoneTask, TypeText (+4 more)

### Community 27 - "TaskExecutor"
Cohesion: 0.28
Nodes (6): Failed, NoVisibleChange, Outcome, Success, TaskExecutor, 7. Device task execution (`TaskExecutor` + `OsmoAccessibilityService`)

### Community 29 - "AnthropicProviderTest"
Cohesion: 0.11
Nodes (8): TokenUsage, AnthropicProviderTest, FakeHttpServer, RecordedRequest, Feature table, OSMO — Feature Inventory, Status definitions, Totals

### Community 30 - "LlmProvider"
Cohesion: 0.14
Nodes (14): RequestId, Completed, ContentDelta, LlmProvider, ProviderStreamEvent, RequestIdGenerator, Started, ToolCallDelta (+6 more)

### Community 32 - "ConversationEngine"
Cohesion: 0.05
Nodes (37): A1. What Needle 3 is (verified from primary sources), A2. C API surface (single header `needle.h`), A3. Android platform support (verified from HF repo tree), A4. Whistle (speech-to-text via the same engine, verified), A5. Risks / open questions for the POC (must be answered before committing), Add later (phase-gated), Add now (required for Stage R1–R2), Anibus AI — Research Report: Cactus (Needle 3) & Complete AI Architecture (+29 more)

### Community 33 - "ConversationViewModelTest.kt"
Cohesion: 0.17
Nodes (18): Key, TurnStarted, AccountId, ConversationId, ConversationMessage, MessageId, MessageRole, ASSISTANT (+10 more)

### Community 35 - "ConversationViewModel"
Cohesion: 0.08
Nodes (35): AssistantMessage, ConversationRuntime, ModelCatalog, ModelUpdate, ProviderRegistry, RuntimeEvent, Terminal, ToolFinished (+27 more)

### Community 36 - "messageSegments"
Cohesion: 0.31
Nodes (3): inlineCodeAnnotatedString(), messageSegments(), MessageFormattingTest

### Community 39 - "Text"
Cohesion: 0.29
Nodes (16): Code, MessageSegment, Text, CodeBlock(), ConversationArea(), ConversationHeader(), EmptyConversation(), InputBar() (+8 more)

### Community 40 - "ConversationViewModelTest"
Cohesion: 0.42
Nodes (3): ProviderCapabilities, ConversationViewModelTest, FakeProvider

### Community 43 - "HttpTransport"
Cohesion: 0.12
Nodes (15): G1. Automated tests (no live network), G2. Cactus POC decision gates (R3-POC exit criteria — thresholds are *proposed*, to be ratified), G3. Device benchmark matrix (voice/camera + Needle), G4. Regression protection, PART G — Testing & Device Benchmark Plan, HttpTransport, 9. Dependencies, OSMO — Roadmap (+7 more)

### Community 44 - "Anibus Codebase Audit Report"
Cohesion: 0.13
Nodes (14): 10. Build and test results (from logs in `android/`), 11. Known bugs and limitations, 12. Missing features (beyond stubs/limitations), 14. Performance observations, 15. Recommendations (prioritized), 1. Executive summary, 2. Method and verification notes, 3. Project structure (+6 more)

### Community 45 - "OSMO — Post-Migration Verification Report"
Cohesion: 0.12
Nodes (15): 2. Build status, 3. Test results, 4. Migration regression check, 5. `applicationId` change impact (`ai.anibus` → `ai.osmo`), 7. Remaining risks (pre-existing, not regressions), 8. Files modified during this verification, 9. Conclusion, Actual counts (parsed from 17 TEST-*.xml result files) (+7 more)

### Community 46 - "OSMO — Rebranding Report (Anibus → OSMO)"
Cohesion: 0.13
Nodes (14): 10. Items requiring manual intervention, 11. Phase boundary, 1. Summary, 2.1 Package migration (directory moves), 2.2 Files renamed (old brand in file name), 2.3 Files edited (content), 2.4 Files created (new), 2.5 Files created earlier in Phase 1 (retained) (+6 more)

### Community 47 - "Long-term objectives"
Cohesion: 0.14
Nodes (13): A. Unified AI interface, B. AI orchestration, C. Agentic capabilities, Core philosophy, Core vision, D. Smartphone integration, E. Multimodal intelligence, F. Local AI (+5 more)

### Community 48 - "JsonValue"
Cohesion: 0.21
Nodes (12): ArrayValue, BooleanValue, Json, JsonValue, MessageContent, NullValue, NumberValue, ObjectValue (+4 more)

### Community 53 - "ProviderErrorCode"
Cohesion: 0.17
Nodes (12): ProviderErrorCode, AUTHENTICATION, BAD_RESPONSE, INVALID_REQUEST, NETWORK, NOT_CONFIGURED, RATE_LIMITED, SERVER (+4 more)

### Community 57 - "SensitiveScreenGuard"
Cohesion: 0.24
Nodes (5): Allowed, Blocked, SensitiveScreenGuard, Verdict, Debugging

### Community 58 - "Composable"
Cohesion: 0.49
Nodes (8): ApprovalCard(), ConversationErrorCard(), MicrophoneButton(), MicrophoneGlyph(), ProcessingIndicator(), StateEyebrow(), StateSurface(), ToolExecutionCard()

### Community 59 - "Unreleased — Rebranding: Anibus → OSMO"
Cohesion: 0.20
Nodes (9): Build & test results (this phase), Documentation added, Functionality, Identity, Known issues carried forward, OSMO — Changelog, Package migration (file moves), Retained as historical reference (not modified) (+1 more)

### Community 60 - "OSMO"
Cohesion: 0.20
Nodes (9): Installation and development, Main capabilities (current implementation), OSMO, Project structure, Roadmap, Technology stack, What is NOT implemented yet, What OSMO is (+1 more)

### Community 61 - "OSMO — Android Integration"
Cohesion: 0.22
Nodes (8): 1. Manifest overview (`android/app/src/main/AndroidManifest.xml`), 2. Accessibility service (`control/OsmoAccessibilityService.kt`), 3. System settings integration, 4. Intents used, 5. Foreground services / notifications, 6. System restrictions & assumptions, 7. Accuracy statement, OSMO — Android Integration

### Community 62 - "OSMO — Technology Stack"
Cohesion: 0.22
Nodes (8): Build tooling, Gradle configuration, Local build environment (this machine), OSMO — Technology Stack, Runtime dependencies (app module), Security-relevant tech, Test dependencies, What is NOT in the stack

### Community 63 - "FinishReason"
Cohesion: 0.25
Nodes (8): FinishReason, CANCELLED, CONTENT_FILTER, ERROR, LENGTH, STOP, TOOL_CALLS, UNKNOWN

### Community 65 - "ToolExecutionStatus"
Cohesion: 0.25
Nodes (8): ToolExecutionStatus, CANCELLED, DENIED, FAILED, INVALID_ARGUMENTS, REQUIRES_APPROVAL, SUCCEEDED, UNKNOWN_TOOL

### Community 67 - "OSMO — Development"
Cohesion: 0.25
Nodes (7): Build, Code style & constraints (this phase), Environment notes (this machine), OSMO — Development, Prerequisites, Project layout, Tests

### Community 68 - ".parseSingle"
Cohesion: 0.29
Nodes (5): normalizeSearchQuery(), Scroll, ScrollDirection, DOWN, UP

### Community 69 - "OSMO Architecture"
Cohesion: 0.29
Nodes (6): 10. Accuracy statement, 1. High-level architecture, 6. Typed approval (`ControlCoordinator`), 8. Data flow, 9. Android integration, OSMO Architecture

### Community 74 - "ApiProtocol"
Cohesion: 0.40
Nodes (4): ApiProtocol, ANTHROPIC_NATIVE, GEMINI_NATIVE, OPENAI_COMPATIBLE

### Community 75 - "SettingsUiState"
Cohesion: 0.33
Nodes (6): ConnectionStatus, Failed, Idle, Ok, SettingsUiState, Testing

### Community 76 - "1. Repository copy"
Cohesion: 0.33
Nodes (6): 1. Repository copy, Destination, Exclusions (regeneratable build caches, not copied), Original repository, Source, What was copied (all preserved)

### Community 77 - "MicrophoneUiState"
Cohesion: 0.40
Nodes (5): MicrophoneUiState, LISTENING, PROCESSING, READY, UNAVAILABLE

### Community 78 - "ToolCardStatus"
Cohesion: 0.40
Nodes (5): ToolCardStatus, AWAITING_APPROVAL, COMPLETED, FAILED, RUNNING

### Community 79 - "SettingsScreen"
Cohesion: 1.00
Nodes (3): ProviderCard(), SectionLabel(), SettingsScreen()

## Knowledge Gaps
- **75 isolated node(s):** `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`, `WebSearch`, `TypeText` (+70 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 409 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **36 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ProviderRuntime` connect `ProviderRuntime` to `ProviderRuntime.kt`, `ConversationViewModel`, `ConversationStates.kt`, `SettingsViewModelTest.kt`, `SettingsViewModel`, `ApiProtocol`, `SettingsUiState`, `SettingsScreen`, `FakeSharedPreferences`, `MainActivity.kt`, `SecretKeystoreStore.kt`, `AnthropicProviderTest`, `LlmProvider`, `ConversationViewModel.kt`?**
  _High betweenness centrality (0.098) - this node is a cross-community bridge._
- **Are the 2 inferred relationships involving `JsonValue` (e.g. with `1. Model abstraction` and `Provider abstraction (`LlmProvider`)`) actually correct?**
  _`JsonValue` has 2 INFERRED edges - model-reasoned connections that need verification._
- **What connects `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED` to the rest of the system?**
  _75 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AnibusApp.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.07407407407407407 - nodes in this community are weakly interconnected._
- **Why does `ConversationViewModel` connect `ConversationViewModel` to `ConversationEngine`, `ConversationViewModelTest.kt`, `AnibusApp.kt`, `Text`, `ConversationViewModelTest`, `ProviderRuntime`, `OsmoAccessibilityService`, `PART C — Existing vs. Missing Implementation Table`, `ToolDefinition`, `MainActivity.kt`, `PhoneTask`, `ConversationViewModel.kt`?**
  _High betweenness centrality (0.090) - this node is a cross-community bridge._
- **Are the 7 inferred relationships involving `ConversationViewModel` (e.g. with ``conversation/` (orchestration — R2)` and `ConversationRuntime`) actually correct?**
  _`ConversationViewModel` has 7 INFERRED edges - model-reasoned connections that need verification._
- **Should `AnibusSpirit.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.09057971014492754 - nodes in this community are weakly interconnected._