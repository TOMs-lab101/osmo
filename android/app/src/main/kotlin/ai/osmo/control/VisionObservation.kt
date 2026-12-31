package ai.osmo.control

import ai.osmo.provider.MessageContent
import android.util.Base64

/**
 * Decides when a screenshot is actually needed and converts frames.
 *
 * Accessibility first: a screenshot is attached only when the user has an
 * active consent session (capture service running) AND the accessibility
 * summary is missing or too thin to plan from. No consent, no frame, no
 * image — the agent is told observation is accessibility-only.
 */
object VisionObservation {

    /** Below this many readable elements, accessibility alone is insufficient. */
    const val MIN_USEFUL_ELEMENTS = 3

    fun accessibilityInsufficient(summary: ScreenSummary?): Boolean =
        summary == null || summary.elements.count { !it.text.isNullOrBlank() || !it.contentDescription.isNullOrBlank() } < MIN_USEFUL_ELEMENTS

    /**
     * Returns image content for the latest frame, or null when capture is
     * not consented/active, no frame exists yet, or accessibility suffices.
     */
    const val MAX_FRAME_AGE_MS = 10_000L

    fun isFresh(frameAtMs: Long, nowMs: Long): Boolean =
        frameAtMs > 0 && nowMs - frameAtMs in 0..MAX_FRAME_AGE_MS

    fun screenshotIfNeeded(summary: ScreenSummary?, nowMs: Long = System.currentTimeMillis()): MessageContent.Image? {
        if (!accessibilityInsufficient(summary)) return null
        val service = ScreenCaptureService.instance ?: return null
        if (!isFresh(service.latestFrameAtMs, nowMs)) return null
        val frame = service.latestFrameJpeg ?: return null
        if (frame.isEmpty()) return null
        return MessageContent.Image(
            base64Data = Base64.encodeToString(frame, Base64.NO_WRAP),
            mimeType = "image/jpeg",
        )
    }
}
