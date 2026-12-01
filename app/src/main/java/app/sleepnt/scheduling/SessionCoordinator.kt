package app.sleepnt.scheduling

import android.content.Context
import app.sleepnt.data.AlarmRepository
import app.sleepnt.data.WakeLogEntity
import app.sleepnt.domain.Effect
import app.sleepnt.domain.Outcome
import app.sleepnt.domain.Phase
import app.sleepnt.domain.SessionMachine
import app.sleepnt.domain.SessionState
import app.sleepnt.domain.TimerKind
import app.sleepnt.domain.Transition
import app.sleepnt.model.Alarm
import java.time.Instant
import java.time.ZoneId
import app.sleepnt.ring.AlarmService
import app.sleepnt.ring.Notifications
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The single place where "something happened" (alarm time reached, user snoozed, timer fired …)
 * becomes "what the phone does". It loads the persisted [SessionState], asks the pure
 * [SessionMachine] for the transition, persists the result, then runs the effects.
 *
 * Everything is serialized behind one mutex, and the state lives in the database, so a UI tap and a
 * timer broadcast racing each other — or the process dying in between — can't corrupt a session.
 */
class SessionCoordinator(
    context: Context,
    private val repo: AlarmRepository,
    private val scheduler: AlarmScheduler,
    private val controller: AlarmController,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val ctx = context.applicationContext
    private val mutex = Mutex()

    // ── entry points ──

    suspend fun onTrigger(alarmId: Long, kind: TriggerKind, scheduledAt: Long) = mutex.withLock {
        when (kind) {
            TriggerKind.FIRE -> fire(alarmId, scheduledAt)
            TriggerKind.PRE_ALARM -> repo.getAlarm(alarmId)?.let { Notifications.showPreAlarm(ctx, it, scheduledAt) }
            else -> {
                val tk = kind.toTimerKind() ?: return@withLock
                withSession(alarmId) { alarm, s -> SessionMachine(alarm.config).timerFired(s, tk, clock()) }
            }
        }
    }

    /** @return true if the snooze was allowed. */
    suspend fun snooze(alarmId: Long): Boolean = mutex.withLock {
        withSession(alarmId) { alarm, s -> SessionMachine(alarm.config).snooze(s, clock()) }
    }

    suspend fun missionsCompleted(alarmId: Long): Boolean = mutex.withLock {
        withSession(alarmId) { alarm, s -> SessionMachine(alarm.config).missionsCompleted(s, clock()) }
    }

    suspend fun wakeCheckConfirmed(alarmId: Long): Boolean = mutex.withLock {
        withSession(alarmId) { alarm, s -> SessionMachine(alarm.config).wakeCheckConfirmed(s, clock()) }
    }

    /** The user swore the oath: skip the pending wake checks. */
    suspend fun wakeCheckBypassed(alarmId: Long): Boolean = mutex.withLock {
        withSession(alarmId) { alarm, s -> SessionMachine(alarm.config).wakeCheckBypassed(s) }
    }

    /** After reboot / app update: re-arm timers of in-flight sessions and resume ringing ones. */
    suspend fun restore(missed: List<AlarmController.Missed> = emptyList(), resumeRinging: Boolean = true) = mutex.withLock {
        val justFired = missed.map { it.alarm.id }.toSet()
        for (m in missed) fire(m.alarm.id, m.dueAt)
        val now = clock()
        for (s in repo.getSessions()) {
            if (s.alarmId in justFired) continue // fire() already started it
            val alarm = repo.getAlarm(s.alarmId)
            if (alarm == null) { repo.deleteSession(s.alarmId); continue }
            val timer = s.timer
            if (timer != null && timer.at > now) {
                scheduler.schedule(s.alarmId, TriggerKind.of(timer.kind), timer.at)
            } else if (timer != null) {
                apply(alarm, SessionMachine(alarm.config).timerFired(s, timer.kind, now))
                continue
            }
            if (!resumeRinging) continue
            if (s.phase == Phase.RINGING) AlarmService.startRing(ctx, s.alarmId)
            if (s.phase == Phase.WAKE_PROMPT) AlarmService.startWakeCheck(ctx, s.alarmId)
        }
    }

    // ── internals ──

    private suspend fun fire(alarmId: Long, scheduledAt: Long) {
        val alarm = repo.getAlarm(alarmId) ?: return
        // A stale PendingIntent for an alarm that has since been disabled must not ring.
        if (!alarm.enabled) return
        val now = clock()
        scheduler.clearArmedFire(alarmId)

        // Re-arm (repeating) or retire (one-off) *before* anything can go wrong while ringing.
        if (alarm.repeats) {
            controller.reschedule(alarm)
        } else {
            repo.setEnabled(alarmId, false)
            // rescheduleAll() after a reboot may already have armed tomorrow's occurrence of this one-off.
            scheduler.cancel(alarmId, TriggerKind.FIRE)
            scheduler.cancel(alarmId, TriggerKind.PRE_ALARM)
        }

        // A new firing replaces any stale session of the same alarm (e.g. yesterday's, still snoozed).
        repo.getSession(alarmId)?.let { scheduler.cancelTimers(alarmId) }
        apply(alarm, SessionMachine(alarm.config).fire(alarmId, scheduledAt, now))
    }

    private suspend fun withSession(alarmId: Long, step: (Alarm, SessionState) -> Transition): Boolean {
        val session = repo.getSession(alarmId) ?: return false
        val alarm = repo.getAlarm(alarmId)
        if (alarm == null) { repo.deleteSession(alarmId); AlarmService.stop(alarmId); return false }
        val tr = step(alarm, session)
        if (!tr.accepted) return false
        apply(alarm, tr)
        return true
    }

    private suspend fun apply(alarm: Alarm, tr: Transition) {
        val s = tr.state
        // Persist first: if we die while executing effects, restore() can finish the job.
        if (s.phase == Phase.DONE) repo.deleteSession(s.alarmId) else repo.putSession(s)

        // The state holds at most one timer, so clear the old ones before arming the new one.
        scheduler.cancelTimers(s.alarmId)

        // Stop-then-start (missed wake check -> ring again) must not race: the service's begin()
        // already tears down whatever it was doing, so a separate stop could only ever hurt.
        val restarting = tr.effects.any { it is Effect.StartRinging }
        for (e in tr.effects) when (e) {
            is Effect.StartRinging -> AlarmService.startRing(ctx, s.alarmId)
            Effect.StopRinging, Effect.HideWakeCheck -> if (!restarting) AlarmService.stop(s.alarmId)
            is Effect.SetTimer -> scheduler.schedule(s.alarmId, TriggerKind.of(e.kind), e.at)
            Effect.CancelTimer -> Unit // already cleared above
            Effect.ShowWakeCheck -> AlarmService.startWakeCheck(ctx, s.alarmId)
            is Effect.Finish -> {
                // Test alarms stay out of the history; they're deleted as soon as they finish.
                if (!alarm.isTest) log(alarm, s, e.outcome) else controller.delete(alarm.id)
            }
        }
    }

    private suspend fun log(alarm: Alarm, s: SessionState, outcome: Outcome) {
        repo.log(
            WakeLogEntity(
                alarmId = alarm.id, label = alarm.label, scheduledAt = s.scheduledAt, firedAt = s.firedAt,
                finishedAt = clock(), outcome = outcome.name, snoozes = s.snoozeCount, missedWakeChecks = s.wakeChecksMissed,
            ),
        )
    }
}
