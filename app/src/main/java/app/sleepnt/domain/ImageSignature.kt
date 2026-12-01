package app.sleepnt.domain

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A tiny, lighting-tolerant fingerprint of a scene, used by the "photo match" mission.
 *
 * It combines two cheap signals, both computed on-device from raw ARGB pixels:
 *  - **structure**: a 16×16 grid of mean luma, compared with zero-mean normalized cross-correlation
 *    (so brightness/contrast changes don't matter) and tried at ±1 cell of shift (so holding the
 *    phone slightly off doesn't matter);
 *  - **color**: a 16-bin hue / gray histogram, compared by histogram intersection.
 *
 * It answers "is this the same place / object?", not "is this the same pixel-perfect photo".
 * Limitation (by design, documented in DESIGN.md): it cannot tell a real scene from a photo *of*
 * the reference image shown on another screen.
 */
class ImageSignature private constructor(private val grid: FloatArray, private val hist: FloatArray) {

    /** 0..1, where ≳0.7 is "same scene" for typical use. */
    fun similarity(other: ImageSignature): Double {
        val structure = bestShiftCorrelation(grid, other.grid)
        var inter = 0f
        for (i in hist.indices) inter += min(hist[i], other.hist[i])
        return 0.7 * structure + 0.3 * inter
    }

    companion object {
        const val GRID = 16
        private const val HUE_BINS = 12
        private const val GRAY_BINS = 4

        fun fromArgb(pixels: IntArray, width: Int, height: Int): ImageSignature {
            require(width > 0 && height > 0 && pixels.size >= width * height) { "bad image dimensions" }
            val sums = FloatArray(GRID * GRID)
            val counts = IntArray(GRID * GRID)
            val hist = FloatArray(HUE_BINS + GRAY_BINS)
            val hsv = FloatArray(3)

            for (y in 0 until height) {
                val gy = min(GRID - 1, y * GRID / height)
                for (x in 0 until width) {
                    val px = pixels[y * width + x]
                    val r = (px shr 16) and 0xFF
                    val g = (px shr 8) and 0xFF
                    val b = px and 0xFF
                    val luma = 0.299f * r + 0.587f * g + 0.114f * b
                    val cell = gy * GRID + min(GRID - 1, x * GRID / width)
                    sums[cell] += luma
                    counts[cell]++
                    rgbToHsv(r, g, b, hsv)
                    if (hsv[1] < 0.2f || hsv[2] < 0.15f) {
                        hist[HUE_BINS + min(GRAY_BINS - 1, (luma / 256f * GRAY_BINS).toInt())] += 1f
                    } else {
                        hist[min(HUE_BINS - 1, (hsv[0] / 360f * HUE_BINS).toInt())] += 1f
                    }
                }
            }
            val total = (width * height).toFloat()
            for (i in hist.indices) hist[i] /= total
            val grid = FloatArray(GRID * GRID) { if (counts[it] == 0) 0f else sums[it] / counts[it] }
            return ImageSignature(grid, hist)
        }

        private fun bestShiftCorrelation(a: FloatArray, b: FloatArray): Double {
            var best = 0.0
            for (dy in -1..1) for (dx in -1..1) best = max(best, ncc(a, b, dx, dy))
            return best
        }

        /** NCC between `a` and `b` shifted by (dx,dy), over the overlapping region only. Clamped to 0..1. */
        private fun ncc(a: FloatArray, b: FloatArray, dx: Int, dy: Int): Double {
            var n = 0
            var sa = 0.0; var sb = 0.0
            for (y in 0 until GRID) for (x in 0 until GRID) {
                val bx = x + dx; val by = y + dy
                if (bx !in 0 until GRID || by !in 0 until GRID) continue
                sa += a[y * GRID + x]; sb += b[by * GRID + bx]; n++
            }
            if (n == 0) return 0.0
            val ma = sa / n; val mb = sb / n
            var cov = 0.0; var va = 0.0; var vb = 0.0
            for (y in 0 until GRID) for (x in 0 until GRID) {
                val bx = x + dx; val by = y + dy
                if (bx !in 0 until GRID || by !in 0 until GRID) continue
                val da = a[y * GRID + x] - ma
                val db = b[by * GRID + bx] - mb
                cov += da * db; va += da * da; vb += db * db
            }
            if (va < 1e-6 || vb < 1e-6) return 0.0 // featureless image (lens covered, white wall): no evidence
            return (cov / sqrt(va * vb)).coerceIn(0.0, 1.0)
        }

        // android.graphics.Color.RGBToHSV, reimplemented so this stays testable off-device.
        private fun rgbToHsv(r: Int, g: Int, b: Int, out: FloatArray) {
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val d = (mx - mn).toFloat()
            out[2] = mx / 255f
            out[1] = if (mx == 0) 0f else d / mx
            out[0] = when {
                d == 0f -> 0f
                mx == r -> 60f * (((g - b) / d) % 6f)
                mx == g -> 60f * (((b - r) / d) + 2f)
                else -> 60f * (((r - g) / d) + 4f)
            }.let { if (it < 0) it + 360f else it }
        }
    }
}
