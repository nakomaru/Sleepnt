package app.sleepnt

import app.sleepnt.domain.*
import app.sleepnt.model.*
import org.junit.Assert.*
import org.junit.Test

class SessionMachineTest {
    private val min = 60_000L
    private val t0 = 1_000_000_000L

    private fun cfg(
        snooze: SnoozeConfig = SnoozeConfig(minutes = 5, maxCount = 2),
        wake: WakeCheckConfig = WakeCheckConfig(),
        ring: RingConfig = RingConfig(),
    ) = AlarmConfig(snooze = snooze, wakeCheck = wake, ring = ring)

    private fun start(m: SessionMachine) = m.fire(1, t0, t0)

    @Test fun `fire starts ringing and arms the ring timeout`() {
        val tr = start(SessionMachine(cfg()))
        assertEquals(Phase.RINGING, tr.state.phase)
        assertTrue(tr.effects.first() is Effect.StartRinging)
        assertTrue(tr.effects.any { it is Effect.SetTimer && it.kind == TimerKind.RING_TIMEOUT && it.at == t0 + 15 * min })
    }

    @Test fun `keep-ringing config arms no timeout`() {
        val tr = start(SessionMachine(cfg(ring = RingConfig(timeoutAction = TimeoutAction.KEEP_RINGING))))
        assertTrue(tr.effects.none { it is Effect.SetTimer })
        assertNull(tr.state.timer)
    }

    @Test fun `snooze up to the max then refuse`() {
        val m = SessionMachine(cfg())
        var s = start(m).state
        repeat(2) { i ->
            val sn = m.snooze(s, t0 + i * 10 * min)
            assertTrue(sn.accepted)
            assertEquals(Phase.SNOOZED, sn.state.phase)
            assertTrue(sn.effects.contains(Effect.StopRinging))
            val due = sn.state.timer!!
            assertEquals(TimerKind.SNOOZE_END, due.kind)
            s = m.timerFired(sn.state, TimerKind.SNOOZE_END, due.at).state
            assertEquals(Phase.RINGING, s.phase)
        }
        assertEquals(2, s.snoozeCount)
        assertFalse(m.canSnooze(s))
        val denied = m.snooze(s, t0)
        assertFalse(denied.accepted)
        assertEquals(s, denied.state)
    }

    @Test fun `escalation grows with snoozes and is passed to the ring effect`() {
        val m = SessionMachine(cfg())
        val s1 = m.snooze(start(m).state, t0).state
        val rung = m.timerFired(s1, TimerKind.SNOOZE_END, s1.timer!!.at)
        assertEquals(1, (rung.effects.first() as Effect.StartRinging).escalation)
    }

    @Test fun `no wake check - completing missions finishes the session`() {
        val m = SessionMachine(cfg())
        val tr = m.missionsCompleted(start(m).state, t0 + min)
        assertEquals(Phase.DONE, tr.state.phase)
        assertTrue(tr.effects.contains(Effect.Finish(Outcome.COMPLETED)))
        assertTrue(tr.effects.contains(Effect.StopRinging))
    }

