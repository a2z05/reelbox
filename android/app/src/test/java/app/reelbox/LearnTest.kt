package app.reelbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnTest {
    @Test fun decodeReadsCountsAndCleansTags() {
        assertEquals(mapOf("cat" to 2, "night-sky" to 1), Learn.decode("cat:2|Night Sky:1"))
    }

    @Test fun decodeIgnoresGarbage() {
        assertEquals(mapOf("cat" to 1), Learn.decode("cat:1|:3|dog:x|nonsense|:5"))
    }

    @Test fun encodeAndDecodeRoundTrip() {
        val m = mapOf("cat" to 3, "dog" to 1)
        assertEquals(m, Learn.decode(Learn.encode(m)))
    }

    @Test fun bumpAddsOneAndRemovesAtZero() {
        val once = Learn.bump("", "Cat")
        assertEquals("cat:1", once)
        val twice = Learn.bump(once, "cat")
        assertEquals("cat:2", twice)
        assertEquals("", Learn.bump(twice, "cat", by = -2))
    }

    @Test fun bumpIgnoresBlankTags() {
        assertEquals("cat:1", Learn.bump("cat:1", "   "))
    }

    @Test fun inheritedTagsBeatWeakZeroShotLabels() {
        val out = Learn.pick(listOf("dog" to 0.3f), listOf("cat"), emptyMap(), emptyMap(), emptySet(), emptySet(), emptySet(), limit = 2)
        assertEquals(listOf("cat", "dog"), out)
    }

    @Test fun neverDeniedAndExistingAreFiltered() {
        val zero = listOf("cat" to 0.5f, "dog" to 0.4f, "bird" to 0.3f, "fish" to 0.2f)
        val out = Learn.pick(zero, emptyList(), emptyMap(), emptyMap(), setOf("cat"), setOf("dog"), setOf("bird"), limit = 5)
        assertEquals(listOf("fish"), out)
    }

    @Test fun rejectedThreeTimesIsRetired() {
        val zero = listOf("cat" to 0.9f, "dog" to 0.2f)
        val once = Learn.pick(zero, emptyList(), emptyMap(), mapOf("cat" to 2), emptySet(), emptySet(), emptySet())
        assertTrue("still eligible under the limit", "cat" in once)
        val retired = Learn.pick(zero, emptyList(), emptyMap(), mapOf("cat" to Learn.WRONG_LIMIT), emptySet(), emptySet(), emptySet())
        assertEquals(listOf("dog"), retired)
    }

    @Test fun acceptedLabelsGetABoostAndCanOvertake() {
        val zero = listOf("cat" to 0.30f, "dog" to 0.34f)
        val plain = Learn.pick(zero, emptyList(), emptyMap(), emptyMap(), emptySet(), emptySet(), emptySet(), limit = 2)
        assertEquals(listOf("dog", "cat"), plain)
        val learned = Learn.pick(zero, emptyList(), mapOf("cat" to 1), emptyMap(), emptySet(), emptySet(), emptySet(), limit = 2)
        assertEquals(listOf("cat", "dog"), learned)
    }

    @Test fun limitCapsTheResult() {
        val zero = listOf("a" to 0.9f, "b" to 0.8f, "c" to 0.7f, "d" to 0.6f)
        assertEquals(3, Learn.pick(zero, emptyList(), emptyMap(), emptyMap(), emptySet(), emptySet(), emptySet()).size)
    }
}
