package ai.osmo.control

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager

/**
 * Screenshot-based observation fallback (MediaProjection).
 *
 * Accessibility tree is the default observation mechanism. Screenshots are
 * only for when the tree is insufficient (canvas/WebView/game surfaces), and
 * only after explicit per-session user consent through the system dialog.
 * Frames must be downscaled, sent only to a vision-capable model selected
 * by the router, and never captured repeatedly in a loop.
 *
 * This class owns consent state only; frame capture runs in a foreground
 * service (required by Android) which is started after consent is granted.
 */
class ScreenCaptureConsent(private val context: Context) {

    @Volatile
    var granted: Boolean = false
        private set

    @Volatile
    var lastCaptureAt: Long = 0L
        private set

    /** Intent for the system consent dialog; launch via ActivityResult. */
    fun consentIntent(): Intent {
        val manager = context.getSystemService(MediaProjectionManager::class.java)
        return manager.createScreenCaptureIntent()
    }

    /** Call with the ActivityResult of [consentIntent]. */
    fun onConsentResult(resultCode: Int, data: Intent?): Boolean {
        granted = resultCode == Activity.RESULT_OK && data != null
        return granted
    }

    fun revoke() {
        granted = false
    }

    /**
     * Rate limit: at most one screenshot per [minIntervalMs], so the agent
     * cannot burn battery/data with repeated captures and uploads.
     */
    fun mayCaptureNow(minIntervalMs: Long = 3_000L): Boolean {
        if (!granted) return false
        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < minIntervalMs) return false
        lastCaptureAt = now
        return true
    }
}
