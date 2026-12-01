package app.sleepnt.android

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.sleepnt.data.AlarmRepository
import app.sleepnt.data.SleepntDatabase
import app.sleepnt.scheduling.AlarmController
import app.sleepnt.scheduling.AlarmScheduler
import app.sleepnt.scheduling.SessionCoordinator
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * A fully wired app (real Room, real AlarmManager shadow, real coordinator) with a clock the test controls.
 * Robolectric runs the genuine Android framework classes on the JVM, so this exercises the same code
 * paths a device would, minus audio/sensors/UI.
 */
class TestApp(startAt: ZonedDateTime = ZonedDateTime.of(2026, 3, 2, 6, 0, 0, 0, ZoneId.of("UTC"))) {
    val ctx: Application = ApplicationProvider.getApplicationContext()
    var nowMs: Long = startAt.toInstant().toEpochMilli()
    val db: SleepntDatabase = Room.inMemoryDatabaseBuilder(ctx, SleepntDatabase::class.java).allowMainThreadQueries().build()
    val repo = AlarmRepository(db)
    val scheduler = AlarmScheduler(ctx)
    val controller = AlarmController(repo, scheduler, clock = { nowMs }, zone = { ZoneId.of("UTC") })
    val coordinator = SessionCoordinator(ctx, repo, scheduler, controller, clock = { nowMs })
    val alarmManager: AlarmManager = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    init { ShadowAlarmManager.setCanScheduleExactAlarms(true) }

    fun advanceMinutes(m: Long) { nowMs += m * 60_000 }

    /** What's armed in AlarmManager right now: "<alarmId>/<KIND>" -> trigger time (ms). */
    fun armed(): Map<String, Long> = shadowOf(alarmManager).scheduledAlarms.associate {
        val data = shadowOf(it.operation).savedIntent.data!!
        data.pathSegments.joinToString("/") to it.triggerAtMs
    }

    /** Intents of every service start so far, oldest first (action suffix + alarm id). */
    fun startedServices(): List<Pair<String, Long>> {
        val shadow = shadowOf(ctx)
        val out = ArrayList<Pair<String, Long>>()
        while (true) {
            val i = shadow.nextStartedService ?: break
            out += (i.action.orEmpty().substringAfterLast('.')) to i.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1)
        }
        return out
    }

    fun close() { db.close() }
}
