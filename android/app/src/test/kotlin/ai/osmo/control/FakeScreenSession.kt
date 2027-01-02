package ai.osmo.control

/**
 * Scripted in-process [ScreenSession] for JVM tests. No Android runtime.
 *
 * The tree is supplied by a lambda so tests can script how the screen looks
 * at each capture (e.g. "changes after the first dispatched action").
 */
class FakeScreenSession : ScreenSession {

    var foreground: String? = null
    var treeSupplier: () -> UiNode? = { null }

    /**
     * Scripted foreground transitions, consumed entry-by-entry by
     * [currentForegroundApp]. When null, [foreground] is returned forever.
     * Overflow repeats the last entry, so short sequences model settling.
     */
    var foregroundSequence: List<String?>? = null

    /**
     * Last value returned by [currentForegroundApp] — what the device believes
     * is on top right now. Normally updated by the fake itself; tests that
     * want to model a stale "our window is active" belief set it manually.
     */
    var lastForeground: String? = null

    /** Consume position into [foregroundSequence]. */
    private var fgIndex = 0

    val taps = mutableListOf<Pair<Int, Int>>()
    var tapResult = true

    val screenDownCalls = mutableListOf<Int>()
    val screenUpCalls = mutableListOf<Int>()
    var screenDownResult = true
    var screenUpResult = true

    var goHomeResult = true
    var onGoHome: (() -> Unit)? = null
    var goBackResult = true
    val homeCalls get() = dispatchCount
    val openedLabels = mutableListOf<String>()
    var openResult = true

    val openedSettings = mutableListOf<String>()
    var settingsResult = true

    val openedUrls = mutableListOf<String>()
    var urlResult = true

    val typed = mutableListOf<String>()
    var typeResult = true

    /** Incremented on every successfully dispatched action. */
    var dispatchCount = 0
        private set

    override fun currentForegroundApp(): String? {
        val seq = foregroundSequence
        val value: String?
        if (seq == null) {
            value = foreground
        } else {
            value = seq[fgIndex.coerceAtMost(seq.size - 1)]
            fgIndex++
        }
        lastForeground = value
        return value
    }

    override fun captureTree(): UiNode? = treeSupplier()

    override fun tap(x: Int, y: Int): Boolean {
        taps.add(x to y)
        if (tapResult) dispatchCount++
        return tapResult
    }

    override fun screenDown(screenHeightPx: Int): Boolean {
        screenDownCalls.add(screenHeightPx)
        if (screenDownResult) dispatchCount++
        return screenDownResult
    }

    override fun screenUp(screenHeightPx: Int): Boolean {
        screenUpCalls.add(screenHeightPx)
        if (screenUpResult) dispatchCount++
        return screenUpResult
    }

    override fun goHome(): Boolean {
        if (goHomeResult) { dispatchCount++; onGoHome?.invoke() }
        return goHomeResult
    }

    override fun goBack(): Boolean {
        if (goBackResult) dispatchCount++
        return goBackResult
    }

    override fun openAppByLabel(label: String): Boolean {
        openedLabels.add(label)
        if (openResult) dispatchCount++
        return openResult
    }

    override fun openSettingsPage(page: String): Boolean {
        openedSettings.add(page)
        if (settingsResult) dispatchCount++
        return settingsResult
    }

    override fun openUrl(url: String): Boolean {
        openedUrls.add(url)
        if (urlResult) dispatchCount++
        return urlResult
    }

    override fun typeText(text: String): Boolean {
        typed.add(text)
        if (typeResult) dispatchCount++
        return typeResult
    }
}

/** Small builders so test trees stay readable. */
object TestTrees {

    fun node(
        text: String? = null,
        contentDescription: String? = null,
        clickable: Boolean = false,
        className: String? = null,
        packageName: String? = null,
        bounds: IntBounds = IntBounds(0, 0, 100, 100),
        enabled: Boolean = true,
        selected: Boolean = false,
        focused: Boolean = false,
        editable: Boolean = false,
        password: Boolean = false,
        children: List<UiNode> = emptyList(),
    ): UiNode = UiNode(
        text = text,
        contentDescription = contentDescription,
        clickable = clickable,
        className = className,
        packageName = packageName,
        bounds = bounds,
        enabled = enabled,
        selected = selected,
        focused = focused,
        editable = editable,
        password = password,
        children = children,
    )

    /** A settings-like row: non-clickable label inside a clickable row. */
    fun row(label: String, top: Int = 200, height: Int = 60): UiNode = node(
        clickable = true,
        bounds = IntBounds(0, top, 1080, top + height),
        children = listOf(node(text = label, bounds = IntBounds(24, top + 16, 500, top + height - 16))),
    )
}

