package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «la biografía del artista no siempre aparece; que la jale de la web cuando no la encuentre». The parsing and the
 * page choice of [ArtistBioFallback] (Wikipedia, then Last.fm) — no network here.
 */
class ArtistBioFallbackTest {

    @Test
    fun `a disambiguation page is never the bio`() {
        // Real es.wikipedia `page/summary/Maná` answer (2026-12-03), trimmed to the fields read.
        val body = """{"type":"disambiguation","title":"Maná","description":"página de desambiguación de Wikimedia",""" +
            """"extract":"El término maná o mana puede referirse a:"}"""
        val summary = ArtistBioFallback.parseSummary(body)
        assertEquals("disambiguation", summary?.type)
        assertNull(ArtistBioFallback.acceptSummary(summary))
    }

    @Test
    fun `an article about a music act is taken, one about something else is not`() {
        val singer = ArtistBioFallback.parseSummary(
            """{"type":"standard","title":"Marcos Witt","description":"cantante y pastor estadounidense-mexicano",""" +
                """"extract":"Jonathan Marcos Witt Holder es un cantautor de música cristiana."}""",
        )
        assertEquals("Jonathan Marcos Witt Holder es un cantautor de música cristiana.", ArtistBioFallback.acceptSummary(singer))
        val city = ArtistBioFallback.parseSummary(
            """{"type":"standard","title":"Barak","description":"city in Israel","extract":"Barak is a moshav in northern Israel."}""",
        )
        assertNull(ArtistBioFallback.acceptSummary(city))
        assertNull(ArtistBioFallback.acceptSummary(ArtistBioFallback.parseSummary("""{"type":"standard","extract":""}""")))
        assertNull(ArtistBioFallback.parseSummary("<html>429</html>"))
    }

    @Test
    fun `the search hit is the same name with a music description, a qualifier in brackets allowed`() {
        val hits = ArtistBioFallback.parseSearch(
            """{"pages":[""" +
                """{"key":"Maná","title":"Maná","description":"página de desambiguación de Wikimedia"},""" +
                """{"key":"Maná_(alimento)","title":"Maná (alimento)","description":"alimento bíblico"},""" +
                """{"key":"Maná_(banda)","title":"Maná (banda)","description":"banda de rock mexicana"}]}""",
        )
        assertEquals(3, hits.size)
        assertEquals("Maná_(banda)", ArtistBioFallback.pickSearchHit(hits, "Maná"))
        assertEquals("Maná_(banda)", ArtistBioFallback.pickSearchHit(hits, "MANA"))
        assertNull("another name is never taken", ArtistBioFallback.pickSearchHit(hits, "Maná Rock"))
        assertTrue(ArtistBioFallback.parseSearch("not json").isEmpty())
    }

    @Test
    fun `a hit without a short description is judged by its excerpt without the search markup`() {
        val hits = ArtistBioFallback.parseSearch(
            """{"pages":[{"key":"Su_Presencia","title":"Su Presencia",""" +
                """"excerpt":"<span class=\"searchmatch\">Su</span> Presencia es un grupo de música cristiana"}]}""",
        )
        assertEquals("Su Presencia es un grupo de música cristiana", hits.single().description)
        assertEquals("Su_Presencia", ArtistBioFallback.pickSearchHit(hits, "Su Presencia"))
    }

    @Test
    fun `music words are recognised in several languages and without accents`() {
        assertTrue(ArtistBioFallback.isMusicText("Cantante colombiano"))
        assertTrue(ArtistBioFallback.isMusicText("British rock band"))
        assertTrue(ArtistBioFallback.isMusicText("chanteuse française"))
        assertTrue(ArtistBioFallback.isMusicText("deutscher Sänger"))
        assertTrue(ArtistBioFallback.isMusicText("músico y compositor"))
        assertFalse(ArtistBioFallback.isMusicText("bandera de México"))
        assertFalse(ArtistBioFallback.isMusicText("Israeli politician"))
        assertFalse(ArtistBioFallback.isMusicText(null))
    }

