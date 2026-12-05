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

    /** Owner 2026-12-05 («sigue sin mostrarme nada»): a list never ends its read as done with no track at all. */
    @Test
    fun `a source that ends with no track at all is a failed read, asked again`() {
        val r = ArtistListResolver
        // A first page that comes back empty, an Apple page that parses to nothing, a release its store does not know.
        assertTrue(r.readFailed(r.sourceComplete(false, 0, 0, 0), 0))
        assertTrue(r.readFailed(r.sourceComplete(true, 0, 0, 0), 0))
        // The empty page that ends a list with tracks is its end, as before.
        assertFalse(r.readFailed(r.sourceComplete(false, 0, 200, 0), 150))
        assertFalse(r.readFailed(r.sourceComplete(false, 50, 50, 50), 50))
        // A page with no song of a list that goes on (its total not reached) is not the end: the next page is read.
        assertFalse(r.readFailed(r.sourceComplete(false, 100, 100, 250), 0))
    }
}
