package app.sleepnt

import app.sleepnt.domain.Guard
import app.sleepnt.domain.NextTrigger
import app.sleepnt.domain.SnoozePolicy
import app.sleepnt.domain.VolumeMath
import app.sleepnt.model.Alarm
import app.sleepnt.model.AlarmConfig
import app.sleepnt.model.GuardConfig
import app.sleepnt.model.SnoozeConfig
import org.junit.Assert.*
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class SchedulingTest {
    private val ny = ZoneId.of("America/New_York")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId = ny) = ZonedDateTime.of(y, m, d, h, min, 0, 0, zone)

    @Test fun `one-shot rings later today if time is ahead`() {
        val a = Alarm(hour = 7, minute = 30)
        assertEquals(at(2026, 3, 2, 7, 30), NextTrigger.compute(a, at(2026, 3, 2, 6, 0)))
    }

    @Test fun `one-shot rolls to tomorrow if time has passed or is exactly now`() {
        val a = Alarm(hour = 7, minute = 30)
        assertEquals(at(2026, 3, 3, 7, 30), NextTrigger.compute(a, at(2026, 3, 2, 8, 0)))
        assertEquals(at(2026, 3, 3, 7, 30), NextTrigger.compute(a, at(2026, 3, 2, 7, 30)))
    }

    @Test fun `weekday repeat skips the weekend`() {
        val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        val a = Alarm(hour = 6, minute = 0, days = weekdays)
        // Friday 2026-03-06 10:00 -> next is Monday 2026-03-09
        assertEquals(at(2026, 3, 9, 6, 0), NextTrigger.compute(a, at(2026, 3, 6, 10, 0)))
    }

    @Test fun `skip next moves to the following occurrence`() {
        val a = Alarm(hour = 6, minute = 0, days = setOf(DayOfWeek.MONDAY), skipDate = LocalDate.of(2026, 3, 9))
        assertEquals(at(2026, 3, 16, 6, 0), NextTrigger.compute(a, at(2026, 3, 6, 10, 0)))
    }

    @Test fun `dated alarm fires once and is null afterwards`() {
        val a = Alarm(hour = 9, minute = 0, date = LocalDate.of(2026, 5, 1))
        assertEquals(at(2026, 5, 1, 9, 0), NextTrigger.compute(a, at(2026, 4, 1, 0, 0)))
        assertNull(NextTrigger.compute(a, at(2026, 5, 1, 9, 1)))
    }

    @Test fun `disabled alarm never fires`() {
        assertNull(NextTrigger.compute(Alarm(hour = 7, minute = 0, enabled = false), at(2026, 3, 2, 6, 0)))
    }

    @Test fun `spring forward gap - 02-30 still rings once, shifted to 03-30`() {
        // 2026-03-08 02:30 does not exist in New York.
        val a = Alarm(hour = 2, minute = 30, days = setOf(DayOfWeek.SUNDAY))
        val next = NextTrigger.compute(a, at(2026, 3, 7, 12, 0))!!
        assertEquals(LocalDate.of(2026, 3, 8), next.toLocalDate())
        assertEquals(3, next.hour); assertEquals(30, next.minute)
    }

    @Test fun `fall back overlap - rings at the first 01-30 only`() {
        val a = Alarm(hour = 1, minute = 30, days = setOf(DayOfWeek.SUNDAY))
        val first = NextTrigger.compute(a, at(2026, 11, 1, 0, 0))!!
        assertEquals(java.time.ZoneOffset.ofHours(-4), first.offset)
        // right after it fired, the next one is a week later, not the repeated 01:30 EST
        val after = NextTrigger.compute(a, first)!!
        assertEquals(LocalDate.of(2026, 11, 8), after.toLocalDate())
    }

    @Test fun `snooze policy honors max count and shrink`() {
        val c = SnoozeConfig(minutes = 9, maxCount = 3, shrinkMinutes = 3)
        assertTrue(SnoozePolicy.canSnooze(c, 0)); assertTrue(SnoozePolicy.canSnooze(c, 2))
        assertFalse(SnoozePolicy.canSnooze(c, 3))
        assertEquals(listOf(9, 6, 3), (0..2).map { SnoozePolicy.nextMinutes(c, it) })
        assertEquals(1, SnoozePolicy.nextMinutes(c, 10)) // floor
        assertEquals(1, SnoozePolicy.remaining(c, 2))
        assertNull(SnoozePolicy.remaining(c.copy(unlimited = true), 99))
        assertFalse(SnoozePolicy.canSnooze(c, 0, afterMissedWakeCheck = true))
        assertFalse(SnoozePolicy.canSnooze(c.copy(enabled = false), 0))
    }

    @Test fun `guard window`() {
        val a = Alarm(hour = 7, minute = 0, config = AlarmConfig(guard = GuardConfig(minutes = 30)))
        assertFalse(Guard.isGuarded(a, at(2026, 3, 2, 6, 0)))
        assertTrue(Guard.isGuarded(a, at(2026, 3, 2, 6, 31)))
        assertFalse("guard off", Guard.isGuarded(a.copy(config = AlarmConfig(guard = GuardConfig(minutes = 0))), at(2026, 3, 2, 6, 59)))
        assertFalse("disabled alarms need no guard", Guard.isGuarded(a.copy(enabled = false), at(2026, 3, 2, 6, 59)))
    }

    @Test fun `ramp is monotonic, starts at start gain and ends at 1`() {
        val ms = (0..30).map { VolumeMath.rampGain(it * 1000L, 30_000, 0.05f) }
        assertEquals(0.05f, ms.first(), 1e-6f)
        assertEquals(1f, ms.last(), 1e-6f)
        assertEquals(ms, ms.sorted())
        assertEquals(1f, VolumeMath.rampGain(0, 0, 0.1f), 0f) // ramp disabled
    }

    @Test fun `stream index never maps a non-zero target to zero`() {
        assertEquals(1, VolumeMath.streamIndex(1, 7))
        assertEquals(7, VolumeMath.streamIndex(100, 7))
        assertEquals(6, VolumeMath.streamIndex(80, 7))
        assertEquals(0, VolumeMath.streamIndex(0, 7))
    }
}
