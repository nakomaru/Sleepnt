package app.sleepnt

import app.sleepnt.games.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * Every game gets three checks, using small "bots" that play through the public input API:
 *  1. a competent bot WINS (so the game is actually beatable),
 *  2. a do-nothing / careless bot LOSES (so a sleepy tap can't skip it),
 *  3. drawing never throws and produces something.
 */
class GamesTest {
    private val dt = 1f / 60f

    private fun params(goal: Int, speed: Int = 3, seed: Int = 1) = GameParams(goal, speed, 0, Random(seed))

    /** Run [bot] each frame until the game ends or [maxSeconds] pass. */
    private fun <G : MiniGame> play(g: G, maxSeconds: Float = 120f, bot: (G, Float) -> Unit): G {
        var t = 0f
        val scene = Scene()
        while (g.status == GameStatus.PLAYING && t < maxSeconds) {
            bot(g, t)
            g.update(dt)
            t += dt
            if ((t * 10).toInt() % 7 == 0) { scene.clear(); g.draw(scene) }
        }
        return g
    }

    private fun drawsSomething(g: MiniGame) {
        val s = Scene(); g.draw(s); assertTrue("${g::class.simpleName} drew nothing", s.ops.isNotEmpty() || g is LightsOutGame)
        assertTrue(g.hud.isNotBlank())
    }

    // ── Whack-a-Zombie ──
    @Test fun `whack - bot that hits zombies wins`() {
        val g = play(WhackGame(params(10))) { game, _ -> game.holes.firstOrNull { it.kind == WhackGame.ZOMBIE }?.let { game.pointerDown(it.x, it.y) } }
        assertEquals(GameStatus.WON, g.status); assertEquals(10, g.whacked)
    }
    @Test fun `whack - hitting the sleepers loses`() {
        val g = play(WhackGame(params(10))) { game, _ -> game.holes.firstOrNull { it.kind == WhackGame.SLEEPER }?.let { game.pointerDown(it.x, it.y) } }
        assertEquals(GameStatus.LOST, g.status)
    }
    @Test fun `whack - doing nothing loses by letting zombies escape`() {
        val g = play(WhackGame(params(10))) { _, _ -> }
        assertEquals(GameStatus.LOST, g.status); assertEquals(WhackGame.MAX_ESCAPED, g.escaped)
        drawsSomething(g)
    }
    @Test fun `whack - tapping empty ground does nothing`() {
        val g = WhackGame(params(5)); g.pointerDown(1f, 1f); g.update(dt)
        assertEquals(0, g.mistakes); assertEquals(0, g.whacked)
    }

    // ── Needle ──
    @Test fun `needle - bot that taps in the zone wins, spamming loses`() {
        val win = play(NeedleGame(params(3))) { g, _ -> if (abs(g.needle - g.zoneCenter) < g.zoneHalf * 0.5f) g.pointerDown(0f, 0f) }
        assertEquals(GameStatus.WON, win.status)
        val spam = play(NeedleGame(params(5))) { g, _ -> g.pointerDown(0f, 0f) }
        assertEquals(GameStatus.LOST, spam.status)
        drawsSomething(spam)
    }
    @Test fun `needle zone shrinks as you hit`() {
        val g = NeedleGame(params(8)); val before = g.zoneHalf
        repeat(3) { while (abs(g.needle - g.zoneCenter) > g.zoneHalf * 0.4f) g.update(dt); g.pointerDown(0f, 0f) }
        assertTrue(g.zoneHalf < before)
    }

    // ── Quick Draw ──
    @Test fun `reflex - waiting for the signal wins, jumping the gun loses, sleeping loses`() {
        val win = play(ReflexGame(params(3))) { g, _ -> if (g.phase == ReflexGame.Phase.GO) g.pointerDown(0f, 0f) }
        assertEquals(GameStatus.WON, win.status)
        val early = play(ReflexGame(params(3))) { g, t -> if ((t * 60).toInt() % 20 == 0) g.pointerDown(0f, 0f) }
        assertEquals(GameStatus.LOST, early.status)
        val asleep = play(ReflexGame(params(3))) { _, _ -> }
        assertEquals(GameStatus.LOST, asleep.status)
        drawsSomething(asleep)
    }

    // ── Asteroids ──
    @Test fun `asteroids - bot that shoots rocks wins, idling loses`() {
        val win = play(AsteroidsGame(params(12))) { g, _ -> g.rocks.maxByOrNull { it.y }?.let { g.pointerDown(it.x, it.y) } }
        assertEquals(GameStatus.WON, win.status)
        val idle = play(AsteroidsGame(params(12))) { _, _ -> }
        assertEquals(GameStatus.LOST, idle.status); assertEquals(0, idle.shields)
        drawsSomething(idle)
    }

    // ── Fruit catch ──
    @Test fun `catch - bot that chases good fruit wins`() {
        val g = play(CatchGame(params(12))) { game, _ ->
            val target = game.items.filter { !it.rotten && it.y > 20f }.maxByOrNull { it.y }
            if (target != null) game.pointerMove(target.x, 0f)
        }
        assertEquals(GameStatus.WON, g.status)
        drawsSomething(g)
    }
    @Test fun `catch - sitting in the middle eventually catches a rotten one`() {
        val g = play(CatchGame(params(100))) { _, _ -> }
        assertTrue(g.status != GameStatus.WON)
    }
    @Test fun `catch - basket can't teleport`() {
        val g = CatchGame(params(10)); g.pointerMove(95f, 0f); g.update(0.016f)
        assertTrue("moved ${g.basketX - 50f}", g.basketX - 50f < 5f)
    }

    // ── Flappy ──
    @Test fun `flappy - bot that aims for gap centers wins, never flapping loses`() {
        val g = play(FlappyGame(params(6))) { game, _ ->
            val next = game.pipes.filter { it.x > FlappyGame.BAT_X - FlappyGame.PIPE_HALF - 2f }.minByOrNull { it.x }
            val target = next?.gapY ?: 80f
            if (game.y > target + 6f && game.vy > -20f) game.pointerDown(0f, 0f)
        }
        assertEquals(GameStatus.WON, g.status); assertEquals(0, g.crashes)
        val idle = play(FlappyGame(params(6))) { _, _ -> }
        assertEquals(GameStatus.LOST, idle.status)
        drawsSomething(idle)
    }

    // ── Dodge ──
    @Test fun `dodge - bot that finds the safest spot survives, a sitting duck does not`() {
        val g = play(DodgeGame(params(15)), 40f) { game, _ ->
            val threats = game.rocks.filter { r -> val eta = (DodgeGame.SHIP_Y - r.y) / r.vy; eta in -0.1f..1.1f }
            val clearance = { x: Float -> threats.minOfOrNull { abs(it.x - x) - (it.r + 5f) } ?: 100f }
            val here = clearance(game.shipX)
            if (here < 3f) {
                val best = (5..95).map { it.toFloat() }.filter { clearance(it) > 4f }.minByOrNull { abs(it - game.shipX) }
                    ?: (5..95).map { it.toFloat() }.maxByOrNull { clearance(it) }!!
                game.pointerMove(best, 0f)
            }
        }
        assertEquals(GameStatus.WON, g.status)
        val duck = play(DodgeGame(params(40, speed = 5)), 80f) { _, _ -> }
        assertEquals(GameStatus.LOST, duck.status)
        drawsSomething(duck)
    }

    // ── Breakout ──
    @Test fun `breakout - a paddle that tracks and aims the ball clears the bricks`() {
        val g = play(BreakoutGame(params(12)), 300f) { game, _ ->
            val target = game.bricks.filter { it.alive }.minByOrNull { abs(it.x - game.bx) }
            val off = if (target == null) 0f else ((target.x + 7f - game.bx) / 50f).coerceIn(-0.7f, 0.7f)
            game.pointerMove(game.bx - off * BreakoutGame.PADDLE_W / 2f, 0f)
        }
        assertEquals(GameStatus.WON, g.status); assertEquals(12, g.smashed)
        drawsSomething(g)
    }
    @Test fun `breakout - an idle paddle loses all lives`() {
        val g = play(BreakoutGame(params(12)), 200f) { game, _ -> game.pointerMove(5f, 0f) }
        assertEquals(GameStatus.LOST, g.status)
    }
    @Test fun `breakout - the ball never escapes the playfield and bricks only go away`() {
        val g = BreakoutGame(params(24, speed = 6, seed = 9))
        var last = g.bricks.count { it.alive }
        repeat(60 * 90) {
            g.pointerMove(g.bx, 0f); g.update(dt)
            assertTrue(g.bx in 0f..100f); assertTrue(g.by in 0f..170f)
            val now = g.bricks.count { it.alive }; assertTrue(now <= last); last = now
        }
    }

    // ── Rhythm ──
    @Test fun `rhythm - tapping on the beat wins, ignoring it loses`() {
        val win = play(RhythmGame(params(8))) { g, t -> if (g.beats.any { it.result == RhythmGame.PENDING && abs(it.at - t) < 0.5f / 60f }) g.pointerDown(0f, 0f) }
        assertEquals(GameStatus.WON, win.status)
        val sleep = play(RhythmGame(params(8))) { _, _ -> }
        assertEquals(GameStatus.LOST, sleep.status)
        drawsSomething(sleep)
    }
    @Test fun `rhythm - a tap far from any beat is ignored without penalty`() {
        val g = RhythmGame(params(8)); g.pointerDown(0f, 0f)
        assertEquals(0, g.goodHits); assertEquals(0, g.misses)
    }
    @Test fun `rhythm - a mushy tap is good but not perfect`() {
        val g = RhythmGame(params(8)); var t = 0f
        while (t < g.beats[0].at - 0.12f) { g.update(dt); t += dt }
        g.pointerDown(0f, 0f)
        assertEquals(RhythmGame.GOOD_HIT, g.beats[0].result)
    }

    // ── Tilt ──
    @Test fun `tilt - steering toward the hole wins`() {
        val g = play(TiltGame(params(2)), 120f) { game, _ ->
            game.tilt((game.goalX - game.x).coerceIn(-6f, 6f) * 0.8f - game.vx * 0.15f, (game.goalY - game.y).coerceIn(-6f, 6f) * 0.8f - game.vy * 0.15f)
        }
        assertEquals(GameStatus.WON, g.status)
        drawsSomething(g)
    }
    @Test fun `tilt - dragging works as a fallback and pits are never on the direct path`() {
        repeat(30) { seed ->
            val g = TiltGame(params(3, 5, seed))
            for ((px, py, r) in g.pits) assertTrue("seed $seed", distToSegment(px, py, g.x, g.y, g.goalX, g.goalY) > r + 8f)
        }
        val g = play(TiltGame(params(1)), 120f) { game, _ -> game.pointerMove(game.goalX, game.goalY) }
        assertEquals(GameStatus.WON, g.status)
    }

    // ── Cannon ──
    @Test fun `cannon - leading the target wins, idling loses`() {
        val g = play(CannonGame(params(10)), 200f) { game, _ ->
            val inv = game.invaders.filter { it.y > 15f }.maxByOrNull { it.y }
            if (inv != null) {
                val ft = game.flightTime(inv.x, inv.y)
                game.pointerDown((inv.x + inv.vx * ft), inv.y + inv.vy * ft)
            }
        }
        assertEquals(GameStatus.WON, g.status)
        val idle = play(CannonGame(params(10))) { _, _ -> }
        assertEquals(GameStatus.LOST, idle.status)
        drawsSomething(idle)
    }
    @Test fun `cannon - fire rate is limited`() {
        val g = CannonGame(params(10)); g.pointerDown(50f, 50f); g.pointerDown(60f, 50f)
        assertEquals(1, g.shells.size)
    }

    // ── Odd one out ──
    @Test fun `odd one out - picking the odd tile wins, guessing wrong loses`() {
        val win = play(OddOneGame(params(5))) { g, _ -> val c = 84f / g.n; g.pointerDown(8f + (g.answer % g.n) * c + c / 2, 40f + (g.answer / g.n) * c + c / 2) }
        assertEquals(GameStatus.WON, win.status)
        val bad = play(OddOneGame(params(5))) { g, _ -> val w = (g.answer + 1) % (g.n * g.n); val c = 84f / g.n; g.pointerDown(8f + (w % g.n) * c + c / 2, 40f + (w / g.n) * c + c / 2) }
        assertEquals(GameStatus.LOST, bad.status)
        drawsSomething(bad)
    }
    @Test fun `odd one out - grid grows and difference shrinks`() {
        val g = OddOneGame(params(15)); assertEquals(3, g.n)
        repeat(8) { val c = 84f / g.n; g.pointerDown(8f + (g.answer % g.n) * c + c / 2, 40f + (g.answer / g.n) * c + c / 2) }
        assertTrue(g.n >= 5)
    }

    // ── Number rush ──
    @Test fun `number rush - tapping in order wins, the clock and mistakes can lose`() {
        val win = play(NumberOrderGame(params(9))) { g, _ -> val pos = g.positions[g.next - 1]; g.pointerDown(pos.first, pos.second) }
        assertEquals(GameStatus.WON, win.status)
        val slow = play(NumberOrderGame(params(9))) { _, _ -> }
        assertEquals(GameStatus.LOST, slow.status)
        val sloppy = play(NumberOrderGame(params(9))) { g, _ -> val pos = g.positions[(g.next) % g.positions.size]; g.pointerDown(pos.first, pos.second) }
        assertEquals(GameStatus.LOST, sloppy.status)
        drawsSomething(slow)
    }
    @Test fun `number rush - numbers never overlap`() {
        repeat(40) { seed ->
            val g = NumberOrderGame(params(25, 3, seed))
            for (i in g.positions.indices) for (j in i + 1 until g.positions.size)
                assertTrue("seed $seed", kotlin.math.hypot(g.positions[i].first - g.positions[j].first, g.positions[i].second - g.positions[j].second) > 12f)
        }
    }

    // ── Lights out ──
    @Test fun `lights out - replaying the scramble solves every puzzle`() {
        val g = play(LightsOutGame(params(3))) { game, _ -> game.scramble.forEach { game.pointerDown(10f + (it % 3) * 27f + 13f, 40f + (it / 3) * 27f + 13f) } }
        assertEquals(GameStatus.WON, g.status); assertEquals(3, g.solved)
        drawsSomething(g)
    }
    @Test fun `lights out - boards always start unsolved`() {
        repeat(50) { assertTrue(LightsOutGame(params(1, 3, it)).on.any { b -> b }) }
    }

    // ── Stroop ──
    @Test fun `stroop - answering the ink wins, answering the word loses, dithering loses`() {
        fun tap(g: StroopGame, idx: Int) = g.pointerDown(8f + (idx % 2) * 43f + 20f, 97f + (idx / 2) * 27f + 12f)
        val win = play(StroopGame(params(8))) { g, _ -> tap(g, g.inkIndex) }
        assertEquals(GameStatus.WON, win.status)
        val wrong = play(StroopGame(params(8))) { g, _ -> tap(g, g.wordIndex) }
        assertEquals(GameStatus.LOST, wrong.status)
        val slow = play(StroopGame(params(8))) { _, _ -> }
        assertEquals(GameStatus.LOST, slow.status)
        drawsSomething(slow)
    }
    @Test fun `stroop - word and ink always disagree`() {
        repeat(100) { val g = StroopGame(params(5, 3, it)); assertNotEquals(g.wordIndex, g.inkIndex) }
    }

    // ── Pair up ──
    @Test fun `pair up - knowing the faces wins, and mismatches flip back`() {
        val g = MemoryMatchGame(params(6))
        fun tap(i: Int) = g.pointerDown(6f + (i % 4) * 22f + 11f, 35f + (i / 4) * 28f + 14f)
        // peek: flip two that differ, they must hide again
        val a = 0; val b = g.faces.indices.first { g.faces[it] != g.faces[0] }
        tap(a); tap(b); assertTrue(g.up[a] && g.up[b])
        repeat(60) { g.update(dt) }
        assertFalse(g.up[a] || g.up[b])
        val done = BooleanArray(g.faces.size)
        for (i in g.faces.indices) if (!done[i]) { val j = g.faces.indices.first { it != i && g.faces[it] == g.faces[i] }; tap(i); tap(j); done[i] = true; done[j] = true }
        assertEquals(GameStatus.WON, g.status)
        drawsSomething(g)
    }
    @Test fun `pair up - tapping while two cards are showing is ignored`() {
        val g = MemoryMatchGame(params(6)); val b = g.faces.indices.first { g.faces[it] != g.faces[0] }
        fun tap(i: Int) = g.pointerDown(6f + (i % 4) * 22f + 11f, 35f + (i / 4) * 28f + 14f)
        tap(0); tap(b)
        val third = g.faces.indices.first { it != 0 && it != b }
        tap(third); assertFalse(g.up[third])
    }

    // ── Wires ──
    @Test fun `wires - dragging each plug to its socket wins, wrong sockets don't connect`() {
        val g = WiresGame(params(5))
        val wrongSocket = g.rightColor.indexOfFirst { it != 0 }
        g.pointerDown(g.leftX, g.leftY(0)); g.pointerMove(50f, 80f); g.pointerUp(g.rightX, g.rightY(wrongSocket))
        assertEquals(0, g.fixed)
        for (c in 0 until g.n) { g.pointerDown(g.leftX, g.leftY(c)); g.pointerMove(50f, 80f); g.pointerUp(g.rightX, g.rightY(g.rightColor.indexOf(c))) }
        assertEquals(GameStatus.WON, g.status); assertEquals(5, g.fixed)
        drawsSomething(g)
    }
    @Test fun `wires - letting go in empty space cancels the drag`() {
        val g = WiresGame(params(4)); g.pointerDown(g.leftX, g.leftY(1)); g.pointerUp(50f, 10f)
        assertEquals(0, g.fixed); assertFalse(g.connected[1])
    }

    // ── Swipe card ──
    private fun swipe(g: SwipeCardGame, seconds: Float, completeIt: Boolean = true) {
        g.pointerDown(15f, 100f)
        val frames = (seconds / dt).toInt().coerceAtLeast(1)
        val endX = if (completeIt) 90f else 60f // an unfinished swipe lifts the finger before the end of the slot
        for (f in 1..frames) { g.update(dt); g.pointerMove(15f + (endX - 15f) * f / frames, 100f) }
        if (!completeIt) g.pointerUp(endX, 100f)
    }
    @Test fun `swipe card - right speed is accepted, too fast and too slow are rejected`() {
        val g = SwipeCardGame(params(2))
        swipe(g, 0.1f); assertEquals(0, g.good)
        swipe(g, 3f); assertEquals(0, g.good)
        swipe(g, 0.55f); assertEquals(1, g.good)
        swipe(g, 0.6f); assertEquals(GameStatus.WON, g.status)
        drawsSomething(g)
    }
    @Test fun `swipe card - an unfinished swipe doesn't count`() {
        val g = SwipeCardGame(params(2)); swipe(g, 0.5f, completeIt = false)
        assertEquals(0, g.good)
    }
    @Test fun `swipe card - starting off the card does nothing`() {
        val g = SwipeCardGame(params(2)); g.pointerDown(80f, 100f); g.pointerMove(95f, 100f)
        assertEquals(0, g.good)
    }

    // ── cross-cutting ──
    @Test fun `finished games ignore further input and time`() {
        val g = play(NumberOrderGame(params(5))) { game, _ -> val pos = game.positions[game.next - 1]; game.pointerDown(pos.first, pos.second) }
        assertEquals(GameStatus.WON, g.status)
        g.update(100f); g.pointerDown(0f, 0f)
        assertEquals(GameStatus.WON, g.status)
    }

    @Test fun `same seed gives the same game`() {
        assertEquals(WiresGame(params(5, 3, 7)).rightColor, WiresGame(params(5, 3, 7)).rightColor)
        assertEquals(LightsOutGame(params(1, 3, 7)).scramble, LightsOutGame(params(1, 3, 7)).scramble)
    }
}
