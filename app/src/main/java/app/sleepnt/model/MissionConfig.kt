package app.sleepnt.model

import app.sleepnt.domain.PhrasePool
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * What a mission *is* and how it's tuned. The numbers stored here describe the mission at
 * difficulty 3 ("normal"); [MissionConfig.atDifficulty] scales them up or down, so one chain can
 * mix easy and hard instances of very different missions.
 */
@Serializable
sealed interface MissionConfig {
    val type: MissionType
}

enum class MissionType(val title: String, val blurb: String) {
    MATH("Math", "Solve arithmetic problems"),
    TYPING("Typing", "Type a phrase exactly"),
    SHAKE("Shake", "Shake the phone"),
    STEPS("Steps", "Walk a number of steps"),
    LIGHT("Light", "Get to a bright place"),
    CODE("QR / barcode", "Scan a code you stuck somewhere"),
    VOICE("Voice", "Say a phrase out loud"),
    PHOTO("Photo match", "Point the camera at a spot you photographed"),
    MEMORY("Pattern memory", "Repeat a growing pattern"),
    GAME("Quick game", "A fast arcade game or puzzle"),
}

@Serializable @SerialName("math")
data class MathMission(val count: Int = 2) : MissionConfig {
    override val type get() = MissionType.MATH
}

@Serializable @SerialName("typing")
data class TypingMission(
    /** Empty = use the built-in sentences for the step's difficulty. */
    val phrases: List<String> = emptyList(),
    val count: Int = 1,
) : MissionConfig {
    override val type get() = MissionType.TYPING
}

@Serializable @SerialName("shake")
data class ShakeMission(val shakes: Int = 30, val sensitivity: Int = 3) : MissionConfig {
    override val type get() = MissionType.SHAKE
}

@Serializable @SerialName("steps")
data class StepsMission(val steps: Int = 30) : MissionConfig {
    override val type get() = MissionType.STEPS
}

@Serializable @SerialName("light")
data class LightMission(val minLux: Int = 150, val holdSeconds: Int = 5) : MissionConfig {
    override val type get() = MissionType.LIGHT
}

@Serializable
data class RegisteredCode(val payload: String, val label: String)

@Serializable @SerialName("code")
data class CodeMission(val codes: List<RegisteredCode> = emptyList()) : MissionConfig {
    override val type get() = MissionType.CODE
}

@Serializable @SerialName("voice")
data class VoiceMission(
    /** Empty = use the built-in sentences for the step's difficulty. */
    val phrases: List<String> = emptyList(),
    val minSimilarityPercent: Int = 80,
    val repeats: Int = 1,
    /** BCP-47 tag, e.g. "en-US". Null = device default. */
    val language: String? = null,
) : MissionConfig {
    override val type get() = MissionType.VOICE
}

/** Reference photo lives in app storage under [referenceFile]; matched live against the camera. */
@Serializable @SerialName("photo")
data class PhotoMission(
    val label: String = "",
    val referenceFile: String = "",
    val minSimilarityPercent: Int = 70,
) : MissionConfig {
    override val type get() = MissionType.PHOTO
}

@Serializable @SerialName("memory")
data class MemoryMission(val rounds: Int = 3, val startLength: Int = 3) : MissionConfig {
    override val type get() = MissionType.MEMORY
}

/**
 * A quick game. [goal] counts whatever [GameId.goalLabel] says; [speed] 1..8 is how fast/hard the
 * game itself plays; [variant] picks a sub-mode (for Survivors: the stage).
 */
@Serializable @SerialName("game")
data class GameMission(
    val game: GameId = GameId.WHACK,
    val goal: Int = game.goalDefault,
    val speed: Int = 3,
    val variant: Int = 0,
) : MissionConfig {
    override val type get() = MissionType.GAME
}

/** Display name including the specific game. */
val MissionConfig.displayName: String get() = if (this is GameMission) game.title else type.title

/** Default config for a freshly-added mission of [type]. */
fun defaultMission(type: MissionType): MissionConfig = when (type) {
    MissionType.MATH -> MathMission()
    MissionType.TYPING -> TypingMission()
    MissionType.SHAKE -> ShakeMission()
    MissionType.STEPS -> StepsMission()
    MissionType.LIGHT -> LightMission()
    MissionType.CODE -> CodeMission()
    MissionType.VOICE -> VoiceMission()
    MissionType.PHOTO -> PhotoMission()
    MissionType.MEMORY -> MemoryMission()
    MissionType.GAME -> GameMission()
}

