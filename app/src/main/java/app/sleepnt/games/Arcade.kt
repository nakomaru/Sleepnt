package app.sleepnt.games

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ───────────────────────── Whack-a-Zombie ─────────────────────────

/** Zombies pop out of 3×3 graves. Whack them; leave the sleepers alone; don't let 5 get away. */
class WhackGame(p: GameParams) : BaseGame(p) {
    class Hole(val x: Float, val y: Float) {
        var kind = EMPTY
        var left = 0f
        var flash = 0f
    }

    val holes = List(9) { Hole(20f + 30f * (it % 3), 55f + 35f * (it / 3)) }
    var whacked = 0; private set
    var escaped = 0; private set
    var mistakes = 0; private set
    private var spawnIn = 0.6f

    override val hud get() = "🧟 $whacked/${p.goal}   escaped $escaped/$MAX_ESCAPED   ${hearts(MAX_MISTAKES - mistakes, MAX_MISTAKES)}"

    override fun step(dt: Float) {
        for (h in holes) {
            h.flash = max(0f, h.flash - dt)
            if (h.kind != EMPTY) {
                h.left -= dt
                if (h.left <= 0f) {
                    if (h.kind == ZOMBIE) { escaped++; bad(); if (escaped >= MAX_ESCAPED) lose() }
                    h.kind = EMPTY
                }
            }
        }
        spawnIn -= dt
        if (spawnIn <= 0f) {
            val free = holes.filter { it.kind == EMPTY }
            if (free.isNotEmpty()) {
                val h = free.random(rnd)
                h.kind = if (rnd.nextFloat() < 0.8f) ZOMBIE else SLEEPER
                h.left = 1.4f / pace
            }
            spawnIn = (0.95f - 0.02f * whacked).coerceAtLeast(0.45f) / pace
        }
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val h = holes.filter { dist(it.x, it.y, x, y) < 15f }.minByOrNull { dist(it.x, it.y, x, y) } ?: return
        when (h.kind) {
            ZOMBIE -> { whacked++; good(); h.kind = EMPTY; h.flash = 0.25f; if (whacked >= p.goal) win() }
            SLEEPER -> { mistakes++; bad(); h.kind = EMPTY; h.flash = 0.25f; if (mistakes >= MAX_MISTAKES) lose() }
        }
    }

    override fun draw(scene: Scene) {
        scene.background = 0xFF1B2A1B.toInt()
        for (h in holes) {
            scene.circle(h.x, h.y + 6, 13f, Pal.DIRT)
            scene.circle(h.x, h.y + 6, 13f, 0xFF3E2723.toInt(), stroke = 1.5f)
            when (h.kind) {
                ZOMBIE -> scene.text(h.x, h.y, "🧟", 18f)
                SLEEPER -> scene.text(h.x, h.y, "😴", 18f)
            }
            if (h.flash > 0f) scene.text(h.x, h.y - 8, "💥", 12f)
        }
    }

    companion object {
        const val EMPTY = 0; const val ZOMBIE = 1; const val SLEEPER = 2
        const val MAX_ESCAPED = 5; const val MAX_MISTAKES = 3
    }
}

// ───────────────────────── Stop the Needle ─────────────────────────

class NeedleGame(p: GameParams) : BaseGame(p) {
    var hits = 0; private set
    var misses = 0; private set
    private var phase = 0f
    /** Needle position 0..1, bouncing end to end. */
    var needle = 0f; private set
    var zoneCenter = rnd.range(0.2f, 0.8f); private set
    val zoneHalf: Float get() = (0.13f - 0.012f * hits).coerceAtLeast(0.05f)

    override val hud get() = "🎯 $hits/${p.goal}   ${hearts(MAX_MISSES - misses, MAX_MISSES)}"

    override fun step(dt: Float) {
        phase += dt * 0.55f * pace
        val f = phase % 2f
        needle = if (f < 1f) f else 2f - f
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        if (abs(needle - zoneCenter) <= zoneHalf) {
            hits++; good()
            zoneCenter = rnd.range(0.15f, 0.85f)
            if (hits >= p.goal) win()
        } else {
            misses++; bad()
            if (misses >= MAX_MISSES) lose()
        }
    }

