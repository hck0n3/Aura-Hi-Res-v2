package iad1tya.echo.music.utils

import com.music.innertube.YouTube
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.RelatedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Row 1205 (review 1): YouTube Music's «related» page of a seed song (`next` → its Related tab → `related`), read once per seed for
 * [TTL_MS] and at most [CONCURRENT] seeds at a time. Since the Related tab is found again (row 1205, e), an Inicio load asks for up to
 * ~13 of them in parallel; the foot of the pages asks for one. Only complete answers are kept (one with no Related tab included); a
 * failed read is asked again next time. Bounded to the [MAX_SEEDS] most recently used seeds.
 *
 * Review 2: a seed already being read is not read twice: every caller waits on the same read ([shared]). With 6 permits Inicio's
 * ~13 reads of a cold load take about 3 rounds (fewer when shelves share a seed), not ~7 as with 2 (when «Similar a», under a 25 s
 * limit, could come out empty on a slow network), still a bounded burst rather than all at once as before this cache; a caller that
 * gives up does not cancel the read the others wait on.
 */
object RelatedPageCache {
    const val MAX_SEEDS = 64
    const val CONCURRENT = 6
    const val TTL_MS = 6L * 60 * 60 * 1000

    /** [endpoint]: the seed's Related tab (null: it has none); [page]: what it holds (null exactly when [endpoint] is null). */
    class Answer(val endpoint: BrowseEndpoint?, val page: RelatedPage?)

    private class Kept(val answer: Answer, val savedAt: Long)

    private val gate = Semaphore(CONCURRENT)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inFlight = HashMap<String, Deferred<Answer?>>()

    private val kept = object : LinkedHashMap<String, Kept>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>): Boolean = size > MAX_SEEDS
    }

    /** What this session already read for [seedId] (an entry from a clock that went back is expired). */
    @Synchronized
    fun cached(seedId: String, now: Long = System.currentTimeMillis()): Answer? {
        val k = kept[seedId] ?: return null
        if (now < k.savedAt || now - k.savedAt >= TTL_MS) {
            kept.remove(seedId)
            return null
        }
        return k.answer
    }

    @Synchronized
    fun put(seedId: String, answer: Answer, now: Long = System.currentTimeMillis()) {
        kept[seedId] = Kept(answer, now)
    }

    /** The related page of [seedId]; null when it could not be read (call off the main thread: it waits on the network). */
    suspend fun related(seedId: String): Answer? = shared(seedId) {
        val next = YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull() ?: return@shared null
        val endpoint = next.relatedEndpoint
        val page = if (endpoint == null) null else YouTube.related(endpoint).getOrNull() ?: return@shared null
        Answer(endpoint, page)
    }

    /**
     * [read] of [seedId] at most once at a time, under the [CONCURRENT] cap, shared by every caller that asks meanwhile; a non-null
     * answer is kept. Runs in this object's own scope, so one caller's cancellation never cancels the read for the rest.
     */
    internal suspend fun shared(seedId: String, read: suspend () -> Answer?): Answer? {
        cached(seedId)?.let { return it }
        val reading = synchronized(inFlight) {
            inFlight[seedId] ?: scope.async(start = CoroutineStart.LAZY) {
                try {
                    gate.withPermit { cached(seedId) ?: read()?.also { put(seedId, it) } }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                } finally {
                    // Before the answer reaches anyone: the next caller finds it kept, or (a failed read) reads again.
                    synchronized(inFlight) { inFlight.remove(seedId) }
                }
            }.also { inFlight[seedId] = it }
        }
        reading.start()
        return reading.await()
    }
}

/**
 * Row 1205 (review 1): the player asks YouTube Music for the related songs of what plays only while the library has none for it;
 * since the Related tab is found again, a song whose page has no related songs (or whose read failed) would be asked again on every
 * play. One try per song and day in this process, whatever the answer; bounded to the [MAX_SONGS] most recent songs.
 */
object RelatedLookupMemo {
    const val MAX_SONGS = 512
    const val PERIOD_MS = 24L * 60 * 60 * 1000

    private val triedAt = object : LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>): Boolean = size > MAX_SONGS
    }

    /** True (and remembered) when [songId] was not tried in the last [PERIOD_MS]; false otherwise. */
    @Synchronized
    fun firstToday(songId: String, now: Long = System.currentTimeMillis()): Boolean {
        val last = triedAt[songId]
        if (last != null && now >= last && now - last < PERIOD_MS) return false
        triedAt[songId] = now
        return true
    }
}

/**
 * Row 1205 (review 4): what a foot shelf showed of a related answer ([RelatedRelevance.footerItems]), kept for the [MAX_ENTRIES] most
 * recent ones. The foot item leaves composition when scrolled away; when it comes back with the same answer (the session cache's own
 * list) and the same page (the screen's [RelatedRelevance.FooterPage]), its first frame reads the result here instead of starting
 * empty or filtering again on the main thread. Keyed by the identity of the answer and of the page, so a lookup costs nothing.
 */
object RelatedShownMemo {
    const val MAX_ENTRIES = 16

    private class Key(val related: List<YTItem>, val page: RelatedRelevance.FooterPage, val excludeIds: Set<String>, val max: Int) {
        override fun equals(other: Any?): Boolean =
            other is Key && other.related === related && other.page === page && other.excludeIds == excludeIds && other.max == max

        override fun hashCode(): Int =
            ((System.identityHashCode(related) * 31 + System.identityHashCode(page)) * 31 + excludeIds.hashCode()) * 31 + max
    }

    private val shown = object : LinkedHashMap<Key, List<YTItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, List<YTItem>>): Boolean = size > MAX_ENTRIES
    }

    /** What was shown for exactly this answer and page; null: not worked out yet. */
    @Synchronized
    fun get(related: List<YTItem>, page: RelatedRelevance.FooterPage, excludeIds: Set<String>, max: Int): List<YTItem>? =
        shown[Key(related, page, excludeIds, max)]

    /** Works it out ([RelatedRelevance.footerItems], off the main thread) unless already kept, and keeps it. */
    fun filter(related: List<YTItem>, page: RelatedRelevance.FooterPage, excludeIds: Set<String>, max: Int): List<YTItem> {
        get(related, page, excludeIds, max)?.let { return it }
        // Row 1717: and the page's style filter ([RelatedRelevance.FooterPage.keep]).
        val result = RelatedRelevance.footerItems(related.filterNot { it.id in excludeIds }, page.anchors, max, page.keep)
        synchronized(this) { shown[Key(related, page, excludeIds, max)] = result }
        return result
    }
}