    @Test
    fun `the Wikipedia edition follows the app language`() {
        assertEquals("es", ArtistBioFallback.wikiLanguage("es-419"))
        assertEquals("pt", ArtistBioFallback.wikiLanguage("pt-BR"))
        assertEquals("he", ArtistBioFallback.wikiLanguage("iw"))
        assertEquals("en", ArtistBioFallback.wikiLanguage(""))
        assertEquals("en", ArtistBioFallback.wikiLanguage(null))
    }

    @Test
    fun `the Last fm bio loses its link, licence line and tags but keeps the paragraphs`() {
        val body = """{"artist":{"name":"Alex Zurdo","bio":{"summary":"Short. <a href=\"https://www.last.fm/music/Alex+Zurdo\">Read more on Last.fm</a>",""" +
            """"content":"Alex Zurdo is a Puerto Rican &quot;reggaeton&quot; artist.\n\nHe started in 1998. <a href=\"https://www.last.fm/music/Alex+Zurdo\">Read more on Last.fm</a>. """ +
            """User-contributed text is available under the Creative Commons By-SA License; additional terms may apply."}}}"""
        assertEquals(
            "Alex Zurdo is a Puerto Rican \"reggaeton\" artist.\n\nHe started in 1998.",
            ArtistBioFallback.parseLastFmBio(body),
        )
    }

    @Test
    fun `a Last fm answer with only the link, or an error, is no bio`() {
        assertNull(
            ArtistBioFallback.parseLastFmBio(
                """{"artist":{"bio":{"summary":" <a href=\"https://www.last.fm/music/X\">Read more on Last.fm</a>","content":""}}}""",
            ),
        )
        // Real answer of the embedded key on 2026-12-03 (error 33): a failure, never a bio.
        assertNull(
            ArtistBioFallback.parseLastFmBio(
                """{"message":"Pro Required - The owner of this API key must have an active Pro subscription to call this method","error":33}""",
            ),
        )
        assertNull(ArtistBioFallback.cleanLastFmBio("   "))
    }

    @Test
    fun `only a Last fm API error stops the English retry, an answer without a bio does not`() {
        assertTrue(ArtistBioFallback.isLastFmError("""{"message":"Pro Required","error":33}"""))
        assertTrue(ArtistBioFallback.isLastFmError("""{"message":"The artist you supplied could not be found","error":6}"""))
        assertFalse(
            "a localized answer with an empty bio is asked again in English",
            ArtistBioFallback.isLastFmError("""{"artist":{"bio":{"summary":" <a href=\"https://www.last.fm/music/X\">Read more on Last.fm</a>","content":""}}}"""),
        )
        assertFalse(ArtistBioFallback.isLastFmError("<html>502</html>"))
    }

    /** Owner 2026-12-03, round 2: the Spotify biography when nothing else has one. A real fragment of Juanes' (2026-12-03). */
    @Test
    fun `Spotify's biography keeps the text of its links and its paragraphs, without HTML`() {
        val raw = " his father to cancer.\r\n\nAs a teenager, Juanes and his guitar playing drifted toward heavy metal, influenced greatly by " +
            "<a href=\"spotify:artist:2ye2Wgw4gimLv2eAKyk1NB\">Metallica</a> and other bands of that ilk &amp; more."
        assertEquals(
            "his father to cancer.\n\nAs a teenager, Juanes and his guitar playing drifted toward heavy metal, influenced greatly by " +
                "Metallica and other bands of that ilk & more.",
            ArtistBioFallback.cleanSpotifyBio(raw),
        )
        assertNull(ArtistBioFallback.cleanSpotifyBio(" <a href=\"spotify:artist:x\"></a> "))
        assertNull(ArtistBioFallback.cleanSpotifyBio(null))
    }
}
