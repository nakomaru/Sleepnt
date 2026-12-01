package app.sleepnt.scheduling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.sleepnt.ServiceLocator
import app.sleepnt.ring.Notifications
import kotlinx.coroutines.launch

/** Runs [block] off the main thread while keeping the receiver alive (goAsync gives us ~10 s). */
private fun BroadcastReceiver.async(block: suspend () -> Unit) {
    val pending = goAsync()
    ServiceLocator.appScope.launch {
        try { block() } finally { pending.finish() }
    }
}

/** An AlarmManager wake-up: the alarm itself, or one of its internal timers. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ServiceLocator.init(context)
        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        val kind = runCatching { TriggerKind.valueOf(intent.getStringExtra(AlarmScheduler.EXTRA_KIND).orEmpty()) }.getOrNull()
        if (id < 0 || kind == null) return
        val at = intent.getLongExtra(AlarmScheduler.EXTRA_AT, System.currentTimeMillis())
        async { ServiceLocator.coordinator.onTrigger(id, kind, at) }
    }
}

/** Anything that invalidates scheduled alarms: reboot, app update, clock or time-zone change. */
class SystemEventReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ServiceLocator.init(context)
        val reboot = intent.action == Intent.ACTION_BOOT_COMPLETED
        val resume = reboot || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED
        async {
            // Only after a reboot is "the alarm time passed while we were off" a meaningful notion.
            val missed = ServiceLocator.controller.rescheduleAll(missedWithinMs = if (reboot) MISSED_GRACE_MS else 0)
            // A clock/zone change must re-arm timers but must not restart audio that is already playing.
            ServiceLocator.coordinator.restore(missed, resumeRinging = resume)
        }
    }

    private companion object {
        const val MISSED_GRACE_MS = 30 * 60_000L
    }
}

/** Buttons on notifications (wake-check confirm, snooze, skip-next …). */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ServiceLocator.init(context)
        val id = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        if (id < 0) return
        async {
            when (intent.action) {
                Notifications.ACTION_WAKE_OK -> ServiceLocator.coordinator.wakeCheckConfirmed(id)
                Notifications.ACTION_SNOOZE -> ServiceLocator.coordinator.snooze(id)
                Notifications.ACTION_SKIP -> {
                    ServiceLocator.controller.skipNext(id)
                    Notifications.cancelPreAlarm(context, id)
                }
                Notifications.ACTION_DISMISS_PRE -> Notifications.cancelPreAlarm(context, id)
            }
        }
    }
}
