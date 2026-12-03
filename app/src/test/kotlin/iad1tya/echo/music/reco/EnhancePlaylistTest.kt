package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.EnhancePlaylist.Segment
import org.junit.Assert.assertEquals
import org.junit.Test

/** «Mejorar lista»: one suggestion after every 5 songs, in a view that saves nothing. */
class EnhancePlaylistTest {
    @Test
    fun `one suggestion after each full block of five`() {
        assertEquals(
            listOf(Segment(0, 5, 0), Segment(5, 10, 1), Segment(10, 12, null)),
            EnhancePlaylist.segments(rowCount = 12, suggestionCount = 20),
        )
        assertEquals(listOf(Segment(0, 5, 0), Segment(5, 10, 1)), EnhancePlaylist.segments(10, 20))
    }

    @Test
    fun `runs out of suggestions gracefully`() {
        assertEquals(
            listOf(Segment(0, 5, 0), Segment(5, 10, null), Segment(10, 15, null)),
            EnhancePlaylist.segments(15, 1),
        )
    }

    @Test
    fun `a list shorter than a block still gets one, at its end`() {
        assertEquals(listOf(Segment(0, 3, 0)), EnhancePlaylist.segments(3, 4))
    }

    @Test
    fun `without suggestions it is the plain list`() {
        assertEquals(listOf(Segment(0, 12, null)), EnhancePlaylist.segments(12, 0))
        assertEquals(listOf(Segment(0, 0, null)), EnhancePlaylist.segments(0, 5))
    }

    @Test
    fun `every song appears once, in order`() {
        for (n in 0..23) for (m in 0..6) {
            val segs = EnhancePlaylist.segments(n, m)
            assertEquals((0 until n).toList(), segs.flatMap { (it.start until it.end).toList() })
            val used = segs.mapNotNull { it.suggestion }
            assertEquals(used.indices.toList(), used)
        }
    }

    @Test
    fun `hidden, added and already-listed suggestions are not shown, nor repeats`() {
        val visible = EnhancePlaylist.visible(listOf("a", "b", "c", "b", "d"), { it }, gone = setOf("a"), inPlaylist = setOf("d"))
        assertEquals(listOf("b", "c"), visible)
    }
}
