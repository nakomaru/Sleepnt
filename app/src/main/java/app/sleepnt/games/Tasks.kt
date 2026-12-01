package app.sleepnt.games

// ───────────────────────── Fix the Wires ─────────────────────────

/** Drag each colored plug on the left to the matching socket on the right. */
class WiresGame(p: GameParams) : BaseGame(p) {
    val n = p.goal.coerceIn(3, 6)
    val palette = intArrayOf(Pal.RED, Pal.BLUE, Pal.GREEN, Pal.YELLOW, Pal.ORANGE, Pal.PURPLE)
    /** Color shown at each right-hand socket, top to bottom. */
    val rightColor: List<Int> = (0 until n).shuffled(rnd)
    val connected = BooleanArray(n)
    private var dragging = -1
    private var dragX = 0f
    private var dragY = 0f
    var fixed = 0; private set

    override val hud get() = "🔌 $fixed/$n"

    fun leftY(i: Int) = 40f + i * (105f / (n - 1).coerceAtLeast(1))
    fun rightY(j: Int) = leftY(j)
    val leftX = 12f
    val rightX = 88f

    override fun step(dt: Float) {}

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        dragging = (0 until n).firstOrNull { !connected[it] && dist(leftX, leftY(it), x, y) < 11f } ?: -1
        dragX = x; dragY = y
    }

    override fun pointerMove(x: Float, y: Float) { dragX = x; dragY = y }

    override fun pointerUp(x: Float, y: Float) {
        val c = dragging
        dragging = -1
        if (status != GameStatus.PLAYING || c < 0) return
        val socket = (0 until n).firstOrNull { dist(rightX, rightY(it), x, y) < 12f } ?: return
        if (rightColor[socket] == c) {
            connected[c] = true; fixed++; good()
            if (fixed >= n) win()
        } else bad()
    }

    override fun draw(scene: Scene) {
        scene.background = 0xFF1E1E1E.toInt()
        scene.rect(2f, 28f, 20f, 130f, 0xFF3A3A3A.toInt(), 3f)
        scene.rect(78f, 28f, 20f, 130f, 0xFF3A3A3A.toInt(), 3f)
        for (i in 0 until n) {
            scene.circle(leftX, leftY(i), 5f, palette[i])
            scene.circle(rightX, rightY(i), 5f, palette[rightColor[i]], stroke = 2f)
            if (connected[i]) {
                val j = rightColor.indexOf(i)
                scene.line(leftX, leftY(i), rightX, rightY(j), 3f, palette[i])
                scene.circle(rightX, rightY(j), 5f, palette[i])
            }
        }
        if (dragging >= 0) {
            scene.line(leftX, leftY(dragging), dragX, dragY, 3f, palette[dragging])
            scene.circle(dragX, dragY, 4f, palette[dragging])
        }
    }
}

// ───────────────────────── Swipe Card ─────────────────────────

/** Not too fast, not too slow. Everyone's favorite impossible spaceship chore. */
class SwipeCardGame(p: GameParams) : BaseGame(p) {
    var good = 0; private set
    var message = "Swipe the card →"; private set
    private var swiping = false
    private var startedAt = 0f
    private var cardX = CARD_HOME
    private var cardY = 100f
    /** Allowed swipe duration in seconds: narrower at higher speed. */
    val minTime = 0.35f
    val maxTime: Float get() = (1.2f - 0.07f * p.speed).coerceAtLeast(0.7f)

    override val hud get() = "💳 $good/${p.goal}"

    override fun step(dt: Float) {}

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        if (x < 38f && y in 80f..125f) { swiping = true; startedAt = time; cardY = y.coerceIn(88f, 118f) }
    }

    override fun pointerMove(x: Float, y: Float) {
        if (!swiping || status != GameStatus.PLAYING) return
        cardX = x
        if (x >= END_X) {
            val took = time - startedAt
            swiping = false; cardX = CARD_HOME
            when {
                took < minTime -> { message = "Too fast. Try again"; bad() }
                took > maxTime -> { message = "Too slow. Try again"; bad() }
                else -> { good++; good(); message = "Accepted ✓"; if (good >= p.goal) win() }
            }
        }
    }

    override fun pointerUp(x: Float, y: Float) {
        if (swiping) { swiping = false; cardX = CARD_HOME; message = "Swipe all the way across"; bad() }
    }

    override fun draw(scene: Scene) {
        scene.background = 0xFF263238.toInt()
        scene.rect(5f, 75f, 90f, 55f, 0xFF37474F.toInt(), 6f)
        scene.rect(5f, 98f, 90f, 6f, 0xFF000000.toInt(), 3f)
        scene.rect(cardX - 14f, cardY - 9f, 28f, 18f, Pal.BLUE, 3f)
        scene.rect(cardX - 14f, cardY - 4f, 28f, 3f, 0xFF0D47A1.toInt(), 0f)
        scene.text(50f, 55f, message, 8f, Pal.WHITE)
        scene.text(50f, 148f, "steady, not rushed", 5f, Pal.DIM)
    }

    companion object { const val CARD_HOME = 20f; const val END_X = 86f }
}
