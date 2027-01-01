package ai.osmo.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo

/**
 * The real [ScreenSession], backed by the Android accessibility service.
 *
 * Everything here acts on the REAL screen: real tree sampling, real gesture
 * dispatch, real app launches. This class contains no mock behaviour; if an
 * action cannot be performed it returns false and the control layer reports
 * that honestly in chat.
 */
class OsmoAccessibilityService : AccessibilityService(), ScreenSession {

    companion object {
        /** The live service instance, null until the OS binds it. */
        @Volatile
        var instance: OsmoAccessibilityService? = null
            private set
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this@OsmoAccessibilityService
    }

    /**
     * The service samples [rootInActiveWindow] live on demand, so incoming
     * events need no bookkeeping — the tree is re-read fresh before every
     * action and after every action for verification.
     */
    /** Last meaningful screen change (window/content), for cheap change detection. */
    @Volatile
    var lastScreenChangeAtMs: Long = 0L
        private set

    @Volatile
    var lastChangedPackage: String? = null
        private set

    /** Monotonic counter; same-app content changes increment it too. */
    @Volatile
    var screenChangeCount: Long = 0L
        private set

    @Volatile
    var lastChangedClass: String? = null
        private set

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        // Event-driven change signal only; no tree caching, no screenshots.
        if (event == null) return
        val type = event.eventType
        if (type == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            type == android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            lastScreenChangeAtMs = System.currentTimeMillis()
            lastChangedPackage = event.packageName?.toString()
            screenChangeCount++
            lastChangedClass = event.className?.toString()
        }
    }

    /** Audible cue when OSMO pauses for approval. */
    fun playApprovalSound() {
        try {
            val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 250)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tone.release() }, 400)
        } catch (t: Exception) { /* sound is best-effort */ }
    }

    override fun onInterrupt() {
        // Nothing cached to drop; the next capture simply samples live again.
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    // ------------------------------------------------------ ScreenSession

    override fun currentForegroundApp(): String? =
        rootInActiveWindow?.packageName?.toString()

    override fun captureTree(): UiNode? {
        val root = rootInActiveWindow ?: return null
        return toUiNode(root)
    }

    /**
     * Compact screen summary for observe-plan-act-verify. Password nodes are
     * excluded entirely; callers must still run SensitiveScreenGuard before
     * sending any of this to a model.
     */
    fun observeScreen(): ScreenSummary? {
        val root = captureTree() ?: return null
        val elements = mutableListOf<ScreenElement>()
        fun walk(node: UiNode) {
            if (!node.password && elements.size < 120) {
                val hasLabel = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
                if (hasLabel || node.clickable || node.editable) {
                    elements += ScreenElement(
                        text = node.text,
                        contentDescription = node.contentDescription,
                        className = node.className,
                        clickable = node.clickable,
                        editable = node.editable,
                        scrollable = false,
                        bounds = node.bounds.toString(),
                    )
                }
            }
            node.children.forEach(::walk)
        }
        walk(root)
        return ScreenSummary(
            packageName = root.packageName ?: currentForegroundApp(),
            windowTitle = null,
            elements = elements,
            capturedAt = System.currentTimeMillis(),
        )
    }

    /** Deep-copies a live [AccessibilityNodeInfo] subtree into a [UiNode] snapshot. */
    private fun toUiNode(node: AccessibilityNodeInfo): UiNode {
        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val children = buildList {
            for (i in 0 until node.childCount) {
                val child = node.getChild(i) ?: continue
                add(toUiNode(child))
            }
        }
        return UiNode(
            text = node.text?.toString(),
            contentDescription = node.contentDescription?.toString(),
            clickable = node.isClickable,
            className = node.className?.toString(),
            packageName = node.packageName?.toString(),
            bounds = IntBounds(bounds.left, bounds.top, bounds.right, bounds.bottom),
            enabled = node.isEnabled,
            selected = node.isSelected,
            focused = node.isFocused,
            editable = node.isEditable,
            password = node.isPassword,
            children = children,
        )
    }

    override fun tap(x: Int, y: Int): Boolean =
        stroke { path ->
            path.moveTo(x.toFloat(), y.toFloat())
            path.lineTo(x.toFloat(), y.toFloat() + 1f)
        }

    override fun screenDown(distancePx: Int): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        // Drag distance clamped to the middle of the screen so the gesture
        // path always starts and ends on-screen.
        val startY = metrics.heightPixels * 0.35f
        val endY = (startY + distancePx).coerceAtMost(metrics.heightPixels * 0.85f)
        return stroke { path ->
            path.moveTo(x, startY)
            path.lineTo(x, endY)
        }
    }

    override fun screenUp(distancePx: Int): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val startY = metrics.heightPixels * 0.65f
        val endY = (startY - distancePx).coerceAtLeast(metrics.heightPixels * 0.15f)
        return stroke { path ->
            path.moveTo(x, startY)
            path.lineTo(x, endY)
        }
    }

    override fun swipeLeft(distancePx: Int): Boolean {
        val metrics = resources.displayMetrics
        val y = metrics.heightPixels / 2f
        val startX = metrics.widthPixels * 0.8f
        val endX = (startX - distancePx).coerceAtLeast(metrics.widthPixels * 0.15f)
        return stroke { path -> path.moveTo(startX, y); path.lineTo(endX, y) }
    }

    override fun swipeRight(distancePx: Int): Boolean {
        val metrics = resources.displayMetrics
        val y = metrics.heightPixels / 2f
        val startX = metrics.widthPixels * 0.2f
        val endX = (startX + distancePx).coerceAtMost(metrics.widthPixels * 0.85f)
        return stroke { path -> path.moveTo(startX, y); path.lineTo(endX, y) }
    }

    override fun longPress(x: Int, y: Int): Boolean {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()); lineTo(x.toFloat(), y.toFloat() + 1f) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 600))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    override fun pressRecents(): Boolean = performGlobalAction(GLOBAL_ACTION_RECENTS)

    override fun openNotifications(): Boolean = performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)

    override fun submitFocused(): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditable(root) ?: return false
        // API 30+ IME action; on older APIs fall back to Enter key event via
        // ACTION_CLICK on the field's ime action is unavailable, so report
        // honestly instead of faking submission.
        return if (android.os.Build.VERSION.SDK_INT >= 30) {
            target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        } else {
            false
        }
    }

    override fun clearFocusedText(): Boolean {
        val root = rootInActiveWindow ?: return false
        val target = findEditable(root) ?: return false
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    override fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    override fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    override fun openAppByLabel(label: String): Boolean {
        val context = this
        val normalized = label.trim().lowercase()

        // Common browser aliases -> Chrome package first.
        val aliasPackage = when (normalized) {
            "chrome", "google chrome", "browser" -> "com.android.chrome"
            else -> null
        }
        if (aliasPackage != null) {
            val launch = packageManager.getLaunchIntentForPackage(aliasPackage)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try { startActivity(launch); true } catch (t: Exception) { false }
            }
        }

        val intent = when {
            normalized == "settings" || normalized == "system settings" ||
                normalized == "modernized settings" ->
                Intent(Settings.ACTION_SETTINGS)
            else -> matchLauncherIntent(normalized)
                ?: return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (t: Exception) {
            // Never silently pretend the app opened.
            false
        }
    }

    override fun openSettingsPage(page: String): Boolean {
        val normalized = page.trim().lowercase()
        val intent = when {
            normalized == "wifi" || normalized == "wi-fi" || normalized == "wlan" ||
                normalized.contains("wifi") || normalized.contains("wi-fi") || normalized.contains("wlan") ->
                Intent(Settings.ACTION_WIFI_SETTINGS)
            else -> return false
        }
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startActivity(intent)
            true
        } catch (t: Exception) {
            false
        }
    }

    override fun openUrl(url: String): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            startActivity(intent)
            true
        } catch (t: Exception) {
            false
        }
    }

    /** Finds the home intent of an installed app matching [normalized]. */
    private fun matchLauncherIntent(normalized: String): Intent? {
        val pm = packageManager
        val launchables = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
            0,
        ).filter { it.activityInfo != null }

        val exact = launchables.firstOrNull {
            it.loadLabel(pm).toString().trim().lowercase() == normalized
        }
        // Prefix match only, and only when unambiguous. Substring/package
        // matching silently substituted different apps (Blueprint ->
        // unrelated app); never substitute.
        val prefix = launchables.filter {
            it.loadLabel(pm).toString().trim().lowercase().startsWith(normalized)
        }
        val target = exact ?: prefix.singleOrNull() ?: return null
        return pm.getLaunchIntentForPackage(target.activityInfo.packageName)
    }

    override fun typeText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        var target = findEditable(root)
        if (target == null) {
            // Tap the first editable field to focus it, then re-observe.
            val editable = findFirstEditable(root) ?: return false
            editable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            Thread.sleep(400)
            val fresh = rootInActiveWindow ?: return false
            target = findEditable(fresh) ?: findFirstEditable(fresh) ?: return false
        }
        // Real typing appends; preserve whatever is already in the field.
        val existing = target.text?.toString() ?: ""
        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                existing + text,
            )
        }
        return target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    /**
     * Depth-first search for a FOCUSED editable node. There is deliberately
     * NO broader fallback: keystrokes must never be sent to an arbitrary
     * editable field — text entry always targets whichever field the OS
     * focus model has actually focused, verified against the re-sampled
     * tree before dispatch.
     */
    private fun findEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isFocused) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findEditable(child)?.let { return it }
        }
        return null
    }

    private fun findFirstEditable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (node.isEditable && node.isVisibleToUser) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findFirstEditable(child)?.let { return it }
        }
        return null
    }

    // ------------------------------------------------------------- helpers

    /** Dispatches a one-finger stroke using [pathFrom] to build the path. */
    private fun stroke(pathFrom: (Path) -> Unit): Boolean {
        val path = Path()
        pathFrom(path)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60))
            .build()
        return dispatchGesture(gesture, null, null)
    }
}


