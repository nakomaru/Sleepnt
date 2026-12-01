package app.sleepnt.domain

import app.sleepnt.model.Alarm
import app.sleepnt.model.SnoozeConfig
import java.time.LocalTime
import java.time.ZonedDateTime
import kotlin.math.max

object NextTrigger {
    /**
     * The next time [alarm] should ring strictly after [now], or null if it never will
     * (disabled, or a dated alarm that is in the past / skipped).
     *
     * DST: `ZonedDateTime.of` resolves a non-existent local time (spring-forward gap) by shifting
     * forward, and an ambiguous one (fall-back overlap) to the earlier offset, so an 02:30 alarm
     * still rings exactly once on both transition days.
     */
    fun compute(alarm: Alarm, now: ZonedDateTime): ZonedDateTime? {
        if (!alarm.enabled) return null
        val zone = now.zone
        val time = LocalTime.of(alarm.hour, alarm.minute)
        val today = now.toLocalDate()

        alarm.date?.let { d ->
            if (d == alarm.skipDate) return null
            val cand = ZonedDateTime.of(d, time, zone)
            return cand.takeIf { it.isAfter(now) }
        }

        // 15 days covers "weekly, with this week's occurrence skipped".
        for (offset in 0L..14L) {
            val day = today.plusDays(offset)
            if (alarm.days.isNotEmpty() && day.dayOfWeek !in alarm.days) continue
            if (day == alarm.skipDate) continue
            val cand = ZonedDateTime.of(day, time, zone)
            if (cand.isAfter(now)) return cand
        }
        return null
    }

    fun preAlarmAt(trigger: ZonedDateTime, minutesBefore: Int): ZonedDateTime = trigger.minusMinutes(minutesBefore.toLong())
}

object SnoozePolicy {
    /** [taken] = snoozes already used in this session. [afterMissedWakeCheck] forbids snoozing. */
    fun canSnooze(cfg: SnoozeConfig, taken: Int, afterMissedWakeCheck: Boolean = false): Boolean =
        cfg.enabled && !afterMissedWakeCheck && (cfg.unlimited || taken < cfg.maxCount)

    /** Length of the next snooze given [taken] snoozes already used. */
    fun nextMinutes(cfg: SnoozeConfig, taken: Int): Int = max(1, cfg.minutes - cfg.shrinkMinutes * taken)

    /** How many snoozes are left, or null if unlimited. */
    fun remaining(cfg: SnoozeConfig, taken: Int): Int? =
        if (!cfg.enabled) 0 else if (cfg.unlimited) null else max(0, cfg.maxCount - taken)
}

object Guard {
    /** True if the alarm is inside its guard window: it can't be edited, disabled or deleted. */
    fun isGuarded(alarm: Alarm, now: ZonedDateTime): Boolean {
        val minutes = alarm.config.guard.minutes
        if (minutes <= 0) return false
        val next = NextTrigger.compute(alarm, now) ?: return false
        return !now.plusMinutes(minutes.toLong()).isBefore(next)
    }
}

object VolumeMath {
    /**
     * Gain (0..1) applied to the player while fading in. Quadratic curve: loudness is perceived
     * roughly logarithmically, so a linear fade sounds like it jumps early.
     */
    fun rampGain(elapsedMs: Long, rampMs: Long, startGain: Float): Float {
        if (rampMs <= 0) return 1f
        val t = (elapsedMs.toFloat() / rampMs).coerceIn(0f, 1f)
        return (startGain + (1f - startGain) * t * t).coerceIn(0f, 1f)
    }

    /** Map a 1..100 percentage to a stream index in 1..[max]; a non-zero target never maps to 0. */
    fun streamIndex(percent: Int, max: Int): Int {
        if (max <= 0) return 0
        val idx = Math.round(percent.coerceIn(0, 100) / 100f * max)
        return if (percent > 0) idx.coerceIn(1, max) else 0
    }
}
