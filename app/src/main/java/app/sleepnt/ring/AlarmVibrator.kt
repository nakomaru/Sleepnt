package app.sleepnt.ring

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import app.sleepnt.domain.VibrationPlan
import app.sleepnt.domain.Waveform
import app.sleepnt.model.VibrationConfig

class AlarmVibrator(ctx: Context) {
    private val vibrator: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
    } else {
        @Suppress("DEPRECATION") ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
    }

    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun start(cfg: VibrationConfig) {
        VibrationPlan.build(cfg.pattern, cfg.ramp)?.let { play(it) }
    }

    /** One soft nudge (wake-check). */
    fun pulse() = play(VibrationPlan.lightPulse())

    fun cancel() = runCatching { vibrator.cancel() }

    private fun play(w: Waveform) {
        if (!vibrator.hasVibrator()) return
        val effect = if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(w.timings, w.amplitudes, w.repeatIndex)
        } else {
            VibrationEffect.createWaveform(w.timings, w.repeatIndex) // on/off only
        }
        @Suppress("DEPRECATION")
        runCatching { vibrator.vibrate(effect, attrs) }
    }
}
