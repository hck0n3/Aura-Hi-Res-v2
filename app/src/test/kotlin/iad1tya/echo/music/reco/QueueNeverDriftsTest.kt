package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2134 (owner 2026-12-23): «estoy escuchando Marcos Witt y la cola va a cambiar a Pepe Aguilar… a saber en cuántos
 * géneros». What gives an artist a style, and which filter may use it, in any genre.
 */
class QueueNeverDriftsTest {
    private fun body(vararg tags: Pair<String, Int>) =
        """{"artists":[{"id":"a","name":"X","tags":[${tags.joinToString(",") { """{"count":${it.second},"name":"${it.first}"}""" }}]}]}"""

    @Test
    fun `a stray vote never gives an artist a style`() {
        assertEquals("?ranchera", ListenBrainzSimilar.styleToStore(body("christian" to 1, "ranchera" to 1), "X"))
        assertEquals("?ranchera", ListenBrainzSimilar.styleToStore(body("christian" to 6, "ranchera" to 2), "X"))
        assertEquals("?salsa", ListenBrainzSimilar.styleToStore(body("pop" to 6, "salsa" to 1), "X"))
    }

    @Test
    fun `a real style stays, Christian or not`() {
        assertEquals("salsa", ListenBrainzSimilar.styleToStore(body("christian" to 3, "salsa" to 2), "X"))
        assertEquals("rap", ListenBrainzSimilar.styleToStore(body("christian rap" to 1, "christian" to 4), "X"))
        assertEquals("merengue", ListenBrainzSimilar.styleToStore(body("merengue" to 1, "latin" to 2), "X"))
        assertEquals("salsa", ListenBrainzSimilar.styleToStore(body("pop" to 2, "latin pop" to 3, "salsa" to 3), "X"))
        assertEquals("", ListenBrainzSimilar.styleToStore(body("pop" to 5), "X"))
    }

    @Test
    fun `a weak style counts only when a title of the artist says it too`() {
        val stored = mapOf("a" to "?ranchera", "b" to "??salsa", "c" to "~rock")
        assertEquals(mapOf("c" to "rock"), ListenBrainzSimilar.trusted(stored, emptyMap()))
        assertEquals(
            mapOf("b" to "salsa", "c" to "rock"),
            ListenBrainzSimilar.trusted(stored, mapOf("a" to mapOf("pop" to 1), "b" to mapOf("salsa" to 1))),
        )
    }

    private fun learnDay(memory: ArtistStyleMemory.Memory, seen: MutableMap<String, List<String>>, songs: List<Triple<String, String?, String>>): ArtistStyleMemory.Memory {
        val told = songs.mapNotNull { (title, album, style) -> ArtistStyleMemory.evidenceOf(title, album, style)?.let { style to it } }
        val (fresh, after) = ArtistStyleMemory.unseen(told.map { "Artist" to it.first }, told.map { it.second }) { seen[it].orEmpty() }
        seen.putAll(after)
        return ArtistStyleMemory.merged(memory, fresh)
    }

    @Test
    fun `one odd title heard every day never becomes the artist's style, in any genre`() {
        for ((title, style) in listOf("El Mariachi" to "ranchera", "Rock Me" to "rock", "Salsa y Control" to "salsa", "Blues de Abril" to "blues")) {
            var memory: ArtistStyleMemory.Memory = emptyMap()
            val seen = HashMap<String, List<String>>()
            repeat(10) { memory = learnDay(memory, seen, listOf(Triple(title, null, style), Triple("$title (En Vivo)", null, style))) }
            assertNull(title, ArtistStyleMemory.styleOf(memory, "artist"))
        }
    }

    @Test
    fun `one themed album is one piece of evidence and two different titles are two`() {
        val seen = HashMap<String, List<String>>()
        var memory = learnDay(emptyMap(), seen, (1..10).map { Triple("Track $it", "Mariachi Navideño", "ranchera") })
        assertNull(ArtistStyleMemory.styleOf(memory, "artist"))
        memory = learnDay(memory, seen, listOf(Triple("Rancheras de Oro", null, "ranchera")))
        assertEquals("ranchera", ArtistStyleMemory.styleOf(memory, "artist"))
    }

    @Test
    fun `a version tag never teaches the artist`() {
        assertNull(ArtistStyleMemory.evidenceOf("Renuévame (Versión Mariachi)", null, "ranchera"))
        assertNull(ArtistStyleMemory.evidenceOf("Renuévame [Salsa Remix]", null, "salsa"))
        assertNotNull(ArtistStyleMemory.evidenceOf("Salsa para Cristo (En Vivo)", null, "salsa"))
    }

    @Test
    fun `the user's own correction always counts and the hashes survive the encoding`() {
        val (fresh, _) = ArtistStyleMemory.unseen(listOf("a" to "salsa", "a" to "salsa"), emptyList()) { emptyList() }
        assertEquals("salsa", ArtistStyleMemory.styleOf(ArtistStyleMemory.merged(emptyMap(), fresh), "a"))
        val value = ArtistStyleMemory.encodeSeen(mapOf("salsa" to 2, "rock" to 1), listOf("1f", "2e"))
        assertEquals(mapOf("salsa" to 2, "rock" to 1), ArtistStyleMemory.decode(value))
        assertEquals(listOf("1f", "2e"), ArtistStyleMemory.seenOf(value))
        assertTrue(ArtistStyleMemory.seenOf("salsa:3").isEmpty())
    }

    @Test
    fun `what was learned with the old count is kept but can be corrected, and a faith-only label learns again`() {
        val old = mapOf("salsero" to mapOf("salsa" to 40, "rock" to 2), "worshipper" to mapOf("ranchera" to 30))
        val now = ArtistStyleMemory.migrated(old) { it == "worshipper" }
        assertEquals("salsa", ArtistStyleMemory.styleOf(now, "salsero"))
        assertNull(ArtistStyleMemory.styleOf(now, "worshipper"))
        assertNull(ArtistStyleMemory.styleOf(ArtistStyleMemory.merged(now, listOf("salsero" to "rock")), "salsero"))
    }

    @Test
    fun `the Christian label never hides the style a list is known to have`() {
        val worship = setOf(GenreLane.STYLE_WORSHIP)
        for (style in listOf("salsa", "merengue", "cumbia", "rap", "reggaeton", "ranchera", "rock", "country")) {
            assertTrue(style, CollectionContinuation.labelHidesStyle(worship, null, setOf(style)))
        }
        // Nothing known, real worship, a list named for its style or another family: the row-346 rule stays.
        assertFalse(CollectionContinuation.labelHidesStyle(worship, null, null))
        assertFalse(CollectionContinuation.labelHidesStyle(worship, null, setOf("worship")))
        assertFalse(CollectionContinuation.labelHidesStyle(worship, GenreLane.STYLE_WORSHIP, setOf("salsa")))
        assertFalse(CollectionContinuation.labelHidesStyle(setOf(GenreLane.STYLE_TROPICAL), null, setOf("salsa")))
    }
}
