package app.sleepnt.games

import kotlin.math.max

// ───────────────────────── Odd One Out ─────────────────────────

/** A grid of near-identical tiles; one is a touch different. Rounds get bigger and subtler. */
class OddOneGame(p: GameParams) : BaseGame(p) {
    var round = 0; private set
    var mistakes = 0; private set
    var n = 3; private set
    var answer = 0; private set
    private var hue = 0f
    private var baseL = 0.5f
    private var delta = 0.2f

    override val hud get() = "🔍 $round/${p.goal}   ${hearts(MAX_MISTAKES - mistakes, MAX_MISTAKES)}"

    init { newRound() }

    private fun newRound() {
        n = (3 + round / 2).coerceAtMost(6)
        answer = rnd.nextInt(n * n)
        hue = rnd.range(0f, 360f)
        baseL = rnd.range(0.4f, 0.6f)
        // gets subtler each round, faster at higher speed, but never impossible to see
        delta = max(0.05f, 0.22f - 0.025f * round * pace)
    }

    override fun step(dt: Float) {}

    private fun cell(): Float = 84f / n
    private fun index(x: Float, y: Float): Int {
        val c = cell()
        val cx = ((x - 8f) / c).toInt(); val cy = ((y - 40f) / c).toInt()
        if (x < 8f || y < 40f || cx !in 0 until n || cy !in 0 until n) return -1
        return cy * n + cx
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val i = index(x, y)
        if (i < 0) return
        if (i == answer) { round++; good(); if (round >= p.goal) win() else newRound() }
        else { mistakes++; bad(); if (mistakes >= MAX_MISTAKES) lose() }
    }

    override fun draw(scene: Scene) {
        val c = cell()
        for (i in 0 until n * n) {
            val l = if (i == answer) baseL + delta else baseL
            scene.rect(8f + (i % n) * c + 1f, 40f + (i / n) * c + 1f, c - 2f, c - 2f, Pal.hsl(hue, 0.6f, l), 3f)
        }
    }

    companion object { const val MAX_MISTAKES = 3 }
}

// ───────────────────────── Number Rush ─────────────────────────

class NumberOrderGame(p: GameParams) : BaseGame(p) {
    val positions = ArrayList<Pair<Float, Float>>()
    var next = 1; private set
    var mistakes = 0; private set
    private val count = p.goal.coerceIn(3, 30)
    /** Seconds allowed in total. */
    val timeLimit: Float = (count * 1.6f + 5f) / pace

    override val hud get() = "🔢 ${next - 1}/$count   ⏱ ${max(0f, timeLimit - time).toInt()}s   ${hearts(MAX_MISTAKES - mistakes, MAX_MISTAKES)}"

    init {
        var guard = 0
        while (positions.size < count && guard++ < 5000) {
            val x = rnd.range(10f, 90f); val y = rnd.range(30f, 150f)
            if (positions.none { dist(it.first, it.second, x, y) < 17f }) positions += x to y
        }
        // extremely unlucky sampling: fall back to an orderly grid so the game is always playable
        if (positions.size < count) {
            positions.clear()
            for (i in 0 until count) positions += (14f + (i % 5) * 18f) to (35f + (i / 5) * 20f)
        }
    }

    override fun step(dt: Float) { if (time > timeLimit) lose() }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val hit = positions.indices.firstOrNull { dist(positions[it].first, positions[it].second, x, y) <= 8.5f } ?: return
        if (hit + 1 < next) return // already tapped
        if (hit + 1 == next) { next++; good(); if (next > count) win() }
        else { mistakes++; bad(); if (mistakes >= MAX_MISTAKES) lose() }
    }

    override fun draw(scene: Scene) {
        for ((i, pos) in positions.withIndex()) {
            val done = i + 1 < next
            scene.circle(pos.first, pos.second, 8f, if (done) Pal.PANEL else Pal.BLUE)
            if (!done) scene.text(pos.first, pos.second, "${i + 1}", 9f)
        }
    }

    companion object { const val MAX_MISTAKES = 3 }
}

// ───────────────────────── Lights Out ─────────────────────────

class LightsOutGame(p: GameParams) : BaseGame(p) {
    val on = BooleanArray(9)
    var solved = 0; private set
    var moves = 0; private set
    /** The presses used to scramble the board; pressing the same set again solves it. */
    var scramble: Set<Int> = emptySet(); private set

    override val hud get() = "💡 $solved/${p.goal}   taps $moves"

    init { newPuzzle() }

    private fun newPuzzle() {
        do {
            on.fill(false)
            val presses = (0 until 9).shuffled(rnd).take((3 + p.speed / 3).coerceAtMost(6)).toSet()
            presses.forEach { toggle(it) }
            scramble = presses
        } while (on.none { it })
        moves = 0
    }

    private fun toggle(i: Int) {
        val x = i % 3; val y = i / 3
        for ((dx, dy) in listOf(0 to 0, 1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            val nx = x + dx; val ny = y + dy
            if (nx in 0..2 && ny in 0..2) on[ny * 3 + nx] = !on[ny * 3 + nx]
        }
    }

    override fun step(dt: Float) {}

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val cx = ((x - 10f) / 27f).toInt(); val cy = ((y - 40f) / 27f).toInt()
        if (x < 10f || y < 40f || cx !in 0..2 || cy !in 0..2) return
        toggle(cy * 3 + cx); moves++
        if (on.none { it }) { solved++; good(); if (solved >= p.goal) win() else newPuzzle() }
    }

