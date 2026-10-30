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
    val children: List<UiNode> = emptyList(),
) {
    val displayText: String?
        get() = text ?: contentDescription
}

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
