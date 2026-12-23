package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2191 (owner 2026-12-23: «quería seguir escuchando más de Marcos Witt»): which songs of the chosen singer follow, and in what order. */
class SeedArtistFirstTest {
    private data class S(val title: String, val album: String? = null, val year: Int? = null)

    private fun pick(songs: List<S>, styles: Set<String> = emptySet(), live: Boolean = false, heard: Set<String> = emptySet()) =
        SeedArtistFirst.pick(
            songs = songs,
            seedStyles = styles,
            styleOf = { SeedArtistFirst.styleNamed(it.title, it.album, styles) },
            sameKind = { LiveVersion.isLive(it.title, it.album) == live },
            leaveOut = { it.title in heard || SeedArtistFirst.isBackingTrack(it.title, it.album) },
        ).map { it.title }

    @Test
    fun `every song of the singer follows, not two or four of them`() {
        val songs = (1..100).map { S("Song $it", "Album ${it % 9}") }
        assertEquals(songs.map { it.title }, pick(songs))
    }

    @Test
    fun `a studio start plays the studio songs first and a live one the live ones, none is lost`() {
        // The first songs of Marcos Witt's own list, as YouTube Music gave them on 2026-12-23.
        val songs = listOf(
            S("Temprano Yo Te Buscaré", "¡Alabadle! (En Vivo)"),
            S("Tu Fidelidad", "En Adoración"),
            S("Sana Nuestra Tierra", "Sana Nuestra Tierra (En Vivo)"),
            S("Renuévame", "Proyecto AA"),
        )
        assertEquals(listOf("Tu Fidelidad", "Renuévame", "Temprano Yo Te Buscaré", "Sana Nuestra Tierra"), pick(songs))
        assertEquals(listOf("Temprano Yo Te Buscaré", "Sana Nuestra Tierra", "Tu Fidelidad", "Renuévame"), pick(songs, live = true))
    }

    @Test
    fun `a song whose own words name another genre waits for another queue, an unnamed one stays`() {
        val songs = listOf(S("Machácalo", "Solo Bachata"), S("El Culto Está Bueno", "El Culto Está Bueno"), S("Mix De Merengue"))
        assertEquals(listOf("El Culto Está Bueno", "Mix De Merengue"), pick(songs, styles = setOf("merengue")))
        assertEquals(listOf("Machácalo", "El Culto Está Bueno"), pick(songs, styles = setOf("bachata")))
        assertEquals("with the style unknown nothing is judged", 3, pick(songs).size)
    }

    @Test
    fun `a word of another family in a title or album is not another genre`() {
        val queen = listOf(S("Bohemian Rhapsody", "A Night at the Opera"), S("Bicycle Race", "Jazz"), S("We Will Rock You", "News of the World"))
        assertEquals(queen.map { it.title }, pick(queen, styles = setOf("rock")))
        assertEquals(listOf("Rock with You"), pick(listOf(S("Rock with You", "Off the Wall")), styles = setOf("pop")))
        assertEquals("a Latin style named is one", listOf("Ojalá"), pick(listOf(S("Ojalá"), S("Cumbia del Sol")), styles = setOf("pop")))
    }

    @Test
    fun `backing tracks and songs already heard are left out`() {
        assertTrue(SeedArtistFirst.isBackingTrack("Renuévame (Pista)", null))
        assertTrue(SeedArtistFirst.isBackingTrack("Renuévame", "Pistas Originales"))
        assertTrue(SeedArtistFirst.isBackingTrack("Renuévame (Karaoke)", null))
        assertFalse(SeedArtistFirst.isBackingTrack("La Pistola", "Artistas"))
        assertEquals(listOf("B"), pick(listOf(S("A"), S("B"), S("C (Playback)")), heard = setOf("A")))
    }
}
