package ai.osmo.control

import ai.osmo.provider.JsonValue
import ai.osmo.provider.MessageContent
import ai.osmo.provider.ProviderError
import ai.osmo.provider.ProviderErrorCode
import ai.osmo.provider.ToolCallRequest
import ai.osmo.provider.ToolCallResult
import ai.osmo.provider.ToolExecutionStatus
import ai.osmo.provider.ToolDefinition

/**
 * The concrete P0 phone-control tool execution bridge. It lives inside the
 * sealed `ai.osmo.control` boundary so provider adapter code cannot claim to
 * be the P0 authority, and it re-enters the real approval machinery
 * ([ControlCoordinator] + [ActionPolicy]) before any device side effect.
 *
 * Model-requested phone actions flow here:
 *  - destructive / privacy-sensitive tasks ([ActionPolicy.PolicyVerdict.FORBIDDEN])
 *    are refused, never executed;
 *  - tasks that need approval ([ActionPolicy.PolicyVerdict.NEEDS_APPROVAL]) park
 *    the step in the coordinator's pending-approval state (bound to the captured
 *    foreground + screen fingerprint, with TTL) and return
 *    [ToolExecutionStatus.REQUIRES_APPROVAL] so the runtime ends the turn in the
 *    honest awaiting-approval state;
 *  - immediately permitted tasks ([ActionPolicy.PolicyVerdict.GRANTED]) run
 *    through the coordinator and return the real outcome.
 *
 * Typed chat replies ("approve" / "approve all" / "deny") remain the ONLY thing
 * that can consume a parked approval — chat text is never treated as consent,
 * and only the coordinator's explicit approval keywords unlock a run.
 */
