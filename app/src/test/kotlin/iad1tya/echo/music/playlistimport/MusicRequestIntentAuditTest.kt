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
}