    override fun draw(scene: Scene) {
        val x0 = 10f; val w = 80f; val y = 80f
        scene.rect(x0, y - 6, w, 12f, Pal.PANEL, 3f)
        scene.rect(x0 + w * (zoneCenter - zoneHalf), y - 6, w * zoneHalf * 2, 12f, Pal.GREEN, 3f)
        scene.rect(x0 + w * needle - 1f, y - 14, 2f, 28f, Pal.WHITE, 1f)
        scene.text(50f, 45f, "TAP in the green!", 7f, Pal.DIM)
    }

    companion object { const val MAX_MISSES = 3 }
}

// ───────────────────────── Quick Draw ─────────────────────────

class ReflexGame(p: GameParams) : BaseGame(p) {
    enum class Phase { WAIT, GO, PAUSE }

    var phase = Phase.WAIT; private set
    var draws = 0; private set
    var mistakes = 0; private set
    private var timer = rnd.range(1.0f, 2.6f)
    var message = "Wait for it…"; private set

    override val hud get() = "⚡ $draws/${p.goal}   ${hearts(MAX_MISTAKES - mistakes, MAX_MISTAKES)}"

    override fun step(dt: Float) {
        timer -= dt
        if (timer > 0f) return
        when (phase) {
            Phase.WAIT -> { phase = Phase.GO; timer = 0.85f / pace; message = "TAP!" }
            Phase.GO -> { miss("Too slow!") }
            Phase.PAUSE -> { phase = Phase.WAIT; timer = rnd.range(1.0f, 2.6f); message = "Wait for it…" }
        }
    }

    private fun miss(msg: String) {
        mistakes++; bad(); message = msg
        phase = Phase.PAUSE; timer = 0.9f
        if (mistakes >= MAX_MISTAKES) lose()
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        when (phase) {
            Phase.WAIT -> miss("Too early!")
            Phase.GO -> { draws++; good(); message = "Bang! 🎉"; phase = Phase.PAUSE; timer = 0.7f; if (draws >= p.goal) win() }
            Phase.PAUSE -> Unit
        }
    }

    override fun draw(scene: Scene) {
        scene.background = if (phase == Phase.GO) 0xFF1B5E20.toInt() else if (phase == Phase.WAIT) 0xFF4A1414.toInt() else Pal.NIGHT
        scene.text(50f, 70f, if (phase == Phase.GO) "🤠" else "😑", 30f)
        scene.text(50f, 100f, message, 11f, Pal.WHITE)
    }

    companion object { const val MAX_MISTAKES = 3 }
}

// ───────────────────────── Asteroid Blaster ─────────────────────────

class AsteroidsGame(p: GameParams) : BaseGame(p) {
    class Rock(var x: Float, var y: Float, val r: Float, val vy: Float, val glyph: String)

    val rocks = ArrayList<Rock>()
    var destroyed = 0; private set
    var shields = MAX_SHIELDS; private set
    private var spawnIn = 0.5f
    private var boom = ArrayList<Triple<Float, Float, Float>>()

    override val hud get() = "☄️ $destroyed/${p.goal}   🛡 ${"▮".repeat(shields)}"

    override fun step(dt: Float) {
        boom.replaceAll { Triple(it.first, it.second, it.third - dt) }
        boom.removeAll { it.third <= 0f }
        spawnIn -= dt
        if (spawnIn <= 0f) {
            val r = rnd.range(6f, 10f)
            rocks += Rock(rnd.range(r, 100f - r), -r, r, rnd.range(22f, 34f) * pace, listOf("☄️", "🪨").random(rnd))
            spawnIn = rnd.range(0.55f, 0.95f) / pace
        }
        val it = rocks.iterator()
        while (it.hasNext()) {
            val rock = it.next()
            rock.y += rock.vy * dt
            if (rock.y > SHIP_Y - 6f) { it.remove(); shields--; bad(); if (shields <= 0) lose() }
        }
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val hit = rocks.filter { dist(it.x, it.y, x, y) <= it.r + 7f }.minByOrNull { dist(it.x, it.y, x, y) } ?: return
        rocks.remove(hit); destroyed++; good(); boom += Triple(hit.x, hit.y, 0.25f)
        if (destroyed >= p.goal) win()
    }

