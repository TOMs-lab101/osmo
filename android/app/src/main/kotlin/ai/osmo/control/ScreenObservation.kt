package ai.osmo.control

/**
 * Observe -> understand -> plan -> act -> verify primitives.
 *
 * A [ScreenSummary] is the compact, model-safe view of the current screen:
 * visible texts and actionable elements, with sensitive content stripped by
 * the caller (SensitiveScreenGuard) before anything leaves the device.
 * Accessibility tree first; screenshot/MediaProjection is a fallback only
 * when this summary is insufficient, with explicit user consent.
 */
data class ScreenElement(
    val text: String?,
    val contentDescription: String?,
    val className: String?,
    val clickable: Boolean,
    val editable: Boolean,
    val scrollable: Boolean,
    val bounds: String?,
)

data class ScreenSummary(
    val packageName: String?,
    val windowTitle: String?,
    val elements: List<ScreenElement>,
    val capturedAt: Long,
) {
    /** Bounded text form for model context; never includes raw node trees. */
    fun toPromptText(maxElements: Int = 60): String = buildString {
        appendLine("App: ${packageName ?: "unknown"}")
        windowTitle?.let { appendLine("Window: $it") }
        elements.take(maxElements).forEachIndexed { index, element ->
            val label = element.text?.takeIf { it.isNotBlank() }
                ?: element.contentDescription?.takeIf { it.isNotBlank() }
                ?: return@forEachIndexed
            val traits = buildList {
                if (element.clickable) add("tappable")
                if (element.editable) add("editable")
                if (element.scrollable) add("scrollable")
            }.joinToString(",")
            appendLine("[$index] \"$label\"${if (traits.isEmpty()) "" else " ($traits)"}")
        }
    }
}

enum class ActionState { OBSERVING, PLANNING, ACTING, VERIFYING, COMPLETED, FAILED, CANCELLED, AWAITING_APPROVAL }

data class TimelineEvent(
    val at: Long,
    val state: ActionState,
    val detail: String,
)

/**
 * Post-action verification: compares the screen before and after an action
 * against the expected outcome instead of trusting the action call.
 */
object ActionVerifier {
    sealed interface Result {
        data object Verified : Result
        data class NotVerified(val reason: String) : Result
    }

    fun verifyTextAppeared(after: ScreenSummary, expectedText: String): Result {
        val found = after.elements.any { element ->
            element.text?.contains(expectedText, ignoreCase = true) == true ||
                element.contentDescription?.contains(expectedText, ignoreCase = true) == true
        }
        return if (found) Result.Verified
        else Result.NotVerified("Expected \"$expectedText\" on screen, but it is not visible.")
    }

    fun verifyScreenChanged(before: ScreenSummary, after: ScreenSummary): Result {
        val beforeTexts = before.elements.mapNotNull { it.text }.toSet()
        val afterTexts = after.elements.mapNotNull { it.text }.toSet()
        return if (before.packageName != after.packageName || beforeTexts != afterTexts) Result.Verified
        else Result.NotVerified("Screen did not change after the action.")
    }

    fun verifyAppForeground(after: ScreenSummary, expectedPackage: String): Result =
        if (after.packageName == expectedPackage) Result.Verified
        else Result.NotVerified("Expected $expectedPackage in foreground, saw ${after.packageName ?: "unknown"}.")
}
