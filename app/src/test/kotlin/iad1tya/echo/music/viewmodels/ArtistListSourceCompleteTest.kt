package iad1tya.echo.music.viewmodels

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When an artist-page list's source counts as read whole ([ArtistListResolver.sourceComplete]). */
class ArtistListSourceCompleteTest {

    @Test
    fun `a Spotify list is read to its reported total, and with none until an empty page`() {
        val r = ArtistListResolver
        // Reported total: 129 tracks in pages of 100.
        assertFalse(r.sourceComplete(false, 100, 100, 129))
        assertTrue(r.sourceComplete(false, 29, 129, 129))
        assertTrue(r.sourceComplete(false, 50, 50, 50))
        // Review fix: no total reported — a shorter page is no end (Spotify drops unavailable items from a page); an empty one is.
        assertFalse(r.sourceComplete(false, 100, 100, 0))
        assertFalse(r.sourceComplete(false, 30, 130, 0))
        assertTrue(r.sourceComplete(false, 0, 200, 0))
        // A server that ignores the offset is not read forever.
        assertTrue(r.sourceComplete(false, 100, ArtistListResolver.UNREPORTED_TOTAL_CAP, 0))
        // Apple sources come whole.
        assertTrue(r.sourceComplete(true, 144, 144, 144))
    }
}