    override fun draw(scene: Scene) {
        scene.background = 0xFF0B0F24.toInt()
        for (rock in rocks) scene.text(rock.x, rock.y, rock.glyph, rock.r * 2.2f)
        for ((x, y, _) in boom) scene.text(x, y, "💥", 14f)
        scene.text(50f, SHIP_Y + 4, "🚀", 14f)
        scene.line(0f, SHIP_Y - 6f, 100f, SHIP_Y - 6f, 0.6f, Pal.RED)
    }

    companion object { const val MAX_SHIELDS = 3; const val SHIP_Y = 146f }
}

// ───────────────────────── Fruit Catch ─────────────────────────

class CatchGame(p: GameParams) : BaseGame(p) {
    class Item(var x: Float, var y: Float, val vy: Float, val rotten: Boolean, val glyph: String)

    val items = ArrayList<Item>()
    var basketX = 50f; private set
    private var targetX = 50f
    var caught = 0; private set
    var rottenHits = 0; private set
    private var spawnIn = 0.4f

    override val hud get() = "🍎 $caught/${p.goal}   ${hearts(MAX_ROTTEN - rottenHits, MAX_ROTTEN)}"

    override fun step(dt: Float) {
        // the basket glides: quick, but not a teleport
        val d = targetX - basketX
        basketX += d.coerceIn(-BASKET_SPEED * dt, BASKET_SPEED * dt)
        spawnIn -= dt
        if (spawnIn <= 0f) {
            val rotten = rnd.nextFloat() < 0.22f
            items += Item(rnd.range(8f, 92f), -6f, rnd.range(38f, 58f) * pace, rotten, if (rotten) "🦠" else listOf("🍎", "🍌", "🍇", "🍓").random(rnd))
            spawnIn = rnd.range(0.45f, 0.8f) / pace
        }
        val it = items.iterator()
        while (it.hasNext()) {
            val item = it.next()
            item.y += item.vy * dt
            if (item.y >= BASKET_Y - 4f && item.y <= BASKET_Y + 8f && abs(item.x - basketX) <= 12f) {
                it.remove()
                if (item.rotten) { rottenHits++; bad(); if (rottenHits >= MAX_ROTTEN) lose() }
                else { caught++; good(); if (caught >= p.goal) win() }
            } else if (item.y > 170f) it.remove()
        }
    }

    override fun pointerDown(x: Float, y: Float) { targetX = x.clampTo(8f, 92f) }
    override fun pointerMove(x: Float, y: Float) { targetX = x.clampTo(8f, 92f) }

    override fun draw(scene: Scene) {
        scene.background = 0xFF1A3A5C.toInt()
        for (i in items) scene.text(i.x, i.y, i.glyph, 11f)
        scene.text(basketX, BASKET_Y + 2, "🧺", 18f)
    }

    companion object { const val MAX_ROTTEN = 3; const val BASKET_Y = 140f; const val BASKET_SPEED = 260f }
}

// ───────────────────────── Flappy Bat ─────────────────────────

class FlappyGame(p: GameParams) : BaseGame(p) {
    class Pipe(var x: Float, val gapY: Float, var passed: Boolean = false)

    var y = 80f; private set
    var vy = 0f; private set
    val pipes = ArrayList<Pipe>()
    var passed = 0; private set
    var crashes = 0; private set
    private var nextPipeIn = 0f
    private var grace = 1.0f
    val gapHalf = 25f

    override val hud get() = "🦇 $passed/${p.goal}   ${hearts(MAX_CRASHES - crashes, MAX_CRASHES)}"

