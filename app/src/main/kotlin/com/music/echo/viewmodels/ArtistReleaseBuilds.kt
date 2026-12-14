package iad1tya.echo.music.viewmodels

import android.content.Context
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Row 1288 (owner, point 16: «Álbumes que no están completos en YouTube Music: se mostrarán armados con las canciones encontradas una a
 * una»): the releases an artist's «Ver todo» lists looked for on YouTube Music and found nothing for — his own releases the completion
 * left out ([ownList]), and the «Aparece en» records row 1239 accepted as his that its matching answered «none» ([guestList]) — shown at
 * the end of the list as a tile built from their songs ([ArtistListResolver]), only as the list is scrolled to its end: [ArtistGuestBacklog.
 * BATCH] at a time, at most [ArtistGuestBacklog.MAX_EMPTY_BATCHES] batches with nothing new per sighting, as the «Aparece en» backlog.
 * Never asked by the artist page (rule 7). Each answer (the tile, or «none») is kept for the session and on the phone for a week
 * ([ArtistCompletedData.builtAnswers]), so a list opened again searches nothing again.
 */
internal object ArtistReleaseBuilds {
    /** The continuation a «Ver todo» list shows while it has releases left to build. */
    const val MORE = "aura_build_more"

    /** Songs of a release's store tracklist looked for, one at a time, before it is given up: the first one found shows it. */
    const val CHECK_TRACKS = 3

    private const val MAX_LISTS = 16

    // Review: the artists this process keeps answers for, bounded as [ArtistViewModel]'s guestKeys (cleared past it; the phone keeps them).
    private const val MAX_ARTISTS = 200

    private const val MAX_READ_FAILURES = 2

    /** One release to build: its list ([key]), its name and artist as the tile shows them, its cover (null: its first song's) and year. */
    data class Candidate(val key: ArtistLists.Key, val title: String, val author: String?, val artwork: String?, val year: Int?)

    /** One page: the tiles built, whether the list may ask for another, the batches it searched. */
    data class Page(val found: List<YTItem>, val more: Boolean, val batches: Int = 0)

    /**
     * One release's build: [answered] (its [tile]; null: none of its songs is on YouTube Music) or not; [unreadable]: its store tracklist
     * could not be read (review: it goes to the back of the list, and after [MAX_READ_FAILURES] it is left for the process).
     */
    data class Built(val answered: Boolean, val tile: YTItem?, val unreadable: Boolean = false)

    private class Entry(val artistId: String, val pending: ArrayDeque<Candidate>) {
        val lock = Mutex()
    }

