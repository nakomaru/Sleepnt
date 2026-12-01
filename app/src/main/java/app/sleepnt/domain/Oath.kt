package app.sleepnt.domain

import kotlin.math.ceil
import kotlin.random.Random

/**
 * The "oath": a long, silly, freshly-generated sentence you have to type (or dictate with your
 * keyboard's mic) to get past a guard or skip a wake check. It's deliberately a bit of a chore, and
 * different every time, so it can't be memorized or pasted from muscle memory.
 */
object Oath {
    private val vows = listOf("I solemnly swear", "I hereby declare", "I formally promise", "On my honor I vow", "I do sincerely pledge", "I faithfully affirm")
    private val witnesses = listOf(
        "my favorite pillow", "the ghost of every alarm clock", "a very serious penguin", "the last slice of pizza",
        "my grandmother's teapot", "three wise owls", "the moon and all its craters", "a retired lighthouse keeper",
        "my fuzziest socks", "the great sleeping giant",
    )
    private val states = listOf(
        "wide awake", "fully upright", "completely sober of mind", "alert and caffeinated in spirit", "bright eyed and bushy tailed",
        "ready to face the day", "unreasonably cheerful", "in total command of my limbs", "as lucid as a mountain lake",
    )
    private val secondStates = listOf(
        "standing on two feet", "breathing fresh air", "sitting up straight", "holding my own head up",
        "making eye contact with the ceiling", "not even a tiny bit drowsy",
    )
    private val sins = listOf(
        "crawl back under the blanket", "press snooze in my dreams", "negotiate with my mattress", "fall asleep in the next five minutes",
        "hide from the morning", "pretend the sun is optional", "lie down just to rest my eyes",
    )
    private val extras = listOf(
        "that the morning is my friend", "that breakfast awaits me", "that the day deserves my full attention",
        "to drink one glass of water", "to stretch my arms toward the ceiling", "to greet the first person I see",
        "that my bed is merely furniture", "to open a window and wave at the sky",
    )

    /** A sentence of at least [minWords] words (as many clauses are added as it takes). */
    fun generate(random: Random, minWords: Int = 14): String {
        val sb = StringBuilder()
        sb.append(vows.random(random)).append(" that I am ").append(states.random(random))
        val clauses = ArrayDeque<String>()
        clauses += ", and ${secondStates.random(random)}"
        clauses += ", and I swear this on ${witnesses.random(random)}"
        clauses += ", and that I will not ${sins.random(random)}"
        extras.shuffled(random).forEach { clauses += ", and I promise $it" }
        while (wordCount(sb.toString()) < minWords && clauses.isNotEmpty()) sb.append(clauses.removeFirst())
        return sb.append('.').toString()
    }

    private fun wordCount(s: String) = s.trim().split(Regex("\\s+")).size

    /**
     * Does [typed] count as [target]? Forgives typos, casing and punctuation, but not a different
     * oath: the characters must be at least [minSimilarityPercent] alike *and* at most ~15% of the
     * words may differ (so swapping or dropping several words fails even if the letters are close).
     */
    fun accepts(typed: String, target: String, minSimilarityPercent: Int = 90): Boolean {
        val a = TextSimilarity.normalize(typed)
        val b = TextSimilarity.normalize(target)
        if (a.isEmpty() || b.isEmpty()) return false
        if (TextSimilarity.similarity(a, b) < minSimilarityPercent / 100.0) return false
        val wa = a.split(' ')
        val wb = b.split(' ')
        return wordEditDistance(wa, wb) <= ceil(wb.size * 0.15).toInt()
    }

    internal fun wordEditDistance(a: List<String>, b: List<String>): Int {
        var prev = IntArray(b.size + 1) { it }
        var cur = IntArray(b.size + 1)
        for (i in 1..a.size) {
            cur[0] = i
            for (j in 1..b.size) {
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            val t = prev; prev = cur; cur = t
        }
        return prev[b.size]
    }
}
