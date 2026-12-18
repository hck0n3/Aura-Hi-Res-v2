package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1676 — «Después de X sueles poner Y»: the pairs the user makes, learned from his own choices only, bounded and aged. */
class SongChainMemoryTest {
    private val t0 = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun step(heardMs: Long = 60_000L, ended: Boolean = false, chosen: Boolean = true, allowed: Boolean = true) =
        SongChainMemory.Step(heardMs, ended, chosen, allowed)

    @Test
    fun `only a song the user chose and heard counts`() {
        assertTrue(SongChainMemory.counts(step()))
        assertTrue("heard to its end", SongChainMemory.counts(step(heardMs = 5_000L, ended = true)))
        assertTrue(SongChainMemory.counts(step(heardMs = 30_000L)))
        assertFalse("an early skip", SongChainMemory.counts(step(heardMs = 29_999L)))
        assertFalse("the infinite queue or the gate added it", SongChainMemory.counts(step(chosen = false)))
        assertFalse("history paused, casting, a guest, the app's own move", SongChainMemory.counts(step(allowed = false)))
        assertTrue("a smart-queue song heard still becomes the X of the next pair", SongChainMemory.heard(step(chosen = false)))
    }

    @Test
    fun `two times make a pair, one does not`() {
        val once = SongChainMemory.withNext(emptyList(), "y1", null, t0)
        assertEquals(SongChainMemory.Learned.EMPTY, SongChainMemory.learnedFrom(once, emptyList(), t0))
        val twice = SongChainMemory.withNext(once, "y1", null, t0 + day)
        assertEquals(setOf("y1"), SongChainMemory.learnedFrom(twice, emptyList(), t0 + day).songs)
    }

    @Test
    fun `an old pair counts half and stops being used until it is made again`() {
        var list = SongChainMemory.withNext(emptyList(), "y", null, t0)
        list = SongChainMemory.withNext(list, "y", null, t0)
        list = SongChainMemory.withNext(list, "y", null, t0)
        val n = list.single()
        assertEquals(3, SongChainMemory.effective(n, t0 + 89 * day))
        assertEquals(1, SongChainMemory.effective(n, t0 + SongChainMemory.HALF_LIFE_MS))
        assertTrue(SongChainMemory.learnedFrom(list, emptyList(), t0 + SongChainMemory.HALF_LIFE_MS).songs.isEmpty())
        val again = SongChainMemory.withNext(list, "y", null, t0 + SongChainMemory.HALF_LIFE_MS)
        assertEquals(2, again.single().count)
        assertEquals(0, SongChainMemory.effective(n, t0 + 1000 * 365 * day))
    }

    @Test
    fun `each X keeps its five strongest Y`() {
        var list = emptyList<SongChainMemory.Next>()
        for (i in 1..5) repeat(2) { list = SongChainMemory.withNext(list, "y$i", null, t0) }
        list = SongChainMemory.withNext(list, "new", null, t0 + day)
        assertEquals(SongChainMemory.TOP_Y, list.size)
        assertFalse("a single new pair does not push out five learned ones", list.any { it.key == "new" })
        list = SongChainMemory.withNext(list, "y1", null, t0 + day)
        assertEquals(3, list.first { it.key == "y1" }.count)
    }

    @Test
    fun `the learned artists keep their channel id for the lane fill, strongest first`() {
        var artists = emptyList<SongChainMemory.Next>()
        repeat(2) { artists = SongChainMemory.withNext(artists, "b", "UCb", t0) }
        repeat(3) { artists = SongChainMemory.withNext(artists, "c", null, t0) }
        repeat(4) { artists = SongChainMemory.withNext(artists, "d", "UCd", t0) }
        val learned = SongChainMemory.learnedFrom(emptyList(), artists, t0)
        assertEquals(setOf("b", "c", "d"), learned.artists)
        assertEquals(listOf("d" to "UCd", "b" to "UCb"), learned.artistIds)
    }

    @Test
    fun `a learned song or artist moves a candidate a few ranks earlier, nothing else does`() {
        val learned = SongChainMemory.Learned(setOf("song"), setOf("marc anthony"), emptyList())
        assertEquals(SongChainMemory.SONG_RANKS, SongChainMemory.ranks(learned, "song", listOf("Other")), 0.0)
        assertEquals(SongChainMemory.ARTIST_RANKS, SongChainMemory.ranks(learned, "x", listOf(" Marc Anthony ")), 0.0)
        assertEquals(
            SongChainMemory.SONG_RANKS + SongChainMemory.ARTIST_RANKS,
            SongChainMemory.ranks(learned, "song", listOf("Marc Anthony")), 0.0,
        )
        assertEquals(0.0, SongChainMemory.ranks(learned, "x", listOf("Other")), 0.0)
        assertEquals(0.0, SongChainMemory.ranks(SongChainMemory.Learned.EMPTY, "song", listOf("Marc Anthony")), 0.0)
        assertTrue("never more than the pull's cap", SongChainMemory.SONG_RANKS + SongChainMemory.ARTIST_RANKS <= 10.0)
    }

    @Test
    fun `at most five hundred X, the least recently seen leave first`() {
        val seen = (1..SongChainMemory.MAX_X + 2).associate { "s:$it" to t0 + it }
        assertEquals(setOf("s:1", "s:2"), SongChainMemory.evicted(seen, SongChainMemory.MAX_X))
        assertTrue(SongChainMemory.evicted(seen.entries.take(10).associate { it.key to it.value }, SongChainMemory.MAX_X).isEmpty())
    }

    @Test
    fun `the stored text reads back, and a separator inside a name cannot break it`() {
        val list = listOf(
            SongChainMemory.Next("a\u001Eb\u001Fc", "UC1", 2, t0),
            SongChainMemory.Next("plain, with | marks", null, 7, t0 + 1),
        )
        val back = SongChainMemory.decode(SongChainMemory.encode(list))
        assertEquals(listOf("abc", "plain, with | marks"), back.map { it.key })
        assertEquals(listOf("UC1", null), back.map { it.id })
        assertEquals(listOf(2, 7), back.map { it.count })
        assertTrue(SongChainMemory.decode(null).isEmpty())
        assertTrue(SongChainMemory.decode("garbage").isEmpty())
    }
}
