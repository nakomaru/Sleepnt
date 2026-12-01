package app.sleepnt.domain

import app.sleepnt.model.AlarmConfig
import app.sleepnt.model.TimeoutAction
import kotlinx.serialization.Serializable

/**
 * The life of one alarm firing, from "it rang" to "the user is verifiably awake".
 *
 *   RINGING ──snooze──▶ SNOOZED ──timer──▶ RINGING
 *      │  ╲──ring timeout──▶ PAUSED ──timer──▶ RINGING     (or DONE/missed when retries run out)
 *      │
 *      └─missions done─▶ WAKE_WAIT ──timer──▶ WAKE_PROMPT ──pressed──▶ (WAKE_WAIT again | DONE ✔)
 *            (no wake check ⇒ DONE ✔)                  └──expired──▶ RINGING (no snooze allowed)
 *   WAKE_WAIT / WAKE_PROMPT ──oath bypass──▶ DONE ✔
 *
 * This class is pure: it never touches Android. The caller executes the returned [Effect]s and
 * persists the returned state, which is what lets a session survive process death and reboots.
 */
enum class Phase { RINGING, SNOOZED, PAUSED, WAKE_WAIT, WAKE_PROMPT, DONE }

enum class TimerKind { RING_TIMEOUT, SNOOZE_END, RETRY_END, WAKE_CHECK_DUE, WAKE_CHECK_EXPIRE }

enum class Outcome { COMPLETED, MISSED }

@Serializable
data class PendingTimer(val kind: TimerKind, val at: Long)

@Serializable
data class SessionState(
    val alarmId: Long,
    val scheduledAt: Long,
    val firedAt: Long,
    val phase: Phase,
    val snoozeCount: Int = 0,
    val retryCount: Int = 0,
    val wakeChecksPassed: Int = 0,
    val wakeChecksMissed: Int = 0,
    /** False only when a missed wake-check re-rings and the alarm is configured to not redo missions. */
    val missionsRequired: Boolean = true,
    val timer: PendingTimer? = null,
) {
    /** How much harder missions should be: grows with each snooze and each missed wake check. */
    val escalation: Int get() = snoozeCount + wakeChecksMissed
    val active: Boolean get() = phase != Phase.DONE
}

sealed interface Effect {
    data class StartRinging(val escalation: Int, val missionsRequired: Boolean) : Effect
    data object StopRinging : Effect
    data class SetTimer(val kind: TimerKind, val at: Long) : Effect
    data object CancelTimer : Effect
    data object ShowWakeCheck : Effect
    data object HideWakeCheck : Effect
    data class Finish(val outcome: Outcome) : Effect
}

/** [accepted] = false means the event was illegal in the current state and nothing changed. */
data class Transition(val state: SessionState, val effects: List<Effect> = emptyList(), val accepted: Boolean = true)

class SessionMachine(private val config: AlarmConfig) {

    fun fire(alarmId: Long, scheduledAt: Long, now: Long): Transition =
        startRinging(
            SessionState(alarmId = alarmId, scheduledAt = scheduledAt, firedAt = now, phase = Phase.RINGING),
            now,
        )

    fun canSnooze(s: SessionState): Boolean =
        s.phase == Phase.RINGING && s.missionsRequired &&
            SnoozePolicy.canSnooze(config.snooze, s.snoozeCount, afterMissedWakeCheck = s.wakeChecksMissed > 0)

    fun snooze(s: SessionState, now: Long): Transition {
        if (!canSnooze(s)) return rejected(s)
        val at = now + SnoozePolicy.nextMinutes(config.snooze, s.snoozeCount) * MINUTE
        val n = s.copy(phase = Phase.SNOOZED, snoozeCount = s.snoozeCount + 1, timer = PendingTimer(TimerKind.SNOOZE_END, at))
        return Transition(n, listOf(Effect.StopRinging, Effect.SetTimer(TimerKind.SNOOZE_END, at)))
    }

    /** The user finished every required mission (or there were none and they pressed dismiss). */
    fun missionsCompleted(s: SessionState, now: Long): Transition {
        if (s.phase != Phase.RINGING) return rejected(s)
        val wc = config.wakeCheck
        if (wc.enabled && wc.checks > 0) {
            val at = now + wc.delayMinutes * MINUTE
            val n = s.copy(phase = Phase.WAKE_WAIT, wakeChecksPassed = 0, timer = PendingTimer(TimerKind.WAKE_CHECK_DUE, at))
            return Transition(n, listOf(Effect.StopRinging, Effect.SetTimer(TimerKind.WAKE_CHECK_DUE, at)))
        }
        return done(s, Outcome.COMPLETED, listOf(Effect.StopRinging))
    }

