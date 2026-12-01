package app.sleepnt.domain

import app.sleepnt.model.MissionConfig
import app.sleepnt.model.MissionPlan
import app.sleepnt.model.MissionStep
import app.sleepnt.model.PlanMode
import app.sleepnt.model.atDifficulty
import kotlin.random.Random

/** One concrete mission to run: already tuned, plus the difficulty it was tuned for. */
data class MissionInstance(val config: MissionConfig, val difficulty: Int)

object MissionQueue {
    /**
     * Turns a chain into the ordered list of missions for one ring.
     *
     * Each step expands into `repeats` instances whose difficulties ramp from the step's start to its
     * max. [escalation] (snoozes + missed wake checks) is then added to every instance if the plan
     * escalates. Ordering is by [PlanMode]; in EASY_TO_HARD, instances of equal difficulty come in a
     * random order, so "three easy things" aren't always the same three in the same order.
     */
    fun build(plan: MissionPlan, escalation: Int, random: Random): List<MissionInstance> {
        val steps = when (plan.mode) {
            PlanMode.RANDOM_ONE -> plan.steps.takeIf { it.isNotEmpty() }?.let { listOf(it[random.nextInt(it.size)]) }.orEmpty()
            else -> plan.steps
        }
        val bump = if (plan.escalate) escalation else 0
        val expanded = steps.flatMap { step -> expand(step, bump) }

        val ordered = when (plan.mode) {
            PlanMode.IN_ORDER, PlanMode.RANDOM_ONE -> expanded
            PlanMode.SHUFFLE -> expanded.shuffled(random)
            // shuffle first, then a *stable* sort by difficulty: random within a level, easy before hard
            PlanMode.EASY_TO_HARD -> expanded.shuffled(random).sortedBy { it.second }
        }
        return ordered.map { (config, d) -> MissionInstance(config.atDifficulty(d, random), d) }
    }

    private fun expand(step: MissionStep, bump: Int): List<Pair<MissionConfig, Int>> =
        List(step.repeats.coerceAtLeast(1)) { i -> step.mission to (step.difficultyAt(i) + bump).coerceIn(1, MAX_DIFFICULTY) }

    const val MAX_DIFFICULTY = 8
}
