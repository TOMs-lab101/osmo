package ai.osmo.control

/**
 * The phone-facing capabilities the control layer needs. The real
 * implementation lives in [OsmoAccessibilityService]; unit tests provide
 * their own in-process implementation. The control logic NEVER invents a
 * fake session — it always talks through this interface.
 */
interface ScreenSession {
    /** The label of the app currently in the foreground; null when unknown. */
    fun currentForegroundApp(): String?

    /** Snapshot of the current accessibility tree; null when unavailable. */
    fun captureTree(): UiNode?

    /** Taps at physical pixel coordinates [x], [y]. Returns false on failure. */
    fun tap(x: Int, y: Int): Boolean

    /**
     * Scrolls on the live screen by an approximate drag of [screenHeightPx]
     * pixels. Returns false when the gesture could not be dispatched.
     */
    fun screenDown(screenHeightPx: Int): Boolean
    fun screenUp(screenHeightPx: Int): Boolean

    /** Horizontal swipe; default unsupported so test fakes stay valid. */
    fun swipeLeft(screenWidthPx: Int): Boolean = false
    fun swipeRight(screenWidthPx: Int): Boolean = false

    fun goHome(): Boolean
    fun goBack(): Boolean

    /**
     * Opens the app with the given [label] (a human-readable app name like
     * "Settings"). Returns false when no such app exists or launch failed.
     */
    fun openAppByLabel(label: String): Boolean

    /**
     * Opens an Android settings page identified by [page] (e.g. "wifi").
     * Returns false when the page is not supported on this device.
     */
    fun openSettingsPage(page: String): Boolean

    /**
     * Opens [url] in the device's browser. Returns false on failure.
     */
    fun openUrl(url: String): Boolean

    /**
     * Types [text] into the currently focused input field. Returns false when
     * no editable field has focus or the input could not be committed.
     */
    fun typeText(text: String): Boolean

    fun longPress(x: Int, y: Int): Boolean = false
    fun pressRecents(): Boolean = false
    fun openNotifications(): Boolean = false
    fun submitFocused(): Boolean = false
    fun clearFocusedText(): Boolean = false
}

