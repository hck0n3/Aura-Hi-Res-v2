package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Audit of «Pedir música» (2026-12-17): the phrases the parser misread, each pinned to what it means. */
class MusicRequestIntentAuditTest {

    private fun intent(text: String) = MusicRequestIntent.parse(text, currentYear = 2026)

    @Test
    fun `sin and menos inside a name or a title rule nothing out`() {
        for (text in listOf("pon Sin Bandera", "canciones de Sin Bandera", "Vivir Sin Aire de Maná", "Un Verano Sin Ti", "algo menos movido", "Menos Mal")) {
            val i = intent(text)
            assertTrue(text, i.excludedTerms.isEmpty() && i.excludedStyles.isEmpty())
            assertEquals(text, text, i.cleanPrompt)
        }
        // After something asked for, or before a style, they still rule out.
        assertEquals(listOf("marc anthony"), intent("salsa sin Marc Anthony").excludedTerms)
        assertEquals(setOf("reggaeton"), intent("rock sin reggaeton").excludedStyles)
    }

    @Test
    fun `no, not, pero no and no de rule out like sin`() {
        val a = intent("no reggaeton")
        assertEquals(setOf("reggaeton"), a.excludedStyles)
        assertTrue(a.styles.isEmpty())
        val b = intent("rock but no metal")
        assertEquals(setOf("rock"), b.styles)
        assertEquals(setOf("metal"), b.excludedStyles)
        val c = intent("música cristiana no salsa")
        assertTrue(c.christian)
        assertTrue(c.styles.isEmpty())
        assertEquals(setOf("salsa"), c.excludedStyles)
        val d = intent("worship music not in spanish")
        assertEquals(null, d.language)
        assertEquals(listOf("in spanish"), d.excludedTerms)
        val e = intent("salsa pero no de Marc Anthony")
        assertEquals(setOf("salsa"), e.styles)
        assertEquals(listOf("marc anthony"), e.excludedTerms)
        assertEquals("salsa", e.cleanPrompt)
        // A title that starts with «No» stays a title.
        assertEquals("No Me Doy Por Vencido", intent("No Me Doy Por Vencido").cleanPrompt)
    }

    @Test
    fun `a negated sub-style rules out the sub-style, not its whole style`() {
        val i = intent("cumbia que no sea villera")
        assertEquals(setOf("cumbia"), i.styles)
        assertTrue(i.excludedStyles.isEmpty())
        assertEquals(listOf("villera"), i.excludedTerms)
    }

    @Test
    fun `a two-digit decade is never in the future`() {
        assertEquals(MusicRequestEra.Range(1940, 1949), intent("boleros de los 40").eraRange)
        assertEquals(MusicRequestEra.Range(1940, 1949), intent("musica de los años 40").eraRange)
        assertEquals(MusicRequestEra.Range(1930, 1939), intent("musica de los 30").eraRange)
        assertEquals(MusicRequestEra.Range(2020, 2029), intent("musica de los 20").eraRange)
    }

    @Test
    fun `decades in words and del 90 are a year range too`() {
        assertEquals(MusicRequestEra.Range(1990, 1999), intent("salsa de los noventa").eraRange)
        assertEquals(MusicRequestEra.Range(1980, 1989), intent("musica de los ochentas en ingles").eraRange)
        assertEquals(MusicRequestEra.Range(1990, 1999), intent("salsa del 90").eraRange)
        assertEquals(null, intent("canciones del 10 de mayo").eraRange)
    }

    @Test
    fun `like an artist alone keeps nothing to search, so the artist's own songs are not searched`() {
        for (text in listOf("algo como Bad Bunny", "parecido a Juan Luis Guerra")) {
            val i = intent(text)
            assertTrue(text, i.likeArtist != null)
            assertEquals(text, "", i.cleanPrompt)
        }
    }