    override fun step(dt: Float) {
        val scroll = 32f * pace
        grace = max(0f, grace - dt)
        vy += GRAVITY * dt
        y += vy * dt
        nextPipeIn -= dt
        if (nextPipeIn <= 0f) {
            pipes += Pipe(112f, rnd.range(55f, 105f))
            nextPipeIn = 62f / scroll
        }
        val it = pipes.iterator()
        while (it.hasNext()) {
            val pipe = it.next()
            pipe.x -= scroll * dt
            if (!pipe.passed && pipe.x + PIPE_HALF < BAT_X - 4f) { pipe.passed = true; passed++; good(); if (passed >= p.goal) win() }
            if (pipe.x < -20f) it.remove()
        }
        if (grace <= 0f && collides()) crash()
    }

    private fun collides(): Boolean {
        if (y < 4f || y > 156f) return true
        return pipes.any { abs(it.x - BAT_X) < PIPE_HALF + 3f && abs(y - it.gapY) > gapHalf - 4f }
    }

    private fun crash() {
        crashes++; bad()
        if (crashes >= MAX_CRASHES) { lose(); return }
        // respawn centered in the next gap with a moment of safety, and clear pipes right on top of us
        val next = pipes.filter { it.x > BAT_X - PIPE_HALF - 4f }.minByOrNull { it.x }
        y = next?.gapY ?: 80f; vy = 0f; grace = 1.2f
        pipes.removeAll { abs(it.x - BAT_X) < PIPE_HALF + 10f && !it.passed }
    }

    override fun pointerDown(x: Float, y: Float) { if (status == GameStatus.PLAYING) vy = FLAP }

    override fun draw(scene: Scene) {
        scene.background = Pal.SKY
        for (pipe in pipes) {
            scene.rect(pipe.x - PIPE_HALF, 0f, PIPE_HALF * 2, pipe.gapY - gapHalf, Pal.GREEN, 2f)
            scene.rect(pipe.x - PIPE_HALF, pipe.gapY + gapHalf, PIPE_HALF * 2, 160f - pipe.gapY - gapHalf, Pal.GREEN, 2f)
        }
        scene.text(BAT_X, y, "🦇", 12f)
    }

    companion object {
        const val GRAVITY = 300f; const val FLAP = -105f; const val BAT_X = 28f; const val PIPE_HALF = 8f; const val MAX_CRASHES = 3
    }
}

// ───────────────────────── Meteor Dodge ─────────────────────────

class DodgeGame(p: GameParams) : BaseGame(p) {
    class Rock(var x: Float, var y: Float, val r: Float, val vy: Float)

    val rocks = ArrayList<Rock>()
    var shipX = 50f; private set
    private var targetX = 50f
    var hits = 0; private set
    private var invincible = 0f
    private var spawnIn = 0.3f
    val survived: Float get() = time

    override val hud get() = "🚀 ${min(time.toInt(), p.goal)}/${p.goal}s   ${hearts(MAX_HITS - hits, MAX_HITS)}"

    override fun step(dt: Float) {
        val d = targetX - shipX
        shipX += d.coerceIn(-SHIP_SPEED * dt, SHIP_SPEED * dt)
        invincible = max(0f, invincible - dt)
        spawnIn -= dt
        if (spawnIn <= 0f) {
            val r = rnd.range(3.5f, 6.5f)
            rocks += Rock(rnd.range(r, 100f - r), -r, r, rnd.range(45f, 70f) * pace)
            spawnIn = rnd.range(0.4f, 0.8f) / pace
        }
        val it = rocks.iterator()
        while (it.hasNext()) {
            val r = it.next()
            r.y += r.vy * dt
            if (invincible <= 0f && dist(r.x, r.y, shipX, SHIP_Y) < r.r * 0.8f + 3f) {
                it.remove(); hits++; bad(); invincible = 1.4f
                if (hits >= MAX_HITS) { lose(); return }
            } else if (r.y > 175f) it.remove()
        }
        if (time >= p.goal) { good(); win() }
    }

    override fun pointerDown(x: Float, y: Float) { targetX = x.clampTo(5f, 95f) }
    override fun pointerMove(x: Float, y: Float) { targetX = x.clampTo(5f, 95f) }

