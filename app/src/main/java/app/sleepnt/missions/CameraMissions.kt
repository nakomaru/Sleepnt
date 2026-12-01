package app.sleepnt.missions

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import app.sleepnt.domain.ImageSignature
import app.sleepnt.model.CodeMission
import app.sleepnt.model.PhotoMission
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private val main = Handler(Looper.getMainLooper())

/** Camera frame upright (sensor rotation applied) so it lines up with a portrait reference photo. */
internal fun ImageProxy.uprightBitmap(): Bitmap {
    val raw = toBitmap()
    val rot = imageInfo.rotationDegrees
    if (rot == 0) return raw
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, Matrix().apply { postRotate(rot.toFloat()) }, true)
}

@Composable
fun CodeMissionUi(cfg: CodeMission, onDone: () -> Unit) {
    val finished = remember { AtomicBoolean(false) }
    var wrongCode by remember { mutableStateOf(false) }

    val analyzer = remember {
        codeAnalyzer { value ->
            // No codes registered = accept any (fail-open); otherwise it must be one of yours.
            val ok = cfg.codes.isEmpty() || cfg.codes.any { it.payload == value }
            if (ok && finished.compareAndSet(false, true)) main.post { onDone() }
            else if (!ok) main.post { wrongCode = true }
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle(
            "Scan your code",
            if (cfg.codes.isEmpty()) "Scan any QR code or barcode"
            else "Find and scan: " + cfg.codes.joinToString(" or ") { it.label.ifBlank { "your code" } },
        )
        CameraView(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(16.dp)), analyzer = analyzer)
        if (wrongCode) Text("That's not the right code", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
fun PhotoMissionUi(cfg: PhotoMission, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val reference = remember(cfg.referenceFile) {
        runCatching { BitmapFactory.decodeFile(MissionAvailability.referenceFile(ctx, cfg.referenceFile).path) }.getOrNull()
    }
    val refSignature = remember(reference) { reference?.let { signatureOf(it) } }
    val threshold = cfg.minSimilarityPercent / 100.0
    val finished = remember { AtomicBoolean(false) }
    val streak = remember { AtomicInteger(0) }
    var score by remember { mutableFloatStateOf(0f) }

    val analyzer = remember(refSignature) {
        var last = 0L
        ImageAnalysis.Analyzer { proxy ->
            try {
                val now = android.os.SystemClock.elapsedRealtime()
                val ref = refSignature
                if (ref != null && now - last >= 150) { // throttled: ~6 fps is plenty and saves battery
                    last = now
                    val s = ref.similarity(signatureOf(proxy.uprightBitmap()))
                    main.post { score = s.toFloat() }
                    // Several consecutive good frames: one lucky frame while swinging the phone doesn't count.
                    if (s >= threshold) {
                        if (streak.incrementAndGet() >= HOLD_FRAMES && finished.compareAndSet(false, true)) main.post { onDone() }
                    } else streak.set(0)
                }
            } finally {
                proxy.close()
            }
        }
    }

    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        MissionTitle("Go to the spot", "Point the camera at " + cfg.label.ifBlank { "the place in the photo" } + " from where you took the photo")
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (reference != null) {
                Image(
                    reference.asImageBitmap(), contentDescription = "Reference photo",
                    modifier = Modifier.size(width = 90.dp, height = 120.dp).clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop,
                )
                Spacer(Modifier.width(12.dp))
            }
            CameraView(Modifier.weight(1f).height(300.dp).clip(RoundedCornerShape(16.dp)), analyzer = analyzer)
        }
        Spacer(Modifier.height(12.dp))
        Text("Match: ${(score * 100).toInt()}%  (need ${cfg.minSimilarityPercent}%)", style = MaterialTheme.typography.titleMedium)
        LinearProgressIndicator(progress = { (score / threshold.toFloat()).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
    }
}

private const val HOLD_FRAMES = 4
private const val SIG_W = 48
private const val SIG_H = 64

internal fun signatureOf(bitmap: Bitmap): ImageSignature {
    val small = Bitmap.createScaledBitmap(bitmap, SIG_W, SIG_H, true)
    val px = IntArray(SIG_W * SIG_H)
    small.getPixels(px, 0, SIG_W, 0, 0, SIG_W, SIG_H)
    return ImageSignature.fromArgb(px, SIG_W, SIG_H)
}
