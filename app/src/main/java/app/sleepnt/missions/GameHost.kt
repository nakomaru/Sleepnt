package app.sleepnt.missions

import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.sleepnt.games.GameStatus
import app.sleepnt.games.LevelUpGame
import app.sleepnt.games.MiniGame
import app.sleepnt.games.Offer
import app.sleepnt.games.Scene
import kotlin.math.min

/**
 * Runs and draws any [MiniGame]. Responsibilities:
 *  - frame loop, only while the screen is RESUMED (a game never burns battery in the background);
 *  - maps touch and tilt into the game's world coordinates;
 *  - "how to play" before the first frame, "try again" after a loss, level-up cards for Survivors;
 *  - tells the caller when a run ends via [onResult] (win or loss).
 */
@Composable
fun GameHost(
    create: () -> MiniGame,
    title: String,
    howTo: String,
    modifier: Modifier = Modifier,
    onResult: (MiniGame) -> Unit,
) {
    var attempt by rememberSaveable { mutableIntStateOf(0) }
    var started by rememberSaveable(attempt) { mutableStateOf(false) }
    val game = remember(attempt) { create() }
    var hud by remember(game) { mutableStateOf(game.hud) }
    var status by remember(game) { mutableStateOf(GameStatus.PLAYING) }
    var offers by remember(game) { mutableStateOf<List<Offer>?>(null) }
    var frame by remember(game) { mutableIntStateOf(0) }
    val scene = remember { Scene() }
    val haptic = LocalHapticFeedback.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val latestResult by rememberUpdatedState(onResult)

    LaunchedEffect(game, started) {
        if (!started) return@LaunchedEffect
        var reported = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = withFrameNanos { it }
            var hudAt = 0L
            var good = game.goodEvents
            var bad = game.badEvents
            while (game.status == GameStatus.PLAYING) {
                val now = withFrameNanos { it }
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.05f)
                last = now
                game.update(dt)
                frame++
                if (now - hudAt > 100_000_000L) { hudAt = now; hud = game.hud }
                val o = (game as? LevelUpGame)?.offers
                if (o !== offers) offers = o
                if (game.goodEvents != good) { good = game.goodEvents; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                if (game.badEvents != bad) { bad = game.badEvents; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            }
            hud = game.hud; status = game.status; frame++
            if (!reported) { reported = true; latestResult(game) }
        }
    }

    if (game.usesTilt) {
        val base = remember(game) { floatArrayOf(Float.NaN, Float.NaN) }
        SensorEffect(Sensor.TYPE_ACCELEROMETER, SensorManager.SENSOR_DELAY_GAME) { e ->
            if (base[0].isNaN()) { base[0] = e.values[0]; base[1] = e.values[1] }
            // right edge down makes x smaller; top edge down makes y smaller — so x flips, y doesn't
            game.tilt(-(e.values[0] - base[0]), e.values[1] - base[1])
        }
    }

    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(hud, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            GameCanvas(game, scene, frame, started)
            if (!started) {
                Overlay {
                    Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    Text(howTo, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Button(onClick = { started = true }) { Text("Start") }
                }
            } else if (status == GameStatus.LOST) {
                Overlay {
                    Text("Oops!", style = MaterialTheme.typography.headlineMedium)
                    Text("You've got this. One more go?", style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                    Button(onClick = { attempt++ }) { Text("Try again") }
                }
            } else if (status == GameStatus.WON) {
                Overlay { Text("Nice! 🎉", style = MaterialTheme.typography.headlineMedium) }
            }
            offers?.let { list ->
                Overlay {
                    Text("Level up! Pick one", style = MaterialTheme.typography.titleLarge)
                    list.forEachIndexed { i, o ->
                        Card(onClick = { (game as? LevelUpGame)?.choose(i) }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text("${o.emoji}  ${o.title}", style = MaterialTheme.typography.titleMedium)
                                Text(o.blurb, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Overlay(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(8.dp), contentAlignment = Alignment.Center) {
        Card(Modifier.fillMaxWidth(0.92f)) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

@Composable
private fun GameCanvas(game: MiniGame, scene: Scene, frame: Int, interactive: Boolean) {
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER } }
    Canvas(
        Modifier.fillMaxSize().pointerInput(game, interactive) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                if (!interactive) return@awaitEachGesture
                val scale = min(size.width / game.width, size.height / game.height)
                val ox = (size.width - game.width * scale) / 2f
                val oy = (size.height - game.height * scale) / 2f
                fun wx(p: Offset) = (p.x - ox) / scale
                fun wy(p: Offset) = (p.y - oy) / scale
                game.pointerDown(wx(down.position), wy(down.position))
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (change.changedToUp()) { game.pointerUp(wx(change.position), wy(change.position)); break }
                    if (change.positionChanged()) { game.pointerMove(wx(change.position), wy(change.position)); change.consume() }
                }
            }
        },
    ) {
        frame.let { } // reading `frame` here makes the canvas redraw whenever the sim advances
        scene.clear()
        game.draw(scene)
        val scale = min(size.width / game.width, size.height / game.height)
        val ox = (size.width - game.width * scale) / 2f
        val oy = (size.height - game.height * scale) / 2f
        drawRect(Color(scene.background)) // bars around the playfield blend in instead of looking like a hole
        clipRect(ox, oy, ox + game.width * scale, oy + game.height * scale) {
            drawRect(Color(scene.background), Offset(ox, oy), Size(game.width * scale, game.height * scale))
            for (op in scene.ops) when (op) {
                is Scene.Rect -> drawRoundRect(
                    Color(op.color), Offset(ox + op.x * scale, oy + op.y * scale), Size(op.w * scale, op.h * scale),
                    CornerRadius(op.corner * scale),
                )
                is Scene.Circle -> drawCircle(
                    Color(op.color), op.r * scale, Offset(ox + op.x * scale, oy + op.y * scale),
                    style = if (op.stroke > 0f) Stroke(op.stroke * scale) else Fill,
                )
                is Scene.Line -> drawLine(
                    Color(op.color), Offset(ox + op.x1 * scale, oy + op.y1 * scale), Offset(ox + op.x2 * scale, oy + op.y2 * scale),
                    strokeWidth = op.width * scale, cap = StrokeCap.Round,
                )
                is Scene.Label -> drawIntoCanvas { c ->
                    paint.textSize = op.size * scale
                    paint.color = op.color
                    c.nativeCanvas.drawText(op.text, ox + op.x * scale, oy + op.y * scale + op.size * scale * 0.35f, paint)
                }
            }
        }
    }
}
