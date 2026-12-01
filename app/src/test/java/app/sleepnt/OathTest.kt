package app.sleepnt

import app.sleepnt.domain.Oath
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class OathTest {
    @Test fun `oaths are long enough and end like a sentence`() {
        for (seed in 1..200) {
            val o = Oath.generate(Random(seed), minWords = 14)
            assertTrue("seed $seed: '$o'", o.trim().split(Regex("\\s+")).size >= 14)
            assertTrue(o.endsWith("."))
        }
    }

    @Test fun `oaths vary a lot between draws`() {
        val distinct = (1..200).map { Oath.generate(Random(it)) }.toSet()
        assertTrue("only ${distinct.size} distinct oaths in 200", distinct.size > 150)
    }

    @Test fun `longer requested length gives longer oaths`() {
        val short = (1..30).map { Oath.generate(Random(it), 10).split(" ").size }.average()
        val long = (1..30).map { Oath.generate(Random(it), 22).split(" ").size }.average()
        assertTrue(long > short)
    }

    @Test fun `exact text is accepted, regardless of case and punctuation`() {
        val o = Oath.generate(Random(4))
        assertTrue(Oath.accepts(o, o))
        assertTrue(Oath.accepts(o.lowercase().replace(",", "").replace(".", ""), o))
        assertTrue(Oath.accepts("   " + o.uppercase() + "  ", o))
    }

    @Test fun `a couple of typos are forgiven`() {
        val o = "I solemnly swear on my favorite pillow that I am wide awake and sitting up straight, and that I will not hide from the morning."
        assertTrue(Oath.accepts("I solemly swear on my favorite pilow that I am wide awake and sitting up straight and that I will not hide from the morning", o))
        assertTrue(Oath.accepts("i solemnly swear on my favrite pillow that i am wide awake and sitting up straigth and that i will not hide from the morning", o))
    }

    @Test fun `dropping or replacing several words is not forgiven`() {
        val o = "I solemnly swear on my favorite pillow that I am wide awake and sitting up straight, and that I will not hide from the morning."
        assertFalse(Oath.accepts("I solemnly swear on my favorite pillow that I am wide awake", o))
        assertFalse(Oath.accepts("I solemnly swear on my favorite pillow that I am sound asleep and lying flat on the bed, and that I will not hide from the morning.", o))
        assertFalse(Oath.accepts("", o))
        assertFalse(Oath.accepts("zzz", o))
    }

    @Test fun `similarity threshold is respected`() {
        val o = Oath.generate(Random(8))
        val mangled = o.replaceFirst(Regex("[aeiou]"), "x")
        assertTrue(Oath.accepts(mangled, o, 90))
        assertFalse("100% means exact", Oath.accepts(mangled, o, 100))
    }

    @Test fun `word edit distance basics`() {
        assertEquals(0, Oath.wordEditDistance(listOf("a", "b"), listOf("a", "b")))
        assertEquals(1, Oath.wordEditDistance(listOf("a", "b"), listOf("a", "c")))
        assertEquals(2, Oath.wordEditDistance(emptyList(), listOf("x", "y")))
    }
}
