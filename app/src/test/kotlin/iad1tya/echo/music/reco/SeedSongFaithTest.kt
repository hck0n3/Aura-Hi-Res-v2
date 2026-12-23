package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.SeedSongFaith.Album
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Row 2192 (owner 2026-12-23: «que la cola nunca varíe de secular a cristiana, de cristiana a secular»): the singer's own songs too. */
class SeedSongFaithTest {
    private val albums = listOf(
        Album("Noches de Fiesta", "Latin", "1998-05-01T07:00:00Z"),
        Album("Vida Nueva - Single", "Christian & Gospel", "2005-05-01T07:00:00Z"),
        Album("Calle y Fe", "Hip-Hop/Rap", "2012-05-01T07:00:00Z"),
        Album("Sin Fecha", "Latin", null),
    )

    private fun rule(
        voted: Boolean?, hint: Boolean = false, past: Boolean = false, queue: Boolean? = null, corrected: Boolean? = null,
        title: String = "Una Canción", album: String? = null, albums: List<Album> = this.albums,
    ) = SeedSongFaith(corrected, queue, voted, hint, title, album, past, albums)

    @Test
    fun `a singer who turned to God keeps the earlier secular albums out, never the later ones`() {
        val rule = rule(voted = true, past = true)
        assertFalse(rule.fits("Bailando", "Noches de Fiesta", emptyList()))
        listOf("Vida Nueva", "Calle y Fe", "Sin Fecha", "Otro Disco", null).forEach { assertTrue("$it", rule.fits("Camino", it, emptyList())) }
    }

    @Test
    fun `a Christian singer whose salsa iTunes files as Latin loses nothing`() {
        assertTrue(rule(voted = true).fits("Amado Mío", "Noches de Fiesta", listOf(null)))
        assertTrue(rule(voted = true, past = true, albums = albums.take(1)).fits("Bailando", "Noches de Fiesta", emptyList()))
    }

    @Test
    fun `a Christian song of a singer nobody knows brings all their songs`() {
        listOf(rule(voted = null, title = "Jesucristo Vive"), rule(voted = false, hint = true, title = "Jesucristo Vive")).forEach {
            assertEquals(true, it.queueChristian)
            assertTrue(it.fits("Camino", "Otro Disco", emptyList()))
        }
    }

    @Test
    fun `a word of the title does not make a secular singer Christian`() {
        listOf(null, true).forEach { queue ->
            val rule = rule(voted = false, queue = queue, title = "Personal Jesus", albums = emptyList())
            assertEquals(false, rule.queueChristian)
            assertTrue(rule.fits("Enjoy the Silence", "Violator", emptyList()))
        }
        assertEquals("what only a song of faith says", true, rule(voted = false, title = "Jesucristo", albums = emptyList()).queueChristian)
        assertTrue(File(generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile },
            "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText().contains("ownWordsChristian(t.text) && (!provenSecular || plainlyFaith(t.text))"))
    }

    @Test
    fun `a song of a secular singer's Christian album brings only their Christian songs`() {
        val rule = rule(voted = false, title = "Camino", album = "Vida Nueva")
        assertTrue(rule.fits("Otra", "Vida Nueva", emptyList()))
        assertFalse(rule.fits("Bailando", "Noches de Fiesta", emptyList()))
    }

    @Test
    fun `a secular queue takes none of the singer's Christian songs`() {
        val rule = rule(voted = false)
        assertTrue(rule.fits("Bailando", "Noches de Fiesta", emptyList()))
        assertFalse(rule.fits("Camino", "Vida Nueva (Deluxe)", emptyList()))
        assertFalse(rule.fits("Alabaré a Jesucristo", null, emptyList()))
    }

    @Test
    fun `a secular guess by the genre alone falls with two Christian albums`() {
        val two = albums + Album("Alabanzas", "Christian & Gospel", "2007-01-01T07:00:00Z")
        assertNull(rule(voted = false, hint = true, queue = false, albums = two).queueChristian)
        assertEquals(false, rule(voted = false, hint = true).queueChristian)
    }

    @Test
    fun `a song shared with a singer of the other side stays out`() {
        assertFalse(rule(voted = true).fits("Juntos", null, listOf(false)))
        assertTrue(rule(voted = true).fits("Juntos", null, listOf(null, true)))
        assertFalse(rule(voted = false).fits("Juntos", null, listOf(true)))
    }

    @Test
    fun `the user's correction decides, and an unknown faith judges nothing`() {
        assertEquals(false, rule(voted = true, corrected = false).queueChristian)
        assertEquals(true, rule(voted = false, corrected = true).queueChristian)
        assertTrue(rule(voted = null).fits("Bailando", "Vida Nueva", listOf(true, false)))
    }

    @Test
    fun `the page tells a secular past`() {
        listOf(
            "Cantó música secular hasta 2010.", "En 2004 se convirtió al cristianismo.", "He converted to Christianity in 1999.",
            "Dejó la música mundana.",
        ).forEach { assertTrue(it, SeedSongFaith.secularPast(it)) }
        listOf(null, "", "Marcos Witt se forjó como músico cristiano.", "Se convirtió en una estrella.", "Popular también en emisoras seculares.").forEach {
            assertEquals("$it", false, SeedSongFaith.secularPast(it))
        }
    }
}
