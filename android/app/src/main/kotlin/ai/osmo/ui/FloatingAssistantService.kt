package ai.osmo.ui

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button

/**
 * Floating Osmo bubble over other apps (Freedive/Skyfall pattern).
 * Requires the user's explicit "display over other apps" grant; without it
 * the service refuses to start and the in-app UI remains the fallback.
 * Tapping the bubble returns to Osmo; long-press dismisses it.
 */
class FloatingAssistantService : Service() {
    private var windowManager: WindowManager? = null
    private var bubble: Button? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (bubble == null) showBubble()
        return START_STICKY
    }

    private fun showBubble() {
        windowManager = getSystemService(WindowManager::class.java)
        val button = Button(this).apply {
            text = "Osmo"
            setOnClickListener {
                startActivity(
                    Intent(this@FloatingAssistantService, ai.osmo.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                )
            }
            setOnLongClickListener {
                stopSelf()
                true
            }
        }
        val type = if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        windowManager?.addView(button, params)
        bubble = button
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // App swiped away: don't leave an orphan bubble running.
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        bubble?.let { runCatching { windowManager?.removeView(it) } }
        bubble = null
        super.onDestroy()
    }
}
