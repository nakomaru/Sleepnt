package app.sleepnt.ui.wake

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import app.sleepnt.domain.SessionState
import app.sleepnt.model.Alarm
import app.sleepnt.scheduling.AlarmScheduler
import app.sleepnt.ui.OathDialog
import app.sleepnt.ui.RingData
import app.sleepnt.ui.rememberRingData
import app.sleepnt.ui.showOverLockScreen
import app.sleepnt.ui.theme.SleepntTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.random.Random

/** Just a button. Press it before the bar runs out, or the alarm rings again. */
class WakeCheckActivity : ComponentActivity() {
    private var alarmId by mutableLongStateOf(-1L)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        showOverLockScreen(fullBrightness = false)
        alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, -1L)
        setContent {
            SleepntTheme {
                WakeCheckScreen(alarmId, onFinished = { finishAndRemoveTask() })
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        alarmId = intent.getLongExtra(AlarmScheduler.EXTRA_ALARM_ID, alarmId)
    }
}

@Composable
fun WakeCheckScreen(alarmId: Long, onFinished: () -> Unit) {
    val data = rememberRingData(alarmId)
    val ready = data as? RingData.Ready
    // Close when the session ends or has moved on from the prompt (confirmed, or missed -> ringing).
    if (data is RingData.Gone || (ready != null && ready.session.phase != Phase.WAKE_PROMPT)) {
        LaunchedEffect(Unit) { onFinished() }
        return
    }
    if (ready == null) return
    val (a, s) = ready.alarm to ready.session

    Surface(Modifier.fillMaxSize()) {
        WakeCheckBody(
            a, s,
            onConfirm = { ServiceLocator.appScope.launch { ServiceLocator.coordinator.wakeCheckConfirmed(alarmId) } },
            onBypass = { ServiceLocator.appScope.launch { ServiceLocator.coordinator.wakeCheckBypassed(alarmId) } },
        )
    }
}

@Composable
fun WakeCheckBody(alarm: Alarm, session: SessionState, onConfirm: () -> Unit, onBypass: () -> Unit) {
    var oath by remember { mutableStateOf(false) }
    val deadline = session.timer?.at ?: 0L
    val total = (alarm.config.wakeCheck.responseSeconds * 1000L).coerceAtLeast(1)
    var remaining by remember(deadline) { mutableLongStateOf(max(0, deadline - System.currentTimeMillis())) }
    LaunchedEffect(deadline) {
        while (true) {
            remaining = max(0, deadline - System.currentTimeMillis())
            delay(200)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
        Column(Modifier.align(Alignment.TopCenter).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Still awake?", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
            Text("${(remaining / 1000) + 1}s left — or the alarm rings again", style = MaterialTheme.typography.bodyMedium)
            LinearProgressIndicator(progress = { remaining / total.toFloat() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        }
        val btnW = 220.dp
        val btnH = 96.dp
        // A new spot each time (seeded by the deadline, so it's stable across recompositions).
        val rnd = remember(deadline, alarm.config.wakeCheck.randomizeButton) {
            if (alarm.config.wakeCheck.randomizeButton) Random(deadline).let { it.nextFloat() to (0.25f + 0.65f * it.nextFloat()) } else 0.5f to 0.55f
        }
        Button(
            onClick = onConfirm,
            modifier = Modifier.size(btnW, btnH).offset(x = (maxWidth - btnW) * rnd.first, y = (maxHeight - btnH) * rnd.second),
        ) { Text("I'm awake", style = MaterialTheme.typography.headlineSmall) }
        if (alarm.config.wakeCheck.oathBypass) {
            TextButton(onClick = { oath = true }, modifier = Modifier.align(Alignment.BottomCenter)) { Text("Skip the wake check with an oath") }
        }
    }
    if (oath) OathDialog("Skip the wake check", alarm.config.oath, onSworn = { oath = false; onBypass() }, onDismiss = { oath = false })
}
