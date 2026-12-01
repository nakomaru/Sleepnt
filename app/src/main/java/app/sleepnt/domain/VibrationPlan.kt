package app.sleepnt.domain

import app.sleepnt.model.VibrationPattern

/** A vibration waveform in the shape `VibrationEffect.createWaveform(timings, amplitudes, repeat)` wants. */
class Waveform(val timings: LongArray, val amplitudes: IntArray, val repeatIndex: Int)

object VibrationPlan {
    private data class Seg(val ms: Long, val amp: Int)

    // One cycle of each pattern at full strength; amp 0 = pause.
    private fun cycle(p: VibrationPattern): List<Seg> = when (p) {
        VibrationPattern.OFF -> emptyList()
        VibrationPattern.GENTLE -> listOf(Seg(300, 90), Seg(1200, 0))
        VibrationPattern.STANDARD -> listOf(Seg(500, 200), Seg(500, 0))
        VibrationPattern.URGENT -> listOf(Seg(250, 255), Seg(150, 0), Seg(250, 255), Seg(150, 0), Seg(800, 0))
        VibrationPattern.HEARTBEAT -> listOf(Seg(90, 220), Seg(110, 0), Seg(90, 220), Seg(900, 0))
    }

    /** @return null for OFF. With [ramp] the first [RAMP_CYCLES] cycles get steadily stronger, then it loops at full strength. */
    fun build(pattern: VibrationPattern, ramp: Boolean): Waveform? {
        val base = cycle(pattern)
        if (base.isEmpty()) return null

        val segs = ArrayList<Seg>()
        // A waveform must start with an "off" duration (timings[0] is a delay).
        segs += Seg(0, 0)
        var repeatSegIndex = 0
        if (ramp) {
            for (i in 1..RAMP_CYCLES) {
                val scale = 0.2f + 0.8f * (i - 1) / (RAMP_CYCLES - 1)
                base.forEach { segs += Seg(it.ms, if (it.amp == 0) 0 else (it.amp * scale).toInt().coerceIn(1, 255)) }
            }
        }
        repeatSegIndex = segs.size
        base.forEach { segs += it }

        return Waveform(
            timings = LongArray(segs.size) { segs[it].ms },
            amplitudes = IntArray(segs.size) { segs[it].amp },
            repeatIndex = repeatSegIndex,
        )
    }

    /** A short, soft pulse used for wake-check nudges. */
    fun lightPulse(): Waveform = Waveform(longArrayOf(0, 120, 180, 120), intArrayOf(0, 60, 0, 60), -1)

    const val RAMP_CYCLES = 6
}