    override fun draw(scene: Scene) {
        for (i in 0 until 9) {
            val lit = on[i]
            scene.rect(10f + (i % 3) * 27f + 1.5f, 40f + (i / 3) * 27f + 1.5f, 24f, 24f, if (lit) Pal.YELLOW else Pal.PANEL, 4f)
            if (lit) scene.text(10f + (i % 3) * 27f + 13.5f, 40f + (i / 3) * 27f + 13.5f, "💡", 12f)
        }
        scene.text(50f, 135f, "Turn every light off", 7f, Pal.DIM)
    }
}

// ───────────────────────── Color Clash (Stroop) ─────────────────────────

class StroopGame(p: GameParams) : BaseGame(p) {
    private val names = listOf("RED", "BLUE", "GREEN", "YELLOW")
    var wordIndex = 0; private set
    var inkIndex = 0; private set
    var correct = 0; private set
    var mistakes = 0; private set
    private var left = 0f
    private val limit = 4.5f / pace

    override val hud get() = "🎨 $correct/${p.goal}   ${hearts(MAX_MISTAKES - mistakes, MAX_MISTAKES)}"

    init { next() }

    private fun next() {
        wordIndex = rnd.nextInt(4)
        inkIndex = (wordIndex + 1 + rnd.nextInt(3)) % 4 // always a *mismatch*, that's the whole trick
        left = limit
    }

    override fun step(dt: Float) {
        left -= dt
        if (left <= 0f) { mistakes++; bad(); if (mistakes >= MAX_MISTAKES) lose() else next() }
    }

    /** Answer buttons: 2×2, labeled with color *names* in neutral white. Index = color index. */
    private fun buttonAt(x: Float, y: Float): Int {
        if (y < 95f || y > 150f || x < 8f || x > 92f) return -1
        val col = if (x < 50f) 0 else 1
        val row = if (y < 122f) 0 else 1
        return row * 2 + col
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val b = buttonAt(x, y)
        if (b < 0) return
        if (b == inkIndex) { correct++; good(); if (correct >= p.goal) win() else next() }
        else { mistakes++; bad(); if (mistakes >= MAX_MISTAKES) lose() else next() }
    }

    override fun draw(scene: Scene) {
        scene.text(50f, 50f, names[wordIndex], 20f, Pal.FOUR[inkIndex])
        scene.rect(10f, 70f, 80f * (left / limit).coerceIn(0f, 1f), 2.5f, Pal.DIM, 1f)
        for (i in 0 until 4) {
            val x = 8f + (i % 2) * 43f; val y = 97f + (i / 2) * 27f
            scene.rect(x, y, 41f, 25f, Pal.PANEL, 5f)
            scene.text(x + 20.5f, y + 12.5f, names[i], 8f, Pal.WHITE)
        }
        scene.text(50f, 85f, "What COLOR is the ink?", 5.5f, Pal.DIM)
    }

    companion object { const val MAX_MISTAKES = 3 }
}

// ───────────────────────── Pair Up (memory match) ─────────────────────────

class MemoryMatchGame(p: GameParams) : BaseGame(p) {
    val pairs = p.goal.coerceIn(2, 8)
    val faces: List<String>
    val up = BooleanArray(pairs * 2)
    val done = BooleanArray(pairs * 2)
    private var first = -1
    private var second = -1
    private var hideIn = 0f
    var found = 0; private set
    var flips = 0; private set
    private val cols = 4
    private val rows = (pairs * 2 + cols - 1) / cols

    override val hud get() = "🃏 $found/$pairs   flips $flips"

    init {
        val emoji = listOf("🐶", "🐱", "🦊", "🐸", "🐙", "🦉", "🐝", "🦄")
        faces = (emoji.take(pairs) + emoji.take(pairs)).shuffled(rnd)
    }

    private fun cardAt(x: Float, y: Float): Int {
        val c = (x - 6f) / 22f; val r = (y - 35f) / 28f
        if (x < 6f || y < 35f || c.toInt() !in 0 until cols || r.toInt() !in 0 until rows) return -1
        val i = r.toInt() * cols + c.toInt()
        return if (i < faces.size) i else -1
    }

    override fun step(dt: Float) {
        if (hideIn > 0f) {
            hideIn -= dt
            if (hideIn <= 0f) { up[first] = false; up[second] = false; first = -1; second = -1 }
        }
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING || hideIn > 0f) return
        val i = cardAt(x, y)
        if (i < 0 || up[i] || done[i]) return
        up[i] = true
        if (first < 0) { first = i; return }
        second = i; flips++
        if (faces[first] == faces[second]) {
            done[first] = true; done[second] = true; first = -1; second = -1
            found++; good()
            if (found >= pairs) win()
        } else { bad(); hideIn = 0.7f }
    }

    override fun draw(scene: Scene) {
        for (i in faces.indices) {
            val x = 6f + (i % cols) * 22f; val y = 35f + (i / cols) * 28f
            val shown = up[i] || done[i]
            scene.rect(x + 1f, y + 1f, 20f, 26f, if (done[i]) Pal.GRASS else if (shown) Pal.WHITE else Pal.BLUE, 4f)
            scene.text(x + 11f, y + 14f, if (shown) faces[i] else "?", 13f, Pal.NIGHT)
        }
    }
}
