package iad1tya.echo.music.viewmodels

import com.music.innertube.pages.AlbumPage

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aura row 1719 (owner 2026-12-20: «Cuando entro algún álbum siento que está tardando demasiado»; chose «Una sola petición»): a new
 * album uses the songs of its own answer only when that list is the whole album; any doubt keeps the second (`VL…`) request.
 */
class AlbumFirstAnswerTest {
    @Test
    fun `the whole album in the first answer needs no second request`() {
        assertTrue(AlbumPage.firstAnswerSuffices(rows = 12, parsed = 12, withoutVideoType = 0, declared = 12, more = false))
        // More rows than the header counts (it is not fewer songs) is still the album.
        assertTrue(AlbumPage.firstAnswerSuffices(rows = 13, parsed = 13, withoutVideoType = 0, declared = 12, more = false))
    }

    @Test
    fun `any doubt keeps the second request`() {
        // Fewer songs than the header declares (row 1039's count): a cut or paged list.
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 8, parsed = 8, withoutVideoType = 0, declared = 23, more = false))
        // The header gave no count: nothing to judge the list by.
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 12, parsed = 12, withoutVideoType = 0, declared = null, more = false))
        // A row the parser could not read (no id, title or length).
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 12, parsed = 11, withoutVideoType = 0, declared = 11, more = false))
        // A row without its audio/video type: the official-audio swap could not see a video row.
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 12, parsed = 12, withoutVideoType = 1, declared = 12, more = false))
        // The shelf has a further page.
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 100, parsed = 100, withoutVideoType = 0, declared = 100, more = true))
        // No rows at all.
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 0, parsed = 0, withoutVideoType = 0, declared = 1, more = false))
    }

    @Test
    fun `a row that would lose its guest's credit keeps the second request`() {
        assertFalse(AlbumPage.firstAnswerSuffices(rows = 12, parsed = 12, withoutVideoType = 0, declared = 12, more = false, guestsLost = 1))
        assertTrue(AlbumPage.namesGuest("Song (feat. Someone)"))
        assertTrue(AlbumPage.namesGuest("Song ft. Someone"))
        assertTrue(AlbumPage.namesGuest("Canción (con Alguien)"))
        assertTrue(AlbumPage.namesGuest("Song [with Someone]"))
        assertFalse(AlbumPage.namesGuest("Without You"))
        assertFalse(AlbumPage.namesGuest("Corazón Contento"))
        assertFalse(AlbumPage.namesGuest("Feathers"))
    }
}
