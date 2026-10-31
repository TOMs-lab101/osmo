package ai.anibus.control

/**
 * A snapshot of a UI node from the real accessibility tree.
 *
 * This is a plain-Kotlin projection of `android.view.accessibility.AccessibilityNodeInfo`
 * so that all control logic (finders, verifiers, executors) is unit-testable on
 * the JVM without an Android runtime.
 */
data class UiNode(
    val text: String?,
    val contentDescription: String?,
    val clickable: Boolean,
    val className: String?,
    val packageName: String?,
    val bounds: IntBounds,
    /** Node state flags — folded into tree signatures and consumed by the
     *  sensitive-screen guard. Defaults keep every existing builder valid. */
    val enabled: Boolean = true,
    val selected: Boolean = false,
    val focused: Boolean = false,
    val editable: Boolean = false,
    val password: Boolean = false,
    val children: List<UiNode> = emptyList(),
) {
    val displayText: String?
        get() = text ?: contentDescription
}

/*
 * Note on the supported-action set (AccessibilityNodeInfo.getActions): it is
 * deliberately NOT projected here. Action availability shifts with internal
 * focus/im-layout state even when nothing visibly changed, so folding it into
 * change verification would let invisible OS bookkeeping register as "visible
 * change" and falsely report success. The boolean state above captures every
 * UI-level delta that verification and guarding care about.
 */

/** Pixel bounds of a node on screen, in physical pixels. */
data class IntBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}
