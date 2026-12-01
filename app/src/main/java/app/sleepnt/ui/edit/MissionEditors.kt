@file:OptIn(ExperimentalLayoutApi::class)

package app.sleepnt.ui.edit

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.sleepnt.missions.codeAnalyzer
import app.sleepnt.missions.CameraView
import app.sleepnt.missions.MissionAvailability
import app.sleepnt.games.Stages
import app.sleepnt.model.GameId
import app.sleepnt.model.CodeMission
import app.sleepnt.model.GameMission
import app.sleepnt.model.LightMission
import app.sleepnt.model.MathMission
import app.sleepnt.model.MemoryMission
import app.sleepnt.model.MissionConfig
import app.sleepnt.model.displayName
import app.sleepnt.ui.common.OptionPicker
import app.sleepnt.ui.common.PresetSlider
import app.sleepnt.model.PhotoMission
import app.sleepnt.model.RegisteredCode
import app.sleepnt.model.ShakeMission
import app.sleepnt.model.StepsMission
import app.sleepnt.model.TypingMission
import app.sleepnt.model.VoiceMission
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

/** Human summary shown on the mission row. */
fun MissionConfig.summary(): String = when (this) {
    is MathMission -> "$count problem${if (count > 1) "s" else ""} per round"
    is TypingMission -> "$count phrase${if (count > 1) "s" else ""}"
    is ShakeMission -> "$shakes shakes"
    is StepsMission -> "$steps steps"
    is LightMission -> "≥ $minLux lux for ${holdSeconds}s"
    is CodeMission -> if (codes.isEmpty()) "any code (none registered!)" else codes.joinToString { it.label.ifBlank { "code" } }
    is VoiceMission -> "$repeats × say a phrase · ${minSimilarityPercent}% match"
    is PhotoMission -> if (referenceFile.isBlank()) "no reference photo yet!" else (label.ifBlank { "photo" } + " · ${minSimilarityPercent}% match")
    is MemoryMission -> "$rounds rounds"
    is GameMission -> "${game.goalLabel}: $goal · speed $speed"
}

/** Does this mission still need setup before it can work? */
fun MissionConfig.needsSetup(): String? = when (this) {
    is CodeMission -> if (codes.isEmpty()) "Register a code to scan" else null
    is PhotoMission -> if (referenceFile.isBlank()) "Take the reference photo" else null
    else -> null
}

/** Level names shared by every difficulty picker. Index = level. */
internal val difficultyNames = listOf("", "Gentle", "Easy", "Normal", "Hard", "Brutal")

/** A few evenly spaced goal values across a game's range, so goals move in useful jumps. */
internal fun goalPresets(range: IntRange): List<Int> =
    listOf(0f, 0.25f, 0.5f, 0.75f, 1f).map { (range.first + (range.last - range.first) * it).toInt() }.distinct()

