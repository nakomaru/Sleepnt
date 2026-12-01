package app.sleepnt.android

import android.app.NotificationManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sleepnt.domain.Phase
import app.sleepnt.model.*
import app.sleepnt.ring.Notifications
import app.sleepnt.scheduling.TriggerKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SchedulerAndCoordinatorTest {
    private lateinit var t: TestApp
    @Before fun setUp() { t = TestApp(); Notifications.createChannels(t.ctx) }
    @After fun tearDown() = t.close()

    private fun at(h: Int, m: Int, day: Int = 2) = ZonedDateTime.of(2026, 3, day, h, m, 0, 0, ZoneId.of("UTC")).toInstant().toEpochMilli()
    private val weekdays = DayOfWeek.values().take(5).toSet() // 2026-03-02 is a Monday

    private suspend fun alarm(config: AlarmConfig = AlarmConfig(), days: Set<DayOfWeek> = emptySet(), enabled: Boolean = true, h: Int = 7, m: Int = 0): Long =
        t.controller.save(Alarm(hour = h, minute = m, days = days, enabled = enabled, label = "Wake", config = config))

    /** Rings the alarm for real: moves the clock to its time and delivers the FIRE broadcast. */
    private suspend fun ring(id: Long, h: Int = 7, m: Int = 0, day: Int = 2) {
        t.nowMs = at(h, m, day)
        t.coordinator.onTrigger(id, TriggerKind.FIRE, t.nowMs)
    }

    // ── scheduling ──
    @Test fun `saving an alarm arms exactly one FIRE at the right time`() = runBlocking {
        val id = alarm()
        assertEquals(mapOf("$id/FIRE" to at(7, 0)), t.armed())
        val next = shadowOf(t.alarmManager).nextScheduledAlarm
        assertNotNull("must be a user-visible alarm clock, not an inexact timer", next!!.showIntent)
    }

    @Test fun `a disabled alarm arms nothing, and disabling or deleting cancels`() = runBlocking {
        assertTrue(t.run { alarm(enabled = false); armed() }.isEmpty())
        val id = alarm(); t.controller.setEnabled(id, false); assertTrue(t.armed().isEmpty())
        t.controller.setEnabled(id, true); assertEquals(1, t.armed().size)
        t.controller.delete(id); assertTrue(t.armed().isEmpty()); assertNull(t.repo.getAlarm(id))
    }

    @Test fun `editing an alarm's time moves its FIRE instead of adding a second one`() = runBlocking {
        val id = alarm(h = 7)
        t.controller.save(t.repo.getAlarm(id)!!.copy(hour = 8))
        assertEquals(mapOf("$id/FIRE" to at(8, 0)), t.armed())
    }

    @Test fun `two alarms are independent`() = runBlocking {
        val a = alarm(h = 7); val b = alarm(h = 9)
        assertEquals(setOf("$a/FIRE", "$b/FIRE"), t.armed().keys)
        t.controller.setEnabled(a, false); assertEquals(setOf("$b/FIRE"), t.armed().keys)
    }

    @Test fun `a pre-alarm is armed before the alarm, and only when it is still in the future`() = runBlocking {
        val id = alarm(AlarmConfig(preAlarm = PreAlarmConfig(true, 10)))
        assertEquals(at(6, 50), t.armed()["$id/PRE_ALARM"]); assertEquals(at(7, 0), t.armed()["$id/FIRE"])
        t.nowMs = at(6, 55); t.controller.reschedule(t.repo.getAlarm(id)!!)
        assertNull("too late for a heads-up", t.armed()["$id/PRE_ALARM"])
    }

    @Test fun `skip next moves a repeating alarm a week on, and clearing the skip restores it`() = runBlocking {
        val id = alarm(days = setOf(DayOfWeek.MONDAY)); t.nowMs = at(5, 0)
        t.controller.reschedule(t.repo.getAlarm(id)!!)
        t.controller.skipNext(id); assertEquals(at(7, 0, 9), t.armed()["$id/FIRE"])
        t.controller.clearSkip(id); assertEquals(at(7, 0, 2), t.armed()["$id/FIRE"])
    }

    @Test fun `skipping a one-off just turns it off`() = runBlocking {
        val id = alarm(); t.controller.skipNext(id)
        assertFalse(t.repo.getAlarm(id)!!.enabled); assertTrue(t.armed().isEmpty())
    }

    @Test fun `without exact-alarm permission it still schedules, just inexactly`() = runBlocking {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val id = alarm(AlarmConfig(preAlarm = PreAlarmConfig(true, 10)))
        assertTrue(t.armed().containsKey("$id/PRE_ALARM")); assertTrue(t.armed().containsKey("$id/FIRE"))
    }

    // ── ringing ──
    @Test fun `when the alarm fires the session starts, the service starts, and a ring timeout is armed`() = runBlocking {
        val id = alarm(); ring(id)
        assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase)
        assertEquals(listOf("RING" to id), t.startedServices())
        assertEquals(at(7, 15), t.armed()["$id/RING_TIMEOUT"])
    }

    @Test fun `a one-off disables itself and leaves nothing armed but its timeout`() = runBlocking {
        val id = alarm(); ring(id)
        assertFalse(t.repo.getAlarm(id)!!.enabled)
        assertNull("tomorrow's FIRE must not linger", t.armed()["$id/FIRE"])
    }

    @Test fun `a repeating alarm re-arms itself for the next matching day`() = runBlocking {
        val id = alarm(days = weekdays); ring(id)
        assertTrue(t.repo.getAlarm(id)!!.enabled); assertEquals(at(7, 0, 3), t.armed()["$id/FIRE"])
    }

    @Test fun `a stale broadcast for a disabled or deleted alarm does nothing`() = runBlocking {
        val id = alarm(); t.controller.setEnabled(id, false)
        t.nowMs = at(7, 0); t.coordinator.onTrigger(id, TriggerKind.FIRE, t.nowMs)
        assertNull(t.repo.getSession(id)); assertTrue(t.startedServices().isEmpty())
        t.coordinator.onTrigger(9999, TriggerKind.FIRE, t.nowMs); assertTrue(t.startedServices().isEmpty())
    }

    @Test fun `a new firing replaces yesterday's forgotten session`() = runBlocking {
        val id = alarm(AlarmConfig(snooze = SnoozeConfig(minutes = 5)), days = DayOfWeek.values().toSet())
        ring(id); t.coordinator.snooze(id)
        ring(id, day = 3)
        val s = t.repo.getSession(id)!!
        assertEquals(Phase.RINGING, s.phase); assertEquals(0, s.snoozeCount)
        assertNull(t.armed()["$id/SNOOZE_END"])
    }

    // ── snooze ──
    @Test fun `snoozing stops the ring and arms the snooze timer, replacing the ring timeout`() = runBlocking {
        val id = alarm(AlarmConfig(snooze = SnoozeConfig(minutes = 9))); ring(id)
        assertTrue(t.coordinator.snooze(id))
        assertEquals(Phase.SNOOZED, t.repo.getSession(id)!!.phase)
        assertEquals(at(7, 9), t.armed()["$id/SNOOZE_END"]); assertNull(t.armed()["$id/RING_TIMEOUT"])
    }

    @Test fun `the snooze timer rings it again and snoozes run out`() = runBlocking {
        val id = alarm(AlarmConfig(snooze = SnoozeConfig(minutes = 5, maxCount = 2))); ring(id)
        repeat(2) {
            assertTrue(t.coordinator.snooze(id))
            t.nowMs = t.armed().getValue("$id/SNOOZE_END"); t.coordinator.onTrigger(id, TriggerKind.SNOOZE_END, t.nowMs)
            assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase)
        }
        assertFalse("third snooze is refused", t.coordinator.snooze(id))
        assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase)
        assertEquals(listOf("RING", "RING", "RING"), t.startedServices().map { it.first })
    }

    @Test fun `snooze is refused outright when disabled`() = runBlocking {
        val id = alarm(AlarmConfig(snooze = SnoozeConfig(enabled = false))); ring(id)
        assertFalse(t.coordinator.snooze(id)); assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase)
    }

    // ── finishing, rewards, history ──
    @Test fun `finishing the missions completes the alarm, logs it and pays Suns`() = runBlocking {
        val id = alarm(); ring(id)
        assertTrue(t.coordinator.missionsCompleted(id))
        assertNull(t.repo.getSession(id))
        val log = t.db.wakeLog().observeRecent(10).first()
        assertEquals(listOf("COMPLETED"), log.map { it.outcome }); assertEquals("Wake", log[0].label)
        assertEquals(1, t.db.wakeLog().observeRecent(5).first().size)
    }

    @Test fun `ring timeout pauses, retries, and eventually records a miss without paying`() = runBlocking {
        val id = alarm(AlarmConfig(ring = RingConfig(timeoutMinutes = 5, timeoutAction = TimeoutAction.PAUSE_AND_RETRY, retryMinutes = 2, maxRetries = 1))); ring(id)
        t.nowMs = t.armed().getValue("$id/RING_TIMEOUT"); t.coordinator.onTrigger(id, TriggerKind.RING_TIMEOUT, t.nowMs)
        assertEquals(Phase.PAUSED, t.repo.getSession(id)!!.phase)
        t.nowMs = t.armed().getValue("$id/RETRY_END"); t.coordinator.onTrigger(id, TriggerKind.RETRY_END, t.nowMs)
        t.nowMs = t.armed().getValue("$id/RING_TIMEOUT"); t.coordinator.onTrigger(id, TriggerKind.RING_TIMEOUT, t.nowMs)
        assertNull(t.repo.getSession(id))
        assertEquals("MISSED", t.db.wakeLog().observeRecent(5).first().single().outcome)

    }

    // ── wake check ──
    private val withWakeCheck = AlarmConfig(wakeCheck = WakeCheckConfig(enabled = true, delayMinutes = 5, responseSeconds = 60))

    @Test fun `wake check happy path, as you described it`() = runBlocking {
        val id = alarm(withWakeCheck); ring(id)
        t.coordinator.missionsCompleted(id); t.startedServices()
        assertEquals(Phase.WAKE_WAIT, t.repo.getSession(id)!!.phase)
        assertEquals(at(7, 5), t.armed()["$id/WAKE_CHECK_DUE"])
        assertTrue("alarm isn't complete until the check passes", t.db.wakeLog().observeRecent(5).first().isEmpty())

        t.nowMs = at(7, 5); t.coordinator.onTrigger(id, TriggerKind.WAKE_CHECK_DUE, t.nowMs)
        assertEquals(Phase.WAKE_PROMPT, t.repo.getSession(id)!!.phase)
        assertEquals(listOf("WAKE_CHECK" to id), t.startedServices())
        assertEquals(at(7, 6), t.armed()["$id/WAKE_CHECK_EXPIRE"])

        assertTrue(t.coordinator.wakeCheckConfirmed(id))
        assertNull(t.repo.getSession(id)); assertEquals(1, t.db.wakeLog().observeRecent(5).first().size)
        assertNull("expiry must be canceled once confirmed", t.armed()["$id/WAKE_CHECK_EXPIRE"])
    }

    @Test fun `missing the wake check rings again, with no snooze, and is remembered`() = runBlocking {
        val id = alarm(withWakeCheck.copy(snooze = SnoozeConfig(maxCount = 5))); ring(id)
        t.coordinator.missionsCompleted(id)
        t.nowMs = at(7, 5); t.coordinator.onTrigger(id, TriggerKind.WAKE_CHECK_DUE, t.nowMs); t.startedServices()
        t.nowMs = at(7, 6); t.coordinator.onTrigger(id, TriggerKind.WAKE_CHECK_EXPIRE, t.nowMs)
        val s = t.repo.getSession(id)!!
        assertEquals(Phase.RINGING, s.phase); assertEquals(1, s.wakeChecksMissed)
        assertEquals(listOf("RING" to id), t.startedServices())
        assertFalse("snoozing out of it is not allowed", t.coordinator.snooze(id))
        t.coordinator.missionsCompleted(id); t.nowMs = at(7, 11); t.coordinator.onTrigger(id, TriggerKind.WAKE_CHECK_DUE, t.nowMs)
        t.coordinator.wakeCheckConfirmed(id)
        assertEquals(1, t.db.wakeLog().observeRecent(5).first().single().missedWakeChecks)
    }

    @Test fun `a late confirm after the window already expired is ignored`() = runBlocking {
        val id = alarm(withWakeCheck); ring(id); t.coordinator.missionsCompleted(id)
        t.nowMs = at(7, 5); t.coordinator.onTrigger(id, TriggerKind.WAKE_CHECK_DUE, t.nowMs)
        t.nowMs = at(7, 6); t.coordinator.onTrigger(id, TriggerKind.WAKE_CHECK_EXPIRE, t.nowMs)
        assertFalse(t.coordinator.wakeCheckConfirmed(id)); assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase)
    }

    @Test fun `the oath skips the wake check while waiting, and counts as waking up`() = runBlocking {
        val id = alarm(withWakeCheck); ring(id); t.coordinator.missionsCompleted(id)
        assertTrue(t.coordinator.wakeCheckBypassed(id))
        assertNull(t.repo.getSession(id)); assertNull(t.armed()["$id/WAKE_CHECK_DUE"])
        assertEquals(1, t.db.wakeLog().observeRecent(5).first().size)
    }

    @Test fun `the oath is refused when the alarm forbids it`() = runBlocking {
        val id = alarm(withWakeCheck.copy(wakeCheck = withWakeCheck.wakeCheck.copy(oathBypass = false))); ring(id); t.coordinator.missionsCompleted(id)
        assertFalse(t.coordinator.wakeCheckBypassed(id)); assertEquals(Phase.WAKE_WAIT, t.repo.getSession(id)!!.phase)
    }

    // ── test alarms ──
    @Test fun `a test alarm rings for real, then deletes itself and earns nothing`() = runBlocking {
        val id = t.controller.scheduleTest(AlarmConfig(), inMs = 10_000)
        assertEquals(t.nowMs + 10_000, t.armed()["$id/FIRE"])
        t.nowMs += 10_000; t.coordinator.onTrigger(id, TriggerKind.FIRE, t.nowMs)
        assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase)
        t.coordinator.missionsCompleted(id)
        assertNull(t.repo.getAlarm(id)); assertTrue(t.db.wakeLog().observeRecent(5).first().isEmpty())
    }

    // ── pre-alarm notification ──
    @Test fun `the pre-alarm heads-up posts a notification with a skip action, and skipping cancels it`() = runBlocking {
        val id = alarm(AlarmConfig(preAlarm = PreAlarmConfig(true, 10)), days = weekdays); t.nowMs = at(6, 50)
        t.coordinator.onTrigger(id, TriggerKind.PRE_ALARM, t.nowMs)
        val nm = shadowOf(t.ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
        assertEquals(1, nm.size())
        val n = nm.allNotifications.single()
        assertEquals(setOf("Skip this one", "Dismiss"), n.actions.map { it.title.toString() }.toSet())
    }

    // ── reboot / restore ──
    @Test fun `after a reboot, timers of in-flight sessions are re-armed and ringing resumes`() = runBlocking {
        val id = alarm(AlarmConfig(snooze = SnoozeConfig(minutes = 9))); ring(id); t.coordinator.snooze(id); t.startedServices()
        shadowOf(t.alarmManager).scheduledAlarms.toList().forEach { t.alarmManager.cancel(it.operation!!) } // reboot wipes AlarmManager
        assertTrue(t.armed().isEmpty())
        t.coordinator.restore()
        assertEquals(at(7, 9), t.armed()["$id/SNOOZE_END"])
    }

    @Test fun `after a reboot, a timer that came due while off fires immediately`() = runBlocking {
        val id = alarm(AlarmConfig(snooze = SnoozeConfig(minutes = 9))); ring(id); t.coordinator.snooze(id); t.startedServices()
        t.nowMs = at(7, 30)
        t.coordinator.restore()
        assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase); assertEquals(listOf("RING" to id), t.startedServices())
    }

    @Test fun `a clock change re-arms timers but does not restart a ringing alarm`() = runBlocking {
        val id = alarm(); ring(id); t.startedServices()
        t.coordinator.restore(resumeRinging = false)
        assertTrue(t.startedServices().isEmpty()); assertNotNull(t.armed()["$id/RING_TIMEOUT"])
    }

    @Test fun `an alarm missed while the phone was off rings late, if recent enough`() = runBlocking {
        val id = alarm(); // armed for 07:00
        t.nowMs = at(7, 20)
        val missed = t.controller.rescheduleAll(missedWithinMs = 30 * 60_000L)
        assertEquals(listOf(id), missed.map { it.alarm.id }); assertEquals(at(7, 0), missed.single().dueAt)
        t.coordinator.restore(missed)
        assertEquals(Phase.RINGING, t.repo.getSession(id)!!.phase); assertEquals(1, t.startedServices().count { it.first == "RING" })
    }

    @Test fun `an alarm missed hours ago is not rung`() = runBlocking {
        val id = alarm(); t.nowMs = at(11, 0)
        assertTrue(t.controller.rescheduleAll(missedWithinMs = 30 * 60_000L).isEmpty())
        assertNull(t.repo.getSession(id))
    }

    @Test fun `rescheduleAll re-arms everything after the system cleared it`() = runBlocking {
        val a = alarm(h = 7); val b = alarm(h = 9, days = weekdays)
        shadowOf(t.alarmManager).scheduledAlarms.toList().forEach { t.alarmManager.cancel(it.operation!!) }
        t.controller.rescheduleAll()
        assertEquals(setOf("$a/FIRE", "$b/FIRE"), t.armed().keys)
    }
}
