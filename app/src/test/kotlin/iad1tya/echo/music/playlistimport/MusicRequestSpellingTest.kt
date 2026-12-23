package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 2141 — owner 2026-12-23: «que pedir música reconozca los errores ortográficos, como por ejemplo voleros», «cuando pido un
 * género, por ejemplo boleros cristianos, solo me salga ese género… así sucesivamente con todo lo que pida».
 */
class MusicRequestSpellingTest {

    private fun fix(text: String) = MusicRequestSpelling.correct(text)

    @Test
    fun `a vocabulary word written the way it sounds is read as the word`() {
        assertEquals("boleros", fix("voleros"))
        assertEquals("pon boleros cristianos", fix("pon voleros cristianos"))
        assertEquals("bachata romantica", fix("vachata romantica"))
        assertEquals("salsa", fix("salza"))
        assertEquals("merengue", fix("merenge"))
        assertEquals("cumbia", fix("cumvia"))
        assertEquals("vallenato", fix("ballenato"))
        assertEquals("alabanzas", fix("alavanzas"))
        assertEquals("cumbias viejitas", fix("cumbias biejitas"))
        assertEquals("rancheras tranquilas", fix("rancheras tranqilas"))
        assertEquals("baladas romanticas", fix("baladaz romanticaz"))
        assertEquals("corridos tumbados", fix("corridoz tumbados"))
        // Two spellings of one style are one answer.
        assertTrue(fix("pon regeton de los 80").startsWith("pon reg") && MusicRequestIntent.parse(fix("pon regeton de los 80")).styles == setOf("reggaeton"))
        // And every reader after it understands it.
        val intent = MusicRequestIntent.parse(MusicRequestWords.normalize("voleros cristianos", 2026))
        assertEquals(setOf("bolero"), intent.styles)
        assertTrue(intent.christian)
    }

    @Test
    fun `names and words of their own are left as written`() {
        for (text in listOf(
            "Luis Miguel", "juan luis guerra", "jesus adrian romero", "armando manzanero", "los bukis", "selena", "camilo", "morat",
            "romeo santos", "marcos witt", "redimi2", "celia cruz", "hector lavoe", "carlos vives", "los angeles azules", "raphael",
            "juan gabriel", "rocio durcal", "musica para estudiar", "canciones de amor", "algo parecido a coldplay", "Sin Bandera",
            "bachata rosa", "ojala que llueva cafe", "besame mucho", "la llorona", "cielito lindo", "reggaeton", "rock en español",
            // Review 2026-12-23: words one letter from the vocabulary are words of their own.
            "cambia a salsa", "salsa en concierto", "lo que esta sonando", "canciones de cristina", "temas cortos de rock",
            "pon el niño del tambor", "pon sirena", "cumbia rebajada", "pon mis descargas", "Kumbia Kings", "kumbia kings", "tristeza", "PROHIBIDO",
        )) {
            assertEquals(text, fix(text))
        }
        // A capital inside the request is a name; a quoted word is a title.
        assertEquals("boleros de Los Voleros", fix("voleros de Los Voleros"))
        assertEquals("pon «Voleros»", fix("pon «Voleros»"))
    }

    @Test
    fun `the request is corrected before any reader and in a follow-up`() {
        val words = File("src/main/kotlin/com/music/echo/playlistimport/MusicRequestWords.kt").readText()
        assertTrue(words.contains("s = MusicRequestSpelling.correct(s)"))
        assertEquals("bachata, sin regueton", MusicRequestRefine.combine("bachata", "sin regeton", null)?.prompt)
    }

    @Test
    fun `a list of styles after a comma is all excluded`() {
        val one = MusicRequestIntent.parse("salsa sin reggaetón, trap")
        assertEquals(setOf("reggaeton", "trap"), one.excludedStyles)
        assertEquals(setOf("salsa"), one.styles)
        assertEquals(setOf("reggaeton", "trap", "dembow"), MusicRequestIntent.parse("bachata sin reggaeton, trap ni dembow").excludedStyles)
        // The owner's own words, without a style before: only styles end the request, so they are excluded too.
        for (text in listOf("sin reggaetón, trap", "música urbana sin reggaetón, trap", "música tranquila sin reggaetón, trap", "sin reggaetón, trap por favor")) {
            assertEquals(text, setOf("reggaeton", "trap"), MusicRequestIntent.parse(text).excludedStyles)
            assertFalse(text, "trap" in MusicRequestIntent.parse(text).styles)
        }
        // What is not a style still ends it (row 2056's «…, sin Juan Luis Guerra, nuevas»), and so does a request verb.
        assertEquals(MusicRequestIntent.Era.NEW, MusicRequestIntent.parse("salsa, sin reggaeton, nuevas").era)
        assertEquals(setOf("merengue", "salsa"), MusicRequestIntent.parse("merengue, sin Juan Luis Guerra, salsa").styles)
        assertTrue("salsa" in MusicRequestIntent.parse("rock sin reggaeton, pon salsa").styles)
        // Without a style asked before it, what follows the comma is what is asked.
        assertEquals(setOf("salsa", "merengue"), MusicRequestIntent.parse("para bailar sin reggaeton, salsa y merengue").styles)
        assertEquals(setOf("reggaeton"), MusicRequestIntent.parse("sin reggaeton, cumbias viejitas").excludedStyles)
        assertEquals(setOf("bachata", "merengue"), MusicRequestIntent.parse("musica de fiesta sin reggaeton, bachata y merengue").styles)
    }

    private fun cand(id: String, title: String, artist: String) = MusicRequestStyleGate.Cand(id, title, null, listOf(artist))

    @Test
    fun `a style asked keeps only the songs confirmed in it, a short exact list rather than filler`() {
        val intent = MusicRequestIntent.parse("boleros cristianos")
        val cands = listOf(
            cand("1", "Bolero de amor a Dios", "A"),
            cand("2", "Gracia", "B"),
            cand("3", "Bolero eterno", "C"),
            cand("4", "Luz", "D"),
            cand("5", "Fe", "E"),
            cand("6", "Victoria", "F"),
        )
        val o = MusicRequestStyleGate.judgeWithFallback(intent, cands, emptySet(), emptySet(), MusicRequestStyleGate.Knowledge.EMPTY, 10)
        assertEquals(listOf("1", "3"), o.keptIds)
        // A request without a style keeps its old behaviour (there is no style to confirm).
        val plain = MusicRequestStyleGate.judgeWithFallback(
            MusicRequestIntent.parse("musica cristiana"), cands, emptySet(), emptySet(), MusicRequestStyleGate.Knowledge.EMPTY, 10,
        )
        assertEquals(6, plain.keptIds.size)
        // With a style and the faith, a list's song only comes in when no Christian song is proven.
        val gen = File("src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        assertTrue(gen.contains("val mercyBelow = if (intent.styles.isNotEmpty()) 1 else MusicRequestStyleGate.MIN_RESULT"))
        assertTrue(gen.contains("val mercy = if (pool.size - unproven.size < mercyBelow) {"))
    }
}
