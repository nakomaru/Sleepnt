package app.sleepnt.domain

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

// ───────────────────────────── Math ─────────────────────────────

data class MathProblem(val text: String, val answer: Int)

object MathProblems {
    /** Difficulty 1 (single operation, small) … 5 (multi-step, 2-digit × 2-digit, exact division). */
    fun generate(difficulty: Int, r: Random): MathProblem = when (difficulty.coerceIn(1, 5)) {
        1 -> {
            val a = r.nextInt(2, 21)
            val b = r.nextInt(2, 21)
            if (r.nextBoolean()) MathProblem("$a + $b", a + b)
            else MathProblem("${max(a, b)} − ${min(a, b)}", abs(a - b))
        }
        2 -> if (r.nextBoolean()) {
            val a = r.nextInt(10, 100)
            val b = r.nextInt(10, 100)
            if (r.nextBoolean()) MathProblem("$a + $b", a + b)
            else MathProblem("${max(a, b)} − ${min(a, b)}", abs(a - b))
        } else {
            val a = r.nextInt(3, 10)
            val b = r.nextInt(3, 13)
            MathProblem("$a × $b", a * b)
        }
        3 -> {
            val a = r.nextInt(12, 30)
            val b = r.nextInt(3, 10)
            val c = r.nextInt(10, 100)
            MathProblem("$a × $b + $c", a * b + c)
        }
        4 -> if (r.nextBoolean()) {
            val a = r.nextInt(10, 60)
            val b = r.nextInt(10, 60)
            val c = r.nextInt(3, 10)
            MathProblem("($a + $b) × $c", (a + b) * c)
        } else {
            val a = r.nextInt(13, 50)
            val b = r.nextInt(6, 20)
            val c = r.nextInt(20, minOf(200, a * b - 5)) // keep the answer positive
            MathProblem("$a × $b − $c", a * b - c)
        }
        else -> when (r.nextInt(3)) {
            0 -> {
                val a = r.nextInt(21, 100)
                val b = r.nextInt(11, 30)
                val c = r.nextInt(10, minOf(500, a * b - 5))
                MathProblem("$a × $b − $c", a * b - c)
            }
            1 -> {
                val a = r.nextInt(40, 200)
                val b = r.nextInt(10, a)
                val c = r.nextInt(3, 13)
                val d = r.nextInt(10, 100)
                MathProblem("($a − $b) × $c + $d", (a - b) * c + d)
            }
            else -> {
                val y = r.nextInt(3, 13)
                val q = r.nextInt(12, 60)
                val z = r.nextInt(10, 200)
                MathProblem("${y * q} ÷ $y + $z", q + z)
            }
        }
    }
}

// ───────────────────────────── Text ─────────────────────────────

object TextSimilarity {
    private val punctuation = Regex("[^\\p{L}\\p{N}\\s]")
    private val spaces = Regex("\\s+")

    fun normalize(s: String): String = s.lowercase().replace(punctuation, "").replace(spaces, " ").trim()

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.length]
    }

    /** 0..1 similarity after normalizing case, punctuation and spacing. */
    fun similarity(spoken: String, target: String): Double {
        val a = normalize(spoken)
        val b = normalize(target)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        // Speech recognizers often prepend/append stray words; containing the whole target is a hit.
        if (a.contains(b)) return 1.0
        return 1.0 - levenshtein(a, b).toDouble() / max(a.length, b.length)
    }

    /** Best score among several recognizer hypotheses. */
    fun best(hypotheses: List<String>, target: String): Double = hypotheses.maxOfOrNull { similarity(it, target) } ?: 0.0

    /** Typing check: forgiving about case / punctuation / spacing, strict about the words. */
    fun typedMatches(typed: String, target: String): Boolean = normalize(typed) == normalize(target)
}

// ───────────────────────────── Shake ─────────────────────────────

/** Counts distinct shakes from raw accelerometer samples (m/s²). */
class ShakeDetector(sensitivity: Int, private val minIntervalMs: Long = 250) {
    private val thresholdG = when (sensitivity.coerceIn(1, 5)) { 1 -> 3.0f; 2 -> 2.6f; 3 -> 2.3f; 4 -> 2.0f; else -> 1.8f }
    private var lastMs = Long.MIN_VALUE / 2
    var count = 0
        private set

    /** Returns true if this sample registered a new shake. */
    fun onSample(x: Float, y: Float, z: Float, timeMs: Long): Boolean {
        val g = sqrt(x * x + y * y + z * z) / 9.80665f
        if (g < thresholdG || timeMs - lastMs < minIntervalMs) return false
        lastMs = timeMs
        count++
        return true
    }
}

// ───────────────────────────── Steps ─────────────────────────────

class StepTracker(val goal: Int) {
    private var baseline: Float? = null
    var steps = 0
        private set
    val done: Boolean get() = steps >= goal

    /** TYPE_STEP_COUNTER reports steps since boot; the first reading becomes our zero. */
    fun onCounter(total: Float) {
        val b = baseline
        if (b == null || total < b) baseline = total // first sample, or the counter was reset
        steps = max(steps, (total - (baseline ?: total)).toInt())
    }

    /** TYPE_STEP_DETECTOR fires once per step. */
    fun onStep() { steps++ }
}

// ───────────────────────────── Light ─────────────────────────────

/** Requires lux ≥ [minLux] continuously for [holdMs]. Smoothed so one flicker doesn't reset it. */
class LightHoldTracker(private val minLux: Float, private val holdMs: Long, private val alpha: Float = 0.5f) {
    private var smoothed: Float? = null
    private var aboveSince: Long? = null
    var lux = 0f
        private set
    var progress = 0f
        private set
    val done: Boolean get() = progress >= 1f

    fun onLux(raw: Float, nowMs: Long) {
        smoothed = smoothed?.let { it + alpha * (raw - it) } ?: raw
        tick(nowMs)
    }

    /** Sensors only report on change, so the UI also ticks on a timer to let the hold time elapse. */
    fun tick(nowMs: Long) {
        val v = smoothed ?: return
        lux = v
        if (v >= minLux) {
            val since = aboveSince ?: nowMs.also { aboveSince = it }
            progress = if (holdMs <= 0) 1f else ((nowMs - since).toFloat() / holdMs).coerceIn(0f, 1f)
        } else {
            aboveSince = null
            progress = 0f
        }
    }
}

// ───────────────────────────── Memory ─────────────────────────────

class MemoryGame(private val tiles: Int = 9, private val rounds: Int, private val startLength: Int, private val random: Random = Random.Default) {
    enum class Result { CORRECT, ROUND_COMPLETE, WON, WRONG }

    private var round = 0
    private var sequence = newSequence()
    private var index = 0

    val currentRound: Int get() = round
    val totalRounds: Int get() = rounds
    val pattern: List<Int> get() = sequence

    private fun newSequence() = List(startLength + round) { random.nextInt(tiles) }

    fun press(tile: Int): Result {
        if (tile != sequence[index]) {
            index = 0
            return Result.WRONG
        }
        index++
        if (index < sequence.size) return Result.CORRECT
        index = 0
        round++
        if (round >= rounds) return Result.WON
        sequence = newSequence()
        return Result.ROUND_COMPLETE
    }

    /** Wrong tap: same length, fresh random pattern, so it can't be brute-forced by repetition. */
    fun restartRound() {
        sequence = newSequence()
        index = 0
    }
}
