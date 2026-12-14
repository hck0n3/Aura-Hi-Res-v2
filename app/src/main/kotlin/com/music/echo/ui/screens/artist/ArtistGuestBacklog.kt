package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.utils.AppleMusicArtistPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Row 1239 (review, rule 7): the stores' «Aparece en» records an artist page left unmatched — past [ArtistExtraSources.APPEARS_PAGE_BUDGET]
 * and with no answer yet — matched only when its «Ver todo» is scrolled to the end: [BATCH] at a time, in the stores' order. Kept per
 * artist for the process (the page offers it on each pass; nothing here holds a page or a screen). Pure, for JVM tests.
 */
object ArtistGuestBacklog {
    /** The continuation an «Aparece en» «Ver todo» shows while the backlog of its artist has records left. */
    const val MORE = "aura_guest_more"

    /** Records looked up per page of the «Ver todo» (an answer kept costs no search). Reviewer's value, not measured. */
    const val BATCH = 12

    /** Pages in a row that found nothing after which one end-of-list sighting stops (the next opening of the list goes on). */
    const val MAX_EMPTY_BATCHES = 3

    private const val MAX_ARTISTS = 16

    /**
     * One page of the backlog: the records [found] on YouTube Music, and whether this list may ask for another. Third review: [batches],
     * the batches it searched.
     */
    data class Page(val found: List<AlbumItem>, val more: Boolean, val batches: Int = 0)

    /**
     * [match]: one record's answer (whether it was answered, its album) — a search that failed is no answer; [onAnswered]: after a page
     * that answered something (the answers are kept on the phone).
     */
    private class Entry(
        val pending: ArrayDeque<AppleMusicArtistPage.Album>,
        val match: suspend (AppleMusicArtistPage.Album) -> Pair<Boolean, AlbumItem?>,
        val onAnswered: () -> Unit,
    ) {
        val lock = Mutex()
    }

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_ARTISTS
    }

    /** The artist page's latest view of what is left ([pending]: unanswered, in the stores' order); replaces the earlier one. */
    fun offer(
        artistId: String,
        pending: List<AppleMusicArtistPage.Album>,
        match: suspend (AppleMusicArtistPage.Album) -> Pair<Boolean, AlbumItem?>,
        onAnswered: () -> Unit = {},
    ) {
        synchronized(entries) {
            if (pending.isEmpty()) entries.remove(artistId) else entries[artistId] = Entry(ArrayDeque(pending), match, onAnswered)
        }
    }

    fun hasMore(artistId: String): Boolean {
        val entry = synchronized(entries) { entries[artistId] } ?: return false
        return synchronized(entry.pending) { entry.pending.isNotEmpty() }
    }

    /**
     * The next page of [artistId]'s backlog: [BATCH] records at a time (searched together, each under the matcher's own limit) until one
     * page finds something, [maxBatches] (at most [MAX_EMPTY_BATCHES]) pages found nothing, or a search failed (that record stays for
     * later). [Page.more] only when records are left and this page found something. Second review (D1): a record leaves the backlog only
     * once answered — the «Ver todo» left mid-page (cancelled) loses none. Third review (rule 7): a list that asks again because what was
     * found was already in it passes the batches it has left ([maxBatches]), so one end-of-list sighting searches at most
     * [MAX_EMPTY_BATCHES] batches with nothing new: an end of list still in sight never runs the whole backlog on its own.
     */
    suspend fun next(artistId: String, maxBatches: Int = MAX_EMPTY_BATCHES): Page {
        val entry = synchronized(entries) { entries[artistId] } ?: return Page(emptyList(), more = false)
        val cap = minOf(maxBatches, MAX_EMPTY_BATCHES)
        return entry.lock.withLock {
            val found = ArrayList<AlbumItem>()
            var failed = false
            var answered = false
            var batches = 0
            while (found.isEmpty() && !failed && batches < cap) {
                val batch = synchronized(entry.pending) { entry.pending.take(BATCH) }
                if (batch.isEmpty()) break
                batches++
                val answers = coroutineScope {
                    batch.map { album ->
                        async {
                            try {
                                entry.match(album)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                false to null
                            }
                        }
                    }.awaitAll()
                }
                val done = batch.filterIndexedTo(HashSet()) { index, _ -> answers[index].first }
                synchronized(entry.pending) { entry.pending.removeAll { it in done } }
                if (done.size < batch.size) failed = true
                if (done.isNotEmpty()) answered = true
                answers.mapNotNullTo(found) { it.second }
            }
            if (answered) runCatching { entry.onAnswered() }
            val left = synchronized(entry.pending) { entry.pending.isNotEmpty() }
            Page(found.distinctBy { it.id }, more = left && !failed && found.isNotEmpty(), batches = batches)
        }
    }

    /**
     * Row 1239 (fifth review, rule 7): one end-of-list sighting of a list that took [first] — [items] with what it found that the list
     * [admits] ([add]: how it adds them). While nothing new was added and the backlog has more, the next page with the batches left, up
     * to [MAX_EMPTY_BATCHES] in all ([first]'s included). The items, and whether the list may ask again: after something new, or with
     * batches left — never a «more» that adds nothing while its end stays in sight.
     */
    suspend fun goOn(
        artistId: String,
        first: Page,
        items: List<YTItem>,
        admits: (AlbumItem) -> Boolean,
        add: (List<YTItem>, List<AlbumItem>) -> List<YTItem>,
    ): Pair<List<YTItem>, Boolean> {
        var page = first
        var batches = first.batches
        var out = add(items, first.found.filter(admits))
        while (out.size == items.size && page.more && batches < MAX_EMPTY_BATCHES) {
            page = next(artistId, MAX_EMPTY_BATCHES - batches)
            batches += page.batches
            out = add(out, page.found.filter(admits))
        }
        return out to (page.more && (out.size > items.size || batches < MAX_EMPTY_BATCHES))
    }
}
