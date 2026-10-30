package ai.anibus.control

/**
 * The phone tasks the control layer can honestly perform, parsed from the
 * user's typed words. Anything not expressible as one of these is NOT routed
 * to the phone — the ViewModel answers with an honest notice instead.
 */
sealed class PhoneTask {
    data class OpenApp(val appName: String) : PhoneTask()
    data class FindAndTap(val label: String) : PhoneTask()
    data class Scroll(val direction: ScrollDirection) : PhoneTask()
    data object Home : PhoneTask()
    data object Back : PhoneTask()
    /**
     * Type text into the currently focused input field. Never used to send
     * messages to other people without explicit approval downstream.
     */
    data class TypeText(val text: String) : PhoneTask()
}

enum class ScrollDirection { UP, DOWN }
