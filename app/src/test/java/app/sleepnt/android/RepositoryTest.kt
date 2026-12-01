package app.sleepnt.android

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.sleepnt.data.AlarmEntity
import app.sleepnt.data.WakeLogEntity
import app.sleepnt.domain.Phase
import app.sleepnt.domain.SessionState
import app.sleepnt.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class RepositoryTest {
    private lateinit var t: TestApp
    @Before fun setUp() { t = TestApp() }
    @After fun tearDown() = t.close()

    private val everything = AlarmConfig(
        sound = SoundConfig(SoundMode.CUSTOM, listOf(Track("file:///x/a.mp3", "A"), Track("content://media/1", "B")), shuffle = true),
        volume = VolumeConfig(targetPercent = 55, rampSeconds = 90, forceSpeaker = true),
        vibration = VibrationConfig(VibrationPattern.HEARTBEAT, ramp = false),
        snooze = SnoozeConfig(minutes = 4, maxCount = 2, shrinkMinutes = 1, challenge = MissionStep(MathMission(1), 2, 1)),
        missions = MissionPlan(
            steps = MissionType.values().map { MissionStep(defaultMission(it), 2, 2, 4) } + GameId.values().map { MissionStep(GameMission(it, speed = 5, variant = 1)) },
            mode = PlanMode.SHUFFLE, escalate = false, fallbackAfterMinutes = 9,
        ),
        wakeCheck = WakeCheckConfig(enabled = true, delayMinutes = 7, checks = 2, oathBypass = false),
        preAlarm = PreAlarmConfig(true, 12),
        ring = RingConfig(timeoutMinutes = 21, timeoutAction = TimeoutAction.STOP),
        guard = GuardConfig(45, oathBypass = false),
        oath = OathConfig(words = 20, minSimilarityPercent = 85),
    )

    @Test fun `an alarm survives the database exactly, config and all`() = runBlocking {
        val a = Alarm(hour = 6, minute = 45, days = setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY, DayOfWeek.SUNDAY), label = "Gym", skipDate = LocalDate.of(2026, 3, 9), config = everything)
        val id = t.repo.save(a)
        assertTrue(id > 0)
        assertEquals(a.copy(id = id), t.repo.getAlarm(id))
    }

    @Test fun `dated alarms keep their date and one-shots have no days`() = runBlocking {
        val id = t.repo.save(Alarm(hour = 9, minute = 0, date = LocalDate.of(2027, 1, 5)))
        val back = t.repo.getAlarm(id)!!
        assertEquals(LocalDate.of(2027, 1, 5), back.date); assertTrue(back.days.isEmpty()); assertFalse(back.repeats)
    }

    @Test fun `a corrupt config never makes an alarm vanish, it falls back to defaults`() = runBlocking {
        val id = t.db.alarms().upsert(AlarmEntity(hour = 7, minute = 0, daysMask = 0, date = null, enabled = true, label = "x", skipDate = null, configJson = "{not json"))
        val a = t.repo.getAlarm(id)!!
        assertEquals(AlarmConfig(), a.config); assertEquals("x", a.label)
    }

    @Test fun `saving with an existing id replaces, listing is ordered by time, delete removes`() = runBlocking {
        val late = t.repo.save(Alarm(hour = 22, minute = 0)); val early = t.repo.save(Alarm(hour = 5, minute = 30))
        assertEquals(listOf(early, late), t.repo.getAlarms().map { it.id })
        t.repo.save(Alarm(id = late, hour = 4, minute = 0, label = "moved"))
        assertEquals(listOf(late, early), t.repo.getAlarms().map { it.id }); assertEquals("moved", t.repo.getAlarm(late)!!.label)
        t.repo.delete(early); assertNull(t.repo.getAlarm(early)); assertEquals(1, t.repo.getAlarms().size)
    }

    @Test fun `observing alarms emits the current list`() = runBlocking {
        t.repo.save(Alarm(hour = 7, minute = 0, label = "a"))
        assertEquals(listOf("a"), t.repo.observeAlarms().first().map { it.label })
    }

    @Test fun `sessions persist, update and delete, and a damaged row is ignored`() = runBlocking {
        val s = SessionState(alarmId = 3, scheduledAt = 10, firedAt = 11, phase = Phase.SNOOZED, snoozeCount = 2)
        t.repo.putSession(s); assertEquals(s, t.repo.getSession(3))
        t.repo.putSession(s.copy(phase = Phase.RINGING)); assertEquals(Phase.RINGING, t.repo.getSession(3)!!.phase)
        assertEquals(s.copy(phase = Phase.RINGING), t.repo.observeSession(3).first())
        t.db.sessions().upsert(app.sleepnt.data.SessionEntity(9, "garbage"))
        assertEquals(listOf(3L), t.repo.getSessions().map { it.alarmId })
        t.repo.deleteSession(3); assertNull(t.repo.getSession(3))
    }

    @Test fun `the wake log records newest first and can be cleared`() = runBlocking {
        for (i in 1..3) t.repo.log(WakeLogEntity(alarmId = 1, label = "L$i", scheduledAt = 0, firedAt = i * 1000L, finishedAt = i * 1000L + 5, outcome = "COMPLETED", snoozes = 0, missedWakeChecks = 0))
        assertEquals(listOf("L3", "L2", "L1"), t.repo.observeLog().first().map { it.label })
        t.repo.clearLog(); assertTrue(t.repo.observeLog().first().isEmpty())
    }
}