    @Test fun `wake check happy path`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true, delayMinutes = 5, responseSeconds = 45)))
        var s = m.missionsCompleted(start(m).state, t0).state
        assertEquals(Phase.WAKE_WAIT, s.phase)
        assertEquals(TimerKind.WAKE_CHECK_DUE, s.timer!!.kind)
        assertEquals(t0 + 5 * min, s.timer!!.at)

        val prompt = m.timerFired(s, TimerKind.WAKE_CHECK_DUE, t0 + 5 * min)
        assertEquals(Phase.WAKE_PROMPT, prompt.state.phase)
        assertTrue(prompt.effects.contains(Effect.ShowWakeCheck))
        assertEquals(t0 + 5 * min + 45_000, prompt.state.timer!!.at)

        val ok = m.wakeCheckConfirmed(prompt.state, t0 + 5 * min + 10_000)
        assertEquals(Phase.DONE, ok.state.phase)
        assertTrue(ok.effects.contains(Effect.HideWakeCheck))
        assertTrue(ok.effects.contains(Effect.Finish(Outcome.COMPLETED)))
    }

    @Test fun `missed wake check re-rings, cannot snooze, and escalates`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true), snooze = SnoozeConfig(maxCount = 5)))
        val waiting = m.missionsCompleted(start(m).state, t0).state
        val prompt = m.timerFired(waiting, TimerKind.WAKE_CHECK_DUE, waiting.timer!!.at).state
        val rung = m.timerFired(prompt, TimerKind.WAKE_CHECK_EXPIRE, prompt.timer!!.at)

        assertEquals(Phase.RINGING, rung.state.phase)
        assertEquals(1, rung.state.wakeChecksMissed)
        assertEquals(Effect.HideWakeCheck, rung.effects.first())
        val ring = rung.effects.filterIsInstance<Effect.StartRinging>().single()
        assertEquals(1, ring.escalation)
        assertTrue(ring.missionsRequired)
        assertFalse("snooze must be blocked after a missed wake check", m.canSnooze(rung.state))
        assertFalse(m.snooze(rung.state, t0).accepted)
    }

    @Test fun `missions on re-ring can be switched off`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true, missionsOnReRing = false)))
        val w = m.missionsCompleted(start(m).state, t0).state
        val p = m.timerFired(w, TimerKind.WAKE_CHECK_DUE, w.timer!!.at).state
        val r = m.timerFired(p, TimerKind.WAKE_CHECK_EXPIRE, p.timer!!.at)
        assertFalse(r.effects.filterIsInstance<Effect.StartRinging>().single().missionsRequired)
    }

    @Test fun `multiple wake checks must all be passed`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true, checks = 2, delayMinutes = 3)))
        var s = m.missionsCompleted(start(m).state, t0).state
        s = m.timerFired(s, TimerKind.WAKE_CHECK_DUE, s.timer!!.at).state
        val first = m.wakeCheckConfirmed(s, t0 + 4 * min)
        assertEquals(Phase.WAKE_WAIT, first.state.phase)
        assertEquals(1, first.state.wakeChecksPassed)
        assertEquals(t0 + 7 * min, first.state.timer!!.at)
        s = m.timerFired(first.state, TimerKind.WAKE_CHECK_DUE, first.state.timer!!.at).state
        assertEquals(Phase.DONE, m.wakeCheckConfirmed(s, t0 + 8 * min).state.phase)
    }

    @Test fun `ring timeout pauses and retries, then gives up as missed`() {
        val m = SessionMachine(cfg(ring = RingConfig(timeoutMinutes = 10, retryMinutes = 5, maxRetries = 1)))
        var s = start(m).state
        val paused = m.timerFired(s, TimerKind.RING_TIMEOUT, s.timer!!.at)
        assertEquals(Phase.PAUSED, paused.state.phase)
        assertEquals(1, paused.state.retryCount)
        s = m.timerFired(paused.state, TimerKind.RETRY_END, paused.state.timer!!.at).state
        assertEquals(Phase.RINGING, s.phase)
        val gaveUp = m.timerFired(s, TimerKind.RING_TIMEOUT, s.timer!!.at)
        assertEquals(Phase.DONE, gaveUp.state.phase)
        assertTrue(gaveUp.effects.contains(Effect.Finish(Outcome.MISSED)))
    }

    @Test fun `oath bypass skips pending wake checks, from waiting or prompting`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true, checks = 3)))
        val waiting = m.missionsCompleted(start(m).state, t0).state
        val fromWaiting = m.wakeCheckBypassed(waiting)
        assertTrue(fromWaiting.accepted)
        assertEquals(Phase.DONE, fromWaiting.state.phase)
        assertTrue(fromWaiting.effects.contains(Effect.Finish(Outcome.COMPLETED)))
        assertTrue(fromWaiting.effects.contains(Effect.CancelTimer))

        val prompt = m.timerFired(waiting, TimerKind.WAKE_CHECK_DUE, waiting.timer!!.at).state
        val fromPrompt = m.wakeCheckBypassed(prompt)
        assertEquals(Phase.DONE, fromPrompt.state.phase)
        assertTrue("hides the prompt", fromPrompt.effects.contains(Effect.HideWakeCheck))
    }

    @Test fun `oath bypass is refused while ringing, or when the alarm disallows it`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true)))
        assertFalse(m.wakeCheckBypassed(start(m).state).accepted)

        val strict = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true, oathBypass = false)))
        val waiting = strict.missionsCompleted(start(strict).state, t0).state
        assertFalse(strict.wakeCheckBypassed(waiting).accepted)
    }

    @Test fun `stale timers and illegal events are ignored`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true)))
        val ringing = start(m).state
        assertFalse(m.timerFired(ringing, TimerKind.SNOOZE_END, t0).accepted)       // wrong timer for this phase
        assertFalse(m.wakeCheckConfirmed(ringing, t0).accepted)                      // not prompting
        val waiting = m.missionsCompleted(ringing, t0).state
        assertFalse(m.missionsCompleted(waiting, t0).accepted)                       // already done with missions
        assertFalse(m.snooze(waiting, t0).accepted)
    }

    @Test fun `state survives a JSON round trip (process death)`() {
        val m = SessionMachine(cfg(wake = WakeCheckConfig(enabled = true)))
        val s = m.snooze(start(m).state, t0).state
        val json = app.sleepnt.data.AppJson.encodeToString(SessionState.serializer(), s)
        assertEquals(s, app.sleepnt.data.AppJson.decodeFromString(SessionState.serializer(), json))
    }
}
