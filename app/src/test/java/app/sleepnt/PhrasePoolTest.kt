package app.sleepnt

import app.sleepnt.domain.PhrasePool
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class PhrasePoolTest {
    @Test fun `every band has several sentences and none repeat across bands`() {
        val bands = listOf(1, 3, 5).map { PhrasePool.forLevel(it) }
        for (band in bands) assertTrue(band.size >= 5)
        assertEquals("bands are distinct", bands.flatten().size, bands.flatten().toSet().size)
    }

    @Test fun `levels map to gentle, normal and hard bands`() {
        assertSame(PhrasePool.forLevel(1), PhrasePool.forLevel(2))
        assertSame(PhrasePool.forLevel(3), PhrasePool.forLevel(4))
        assertSame(PhrasePool.forLevel(5), PhrasePool.forLevel(8))
        assertNotSame(PhrasePool.forLevel(2), PhrasePool.forLevel(3))
    }

    @Test fun `pick stays inside the band and avoids recent sentences when it can`() {
        val r = Random(9)
        repeat(100) { assertTrue(PhrasePool.pick(4, r) in PhrasePool.forLevel(4)) }
        val band = PhrasePool.forLevel(1)
        val avoid = band.drop(1).toSet()
        repeat(20) { assertEquals(band.first(), PhrasePool.pick(1, r, avoid)) }
        // when everything is avoided it still returns something from the band
        assertTrue(PhrasePool.pick(1, r, band.toSet()) in band)
    }

    @Test fun `sentences are plain, lowercase-safe and typeable`() {
        for (level in listOf(1, 3, 6)) for (s in PhrasePool.forLevel(level)) {
            assertTrue(s.isNotBlank()); assertTrue("ascii: $s", s.all { it.code < 128 })
        }
    }
}