    override fun draw(scene: Scene) {
        scene.background = 0xFF0B0F24.toInt()
        for (r in rocks) scene.text(r.x, r.y, "🪨", r.r * 2.4f)
        if (invincible <= 0f || (time * 12).toInt() % 2 == 0) scene.text(shipX, SHIP_Y, "🚀", 12f)
    }

    companion object { const val MAX_HITS = 3; const val SHIP_Y = 140f; const val SHIP_SPEED = 240f }
}

// ───────────────────────── Brick Breaker ─────────────────────────

class BreakoutGame(p: GameParams) : BaseGame(p) {
    class Brick(val x: Float, val y: Float, val color: Int, var alive: Boolean = true)

    val bricks: List<Brick>
    var paddleX = 50f; private set
    private var targetX = 50f
    var bx = 50f; private set
    var by = 140f; private set
    var vx = 0f; private set
    var vy = 0f; private set
    var launched = false; private set
    var lives = MAX_LIVES; private set
    var smashed = 0; private set
    private var autoLaunch = 1.0f
    private val rows = ceil(p.goal / COLS.toFloat()).toInt().coerceIn(1, 7)

    init {
        val colors = intArrayOf(Pal.RED, Pal.ORANGE, Pal.YELLOW, Pal.GREEN, Pal.BLUE, Pal.PURPLE, Pal.DIM)
        bricks = List(rows * COLS) { Brick(5f + (it % COLS) * 15f, 22f + (it / COLS) * 8f, colors[(it / COLS) % colors.size]) }
    }

    private val total: Int get() = bricks.size
    override val hud get() = "🧱 $smashed/${min(p.goal, total)}   ${hearts(lives, MAX_LIVES)}"

    private fun resetBall() {
        launched = false; autoLaunch = 0.9f; vx = 0f; vy = 0f
        bx = paddleX; by = PADDLE_Y - BALL_R - 1.5f
    }
    init { resetBall() }

    private fun launch() {
        if (launched) return
        launched = true
        val sp = 78f * pace.coerceAtMost(1.7f)
        val ang = rnd.range(-0.5f, 0.5f)
        vx = sp * sin(ang); vy = -sp * kotlin.math.cos(ang)
    }

    override fun step(dt: Float) {
        val d = targetX - paddleX
        paddleX += d.coerceIn(-PADDLE_SPEED * dt, PADDLE_SPEED * dt)
        if (!launched) {
            bx = paddleX
            autoLaunch -= dt
            if (autoLaunch <= 0f) launch()
            return
        }
        // sub-steps so a fast ball can't tunnel through a brick
        val n = ceil(max(abs(vx), abs(vy)) * dt / 1.5f).toInt().coerceAtLeast(1)
        repeat(n) { move(dt / n) }
    }

    private fun move(dt: Float) {
        bx += vx * dt; by += vy * dt
        if (bx < BALL_R) { bx = BALL_R; vx = abs(vx) }
        if (bx > 100f - BALL_R) { bx = 100f - BALL_R; vx = -abs(vx) }
        if (by < BALL_R) { by = BALL_R; vy = abs(vy) }

        // paddle: the hit position steers the bounce
        if (vy > 0f && by + BALL_R >= PADDLE_Y && by - BALL_R <= PADDLE_Y + PADDLE_H && abs(bx - paddleX) <= PADDLE_W / 2 + BALL_R) {
            val sp = kotlin.math.sqrt(vx * vx + vy * vy)
            val off = ((bx - paddleX) / (PADDLE_W / 2)).coerceIn(-1f, 1f)
            val ang = off * 1.05f + rnd.range(-0.06f, 0.06f) // jitter: a dead-center paddle must not loop forever
            vx = sp * sin(ang); vy = -sp * kotlin.math.cos(ang)
            by = PADDLE_Y - BALL_R
        }

        for (b in bricks) {
            if (!b.alive) continue
            val cx = bx.clampTo(b.x, b.x + BRICK_W); val cy = by.clampTo(b.y, b.y + BRICK_H)
            val dx = bx - cx; val dy = by - cy
            if (dx * dx + dy * dy <= BALL_R * BALL_R) {
                b.alive = false; smashed++; good()
                // bounce off the axis we penetrated least along
                val overlapX = min(bx + BALL_R - b.x, b.x + BRICK_W - (bx - BALL_R))
                val overlapY = min(by + BALL_R - b.y, b.y + BRICK_H - (by - BALL_R))
                if (overlapX < overlapY) vx = -vx else vy = -vy
                if (smashed >= min(p.goal, total)) win()
                break
            }
        }
        if (by > 168f) {
            lives--; bad()
            if (lives <= 0) lose() else resetBall()
        }
    }

