package app.sleepnt.ring

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import app.sleepnt.R
import app.sleepnt.model.Alarm
import app.sleepnt.scheduling.ActionReceiver
import app.sleepnt.scheduling.AlarmScheduler
import app.sleepnt.ui.ring.RingActivity
import app.sleepnt.ui.wake.WakeCheckActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object Notifications {
    const val CH_RING = "alarm_ring"
    const val CH_WAKE = "wake_check"
    const val CH_PRE = "pre_alarm"

    const val ACTION_WAKE_OK = "app.sleepnt.WAKE_OK"
    const val ACTION_SNOOZE = "app.sleepnt.SNOOZE"
    const val ACTION_SKIP = "app.sleepnt.SKIP_NEXT"
    const val ACTION_DISMISS_PRE = "app.sleepnt.DISMISS_PRE"

    const val FOREGROUND_ID = 1001
    private const val PRE_BASE = 2000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_RING, "Ringing alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Shown while an alarm is ringing"
                setSound(null, null) // sound is played by the service on the alarm stream
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_WAKE, "Wake-up checks", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A quiet nudge to confirm you're really awake"
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_PRE, "Upcoming alarms", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Heads-up before an alarm, with a Skip button"
            },
        )
    }

    /** Minimal notification so startForeground() can be called within the 5 s deadline, before any DB access. */
    fun placeholder(ctx: Context): Notification =
        NotificationCompat.Builder(ctx, CH_RING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Alarm")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setOngoing(true)
            .build()

    fun ring(ctx: Context, alarm: Alarm, canSnooze: Boolean): Notification {
        val open = activity(ctx, RingActivity::class.java, alarm.id)
        val b = NotificationCompat.Builder(ctx, CH_RING)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle(alarm.label.ifBlank { "Alarm" })
            .setContentText("%02d:%02d — tap to wake up".format(alarm.hour, alarm.minute))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
        if (canSnooze) b.addAction(0, "Snooze", broadcast(ctx, ACTION_SNOOZE, alarm.id))
        return b.build()
    }

    fun wakeCheck(ctx: Context, alarm: Alarm): Notification {
        val open = activity(ctx, WakeCheckActivity::class.java, alarm.id)
        return NotificationCompat.Builder(ctx, CH_WAKE)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Are you awake?")
            .setContentText(alarm.label.ifBlank { "Confirm you're up" })
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(open)
            .setFullScreenIntent(open, true)
            .addAction(0, "I'm awake", broadcast(ctx, ACTION_WAKE_OK, alarm.id))
            .build()
    }

    fun showPreAlarm(ctx: Context, alarm: Alarm, ringsAtMillis: Long) {
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(ringsAtMillis).atZone(ZoneId.systemDefault()))
        val n = NotificationCompat.Builder(ctx, CH_PRE)
            .setSmallIcon(R.drawable.ic_stat_alarm)
            .setContentTitle("Alarm at $time")
            .setContentText(alarm.label.ifBlank { "Coming up soon" })
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setTimeoutAfter(alarm.config.preAlarm.minutesBefore * 60_000L)
            .addAction(0, "Skip this one", broadcast(ctx, ACTION_SKIP, alarm.id))
            .addAction(0, "Dismiss", broadcast(ctx, ACTION_DISMISS_PRE, alarm.id))
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(PRE_BASE + alarm.id.toInt(), n)
    }

    fun cancelPreAlarm(ctx: Context, alarmId: Long) =
        ctx.getSystemService(NotificationManager::class.java).cancel(PRE_BASE + alarmId.toInt())

    private fun activity(ctx: Context, cls: Class<*>, alarmId: Long): PendingIntent {
        val i = Intent(ctx, cls)
            .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(ctx, alarmId.toInt() * 2 + (if (cls == RingActivity::class.java) 0 else 1), i, FLAGS)
    }

    private fun broadcast(ctx: Context, action: String, alarmId: Long): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java)
            .setAction(action)
            .setData(Uri.parse("sleepnt://action/$alarmId/$action"))
            .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
        return PendingIntent.getBroadcast(ctx, 0, i, FLAGS)
    }

    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
}
