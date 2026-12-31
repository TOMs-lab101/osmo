package ai.osmo.control

/**
 * The approval gate for every routed task. Each task is classified as:
 *  - [PolicyVerdict.FORBIDDEN]      : never executed, refused with an honest message
 *  - [PolicyVerdict.NEEDS_APPROVAL] : must be confirmed in typed chat first
 *  - [PolicyVerdict.GRANTED]        : executed immediately
 *
 * Forbidden keywords are checked first — destructive or privacy-sensitive
 * actions are always refused regardless of any approval the user granted.
 */
object ActionPolicy {

    enum class PolicyVerdict { FORBIDDEN, NEEDS_APPROVAL, GRANTED }

    /** Destructive / privacy-sensitive words hard-blocked, no exceptions. */
    private val forbiddenKeywords = listOf(
        "uninstall", "delete", "pay", "transfer", "reset", "erase",
        "send message", "send a message", "send sms", "send text", "message",
    )

    /** Settings apps allowed to open without approval (read-only / harmless). */
    private val safeApps = setOf(
        "settings", "calculator", "clock", "calendar",
        "search", "statusbar", "system",
        "system settings", "modernized settings",
    )

    fun verdict(task: PhoneTask): PolicyVerdict = when (task) {
        is PhoneTask.Home -> PolicyVerdict.GRANTED
        is PhoneTask.Back -> PolicyVerdict.GRANTED
        is PhoneTask.Scroll -> PolicyVerdict.GRANTED
        is PhoneTask.ObserveScreen -> PolicyVerdict.GRANTED
        is PhoneTask.Swipe -> PolicyVerdict.GRANTED
        PhoneTask.Recents -> PolicyVerdict.GRANTED
        PhoneTask.Notifications -> PolicyVerdict.GRANTED
        PhoneTask.Submit -> PolicyVerdict.GRANTED // IME search/enter is routine navigation
        PhoneTask.ClearText -> PolicyVerdict.GRANTED
        is PhoneTask.WaitFor -> PolicyVerdict.GRANTED
        is PhoneTask.TapIndex -> PolicyVerdict.GRANTED
        is PhoneTask.TapSequence -> PolicyVerdict.GRANTED
        is PhoneTask.InspectScreen -> PolicyVerdict.GRANTED
        is PhoneTask.TapCoordinates -> PolicyVerdict.GRANTED
        is PhoneTask.LongPress -> {
            if (containsForbidden(task.label)) PolicyVerdict.FORBIDDEN
            else if (containsHighImpact(task.label)) PolicyVerdict.NEEDS_APPROVAL
            else PolicyVerdict.GRANTED
        }

        is PhoneTask.OpenApp -> {
            // Opening an app is ordinary, reversible navigation.
            if (containsForbidden(task.appName)) PolicyVerdict.FORBIDDEN
            else PolicyVerdict.GRANTED
        }

        is PhoneTask.OpenSettings -> {
            // Opening a settings page is a harmless, reversible side effect.
            if (containsForbidden(task.page)) PolicyVerdict.FORBIDDEN
            else PolicyVerdict.GRANTED
        }

        is PhoneTask.OpenUrl -> {
            if (containsForbidden(task.url)) PolicyVerdict.FORBIDDEN
            else PolicyVerdict.GRANTED
        }

        is PhoneTask.WebSearch -> {
            if (containsForbidden(task.query)) PolicyVerdict.FORBIDDEN
            else PolicyVerdict.GRANTED
        }

        is PhoneTask.FindAndTap -> {
            // Ordinary taps run immediately; high-impact labels confirm.
            if (containsForbidden(task.label)) PolicyVerdict.FORBIDDEN
            else if (containsHighImpact(task.label)) PolicyVerdict.NEEDS_APPROVAL
            else PolicyVerdict.GRANTED
        }

        is PhoneTask.TypeText -> {
            // Typing a query/message draft is ordinary; consequential
            // submission is gated at the tap (Send/Post/Place order...).
            if (containsForbidden(task.text)) PolicyVerdict.FORBIDDEN
            else PolicyVerdict.GRANTED
        }
    }

    /**
     * True when the free-form text contains a forbidden keyword as a whole
     * word or phrase boundary — substring matching avoids false positives
     * like a deletion message ("delete" in "deletion") getting through.
     */
    private val highImpactKeywords = listOf(
        "buy", "purchase", "checkout", "confirm order", "place order",
        "allow", "grant", "install", "sign in", "log in", "submit",
        "send", "share", "post", "publish", "call",
    )

    private fun containsHighImpact(value: String): Boolean {
        val v = value.trim().lowercase()
        return highImpactKeywords.any { kw ->
            v == kw || v.startsWith("$kw ") || v.endsWith(" $kw") || v.contains(" $kw ")
        }
    }

    private fun containsForbidden(value: String): Boolean {
        val v = value.trim().lowercase()
        if (v.isEmpty()) return false
        return forbiddenKeywords.any { kw ->
            v == kw || v.startsWith("$kw ") || v.endsWith(" $kw") || v.contains(" $kw ")
        }
    }
}