    override fun pointerDown(x: Float, y: Float) { targetX = x.clampTo(PADDLE_W / 2, 100f - PADDLE_W / 2); launch() }
    override fun pointerMove(x: Float, y: Float) { targetX = x.clampTo(PADDLE_W / 2, 100f - PADDLE_W / 2) }

    override fun draw(scene: Scene) {
        scene.background = 0xFF121530.toInt()
        for (b in bricks) if (b.alive) scene.rect(b.x, b.y, BRICK_W, BRICK_H, b.color, 1.5f)
        scene.rect(paddleX - PADDLE_W / 2, PADDLE_Y, PADDLE_W, PADDLE_H, Pal.WHITE, 1.5f)
        scene.circle(bx, by, BALL_R, Pal.YELLOW)
    }

    companion object {
        const val COLS = 6; const val BRICK_W = 14f; const val BRICK_H = 6f
        const val PADDLE_Y = 148f; const val PADDLE_W = 24f; const val PADDLE_H = 3.5f; const val PADDLE_SPEED = 300f
        const val BALL_R = 2.3f; const val MAX_LIVES = 3
    }
}

// ───────────────────────── Beat Tap (rhythm) ─────────────────────────

/** Rings shrink onto a target on the beat. Tap as they land. Rhythm Heaven in 20 seconds. */
class RhythmGame(p: GameParams) : BaseGame(p) {
    class Beat(val at: Float) { var result = PENDING }

    private val interval = 60f / (84f + 10f * p.speed)
    val beats: List<Beat>
    var goodHits = 0; private set
    var misses = 0; private set
    var lastRating = ""; private set
    private val total = p.goal + 6

    init { beats = List(total) { Beat(LEAD + it * interval) } }

    override val hud get() = "🥁 $goodHits/${p.goal}   missed $misses"

    override fun step(dt: Float) {
        for (b in beats) if (b.result == PENDING && time > b.at + OKAY) {
            b.result = MISS; misses++; bad(); lastRating = "miss"
        }
        if (goodHits + beats.count { it.result == PENDING } < p.goal) lose()
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING) return
        val b = beats.filter { it.result == PENDING }.minByOrNull { abs(it.at - time) } ?: return
        val err = abs(b.at - time)
        if (err > OKAY) return // stray tap far from any beat: ignore, no penalty
        b.result = if (err <= PERFECT) PERFECT_HIT else GOOD_HIT
        lastRating = if (err <= PERFECT) "perfect!" else "good"
        goodHits++; good()
        if (goodHits >= p.goal) win()
    }

    override fun draw(scene: Scene) {
        scene.background = 0xFF2B1038.toInt()
        scene.circle(50f, 85f, 9f, Pal.WHITE, stroke = 1.5f)
        scene.circle(50f, 85f, 4f, Pal.YELLOW)
        for (b in beats) {
            val untilBeat = b.at - time
            if (b.result == PENDING && untilBeat in -OKAY..APPROACH) {
                val k = (untilBeat / APPROACH).coerceIn(0f, 1f)
                scene.circle(50f, 85f, 9f + 32f * k, Pal.PURPLE, stroke = 1.2f)
            }
        }
        scene.text(50f, 130f, lastRating, 10f, Pal.WHITE)
    }

    companion object {
        const val LEAD = 1.6f; const val APPROACH = 0.9f
        const val PERFECT = 0.07f; const val OKAY = 0.19f
        const val PENDING = 0; const val MISS = 1; const val GOOD_HIT = 2; const val PERFECT_HIT = 3
    }
}

