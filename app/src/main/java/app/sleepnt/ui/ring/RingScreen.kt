package app.sleepnt.ui.ring

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sleepnt.ServiceLocator
import app.sleepnt.domain.Phase
import app.sleepnt.domain.SessionMachine
import app.sleepnt.domain.SessionState
import app.sleepnt.domain.SnoozePolicy
import app.sleepnt.missions.LocalMissionEnv
import app.sleepnt.missions.MissionEnv
import app.sleepnt.missions.MissionFlow
import app.sleepnt.model.Alarm
import app.sleepnt.domain.MissionInstance
import app.sleepnt.domain.MissionQueue
import app.sleepnt.model.MissionPlan
import app.sleepnt.model.PlanMode
import app.sleepnt.ui.OathDialog
import app.sleepnt.scheduling.AlarmScheduler
import app.sleepnt.ui.RingData
import app.sleepnt.ui.formatEpoch
import app.sleepnt.ui.formatTime
import app.sleepnt.ui.rememberRingData
import app.sleepnt.ui.showOverLockScreen
import app.sleepnt.ui.theme.SleepntTheme
import app.sleepnt.ui.wake.WakeCheckBody
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.random.Random

/**
 * The screen you see when the alarm rings. It shows over the lock screen and deliberately ignores
 * Back; the sound itself lives in the foreground service, so leaving this screen never silences it.
 */
class RingActivity : ComponentActivity() {
    private var alarmId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        showOverLockScreen(fullBrightness = false) // brightness follows the alarm's own setting, applied once it's loaded
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit // can't back out of an alarm
        })
        setContent { SleepntTheme { RingScreen(alarmId, onFinished = { finishAndRemoveTask() }) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
    }
}

@Composable
fun RingScreen(alarmId: Long, onFinished: () -> Unit) {
    val use24h by ServiceLocator.settings.use24h.collectAsState()
    val data = rememberRingData(alarmId)
    if (data is RingData.Gone) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }
    val (a, s) = (data as? RingData.Ready ?: return).let { it.alarm to it.session }

    val activity = androidx.activity.compose.LocalActivity.current
    LaunchedEffect(a.config.ring.fullBrightness) {
        if (a.config.ring.fullBrightness) {
            activity?.window?.let { w -> w.attributes = w.attributes.apply { screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL } }
        }
    }

    Surface(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalMissionEnv provides MissionEnv(duckDuringVoice = a.config.volume.duckDuringVoice)) {
            Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                var clock by remember { mutableStateOf(LocalTime.now()) }
                LaunchedEffect(Unit) { while (true) { clock = LocalTime.now(); delay(10_000) } }
                Text(formatTime(clock.hour, clock.minute, use24h), style = MaterialTheme.typography.displayLarge)
                if (a.label.isNotBlank()) Text(a.label, style = MaterialTheme.typography.titleLarge)
                Box(Modifier.height(12.dp))

                when (s.phase) {
                    Phase.RINGING -> RingingBody(a, s, Modifier.weight(1f))
                    Phase.SNOOZED, Phase.PAUSED -> {
                        val at = s.timer?.at
                        Info(if (s.phase == Phase.SNOOZED) "Snoozed" else "Paused", at?.let { "Ringing again at ${formatEpoch(it, use24h)}" }.orEmpty())
                        LaunchedEffect(s.phase) { delay(2_500); onFinished() }
                    }
                    Phase.WAKE_WAIT -> WakeWaitInfo(a, s, use24h, onClose = onFinished)
                    Phase.WAKE_PROMPT -> Box(Modifier.weight(1f)) {
                        WakeCheckBody(
                            a, s,
                            onConfirm = { ServiceLocator.appScope.launch { ServiceLocator.coordinator.wakeCheckConfirmed(a.id) } },
                            onBypass = { ServiceLocator.appScope.launch { ServiceLocator.coordinator.wakeCheckBypassed(a.id) } },
                        )
                    }
                    Phase.DONE -> Unit
                }
            }
        }
    }
}

@Composable
private fun Info(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Text(body, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WakeWaitInfo(alarm: Alarm, s: SessionState, use24h: Boolean, onClose: () -> Unit) {
    var oath by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Info("Nice — you're up", "I'll check in at ${s.timer?.at?.let { formatEpoch(it, use24h) }}. Stay awake!")
        Box(Modifier.height(16.dp))
        Button(onClick = onClose) { Text("OK") }
        if (alarm.config.wakeCheck.oathBypass) TextButton(onClick = { oath = true }) { Text("Skip the wake check with an oath") }
    }
    if (oath) OathDialog(
        "Skip the wake check", alarm.config.oath,
        onSworn = { oath = false; ServiceLocator.appScope.launch { ServiceLocator.coordinator.wakeCheckBypassed(alarm.id) } },
        onDismiss = { oath = false },
    )
}

@Composable
private fun RingingBody(alarm: Alarm, s: SessionState, modifier: Modifier) {
    val cfg = alarm.config
    val plan = cfg.missions
    val machine = remember(cfg) { SessionMachine(cfg) }
    val canSnooze = machine.canSnooze(s)
    var snoozeChallenge by remember { mutableStateOf(false) }

    // The queue is seeded from this firing, so it's stable across recompositions and rotation, yet different every morning.
    val seed = s.firedAt * 31 + s.escalation
    val missions = remember(alarm.config, s.firedAt, s.escalation) { MissionQueue.build(plan, s.escalation, Random(seed)) }
    val challengeQueue = remember(alarm.config, s.firedAt, s.escalation) {
        cfg.snooze.challenge?.let { MissionQueue.build(MissionPlan(listOf(it), PlanMode.IN_ORDER, plan.escalate), s.escalation, Random(seed + 1)) }.orEmpty()
    }
    val fallbackMs = plan.fallbackAfterMinutes * 60_000L
    val scope = ServiceLocator.appScope

    fun complete() { scope.launch { ServiceLocator.coordinator.missionsCompleted(alarm.id) } }
    fun snooze() { scope.launch { ServiceLocator.coordinator.snooze(alarm.id) } }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when {
                snoozeChallenge && challengeQueue.isNotEmpty() -> Column {
                    Text("Prove you're awake enough to snooze", style = MaterialTheme.typography.titleMedium)
                    Box(Modifier.weight(1f)) {
                        MissionFlow(challengeQueue, preview = false, fallbackAfterMs = fallbackMs, onAllDone = { snoozeChallenge = false; snooze() })
                    }
                    TextButton(onClick = { snoozeChallenge = false }) { Text("Never mind") }
                }
                s.missionsRequired && missions.isNotEmpty() ->
                    MissionFlow(missions, preview = false, fallbackAfterMs = fallbackMs, onAllDone = ::complete)
                else -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Button(onClick = ::complete, modifier = Modifier.fillMaxWidth().height(120.dp)) {
                        Text("I'm awake", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            }
        }
        if (canSnooze && !snoozeChallenge) {
            val left = SnoozePolicy.remaining(cfg.snooze, s.snoozeCount)
            OutlinedButton(
                onClick = { if (challengeQueue.isNotEmpty()) snoozeChallenge = true else snooze() },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            ) {
                Text("Snooze ${SnoozePolicy.nextMinutes(cfg.snooze, s.snoozeCount)} min" + (left?.let { " · $it left" } ?: ""))
            }
        } else if (s.phase == Phase.RINGING && !snoozeChallenge) {
            Text(
                if (s.wakeChecksMissed > 0) "You missed the wake check — no snoozing this time." else "No snoozes left.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
