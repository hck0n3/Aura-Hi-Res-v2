package iad1tya.echo.music.reco

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2131 (owner 2026-12-22): «estoy escuchando Marcos Witt y la cola va a cambiar a Pepe Aguilar». What a Christian
 * fill search brings is no longer Christian on the search's word alone when the artist is voted secular; row 1720's Christian
 * rappers (iTunes «Hip-Hop/Rap» only) and unknown artists keep it.
 */
class SearchFaithVouchTest {
    private val itunesSecular = ArtistFaith.FaithEvidence(itunesAlbums = false)

    @Test
    fun `a secular singer a Christian search brought is out, in every style`() {
        for (genre in listOf("Regional Mexicano", "Salsa y Tropical", "Pop", "Country", "Merengue", "Pop Latino")) {
            assertTrue(genre, ArtistFaith.searchVouchRevoked(itunesSecular, genre))
        }
    }

    @Test
    fun `a Christian rapper iTunes files under rap or urban keeps the search's word (row 1720)`() {
        for (genre in listOf("Hip-Hop/Rap", "Urbano latino", "Reggaeton", "Rap", "Trap")) {
            assertFalse(genre, ArtistFaith.searchVouchRevoked(itunesSecular, genre))
        }
    }

    @Test
    fun `a strong secular vote or the user's own word revokes it even for rap`() {
        assertTrue(ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(musicBrainz = false), "Hip-Hop/Rap"))
        assertTrue(ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(user = false), "Hip-Hop/Rap"))
    }

    @Test
    fun `unknown, Christian or in conflict never revokes`() {
        assertFalse(ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(), "Regional Mexicano"))
        assertFalse(ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(), null))
        assertFalse(ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(itunesAlbums = true), "Cristiana y Gospel"))
        assertFalse(ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(musicBrainz = true, study = false), "Pop"))
        assertFalse("a medium Christian hint keeps it", ArtistFaith.searchVouchRevoked(ArtistFaith.FaithEvidence(itunesAlbums = false, lastFm = true), "Pop"))
        assertFalse("no genre known: nothing to judge the hint by", ArtistFaith.searchVouchRevoked(itunesSecular, null))
    }
}
