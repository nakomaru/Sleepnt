package app.sleepnt.ring

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.sleepnt.ServiceLocator
import app.sleepnt.domain.Phase
import app.sleepnt.domain.SessionMachine
import app.sleepnt.model.Alarm
import app.sleepnt.scheduling.AlarmScheduler
import app.sleepnt.ui.ring.RingActivity
import app.sleepnt.ui.wake.WakeCheckActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that owns everything that must keep working while the UI comes and goes:
 * sound, vibration, volume enforcement, audio focus and a wake lock. It has two modes:
 *  - RING: the alarm itself;
 *  - WAKE_CHECK: silent, repeating light vibration until the user confirms or the window expires.
 *
 * It's driven entirely by [app.sleepnt.scheduling.SessionCoordinator]; it makes no decisions.
 */
class AlarmService : Service() {
    private enum class Mode { RING, WAKE_CHECK }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null

    private var currentId = -1L
    private var player: AlarmPlayer? = null
    private var enforcer: VolumeEnforcer? = null
    private var vibrator: AlarmVibrator? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var focus: AudioFocusRequest? = null
    private var lastStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        // Must happen within seconds of startForegroundService(), so before touching the database.
        goForeground(Notifications.placeholder(this))

        val id = intent?.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L) ?: -1L
        val mode = when (intent?.action) {
            ACTION_RING -> Mode.RING
            ACTION_WAKE_CHECK -> Mode.WAKE_CHECK
            else -> null
        }
        if (id < 0 || mode == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        begin(id, mode)
        // If the process is killed mid-ring, the system re-delivers this intent and the alarm resumes.
        return START_REDELIVER_INTENT
    }

    override fun onDestroy() {
        teardown()
        scope.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    // ── lifecycle of one ring / wake-check ──

    private fun begin(id: Long, mode: Mode) {
        teardown()
        currentId = id
        job = scope.launch {
            val repo = ServiceLocator.repo
            val alarm = repo.getAlarm(id)
            if (alarm == null) { finish(id); return@launch }
            when (mode) {
                Mode.RING -> ring(alarm)
                Mode.WAKE_CHECK -> wakeCheck(alarm)
            }
        }
    }

    private suspend fun ring(alarm: Alarm) {
        val session = ServiceLocator.repo.getSession(alarm.id)
        val canSnooze = session != null && SessionMachine(alarm.config).canSnooze(session) && alarm.config.snooze.challenge == null
        goForeground(Notifications.ring(this, alarm, canSnooze))

        acquireWakeLock((alarm.config.ring.timeoutMinutes + 2) * 60_000L)
        requestFocus()

        enforcer = VolumeEnforcer(this, alarm.config.volume).also { it.start(scope) }
        player = AlarmPlayer(this, alarm.config.sound, alarm.config.volume).also { it.start(scope) }
        vibrator = AlarmVibrator(this).also { it.start(alarm.config.vibration) }

        launchUi(RingActivity::class.java, alarm.id)
    }

    private suspend fun wakeCheck(alarm: Alarm) {
        goForeground(Notifications.wakeCheck(this, alarm))
        acquireWakeLock((alarm.config.wakeCheck.responseSeconds + 15) * 1000L)
        launchUi(WakeCheckActivity::class.java, alarm.id)
        if (alarm.config.wakeCheck.vibrate) {
            val v = AlarmVibrator(this).also { vibrator = it }
            scope.launch {
                while (isActive) {
                    v.pulse()
                    delay(WAKE_PULSE_EVERY_MS)
                }
            }
        }
    }

    /** Stop what's running for [id]. If another alarm is still ringing, hand over to it. */
    private fun stopAlarm(id: Long) {
        if (id != currentId) return
        teardown()
        scope.launch { finish(id) }
    }

    private suspend fun finish(id: Long) {
        val other = ServiceLocator.repo.getSessions().firstOrNull { it.alarmId != id && it.phase == Phase.RINGING }
        if (other != null) {
            begin(other.alarmId, Mode.RING)
            return
        }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        // Only stops if no newer start request has arrived in the meantime.
        stopSelf(lastStartId)
    }

    private fun teardown() {
        job?.cancel(); job = null
        player?.stop(); player = null
        enforcer?.stop(); enforcer = null
        vibrator?.cancel(); vibrator = null
        focus?.let { (getSystemService(AUDIO_SERVICE) as AudioManager).abandonAudioFocusRequest(it) }; focus = null
        wakeLock?.let { if (it.isHeld) it.release() }; wakeLock = null
        currentId = -1L
    }

    // ── helpers ──

    private fun goForeground(n: android.app.Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0
        ServiceCompat.startForeground(this, Notifications.FOREGROUND_ID, n, type)
    }

    private fun acquireWakeLock(timeoutMs: Long) {
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sleepnt:alarm").apply { acquire(timeoutMs) }
    }

    private fun requestFocus() {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setOnAudioFocusChangeListener { /* an alarm doesn't yield */ }
            .build()
        am.requestAudioFocus(req)
        focus = req
    }

    /** Backup for the full-screen-intent notification, which Android only shows as a heads-up when the phone is in use. */
    private fun launchUi(cls: Class<*>, alarmId: Long) {
        try {
            startActivity(
                Intent(this, cls)
                    .putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            )
        } catch (e: Exception) {
            Log.i(TAG, "Direct activity launch blocked; relying on full-screen notification", e)
        }
    }

    companion object {
        private const val TAG = "AlarmService"
        private const val ACTION_RING = "app.sleepnt.service.RING"
        private const val ACTION_WAKE_CHECK = "app.sleepnt.service.WAKE_CHECK"
        private const val WAKE_PULSE_EVERY_MS = 6_000L

        @Volatile private var instance: AlarmService? = null

        fun startRing(ctx: Context, alarmId: Long) = start(ctx, ACTION_RING, alarmId)
        fun startWakeCheck(ctx: Context, alarmId: Long) = start(ctx, ACTION_WAKE_CHECK, alarmId)

        /** In-process by design: if the service isn't running there is nothing to stop. */
        fun stop(alarmId: Long) {
            val s = instance ?: return
            android.os.Handler(android.os.Looper.getMainLooper()).post { s.stopAlarm(alarmId) }
        }

        /** Lower the alarm while the voice mission is listening, so the mic can hear the user. */
        fun setDucked(ducked: Boolean) {
            val s = instance ?: return
            android.os.Handler(android.os.Looper.getMainLooper()).post { s.player?.setDucked(ducked) }
        }

        private fun start(ctx: Context, action: String, alarmId: Long) {
            val i = Intent(ctx, AlarmService::class.java).setAction(action).putExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
            try {
                ContextCompat.startForegroundService(ctx, i)
            } catch (e: Exception) {
                // e.g. ForegroundServiceStartNotAllowedException when resuming straight from boot on Android 15.
                // Don't take the process down: the full-screen notification path and the next timer still work.
                Log.e(TAG, "Could not start the alarm service", e)
            }
        }
    }
}
