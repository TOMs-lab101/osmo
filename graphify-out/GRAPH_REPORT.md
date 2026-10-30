# Graph Report - Anibus AI  (2026-10-30)

## Corpus Check
- 33 files · ~11,312 words
- Verdict: corpus is large enough that graph structure adds value.
- Unclassified: 28 file(s) not represented in the graph (top: .xml 8, .bin 7, .properties 6)

## Summary
- 325 nodes · 657 edges · 23 communities (7 shown, 16 thin omitted)
- Extraction: 94% EXTRACTED · 6% INFERRED · 0% AMBIGUOUS · INFERRED: 41 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Community Hubs (Navigation)
- AnibusApp.kt
- AnibusSpirit.kt
- ConversationEngine
- ConversationViewModel
- UiNode
- MainActivity.kt
- .node
- AGENTS.md
- AnibusAccessibilityService
- PhoneTask
- CommandParserTest
- .verdict
- TaskExecutor

## God Nodes (most connected - your core abstractions)
1. `AnibusAccessibilityService` - 26 edges
2. `PhoneTask` - 24 edges
3. `CommandParserTest` - 21 edges
4. `ControlCoordinator` - 20 edges
5. `TaskExecutorTest` - 20 edges
6. `UiNode` - 16 edges
7. `ConversationViewModel` - 15 edges
8. `ScreenSession` - 14 edges
9. `TaskExecutor` - 13 edges
10. `FakeScreenSession` - 13 edges

## Surprising Connections (you probably didn't know these)
- `ConversationViewModel` --calls--> `ConversationEngine`  [INFERRED]
  android/app/src/main/kotlin/ai/anibus/conversation/ConversationViewModel.kt → android/app/src/main/kotlin/ai/anibus/conversation/ConversationEngine.kt
- `AnibusAccessibilityService` --implements--> `ScreenSession`  [EXTRACTED]
  android/app/src/main/kotlin/ai/anibus/control/AnibusAccessibilityService.kt → android/app/src/main/kotlin/ai/anibus/control/ScreenSession.kt
- `ConversationViewModel` --references--> `AnibusAccessibilityService`  [EXTRACTED]
  android/app/src/main/kotlin/ai/anibus/conversation/ConversationViewModel.kt → android/app/src/main/kotlin/ai/anibus/control/AnibusAccessibilityService.kt
- `ControlCoordinator` --references--> `ScreenSession`  [EXTRACTED]
  android/app/src/main/kotlin/ai/anibus/control/ControlCoordinator.kt → android/app/src/main/kotlin/ai/anibus/control/ScreenSession.kt
- `ConversationViewModel` --references--> `ControlCoordinator`  [EXTRACTED]
  android/app/src/main/kotlin/ai/anibus/conversation/ConversationViewModel.kt → android/app/src/main/kotlin/ai/anibus/control/ControlCoordinator.kt

## Import Cycles
- None detected.

## Communities (23 total, 16 thin omitted)

### Community 0 - "AnibusApp.kt"
Cohesion: 0.05
Nodes (7): AnibusApp(), AnibusScreen(), ConversationArea(), InputBar(), MessageBubble(), PresenceHeader(), AnibusTheme()

### Community 2 - "ConversationEngine"
Cohesion: 0.23
Nodes (7): ConversationEngine, Message, MessageRole, AGENT, SYSTEM, USER, ConversationEngineTest

### Community 4 - "UiNode"
Cohesion: 0.08
Nodes (5): NodeFinder, ScreenSession, IntBounds, UiNode, FakeScreenSession

### Community 6 - ".node"
Cohesion: 0.18
Nodes (3): TestTrees, NodeFinderTest, TaskExecutorTest

### Community 19 - "PhoneTask"
Cohesion: 0.15
Nodes (13): Back, FindAndTap, Home, OpenApp, PhoneTask, Scroll, ScrollDirection, DOWN (+5 more)

### Community 21 - ".verdict"
Cohesion: 0.12
Nodes (6): ActionPolicy, PolicyVerdict, FORBIDDEN, GRANTED, NEEDS_APPROVAL, ActionPolicyTest

### Community 22 - "TaskExecutor"
Cohesion: 0.40
Nodes (6): Failed, NoVisibleChange, Outcome, Success, TaskExecutor, TreeSignature

## Knowledge Gaps
- **9 isolated node(s):** `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED`, `TypeText`, `UP` (+4 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 114 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **16 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `ConversationViewModel` connect `ConversationViewModel` to `ConversationEngine`, `AnibusApp.kt`, `AnibusAccessibilityService`, `PhoneTask`?**
  _High betweenness centrality (0.257) - this node is a cross-community bridge._
- **What connects `FORBIDDEN`, `NEEDS_APPROVAL`, `GRANTED` to the rest of the system?**
  _9 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `AnibusApp.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.05128205128205128 - nodes in this community are weakly interconnected._
- **Why does `AnibusAccessibilityService` connect `AnibusAccessibilityService` to `ConversationViewModel`, `UiNode`?**
  _High betweenness centrality (0.206) - this node is a cross-community bridge._
- **Should `AnibusSpirit.kt` be split into smaller, more focused modules?**
  _Cohesion score 0.09956709956709957 - nodes in this community are weakly interconnected._
- **Why does `ControlCoordinator` connect `PhoneTask` to `AnibusSpirit.kt`, `ConversationViewModel`, `UiNode`?**
  _High betweenness centrality (0.193) - this node is a cross-community bridge._
- **Should `UiNode` be split into smaller, more focused modules?**
  _Cohesion score 0.08377896613190731 - nodes in this community are weakly interconnected._