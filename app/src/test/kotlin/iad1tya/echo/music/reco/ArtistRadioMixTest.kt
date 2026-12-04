package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner-approved «Radio de artista mejorada»: the mixing rules of [ArtistRadioMix]. */
class ArtistRadioMixTest {
    private data class Song(val id: String, val title: String, val artist: String, val video: Boolean = false, val album: String? = null)

    private fun mix(seed: String = "Seed") = ArtistRadioMix<Song>(
        idOf = { it.id },
        songKeyOf = { ArtistRadioMix.sameSongKey(it.title, it.artist) },
        artistOf = { ArtistRadioMix.artistKey(it.artist) },
        isSeed = { ArtistRadioMix.artistKey(it.artist) == ArtistRadioMix.artistKey(seed) },
        isAlt = { ArtistRadioMix.isAltVersion(it.title, it.album) },
        isVideo = { it.video },
    )

    private fun songs(artist: String, count: Int) = (1..count).map { Song("$artist$it", "$artist song $it", artist) }

    private fun assertNoSameArtistInARow(batch: List<Song>) {
        batch.zipWithNext().forEach { (a, b) -> assertNotEquals("${a.id} then ${b.id}", a.artist, b.artist) }
    }

    @Test
    fun `one song of the artist, then two of similar artists`() {
        val m = mix()
        m.addOwn(songs("Seed", 10))
        m.add(songs("A", 5) + songs("B", 5) + songs("C", 5))
        val batch = m.nextBatch(last = false)
        batch.forEachIndexed { i, s -> assertEquals("slot $i", i % 3 == 0, s.artist == "Seed") }
        assertEquals("Seed1", batch.first().id)
        assertEquals(8, batch.count { it.artist == "Seed" })
        assertEquals(15, batch.count { it.artist != "Seed" })
        assertNoSameArtistInARow(batch)
    }

    @Test
    fun `similar artists take turns in the order they arrived`() {
        val m = mix()
        m.addOwn(songs("Seed", 10))
        m.add(songs("A", 3) + songs("B", 3) + songs("C", 3))
        val similar = m.nextBatch(last = false).filter { it.artist != "Seed" }.map { it.artist }
        assertEquals(listOf("A", "B", "C", "A", "B", "C", "A", "B", "C"), similar)
    }

    @Test
    fun `a similar artist that arrives later gets its turn before the ones already heard`() {
        val m = mix()
        m.addOwn(songs("Seed", 20))
        m.add(songs("A", 5) + songs("B", 5))
        m.nextBatch(last = false)
        m.add(songs("A", 10).drop(5) + songs("B", 10).drop(5) + songs("D", 2))
        val next = m.nextBatch(last = false)
        assertEquals("D", next.first { it.artist != "Seed" }.artist)
    }

    @Test
    fun `nothing plays twice, not even in another version or upload`() {
        val m = mix()
        m.addOwn(listOf(Song("s1", "Hit", "Seed"), Song("s1", "Hit", "Seed"), Song("s2", "Other", "Seed")))
        m.add(
            listOf(
                Song("s1v", "Hit (Official Video)", "Seed", video = true),
                Song("s1live", "Hit (En Vivo)", "Seed"),
                Song("a1", "Tune", "A"), Song("a1", "Tune", "A"), Song("b1", "Song B", "B"),
                Song("c1", "Song C", "C"), Song("d1", "Song D", "D"),
            ),
        )
        val all = m.nextBatch(last = false) + m.nextBatch(last = true)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(1, all.count { it.title.startsWith("Hit") })
        assertEquals("s1", all.first().id)
        m.add(listOf(Song("a1", "Tune", "A"), Song("a1b", "Tune - Remastered 2011", "A")))
        assertTrue(m.nextBatch(last = true).isEmpty())
    }

    @Test
    fun `studio versions go first unless the artist is known for live records`() {
        val studio = mix()
        studio.addOwn(listOf(Song("l1", "Uno (En Vivo)", "Seed"), Song("s1", "Dos", "Seed"), Song("s2", "Tres", "Seed")))
        studio.add(songs("A", 5))
        assertEquals("s1", studio.nextBatch(last = false).first().id)

        val live = mix()
        live.addOwn(
            listOf(Song("l1", "Uno (En Vivo)", "Seed"), Song("l2", "Dos - Live", "Seed"), Song("s1", "Tres", "Seed")),
        )
        live.add(songs("A", 5))
        assertEquals("l1", live.nextBatch(last = false).first().id)

        val similar = mix()
        similar.addOwn(songs("Seed", 5))
        similar.add(listOf(Song("a1", "Remix Song (Remix)", "A"), Song("a2", "Karaoke Song (Karaoke)", "A"), Song("a3", "Plain", "A")))
        assertEquals("a3", similar.nextBatch(last = false).first { it.artist == "A" }.id)
    }

    @Test
    fun `an audio track goes before a video of the same artist`() {
        val m = mix()
        m.addOwn(songs("Seed", 5))
        m.add(listOf(Song("a1", "First", "A", video = true), Song("a2", "Second", "A")))
        assertEquals("a2", m.nextBatch(last = false).first { it.artist == "A" }.id)
    }

    @Test
    fun `without similar songs the batch waits, so the proportion holds`() {
        val m = mix()
        m.addOwn(songs("Seed", 10))
        m.add(songs("A", 1))
        assertEquals(listOf("Seed1", "A1"), m.nextBatch(last = false).map { it.id })
        assertEquals(9, m.pending())
        m.add(songs("B", 2))
        val next = m.nextBatch(last = false)
        assertEquals(listOf("B1", "Seed2", "B2"), next.map { it.id })
    }

