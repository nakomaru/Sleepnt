package app.sleepnt.missions

import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.sleepnt.domain.LightHoldTracker
import app.sleepnt.domain.ShakeDetector
import app.sleepnt.domain.StepTracker
import app.sleepnt.model.LightMission
import app.sleepnt.model.ShakeMission
import app.sleepnt.model.StepsMission
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ShakeMissionUi(cfg: ShakeMission, onDone: () -> Unit) {
    val detector = remember { ShakeDetector(cfg.sensitivity) }
    var count by remember { mutableIntStateOf(0) }
    val finished = remember { AtomicBoolean(false) }

    SensorEffect(Sensor.TYPE_ACCELEROMETER) { e ->
        if (detector.onSample(e.values[0], e.values[1], e.values[2], e.timestamp / 1_000_000)) {
            count = detector.count
            if (count >= cfg.shakes && finished.compareAndSet(false, true)) onDone()
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Shake it!", "Shake the phone ${cfg.shakes} times")
        Text("$count / ${cfg.shakes}", style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { (count / cfg.shakes.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun StepsMissionUi(cfg: StepsMission, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val tracker = remember { StepTracker(cfg.steps) }
    var steps by remember { mutableIntStateOf(0) }
    val finished = remember { AtomicBoolean(false) }
    val sm = remember { ctx.getSystemService(android.content.Context.SENSOR_SERVICE) as SensorManager }
    val useCounter = remember { sm.getDefaultSensor(Sensor.TYPE_STEP_COUNTER) != null }

    fun update() {
        steps = tracker.steps
        if (tracker.done && finished.compareAndSet(false, true)) onDone()
    }
    if (useCounter) {
        SensorEffect(Sensor.TYPE_STEP_COUNTER, SensorManager.SENSOR_DELAY_FASTEST) { e -> tracker.onCounter(e.values[0]); update() }
    } else {
        SensorEffect(Sensor.TYPE_STEP_DETECTOR, SensorManager.SENSOR_DELAY_FASTEST) { _ -> tracker.onStep(); update() }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Get moving", "Walk ${cfg.steps} steps with the phone on you")
        Text("$steps / ${cfg.steps}", style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { (steps / cfg.steps.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
fun LightMissionUi(cfg: LightMission, onDone: () -> Unit) {
    val tracker = remember { LightHoldTracker(cfg.minLux.toFloat(), cfg.holdSeconds * 1000L) }
    var lux by remember { mutableFloatStateOf(0f) }
    var progress by remember { mutableFloatStateOf(0f) }
    val finished = remember { AtomicBoolean(false) }

    fun refresh() {
        lux = tracker.lux
        progress = tracker.progress
        if (tracker.done && finished.compareAndSet(false, true)) onDone()
    }

    SensorEffect(Sensor.TYPE_LIGHT, SensorManager.SENSOR_DELAY_NORMAL) { e ->
        tracker.onLux(e.values[0], SystemClock.elapsedRealtime())
        refresh()
    }
    // Light sensors only report on *change*, so let time pass even when nothing changes.
    LaunchedEffect(Unit) {
        while (true) {
            delay(250)
            tracker.tick(SystemClock.elapsedRealtime())
            refresh()
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Find the light", "Get somewhere bright (≥ ${cfg.minLux} lux) and stay for ${cfg.holdSeconds}s. Open the curtains, switch the lights on, go outside.")
        Text("${lux.toInt()} lux", style = MaterialTheme.typography.displayMedium)
        Text(
            if (lux >= cfg.minLux) "Bright enough — hold it!" else "Too dark",
            color = if (lux >= cfg.minLux) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
    }
}
