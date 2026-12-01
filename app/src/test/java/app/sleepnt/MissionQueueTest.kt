package app.sleepnt

import app.sleepnt.domain.MissionQueue
import app.sleepnt.model.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class MissionQueueTest {
    private fun plan(mode: PlanMode, escalate: Boolean = true, vararg steps: MissionStep) = MissionPlan(steps.toList(), mode, escalate)

    private val shake = MissionStep(ShakeMission(40), repeats = 2, difficulty = 4)
    private val math = MissionStep(MathMission(), repeats = 3, difficulty = 1, maxDifficulty = 3)
    private val steps = MissionStep(StepsMission(40), repeats = 1, difficulty = 2)

    @Test fun `empty chain gives empty queue`() {
        assertTrue(MissionQueue.build(MissionPlan(), 0, Random(1)).isEmpty())
        assertTrue(MissionQueue.build(plan(PlanMode.RANDOM_ONE), 0, Random(1)).isEmpty())
    }

    @Test fun `repeats expand into separate instances`() {
        val q = MissionQueue.build(plan(PlanMode.IN_ORDER, true, shake, math, steps), 0, Random(1))
        assertEquals(2 + 3 + 1, q.size)
        assertEquals(listOf(MissionType.SHAKE, MissionType.SHAKE, MissionType.MATH, MissionType.MATH, MissionType.MATH, MissionType.STEPS), q.map { it.config.type })
    }

    @Test fun `easy to hard is sorted by difficulty for any seed`() {
        for (seed in 1..50) {
            val q = MissionQueue.build(plan(PlanMode.EASY_TO_HARD, true, shake, math, steps), 0, Random(seed))
            assertEquals(q.map { it.difficulty }.sorted(), q.map { it.difficulty })
            assertEquals(listOf(1, 2, 2, 3, 4, 4), q.map { it.difficulty }) // 1,2,3 from math; 2 steps; 4,4 shake
        }
    }

    @Test fun `ties within a difficulty are shuffled, so the order varies across seeds`() {
        val twoAt2 = arrayOf(MissionStep(ShakeMission(), 1, 2), MissionStep(StepsMission(), 1, 2), MissionStep(LightMission(), 1, 2))
        val orders = (1..40).map { seed -> MissionQueue.build(plan(PlanMode.EASY_TO_HARD, true, *twoAt2), 0, Random(seed)).map { it.config.type } }.toSet()
        assertTrue("expected several distinct orders, got $orders", orders.size >= 3)
    }

    @Test fun `in order keeps the author's order even when it's hard-to-easy`() {
        val q = MissionQueue.build(plan(PlanMode.IN_ORDER, true, shake, steps), 0, Random(9))
        assertEquals(listOf(4, 4, 2), q.map { it.difficulty })
    }

    @Test fun `shuffle keeps the same multiset of missions`() {
        val q = MissionQueue.build(plan(PlanMode.SHUFFLE, true, shake, math, steps), 0, Random(2))
        assertEquals(6, q.size)
        assertEquals(listOf(1, 2, 2, 3, 4, 4), q.map { it.difficulty }.sorted())
    }

    @Test fun `random-one picks a single whole step`() {
        val picked = (1..60).map { MissionQueue.build(plan(PlanMode.RANDOM_ONE, true, shake, math, steps), 0, Random(it)) }
        assertTrue(picked.all { it.size in setOf(1, 2, 3) })
        assertEquals("every step gets picked eventually", setOf(MissionType.SHAKE, MissionType.MATH, MissionType.STEPS), picked.map { it[0].config.type }.toSet())
    }

    @Test fun `instances are already scaled to their difficulty`() {
        val q = MissionQueue.build(plan(PlanMode.IN_ORDER, true, MissionStep(ShakeMission(40), 2, difficulty = 1, maxDifficulty = 5)), 0, Random(1))
        assertEquals(listOf(20, 80), q.map { (it.config as ShakeMission).shakes })
    }

    @Test fun `escalation adds to every difficulty, capped, and can be switched off`() {
        val s = MissionStep(ShakeMission(40), 1, difficulty = 4)
        assertEquals(6, MissionQueue.build(plan(PlanMode.IN_ORDER, true, s), 2, Random(1))[0].difficulty)
        assertEquals(MissionQueue.MAX_DIFFICULTY, MissionQueue.build(plan(PlanMode.IN_ORDER, true, s), 50, Random(1))[0].difficulty)
        assertEquals(4, MissionQueue.build(plan(PlanMode.IN_ORDER, false, s), 5, Random(1))[0].difficulty)
    }

    @Test fun `a step with zero repeats still runs once, never silently vanishes`() {
        assertEquals(1, MissionQueue.build(plan(PlanMode.IN_ORDER, true, MissionStep(MathMission(), repeats = 0)), 0, Random(1)).size)
    }

    @Test fun `same seed gives same queue`() {
        val p = plan(PlanMode.EASY_TO_HARD, true, shake, math, steps)
        assertEquals(MissionQueue.build(p, 1, Random(77)), MissionQueue.build(p, 1, Random(77)))
    }
}
