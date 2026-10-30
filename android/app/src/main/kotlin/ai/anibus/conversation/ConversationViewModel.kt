package ai.anibus.conversation

import ai.anibus.control.AnibusAccessibilityService
import ai.anibus.control.CommandParser
import ai.anibus.control.ControlCoordinator
import ai.anibus.data.MessageRole
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel

/** Immutable snapshot of what the conversation screen should show. */
data class ConversationUiState(
    val draft: String = "",
    val messages: List<ai.anibus.data.Message> = emptyList(),
)

/**
 * Holds the conversation state for the first screen.
 *
 * Deliberately framework-light: the state wiring is plain state hoisting so
 * this ViewModel is trivially testable. Everything heavier (providers, audio,
 * memory) plugs into [ConversationEngine] later.
 *
 * Typed text is routed in three ways:
 *  1. It parses as a phone command AND the accessibility service is bound:
 *     the user's words are recorded, then the coordinator's AGENT messages
 *     are appended in order (real execution with typed approval gating).
 *  2. It parses as a phone command but the service is NOT bound: the user's
 *     words are recorded and an honest SYSTEM notice explains the missing
 *     capability. The phone is not touched.
 *  3. It does not parse: legacy path — honest no-AI-provider notice.
 */
class ConversationViewModel : ViewModel() {

    val engine = ConversationEngine()

    var uiState by mutableStateOf(ConversationUiState())
        private set

    /** Coordinator is cached; it is rebuilt whenever the service rebinds. */
    private var coordinator: ControlCoordinator? = null
    private var coordinatorFor: AnibusAccessibilityService? = null

    fun onDraftChange(text: String) {
        uiState = uiState.copy(draft = text)
    }

    fun sendMessage() {
        val raw = uiState.draft
        if (raw.isBlank()) return
        val text = raw.trim()

        val tasks = CommandParser.parse(text)
        if (tasks == null) {
            notPhoneCommand()
            return
        }

        val service = AnibusAccessibilityService.instance
        if (service == null) {
            // Nothing is executed: record the user's words, then the honest
            // notice as a SYSTEM message so the capability gap is visible.
            val added = buildList {
                engine.recordUser(raw)?.let { add(it) }
                engine.record(MessageRole.SYSTEM, accessibilityDisabledMessage())?.let { add(it) }
            }
            uiState = uiState.copy(draft = "", messages = uiState.messages + added)
            return
        }

        val activeCoordinator = ensureCoordinator(service)
        val turn = activeCoordinator.handleUserText(text)
        append(turn.agentMessages, userText = raw)
    }

    // ------------------------------------------------------------- helpers

    private fun notPhoneCommand() {
        val added = engine.submitUserMessage(uiState.draft)
        if (added.isEmpty()) return
        uiState = uiState.copy(draft = "", messages = uiState.messages + added)
    }

    /** Records the user text plus each coordinator agent message, then clears the draft. */
    private fun append(agentMessages: List<String>, userText: String) {
        val added = buildList {
            engine.recordUser(userText)?.let { add(it) }
            agentMessages.forEach { msg ->
                engine.record(MessageRole.AGENT, msg)?.let { add(it) }
            }
        }
        uiState = uiState.copy(draft = "", messages = uiState.messages + added)
    }

    private fun accessibilityDisabledMessage(): String =
        "I can read that as a phone command, but the Anibus Phone Control " +
            "accessibility service is not enabled — so I did not touch the phone. " +
            "Enable it in Settings > Accessibility > Downloaded apps to let me act."

    private fun ensureCoordinator(service: AnibusAccessibilityService): ControlCoordinator {
        val active = coordinator
        if (active != null && coordinatorFor === service) return active
        val created = ControlCoordinator(
            session = service,
            screenHeightProvider = { service.resources.displayMetrics.heightPixels },
        )
        coordinator = created
        coordinatorFor = service
        return created
    }
}
