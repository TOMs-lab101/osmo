package ai.anibus.control

/**
 * A context-aware guard consulted IMMEDIATELY BEFORE a tap or a text entry is
 * dispatched.
 *
 * It inspects the freshly captured accessibility tree together with the
 * foreground package and fails CLOSED:
 *
 *  - a missing tree, a tree rooted in our own app, or our own app in the
 *    foreground blocks the action;
 *  - a tree with no readable text at all is ambiguous and blocks the action;
 *  - screens that look like a financial, banking, payment, or authentication
 *    surface block the action.
 *
 * Detection deliberately does NOT rely on the words of the task itself — only
 * on what is actually visible on screen (node text, content descriptions,
 * node package names, and the foreground package). Approvals granted in chat
 * cannot bypass this guard: it runs inside the executor, downstream of the
 * approval state machine.
 *
 * This object is pure Kotlin with no Android dependencies so it is
 * unit-testable on the JVM.
 */
object SensitiveScreenGuard {

    sealed class Verdict {
        /** The screen looks safe enough to dispatch the pending action. */
        object Allowed : Verdict()

        /** Refuse the action; [reason] is an honest user-facing explanation. */
        data class Blocked(val reason: String, val signals: List<String>) : Verdict()
    }

    /** Package-name substrings that indicate a financial or credential surface. */
    private val sensitivePackageTokens = listOf(
        "bank", "paypal", "venmo", "zelle", "wallet", "coinbase",
        "revolut", "chase", "amex", "cashapp", "applepay", "googlepay",
        "authenticator",
    )

    /**
     * On-screen phrases checked as whole words (multi-word phrases allow any
     * whitespace between the words). Dashes are folded to spaces first, so
     * "Sign-In", "sign in", and "sign‑in" (U+2011) all match.
     *
     * Beyond the original credential/banking phrases this covers the common
     * authentication/PIN/OTP surfaces: a lock screen or verification prompt
     * shows "PIN", "security code", "one time code", etc. — any of which
     * means the action blocks. Whole-word matching keeps false positives out
     * ("passwordless", "pinterest" do not match), and a wrong positive only
     * costs a refused action — fail closed is the intended behavior.
     */
    private val sensitivePhrases = listOf(
        "sign in", "log in", "login", "password", "passcode", "passphrase",
        "pin", "pin code", "security code", "cvv",
        "credit card", "debit card", "payment", "banking",
        "verification code", "authentication code", "otp", "one time code",
    )

    /** A visible credential form = a username-ish field AND a password-ish one. */
    private val usernameFieldPhrases = listOf("email", "email address", "phone number", "username")
    private val passwordFieldPhrases = listOf("password", "passcode", "confirm password")

    /** Same Unicode dash family NodeFinder folds for matching queries. */
    private val dashVariants = charArrayOf(
        '\u2010', // hyphen
        '\u2011', // non-breaking hyphen
        '\u2012', // figure dash
        '\u2013', // en dash
        '\u2014', // em dash
        '\u2015', // horizontal bar
        '\u2212', // minus sign
        '\uFF0D', // fullwidth hyphen
    )

    private val phraseRegexes: List<Pair<String, Regex>> =
        sensitivePhrases.map { it to wholeWordRegex(it) }
    private val usernameRegexes: List<Regex> =
        usernameFieldPhrases.map(::wholeWordRegex)
    private val passwordRegexes: List<Regex> =
        passwordFieldPhrases.map(::wholeWordRegex)

    fun inspect(tree: UiNode?, foregroundPackage: String?): Verdict {
        if (tree == null) {
            return Verdict.Blocked(
                refusal("the accessibility tree was unavailable"),
                listOf("no-tree"),
            )
        }
        if (foregroundPackage == NodeFinder.SELF_PACKAGE) return selfBlocked()
        if (tree.packageName == NodeFinder.SELF_PACKAGE) return selfBlocked()

        val texts = mutableListOf<String>()
        val packages = mutableListOf<String>()
        tree.packageName?.let { packages += it }
        walk(tree) { node ->
            node.packageName
                ?.takeIf { it.isNotBlank() && it != NodeFinder.SELF_PACKAGE }
                ?.let { packages += it }
            node.text?.takeIf { it.isNotBlank() }?.let { texts += it }
            node.contentDescription?.takeIf { it.isNotBlank() }?.let { texts += it }
        }
        if (texts.isEmpty()) {
            return Verdict.Blocked(
                refusal("no readable text was found on the screen"),
                listOf("no-readable-text"),
            )
        }

        val signals = mutableListOf<String>()
        val joined = texts.joinToString("\n") { foldDashes(it).lowercase() }

        for (pkg in packages.distinct().map { it.lowercase() }) {
            for (token in sensitivePackageTokens) {
                if (token in pkg) signals += "package:$pkg~$token"
            }
        }
        for ((phrase, regex) in phraseRegexes) {
            if (regex.containsMatchIn(joined)) signals += "phrase:$phrase"
        }
        val usernamePresent = usernameRegexes.any { it.containsMatchIn(joined) }
        val passwordPresent = passwordRegexes.any { it.containsMatchIn(joined) }
        if (usernamePresent && passwordPresent) signals += "credential-form"

        if (signals.isEmpty()) return Verdict.Allowed
        return Verdict.Blocked(
            refusal(
                "the screen looks like a banking, payment, or sign-in surface " +
                    "(${signals.joinToString()})",
            ),
            signals,
        )
    }

    // ------------------------------------------------------------- helpers

    private fun selfBlocked(): Verdict = Verdict.Blocked(
        refusal("the visible screen is my own chat window"),
        listOf("self-package"),
    )

    private fun refusal(detail: String): String =
        "I did not act because $detail."

    /** Fold every Unicode dash variant to a plain space for phrase matching. */
    private fun foldDashes(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(if (c in dashVariants) ' ' else c)
        return sb.toString()
    }

    /** Whole-word phrase regex: "passwordless" must NOT match "password". */
    private fun wholeWordRegex(phrase: String): Regex {
        val body = phrase.split(' ')
            .filter { it.isNotEmpty() }
            .joinToString("""\s+""") { Regex.escape(it) }
        return Regex("""(?<![a-z0-9])$body(?![a-z0-9])""")
    }

    private fun walk(node: UiNode, visit: (UiNode) -> Unit) {
        visit(node)
        node.children.forEach { walk(it, visit) }
    }
}
