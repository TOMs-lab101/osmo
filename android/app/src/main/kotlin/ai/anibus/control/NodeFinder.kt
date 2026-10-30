package ai.anibus.control

/**
 * Finds nodes in a captured UI tree.
 *
 * Matching is case-insensitive substring matching on display text
 * ([UiNode.text] falling back to [UiNode.contentDescription]). Unicode
 * hyphen/dash variants are folded to ASCII `-` on BOTH sides, so a query
 * typed as "wi-fi" matches a label like "Wi‑Fi" that uses U+2011.
 *
 * Nodes reported by this app's own UI are never matches: our own chat
 * bubbles literally contain the user's words ("open settings and find
 * wi-fi"), so without the guard a tree sampled while Anibus is still the
 * active window would match and tap our own message.
 *
 * When a match's own node is not tappable, [findTapTarget] walks up to the
 * nearest clickable ancestor — this mirrors real Android screens, where the
 * labeled `TextView` is often a child of the actual `Button` or list row.
 *
 * This object is pure Kotlin with no Android dependencies so it is
 * unit-testable on the JVM.
 */
object NodeFinder {

    /**
     * Our own package name. Any node whose [UiNode.packageName] equals this
     * is part of Anibus's own screen and is never an action target.
     */
    const val SELF_PACKAGE = "ai.anibus"

    /**
     * Finds the first node whose display text contains [query] and returns the
     * effective tap target: the match itself when clickable, otherwise its
     * nearest clickable ancestor. Returns null when nothing matches or the
     * match has no clickable ancestor.
     */
    fun findTapTarget(root: UiNode, query: String): UiNode? {
        val q = normalize(query)
        if (q.isEmpty()) return null

        // parentOf maps each node to its parent (or null for the root).
        val parentOf = HashMap<UiNode, UiNode?>()
        fun visit(n: UiNode, parent: UiNode?) {
            parentOf[n] = parent
            n.children.forEach { visit(it, n) }
        }
        visit(root, null)

        val match = matchIn(root, q) ?: return null
        if (match.clickable) return match
        var current = match
        while (true) {
            val parent = parentOf[current] ?: return null
            if (parent.clickable) return parent
            current = parent
        }
    }

    /**
     * True when every string in [required] is visible in the tree (display
     * text, case-insensitive substring match).
     */
    fun containsAll(root: UiNode, required: List<String>): Boolean =
        required.all { contains(root, it) }

    /** True when some node's display text contains [query] (case-insensitive). */
    fun contains(root: UiNode, query: String): Boolean {
        val q = normalize(query)
        if (q.isEmpty()) return false
        return matchIn(root, q) != null
    }

    /** Depth-first match on display text. Returns the first matching node. */
    private fun matchIn(node: UiNode, q: String): UiNode? {
        if (matches(node, q)) return node
        for (child in node.children) {
            matchIn(child, q)?.let { return it }
        }
        return null
    }

    private fun matches(node: UiNode, q: String): Boolean {
        if (node.packageName != null && node.packageName == SELF_PACKAGE) return false
        val textOk = node.text?.let { normalize(it).contains(q) } == true
        val descOk = node.contentDescription?.let { normalize(it).contains(q) } == true
        return textOk || descOk
    }

    /**
     * Lowercase matching text and fold every Unicode hyphen/dash variant to
     * the ASCII hyphen, so hyphenated queries match hyphenated labels seen in
     * real Android UIs (U+2011 non-breaking hyphen, en/em dashes, etc.).
     */
    private fun normalize(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(if (c in dashVariants) '-' else c)
        return sb.toString().trim().lowercase()
    }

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
}
