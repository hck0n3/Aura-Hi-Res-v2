package iad1tya.echo.music.reco

import iad1tya.echo.music.playlistimport.MusicRequestIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2190 (owner 2026-12-23): «Ahora tiene que detectar todos los géneros… dice que quitaste el trap y el reggaetón». */
class AllGenresDetectedTest {

    private fun asked(prompt: String) = MusicRequestIntent.parse(prompt, currentYear = 2026).styles

    @Test
    fun `trap and reggaeton are styles of their own, everywhere`() {
        assertEquals(setOf("trap"), asked("trap"))
        assertEquals(setOf("reggaeton"), asked("reguetón"))
        assertEquals(setOf("trap", "reggaeton"), asked("trap y reguetón"))
        assertEquals("trap", MusicStyle.fromGenre("Trap").style)
        assertEquals("reggaeton", MusicStyle.fromGenre("Reggaeton").style)
        assertEquals("trap", MusicStyle.fromText("Trap Mix"))
        assertEquals("reggaeton", MusicStyle.fromText("Reggaetón Mix"))
        val offered = MusicStyle.pickerOrder()
        assertTrue("trap" in offered && "reggaeton" in offered)
        // Only a request that rules them out leaves them out.
        assertEquals(setOf("trap", "reggaeton"), MusicRequestIntent.parse("fiesta sin reggaetón, trap", currentYear = 2026).excludedStyles)
        assertTrue(MusicRequestIntent.parse("fiesta", currentYear = 2026).excludedStyles.isEmpty())
    }

    @Test
    fun `a store genre named like a known style says that style`() {
        for ((genre, id) in listOf(
            "Baile Funk" to "funkbr", "Funk" to "funk", "Turkish Pop" to "turca", "Champeta" to "champeta",
        )) assertEquals(genre, id, MusicStyle.fromGenre(genre).style)
    }

    @Test
    fun `broad names still say nothing and close neighbours only their family`() {
        for (g in listOf("Pop", "Pop Latino", "Latin", "World", "Balada", "Soundtrack", "Praise & Worship", "Christian & Gospel",
            "New Wave", "Phonk", "Hyperpop", "Kizomba")) {
            assertEquals(g, MusicStyle.GenreInfo(null, null), MusicStyle.fromGenre(g))
        }
        for (g in listOf("Emo", "Shoegaze")) {
            assertEquals(g, MusicStyle.GenreInfo(null, MusicStyle.FAMILY_ROCK), MusicStyle.fromGenre(g))
        }
        // Row 1000: a cumbia queue still takes the Mexican groups its own search brings, so a store's «Grupera» names no other style.
        for (g in listOf("Grupera", "Tejano")) assertEquals(g, MusicStyle.GenreInfo(null, MusicStyle.FAMILY_REGIONAL), MusicStyle.fromGenre(g))
    }

    @Test
    fun `no single style name is lost between the store reader and the learned genres`() {
        val silent = setOf("pop", "balada", "soundtrack", "musical", MusicStyle.WORSHIP, "phonk", "hyperpop", "kizomba")
        for (s in MusicStyle.ALL.filter { it.id !in silent }) {
            for (w in s.words.filter { !GenreLane.isChristianGenre(it) && MusicStyle.fromText(it) == s.id && it != "new wave" }) {
                val info = MusicStyle.fromGenre(w)
                assertTrue("«$w» (${s.id})", info.style != null || info.family != null)
            }
        }
    }

    @Test
    fun `genres a request used to take for a song are understood`() {
        for ((phrase, id) in listOf(
            "dangdut" to "dangdut", "chiptune" to "chiptune", "cubatón" to "reggaeton", "música turca" to "turca", "narcocorridos" to "corridos",
            "electro corridos" to "tumbados", "rebetiko" to "griega", "música persa" to "persa", "manele" to "balcanica", "zydeco" to "country",
            "schlager" to "pop", "bongo flava" to "afrobeats", "morna" to "kizomba", "rave" to "edm", "neurofunk" to "dnb", "nasheed" to "arabe",
            "música hawaiana" to "hawaiana", "música medieval" to "medieval", "merenhouse" to "merengue", "vals peruano" to "folklore",
        )) assertEquals("«$phrase»", setOf(id), asked(phrase))
    }

    @Test
    fun `an ordinary request or title is not taken for one of the new genres`() {
        for (request in listOf("música para la rumba", "la nueva canción de Shakira", "vals", "lambada", "sevillana", "makina")) {
            assertTrue(request, asked(request).isEmpty())
        }
        for (word in listOf("electro", "electronicos", "protesta", "ballet", "cuerdas")) assertTrue(word, !MusicStyle.isSubStyleWord(word))
        for (title in listOf("Waltz for Debby", "Rave On", "Tarantella", "Ballet", "Experimental")) assertNull(title, MusicStyle.fromText(title))
        assertNotNull(MusicStyle.learnedFromGenre("Schlager"))
    }
}
