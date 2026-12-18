package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-18 («Christian Nodal»): a queue that starts from an artist whose NAME holds «Christian»/«Cristian» and whose genre
 * nobody knows is not a Christian queue; only the artist's genre (the sources) and the song's own words make it one.
 */
class GenreLaneAnchorNameTest {
    private val genres = mapOf(
        "marcos witt" to "Christian & Gospel",
        "cristian fe" to "Christian & Gospel",
        "elvis crespo" to "Tropical",
    )

    @Test
    fun `a first name alone gives the anchor no lane, so nothing is filtered`() {
        val nodal = GenreLane.anchorOf(genres, "Christian Nodal", "Botella Tras Botella")
        assertNull(nodal.lane)
        assertFalse(nodal.strict)
        assertNull(GenreLane.anchorOf(emptyMap(), "Cristian Castro", "Azul").lane)
        assertNull(GenreLane.anchorOf(genres, "Christian Nodal & Elvis Crespo", "Adiós Amor").lane)
    }

    @Test
    fun `the song's own words and the artist's genre still make it christian`() {
        val words = GenreLane.anchorOf(genres, "Christian Nodal", "Alabanza a Cristo")
        assertEquals(GenreLane.CHRISTIAN, words.lane)
        assertTrue(words.strict)
        // Known Christian by its genre: the lane holds, soft like every genre-derived lane (the name is not a keyword).
        val genre = GenreLane.anchorOf(genres, "Cristian Fe", "Mi Canción")
        assertEquals(GenreLane.CHRISTIAN, genre.lane)
        assertFalse(genre.strict)
        assertEquals(GenreLane.CHRISTIAN, GenreLane.anchorOf(genres, "Marcos Witt", "Tu Fidelidad").lane)
    }

    @Test
    fun `a name that says the faith is not a first name`() {
        val band = GenreLane.anchorOf(emptyMap(), "Christian Worship Band", "Oceans")
        assertEquals(GenreLane.CHRISTIAN, band.lane)
        assertTrue(band.strict)
        assertEquals(GenreLane.CHRISTIAN, GenreLane.anchorOf(emptyMap(), "Hillsong Worship", "Oceans").lane)
    }

    @Test
    fun `both anchor filters read the lane from anchorOf and skip an unknown one`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "settings.gradle.kts").isFile }
        val service = java.io.File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        // The pages of the queue: no lane from the bare name (laneOfTrack still reads it), so nothing is filtered.
        assertTrue(service.contains("val laneAnchor = if (keepLane) iad1tya.echo.music.reco.GenreLane.anchorOf(genres, curArtist, curTitle, curAlbum) else null"))
        assertTrue(service.contains("val currentLane = laneAnchor?.lane"))
        assertFalse(service.contains("iad1tya.echo.music.reco.GenreLane.laneOfTrack(genres, curArtist, curTitle, curAlbum)"))
        // The first radio batch / the tapped song's list.
        assertTrue(service.contains("if (anchor?.lane == null) {"))
    }
}