class ControlToolGateway(
    private val coordinatorFactory: () -> ControlCoordinator,
) : P0GuardedToolExecutionGateway {

    override suspend fun execute(call: ToolCallRequest, definition: ToolDefinition): ToolCallResult {
        val task = taskFromCall(call) ?: return ToolCallResult(
            callId = call.id,
            status = ToolExecutionStatus.INVALID_ARGUMENTS,
            content = listOf(MessageContent.Text(
                "I could not map the tool call \"${call.name}\" to a phone action, so I did not run anything.",
            )),
            error = ProviderError(
                ProviderErrorCode.TOOL_PROTOCOL,
                "The tool call could not be mapped to a phone task.",
            ),
        )
        val verdict = ActionPolicy.verdict(task)
        return when (verdict) {
            ActionPolicy.PolicyVerdict.FORBIDDEN -> ToolCallResult(
                callId = call.id,
                status = ToolExecutionStatus.FAILED,
                content = listOf(MessageContent.Text(refusalMessage(task))),
                error = ProviderError(
                    ProviderErrorCode.UNSUPPORTED,
                    refusalMessage(task),
                ),
            )
            ActionPolicy.PolicyVerdict.NEEDS_APPROVAL -> {
                val turn = coordinatorFactory().executeTask(task)
                ToolCallResult(
                    callId = call.id,
                    status = ToolExecutionStatus.REQUIRES_APPROVAL,
                    content = turn.agentMessages.map { MessageContent.Text(it) },
                )
            }
            ActionPolicy.PolicyVerdict.GRANTED -> {
                val turn = coordinatorFactory().executeTask(task)
                // A dispatched tool is not a succeeded task: failure and
                // no-visible-change outcomes report FAILED to the model.
                val failed = turn.agentMessages.any { message ->
                    val m = message.lowercase()
                    m.contains("could not") || m.contains("cannot see") ||
                        m.contains("internal error") || m.contains("refuse")
                }
                ToolCallResult(
                    callId = call.id,
                    status = if (failed) ToolExecutionStatus.FAILED else ToolExecutionStatus.SUCCEEDED,
                    content = turn.agentMessages.map { MessageContent.Text(it) },
                )
            }
        }
    }

    // ------------------------------------------------------------ task mapping

    /** Maps a registered tool call back onto the real phone-task capability. */
    private fun taskFromCall(call: ToolCallRequest): PhoneTask? = when (call.name) {
        "open_app" -> call.arguments.fields["app_name"]?.stringValue()?.let { PhoneTask.OpenApp(it) }
        "open_settings" -> call.arguments.fields["page"]?.stringValue()?.let { PhoneTask.OpenSettings(it) }
        "open_url" -> call.arguments.fields["url"]?.stringValue()?.let { PhoneTask.OpenUrl(it) }
        "web_search" -> call.arguments.fields["query"]?.stringValue()?.let { PhoneTask.WebSearch(normalizeSearchQuery(it)) }
        "find_and_tap" -> call.arguments.fields["label"]?.stringValue()?.let { PhoneTask.FindAndTap(it) }
        "scroll" -> {
            val direction = call.arguments.fields["direction"]?.stringValue() ?: return null
            val normalized = direction.trim().lowercase()
            if (normalized != "up" && normalized != "down") return null
            PhoneTask.Scroll(ScrollDirection.valueOf(normalized.uppercase()))
        }
        "home" -> PhoneTask.Home
        "back" -> PhoneTask.Back
        "type_text" -> call.arguments.fields["text"]?.stringValue()?.let { PhoneTask.TypeText(it) }
        "observe_screen" -> PhoneTask.ObserveScreen
        "swipe" -> call.arguments.fields["direction"]?.stringValue()?.let {
            runCatching { PhoneTask.Swipe(SwipeDirection.valueOf(it.uppercase())) }.getOrNull()
        }
        "long_press" -> call.arguments.fields["label"]?.stringValue()?.let { PhoneTask.LongPress(it) }
        "recents" -> PhoneTask.Recents
        "notifications" -> PhoneTask.Notifications
        "submit" -> PhoneTask.Submit
        "clear_text" -> PhoneTask.ClearText
        "wait_for" -> call.arguments.fields["text"]?.stringValue()?.let { PhoneTask.WaitFor(it) }
        "tap_index" -> {
            val index = call.arguments.fields["index"]?.let { (it as? JsonValue.NumberValue)?.value?.toInt() }
            val fp = call.arguments.fields["fingerprint"]?.stringValue()
            if (index != null && fp != null) PhoneTask.TapIndex(index, fp) else null
        }
        else -> null
    }

    /** The phone-task back into the typed command grammar the coordinator already understands. */
    private fun commandFor(task: PhoneTask): String = when (task) {
        is PhoneTask.OpenApp -> "open ${task.appName}"
        is PhoneTask.OpenSettings -> "open ${task.page} settings"
        is PhoneTask.OpenUrl -> "open ${task.url}"
        is PhoneTask.WebSearch -> "search ${task.query}"
        is PhoneTask.FindAndTap -> "tap ${task.label}"
        is PhoneTask.Scroll -> "scroll ${task.direction.name.lowercase()}"
        PhoneTask.Home -> "home"
        PhoneTask.Back -> "back"
        is PhoneTask.TypeText -> "type ${task.text}"
        PhoneTask.ObserveScreen -> "observe screen"
        is PhoneTask.Swipe -> "swipe ${task.direction.name.lowercase()}"
        is PhoneTask.LongPress -> "long press ${task.label}"
        PhoneTask.Recents -> "recents"
        PhoneTask.Notifications -> "notifications"
        PhoneTask.Submit -> "submit"
        PhoneTask.ClearText -> "clear text"
        is PhoneTask.WaitFor -> "wait for ${task.text}"
        is PhoneTask.TapIndex -> "tap element ${task.index}"
        is PhoneTask.TapSequence -> "tap ${task.labels.joinToString(" ")}"
        is PhoneTask.InspectScreen -> "inspect the screen"
        is PhoneTask.TapCoordinates -> "tap (${task.x}, ${task.y})"
    }

    private fun refusalMessage(task: PhoneTask): String = when (task) {
        is PhoneTask.OpenApp -> "I can't do \"open ${task.appName}\" - I refuse destructive or privacy-sensitive actions."
        is PhoneTask.OpenSettings -> "I can't do \"open ${task.page} settings\" - I refuse destructive or privacy-sensitive actions."
        is PhoneTask.OpenUrl -> "I can't do \"open ${task.url}\" - I refuse destructive or privacy-sensitive actions."
        is PhoneTask.WebSearch -> "I can't do \"search ${task.query}\" - I refuse destructive or privacy-sensitive actions."
        is PhoneTask.FindAndTap -> "I can't do \"find and tap \"${task.label}\"\" — I refuse destructive or privacy-sensitive actions."
        is PhoneTask.Scroll -> "I can't do \"scroll ${task.direction.name.lowercase()}\" — I refuse destructive or privacy-sensitive actions."
        PhoneTask.Home -> "I can't do \"go home\" — I refuse destructive or privacy-sensitive actions."
        PhoneTask.Back -> "I can't do \"go back\" — I refuse destructive or privacy-sensitive actions."
        is PhoneTask.TypeText -> "I can't do \"type \"${task.text}\"\" — I refuse destructive or privacy-sensitive actions."
        PhoneTask.ObserveScreen -> "I can't look at the screen right now."
        is PhoneTask.Swipe -> "I can't swipe right now."
        is PhoneTask.LongPress -> "I can't long-press that."
        PhoneTask.Recents -> "I can't open recents right now."
        PhoneTask.Notifications -> "I can't open notifications right now."
        PhoneTask.Submit -> "I can't submit that."
        PhoneTask.ClearText -> "I can't clear that field."
        is PhoneTask.WaitFor -> "I can't wait for that."
        is PhoneTask.TapIndex -> "I can't tap that element."
        is PhoneTask.TapSequence -> "I can't tap that sequence."
        is PhoneTask.InspectScreen -> "I can't inspect that."
        is PhoneTask.TapCoordinates -> "I can't tap there."
    }

    private fun JsonValue?.stringValue(): String? = when (this) {
        is JsonValue.StringValue -> value.takeIf { it.isNotBlank() }
        else -> null
    }
}


