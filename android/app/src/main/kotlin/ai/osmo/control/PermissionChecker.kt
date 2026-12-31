package ai.osmo.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.text.TextUtils

/** Detects missing phone-control permissions and where to grant them. */
object PermissionChecker {

    data class Status(
        val accessibility: Boolean,
        val overlay: Boolean,
        val notifications: Boolean,
    ) {
        val ready: Boolean get() = accessibility
        fun guidance(): String = buildList {
            if (!accessibility) add("Enable OSMO in Settings > Accessibility > Installed apps")
            if (!overlay) add("Allow display over other apps for the floating assistant")
            if (!notifications) add("Allow notifications so task results can be shown")
        }.joinToString("; ")
    }

    fun check(context: Context): Status = Status(
        accessibility = isAccessibilityEnabled(context),
        overlay = Settings.canDrawOverlays(context),
        notifications = if (Build.VERSION.SDK_INT >= 33) {
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        } else true,
    )

    private fun isAccessibilityEnabled(context: Context): Boolean {
        val expected = ComponentName(context, OsmoAccessibilityService::class.java)
            .flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) return true
        }
        return false
    }

    fun accessibilitySettingsIntent(): Intent =
        Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun overlaySettingsIntent(context: Context): Intent =
        Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            android.net.Uri.parse("package:" + context.packageName),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
