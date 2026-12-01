package app.sleepnt.missions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sleepnt.domain.MissionInstance
import app.sleepnt.domain.PhrasePool
import app.sleepnt.model.CodeMission
import app.sleepnt.model.GameMission
import app.sleepnt.model.LightMission
import app.sleepnt.model.MathMission
import app.sleepnt.model.MemoryMission
import app.sleepnt.model.MissionConfig
import app.sleepnt.model.PhotoMission
import app.sleepnt.model.ShakeMission
import app.sleepnt.model.StepsMission
import app.sleepnt.model.TypingMission
import app.sleepnt.model.VoiceMission
import app.sleepnt.model.displayName
import kotlinx.coroutines.delay

/**
 * What replaces a mission that can't run, or that the user is stuck on. Deliberately not trivial.
 * Voice needs a microphone and speech recognition; typing needs neither, so it's the natural stand-in
 * for speaking the sentence. Everything else becomes math.
 */
private fun fallbackFor(config: MissionConfig, difficulty: Int): MissionInstance = when (config) {
    is VoiceMission -> MissionInstance(TypingMission(phrases = listOf(PhrasePool.pick(difficulty))), difficulty)
    else -> MissionInstance(MathMission(count = 3), difficulty = 3)
}

private fun fallbackNote(config: MissionConfig): String = when (config) {
    is VoiceMission -> "type the sentence instead"
    else -> "math instead"
}

/**
 * Runs [missions] one after another; [onInstanceDone] fires after each (for rewards) and
 * [onAllDone] after the last.
 *
 * Safety nets (an alarm app that traps you in your bed is a broken alarm app):
 *  - a mission that can't run here (missing permission / sensor / reference photo) is replaced by math;
 *  - after [fallbackAfterMs] an "I can't do this" button offers the same math substitute.
 * In [preview] mode (testing from the editor) neither applies: you see exactly what would happen.
 */
@Composable
fun MissionFlow(
    missions: List<MissionInstance>,
    preview: Boolean,
    fallbackAfterMs: Long,
    onAllDone: () -> Unit,
    modifier: Modifier = Modifier,
    onInstanceDone: (MissionInstance) -> Unit = {},
) {
    val ctx = LocalContext.current
    var index by rememberSaveable { mutableIntStateOf(0) }
    var fallbackIndex by rememberSaveable { mutableIntStateOf(-1) }

    if (index >= missions.size) {
        LaunchedEffect(Unit) { onAllDone() }
        return
    }

    val planned = missions[index]
    val reason = remember(planned, preview) { if (preview) null else MissionAvailability.unavailableReason(ctx, planned.config) }
    val usingFallback = fallbackIndex == index || reason != null
    val effective: MissionInstance = if (usingFallback) fallbackFor(planned.config, planned.difficulty) else planned

    var offerFallback by remember(index) { mutableStateOf(false) }
    LaunchedEffect(index, usingFallback) {
        offerFallback = false
        if (!preview && !usingFallback && fallbackAfterMs > 0) {
            delay(fallbackAfterMs)
            offerFallback = true
        }
    }

    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            "Mission ${index + 1} of ${missions.size}  ·  ${effective.config.displayName}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (reason != null) {
            Text(
                "${planned.config.displayName} isn't available ($reason) — ${fallbackNote(planned.config)}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            // `key` gives each mission fresh state, including when we swap to the fallback.
            key(index, usingFallback) {
                MissionContent(effective.config, effective.difficulty, onDone = {
                    onInstanceDone(effective)
                    index++
                })
            }
        }
        if (offerFallback) {
            OutlinedButton(onClick = { fallbackIndex = index }, modifier = Modifier.fillMaxWidth()) {
                Text("Can't do this one? ${if (planned.config is VoiceMission) "Type it instead" else "Solve math instead"}")
            }
        }
    }
}

@Composable
fun MissionContent(cfg: MissionConfig, difficulty: Int, onDone: () -> Unit) {
    when (cfg) {
        is MathMission -> MathMissionUi(cfg, difficulty, onDone)
        is TypingMission -> TypingMissionUi(cfg, onDone)
        is ShakeMission -> ShakeMissionUi(cfg, onDone)
        is StepsMission -> StepsMissionUi(cfg, onDone)
        is LightMission -> LightMissionUi(cfg, onDone)
        is CodeMission -> CodeMissionUi(cfg, onDone)
        is VoiceMission -> VoiceMissionUi(cfg, onDone)
        is PhotoMission -> PhotoMissionUi(cfg, onDone)
        is MemoryMission -> MemoryMissionUi(cfg, onDone)
        is GameMission -> GameMissionUi(cfg, onDone)
    }
}

@Composable
internal fun MissionTitle(title: String, subtitle: String? = null) {
    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
    if (subtitle != null) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Spacer(Modifier.height(16.dp))
}
