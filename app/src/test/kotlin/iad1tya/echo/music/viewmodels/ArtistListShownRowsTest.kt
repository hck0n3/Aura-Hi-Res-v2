package iad1tya.echo.music.viewmodels

import com.music.innertube.models.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-04: a list shows only what can be heard once a missing track's search settled ([ArtistListResolver.shownRows]); a missing
 * track still looked for stays, dimmed.
 */
class ArtistListShownRowsTest {
    private val found1 = SongItem(id = "a", title = "", artists = emptyList(), thumbnail = "")
    private val settled = SongItem(id = "aura_list_missing~SP:x~1", title = "", artists = emptyList(), thumbnail = "", unavailable = true)
    private val looking = SongItem(id = "aura_list_missing~SP:x~2", title = "", artists = emptyList(), thumbnail = "", unavailable = true)
    private val found2 = SongItem(id = "b", title = "", artists = emptyList(), thumbnail = "")
    private val rows = listOf(found1, settled, looking, found2)

    @Test
    fun `a settled missing track goes, the rest keep their order`() {
        assertTrue(ArtistListResolver.isMissingRow(settled))
        val state = ArtistListResolver.State(rows = rows, done = true, settledMissing = setOf(settled.id))
        assertEquals(listOf(found1, looking, found2), ArtistListResolver.shownRows(state))
    }

    @Test
    fun `it stays gone while the list is checked again, and a list with nothing settled keeps every row`() {
        val state = ArtistListResolver.State(rows = rows, running = true, settledMissing = setOf(settled.id))
        assertEquals(listOf(found1, looking, found2), ArtistListResolver.shownRows(state))
        assertEquals(listOf(found1, looking, found2), ArtistListResolver.shownRows(state.copy(stalled = true, running = false)))
        assertEquals(rows, ArtistListResolver.shownRows(ArtistListResolver.State(rows = rows, done = true)))
    }
}
