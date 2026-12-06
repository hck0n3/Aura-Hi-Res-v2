package iad1tya.echo.music.utils.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-04 («Esto no me gusta que los géneros tengan esas portadas… Como Apple Music»): a YouTube Music genre / mood tile
 * shows Apple Music's own artwork for that genre, mood or decade, read from Apple's rooms (trimmed copy of a real answer, 2026-12-04).
 */
class GenreTileArtTest {

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/discovery/$name")) { "missing fixture $name" }.readText()

    @Test
    fun `an Apple room gives each page's name with its own artwork`() {
        val art = DiscoveryParsers.appleCuratorArt(fixture("apple_music/moods_room_mx.html"))
        assertEquals(27, art.size)
        val focus = art.first { it.first == "Focus" }.second
        assertTrue(focus.startsWith("https://is1-ssl.mzstatic.com/image/thumb/Features211/v4/0e/45/02/"))
        assertTrue(focus.endsWith("/256x256bb.jpg"))
        assertTrue("every template filled", art.none { it.second.contains("{") })
        assertTrue(DiscoveryParsers.appleCuratorArt("<html></html>").isEmpty())
    }

    @Test
    fun `names compare without case, accents, marks or signs`() {
        assertEquals("r b y soul", GenreTileArt.normalize("R&B y soul"))
        assertEquals("cristiana y gospel", GenreTileArt.normalize("Cristiana y góspel"))
        assertEquals("90s", GenreTileArt.normalize("’90s"))
        assertEquals("hip hop rap", GenreTileArt.normalize("Hip-Hop/Rap"))
        assertEquals("t pop", GenreTileArt.normalize("⁧T-Pop"))
    }

    /** The tiles of the owner's screenshot (Buscar ▸ Explorar, 2026-12-04) against Apple's English names of the «mx» rooms. */
    @Test
    fun `the screenshot's tiles find Apple's artwork, by table or by the same name`() {
        val apple = listOf(
            "R&B", "Soul/Funk", "Christian", "Gospel", "Musica Tropical", "Oldies", "’90s", "’70s", "Focus", "Sleep", "Fitness",
            "Motivation", "Party", "Gaming", "Christmas", "Commuting", "Jazz",
        ).associate { GenreTileArt.normalize(it) to "art:$it" }
        val expected = mapOf(
            "R&B y soul" to "art:R&B",
            "Cristiana y góspel" to "art:Christian",
            "Bachata" to "art:Musica Tropical",
            "Década de 1950" to "art:Oldies",
            "Los 90" to "art:’90s",
            "Los 70" to "art:’70s",
            "Concentración" to "art:Focus",
            "Dormir" to "art:Sleep",
            "Ejercicio" to "art:Fitness",
            "Energía" to "art:Motivation",
            "Fiesta" to "art:Party",
            "Gaming" to "art:Gaming",
            "Navidad" to "art:Christmas",
            "Para el camino" to "art:Commuting",
            "Jazz" to "art:Jazz",
        )
        expected.forEach { (label, art) -> assertEquals(label, art, GenreTileArt.appleMatch(label, apple)) }
        assertNull("Apple has no page for it: the tile's own playlist then", GenreTileArt.appleMatch("Hanukkah", apple))
        assertEquals("the second name when the storefront lacks the first", "art:Holiday",
            GenreTileArt.appleMatch("Navidad", mapOf(GenreTileArt.normalize("Holiday") to "art:Holiday")))
        assertNull(GenreTileArt.appleMatch("  ", apple))
    }

    /** Registry row ROWL4B (G1): the page of a YouTube mood or genre finds Apple's page of it, whose lists it shows, by the same names. */
    @Test
    fun `a mood or genre page finds Apple's own page by the rule of its image`() {
        val ids = LinkedHashMap<String, String>()
        listOf("apple_music/genre_room_mx.html", "apple_music/moods_room_mx.html").forEach { room ->
            DiscoveryParsers.appleGenres(fixture(room)).forEach { ids.putIfAbsent(GenreTileArt.normalize(it.title), it.curatorId) }
        }
        assertEquals("Relax → Chill", "1558256251", GenreTileArt.appleMatch("Relax", ids))
        assertEquals("Fiesta → Party", "1558257035", GenreTileArt.appleMatch("Fiesta", ids))
        assertEquals("Concentración → Focus", "1558257095", GenreTileArt.appleMatch("Concentración", ids))
        assertEquals("Latina → Latin", "1531542847", GenreTileArt.appleMatch("Latina", ids))
        assertEquals("Hip-hop → Hip-Hop/Rap", "989061415", GenreTileArt.appleMatch("Hip-hop", ids))
        assertNull("Apple has no such page: no Apple lists", GenreTileArt.appleMatch("Para nadie", ids))
    }
}
