package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2192 (owner 2026-12-23: «que la cola nunca varíe de secular a cristiana, de cristiana a secular»): the singer's own songs too. */
class SeedSongFaithTest {
    private val albums = listOf("Vida Nueva - Single" to "Christian & Gospel", "Noches de Fiesta" to "Latin", "Alabanzas (Deluxe)" to "Christian & Gospel")

    private fun rule(queue: Boolean?, singer: Boolean, past: Boolean = false) = SeedSongFaith(queue, singer, past, albums)

    @Test
    fun `a singer who turned to God keeps the secular albums out of a Christian queue`() {
        val rule = rule(queue = true, singer = true, past = true)
        assertTrue(rule.fits("Camino", "Vida Nueva", emptyList()))
        assertFalse(rule.fits("Bailando", "Noches de Fiesta", emptyList()))
        assertTrue("an album nobody knows is not called secular", rule.fits("Camino", "Otro Disco", emptyList()))
    }

    @Test
    fun `a Christian singer whose salsa iTunes files as Latin loses nothing`() {
        assertTrue(rule(queue = true, singer = true).fits("Amado Mío", "Noches de Fiesta", listOf(null)))
        assertTrue(SeedSongFaith(true, true, true, listOf("Levantate Ya" to "Salsa y Tropical")).fits("Puerto de la Paz", "Levantate Ya", emptyList()))
    }

    @Test
    fun `a Christian song of a secular singer brings only their Christian songs`() {
        val rule = rule(queue = true, singer = false)
        assertTrue(rule.fits("Camino", "Vida Nueva", emptyList()))
        assertTrue(rule.fits("Alabaré a Jesucristo", null, emptyList()))
        assertFalse(rule.fits("Bailando", "Noches de Fiesta", emptyList()))
        assertFalse(rule.fits("Desconocida", null, emptyList()))
    }

    @Test
    fun `a secular queue takes none of the singer's Christian albums`() {
        val rule = rule(queue = false, singer = false)
        assertTrue(rule.fits("Bailando", "Noches de Fiesta", emptyList()))
        assertFalse(rule.fits("Camino", "Alabanzas", emptyList()))
        assertFalse(rule.fits("Alabaré a Jesucristo", null, emptyList()))
    }

    @Test
    fun `a song shared with a singer of the other side stays out`() {
        assertFalse(rule(queue = true, singer = true).fits("Juntos", null, listOf(false)))
        assertTrue(rule(queue = true, singer = true).fits("Juntos", null, listOf(null, true)))
        assertFalse(rule(queue = false, singer = false).fits("Juntos", null, listOf(true)))
    }

    @Test
    fun `with the faith unknown nothing is judged`() {
        assertTrue(rule(queue = null, singer = false).fits("Bailando", "Alabanzas", listOf(true, false)))
    }

    @Test
    fun `the page tells a secular past`() {
        listOf(
            "Cantó música secular hasta 2010.", "En 2004 se convirtió al cristianismo.", "He converted to Christianity in 1999.",
            "Dejó la música mundana.",
        ).forEach { assertTrue(it, SeedSongFaith.secularPast(it)) }
        listOf(null, "", "Marcos Witt se forjó como músico cristiano.", "Se convirtió en una estrella.").forEach {
            assertEquals("$it", false, SeedSongFaith.secularPast(it))
        }
    }
}