/** One entry in a chain: [repeats] runs of [mission], ramping from [difficulty] up to [maxDifficulty]. */
@Serializable
data class MissionStep(
    val mission: MissionConfig,
    val repeats: Int = 1,
    /** 1 (gentle) .. 5 (brutal); 3 = exactly as configured. */
    val difficulty: Int = 3,
    /** If greater than [difficulty], repeats ramp linearly from [difficulty] to this. 0 = no ramp. */
    val maxDifficulty: Int = 0,
) {
    /** Difficulty of the [index]-th of [repeats] runs. */
    fun difficultyAt(index: Int): Int {
        val top = if (maxDifficulty > difficulty) maxDifficulty else difficulty
        if (repeats <= 1 || top == difficulty) return difficulty
        return (difficulty + (top - difficulty) * index.toDouble() / (repeats - 1)).roundToInt()
    }
}

private val loadFactor = doubleArrayOf(0.5, 0.75, 1.0, 1.5, 2.0, 2.5, 3.0, 3.5)
private fun load(d: Int): Double = loadFactor[(d - 1).coerceIn(0, loadFactor.lastIndex)]
private fun Int.scaled(d: Int, min: Int = 1): Int = (this * load(d)).roundToInt().coerceAtLeast(min)

/**
 * This mission tuned for difficulty [d] (1..8; 3 = as configured; above 5 only happens through
 * escalation after snoozes). Missions that are inherently pass/fail (scan *the* code) don't scale.
 */
fun MissionConfig.atDifficulty(d: Int, random: Random = Random.Default): MissionConfig {
    val lvl = d.coerceIn(1, 8)
    return when (this) {
        is MathMission -> copy(count = count + (lvl - 5).coerceAtLeast(0))
        is TypingMission -> copy(phrases = listOf(phraseFor(phrases, lvl, random)), count = count + (lvl - 5).coerceAtLeast(0))
        is ShakeMission -> copy(shakes = shakes.scaled(lvl, 5))
        is StepsMission -> copy(steps = steps.scaled(lvl, 5))
        is LightMission -> copy(holdSeconds = holdSeconds.scaled(lvl, 2))
        is VoiceMission -> copy(
            phrases = listOf(phraseFor(phrases, lvl, random)),
            minSimilarityPercent = (minSimilarityPercent + 3 * (lvl - 3)).coerceIn(50, 98),
            repeats = repeats + (lvl - 5).coerceAtLeast(0),
        )
        is PhotoMission -> copy(minSimilarityPercent = (minSimilarityPercent + 3 * (lvl - 3)).coerceIn(50, 95))
        is MemoryMission -> copy(startLength = (startLength + lvl - 3).coerceIn(2, 9), rounds = rounds + (lvl - 5).coerceAtLeast(0))
        is GameMission -> copy(
            speed = (speed + lvl - 3).coerceIn(1, 8),
            goal = (goal * (0.6 + 0.2 * (lvl - 1)).coerceAtMost(2.2)).roundToInt().coerceIn(1, (game.goalRange.last * 2)),
        )
        is CodeMission -> this
    }
}

/** The sentence for this level: the alarm's own phrases if it has any, otherwise the built-in pool. */
internal fun phraseFor(phrases: List<String>, level: Int, random: Random): String =
    if (phrases.isEmpty()) PhrasePool.pick(level, random) else pickByLength(phrases, level, random)

/** Short phrases for easy, long ones for hard; random among the phrases in the same band. */
internal fun pickByLength(phrases: List<String>, level: Int, random: Random): String {
    if (phrases.isEmpty()) return ""
    val sorted = phrases.sortedBy { it.length }
    val center = ((level - 1) / 7.0 * (sorted.size - 1))
    val lo = kotlin.math.floor(center).toInt()
    val hi = kotlin.math.ceil(center).toInt()
    return sorted[if (lo == hi) lo else if (random.nextBoolean()) lo else hi]
}