    @Test
    fun `when the artist has nothing left his slot goes to a similar artist, never the same twice in a row`() {
        val m = mix()
        m.add(songs("A", 3) + songs("B", 3))
        val batch = m.nextBatch(last = false)
        assertEquals(6, batch.size)
        assertNoSameArtistInARow(batch)
    }

    @Test
    fun `an artist with no similar artists coming still gets a radio of his own songs`() {
        val waiting = mix()
        waiting.addOwn(songs("Seed", 10))
        assertEquals("similar artists still coming: his songs wait", listOf("Seed1"), waiting.nextBatch(last = false).map { it.id })

        val alone = mix()
        alone.addOwn(songs("Seed", 10))
        assertEquals((1..10).map { "Seed$it" }, alone.nextBatch(last = false, similarComing = false).map { it.id })
        assertEquals(0, alone.pending())
    }

    @Test
    fun `with no similar artists coming the ones already pending still come between his songs`() {
        val m = mix()
        m.addOwn(songs("Seed", 6))
        m.add(songs("A", 2))
        val batch = m.nextBatch(last = false, similarComing = false).map { it.id }
        assertEquals(listOf("Seed1", "A1", "Seed2", "A2", "Seed3", "Seed4", "Seed5", "Seed6"), batch)
    }

    @Test
    fun `the rest of a page follows a short first batch, in its order, nothing twice`() {
        val m = mix()
        m.addOwn(songs("Seed", 5))
        val page = listOf(Song("y1", "Y one", "Y"), Song("s9", "Deep cut", "Seed"), Song("z1", "Z one", "Z"))
        m.add(page)
        val first = m.nextBatch(last = false)
        assertEquals(listOf("Seed1", "y1", "z1", "Seed2"), first.map { it.id })
        val rest = m.takeRest(page)
        assertEquals(listOf("s9"), rest.map { it.id })
        assertEquals(3, m.pending())
        assertTrue(m.takeRest(page).isEmpty())
    }

    @Test
    fun `dropped songs leave both pools and the pattern still holds`() {
        val m = mix()
        m.addOwn(songs("Seed", 6))
        m.add(songs("A", 3) + songs("B", 3))
        m.dropWhere { it.id in setOf("Seed1", "Seed2", "A1", "B2") }
        assertEquals(8, m.pending())
        val batch = m.nextBatch(last = false)
        assertEquals("Seed3", batch.first().id)
        assertFalse(batch.any { it.id in setOf("Seed1", "Seed2", "A1", "B2") })
        batch.forEachIndexed { i, s -> assertEquals("slot $i", i % 3 == 0, s.artist == "Seed") }
    }

    @Test
    fun `at the end of the source everything placeable goes out and the rest is dropped`() {
        val m = mix()
        m.addOwn(songs("Seed", 6))
        m.add(songs("A", 2))
        assertEquals(listOf("Seed1", "A1", "Seed2", "A2", "Seed3"), m.nextBatch(last = true).map { it.id })
        assertEquals(0, m.pending())
    }

    @Test
    fun `batches are capped and the pattern carries over`() {
        val m = mix()
        m.addOwn(songs("Seed", 30))
        m.add(('A'..'L').flatMap { songs(it.toString(), 5) })
        val first = m.nextBatch(last = false)
        val second = m.nextBatch(last = false)
        assertEquals(ArtistRadioMix.BATCH_MAX, first.size)
        (first + second).forEachIndexed { i, s -> assertEquals("slot $i", i % 3 == 0, s.artist == "Seed") }
        assertNoSameArtistInARow(first + second)
    }

    @Test
    fun `songs of the artist found in the radio join his own songs, and a similar artist keeps five pending`() {
        val m = mix()
        m.add(listOf(Song("x", "Collab", "Seed")) + songs("A", 8))
        assertEquals(1 + ArtistRadioMix.PER_ARTIST, m.pending())
        assertEquals(ArtistRadioMix.PER_ARTIST, m.pendingSimilar())
        assertEquals("x", m.nextBatch(last = false).first().id)
    }

    @Test
    fun `same song keys and versions`() {
        assertEquals(ArtistRadioMix.sameSongKey("Hit", "Seed"), ArtistRadioMix.sameSongKey("Hit (En Vivo)", "Seed"))
        assertEquals(ArtistRadioMix.sameSongKey("Hit", "Seed"), ArtistRadioMix.sameSongKey("Hit - Live", "Seed - Topic"))
        assertEquals(ArtistRadioMix.sameSongKey("Hit", "Seed"), ArtistRadioMix.sameSongKey("Hit (Remix)", "Seed"))
        assertNotEquals(ArtistRadioMix.sameSongKey("Hit", "Seed"), ArtistRadioMix.sameSongKey("Hit", "Other"))
        assertTrue(ArtistRadioMix.isAltVersion("Hit (En Vivo)", null))
        assertTrue(ArtistRadioMix.isAltVersion("Hit", "Gira 2020 (En Vivo)"))
        assertTrue(ArtistRadioMix.isAltVersion("Hit (Acústico)", null))
        assertTrue(ArtistRadioMix.isAltVersion("Hit (Remix)", null))
        assertTrue(ArtistRadioMix.isAltVersion("Hit (Sped Up)", null))
        assertFalse(ArtistRadioMix.isAltVersion("Hit (Official Video)", null))
        assertFalse(ArtistRadioMix.isAltVersion("Vivo por ella", null))
        assertFalse(ArtistRadioMix.isAltVersion("Deliver", null))
        assertEquals(ArtistRadioMix.artistKey("Seed"), ArtistRadioMix.artistKey("SeedVEVO"))
    }
}
