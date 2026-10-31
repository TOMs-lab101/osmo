package ai.anibus.control

import ai.anibus.provider.ToolExecutionGateway

/**
 * Explicit boundary for model-requested protected actions. It lives with the
 * Android control system (not provider adapters), and implementations must
 * re-enter ControlCoordinator/ActionPolicy before any device side effect.
 *
 * Sealed to this package so provider adapter code cannot claim to be the P0
 * authority. Until a concrete control bridge exists, protected tools fail closed.
 */
sealed interface P0GuardedToolExecutionGateway : ToolExecutionGateway