    fun wakeCheckConfirmed(s: SessionState, now: Long): Transition {
        if (s.phase != Phase.WAKE_PROMPT) return rejected(s)
        val passed = s.wakeChecksPassed + 1
        if (passed >= config.wakeCheck.checks) {
            return done(s.copy(wakeChecksPassed = passed), Outcome.COMPLETED, listOf(Effect.HideWakeCheck, Effect.CancelTimer))
        }
        val at = now + config.wakeCheck.delayMinutes * MINUTE
        val n = s.copy(phase = Phase.WAKE_WAIT, wakeChecksPassed = passed, timer = PendingTimer(TimerKind.WAKE_CHECK_DUE, at))
        return Transition(n, listOf(Effect.HideWakeCheck, Effect.SetTimer(TimerKind.WAKE_CHECK_DUE, at)))
    }

    /** The user swore the oath: skip the remaining wake checks. Only meaningful while one is pending. */
    fun wakeCheckBypassed(s: SessionState): Transition {
        if (s.phase != Phase.WAKE_WAIT && s.phase != Phase.WAKE_PROMPT) return rejected(s)
        if (!config.wakeCheck.oathBypass) return rejected(s)
        return done(s, Outcome.COMPLETED, listOf(Effect.HideWakeCheck, Effect.CancelTimer))
    }

    /** A scheduled timer went off. A timer that doesn't match the current phase is stale and ignored. */
    fun timerFired(s: SessionState, kind: TimerKind, now: Long): Transition {
        val expected = s.timer?.kind
        if (expected != kind) return rejected(s)
        return when (kind) {
            TimerKind.SNOOZE_END, TimerKind.RETRY_END -> startRinging(s, now)

            TimerKind.RING_TIMEOUT -> ringTimeout(s, now)

            TimerKind.WAKE_CHECK_DUE -> {
                val at = now + config.wakeCheck.responseSeconds * SECOND
                val n = s.copy(phase = Phase.WAKE_PROMPT, timer = PendingTimer(TimerKind.WAKE_CHECK_EXPIRE, at))
                Transition(n, listOf(Effect.ShowWakeCheck, Effect.SetTimer(TimerKind.WAKE_CHECK_EXPIRE, at)))
            }

            TimerKind.WAKE_CHECK_EXPIRE -> {
                // Caught asleep again. Ring, without a way to snooze out of it.
                val n = s.copy(
                    wakeChecksMissed = s.wakeChecksMissed + 1,
                    wakeChecksPassed = 0,
                    missionsRequired = config.wakeCheck.missionsOnReRing,
                )
                val t = startRinging(n, now)
                t.copy(effects = listOf(Effect.HideWakeCheck) + t.effects)
            }
        }
    }

    // ── internals ──

    private fun startRinging(s: SessionState, now: Long): Transition {
        val effects = mutableListOf<Effect>(Effect.StartRinging(s.escalation, s.missionsRequired))
        val rc = config.ring
        var timer: PendingTimer? = null
        if (rc.timeoutAction != TimeoutAction.KEEP_RINGING && rc.timeoutMinutes > 0) {
            val at = now + rc.timeoutMinutes * MINUTE
            timer = PendingTimer(TimerKind.RING_TIMEOUT, at)
            effects += Effect.SetTimer(TimerKind.RING_TIMEOUT, at)
        } else {
            effects += Effect.CancelTimer
        }
        return Transition(s.copy(phase = Phase.RINGING, timer = timer), effects)
    }

    private fun ringTimeout(s: SessionState, now: Long): Transition {
        val rc = config.ring
        if (rc.timeoutAction == TimeoutAction.PAUSE_AND_RETRY && s.retryCount < rc.maxRetries) {
            val at = now + rc.retryMinutes * MINUTE
            val n = s.copy(phase = Phase.PAUSED, retryCount = s.retryCount + 1, timer = PendingTimer(TimerKind.RETRY_END, at))
            return Transition(n, listOf(Effect.StopRinging, Effect.SetTimer(TimerKind.RETRY_END, at)))
        }
        return done(s, Outcome.MISSED, listOf(Effect.StopRinging))
    }

    private fun done(s: SessionState, outcome: Outcome, pre: List<Effect>): Transition =
        Transition(s.copy(phase = Phase.DONE, timer = null), pre + Effect.Finish(outcome))

    private fun rejected(s: SessionState) = Transition(s, emptyList(), accepted = false)

    private companion object {
        const val SECOND = 1_000L
        const val MINUTE = 60_000L
    }
}
