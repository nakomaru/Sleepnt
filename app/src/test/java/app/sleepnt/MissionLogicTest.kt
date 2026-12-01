package app.sleepnt

import app.sleepnt.domain.*
import app.sleepnt.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MissionLogicTest {

    // ── math ──
    /** Tiny evaluator so the test checks the *text* really equals the stored answer. */
    private fun eval(expr: String): Int {
        val s = expr.replace('×', '*').replace('÷', '/').replace('−', '-').replace(" ", "")
        var i = 0
        fun peek() = if (i < s.length) s[i] else '\u0000'
        lateinit var addSub: () -> Int
        fun atom(): Int {
            if (peek() == '(') { i++; val v = addSub(); i++; return v }
            val st = i
            while (peek().isDigit()) i++
            return s.substring(st, i).toInt()
        }
        fun mulDiv(): Int {
            var v = atom()
            while (peek() == '*' || peek() == '/') {
                val op = s[i++]; val r = atom()
                if (op == '/') { assertEquals("exact division in '$expr'", 0, v % r); v /= r } else v *= r
            }
            return v
        }
        addSub = {
            var v = mulDiv()
            while (peek() == '+' || peek() == '-') { val op = s[i++]; val r = mulDiv(); v = if (op == '+') v + r else v - r }
            v
        }
        return addSub()
    }

    @Test fun `generated math text always evaluates to the stored answer, and answers are positive`() {
        val r = Random(42)
        for (d in 1..5) repeat(500) {
            val p = MathProblems.generate(d, r)
            assertEquals("difficulty $d: ${p.text}", p.answer, eval(p.text))
            assertTrue("negative answer for ${p.text}", p.answer >= 0)
        }
    }

    @Test fun `higher difficulty yields bigger answers on average`() {
        val r = Random(1)
        fun avg(d: Int) = (1..400).map { MathProblems.generate(d, r).answer }.average()
        assertTrue(avg(1) < avg(3)); assertTrue(avg(3) < avg(5))
    }

    // ── text ──
    @Test fun `similarity ignores case and punctuation`() {
        assertEquals(1.0, TextSimilarity.similarity("Good morning, I'm awake!", "good morning im awake"), 1e-9)
    }

    @Test fun `similarity tolerates small recognizer errors but rejects different phrases`() {
        assertTrue(TextSimilarity.similarity("good morning i am a wake", "good morning i am awake") >= 0.85)
        assertTrue(TextSimilarity.similarity("banana pancakes", "good morning i am awake") < 0.4)
        assertEquals(0.0, TextSimilarity.similarity("", "anything"), 0.0)
    }

    @Test fun `extra words around the target still count`() {
        assertEquals(1.0, TextSimilarity.similarity("uh okay good morning i am awake thanks", "good morning i am awake"), 0.0)
    }

    @Test fun `best of hypotheses`() {
        assertEquals(1.0, TextSimilarity.best(listOf("nope", "time to get up"), "Time to get up!"), 1e-9)
    }

    @Test fun `typing match is forgiving about case, punctuation and spacing only`() {
        assertTrue(TextSimilarity.typedMatches("The  early bird, catches the worm.", "the early bird catches the worm"))
        assertFalse(TextSimilarity.typedMatches("the early bird catches the worms", "the early bird catches the worm"))
    }

    @Test fun `levenshtein basics`() {
        assertEquals(3, TextSimilarity.levenshtein("kitten", "sitting"))
        assertEquals(0, TextSimilarity.levenshtein("", ""))
        assertEquals(4, TextSimilarity.levenshtein("", "abcd"))
    }

    // ── shake ──
    @Test fun `shake counts spikes, ignores rest and debounces`() {
        val d = ShakeDetector(sensitivity = 3)
        // phone lying still: 1g
        for (t in 0..2000 step 20) assertFalse(d.onSample(0f, 0f, 9.81f, t.toLong()))
        assertTrue(d.onSample(0f, 0f, 30f, 3000))      // ~3g spike
        assertFalse(d.onSample(0f, 0f, 30f, 3100))     // too soon: same shake
        assertTrue(d.onSample(0f, 0f, 30f, 3300))
        assertEquals(2, d.count)
    }

    @Test fun `higher sensitivity triggers on gentler motion`() {
        val gentle = 2.0f * 9.80665f
        assertFalse(ShakeDetector(1).onSample(gentle, 0f, 0f, 0))
        assertTrue(ShakeDetector(5).onSample(gentle, 0f, 0f, 0))
    }

    // ── steps ──
    @Test fun `step counter uses first reading as zero and survives reset`() {
        val t = StepTracker(10)
        t.onCounter(5000f); assertEquals(0, t.steps)
        t.onCounter(5004f); assertEquals(4, t.steps)
        t.onCounter(5010f); assertTrue(t.done)
        val t2 = StepTracker(10); t2.onCounter(100f); t2.onCounter(105f); t2.onCounter(3f) // counter reset
        assertEquals(5, t2.steps)
    }

    @Test fun `step detector increments`() {
        val t = StepTracker(2); t.onStep(); assertFalse(t.done); t.onStep(); assertTrue(t.done)
    }

    // ── light ──
    @Test fun `light must be sustained, resets when it drops, completes on ticks without new events`() {
        val l = LightHoldTracker(minLux = 100f, holdMs = 5000, alpha = 1f)
        l.onLux(20f, 0); assertEquals(0f, l.progress, 0f)
        l.onLux(300f, 1000); assertEquals(0f, l.progress, 0f)
        l.tick(3500); assertEquals(0.5f, l.progress, 1e-6f)
        l.onLux(20f, 4000); assertEquals(0f, l.progress, 0f)       // dropped: reset
        l.onLux(300f, 5000); l.tick(9000); assertFalse(l.done)
        l.tick(10_000); assertTrue(l.done)                          // sensor silent, time passes
    }

    // ── memory ──
    @Test fun `memory game progresses, grows, and wins`() {
        val g = MemoryGame(rounds = 2, startLength = 2, random = Random(7))
        var pattern = g.pattern
        assertEquals(2, pattern.size)
        assertEquals(MemoryGame.Result.CORRECT, g.press(pattern[0]))
        assertEquals(MemoryGame.Result.ROUND_COMPLETE, g.press(pattern[1]))
        pattern = g.pattern
        assertEquals(3, pattern.size)
        assertEquals(MemoryGame.Result.CORRECT, g.press(pattern[0]))
        assertEquals(MemoryGame.Result.CORRECT, g.press(pattern[1]))
        assertEquals(MemoryGame.Result.WON, g.press(pattern[2]))
    }

    @Test fun `memory game wrong tap resets the round`() {
        val g = MemoryGame(rounds = 2, startLength = 3, random = Random(3))
        val wrong = (g.pattern[0] + 1) % 9
        assertEquals(MemoryGame.Result.WRONG, g.press(wrong))
        g.restartRound()
        assertEquals(3, g.pattern.size)
        assertEquals(0, g.currentRound)
    }

    // ── image signature ──
    private fun scene(w: Int, h: Int, seed: Int, brightness: Int = 0, dx: Int = 0, noise: Int = 0): IntArray {
        val r = Random(seed + 1000)
        val rects = List(6) { intArrayOf(r.nextInt(w), r.nextInt(h), r.nextInt(w / 4, w / 2), r.nextInt(h / 4, h / 2), r.nextInt(0xFFFFFF)) }
        val nz = Random(99)
        return IntArray(w * h) { i ->
            val x = (i % w) - dx; val y = i / w
            var c = 0x303030
            for (q in rects) if (x >= q[0] && x < q[0] + q[2] && y >= q[1] && y < q[1] + q[3]) c = q[4]
            fun ch(v: Int) = (v + brightness + if (noise > 0) nz.nextInt(-noise, noise + 1) else 0).coerceIn(0, 255)
            0xFF000000.toInt() or (ch((c shr 16) and 255) shl 16) or (ch((c shr 8) and 255) shl 8) or ch(c and 255)
        }
    }

    private fun sig(p: IntArray, w: Int = 160, h: Int = 120) = ImageSignature.fromArgb(p, w, h)

    @Test fun `same scene scores high even with brightness change, noise and a small shift`() {
        val ref = sig(scene(160, 120, 5))
        assertTrue(ref.similarity(sig(scene(160, 120, 5))) > 0.98)
        assertTrue(ref.similarity(sig(scene(160, 120, 5, brightness = 25, noise = 8))) > 0.80)
        assertTrue("small shift", ref.similarity(sig(scene(160, 120, 5, dx = 8))) > 0.75)
    }

    @Test fun `different scenes score low`() {
        val ref = sig(scene(160, 120, 5))
        for (seed in listOf(6, 7, 8, 9, 10)) assertTrue("seed $seed", ref.similarity(sig(scene(160, 120, seed))) < 0.6)
    }

    @Test fun `lens-covered black frame never matches`() {
        val ref = sig(scene(160, 120, 5))
        assertTrue(ref.similarity(sig(IntArray(160 * 120) { 0xFF000000.toInt() })) < 0.3)
    }

    // ── difficulty scaling ──
    @Test fun `difficulty scales workload up and down around the configured baseline`() {
        val r = Random(1)
        val shake = ShakeMission(shakes = 40)
        assertEquals(20, (shake.atDifficulty(1, r) as ShakeMission).shakes)
        assertEquals(40, (shake.atDifficulty(3, r) as ShakeMission).shakes)
        assertEquals(80, (shake.atDifficulty(5, r) as ShakeMission).shakes)
        assertTrue((StepsMission(100).atDifficulty(1, r) as StepsMission).steps < 100)
        assertTrue((LightMission(holdSeconds = 10).atDifficulty(5, r) as LightMission).holdSeconds > 10)
        assertEquals(5, (MemoryMission(startLength = 3).atDifficulty(5, r) as MemoryMission).startLength)
        assertEquals(64, (PhotoMission(minSimilarityPercent = 70).atDifficulty(1, r) as PhotoMission).minSimilarityPercent)
        assertEquals(3, (MathMission(2).atDifficulty(6, r) as MathMission).count) // past 5, extra problems
    }

    @Test fun `binary missions never change with difficulty`() {
        val code = CodeMission(listOf(RegisteredCode("x", "bathroom")))
        assertSame(code, code.atDifficulty(1))
        assertSame(code, code.atDifficulty(8))
    }

    @Test fun `typing and voice pick short phrases when easy and long ones when hard`() {
        val phrases = listOf("go", "get up now please", "a journey of a thousand miles begins with a single step")
        val r = Random(3)
        assertEquals(listOf("go"), (TypingMission(phrases).atDifficulty(1, r) as TypingMission).phrases)
        assertEquals(listOf(phrases[2]), (TypingMission(phrases).atDifficulty(8, r) as TypingMission).phrases)
        assertTrue((VoiceMission(phrases).atDifficulty(8, r) as VoiceMission).minSimilarityPercent > VoiceMission().minSimilarityPercent)
    }
    private fun pickBlank() = (TypingMission(emptyList()).atDifficulty(3) as TypingMission).phrases.single()

    @Test fun `blank phrases fall back to the built-in sentences for the difficulty`() {
        val r = Random(5)
        val easy = (TypingMission(emptyList()).atDifficulty(1, r) as TypingMission).phrases.single()
        val hard = (TypingMission(emptyList()).atDifficulty(8, r) as TypingMission).phrases.single()
        assertTrue(easy in PhrasePool.forLevel(1))
        assertTrue(hard in PhrasePool.forLevel(8))
        assertTrue("harder sentences are longer on average", PhrasePool.forLevel(8).map { it.length }.average() > PhrasePool.forLevel(1).map { it.length }.average())
        val voice = (VoiceMission(emptyList()).atDifficulty(3, r) as VoiceMission).phrases.single()
        assertTrue(voice in PhrasePool.forLevel(3))
    }

    @Test fun `the alarm's own phrases win over the built-in ones`() {
        assertEquals(listOf("only mine"), (TypingMission(listOf("only mine")).atDifficulty(8, Random(1)) as TypingMission).phrases)
    }

    @Test fun `game difficulty raises speed and goal, within bounds`() {
        val g = GameMission(GameId.WHACK, goal = 10, speed = 3)
        val easy = g.atDifficulty(1) as GameMission
        val hard = g.atDifficulty(5) as GameMission
        assertTrue(easy.speed < g.speed && g.speed < hard.speed)
        assertTrue(easy.goal < g.goal && g.goal < hard.goal)
        val extreme = GameMission(GameId.WHACK, goal = 30, speed = 8).atDifficulty(8) as GameMission
        assertTrue(extreme.speed <= 8 && extreme.goal <= GameId.WHACK.goalRange.last * 2)
    }

    @Test fun `every game has sane metadata`() {
        for (g in GameId.values()) {
            assertTrue("${g.name} default in range", g.goalDefault in g.goalRange)
            assertTrue("${g.name} has how-to", g.howTo.length > 10)
        }
        assertEquals("unique titles", GameId.values().size, GameId.values().map { it.title }.toSet().size)
    }

    @Test fun `step difficulty ramps linearly across repeats`() {
        val s = MissionStep(MathMission(), repeats = 4, difficulty = 1, maxDifficulty = 4)
        assertEquals(listOf(1, 2, 3, 4), (0..3).map { s.difficultyAt(it) })
        assertEquals(3, MissionStep(MathMission(), repeats = 5, difficulty = 3).difficultyAt(4))
        assertEquals("no ramp when max <= start", 3, MissionStep(MathMission(), repeats = 5, difficulty = 3, maxDifficulty = 2).difficultyAt(4))
        assertEquals(2, MissionStep(MathMission(), repeats = 1, difficulty = 2, maxDifficulty = 5).difficultyAt(0))
    }

    // ── vibration ──
    @Test fun `vibration waveforms are well-formed`() {
        for (p in VibrationPattern.values()) for (ramp in listOf(true, false)) {
            val w = VibrationPlan.build(p, ramp)
            if (p == VibrationPattern.OFF) { assertNull(w); continue }
            w!!
            assertEquals(w.timings.size, w.amplitudes.size)
            assertEquals(0L, w.timings[0])
            assertTrue(w.repeatIndex in 0 until w.timings.size)
            assertTrue(w.amplitudes.all { it in 0..255 })
            assertTrue(w.timings.all { it >= 0 })
        }
        val ramped = VibrationPlan.build(VibrationPattern.STANDARD, true)!!
        val flat = VibrationPlan.build(VibrationPattern.STANDARD, false)!!
        assertTrue(ramped.timings.size > flat.timings.size)
        assertEquals("ramp starts weaker than steady state", true, ramped.amplitudes[1] < flat.amplitudes[1])
    }

    // ── serialization of the polymorphic config ──
    @Test fun `alarm config round-trips through JSON including every mission type`() {
        val cfg = AlarmConfig(
            missions = MissionPlan(
                steps = MissionType.values().map { MissionStep(defaultMission(it), repeats = 2, difficulty = 2, maxDifficulty = 4) } +
                    GameId.values().map { MissionStep(GameMission(it)) },
            ),
            snooze = SnoozeConfig(challenge = MissionStep(MathMission(1), difficulty = 1)),
        )
        val json = app.sleepnt.data.AppJson.encodeToString(AlarmConfig.serializer(), cfg)
        assertEquals(cfg, app.sleepnt.data.AppJson.decodeFromString(AlarmConfig.serializer(), json))
    }

    @Test fun `old JSON missing newer fields still decodes with defaults`() {
        val decoded = app.sleepnt.data.AppJson.decodeFromString(AlarmConfig.serializer(), """{"guard":{"minutes":15},"futureField":1}""")
        assertEquals(15, decoded.guard.minutes)
        assertTrue(decoded.guard.oathBypass)
        assertEquals(VolumeConfig(), decoded.volume)
    }
}
