package app.sleepnt.scheduling

import app.sleepnt.data.AlarmRepository
import app.sleepnt.domain.NextTrigger
import app.sleepnt.model.Alarm
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

/** Keeps AlarmManager in sync with what's in the database. Every alarm mutation goes through here. */
class AlarmController(
    private val repo: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
    private fun now(): ZonedDateTime = Instant.ofEpochMilli(clock()).atZone(zone())

    fun nextTrigger(alarm: Alarm): ZonedDateTime? = NextTrigger.compute(alarm, now())

    suspend fun save(alarm: Alarm): Long {
        val id = repo.save(alarm)
        reschedule(alarm.copy(id = id))
        return id
    }

    suspend fun setEnabled(id: Long, enabled: Boolean) {
        repo.setEnabled(id, enabled)
        // Re-enabling an alarm that had "skip next" set should start fresh.
        if (enabled) repo.setSkipDate(id, null)
        repo.getAlarm(id)?.let { reschedule(it) }
    }

    suspend fun delete(id: Long) {
        scheduler.cancel(id, TriggerKind.FIRE)
        scheduler.cancel(id, TriggerKind.PRE_ALARM)
        scheduler.cancelTimers(id)
        repo.deleteSession(id)
        repo.delete(id)
    }

    /** Ring a real, fully-configured alarm a few seconds from now (deleted when it finishes). */
    suspend fun scheduleTest(config: app.sleepnt.model.AlarmConfig, inMs: Long = 10_000): Long {
        val t = now().plusNanos(inMs * 1_000_000)
        val id = repo.save(Alarm(hour = t.hour, minute = t.minute, label = Alarm.TEST_LABEL, config = config))
        scheduler.schedule(id, TriggerKind.FIRE, clock() + inMs)
        return id
    }

    /** "Skip next": the upcoming occurrence is ignored, later ones still ring. */
    suspend fun skipNext(id: Long) {
        val alarm = repo.getAlarm(id) ?: return
        val next = nextTrigger(alarm.copy(skipDate = null)) ?: return
        if (!alarm.repeats) {
            // Skipping the only occurrence of a one-off just turns it off.
            setEnabled(id, false)
            return
        }
        repo.setSkipDate(id, next.toLocalDate())
        repo.getAlarm(id)?.let { reschedule(it) }
    }

    suspend fun clearSkip(id: Long) {
        repo.setSkipDate(id, null)
        repo.getAlarm(id)?.let { reschedule(it) }
    }

    /** (Re)arm FIRE and PRE_ALARM for one alarm. */
    suspend fun reschedule(alarm: Alarm) {
        scheduler.cancel(alarm.id, TriggerKind.FIRE)
        scheduler.cancel(alarm.id, TriggerKind.PRE_ALARM)
        val now = now()
        val next = NextTrigger.compute(alarm, now) ?: return
        scheduler.schedule(alarm.id, TriggerKind.FIRE, next.toInstant().toEpochMilli())
        val pre = alarm.config.preAlarm
        if (pre.enabled) {
            val at = NextTrigger.preAlarmAt(next, pre.minutesBefore)
            if (at.isAfter(now)) scheduler.schedule(alarm.id, TriggerKind.PRE_ALARM, at.toInstant().toEpochMilli())
        }
    }

    /** An alarm whose trigger time passed while the phone couldn't ring it. */
    data class Missed(val alarm: Alarm, val dueAt: Long)

    /**
     * Re-arm everything (boot, time/zone change, app update).
     * @return alarms whose trigger time passed while the phone was off/unreachable, still recent
     *   enough (within [missedWithinMs]) to be worth ringing for.
     */
    suspend fun rescheduleAll(missedWithinMs: Long = 0): List<Missed> {
        val now = clock()
        val missed = mutableListOf<Missed>()
        for (alarm in repo.getAlarms()) {
            // Read the remembered due time *before* reschedule() overwrites it with the next one.
            val armed = scheduler.armedFireTime(alarm.id)
            if (alarm.enabled && armed != null && armed <= now && now - armed <= missedWithinMs) missed += Missed(alarm, armed)
            reschedule(alarm)
        }
        return missed
    }
}
