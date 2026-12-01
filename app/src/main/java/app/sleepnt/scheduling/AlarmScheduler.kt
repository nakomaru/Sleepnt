package app.sleepnt.scheduling

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import app.sleepnt.MainActivity
import app.sleepnt.domain.TimerKind

/**
 * Every wake-up in the app is one of these. "Visible" kinds use `setAlarmClock`, which is exempt
 * from Doze/battery optimization, shows the system alarm icon and feeds the lock-screen "next
 * alarm" — right for things the *user* set. The rest are internal timers (pre-alarm nudge, wake
 * check, ring timeout) and use exact-while-idle alarms so they don't masquerade as the next alarm.
 */
enum class TriggerKind(val visibleAlarm: Boolean) {
    FIRE(true),
    PRE_ALARM(false),
    RING_TIMEOUT(false),
    SNOOZE_END(true),
    RETRY_END(true),
    WAKE_CHECK_DUE(false),
    WAKE_CHECK_EXPIRE(false);

    fun toTimerKind(): TimerKind? = when (this) {
        RING_TIMEOUT -> TimerKind.RING_TIMEOUT
        SNOOZE_END -> TimerKind.SNOOZE_END
        RETRY_END -> TimerKind.RETRY_END
        WAKE_CHECK_DUE -> TimerKind.WAKE_CHECK_DUE
        WAKE_CHECK_EXPIRE -> TimerKind.WAKE_CHECK_EXPIRE
        else -> null
    }

    companion object {
        fun of(k: TimerKind): TriggerKind = valueOf(k.name)
        val timers: List<TriggerKind> = values().filter { it.toTimerKind() != null }
    }
}

class AlarmScheduler(context: Context) {
    private val ctx = context.applicationContext
    private val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    private val prefs = ctx.getSharedPreferences("scheduled", Context.MODE_PRIVATE)

    fun schedule(alarmId: Long, kind: TriggerKind, atMillis: Long) {
        val pi = pendingIntent(alarmId, kind, atMillis)
        if (kind == TriggerKind.FIRE) prefs.edit().putLong(fireKey(alarmId), atMillis).apply()
        try {
            if (kind.visibleAlarm) {
                am.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, showIntent()), pi)
            } else if (canExact()) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
            }
        } catch (_: SecurityException) {
            // Exact-alarm permission revoked mid-flight: degrade to an inexact (but still Doze-piercing) alarm.
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, pi)
        }
    }

    fun cancel(alarmId: Long, kind: TriggerKind) {
        if (kind == TriggerKind.FIRE) prefs.edit().remove(fireKey(alarmId)).apply()
        am.cancel(pendingIntent(alarmId, kind, 0L))
    }

    fun cancelTimers(alarmId: Long) = TriggerKind.timers.forEach { cancel(alarmId, it) }

    /** The FIRE time we last armed for this alarm, used to detect alarms missed while powered off. */
    fun armedFireTime(alarmId: Long): Long? = prefs.getLong(fireKey(alarmId), -1L).takeIf { it > 0 }
    fun clearArmedFire(alarmId: Long) = prefs.edit().remove(fireKey(alarmId)).apply()

    fun canExact(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()

    private fun pendingIntent(alarmId: Long, kind: TriggerKind, at: Long): PendingIntent {
        val intent = Intent(ctx, AlarmReceiver::class.java)
            .setData(Uri.parse("sleepnt://alarm/$alarmId/${kind.name}")) // makes each (alarm, kind) a distinct PendingIntent
            .putExtra(EXTRA_ALARM_ID, alarmId)
            .putExtra(EXTRA_KIND, kind.name)
            .putExtra(EXTRA_AT, at)
        return PendingIntent.getBroadcast(ctx, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun showIntent(): PendingIntent = PendingIntent.getActivity(
        ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun fireKey(id: Long) = "fire_$id"

    companion object {
        const val EXTRA_ALARM_ID = "alarmId"
        const val EXTRA_KIND = "kind"
        const val EXTRA_AT = "at"
    }
}
