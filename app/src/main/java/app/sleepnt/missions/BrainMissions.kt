package app.sleepnt.missions

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sleepnt.domain.MathProblems
import app.sleepnt.domain.MemoryGame
import app.sleepnt.domain.PhrasePool
import app.sleepnt.domain.TextSimilarity
import app.sleepnt.model.MathMission
import app.sleepnt.model.MemoryMission
import app.sleepnt.model.TypingMission
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun MathMissionUi(cfg: MathMission, level: Int, onDone: () -> Unit) {
    val seed = rememberSaveable { Random.nextLong() }
    var solved by rememberSaveable { mutableIntStateOf(0) }
    var input by rememberSaveable { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val problem = remember(solved) { MathProblems.generate(level, Random(seed + solved)) }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Solve it", "Problem ${solved + 1} of ${cfg.count}")
        Text("${problem.text} = ?", style = MaterialTheme.typography.displaySmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(12.dp))
        Text(
            input.ifEmpty { "…" },
            style = MaterialTheme.typography.displayMedium,
            color = if (wrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(12.dp))
        Keypad(
            onDigit = { if (input.length < 9) { input += it; wrong = false } },
            onBackspace = { input = input.dropLast(1); wrong = false },
            onSubmit = {
                if (input.toLongOrNull() == problem.answer.toLong()) {
                    input = ""
                    solved++
                    if (solved >= cfg.count) onDone()
                } else {
                    wrong = true
                    input = ""
                }
            },
        )
    }
}

@Composable
private fun Keypad(onDigit: (Char) -> Unit, onBackspace: () -> Unit, onSubmit: () -> Unit) {
    val rows = listOf("123", "456", "789")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { d -> KeyButton(d.toString(), Modifier.weight(1f)) { onDigit(d) } }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KeyButton("⌫", Modifier.weight(1f), onBackspace)
            KeyButton("0", Modifier.weight(1f)) { onDigit('0') }
            Button(onClick = onSubmit, modifier = Modifier.weight(1f).height(64.dp)) { Text("OK", style = MaterialTheme.typography.titleLarge) }
        }
    }
}

@Composable
private fun KeyButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick, modifier = modifier.height(64.dp)) { Text(label, style = MaterialTheme.typography.headlineSmall) }
}

@Composable
fun TypingMissionUi(cfg: TypingMission, onDone: () -> Unit) {
    val seed = rememberSaveable { Random.nextLong() }
    var done by rememberSaveable { mutableIntStateOf(0) }
    var text by rememberSaveable { mutableStateOf("") }
    val phrases = cfg.phrases.ifEmpty { listOf(PhrasePool.pick(3)) }
    val target = remember(done) { phrases[Random(seed + done).nextInt(phrases.size)] }
    val normTarget = TextSimilarity.normalize(target)
    val onTrack = TextSimilarity.normalize(text).let { normTarget.startsWith(it) }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Type it exactly", "Phrase ${done + 1} of ${cfg.count}")
        Text("“$target”", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                if (TextSimilarity.typedMatches(it, target)) {
                    text = ""
                    done++
                    if (done >= cfg.count) onDone()
                }
            },
            isError = !onTrack,
            supportingText = { if (!onTrack) Text("Doesn't match — check the last word") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
fun MemoryMissionUi(cfg: MemoryMission, onDone: () -> Unit) {
    val game = remember { MemoryGame(rounds = cfg.rounds, startLength = cfg.startLength) }
    var lit by remember { mutableIntStateOf(-1) }
    var showing by remember { mutableStateOf(true) }
    var replay by remember { mutableIntStateOf(0) }
    var round by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("Watch the pattern…") }

    LaunchedEffect(replay) {
        showing = true
        message = "Watch the pattern…"
        delay(600)
        for (t in game.pattern) {
            lit = t; delay(500)
            lit = -1; delay(200)
        }
        showing = false
        message = "Your turn"
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Repeat the pattern", "Round ${round + 1} of ${cfg.rounds}")
        Text(message, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(0.8f)) {
            for (r in 0 until 3) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in 0 until 3) {
                    val tile = r * 3 + c
                    Box(
                        Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (lit == tile) Color(0xFFFFC107) else MaterialTheme.colorScheme.secondaryContainer)
                            .clickable(enabled = !showing) {
                                when (game.press(tile)) {
                                    MemoryGame.Result.CORRECT -> Unit
                                    MemoryGame.Result.ROUND_COMPLETE -> { round = game.currentRound; replay++ }
                                    MemoryGame.Result.WON -> onDone()
                                    MemoryGame.Result.WRONG -> { game.restartRound(); message = "Wrong — new pattern"; replay++ }
                                }
                            },
                    )
                }
            }
        }
    }
}
