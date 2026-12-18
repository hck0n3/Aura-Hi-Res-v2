package iad1tya.echo.music.playlistimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-18: «Pedir música» suggests artists and songs for the name being typed, then lets the context follow. */
class MusicRequestTypeAheadTest {
    private fun cands(text: String, picked: Int = 0) = MusicRequestTypeAhead.candidates(text, picked).map { it.text }

    private fun pick(text: String, name: String, picked: Int = 0): String {
        val f = MusicRequestTypeAhead.candidates(text, picked).first()
        return MusicRequestTypeAhead.insert(text, f, name)
    }

    @Test
    fun `the whole short text and what follows the first joining word are tried`() {
        assertEquals(listOf("en vivo de David Me", "David Me"), cands("música en vivo de David Me"))
        assertEquals(listOf("Paco de Lu"), cands("música en vivo de Paco de Lu"))
        assertEquals(listOf("salsa de marc an", "marc an"), cands("salsa de marc an"))
        assertEquals(listOf("Wisin y Yan", "Yan"), cands("Wisin y Yan"))
        assertEquals(listOf("Los Tigres del Nor", "Nor"), cands("Los Tigres del Nor"))
        assertEquals(listOf("la bam"), cands("la bam"))
        assertEquals(listOf("redimi"), cands("pon redimi"))
        assertEquals(listOf("Red Hot Chili Pe"), cands("Red Hot Chili Pe"))
        assertEquals(listOf("Paco de Lu"), cands("pon música tranquila parecida a Paco de Lu"))
        assertEquals(listOf("wisin y yan"), cands("música de wisin y yan"))
    }

    @Test
    fun `nothing while the last word is closed, too short or a joining word, or nothing names anything`() {
        assertTrue(cands("").isEmpty())
        assertTrue(cands("salsa de marc ").isEmpty())
        assertTrue(cands("salsa de m").isEmpty())
        assertTrue(cands("Romeo y").isEmpty())
        assertTrue(cands("quiero algo tranquilo para estudiar esta noche en casa").isEmpty())
        assertTrue(cands("pon canciones").isEmpty())
        assertEquals(listOf("bachata de los 90"), cands("bachata de los 90"))
        assertTrue(cands("canciones viejas de los 90 de la").isEmpty())
    }

    @Test
    fun `after a pick the context typed is left alone until a word that adds a name`() {
        val picked = "salsa de Marc Anthony "
        assertTrue(cands(picked + "en vivo", picked.length).isEmpty())
        assertTrue(cands(picked + "para bailar con mi no", picked.length).isEmpty())
        assertTrue(cands(picked + "de los 90", picked.length).isEmpty())
        assertEquals(listOf("Romeo"), cands(picked + "y Romeo", picked.length))
        assertEquals(listOf("Prince Ro"), cands(picked + "ft Prince Ro", picked.length))
        assertTrue(cands(picked + "para bailar y cantar", picked.length).isEmpty())
        assertTrue(cands(picked + "en vivo y en directo", picked.length).isEmpty())
    }

    @Test
    fun `a pick replaces only the typed start of the name and leaves a space for the context`() {
        assertEquals("música en vivo de David Meece ", pick("música en vivo de david me", "David Meece"))
        assertEquals("La Bamba de Ritchie Valens ", pick("la bam", "La Bamba de Ritchie Valens"))
        assertEquals("salsa de Marc Anthony ", pick("salsa de marc an", "Marc Anthony"))
        assertEquals("Wisin & Yandel ", pick("Wisin y Yan", "Wisin & Yandel"))
        assertEquals("pon Redimi2 ", pick("pon redimi", "Redimi2"))
        assertEquals("canciones de Wisin & Yandel ", pick("canciones de wisin y yan", "Wisin & Yandel"))
    }
}
