package app.reelbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SpreadTest {
    private fun v(id: Long, source: String) = Video(id, "clip$id.mp4", 1000, 0, source)

    @Test fun noSourceRunsThreeInARow() {
        val list = listOf(v(1, "TikTok"), v(2, "TikTok"), v(3, "TikTok"), v(4, "Camera"), v(5, "TikTok"))
        val out = spread(list)
        assertEquals(list.size, out.size)
        out.windowed(3).forEach { assertFalse(it[0].source == it[1].source && it[1].source == it[2].source) }
    }

    @Test fun unevenLibraryStillKeepsEveryVideo() {
        /* one camera clip cannot break up five TikTok clips without a run of three; nothing may be dropped */
        val list = listOf(v(1, "TikTok"), v(2, "TikTok"), v(3, "TikTok"), v(4, "TikTok"), v(5, "Camera"), v(6, "TikTok"))
        val out = spread(list)
        assertEquals(list.map { it.id }.toSet(), out.map { it.id }.toSet())
        assertEquals(list.size, out.size)
    }

    @Test fun keepsEveryVideoExactlyOnce() {
        val list = listOf(v(1, "TikTok"), v(2, "Camera"), v(3, "TikTok"), v(4, "WhatsApp"))
        val out = spread(list)
        assertEquals(list.map { it.id }.toSet(), out.map { it.id }.toSet())
        assertEquals(list.size, out.size)
    }

    @Test fun oneSourceKeepsItsOrder() {
        val list = listOf(v(1, "Camera"), v(2, "Camera"), v(3, "Camera"))
        assertEquals(listOf(1L, 2L, 3L), spread(list).map { it.id })
    }

    @Test fun emptyStaysEmpty() = assertEquals(emptyList<Video>(), spread(emptyList()))
}
