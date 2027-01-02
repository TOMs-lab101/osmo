package ai.osmo.control

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.ByteArrayOutputStream

/**
 * Foreground service owning a MediaProjection session.
 *
 * Started only after the user grants consent via the system dialog
 * (ScreenCaptureConsent). Captures single frames on demand — never a
 * continuous stream — downscales them, and hands JPEG bytes to the caller
 * for vision-model routing. Stops cleanly on session termination, denial,
 * or explicit stop; all resources are released in onDestroy.
 */
class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var thread: HandlerThread? = null

    @Volatile
    var latestFrameJpeg: ByteArray? = null
        private set

    @Volatile
    var latestFrameAtMs: Long = 0L
        private set

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        @Suppress("DEPRECATION")
        val data: Intent? = intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        if (data == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundWithNotification()
        val manager = getSystemService(MediaProjectionManager::class.java)
        val mediaProjection = manager.getMediaProjection(resultCode, data)
        if (mediaProjection == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        projection = mediaProjection
        mediaProjection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                // User/system terminated the session: clean up immediately.
                stopSelf()
            }
        }, null)
        startCapture(mediaProjection)
        instance = this
        // Battery guard: consent sessions do not run forever.
        Handler(android.os.Looper.getMainLooper()).postDelayed({ stopSelf() }, SESSION_TIMEOUT_MS)
        return START_NOT_STICKY
    }

    private fun startCapture(mediaProjection: MediaProjection) {
        val windowManager = getSystemService(WindowManager::class.java)
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)
        // Half resolution normally; quarter on low-RAM devices (2GB class).
        val activityManager = getSystemService(android.app.ActivityManager::class.java)
        val divisor = if (activityManager?.isLowRamDevice == true) 4 else 2
        val width = (metrics.widthPixels / divisor).coerceAtLeast(320)
        val height = (metrics.heightPixels / divisor).coerceAtLeast(320)
        val density = metrics.densityDpi

        thread = HandlerThread("osmo-capture").also { it.start() }
        val handler = Handler(thread!!.looper)
        imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
        imageReader?.setOnImageAvailableListener({ reader ->
            val image = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                latestFrameJpeg = imageToJpeg(image, width, height)
                latestFrameAtMs = System.currentTimeMillis()
            } finally {
                image.close()
            }
        }, handler)
        virtualDisplay = mediaProjection.createVirtualDisplay(
            "osmo-screen",
            width,
            height,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            handler,
        )
    }

    private fun imageToJpeg(image: android.media.Image, width: Int, height: Int): ByteArray? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * width
        val bitmapWidth = width + rowPadding / pixelStride
        val bitmap = Bitmap.createBitmap(bitmapWidth, height, Bitmap.Config.ARGB_8888)
        bitmap.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, width, height)
        val out = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.JPEG, 70, out)
        if (cropped !== bitmap) cropped.recycle()
        bitmap.recycle()
        return out.toByteArray()
    }

    private fun startForegroundWithNotification() {
        val channelId = "osmo-screen-capture"
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Screen observation", NotificationManager.IMPORTANCE_LOW),
        )
        val notification: Notification = Notification.Builder(this, channelId)
            .setContentTitle("Osmo is observing the screen")
            .setContentText("Screenshot observation is active for the current task.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        projection?.stop()
        projection = null
        thread?.quitSafely()
        thread = null
        latestFrameJpeg = null
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private const val NOTIFICATION_ID = 4201
        private const val SESSION_TIMEOUT_MS = 5 * 60 * 1000L
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"

        @Volatile
        var instance: ScreenCaptureService? = null
            private set

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureService::class.java)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_RESULT_DATA, data)
            if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, ScreenCaptureService::class.java))
        }
    }
}
