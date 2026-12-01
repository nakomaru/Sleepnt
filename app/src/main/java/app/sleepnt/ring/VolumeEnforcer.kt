package app.sleepnt.ring

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import app.sleepnt.domain.VolumeMath
import app.sleepnt.model.VolumeConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Sets the ALARM stream to the configured level when ringing starts and, if enabled, keeps it from
 * being turned *down* (volume keys, shade slider, a sleepy thumb). It only ever raises the volume,
 * never lowers it below what the user chose, and restores their previous level when done.
 *
 * Two detection paths: a ContentObserver on system settings reacts instantly; a 500 ms poll is the
 * backstop for OEMs that don't notify.
 */
class VolumeEnforcer(private val ctx: Context, private val cfg: VolumeConfig) {
    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var originalIndex = -1
    private var job: Job? = null
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = enforce()
    }
    private val target: Int get() = VolumeMath.streamIndex(cfg.targetPercent, am.getStreamMaxVolume(AudioManager.STREAM_ALARM))

    fun start(scope: CoroutineScope) {
        originalIndex = am.getStreamVolume(AudioManager.STREAM_ALARM)
        setIndex(target) // exact at start, even if that is lower than before
        if (!cfg.enforce) return
        ctx.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)
        job = scope.launch {
            while (isActive) {
                delay(POLL_MS)
                enforce()
            }
        }
    }

    fun stop() {
        job?.cancel()
        runCatching { ctx.contentResolver.unregisterContentObserver(observer) }
        if (cfg.restoreAfter && originalIndex >= 0) setIndex(originalIndex)
    }

    private fun enforce() {
        if (am.getStreamVolume(AudioManager.STREAM_ALARM) < target) setIndex(target)
    }

    private fun setIndex(index: Int) {
        try {
            am.setStreamVolume(AudioManager.STREAM_ALARM, index, 0)
        } catch (e: SecurityException) {
            // Some OEMs/DND states refuse stream changes; the alarm still plays at whatever level is set.
            Log.w(TAG, "Cannot set alarm volume", e)
        }
    }

    private companion object {
        const val TAG = "VolumeEnforcer"
        const val POLL_MS = 500L
    }
}
