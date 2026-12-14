package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import iad1tya.echo.music.utils.AppleMusicArtistPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/**
 * Row 1239 (review, rule 7): the «Aparece en» records the artist page left unmatched are looked up only as its «Ver todo» is scrolled,
 * a page at a time — never the whole backlog at once, never past a failure.
 */
class ArtistGuestBacklogTest {
    private fun guest(n: Int) = AppleMusicArtistPage.Album("g$n", "Colaboración $n", "Artista $n")
    private fun yt(n: Int) = AlbumItem(
        browseId = "MPREb_$n", playlistId = "OLAK_$n", title = "Colaboración $n", artists = listOf(Artist("Artista $n", null)), thumbnail = "",
    )

    @Test
    fun `one page is one batch, in the stores' order, and the answers are kept`() = runBlocking {
        val asked = Collections.synchronizedList(ArrayList<Int>())
        var kept = 0
        ArtistGuestBacklog.offer("UCa", (1..30).map(::guest), { album ->
            val n = album.appleId.drop(1).toInt()
            asked += n
            true to yt(n).takeIf { n % 2 == 0 }
        }, onAnswered = { kept++ })
        assertTrue(ArtistGuestBacklog.hasMore("UCa"))
        val first = ArtistGuestBacklog.next("UCa")
        assertEquals((1..ArtistGuestBacklog.BATCH).toList(), asked.sorted())
        assertEquals((2..ArtistGuestBacklog.BATCH step 2).map { "MPREb_$it" }, first.found.map { it.id })
        assertTrue(first.more)
        assertEquals(1, kept)
        ArtistGuestBacklog.next("UCa")
        val last = ArtistGuestBacklog.next("UCa")
        assertEquals("30 records, 3 pages", 30, asked.size)
        assertFalse("nothing left", last.more)
        assertFalse(ArtistGuestBacklog.hasMore("UCa"))
    }

    @Test
    fun `a failed search stops the page and its record stays for the next opening`() = runBlocking {
        var down = true
        val asked = Collections.synchronizedList(ArrayList<Int>())
        ArtistGuestBacklog.offer("UCb", (1..5).map(::guest), { album ->
            val n = album.appleId.drop(1).toInt()
            asked += n
            if (down && n == 3) false to null else true to yt(n)
        })
        val page = ArtistGuestBacklog.next("UCb")
        assertEquals(4, page.found.size)
        assertFalse("no more pages on this sighting", page.more)
        assertTrue("record 3 is still owed", ArtistGuestBacklog.hasMore("UCb"))
        down = false
        assertEquals(listOf("MPREb_3"), ArtistGuestBacklog.next("UCb").found.map { it.id })
        assertFalse(ArtistGuestBacklog.hasMore("UCb"))
    }

    @Test
    fun `pages that find nothing run at most a few in a row, then the list waits for another opening`() = runBlocking {
        val asked = Collections.synchronizedList(ArrayList<Int>())
        ArtistGuestBacklog.offer("UCc", (1..100).map(::guest), { album -> asked += album.appleId.drop(1).toInt(); true to null })
        val page = ArtistGuestBacklog.next("UCc")
        assertTrue(page.found.isEmpty())
        assertFalse(page.more)
        assertEquals(ArtistGuestBacklog.BATCH * ArtistGuestBacklog.MAX_EMPTY_BATCHES, asked.size)
        assertTrue(ArtistGuestBacklog.hasMore("UCc"))
        // An artist with nothing left is no backlog; an unknown one neither.
        ArtistGuestBacklog.offer("UCc", emptyList(), { true to null })
        assertFalse(ArtistGuestBacklog.hasMore("UCc"))
        assertFalse(ArtistGuestBacklog.next("UCzz").more)
    }

    @Test
    fun `third review - finds the list already shows count as nothing, a sighting searches a few batches at most`() = runBlocking {
        val asked = Collections.synchronizedList(ArrayList<Int>())
        // 388 records, every one found on YouTube Music but already in the list (a big artist's YouTube Music «Aparece en»).
        ArtistGuestBacklog.offer("UCf", (1..388).map(::guest), { album -> asked += album.appleId.drop(1).toInt(); true to yt(0) })
        val page = ArtistGuestBacklog.next("UCf", maxBatches = 1)
        assertEquals("one batch when one is left", ArtistGuestBacklog.BATCH, asked.size)
        assertEquals(1, page.batches)
        assertTrue(page.more)
        // The list's loop (ArtistItemsViewModel.loadGuestMore): it asks again with the batches it has left while nothing new is added.
        asked.clear()
        val shown = setOf(yt(0).id)
        var batches = 0
        var more = true
        while (batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES) {
            val next = ArtistGuestBacklog.next("UCf", ArtistGuestBacklog.MAX_EMPTY_BATCHES - batches)
            batches += next.batches
            val added = next.found.any { it.id !in shown }
            more = next.more && (added || batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES)
            if (added || !next.more) break
        }
        assertEquals("one sighting", ArtistGuestBacklog.BATCH * ArtistGuestBacklog.MAX_EMPTY_BATCHES, asked.size)
        assertFalse("then the list waits for another opening", more)
        assertTrue(ArtistGuestBacklog.hasMore("UCf"))
        // Never more than the cap, whatever a caller asks; nothing found: the batches it searched.
        asked.clear()
        ArtistGuestBacklog.offer("UCg", (1..100).map(::guest), { album -> asked += album.appleId.drop(1).toInt(); true to null })
        val empty = ArtistGuestBacklog.next("UCg", maxBatches = 50)
        assertEquals(ArtistGuestBacklog.MAX_EMPTY_BATCHES, empty.batches)
        assertEquals(ArtistGuestBacklog.BATCH * ArtistGuestBacklog.MAX_EMPTY_BATCHES, asked.size)
        assertEquals(0, ArtistGuestBacklog.next("UCzz").batches)
    }