// ───────────────────────── Tilt Maze ─────────────────────────

/** Roll the ball into the green hole; avoid the pits. Tilt the phone, or drag if there's no sensor. */
class TiltGame(p: GameParams) : BaseGame(p) {
    var x = 15f; var y = 20f; var vx = 0f; var vy = 0f
        private set
    var goalX = 80f; var goalY = 130f; private set
    val pits = ArrayList<Triple<Float, Float, Float>>()
    var reached = 0; private set
    private var ax = 0f
    private var ay = 0f
    private var dragX = Float.NaN
    private var dragY = Float.NaN

    override val usesTilt get() = true
    override val hud get() = "🎱 $reached/${p.goal}"

    init { layout() }

    private fun layout() {
        x = rnd.range(12f, 88f); y = rnd.range(14f, 40f); vx = 0f; vy = 0f
        goalX = rnd.range(12f, 88f); goalY = rnd.range(115f, 148f)
        pits.clear()
        var guard = 0
        while (pits.size < 2 + p.speed / 3 && guard++ < 400) {
            val px = rnd.range(14f, 86f); val py = rnd.range(40f, 112f)
            val r = rnd.range(7f, 10f)
            // keep the direct path from start to hole clear, so the level is always beatable
            if (distToSegment(px, py, x, y, goalX, goalY) > r + 9f && dist(px, py, x, y) > r + 14f &&
                dist(px, py, goalX, goalY) > r + 14f && pits.none { dist(it.first, it.second, px, py) < it.third + r + 6f }
            ) pits += Triple(px, py, r)
        }
    }

    override fun tilt(ax: Float, ay: Float) { this.ax = ax; this.ay = ay }
    override fun pointerDown(x: Float, y: Float) { dragX = x; dragY = y }
    override fun pointerMove(x: Float, y: Float) { dragX = x; dragY = y }
    override fun pointerUp(x: Float, y: Float) { dragX = Float.NaN; dragY = Float.NaN }

    override fun step(dt: Float) {
        var fx = ax * K * pace
        var fy = ay * K * pace
        if (!dragX.isNaN()) { // finger acts like gravity toward the touch point
            fx += (dragX - x).coerceIn(-20f, 20f) * 3.2f * pace
            fy += (dragY - y).coerceIn(-20f, 20f) * 3.2f * pace
        }
        vx += fx * dt; vy += fy * dt
        val damp = 1f - 1.6f * dt
        vx *= damp; vy *= damp
        x += vx * dt; y += vy * dt
        if (x < R) { x = R; vx = abs(vx) * 0.4f }
        if (x > 100f - R) { x = 100f - R; vx = -abs(vx) * 0.4f }
        if (y < R) { y = R; vy = abs(vy) * 0.4f }
        if (y > 160f - R) { y = 160f - R; vy = -abs(vy) * 0.4f }

        if (pits.any { dist(x, y, it.first, it.second) < it.third - 1f }) { bad(); x = 15f; y = 15f; vx = 0f; vy = 0f }
        if (dist(x, y, goalX, goalY) < 6f) {
            reached++; good()
            if (reached >= p.goal) win() else layout()
        }
    }

    override fun draw(scene: Scene) {
        scene.background = 0xFF22313F.toInt()
        for ((px, py, r) in pits) { scene.circle(px, py, r, 0xFF05070A.toInt()); scene.circle(px, py, r, Pal.RED, stroke = 1f) }
        scene.circle(goalX, goalY, 7f, Pal.GREEN)
        scene.circle(goalX, goalY, 3f, Pal.NIGHT)
        scene.circle(x, y, R, Pal.WHITE)
        scene.circle(x - 1.2f, y - 1.2f, 1.6f, 0xFFB0BEC5.toInt())
    }

    companion object { const val R = 3.5f; const val K = 9f }
}

