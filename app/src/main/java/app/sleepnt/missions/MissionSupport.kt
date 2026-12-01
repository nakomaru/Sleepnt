package app.sleepnt.missions

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.speech.SpeechRecognizer
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.CameraSelector
import androidx.camera.core.UseCase
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.sleepnt.model.CodeMission
import app.sleepnt.model.LightMission
import app.sleepnt.model.MissionConfig
import app.sleepnt.model.PhotoMission
import app.sleepnt.model.ShakeMission
import app.sleepnt.model.StepsMission
import app.sleepnt.model.VoiceMission
import app.sleepnt.domain.CodeDecoder
import android.os.SystemClock
import java.io.File
import java.util.concurrent.Executors

/** Per-ring settings the missions need from the surrounding alarm. */
data class MissionEnv(val duckDuringVoice: Boolean = true, val preview: Boolean = false)

val LocalMissionEnv = compositionLocalOf { MissionEnv() }

object MissionAvailability {
    fun requiredPermissions(cfg: MissionConfig): List<String> = when (cfg) {
        is CodeMission, is PhotoMission -> listOf(Manifest.permission.CAMERA)
        is VoiceMission -> listOf(Manifest.permission.RECORD_AUDIO)
        is StepsMission ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) listOf(Manifest.permission.ACTIVITY_RECOGNITION) else emptyList()
        else -> emptyList()
    }

    fun missingPermissions(ctx: Context, cfg: MissionConfig): List<String> =
        requiredPermissions(cfg).filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }

    fun referenceFile(ctx: Context, name: String) = File(File(ctx.filesDir, "refs"), name)

    /**
     * Why [cfg] can't run on this device right now, or null if it can. A mission that can't run
     * must never trap the user in the alarm — the flow substitutes a math mission instead.
     */
    fun unavailableReason(ctx: Context, cfg: MissionConfig): String? {
        missingPermissions(ctx, cfg).firstOrNull()?.let { return "${it.substringAfterLast('.').lowercase().replace('_', ' ')} permission is not granted" }
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        fun has(type: Int) = sm.getDefaultSensor(type) != null
        return when (cfg) {
            is ShakeMission -> if (!has(Sensor.TYPE_ACCELEROMETER)) "no accelerometer" else null
            is StepsMission -> if (!has(Sensor.TYPE_STEP_COUNTER) && !has(Sensor.TYPE_STEP_DETECTOR)) "no step sensor" else null
            is LightMission -> if (!has(Sensor.TYPE_LIGHT)) "no light sensor" else null
            is VoiceMission -> if (!SpeechRecognizer.isRecognitionAvailable(ctx)) "speech recognition unavailable" else null
            is CodeMission -> if (!ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)) "no camera" else null
            is PhotoMission -> when {
                !ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) -> "no camera"
                cfg.referenceFile.isBlank() || !referenceFile(ctx, cfg.referenceFile).exists() -> "reference photo is missing"
                else -> null
            }
            else -> null
        }
    }
}

/** Subscribe to a hardware sensor for as long as the composable is on screen. */
@Composable
fun SensorEffect(sensorType: Int, rate: Int = SensorManager.SENSOR_DELAY_GAME, onEvent: (SensorEvent) -> Unit) {
    val ctx = LocalContext.current
    val latest by rememberUpdatedState(onEvent)
    DisposableEffect(sensorType) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(sensorType)
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) = latest(event)
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) sm.registerListener(listener, sensor, rate)
        onDispose { sm.unregisterListener(listener) }
    }
}

/**
 * Back-camera preview with optional per-frame analysis and/or a still-capture use case.
 * [analyzer] must close each ImageProxy it receives.
 */
@Composable
fun CameraView(
    modifier: Modifier = Modifier,
    analyzer: ImageAnalysis.Analyzer? = null,
    onImageCapture: ((ImageCapture) -> Unit)? = null,
) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FILL_CENTER } }
    val latestAnalyzer by rememberUpdatedState(analyzer)
    val hasAnalyzer = analyzer != null

    DisposableEffect(owner, hasAnalyzer) {
        val executor = Executors.newSingleThreadExecutor()
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.surfaceProvider = previewView.surfaceProvider }
            val cases = mutableListOf<UseCase>(preview)
            if (hasAnalyzer) {
                cases += ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { ia -> ia.setAnalyzer(executor) { proxy -> latestAnalyzer?.analyze(proxy) ?: proxy.close() } }
            }
            if (onImageCapture != null) {
                val capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                cases += capture
                onImageCapture(capture)
            }
            runCatching {
                provider.unbindAll()
                provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, *cases.toTypedArray())
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            runCatching { future.get().unbindAll() }
            executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}


/** The Y (brightness) plane of a camera frame as a tightly packed array. */
internal fun ImageProxy.lumaBytes(): ByteArray {
    val plane = planes[0]
    val buf = plane.buffer.apply { rewind() }
    val w = width
    val h = height
    val rowStride = plane.rowStride
    val out = ByteArray(w * h)
    if (rowStride == w) {
        buf.get(out, 0, w * h)
    } else {
        for (row in 0 until h) {
            buf.position(row * rowStride)
            buf.get(out, row * w, w)
        }
    }
    return out
}

/**
 * Camera frame analyzer that looks for a QR code / barcode. Throttled: decoding every frame would
 * burn battery for no gain, since a code held in view is found within a few tries.
 */
fun codeAnalyzer(minIntervalMs: Long = 150, onCode: (String) -> Unit): ImageAnalysis.Analyzer {
    val decoder = CodeDecoder()
    var last = 0L
    return ImageAnalysis.Analyzer { proxy ->
        try {
            val now = SystemClock.elapsedRealtime()
            if (now - last >= minIntervalMs) {
                last = now
                decoder.decode(proxy.lumaBytes(), proxy.width, proxy.height)?.let(onCode)
            }
        } finally {
            proxy.close()
        }
    }
}
