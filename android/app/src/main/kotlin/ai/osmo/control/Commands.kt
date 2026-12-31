package ai.osmo.control

/**
 * The phone tasks the control layer can honestly perform, parsed from the
 * user's typed words. Anything not expressible as one of these is NOT routed
 * to the phone — the ViewModel answers with an honest notice instead.
 */
sealed class PhoneTask {
    data class OpenApp(val appName: String) : PhoneTask()
    /**
     * Opens an Android settings page (e.g. Wi-Fi) via the appropriate
     * supported Android intent. Never treated as launching an app named
     * "Wi-Fi".
     */
    data class OpenSettings(val page: String) : PhoneTask()
    /** Opens a URL in the device's browser. */
    data class OpenUrl(val url: String) : PhoneTask()
    /** Opens a web search for [query] in the device's browser. */
    data class WebSearch(val query: String) : PhoneTask()
    data class FindAndTap(val label: String) : PhoneTask()
    data class Scroll(val direction: ScrollDirection) : PhoneTask()
    data object Home : PhoneTask()
    data object Back : PhoneTask()
    /**
     * Type text into the currently focused input field. Never used to send
     * messages to other people without explicit approval downstream.
     */
    data class TypeText(val text: String) : PhoneTask()
    /** Read-only screen observation: visible text/elements, no side effect. */
    data object ObserveScreen : PhoneTask()
    data class Swipe(val direction: SwipeDirection) : PhoneTask()
    data class LongPress(val label: String) : PhoneTask()
    data object Recents : PhoneTask()
    data object Notifications : PhoneTask()
    data object Submit : PhoneTask()
    data object ClearText : PhoneTask()
    data class WaitFor(val text: String) : PhoneTask()
    /** Tap element [index] from the latest observation; [fingerprint] must
     *  still match the live screen or the index is stale and rejected. */
    /** Tap at visual coordinates from a screenshot captured at
     *  [capturedAtMs]; rejected if the screenshot is stale (>10s). */
    data class TapCoordinates(val x: Int, val y: Int, val capturedAtMs: Long) : PhoneTask()
    object InspectScreen : PhoneTask()
    data class TapSequence(val labels: List<String>) : PhoneTask()
    data class TapIndex(val index: Int, val fingerprint: String) : PhoneTask()
}

enum class SwipeDirection { LEFT, RIGHT }

enum class ScrollDirection { UP, DOWN }

/**
 * Strips leading search-command filler ("for", "the web for", ...) from a raw
 * query without removing meaningful words. "for apple" -> "apple";
 * "the web for apple" -> "apple"; "apple" -> "apple".
 */
fun normalizeSearchQuery(raw: String): String {
    var q = raw.trim()
    val lower = q.lowercase()
    val prefixes = listOf("the web for ", "for the web ", "for ", "the web ")
    for (suffix in listOf(" on google", " in google", " on the web")) {
        if (q.lowercase().endsWith(suffix)) q = q.dropLast(suffix.length).trim()
    }
    for (p in prefixes) {
        if (lower.startsWith(p)) {
            q = q.substring(p.length).trim()
            break
        }
    }
    return q
}


