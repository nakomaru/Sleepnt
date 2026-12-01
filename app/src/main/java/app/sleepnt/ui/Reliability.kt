package app.sleepnt.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

/** One thing that must be right for an alarm to ring reliably, and how to fix it. */
data class ReliabilityItem(val title: String, val why: String, val ok: Boolean, val fix: Intent?, val needsRuntimePermission: Boolean = false)

object Reliability {
    fun check(ctx: Context): List<ReliabilityItem> {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        val pkg = Uri.parse("package:${ctx.packageName}")
        val items = mutableListOf<ReliabilityItem>()

        val notifGranted = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        items += ReliabilityItem(
            "Notifications", "Needed to show the alarm screen over your lock screen.",
            ok = notifGranted && nm.areNotificationsEnabled(),
            fix = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName),
            needsRuntimePermission = Build.VERSION.SDK_INT >= 33 && !notifGranted,
        )
        if (Build.VERSION.SDK_INT >= 34) {
            items += ReliabilityItem(
                "Full-screen alerts", "Lets the alarm open on top of the lock screen.",
                ok = nm.canUseFullScreenIntent(),
                fix = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg),
            )
        }
        if (Build.VERSION.SDK_INT >= 31) {
            items += ReliabilityItem(
                "Exact alarms", "Lets alarms ring at the exact minute.",
                ok = am.canScheduleExactAlarms(),
                fix = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg),
            )
        }
        items += ReliabilityItem(
            "Battery optimization off", "Stops the system from delaying or killing the app overnight.",
            ok = pm.isIgnoringBatteryOptimizations(ctx.packageName),
            fix = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        )
        return items
    }

    fun problems(ctx: Context): Int = check(ctx).count { !it.ok }
}