@Composable
fun MissionEditorDialog(initial: MissionConfig, onDismiss: () -> Unit, onSave: (MissionConfig) -> Unit) {
    var cfg by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(cfg.displayName) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (val c = cfg) {
                    is MathMission -> PresetSlider("Problems per round", c.count, listOf(1, 2, 3, 5, 8, 10), onChange = { cfg = c.copy(count = it) })
                    is TypingMission -> {
                        LinesField("Sentences, one per line. Leave blank for built-in sentences.", c.phrases) { cfg = c.copy(phrases = it) }
                        PresetSlider("Sentences to type", c.count, listOf(1, 2, 3), onChange = { cfg = c.copy(count = it) })
                    }
                    is ShakeMission -> {
                        PresetSlider("Shakes", c.shakes, listOf(10, 20, 30, 50, 75, 100), onChange = { cfg = c.copy(shakes = it) })
                        OptionPicker("Sensitivity", listOf(1, 2, 3, 4, 5), c.sensitivity, { sensitivityName(it) }) { cfg = c.copy(sensitivity = it) }
                    }
                    is StepsMission -> PresetSlider("Steps", c.steps, listOf(10, 20, 30, 50, 100, 150, 200, 300), onChange = { cfg = c.copy(steps = it) })
                    is LightMission -> {
                        PresetSlider("Brightness", c.minLux, listOf(50, 100, 150, 250, 500, 1000), { "$it lux" }) { cfg = c.copy(minLux = it) }
                        Text("Indoor lights are about 100 to 500 lux. Overcast outdoors is over 1000.", style = MaterialTheme.typography.bodySmall)
                        PresetSlider("Hold for", c.holdSeconds, listOf(2, 3, 5, 10, 15, 30), { "$it s" }) { cfg = c.copy(holdSeconds = it) }
                    }
                    is CodeMission -> CodeEditor(c) { cfg = it }
                    is VoiceMission -> {
                        LinesField("Sentences, one per line. Leave blank for built-in sentences.", c.phrases) { cfg = c.copy(phrases = it) }
                        PresetSlider("Say each sentence", c.repeats, listOf(1, 2, 3, 5), { "$it time${if (it > 1) "s" else ""}" }) { cfg = c.copy(repeats = it) }
                        PresetSlider("Match needed", c.minSimilarityPercent, listOf(60, 70, 80, 90, 95), { "$it%" }) { cfg = c.copy(minSimilarityPercent = it) }
                        OutlinedTextField(
                            value = c.language.orEmpty(),
                            onValueChange = { cfg = c.copy(language = it.ifBlank { null }) },
                            label = { Text("Language, like en-US (blank = your phone's)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    is PhotoMission -> PhotoEditor(c) { cfg = it }
                    is MemoryMission -> {
                        PresetSlider("Rounds", c.rounds, listOf(2, 3, 4, 6, 8)) { cfg = c.copy(rounds = it) }
                        PresetSlider("Starting length", c.startLength, listOf(2, 3, 4, 5, 6)) { cfg = c.copy(startLength = it) }
                    }
                    is GameMission -> GameEditor(c) { cfg = it }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(cfg) }) { Text("Done") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private fun sensitivityName(level: Int) = listOf("", "Hard shakes", "Firm", "Normal", "Light", "Very light").getOrElse(level) { "Normal" }

@Composable
private fun LinesField(label: String, lines: List<String>, onChange: (List<String>) -> Unit) {
    var text by remember { mutableStateOf(lines.joinToString("\n")) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; onChange(it.lines().map(String::trim).filter(String::isNotEmpty)) },
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth().height(140.dp),
    )
}

@Composable
private fun GameEditor(c: GameMission, onChange: (GameMission) -> Unit) {
    Text(c.game.howTo, style = MaterialTheme.typography.bodyMedium)
    PresetSlider(c.game.goalLabel.replaceFirstChar(Char::uppercase), c.goal, goalPresets(c.game.goalRange), onChange = { onChange(c.copy(goal = it)) })
    PresetSlider(
        "Speed", c.speed, listOf(1, 3, 5, 8),
        { when (it) { 1 -> "Slow"; 3 -> "Normal"; 5 -> "Fast"; else -> "Frantic" } },
    ) { onChange(c.copy(speed = it)) }
    if (c.game == GameId.SURVIVORS) {
        OptionPicker("Stage", Stages.all, Stages.byId(c.variant), { "${it.emoji}  ${it.name}" }, forceMenu = true) { onChange(c.copy(variant = it.id)) }
    }
}

// ── QR / barcode registration ──

@Composable
private fun CodeEditor(c: CodeMission, onChange: (CodeMission) -> Unit) {
    var scanning by remember { mutableStateOf(false) }
    var pendingLabel by remember { mutableStateOf("") }
    Text(
        "Print or stick a QR code / barcode somewhere you have to walk to (bathroom mirror, kitchen). " +
            "Any code works — even a cereal box barcode.",
        style = MaterialTheme.typography.bodySmall,
    )
    c.codes.forEachIndexed { i, code ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("${code.label.ifBlank { "Code ${i + 1}" }}  (${code.payload.take(14)}${if (code.payload.length > 14) "…" else ""})", Modifier.weight(1f))
            TextButton(onClick = { onChange(c.copy(codes = c.codes - code)) }) { Text("Remove") }
        }
    }
    if (!scanning) {
        OutlinedTextField(value = pendingLabel, onValueChange = { pendingLabel = it }, label = { Text("Label for next code (e.g. Bathroom)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = { scanning = true }) { Text("Scan a code to register") }
    } else {
        val got = remember { AtomicBoolean(false) }
        val analyzer = remember {
            codeAnalyzer { v ->
                if (got.compareAndSet(false, true)) {
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        onChange(c.copy(codes = c.codes.filterNot { it.payload == v } + RegisteredCode(v, pendingLabel.trim())))
                        pendingLabel = ""; scanning = false
                    }
                }
            }
        }
        CameraView(Modifier.fillMaxWidth().height(220.dp).clip(RoundedCornerShape(12.dp)), analyzer = analyzer)
        TextButton(onClick = { scanning = false }) { Text("Cancel scan") }
    }
}

// ── Reference photo for camera-based location matching ──

@Composable
private fun PhotoEditor(c: PhotoMission, onChange: (PhotoMission) -> Unit) {
    val ctx = LocalContext.current
    var capturing by remember { mutableStateOf(false) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    OutlinedTextField(value = c.label, onValueChange = { onChange(c.copy(label = it)) }, label = { Text("What is it? (e.g. Kitchen sink)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Text(
        "Stand where you want to be forced to go and photograph the spot. At alarm time the camera must see it again. " +
            "Pick something distinctive, in the same orientation you'll hold the phone.",
        style = MaterialTheme.typography.bodySmall,
    )

    val current = remember(c.referenceFile, capturing) {
        if (c.referenceFile.isBlank()) null
        else runCatching { BitmapFactory.decodeFile(MissionAvailability.referenceFile(ctx, c.referenceFile).path) }.getOrNull()
    }
    if (!capturing) {
        current?.let {
            Image(it.asImageBitmap(), "Reference photo", Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
        }
        Button(onClick = { capturing = true; error = null }) { Text(if (current == null) "Take reference photo" else "Retake") }
    } else {
        CameraView(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(12.dp)), onImageCapture = { capture = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val ic = capture ?: return@Button
                ic.takePicture(ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageCapturedCallback() {
                    override fun onCaptureSuccess(image: ImageProxy) {
                        try {
                            val upright = image.toBitmap().let { raw ->
                                val m = Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }
                                Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                            }
                            val scaled = Bitmap.createScaledBitmap(upright, 480, (480f * upright.height / upright.width).toInt(), true)
                            val dir = File(ctx.filesDir, "refs").apply { mkdirs() }
                            val name = "${UUID.randomUUID()}.jpg"
                            FileOutputStream(File(dir, name)).use { scaled.compress(Bitmap.CompressFormat.JPEG, 88, it) }
                            if (c.referenceFile.isNotBlank()) File(dir, c.referenceFile).delete()
                            onChange(c.copy(referenceFile = name))
                            capturing = false
                        } catch (e: Exception) {
                            error = "Couldn't save the photo: ${e.message}"
                        } finally {
                            image.close()
                        }
                    }
                    override fun onError(exception: ImageCaptureException) { error = "Capture failed: ${exception.message}" }
                })
            }) { Text("Capture") }
            OutlinedButton(onClick = { capturing = false }) { Text("Cancel") }
        }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    PresetSlider("Match needed", c.minSimilarityPercent, listOf(60, 70, 80, 90, 95), { "$it%" }) { onChange(c.copy(minSimilarityPercent = it)) }
    Text("Lower = more forgiving of angle and lighting; higher = harder to fake.", style = MaterialTheme.typography.bodySmall)
}
