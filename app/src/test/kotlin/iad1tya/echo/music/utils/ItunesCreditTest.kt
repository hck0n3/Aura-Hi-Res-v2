package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-05: «en las discografías de los cantantes, no en todos pero en algunos, mete álbumes que nada que ver con el artista».
 * A release was credited to an artist when one name merely STARTED with the other, so «Selena Gomez» counted for «Selena» — and when
 * the other artist had more releases, [iTunesDiscography.filterHomonyms] kept hers and dropped the real ones.
 */
class ItunesCreditTest {
    private fun credited(credit: String, artist: String) = iTunesDiscography.creditedTo(credit, artist)

    @Test
    fun `a longer name that only starts the same is another artist, either way round`() {
        assertFalse(credited("Selena Gomez", "Selena"))
        assertFalse(credited("Selena", "Selena Gomez"))
        assertFalse(credited("Camila Cabello", "Camila"))
        assertFalse(credited("Morat", "Mora"))
        assertFalse(credited("Prince Royce", "Prince"))
    }

    @Test
    fun `the same name counts, case and punctuation aside`() {
        assertTrue(credited("Luis Miguel", "Luis Miguel"))
        assertTrue(credited("LUIS MIGUEL", "Luis Miguel"))
        assertTrue(credited("Guns N' Roses", "Guns N’ Roses"))
        assertTrue(credited("AC/DC", "AC/DC"))
        assertTrue(credited("311", "311"))
    }

    @Test
    fun `the same name counts, accents aside`() {
        assertTrue(credited("Héctor Lavoe", "Hector Lavoe"))
        assertTrue(credited("Hector Lavoe", "Héctor Lavoe"))
        assertTrue(credited("Rubén Blades & Willie Colón", "Ruben Blades"))
        assertFalse(credited("Héctor Lavoe Jr", "Hector Lavoe"))
    }

    @Test
    fun `a trailing number is the same artist`() {
        assertTrue(credited("Juan Luis Guerra 4.40", "Juan Luis Guerra"))
        assertTrue(credited("Juan Luis Guerra", "Juan Luis Guerra 4.40"))
    }

    @Test
    fun `the name leading a joint credit counts, a guest spot does not`() {
        assertTrue(credited("Bob Marley & The Wailers", "Bob Marley"))
        assertTrue(credited("Bob Marley", "Bob Marley & The Wailers"))
        assertTrue(credited("Marc Anthony, Daddy Yankee", "Marc Anthony"))
        assertTrue(credited("Selena y Los Dinos", "Selena"))
        assertTrue(credited("Selena Gomez & The Scene", "Selena Gomez"))
        assertFalse(credited("X & Juan Luis Guerra", "Juan Luis Guerra"))
        assertFalse(credited("Selena Gomez & The Scene", "Selena"))
    }

    @Test
    fun `a credit that names nobody counts, as before`() {
        assertTrue(credited("", "Luis Miguel"))
    }

    @Test
    fun `with the other artist left out the real one's releases are the ones kept`() {
        // iTunes' search for «Selena» also returns Selena Gomez's releases, more of them than the real Selena's.
        val hits = listOf("Selena" to "1", "Selena Gomez" to "2", "Selena Gomez" to "2", "Selena Gomez" to "2", "Selena" to "1")
            .filter { (name, _) -> credited(name, "Selena") }
            .map { (name, id) -> ItunesAlbumHit(title = name, trackCount = 10, artistId = id, artistName = name) }
        assertEquals(listOf("1", "1"), iTunesDiscography.filterHomonyms(hits).map { it.artistId })
    }
}
