package app.sleepnt.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * An alarm = *when* (hour/minute/days/date) + *how* ([AlarmConfig]).
 *
 * Scheduling semantics:
 *  - [date] != null            -> fires once on that date
 *  - [days] non-empty          -> repeats on those weekdays
 *  - neither                   -> fires at the next occurrence of hour:minute, then disables itself
 *  - [skipDate]                -> that single occurrence is skipped ("skip next")
 */
data class Alarm(
    val id: Long = 0,
    val hour: Int,
    val minute: Int,
    val days: Set<DayOfWeek> = emptySet(),
    val date: LocalDate? = null,
    val enabled: Boolean = true,
    val label: String = "",
    val skipDate: LocalDate? = null,
    val config: AlarmConfig = AlarmConfig(),
) {
    val repeats: Boolean get() = days.isNotEmpty() && date == null

    /** A throw-away alarm created by "ring a test alarm"; deleted automatically once it finishes. */
    val isTest: Boolean get() = label == TEST_LABEL && days.isEmpty() && date == null

    companion object {
        const val TEST_LABEL = "Test alarm"
    }
}

// ───────────────────────────── Sound ─────────────────────────────

@Serializable
enum class SoundMode { DEFAULT, CUSTOM, SILENT }

/** A playable item: either an app-private copy of a user's file or a system ringtone URI. */
@Serializable
data class Track(val uri: String, val title: String)

@Serializable
data class SoundConfig(
    val mode: SoundMode = SoundMode.DEFAULT,
    val tracks: List<Track> = emptyList(),
    val shuffle: Boolean = false,
)

// ───────────────────────────── Volume ─────────────────────────────

@Serializable
data class VolumeConfig(
    /** Target level of the system ALARM stream, 1..100. */
    val targetPercent: Int = 80,
    /** While ringing, push the stream back up if the user lowers it (never lowers it). */
    val enforce: Boolean = true,
    /** Fade the player in from [startPercent] to full over [rampSeconds]. */
    val rampEnabled: Boolean = true,
    val rampSeconds: Int = 30,
    val startPercent: Int = 5,
    /** Put the user's previous alarm-stream volume back when the alarm ends. */
    val restoreAfter: Boolean = true,
    /** Route to the built-in speaker even if headphones / Bluetooth are connected. */
    val forceSpeaker: Boolean = false,
    /** Lower the alarm while the voice mission listens, so it doesn't drown the speaker out. */
    val duckDuringVoice: Boolean = true,
)

@Serializable
enum class VibrationPattern { OFF, GENTLE, STANDARD, URGENT, HEARTBEAT }

@Serializable
data class VibrationConfig(
    val pattern: VibrationPattern = VibrationPattern.STANDARD,
    /** Start weak and get stronger over the first few cycles. */
    val ramp: Boolean = true,
)

// ───────────────────────────── Snooze ─────────────────────────────

@Serializable
data class SnoozeConfig(
    val enabled: Boolean = true,
    val minutes: Int = 9,
    val maxCount: Int = 3,
    val unlimited: Boolean = false,
    /** Each snooze is this many minutes shorter than the last (floor 1). 0 = constant. */
    val shrinkMinutes: Int = 0,
    /** If set, the user must complete this mission to be allowed to snooze. */
    val challenge: MissionStep? = null,
)

// ───────────────────────────── Wake check ─────────────────────────────

/**
 * After the alarm is dismissed, [delayMinutes] later the phone gives a light vibration and shows
 * a single button. Not pressed within [responseSeconds] -> the alarm rings again.
 */
@Serializable
data class WakeCheckConfig(
    val enabled: Boolean = false,
    val delayMinutes: Int = 5,
    val responseSeconds: Int = 60,
    /** How many checks in a row must be passed (spaced [delayMinutes] apart). */
    val checks: Int = 1,
    val vibrate: Boolean = true,
    /** Move the button to a random place each time so it can't be hit by muscle memory. */
    val randomizeButton: Boolean = true,
    /** After a missed check, must the missions be redone? */
    val missionsOnReRing: Boolean = true,
    /** Allow skipping the (remaining) wake checks by swearing an oath. */
    val oathBypass: Boolean = true,
)

@Serializable
data class PreAlarmConfig(
    val enabled: Boolean = false,
    val minutesBefore: Int = 10,
)

// ───────────────────────────── Ring behavior ─────────────────────────────

@Serializable
enum class TimeoutAction { KEEP_RINGING, STOP, PAUSE_AND_RETRY }

@Serializable
data class RingConfig(
    val timeoutMinutes: Int = 15,
    val timeoutAction: TimeoutAction = TimeoutAction.PAUSE_AND_RETRY,
    val retryMinutes: Int = 5,
    val maxRetries: Int = 3,
    val fullBrightness: Boolean = true,
)

// ───────────────────────────── Missions ─────────────────────────────

@Serializable
enum class PlanMode {
    /** Exactly the order you built the chain in. */
    IN_ORDER,
    /** Everything, easiest first; random order among equally hard ones. */
    EASY_TO_HARD,
    /** Everything, fully random order. */
    SHUFFLE,
    /** Just one step of the chain, chosen at random. */
    RANDOM_ONE,
}

@Serializable
data class MissionPlan(
    val steps: List<MissionStep> = emptyList(),
    val mode: PlanMode = PlanMode.EASY_TO_HARD,
    /** Every snooze / missed wake-check adds to every step's difficulty. */
    val escalate: Boolean = true,
    /** After this many minutes of ringing, offer an easy math fallback (0 = never). Prevents lock-out
     *  when a sensor or permission misbehaves. */
    val fallbackAfterMinutes: Int = 5,
)

/** Keeps an alarm from being edited, disabled or deleted shortly before it rings. */
@Serializable
data class GuardConfig(
    /** Guard window in minutes before the alarm rings; 0 = no guard. */
    val minutes: Int = 0,
    /** Allow getting past the guard by swearing an oath. */
    val oathBypass: Boolean = true,
)

/** The oath you type (or dictate) to get past a guard or a wake check. Always different. */
@Serializable
data class OathConfig(
    val words: Int = 14,
    /** How close the typed oath must be, to forgive typos. */
    val minSimilarityPercent: Int = 90,
)

// ───────────────────────────── Whole config ─────────────────────────────

@Serializable
data class AlarmConfig(
    val sound: SoundConfig = SoundConfig(),
    val volume: VolumeConfig = VolumeConfig(),
    val vibration: VibrationConfig = VibrationConfig(),
    val snooze: SnoozeConfig = SnoozeConfig(),
    val missions: MissionPlan = MissionPlan(),
    val wakeCheck: WakeCheckConfig = WakeCheckConfig(),
    val preAlarm: PreAlarmConfig = PreAlarmConfig(),
    val ring: RingConfig = RingConfig(),
    val guard: GuardConfig = GuardConfig(),
    val oath: OathConfig = OathConfig(),
)
