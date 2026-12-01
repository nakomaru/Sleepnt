package app.sleepnt.domain

import kotlin.random.Random

/**
 * Built-in sentences for the typing and voice missions, used when an alarm has no phrases of its own.
 * Harder levels get longer sentences, because a longer sentence is harder to read or say while half asleep.
 */
object PhrasePool {
    private val gentle = listOf(
        "I am awake now",
        "Good morning to me",
        "Time to get out of bed",
        "Today is going to be great",
        "The sun is up",
        "Rise and shine",
    )
    private val normal = listOf(
        "I will not go back to sleep today",
        "A glass of water and a stretch to start",
        "Every morning I choose to get up on time",
        "The early bird gets the worm",
        "I feel rested and ready for the day",
        "My bed will still be here tonight",
    )
    private val hard = listOf(
        "Getting up right now is the hardest part and then the rest of the day gets easy",
        "I promised myself yesterday that I would get up when the alarm rang",
        "Discipline is choosing between what you want now and what you want most",
        "A journey of a thousand miles begins with a single step out of bed",
        "The quick brown fox jumps over the lazy dog while I put my feet on the floor",
        "Nothing great was ever achieved by hitting the snooze button again and again",
    )

    /** Maps a mission level (1..8, 3 = normal) to a band: 1–2 gentle, 3–4 normal, 5+ hard. */
    fun forLevel(level: Int): List<String> = when {
        level <= 2 -> gentle
        level <= 4 -> normal
        else -> hard
    }

    /** A sentence for [level], avoiding [avoid] when the band allows it. */
    fun pick(level: Int, random: Random = Random.Default, avoid: Set<String> = emptySet()): String {
        val band = forLevel(level)
        val fresh = band.filter { it !in avoid }
        return (fresh.ifEmpty { band }).random(random)
    }
}