    private val entries = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_LISTS
    }

    /** By list key ([ArtistLists.Key.value]): its answer — the tile, or null: none of its songs is on YouTube Music. */
    private class Answer(val tile: YTItem?)

    private val answers = ConcurrentHashMap<String, Answer>()

    /** By artist id: the keys answered this session ([answersOf]); and the artists whose kept answers were read. */
    private val answeredBy = ConcurrentHashMap<String, Set<String>>()
    private val restored: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** By list key: the times its store tracklist could not be read this process ([Built.unreadable]). */
    private val readFailures = ConcurrentHashMap<String, Int>()

    /** Review: past [MAX_ARTISTS] artists, this process's answers are forgotten — read again from the phone ([firstRead]). */
    private fun bound(artistId: String) {
        synchronized(answeredBy) {
            if ((answeredBy.size >= MAX_ARTISTS && !answeredBy.containsKey(artistId)) || (restored.size >= MAX_ARTISTS && artistId !in restored)) {
                answers.clear()
                answeredBy.clear()
                restored.clear()
                readFailures.clear()
            }
        }
    }

    fun ownList(artistId: String, browseId: String): String = "$artistId:$browseId"

    fun guestList(artistId: String): String = "guest:$artistId"

    /** [listId]'s releases to build, in order; replaces an earlier offer of it. */
    fun offer(listId: String, artistId: String, candidates: List<Candidate>) {
        synchronized(entries) {
            val pending = candidates.distinctBy { it.key.value }
            if (pending.isEmpty()) entries.remove(listId) else entries[listId] = Entry(artistId, ArrayDeque(pending))
        }
    }

    fun offered(listId: String): Boolean = synchronized(entries) { entries.containsKey(listId) }

    fun hasMore(listId: String): Boolean {
        val entry = synchronized(entries) { entries[listId] } ?: return false
        return synchronized(entry.pending) { entry.pending.isNotEmpty() }
    }

    /** [artistId]'s answers of this session, by list key (null: none). */
    fun answersOf(artistId: String): Map<String, YTItem?> =
        answeredBy[artistId].orEmpty().mapNotNull { key -> answers[key]?.let { key to it.tile } }.toMap()

    /** Answers kept on the phone ([ArtistCompletedData.builtAnswers]): an answer this session already has wins. */
    fun restore(answers: Map<String, ArtistCompletedData.GuestAnswer>) {
        for ((key, answer) in answers) this.answers.putIfAbsent(key, Answer(answer.match))
    }

    /**
     * The next page of [listId]: [ArtistGuestBacklog.BATCH] releases at a time (built together, each under the shared search limit) until
     * one page built something, [maxBatches] (at most [ArtistGuestBacklog.MAX_EMPTY_BATCHES]) found nothing, or a build went unanswered
     * (that release stays for later). A release leaves the list only once answered. [build]: one release's answer ([Built]). Review: a
     * release answered before (this session, or kept on the phone) is shown from its answer at once — never built, never counted as a
     * batch; one whose tracklist could not be read goes to the back of the list (not again in this page), and is left for the process
     * after [MAX_READ_FAILURES] — counted only when another of its batch answered (the network did; second review: offline, nobody
     * watching, every read «fails», so a batch with no answer stops the page and counts nothing). [onAnswered] gets the artist's
     * answers as they stand then (this page's included), never read again after a [bound].
     */
    suspend fun next(
        listId: String,
        maxBatches: Int = ArtistGuestBacklog.MAX_EMPTY_BATCHES,
        onAnswered: (artistId: String, answers: Map<String, YTItem?>) -> Unit = { _, _ -> },
        build: suspend (Candidate) -> Built,
    ): Page {
        val entry = synchronized(entries) { entries[listId] } ?: return Page(emptyList(), more = false)
        val cap = minOf(maxBatches, ArtistGuestBacklog.MAX_EMPTY_BATCHES)
        return entry.lock.withLock {
            val found = ArrayList<YTItem>()
            synchronized(entry.pending) {
                // Second review: one look at the answers — a [bound] meanwhile never takes a release out without its tile.
                val known = entry.pending.mapNotNull { candidate -> answers[candidate.key.value]?.let { candidate to it } }
                val given = entry.pending.filter { (readFailures[it.key.value] ?: 0) >= MAX_READ_FAILURES }
                entry.pending.removeAll((known.map { it.first } + given).toSet())
                known.mapNotNullTo(found) { it.second.tile }
            }
            val pageAnswers = java.util.Collections.synchronizedMap(HashMap<String, YTItem?>())
            val tried = HashSet<String>()
            var failed = false
            var answered = false
            var batches = 0
            while (found.isEmpty() && !failed && batches < cap) {
                val batch = synchronized(entry.pending) { entry.pending.filter { it.key.value !in tried }.take(ArtistGuestBacklog.BATCH) }
                if (batch.isEmpty()) break
                batches++
                batch.mapTo(tried) { it.key.value }
                val results = coroutineScope {
                    batch.map { candidate ->
                        async {
                            answers[candidate.key.value]?.let { return@async Built(true, it.tile) }
                            val result = try {
                                build(candidate)
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                Built(false, null)
                            }
                            if (result.answered) {
                                bound(entry.artistId)
                                answers[candidate.key.value] = Answer(result.tile)
                                answeredBy.merge(entry.artistId, setOf(candidate.key.value)) { old, new -> old + new }
                                pageAnswers[candidate.key.value] = result.tile
                                answered = true
                            }
                            result
                        }
                    }.awaitAll()
                }
                val done = batch.filterIndexedTo(HashSet()) { index, _ -> results[index].answered }
                // Second review: an unread tracklist counts only when the network answered another release of the batch.
                val unreadable = if (done.isEmpty()) emptyList() else batch.filterIndexed { index, _ -> !results[index].answered && results[index].unreadable }
                synchronized(entry.pending) {
                    entry.pending.removeAll { it in done || it in unreadable }
                    unreadable.filter { (readFailures.merge(it.key.value, 1) { a, b -> a + b } ?: 0) < MAX_READ_FAILURES }.forEach(entry.pending::addLast)
                }
                if (done.size + unreadable.size < batch.size) failed = true
                results.mapNotNullTo(found) { it.tile }
            }
            if (answered) runCatching { onAnswered(entry.artistId, answersOf(entry.artistId) + synchronized(pageAnswers) { HashMap(pageAnswers) }) }
            val left = synchronized(entry.pending) { entry.pending.isNotEmpty() }
            Page(found.distinctBy { it.id }, more = left && !failed && found.isNotEmpty(), batches = batches)
        }
    }

    /** Whether [artistId]'s answers kept on the phone still have to be read ([restore]); true once per artist and process. */
    fun firstRead(artistId: String): Boolean {
        bound(artistId)
        return restored.add(artistId)
    }

    /**
     * Row 1288: [candidate] built from its songs — the first [CHECK_TRACKS] of its store tracklist looked for one at a time with official
     * songs, stopping at the first one found; none: those same tracks once with users' uploads (the owner's order: official, then
     * uploads). Answered with the tile when one is on YouTube Music, with none when every track looked for answered and none is; not
     * answered when the store or a search did not answer (asked again later; review: also a search of the uploads pass —
     * [ArtistListResolver.unanswered]). The searches go under [ArtistListResolver]'s shared limit.
     */
    suspend fun build(context: Context, candidate: Candidate): Built {
        val key = candidate.key
        ArtistListResolver.register(key, candidate.title)
        ArtistListResolver.registerCover(key, candidate.artwork)
        fun tile(state: ArtistListResolver.State): YTItem =
            ArtistLists.tile(key, candidate.title, candidate.author, candidate.artwork ?: state.songs.first().thumbnail, candidate.year?.toString())
        for (upTo in 1..CHECK_TRACKS) {
            withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(false)) {
                ArtistListResolver.load(context, key, upTo, background = true)
            }
            val state = ArtistListResolver.state(key).value
            if (state.failed) return Built(false, null, unreadable = true)
            if (state.stalled) return Built(false, null)
            if (state.songs.isNotEmpty()) return Built(true, tile(state))
            if (state.rows.size < minOf(upTo, state.total ?: upTo)) return Built(false, null)
            if (state.total != null && upTo >= state.total) break
        }
        withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(true, lastResort = true)) {
            ArtistListResolver.load(context, key, CHECK_TRACKS, background = true)
        }
        val state = ArtistListResolver.state(key).value
        if (state.failed || state.stalled || ArtistListResolver.unanswered(key, CHECK_TRACKS)) return Built(false, null)
        if (state.songs.isNotEmpty()) return Built(true, tile(state))
        return Built(state.rows.size >= minOf(CHECK_TRACKS, state.total ?: CHECK_TRACKS), null)
    }

    /** The list a release of [appleId] (Apple's, or `sp:` Spotify's, `dz:` Deezer's) of the Apple [store] is built from. */
    fun keyOf(appleId: String, store: String): ArtistLists.Key? = when {
        appleId.startsWith(ArtistExtraSources.SPOTIFY_ID_PREFIX) -> ArtistLists.spotifyReleaseKey(appleId.removePrefix(ArtistExtraSources.SPOTIFY_ID_PREFIX))
        appleId.startsWith(ArtistExtraSources.DEEZER_ID_PREFIX) -> ArtistLists.deezerReleaseKey(appleId.removePrefix(ArtistExtraSources.DEEZER_ID_PREFIX))
        else -> ArtistLists.appleKey(ArtistLists.Kind.APPLE_RELEASE, store, appleId)
    }
}
