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

    // Row 2224 (owner 2026-12-24): «si hago el espacio para escribir montes ya no sugiere … y el tercer espacio para escribir el
    // nombre de la canción no sugiere»: suggestions on every word.
    @Test
    fun `a space or a lone letter after a name keeps the rows of the name typed so far`() {
        fun held(text: String, picked: Int = 0) = MusicRequestTypeAhead.held(text, picked).map { it.text }
        assertEquals(listOf("Manny"), held("Manny "))
        assertEquals(listOf("Manny"), held("Manny m"))
        assertEquals(listOf("salsa de marc", "marc"), held("salsa de marc "))
        // Its own candidates, nothing typed, or a pick just made: nothing held.
        assertTrue(held("Manny mo").isEmpty())
        assertTrue(held("").isEmpty())
        assertTrue(held("m").isEmpty())
        val picked = "Manny Montes "
        assertTrue(held(picked, picked.length).isEmpty())
        // A held row still replaces only what was typed.
        val f = MusicRequestTypeAhead.held("Manny m", 0).first()
        assertEquals("Manny Montes ", MusicRequestTypeAhead.insert("Manny m", f, "Manny Montes"))
    }

    @Test
    fun `after a picked artist, the words that follow look for its songs`() {
        val picked = "Manny Montes "
        assertEquals("el inm", MusicRequestTypeAhead.songTyped(picked + "el inm", picked.length, "Manny Montes"))
        assertEquals(null, MusicRequestTypeAhead.songTyped(picked + "el inm", picked.length, null))
        assertEquals(null, MusicRequestTypeAhead.songTyped(picked, picked.length, "Manny Montes"))
        assertEquals(null, MusicRequestTypeAhead.songTyped(picked + "e", picked.length, "Manny Montes"))
        assertEquals(null, MusicRequestTypeAhead.songTyped("el inm", 0, "Manny Montes"))
        // After a second name, a song would replace only the last one: nothing.
        val two = "Manny Montes y Alex Zurdo "
        assertEquals(null, MusicRequestTypeAhead.songTyped(two + "el inm", two.length, "Alex Zurdo"))

        assertTrue(MusicRequestTypeAhead.songFits("El Inmortal", listOf("Manny Montes"), "Manny Montes", "el inm"))
        assertTrue(MusicRequestTypeAhead.songFits("Amor Platónico (con Alex y Yenza)", listOf("Manny Montes"), "manny montes", "amor plato"))
        // Another artist's song, or a title that does not start with it: not offered, so the context typed is left alone.
        assertTrue(!MusicRequestTypeAhead.songFits("El Inmortal", listOf("Otro"), "Manny Montes", "el inm"))
        assertTrue(!MusicRequestTypeAhead.songFits("Vida Dura", listOf("Manny Montes"), "Manny Montes", "en vivo"))
        assertTrue(!MusicRequestTypeAhead.songFits("El Inmortal", listOf("Manny Montes"), "Manny Montes", "para bailar"))

        assertEquals("El Inmortal de Manny Montes ", MusicRequestTypeAhead.insertSong(picked + "el inm", picked.length, "Manny Montes", "El Inmortal de Manny Montes"))
        val before = "música de Manny Montes "
        assertEquals("música de El Inmortal de Manny Montes ", MusicRequestTypeAhead.insertSong(before + "el in", before.length, "Manny Montes", "El Inmortal de Manny Montes"))
    }

    @Test
    fun `a moment being described is completed with the ideas Pedir musica already offers`() {
        val ideas = listOf("para dormir", "para el gimnasio", "para un día de lluvia", "algo tranquilo para estudiar", "éxitos de los 2000")
        val (f, hits) = MusicRequestTypeAhead.ideaMatches("Manny Montes para dor", ideas)!!
        assertEquals(listOf("para dormir"), hits)
        assertEquals("Manny Montes para dormir ", MusicRequestTypeAhead.insertIdea("Manny Montes para dor", f, hits.first()))
        assertEquals(listOf("para dormir", "para el gimnasio", "para un día de lluvia"), MusicRequestTypeAhead.ideaMatches("salsa para", ideas)!!.second)
        assertEquals(listOf("para un día de lluvia"), MusicRequestTypeAhead.ideaMatches("bachata para un dia", ideas)!!.second)
        assertEquals(listOf("éxitos de los 2000"), MusicRequestTypeAhead.ideaMatches("exitos", ideas)!!.second)
        val (f0, h0) = MusicRequestTypeAhead.ideaMatches("exitos", ideas)!!
        assertEquals("Éxitos de los 2000 ", MusicRequestTypeAhead.insertIdea("exitos", f0, h0.first()))
        // Never inside a picked name: «Bailando Para» picked, then «el gi».
        val song = "Bailando Para "
        assertEquals(null, MusicRequestTypeAhead.ideaMatches(song + "el gi", ideas, song.length))
        // Too short, a closed word, a finished idea or nothing that starts one: nothing.
        assertEquals(null, MusicRequestTypeAhead.ideaMatches("pa", ideas))
        assertEquals(null, MusicRequestTypeAhead.ideaMatches("salsa para ", ideas))
        assertEquals(null, MusicRequestTypeAhead.ideaMatches("salsa para dormir", ideas))
        assertEquals(null, MusicRequestTypeAhead.ideaMatches("Manny Montes en vivo", ideas))
    }
}
