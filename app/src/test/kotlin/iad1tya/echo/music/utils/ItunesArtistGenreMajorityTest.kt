package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Owner 2026-12-17: «puse salsa secular y me detectó salsa cristiana». The artist's genre came from the FIRST iTunes hit; now
 * [iTunesDiscography.majorityGenre] votes across the artist's own albums (after [iTunesDiscography.filterHomonyms]).
 */
class ItunesArtistGenreMajorityTest {
    private fun hit(genre: String?, artistId: String? = "1") =
        ItunesAlbumHit(title = "Album", trackCount = 10, artistId = artistId, primaryGenre = genre)

    @Test
    fun `one Christian album among salsa albums leaves the artist salsa`() {
        val hits = listOf(hit("Christian & Gospel"), hit("Salsa y Tropical"), hit("Salsa y Tropical"), hit("Salsa y Tropical"), hit("Salsa y Tropical"))
        assertEquals("Salsa y Tropical", iTunesDiscography.majorityGenre(hits))
    }

    @Test
    fun `a tie between Christian and secular goes to the secular genre`() {
        assertEquals("Latin", iTunesDiscography.majorityGenre(listOf(hit("Christian & Gospel"), hit("Latin"))))
    }

    @Test
    fun `an artist whose albums are mostly Christian stays Christian`() {
        val hits = listOf(hit("Christian & Gospel"), hit("Christian & Gospel"), hit("Latin"))
        assertEquals("Christian & Gospel", iTunesDiscography.majorityGenre(hits))
    }

    @Test
    fun `a homonym's albums do not vote`() {
        val hits = listOf(
            hit("Salsa y Tropical", "1"), hit("Pop", "1"), hit("Latin", "1"),
            hit("Christian & Gospel", "2"), hit("Christian & Gospel", "2"),
        )
        assertEquals("Salsa y Tropical", iTunesDiscography.majorityGenre(iTunesDiscography.filterHomonyms(hits)))
    }

    @Test
    fun `no genre among the artist's albums is unknown, never a guess`() {
        assertNull(iTunesDiscography.majorityGenre(emptyList()))
        assertNull(iTunesDiscography.majorityGenre(listOf(hit(null), hit(" "))))
    }
}
