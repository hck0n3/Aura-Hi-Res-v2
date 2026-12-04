package iad1tya.echo.music.viewmodels

import com.music.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-04: a settled list shows only what can be heard ([ArtistListResolver.shownRows]); until then every row, dimmed. */
class ArtistListShownRowsTest {
    private val found1 = SongItem(id = "a", title = "", artists = emptyList(), thumbnail = "")
    private val missing = SongItem(id = "aura_list_missing~SP:x~1", title = "", artists = emptyList(), thumbnail = "", unavailable = true)
    private val found2 = SongItem(id = "b", title = "", artists = emptyList(), thumbnail = "")
    private val rows = listOf(found1, missing, found2)

    @Test
    fun `a settled list drops its missing rows and keeps the order of the rest`() {
        assertTrue(ArtistListResolver.isMissingRow(missing))
        val settled = ArtistListResolver.State(rows = rows, done = true)
        assertEquals(listOf(found1, found2), ArtistListResolver.shownRows(settled))
    }

    @Test
    fun `a list still matching, stalled or failed keeps every row`() {
        val base = ArtistListResolver.State(rows = rows, done = true)
        assertEquals(rows, ArtistListResolver.shownRows(base.copy(running = true)))
        assertEquals(rows, ArtistListResolver.shownRows(base.copy(stalled = true)))
        assertEquals(rows, ArtistListResolver.shownRows(base.copy(failed = true)))
        assertEquals(rows, ArtistListResolver.shownRows(base.copy(done = false)))
    }
}