    @Test
    fun `like an artist - the name ends where the request goes on`() {
        val a = intent("música buena onda para trabajar")
        assertEquals(null, a.likeArtist)
        val b = intent("parecido a Marc Anthony de los 90")
        assertEquals("Marc Anthony", b.likeArtist)
        assertEquals(MusicRequestEra.Range(1990, 1999), b.eraRange)
        val c = intent("play something like Coldplay")
        assertEquals("Coldplay", c.likeArtist)
        assertEquals("", MusicRequestQuery.build(c.cleanPrompt).query)
        // «del» inside a name is not the start of the years.
        assertEquals("Los del Río", intent("parecido a Los del Río").likeArtist)
    }

    @Test
    fun `Christian as a first name is not the faith`() {
        val a = intent("rancheras de Christian Nodal")
        assertEquals(setOf("ranchera"), a.styles)
        assertEquals(false, a.christian)
        assertEquals(false, intent("canciones de Cristian Castro").christian)
        assertEquals(false, MusicRequestMoods.requiresChristianContent("rancheras de Christian Nodal"))
        assertEquals(false, MusicRequestMoods.looksChristian("Christian Nodal"))
        // The faith before a style or a framing word is still the faith.
        assertTrue(intent("christian rock").christian)
        assertTrue(intent("christian music").christian)
        assertTrue(MusicRequestMoods.requiresChristianContent("christian hip hop"))
    }

    @Test
    fun `disco after a determiner or before de a name is an album, not disco music`() {
        assertTrue(intent("el último disco de Bad Bunny").styles.isEmpty())
        val a = intent("el disco Un Verano Sin Ti")
        assertTrue(a.styles.isEmpty())
        assertEquals("el disco Un Verano Sin Ti", a.cleanPrompt)
        assertEquals(setOf("disco"), intent("disco de los 70").styles)
        assertEquals(setOf("disco"), intent("musica disco").styles)
    }

    @Test
    fun `French, Italian, German, Korean and Japanese are searched by name and prefer lists`() {
        val expected = mapOf(
            "música en francés" to "musica french", "música en italiano" to "musica italian", "música en alemán" to "musica german",
            "kpop en coreano" to "kpop korean", "música en japonés" to "musica japanese",
        )
        for ((text, query) in expected) {
            val parsed = MusicRequestQuery.build(intent(text).cleanPrompt)
            assertEquals(text, query, parsed.query)
            assertTrue(text, parsed.preferPlaylists)
            assertEquals(text, null, parsed.language)
        }
    }

    @Test
    fun `the everyday words of a mood are moods`() {
        val calm = listOf("música tranquila", "canciones tranquilas", "música relajada", "canciones lentas", "chill", "algo suave")
        val other = listOf("canciones felices", "canciones movidas", "running music", "musica para la ducha", "upbeat")
        for (text in calm + other) assertTrue(text, MusicRequestMoods.hasMoment(text))
        for (text in calm) assertTrue(text, "dormir" in MusicRequestMoods.momentWords(text))
        // Less energy is calm, not the dance family «movido» belongs to; more energy is the dance one.
        assertTrue("dormir" in MusicRequestMoods.momentWords("algo menos movido"))
        assertTrue("fiesta" !in MusicRequestMoods.momentWords("algo menos movido"))
        assertTrue("fiesta" in MusicRequestMoods.momentWords("pero más movido"))
    }

    @Test
    fun `a date or a length with nothing else is not a number of songs`() {
        val a = intent("canciones para el 24 de diciembre")
        assertEquals(null, a.count)
        assertTrue(a.cleanPrompt.contains("24"))
        val b = intent("pon 31 minutos")
        assertEquals(null, b.count)
        assertTrue(MusicRequestQuery.build(b.cleanPrompt).query.contains("31 minutos"))
        // A length of something is still a number of songs.
        assertEquals(10, intent("pon 30 minutos de salsa").count)
    }

    @Test
    fun `reggaeton as it is often typed`() {
        for (text in listOf("reggeaton", "regaeton viejo", "regueton")) assertEquals(text, setOf("reggaeton"), intent(text).styles)
    }
}