internal fun distToSegment(px: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float): Float {
    val dx = x2 - x1; val dy = y2 - y1
    val len2 = dx * dx + dy * dy
    if (len2 == 0f) return dist(px, py, x1, y1)
    val t = (((px - x1) * dx + (py - y1) * dy) / len2).coerceIn(0f, 1f)
    return dist(px, py, x1 + t * dx, y1 + t * dy)
}

// ───────────────────────── Trench Cannon ─────────────────────────

/** Invaders march down the field. Tap to fire a shell *where they'll be* and blow them up. */
class CannonGame(p: GameParams) : BaseGame(p) {
    class Invader(var x: Float, var y: Float, val vy: Float, val vx: Float)
    class Shell(val fromX: Float, val toX: Float, val toY: Float, var t: Float, val duration: Float)

    val invaders = ArrayList<Invader>()
    val shells = ArrayList<Shell>()
    private val blasts = ArrayList<Triple<Float, Float, Float>>()
    var stopped = 0; private set
    var lives = MAX_LIVES; private set
    private var spawnIn = 0.3f
    private var cooldown = 0f

    override val hud get() = "💣 $stopped/${p.goal}   ${hearts(lives, MAX_LIVES)}"

    override fun step(dt: Float) {
        cooldown = max(0f, cooldown - dt)
        blasts.replaceAll { Triple(it.first, it.second, it.third - dt) }
        blasts.removeAll { it.third <= 0f }
        spawnIn -= dt
        if (spawnIn <= 0f) {
            invaders += Invader(rnd.range(10f, 90f), -4f, rnd.range(11f, 16f) * pace, rnd.range(-4f, 4f))
            spawnIn = rnd.range(0.7f, 1.2f) / pace
        }
        val inv = invaders.iterator()
        while (inv.hasNext()) {
            val i = inv.next()
            i.y += i.vy * dt; i.x = (i.x + i.vx * dt).clampTo(5f, 95f)
            if (i.y >= LINE_Y) { inv.remove(); lives--; bad(); if (lives <= 0) lose() }
        }
        val sh = shells.iterator()
        while (sh.hasNext()) {
            val s = sh.next()
            s.t += dt
            if (s.t >= s.duration) {
                sh.remove()
                blasts += Triple(s.toX, s.toY, 0.3f)
                val dead = invaders.filter { dist(it.x, it.y, s.toX, s.toY) <= BLAST_R }
                invaders.removeAll(dead.toSet())
                if (dead.isNotEmpty()) { stopped += dead.size; good(); if (stopped >= p.goal) win() }
            }
        }
    }

    override fun pointerDown(x: Float, y: Float) {
        if (status != GameStatus.PLAYING || cooldown > 0f) return
        val ty = y.clampTo(5f, LINE_Y)
        shells += Shell(50f, x.clampTo(0f, 100f), ty, 0f, (dist(50f, 152f, x, ty) / SHELL_SPEED).coerceAtLeast(0.12f))
        cooldown = 0.35f
    }

    /** How long a shell fired now at (x, y) takes to land; used by bots and for aiming help. */
    fun flightTime(x: Float, y: Float) = (dist(50f, 152f, x, y.clampTo(5f, LINE_Y)) / SHELL_SPEED).coerceAtLeast(0.12f)

    override fun draw(scene: Scene) {
        scene.background = 0xFF2A2415.toInt()
        scene.line(0f, LINE_Y, 100f, LINE_Y, 0.8f, Pal.RED)
        for (i in invaders) scene.text(i.x, i.y, "🪖", 10f)
        for (s in shells) {
            val k = s.t / s.duration
            scene.circle(s.fromX + (s.toX - s.fromX) * k, 152f + (s.toY - 152f) * k, 1.6f, Pal.YELLOW)
        }
        for ((x, y, left) in blasts) { scene.circle(x, y, BLAST_R * (1f - left / 0.3f * 0.5f), Pal.ORANGE); scene.text(x, y, "💥", 14f) }
        scene.text(50f, 154f, "💣", 12f)
    }

    companion object { const val LINE_Y = 140f; const val MAX_LIVES = 5; const val SHELL_SPEED = 150f; const val BLAST_R = 14f }
}
