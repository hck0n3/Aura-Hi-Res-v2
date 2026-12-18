package iad1tya.echo.music.reco

import iad1tya.echo.music.playlistimport.MusicRequestMoods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1661 (owner 2026-12-18, «No dejes nada pendiente… en toda la parte inteligente»): «Jesús» in the ARTIST field is a first name
 * («Jesús Ortiz Paz», secular corridos), like «Christian»/«Cristian» (row 1660); it never proves the faith alone. «Jesús Adrián Romero»
 * is Christian, and the app knows it from his genre / tags, not from his name. Inside a song title «Jesús» still counts.
 */
class GenreLaneJesusNameTest {
    private val genres = mapOf("jesus adrian romero" to "Christian & Gospel", "jesús adrián romero" to "Christian & Gospel")

    @Test
    fun `a first name Jesus in the artist field proves nothing`() {
        assertNull(GenreLane.laneOfTrack(emptyMap(), "Jesús Ortiz Paz", "El Belicón"))
        assertNull(GenreLane.laneOfTrack(emptyMap(), "Jesus Ortiz Paz", null, null))
        assertNull(GenreLane.anchorOf(emptyMap(), "Jesús Ortiz Paz", "El Belicón").lane)
        assertFalse(GenreLane.isKeywordChristian("El Belicón", "Jesús Ortiz Paz"))
        assertFalse(MusicRequestMoods.looksChristianArtist("Jesús Ortiz Paz"))
        assertFalse(MusicRequestMoods.looksChristianArtist("Christian Nodal"))
    }

    @Test
    fun `the artist's genre, the faith words and the song title still decide`() {
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(genres, "Jesús Adrián Romero", "Te Sigo"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(emptyMap(), "Jesús Ortiz Paz", "Jesús es mi rey"))
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOf("Jesús es mi rey"))
        assertTrue(MusicRequestMoods.looksChristian("Jesús es mi rey"))
        assertTrue(MusicRequestMoods.looksChristianArtist("Grupo Alabanza y Adoracion"))
        assertTrue(MusicRequestMoods.looksChristianArtist("Christian Worship Band"))
        // A name that is only «Jesús» names nobody's first name: it still reads as the faith.
        assertEquals(GenreLane.CHRISTIAN, GenreLane.laneOfTrack(emptyMap(), "Los Hermanos de Jesús", "Canto"))
    }

    @Test
    fun `requests keep reading Jesus as the faith`() {
        assertEquals("jesus es mi rey", MusicRequestMoods.withoutFaithNames("jesus es mi rey"))
        assertEquals("ortiz paz", MusicRequestMoods.withoutArtistFaithNames("jesus ortiz paz").trim())
    }

    @Test
    fun `the AI list reads artist names with the artist rule`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "settings.gradle.kts").isFile }
        val ai = java.io.File(root, "app/src/main/kotlin/com/music/echo/playlistimport/AiPlaylistGenerator.kt").readText()
        assertFalse(ai.contains("MusicRequestMoods.looksChristian(it.name)"))
        assertEquals(2, Regex("MusicRequestMoods\\.looksChristianArtist\\(it\\.name\\)").findAll(ai).count())
    }
}
