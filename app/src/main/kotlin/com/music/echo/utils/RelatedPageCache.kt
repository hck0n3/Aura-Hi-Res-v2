package iad1tya.echo.music.utils

import com.music.innertube.YouTube
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.pages.RelatedPage
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Row 1205 (review 1): YouTube Music's «related» page of a seed song (`next` → its Related tab → `related`), read once per seed for
 * [TTL_MS] and at most [CONCURRENT] seeds at a time. Since the Related tab is found again (row 1205, e), an Inicio load asks for up to
 * ~13 of them in parallel; the foot of the pages asks for one. Only complete answers are kept (one with no Related tab included); a
 * failed read is asked again next time. Bounded to the [MAX_SEEDS] most recently used seeds.
 */
object RelatedPageCache {
    const val MAX_SEEDS = 64
    const val CONCURRENT = 2
    const val TTL_MS = 6L * 60 * 60 * 1000

    /** [endpoint]: the seed's Related tab (null: it has none); [page]: what it holds (null exactly when [endpoint] is null). */
    class Answer(val endpoint: BrowseEndpoint?, val page: RelatedPage?)

    private class Kept(val answer: Answer, val savedAt: Long)

    private val gate = Semaphore(CONCURRENT)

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
    suspend fun related(seedId: String): Answer? {
        cached(seedId)?.let { return it }
        return gate.withPermit {
            cached(seedId)?.let { return@withPermit it }
            val next = YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull() ?: return@withPermit null
            val endpoint = next.relatedEndpoint
            val page = if (endpoint == null) null else YouTube.related(endpoint).getOrNull() ?: return@withPermit null
            Answer(endpoint, page).also { put(seedId, it) }
        }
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
