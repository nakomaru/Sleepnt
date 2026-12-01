package app.sleepnt.ring

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import app.sleepnt.domain.VolumeMath
import app.sleepnt.model.SoundConfig
import app.sleepnt.model.SoundMode
import app.sleepnt.model.VolumeConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays the alarm sound on the ALARM audio stream (so it ignores media volume and Do-Not-Disturb),
 * fading in via *player gain* — the system stream volume is left to [VolumeEnforcer].
 *
 * Never fails silently: a bad/missing user file is skipped, and if nothing custom plays we fall back
 * to the system default alarm → notification → ringtone, because an alarm that makes no sound is
 * the worst possible failure for this kind of app.
 */
class AlarmPlayer(
    private val ctx: Context,
    private val sound: SoundConfig,
    private val volume: VolumeConfig,
) {
    private var mp: MediaPlayer? = null
    private var rampJob: Job? = null
    private var startedAt = 0L
    @Volatile private var duckFactor = 1f

    private val customs: MutableList<Uri> = if (sound.mode == SoundMode.CUSTOM) {
        sound.tracks.map { Uri.parse(it.uri) }.let { if (sound.shuffle) it.shuffled() else it }.toMutableList()
    } else mutableListOf()
    private val defaults: List<Uri> = if (sound.mode == SoundMode.SILENT) emptyList() else listOfNotNull(
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
    )
    private var customIdx = 0
    private var defaultIdx = 0
    private var stopped = false

    fun start(scope: CoroutineScope) {
        if (sound.mode == SoundMode.SILENT) return
        startedAt = System.currentTimeMillis()
        playNext()
        rampJob = scope.launch {
            val rampMs = if (volume.rampEnabled) volume.rampSeconds * 1000L else 0L
            val startGain = volume.startPercent.coerceIn(0, 100) / 100f
            while (isActive) {
                applyGain(VolumeMath.rampGain(System.currentTimeMillis() - startedAt, rampMs, startGain))
                delay(RAMP_TICK_MS)
            }
        }
    }

    /** Called while the voice mission is listening. */
    fun setDucked(ducked: Boolean) {
        duckFactor = if (ducked) DUCK_GAIN else 1f
    }

    fun stop() {
        stopped = true
        rampJob?.cancel()
        release()
    }

    private var lastRamp = 0f
    private fun applyGain(rampGain: Float) {
        lastRamp = rampGain
        val g = (rampGain * duckFactor).coerceIn(0f, 1f)
        runCatching { mp?.setVolume(g, g) }
    }

    private fun playNext() {
        if (stopped) return
        release()
        val usingCustom = customs.isNotEmpty()
        val uri = if (usingCustom) customs[customIdx++ % customs.size] else defaults.getOrNull(defaultIdx++)
        if (uri == null) {
            Log.e(TAG, "No playable sound at all; vibration only")
            return
        }
        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            player.setDataSource(ctx, uri)
            // One track (or the default tone) loops itself; a playlist advances on completion.
            player.isLooping = !usingCustom || customs.size == 1
            player.setOnCompletionListener { playNext() }
            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "Playback error $what/$extra for $uri; skipping")
                if (usingCustom) customs.remove(uri)
                playNext()
                true
            }
            player.setOnPreparedListener { p ->
                if (stopped) { p.release(); return@setOnPreparedListener }
                p.start()
                if (volume.forceSpeaker) routeToSpeaker(p)
                applyGain(lastRamp)
            }
            val g = (lastRamp * duckFactor).coerceIn(0f, 1f)
            player.setVolume(g, g)
            mp = player
            player.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "Could not open $uri", e)
            runCatching { player.release() }
            mp = null
            if (usingCustom) customs.remove(uri)
            playNext()
        }
    }

    private fun routeToSpeaker(p: MediaPlayer) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return // setPreferredDevice needs Android 9+
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val speaker = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        if (speaker != null) runCatching { p.setPreferredDevice(speaker) }
    }

    private fun release() {
        mp?.let { runCatching { it.stop() }; runCatching { it.release() } }
        mp = null
    }

    private companion object {
        const val TAG = "AlarmPlayer"
        const val RAMP_TICK_MS = 200L
        const val DUCK_GAIN = 0.2f
    }
}
