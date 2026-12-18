package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1660 (owner 2026-12-18, «No dejes nada pendiente… en toda la parte inteligente»): row 1626 stopped the queue's ANCHOR from
 * reading «Christian Nodal» / «Cristian Castro» as the faith; every other place that reads the artist field of a song of unknown
 * genre (the style gate's evidence, the seed grouping, the context profile, «Para ti», the AI list, the seasonal shelf, the taste
 * lanes) goes through [GenreLane.laneOfTrack] / [GenreLane.faithArtistText], so the same rule holds there too.
 */
class GenreLaneFaithNameEverywhereTest {
    private val genres = mapOf("marcos witt" to "Christian & Gospel", "elvis crespo" to "Tropical")

    @Test
    fun `a first name alone gives a song of unknown genre no lane`() {
        assertNull(GenreLane.laneOfTrack(emptyMap(), "Christian Nodal", "Botella Tras Botella"))
        assertNull(GenreLane.laneOfTrack(genres, "Cristian Castro", "Azul"))
        assertNull(GenreLane.laneOfTrack(emptyMap(), "Christian Nodal & Elvis Crespo", "Adiós Amor"))
        // The AI list asks for the artist alone (no title).
        assertNull(GenreLane.laneOfTrack(emptyMap(), "Cristian Castro", null, null))
        assertFalse(GenreLane.isKeywordChristian("Azul", "Cristian Castro"))
    }

    @Test
    fun `the faith said in the name, the song's words and the genre still count`() {
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(emptyMap(), "Christian Worship Band", "Oceans"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(emptyMap(), "Christian Rap Collective", "Flow"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(emptyMap(), "Christian Nodal", "Alabanza a Cristo"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(genres, "Marcos Witt", "Tu Fidelidad"))
        assertEquals("tropical", GenreLane.laneOfTrack(genres, "Elvis Crespo", "Suavemente"))
        assertTrue(GenreLane.isKeywordChristian("Oceans", "Christian Worship Band"))
    }

    @Test
    fun `the helper leaves a name without the marker untouched`() {
        assertEquals("Marcos Witt", GenreLane.faithArtistText("Marcos Witt"))
        assertNull(GenreLane.faithArtistText(null))
        assertNull(GenreLane.laneOf("x", GenreLane.faithArtistText("Christian Nodal Cristian Castro")))
    }

    @Test
    fun `the taste lanes read the artist field through the same helper`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "settings.gradle.kts").isFile }
        val affinity = java.io.File(root, "app/src/main/kotlin/com/music/echo/reco/AffinityEngine.kt").readText()
        assertEquals(2, Regex("GenreLane\\.laneOf\\([a-z.]+title, GenreLane\\.faithArtistText\\(").findAll(affinity).count())
        assertTrue(affinity.contains("GenreLane.laneOf(title, GenreLane.faithArtistText(artistText))"))
        val lane = java.io.File(root, "app/src/main/kotlin/com/music/echo/reco/GenreLane.kt").readText()
        assertTrue(lane.contains("laneOf(title, faithArtistText(artistName), album)?.let { return it }"))
    }
}