    @Test
    fun `fifth review - a grid whose finds are turned away goes on with the batches left, then stops instead of stalling`() = runBlocking {
        val asked = Collections.synchronizedList(ArrayList<Int>())
        // Record 1 is his own co-lead single (turned away by the page's rule); record 20 is a real collaboration, in the second batch.
        ArtistGuestBacklog.offer("UCh", (1..100).map(::guest), { album ->
            val n = album.appleId.drop(1).toInt()
            asked += n
            true to yt(n).takeIf { n == 1 || n == 20 }
        })
        val own = yt(1).id
        val admits: (AlbumItem) -> Boolean = { it.id != own }
        val shown = listOf<com.music.innertube.models.YTItem>(yt(0))
        val first = ArtistGuestBacklog.next("UCh")
        assertTrue("the first page found only his own single", first.more && first.found.map { it.id } == listOf(own))
        val (items, more) = ArtistGuestBacklog.goOn("UCh", first, shown, admits, ArtistExtraSources::withAdditions)
        assertEquals("the real one is added, not his single", listOf(yt(0).id, yt(20).id), items.map { it.id })
        assertTrue("something new: the grid may ask again", more)
        assertEquals(2 * ArtistGuestBacklog.BATCH, asked.size)
        // Only turned-away finds: at most MAX_EMPTY_BATCHES batches in all, then no «more» — never a loading cell that adds nothing.
        asked.clear()
        ArtistGuestBacklog.offer("UCi", (1..100).map(::guest), { album -> asked += album.appleId.drop(1).toInt(); true to yt(1) })
        val firstOwn = ArtistGuestBacklog.next("UCi")
        val (same, again) = ArtistGuestBacklog.goOn("UCi", firstOwn, shown, admits, ArtistExtraSources::withAdditions)
        assertEquals(shown, same)
        assertFalse(again)
        assertEquals(ArtistGuestBacklog.BATCH * ArtistGuestBacklog.MAX_EMPTY_BATCHES, asked.size)
        assertTrue("the next opening goes on", ArtistGuestBacklog.hasMore("UCi"))
    }

    @Test
    fun `second review D1 - leaving the list mid-page loses no record, and a search that throws keeps its own`() = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val started = CompletableDeferred<Unit>()
        ArtistGuestBacklog.offer("UCd", (1..5).map(::guest), { album ->
            val n = album.appleId.drop(1).toInt()
            started.complete(Unit)
            if (n == 3) gate.await()
            true to yt(n)
        })
        // «Ver todo» left while record 3's search is still out: the page is cancelled before its answers are in.
        val leaving = launch { ArtistGuestBacklog.next("UCd") }
        started.await()
        repeat(5) { yield() }
        leaving.cancel()
        leaving.join()
        assertTrue("the page in flight is still owed", ArtistGuestBacklog.hasMore("UCd"))
        gate.complete(Unit)
        val page = ArtistGuestBacklog.next("UCd")
        assertEquals((1..5).map { "MPREb_$it" }, page.found.map { it.id }.sorted())
        assertFalse(ArtistGuestBacklog.hasMore("UCd"))

        // A search that throws (not a cancellation) is no answer: its record stays, the others leave.
        var broken = true
        ArtistGuestBacklog.offer("UCe", (1..4).map(::guest), { album ->
            val n = album.appleId.drop(1).toInt()
            if (broken && n == 2) throw IllegalStateException("search down")
            true to yt(n)
        })
        val first = ArtistGuestBacklog.next("UCe")
        assertEquals(3, first.found.size)
        assertFalse(first.more)
        assertTrue(ArtistGuestBacklog.hasMore("UCe"))
        broken = false
        assertEquals(listOf("MPREb_2"), ArtistGuestBacklog.next("UCe").found.map { it.id })
        assertFalse(ArtistGuestBacklog.hasMore("UCe"))
    }
}
