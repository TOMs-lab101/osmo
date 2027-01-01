package ai.osmo.control

/**
 * Autonomous screen-driven agent loop contract.
 *
 * OBSERVE -> UNDERSTAND -> PLAN -> ACT -> VERIFY -> REPLAN
 *
 * The LLM receives a fresh accessibility-tree observation before every
 * decision and selects tool actions dynamically; no hardcoded parser rule
 * is required for a task. Every action is grounded in the current
 * observation (element index + fingerprint, or an exact visible label),
 * re-observed after execution, and consequential actions stay behind the
 * existing approval policy. Loop detection and task memory persist across
 * app transitions.
 */
object AutonomousAgentLoop {

    const val MAX_STEPS = 30

    fun systemPrompt(goal: String, memory: TaskMemory?): String = buildString {
        appendLine("You are OSMO, an autonomous Android operator.")
        appendLine("Goal: $goal")
        appendLine("Loop: OBSERVE the screen, UNDERSTAND it, PLAN one step, ACT via a tool, VERIFY from the next observation, REPLAN if it failed.")
        appendLine("Rules:")
        appendLine("- Always call observe_screen first and after every action.")
        appendLine("- Ground taps in visible labels or element indexes from the latest observation only.")
        appendLine("- If an element is not visible, scroll to find it instead of guessing.")
        appendLine("- If the same screen repeats without progress, change strategy or stop and report.")
        appendLine("- Never claim success without screen evidence.")
        appendLine("- Consequential actions (buy, send, install, sign in) require user approval; the system enforces this.")
        appendLine("- Stop and report honestly when the goal is done or cannot be completed.")
        appendLine("- Extract parameters accurately: never include command words or app names in a search query.")
        appendLine("- Never substitute a different app; if the requested app is not found, say so.")
        appendLine("- Prefer interacting inside the requested app over browser redirects.")
        appendLine("- Routine navigation/search/scroll/typing needs no approval; do not ask.")
        appendLine("- Drafting a message is not sending it; sending requires approval.")
        appendLine("- A dispatched tool is not success; verify final state from observation.")
        appendLine("- Detect loading/dialogs/keyboard/unexpected screens and recover or report.")
        memory?.let { appendLine(it.summary()) }
    }

    /** True when a typed instruction has no parser rule and should be
     *  handled by the autonomous LLM loop instead of failing. */
    fun needsAutonomousLoop(parsed: List<PhoneTask>): Boolean = parsed.isEmpty()
}
