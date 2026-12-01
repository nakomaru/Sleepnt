package app.sleepnt.missions

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.sleepnt.domain.PhrasePool
import app.sleepnt.domain.TextSimilarity
import app.sleepnt.model.VoiceMission
import app.sleepnt.ring.AlarmService
import kotlin.random.Random

/**
 * Say the shown phrase out loud. Recognition is on-device where available; a hit is any
 * hypothesis (partial or final) whose similarity to the phrase clears the threshold, so a
 * recognizer slip ("a wake" for "awake") doesn't lock anyone out, but mumbling won't pass.
 *
 * While listening the alarm is *ducked* (not stopped): the mic would otherwise only hear the alarm.
 */
@Composable
fun VoiceMissionUi(cfg: VoiceMission, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val env = LocalMissionEnv.current
    val seed = rememberSaveable { Random.nextLong() }
    var done by rememberSaveable { mutableIntStateOf(0) }
    var heard by remember { mutableStateOf("") }
    var score by remember { mutableFloatStateOf(0f) }
    val phrases = cfg.phrases.ifEmpty { listOf(PhrasePool.pick(3)) }
    val target = remember(done) { phrases[Random(seed + done).nextInt(phrases.size)] }
    val threshold = cfg.minSimilarityPercent / 100.0

    val latestTarget by rememberUpdatedState(target)
    val latestOnDone by rememberUpdatedState(onDone)

    DisposableEffect(Unit) {
        if (env.duckDuringVoice) AlarmService.setDucked(true)
        val handler = Handler(Looper.getMainLooper())
        val recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
        var destroyed = false
        var completed = 0
        val total = cfg.repeats

        lateinit var listen: () -> Unit
        fun restart(delayMs: Long) { if (!destroyed) handler.postDelayed({ listen() }, delayMs) }

        fun evaluate(hyps: List<String>, final: Boolean) {
            if (hyps.isEmpty()) { if (final) restart(300); return }
            heard = hyps.first()
            val best = TextSimilarity.best(hyps, latestTarget)
            score = best.toFloat()
            if (best >= threshold) {
                completed++
                done = completed
                if (completed >= total) { latestOnDone(); return }
                heard = ""; score = 0f
                recognizer.cancel()
                restart(400)
            } else if (final) restart(300)
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle) = evaluate(results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty(), true)
            override fun onPartialResults(partial: Bundle) = evaluate(partial.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty(), false)
            override fun onError(error: Int) {
                // No speech / no match are normal while someone is still waking up: just keep listening.
                if (error != SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) restart(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1000 else 400)
            }
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        listen = {
            if (!destroyed) {
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                cfg.language?.let { intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
                runCatching { recognizer.startListening(intent) }
            }
        }
        listen()

        onDispose {
            destroyed = true
            handler.removeCallbacksAndMessages(null)
            runCatching { recognizer.destroy() }
            if (env.duckDuringVoice) AlarmService.setDucked(false)
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Say it out loud", "Phrase ${done + 1} of ${cfg.repeats}")
        Text("“$target”", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        Text(if (heard.isBlank()) "Listening…" else "Heard: $heard", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(progress = { (score / threshold.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        Text("Match ${(score * 100).toInt()}% (need ${cfg.minSimilarityPercent}%)", style = MaterialTheme.typography.labelMedium)
    }
}
