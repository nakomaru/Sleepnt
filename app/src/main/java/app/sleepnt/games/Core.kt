package app.sleepnt.games

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** Everything a game needs to know about the mission it's running as. */
class GameParams(
    /** What the game counts toward winning (zombies, gaps, seconds…). */
    val goal: Int,
    /** 1..8; 3 is normal. */
    val speed: Int,
    /** Sub-mode (Survivors: stage). */
    val variant: Int = 0,
    val random: Random = Random.Default,
) {
    /** Time/speed multiplier: 0.6 at speed 1, 1.0 at speed 3, 2.0 at speed 8. */
    val pace: Float get() = 0.6f + 0.2f * (speed.coerceIn(1, 8) - 1)
}

enum class GameStatus { PLAYING, WON, LOST }

/**
 * A quick game as a pure simulation. The host feeds it time and pointer input in *world* units
 * ([width] × [height]) and asks it to draw into a [Scene]; the sim never touches Android.
 */
interface MiniGame {
    val width: Float
    val height: Float
    val status: GameStatus
    /** One line shown above the game: progress, lives… */
    val hud: String
    /** Counters the host watches to give haptic feedback. */
    val goodEvents: Int
    val badEvents: Int

    fun update(dt: Float)
    fun draw(scene: Scene)
    fun pointerDown(x: Float, y: Float) {}
    fun pointerMove(x: Float, y: Float) {}
    fun pointerUp(x: Float, y: Float) {}

    /** Screen-relative tilt force: +x = toward screen right, +y = toward screen bottom. */
    fun tilt(ax: Float, ay: Float) {}
    val usesTilt: Boolean get() = false
}

/** Common state and helpers for the simple games. */
abstract class BaseGame(protected val p: GameParams) : MiniGame {
    override val width = 100f
    override val height = 160f
    final override var status = GameStatus.PLAYING
        private set
    final override var goodEvents = 0
        private set
    final override var badEvents = 0
        private set

    protected val rnd: Random get() = p.random
    protected val pace: Float get() = p.pace
    protected var time = 0f
        private set

    /** Subclasses implement [step]; time only advances while playing. */
    final override fun update(dt: Float) {
        if (status != GameStatus.PLAYING) return
        time += dt
        step(dt)
    }

    protected abstract fun step(dt: Float)

    protected fun win() { if (status == GameStatus.PLAYING) status = GameStatus.WON }
    protected fun lose() { if (status == GameStatus.PLAYING) status = GameStatus.LOST }
    protected fun good() { goodEvents++ }
    protected fun bad() { badEvents++ }

    protected fun hearts(lives: Int, max: Int): String = "❤".repeat(lives.coerceAtLeast(0)) + "🖤".repeat((max - lives).coerceIn(0, max))
}

/** A frame's worth of drawing commands, in world units. */
class Scene {
    sealed interface Op
    class Rect(val x: Float, val y: Float, val w: Float, val h: Float, val color: Int, val corner: Float) : Op
    class Circle(val x: Float, val y: Float, val r: Float, val color: Int, val stroke: Float) : Op
    class Line(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val width: Float, val color: Int) : Op
    class Label(val x: Float, val y: Float, val text: String, val size: Float, val color: Int) : Op

    val ops = ArrayList<Op>(256)
    var background: Int = Pal.NIGHT

    fun clear() { ops.clear() }
    fun rect(x: Float, y: Float, w: Float, h: Float, color: Int, corner: Float = 0f) { ops += Rect(x, y, w, h, color, corner) }
    /** [stroke] > 0 draws an outline of that width instead of a fill. */
    fun circle(x: Float, y: Float, r: Float, color: Int, stroke: Float = 0f) { ops += Circle(x, y, r, color, stroke) }
    fun line(x1: Float, y1: Float, x2: Float, y2: Float, width: Float, color: Int) { ops += Line(x1, y1, x2, y2, width, color) }
    /** Text/emoji centered on (x, y). [size] is the text height in world units. */
    fun text(x: Float, y: Float, text: String, size: Float, color: Int = Pal.WHITE) { ops += Label(x, y, text, size, color) }
}

object Pal {
    val NIGHT = 0xFF14172B.toInt()
    val WHITE = 0xFFFFFFFF.toInt()
    val DIM = 0xFF8A8FA8.toInt()
    val PANEL = 0xFF262A45.toInt()
    val RED = 0xFFEF5350.toInt()
    val GREEN = 0xFF66BB6A.toInt()
    val BLUE = 0xFF42A5F5.toInt()
    val YELLOW = 0xFFFFCA28.toInt()
    val ORANGE = 0xFFFF9800.toInt()
    val PURPLE = 0xFFAB47BC.toInt()
    val DIRT = 0xFF5D4037.toInt()
    val GRASS = 0xFF2E7D32.toInt()
    val SKY = 0xFF1A237E.toInt()
    val FOUR = intArrayOf(RED, BLUE, GREEN, YELLOW)

    /** HSL → ARGB. h in 0..360, s and l in 0..1. */
    fun hsl(h: Float, s: Float, l: Float): Int {
        val c = (1 - abs(2 * l - 1)) * s
        val hp = ((h % 360f) + 360f) % 360f / 60f
        val x = c * (1 - abs(hp % 2 - 1))
        val (r1, g1, b1) = when (hp.toInt()) {
            0 -> Triple(c, x, 0f); 1 -> Triple(x, c, 0f); 2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c); 4 -> Triple(x, 0f, c); else -> Triple(c, 0f, x)
        }
        val m = l - c / 2
        fun ch(v: Float) = ((v + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
    }
}

internal fun dist(ax: Float, ay: Float, bx: Float, by: Float): Float {
    val dx = ax - bx
    val dy = ay - by
    return sqrt(dx * dx + dy * dy)
}

internal fun Float.clampTo(lo: Float, hi: Float) = max(lo, min(hi, this))
internal fun Random.range(lo: Float, hi: Float): Float = lo + nextFloat() * (hi - lo)
