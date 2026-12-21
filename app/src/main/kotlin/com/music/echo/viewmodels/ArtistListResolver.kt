package iad1tya.echo.music.viewmodels

import android.content.Context
import com.music.innertube.models.SongItem
import iad1tya.echo.music.spotify.Spotify
import iad1tya.echo.music.spotify.models.SpotifySimpleAlbum
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.spotifyimport.SpotifyImportRepository
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.AppleMusicArtistPage
import iad1tya.echo.music.utils.CompletedDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owner 2026-12-03, round 2: «la playlist "This Is" trata de precargarla en segundo plano para que cuando el usuario la toque pueda entrar
 * más rápido, y que cuando entre no empiece a reproducir». Then: «verifica que todo el contenido lo cargue bien a toda costa», «si
 * entramos a ellas y todavía no hay nada, tiene que seguirlas cargando gradualmente hasta que muestre todo igual de donde lo está
 * sacando» and «lo más rápido posible». The songs of an artist-page list ([ArtistLists.Key]: a Spotify playlist or release, an Apple
 * playlist or release) matched on YouTube Music with the strict matching ([SpotifyImportRepository.matchListTrack]).
 *
 * Every track of the source is read (page after page) and looked for, in the source's order: a row per track, the YouTube Music song, or
 * the track shown as unavailable when it is not there ([State.rows]). A search that went unanswered is asked again after a pause that
 * grows, never counted as a miss; after [MAX_PAUSES] pauses in a row with no answer the list stops ([State.stalled]) until it is
 * opened again. Matches are kept ([ListMatchCache]) so a track already found costs nothing. One run per list at a time; a run that is
 * cancelled keeps what it found and the next one goes on from there. A list the user opens runs in this object's own scope ([open]): it
 * goes on when the screen is left. Logs carry the list id and counts only (AGENTS rule 4).
 */
object ArtistListResolver {

    /** «This Is» lists and the artist page's other lists have no cap any more; this is the «everything» of [load]. */
    const val ALL = Int.MAX_VALUE

    /** Songs matched ahead of a tap for every list of the artist page (the first screenful), before any list is completed. */
    const val PRELOAD_TRACKS = 10

    /** The artist's Apple playlists the page preloads to the end, the first in the shelf's order (the shelf's old cap); the rest: [PRELOAD_REST]. */
    const val PRELOAD_FULL_PLAYLISTS = 6

    /**
     * How far the artist page preloads its other lists — the Apple playlists past [PRELOAD_FULL_PLAYLISTS] and the lists of other
     * curators that include the artist («Se incluye en»): their first screenful; the rest loads when one is opened (battery and heat,
     * AGENTS rule 7). [ALL] preloads them to the end, like the artist's own lists.
     */
    const val PRELOAD_REST = PRELOAD_TRACKS

    /** YouTube Music searches the artist page's matching runs at a time, for every artist page and list together. */
    const val BACKGROUND_SEARCHES = 3

    /**
     * The ONE limit of every YouTube Music search an artist page or its lists start — Apple's shelves, a release built from its songs,
     * the popular songs' order, the preloads and a list the user opens — so they never burst into the YouTube limiter that also slows
     * the resolution of the song playing (see SpotifyImportRepository's MAX_CONCURRENT_MATCHES). A list on screen goes first.
     */
    private val gate = ListSearchGate(BACKGROUND_SEARCHES)
    val backgroundSearches: Semaphore = gate.background

    /** Songs looked for at a time within one list (in order, so its first rows come first); the gate decides how many really run. */
    private const val WINDOW = 6

    /** Spotify playlist page read at a time. */
    private const val PAGE = 100

    /** Spotify album page read at a time. */
    private const val ALBUM_PAGE = 50

    /**
     * Whether the source has been read whole once [rawRead] entries came: an Apple source comes [whole]; a Spotify one is read to the end
     * once a page came back empty or the [total] it reports was reached. Review fix: with no total reported, only an empty page ends it
     * (a shorter page is no proof: Spotify drops unavailable items from a page), or [UNREPORTED_TOTAL_CAP] entries read — the guard
     * against a server that ignores the offset and answers the same page forever.
     */
    internal fun sourceComplete(whole: Boolean, pageRaw: Int, rawRead: Int, total: Int): Boolean =
        whole || pageRaw == 0 || if (total > 0) rawRead >= total else rawRead >= UNREPORTED_TOTAL_CAP

    /** See [sourceComplete]. */
    internal const val UNREPORTED_TOTAL_CAP = 10_000

    /**
     * Owner 2026-12-05: «sigue sin mostrarme nada». A source read to its end ([complete]) with no track at all ([tracks]) was not read:
     * it is asked again (the retries, then «Reintentar») instead of leaving a list that is done and empty for good.
     */
    internal fun readFailed(complete: Boolean, tracks: Int): Boolean = complete && tracks == 0

    /**
     * Owner 2026-12-05: a general failure must never hide a whole list (registry row 327). Whether the missing rows of a list with these
     * [rows] may settle ([State.settledMissing]): only once a song of it was found. Until then they stay on screen and no «missing»
     * verdict is kept ([unsettle]).
     */
    internal fun maySettle(rows: List<SongItem?>): Boolean = rows.any { it != null && !isMissingRow(it) }

    /** Pauses after an unanswered search, in seconds; past the last one the list waits for the next opening. */
    private val PAUSES_S = longArrayOf(5, 15, 30, 60, 120, 240)
    private val MAX_PAUSES = PAUSES_S.size

    /** Pauses a list on screen waits for its source to answer at all before it shows «Reintentar». */
    private const val SOURCE_RETRIES = 2

    private const val MISSING_PREFIX = "aura_list_missing~"

    /**
     * [rows]: one per track looked for so far, in the source's order — the YouTube Music song, or the track as an unavailable song
     * ([SongItem.unavailable], id [isMissingRow]) when it is not there. [songs]: the songs found. [total]: tracks on the source, once
     * read. [done] once every track was looked for; [failed] when the source could not be read at all; [stalled] when the searches
     * stopped being answered (the next opening goes on). [running] while a run of the list holds it (reading or searching).
     * [settledMissing]: the ids of the missing rows whose search settled ([shownRows]). [pending]: a track of the source has no row yet.
     * [retrying]: the run's last read or search went unanswered and it waits to ask again ([pause]), until its next answer.
     */
    data class State(
        val rows: List<SongItem> = emptyList(),
        val total: Int? = null,
        val done: Boolean = false,
        val failed: Boolean = false,
        val stalled: Boolean = false,
        val running: Boolean = false,
        val settledMissing: Set<String> = emptySet(),
        val pending: Boolean = false,
        val retrying: Boolean = false,
    ) {
        val songs: List<SongItem> get() = rows.filterNot { isMissingRow(it) }
    }

    fun isMissingRow(item: SongItem): Boolean = item.unavailable && item.id.startsWith(MISSING_PREFIX)

    /**
     * Owner 2026-12-04: «una vez que no se encontraron todos los resultados por todos los medios posibles, eliminas las que no están
     * disponibles y solo dejas las que se puedan escuchar». The rows a list screen shows of [state], in the source's order: without the
     * missing ones whose search settled ([State.settledMissing]) — also while the list is checked again, so nothing moves — and with a
     * missing one still looked for dimmed (it may still be found). The rows kept on the phone are not changed.
     */
    fun shownRows(state: State): List<SongItem> = state.rows.filterNot { it.id in state.settledMissing }

    private class Entry {
        val state = MutableStateFlow(State())
        val mutex = Mutex()

        /** The source's tracks read so far; [sourceRead] once all were. [rawRead]: source entries read (songs or not). */
        var tracks = ArrayList<SpotifyTrack>()
        var rawRead = 0
        var total: Int? = null
        var sourceRead = false

        /** Per track of [tracks]: its row once looked for (found or missing), null while not. */
        var results = ArrayList<SongItem?>()

        /** Indexes of [results] shown as missing that are looked for once more (the user opened the list again); the row stays meanwhile. */
        var recheck = HashSet<Int>()

        /** Keys ([ListMatchCache.keyOf]) of the tracks whose search settled as missing ([State.settledMissing]); «Reintentar» forgets them. */
        var settled = HashSet<String>()

        /**
         * Keys of the tracks found missing by a search with users' uploads allowed; a release's is [settled] once its playlist was
         * looked at too ([fillFromPlaylist]).
         */
        var searched = HashSet<String>()

        /** Keys of the missing tracks a release's playlist fill looked at (answered, or it cannot run) and did not find. */
        var covered = HashSet<String>()

        /** While a release's official pass runs ahead of its uploads pass: its end is not the list's (no LIST_DONE line). */
        var holdDone = false

        /** Songs [moreWays] found, by way: the artist's songs, a source album, a playlist, one more search (LIST_DONE's counts). */
        var ways = IntArray(4)

        /** The tracks came from the playlist's public embed page ([embedPage]), not from Spotify's own answer. */
        var fromEmbed = false

        /** When the source was last read whole (wall clock, 0: never); whether the disk copy was looked for; what was last written there. */
        var checkedAtMs = 0L
        var restoreTried = false
        var savedSignature = 0

        /** When a check of the source last went unanswered (wall clock, 0: never): counted by [checkDue], never kept on the phone. */
        var checkFailedAtMs = 0L

        @Volatile var userJob: Job? = null

        /** List screens showing this list now ([setShown]); one kept in the back stack still collects [state] but is not counted. */
        val shown = AtomicInteger(0)

        fun watched(): Boolean = shown.get() > 0

        /** A list being matched, or held by a screen (also in the back stack), is never dropped. */
        fun inUse(): Boolean = mutex.isLocked || watched() || state.subscriptionCount.value > 0 || userJob?.isActive == true

        fun reset() {
            tracks = ArrayList()
            rawRead = 0
            total = null
            sourceRead = false
            results = ArrayList()
            recheck = HashSet()
            settled = HashSet()
            searched = HashSet()
            covered = HashSet()
            ways = IntArray(4)
            fromEmbed = false
            checkedAtMs = 0L
            restoreTried = false
        }
    }

    /**
     * Lists kept at most (owner 2026-12-03, after an OutOfMemoryError: one entry per list for the whole process). Past it, the least
     * recently used lists not in use ([Entry.inUse]) are dropped; one opened again is read again, its matches from [matches].
     */
    private const val MAX_LISTS = 32

    /** In access order; every access under its own lock. */
    private val entries = LinkedHashMap<String, Entry>(16, 0.75f, true)
    private val titles = ConcurrentHashMap<String, String>()
    private val pageUrls = ConcurrentHashMap<String, String>()
    private val releases = ConcurrentHashMap<String, AppleMusicArtistPage.Release>()

    /** A release list's title as its source gives it ([ReleasePlaylistFill]); and the release lists already completed from a playlist. */
    private val releaseTitles = ConcurrentHashMap<String, String>()
    private val playlistFillTried: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The lists [moreWays] already ran for in this process; and how many artists, source albums and tracks it asks for per list (rule 7). */
    private val moreWaysTried: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private const val WAYS_ARTISTS = 2
    private const val WAYS_ALBUMS = 6
    private const val WAYS_TRACKS = 30
    private val spotifyReleases = ConcurrentHashMap<String, SpotifyReleaseRead>()
    private val deezerReleases = ConcurrentHashMap<String, List<AppleMusicArtistPage.Track>>()
    private const val SPOTIFY_RELEASE_MAX = 100
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var matchCache: ListMatchCache? = null

    /** The matches are written at most once every [SAVE_EVERY_MS] (the whole file each time): the first change after a write asks for the next. */
    private const val SAVE_EVERY_MS = 12_000L
    private val savePending = AtomicBoolean(false)

    private fun saveLater(cache: ListMatchCache) {
        if (!savePending.compareAndSet(false, true)) return
        scope.launch {
            delay(SAVE_EVERY_MS)
            savePending.set(false)
            cache.flush()
        }
    }

    private fun matches(context: Context): ListMatchCache =
        matchCache ?: synchronized(this) {
            matchCache ?: ListMatchCache(File(context.applicationContext.noBackupFilesDir, "artist_list_matches.tsv")).also { matchCache = it }
        }

    /**
     * Owner 2026-12-04 (approved plan): a list loaded whole is kept on the phone ([CompletedDataStore], [ListSnapshot]) and shown from
     * there at once; its source is read again at most once every [CHECK_EVERY_MS] (and on «Reintentar») and only the difference is
     * looked for ([refresh]).
     */
    private const val CHECK_EVERY_MS = 24 * 60 * 60_000L

    private fun store(context: Context) = CompletedDataStore.shared(context.applicationContext.noBackupFilesDir)

    private fun fileOf(key: ArtistLists.Key) = "list~${key.value}"

    private fun entry(key: ArtistLists.Key): Entry = synchronized(entries) {
        entries[key.value] ?: Entry().also { created ->
            entries[key.value] = created
            val oldestFirst = entries.entries.iterator()
            while (entries.size > MAX_LISTS && oldestFirst.hasNext()) {
                val next = oldestFirst.next()
                if (next.value !== created && !next.value.inUse()) oldestFirst.remove()
            }
        }
    }

    /**
     * Memory pressure (`App.onTrimMemory`): the lists not in use go. [writeMatches] (the app is in the background, may be killed next):
     * the matches are written now — not while the app runs short of memory in the foreground, when a whole-file write would add to it.
     */
    fun trimMemory(writeMatches: Boolean) {
        synchronized(entries) { entries.values.removeAll { !it.inUse() } }
        if (writeMatches) matchCache?.let { cache -> scope.launch { cache.flush() } }
    }

    /** Remembers the [title] its screen shows and, for an Apple playlist, the page [url] its songs are read from. */
    fun register(key: ArtistLists.Key, title: String, url: String? = null) {
        if (title.isNotBlank()) titles[key.value] = title
        if (url != null) pageUrls[key.value] = url
    }

    fun titleOf(key: ArtistLists.Key): String? = titles[key.value]

    private val covers = ConcurrentHashMap<String, String>()

    /** Remembers the image the list was opened from (its tile or shelf card), for its screen's cover; a blank one is not kept. */
    fun registerCover(key: ArtistLists.Key, cover: String?) {
        if (!cover.isNullOrBlank()) covers[key.value] = cover
    }

    fun coverOf(key: ArtistLists.Key): String? = covers[key.value]

    fun state(key: ArtistLists.Key): StateFlow<State> = entry(key).state

    /**
     * Row 1288 (review): whether one of [key]'s first [upTo] tracks its last run looked for again went unanswered — a throttled search
     * keeps the track's earlier row (and [State.rows] its size), so only this tells it from «answered: missing».
     */
    fun unanswered(key: ArtistLists.Key, upTo: Int): Boolean = entry(key).let { entry -> synchronized(entry) { entry.recheck.any { it < upTo } } }

    /**
     * A list screen showing [key] became visible ([shown], its ON_START) or stopped being so (ON_STOP, or it went away): only a list
     * some screen shows searches at the front of the [gate]. Every call with true is matched by one with false.
     */
    fun setShown(key: ArtistLists.Key, shown: Boolean) {
        val counter = entry(key).shown
        if (shown) counter.incrementAndGet() else counter.updateAndGet { maxOf(0, it - 1) }
    }

    /**
     * The Apple release [key] (an [ArtistLists.Kind.APPLE_RELEASE]): its date and songs from one iTunes lookup, kept for the session once
     * it answered with songs. Null when the lookup failed.
     */
    suspend fun appleRelease(key: ArtistLists.Key): AppleMusicArtistPage.Release? {
        releases[key.value]?.let { return it }
        val release = AppleMusicArtistPage.lookupRelease(key.id, key.store) ?: return null
        if (release.tracks.isNotEmpty()) releases[key.value] = release
        return release
    }

    /**
     * Owner 2026-12-03, round 7: the songs of the Spotify release [key] (a [ArtistLists.Kind.SPOTIFY_RELEASE]: one only Spotify lists),
     * as an Apple release's read — what a playlist of it is compared with. Kept for the session once it answered with songs; null when
     * Spotify did not answer. At most [SPOTIFY_RELEASE_MAX] songs (two reads); the list's own first read takes them from here
     * ([readMore]: review fix, one album read, not two).
     */
    suspend fun spotifyRelease(context: Context, key: ArtistLists.Key): List<AppleMusicArtistPage.Track>? {
        val read = readSpotifyRelease(context, key) ?: return null
        return read.tracks.filterNotNull().map { track ->
            AppleMusicArtistPage.Track(track.name, track.artists.map { it.name }, read.albumName, track.durationMs.toLong().takeIf { it > 0 })
        }
    }

    /**
     * [key]'s Spotify album read whole: every item, a blank or local one as null (review fix: paged by the RAW count Spotify gave, not by
     * the songs kept — the next page was asked from the wrong place), [SpotifyReleaseRead.complete] when no page is left.
     */
    private suspend fun readSpotifyRelease(context: Context, key: ArtistLists.Key): SpotifyReleaseRead? {
        spotifyReleases[key.value]?.let { return it }
        val raw = ArrayList<SpotifyTrack?>()
        var total = 0
        var albumName: String? = null
        // Review fix: with no total reported, only an empty page ends the album (as [sourceComplete]) — not its first page.
        var ended = false
        while (raw.size < SPOTIFY_RELEASE_MAX) {
            val offset = raw.size
            val album = spotifyRead(context, key, "release_tracks", offset) { Spotify.album(key.id, offset = offset, limit = ALBUM_PAGE) } ?: return null
            val page = album.tracks?.items.orEmpty()
            total = album.tracks?.total ?: 0
            albumName = album.name.takeIf { it.isNotBlank() }
            albumName?.let { releaseTitles[key.value] = it }
            // Owner 2026-12-21: an album's songs carry no album of their own; the release's name tells a live one ([SpotifyTrackMatcher.liveTitle]).
            page.mapTo(raw) { track -> track.takeIf { it.name.isNotBlank() && !it.isLocal }?.let { compact(it.withAlbum(albumName)) } }
            ended = page.isEmpty() || (total > 0 && raw.size >= total)
            if (ended) break
        }
        val read = SpotifyReleaseRead(raw, albumName, complete = ended)
        if (raw.any { it != null }) spotifyReleases[key.value] = read
        return read
    }

    private class SpotifyReleaseRead(val tracks: List<SpotifyTrack?>, val albumName: String?, val complete: Boolean)

    /**
     * Owner 2026-12-08: the songs of the Deezer release [key] (a [ArtistLists.Kind.DEEZER_RELEASE]: one only Deezer lists), each on
     * [albumName], as an Apple release's read. Kept for the session once it answered with songs; null when Deezer did not answer.
     */
    suspend fun deezerRelease(key: ArtistLists.Key, albumName: String?): List<AppleMusicArtistPage.Track>? {
        deezerReleases[key.value]?.let { return it }
        val tracks = iad1tya.echo.music.utils.DeezerDiscography.albumTracks(key.id, albumName) ?: return null
        if (tracks.isNotEmpty()) deezerReleases[key.value] = tracks
        return tracks
    }

    /**
     * The user opened [key]: the whole list is read and matched in this object's scope, so it goes on while the screen is away and the
     * same run is found when it comes back. [fresh] («Reintentar»): read again from the source, the misses looked for again (the
     * matches found stay in [ListMatchCache]). [recheck] (the screen opened): the tracks the list shows as missing whose mark expired
     * ([ListMatchCache.MISSING_FOR_MS]) are looked for once more, their rows kept meanwhile. [force] («Reintentar» at the end of a list
     * with nothing running): every track without a match — shown as missing, or not answered yet — is looked for again, the rows found
     * and their order staying; then (owner 2026-12-04) the source is read again and only its difference is applied ([refresh]). Another
     * call while a run is going on changes nothing, unless [fresh].
     */
    fun open(context: Context, key: ArtistLists.Key, fresh: Boolean = false, recheck: Boolean = false, force: Boolean = false) {
        val entry = entry(key)
        synchronized(entry) {
            if (!fresh && entry.userJob?.isActive == true) return
            val now = entry.state.value
            Timber.tag("ArtistLists").i(
                "LIST_OPEN key=%s mode=%s rows=%d done=%s failed=%s stalled=%s busy=%s",
                key.value,
                if (fresh) "fresh" else if (force) "force" else if (recheck) "recheck" else "continue",
                now.rows.size, now.done, now.failed, now.stalled, entry.mutex.isLocked,
            )
            // A preload that failed or stalled is not this run's verdict: no «Reintentar» while it is trying.
            // Review fix: running at once — no «Reintentar» / error flash while this run waits for another to give the list up.
            entry.state.value = entry.state.value.copy(failed = false, stalled = false, running = true)
            val previous = entry.userJob
            entry.userJob = scope.launch {
                store(context).touch(fileOf(key))
                previous?.cancelAndJoin()
                load(context.applicationContext, key, ALL, fresh = fresh, recheck = recheck, force = force)
            }
        }
    }

    /**
     * The artist page's preload of [key] up to [upTo] tracks, behind any list on screen; nothing when a run of [key] is already going on
     * (that run gets there first). A release's preload takes official songs only: its playlist fill comes before users' uploads, and
     * runs only for a list the user opens ([fillFromPlaylist]). Cancellation is passed on.
     */
    suspend fun preload(context: Context, key: ArtistLists.Key, upTo: Int) {
        if (entry(key).mutex.isLocked) return
        if (isRelease(key)) {
            withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(false)) { load(context, key, upTo, background = true) }
        } else {
            load(context, key, upTo, background = true)
        }
    }

    /**
     * Reads and matches [key] up to its [upTo]-th track ([ALL]: to the end), going on from what earlier runs found. A source that could
     * not be read is read again; a list paused after unanswered searches ([State.stalled]) goes on. [background]: the artist page's own
     * preload. Only a list on screen searches at the front of the [gate]; any other run (a preload, a list the user opened and left)
     * waits behind it. [fresh], [recheck], [force]: see [open]. Cancellation is passed on.
     */
    suspend fun load(
        context: Context,
        key: ArtistLists.Key,
        upTo: Int,
        background: Boolean = false,
        fresh: Boolean = false,
        recheck: Boolean = false,
        force: Boolean = false,
    ) {
        val entry = entry(key)
        val cache = matches(context)
        entry.mutex.withLock {
            entry.state.value = entry.state.value.copy(running = true)
            try {
                runLocked(context, key, upTo, background, fresh, recheck, force, entry, cache)
                // Review fix: «Reintentar» looks for the missing tracks first; the source is read again after, and only what it changed
                // is looked for.
                // Review fix: not after a run that stalled or failed — its unanswered tracks would be saved as missing.
                val settled = entry.state.value.let { !it.stalled && !it.failed && it.done }
                if (force && upTo == ALL && settled && refresh(context, key, entry, background)) {
                    runLocked(context, key, upTo, background, false, false, false, entry, cache)
                }
            } finally {
                // Review fix: still running when the user's run waits for this one (a preload) to give the list up.
                val me = kotlin.coroutines.coroutineContext[Job]
                val waiting = entry.userJob?.let { it.isActive && it !== me } == true
                unsettle(key, entry, cache)
                entry.state.value = entry.state.value.copy(running = waiting, retrying = false)
                saveLater(cache)
                keep(context, key, entry)
            }
        }
    }

    /** [load]'s work, with the list's lock held. */
    private suspend fun runLocked(
        context: Context,
        key: ArtistLists.Key,
        upTo: Int,
        background: Boolean,
        fresh: Boolean,
        recheck: Boolean,
        force: Boolean,
        entry: Entry,
        cache: ListMatchCache,
    ) {
        cache.load()
        if (fresh) {
            cache.forgetMissing(entry.tracks.map(ListMatchCache::keyOf))
            entry.reset()
            entry.state.value = State(running = true)
        }
        restore(context, key, entry, background)
        if (upTo == ALL && !force && checkDue(entry)) refresh(context, key, entry, background)
        // «Reintentar»: the release's playlist is looked for once more too ([fillFromPlaylist]).
        if (force) playlistFillTried.remove(key.value)
        if (force) moreWaysTried.remove(key.value)
        // Review fix: a release's last-resort run (users' uploads) looks again for every track shown as missing, its marks kept — see
        // [matchOne].
        val lastResort = lastResort()
        val uploads = uploadsAllowed()
        if (recheck || force || lastResort) {
            val forgotten = synchronized(entry) {
                entry.results.forEachIndexed { index, row ->
                    // An opening looks again only for the tracks whose «missing» mark expired; «Reintentar» ([force]) for all of them.
                    // Owner 2026-12-04: and for those no search with users' uploads found missing yet (an official-only pass marked them).
                    val trackKey = ListMatchCache.keyOf(entry.tracks[index])
                    // Rule 7: one another list already looked for with users' uploads is not searched again.
                    if (!force && row != null && isMissingRow(row) && cache.isMissingThorough(trackKey, isRelease(key))) noteSearched(key, entry, trackKey)
                    if (row != null && isMissingRow(row) &&
                        (force || lastResort || !cache.isMissing(trackKey) || (uploads && trackKey !in entry.searched && trackKey !in entry.settled))
                    ) {
                        entry.recheck.add(index)
                    }
                }
                if (entry.recheck.isNotEmpty()) entry.state.value = entry.state.value.copy(done = false)
                if (force) entry.recheck.map { ListMatchCache.keyOf(entry.tracks[it]) }.also { entry.settled.removeAll(it.toSet()); entry.searched.removeAll(it.toSet()); entry.covered.removeAll(it.toSet()) } else emptyList()
            }
            cache.forgetMissing(forgotten)
        }
        if (!background) entry.state.value = entry.state.value.copy(failed = false, stalled = false)
        val permits = object : Semaphore {
            private fun line() = if (entry.watched()) gate.foreground else gate.background
            override val availablePermits: Int get() = line().availablePermits
            override suspend fun acquire() = line().acquire()
            override fun tryAcquire(): Boolean = line().tryAcquire()
            override fun release() = gate.foreground.release()
        }
        if (entry.state.value.done) {
            // Review fix: a release a preload finished (an EP read whole, the latest release preloaded to the end, nobody looking) gets
            // its playlist fill when the user opens it — once ([fillFromPlaylist] checks the rest).
            if (upTo == ALL && entry.sourceRead) {
                moreWays(context, key, entry, cache, permits, background)
                fillFromPlaylist(key, entry, cache, permits, background)
                publish(key, entry, background)
            }
            return
        }
        val repository = SpotifyImportRepository.get(context)

        // Looks for the tracks without a row, and those in [Entry.recheck], to the end of the list (true), or until the run stops: the
        // source failed, or the searches paused (false).
        suspend fun searchAll(): Boolean {
        var pauses = 0
        try {
            while (true) {
                val target = minOf(upTo, entry.tracks.size)
                val pending = synchronized(entry) { (0 until target).filter { entry.results[it] == null || it in entry.recheck } }
                if (pending.isEmpty()) {
                    if (entry.tracks.size >= upTo || entry.sourceRead) {
                        if (upTo == ALL && entry.sourceRead) moreWays(context, key, entry, cache, permits, background)
                        if (upTo == ALL && entry.sourceRead) fillFromPlaylist(key, entry, cache, permits, background)
                        publish(key, entry, background)
                        return true
                    }
                    if (readMore(context, key, entry, background)) {
                        publish(key, entry, background)
                        continue
                    }
                    // Nothing read yet: a list on screen asks again twice before showing «Reintentar»; a preload gives up at once.
                    if (entry.tracks.isEmpty() && (pauses >= SOURCE_RETRIES || (background && !entry.watched()))) {
                        entry.state.value = State(failed = true, running = true)
                        Timber.tag("ArtistLists").w("LIST_SOURCE_FAILED key=%s attempts=%d", key.value, pauses + 1)
                        return false
                    }
                    if (!pause(key, entry, pauses++, background)) return false
                    continue
                }
                val unanswered = AtomicBoolean(false)
                val unansweredCount = AtomicInteger(0)
                val answered = AtomicBoolean(false)
                for (window in pending.chunked(WINDOW)) {
                    coroutineScope {
                        window.map { index ->
                            async {
                                val trackKey = ListMatchCache.keyOf(entry.tracks[index])
                                val searchedAll = synchronized(entry) { trackKey in entry.searched } ||
                                    cache.isMissingThorough(trackKey, isRelease(key))
                                val row = matchOne(context, repository, cache, key, entry.tracks[index], index, permits, searchedAll, { otherLengths(key, entry, index) }) {
                                    noteSearched(key, entry, trackKey)
                                }
                                if (row == null) {
                                    unanswered.set(true)
                                    unansweredCount.incrementAndGet()
                                } else {
                                    answered.set(true)
                                    synchronized(entry) {
                                        entry.results[index] = row
                                        entry.recheck.remove(index)
                                    }
                                    publish(key, entry, background)
                                }
                            }
                        }.awaitAll()
                    }
                    saveLater(cache)
                }
                // Searches that still get answers are not a stall: the count of pauses starts again after each pass that found rows.
                if (answered.get()) pauses = 0
                if (unanswered.get() && !background) {
                    Timber.tag("ArtistLists").w(
                        "LIST_SEARCH_UNANSWERED key=%s searched=%d unanswered=%d pause=%d",
                        key.value,
                        pending.size,
                        unansweredCount.get(),
                        pauses,
                    )
                }
                if (unanswered.get() && !pause(key, entry, pauses++, background)) return false
            }
        } finally {
            saveLater(cache)
        }
        }

        // Owner's order (official songs → community lists → users' uploads): a release the user reads to its end is looked for with
        // official songs only first (its playlist fill at the end of that pass), then with users' uploads for the tracks neither found
        // and the fill looked at. A fill that did not answer leaves them for a later run.
        if (isRelease(key) && upTo == ALL && uploads && !lastResort) {
            // A track already settled that this opening looks for again (its mark expired: the daily re-check) gets users' uploads too.
            val rechecked = synchronized(entry) { entry.recheck.mapTo(HashSet()) { ListMatchCache.keyOf(entry.tracks[it]) } }
            synchronized(entry) { entry.holdDone = true }
            val official = try {
                withContext(iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed(false)) { searchAll() }
            } finally {
                synchronized(entry) { entry.holdDone = false }
            }
            if (!official) return
            synchronized(entry) {
                // The list's end is told once, after the uploads pass (or below, when there is none).
                entry.state.value = entry.state.value.copy(done = false)
                entry.results.forEachIndexed { index, row ->
                    val trackKey = ListMatchCache.keyOf(entry.tracks[index])
                    val again = trackKey in rechecked && !cache.isMissingThorough(trackKey, release = true)
                    if (row != null && isMissingRow(row) && trackKey in entry.covered &&
                        (again || (trackKey !in entry.searched && trackKey !in entry.settled))
                    ) {
                        entry.recheck.add(index)
                        if (again) entry.searched.remove(trackKey)
                    }
                }
            }
            // Rule 7: nothing for users' uploads (the fill did not answer, or found the rest): no second pass, no second fill request.
            if (synchronized(entry) { entry.recheck.isEmpty() }) {
                publish(key, entry, background)
                return
            }
        }
        searchAll()
    }

    /**
     * After an unanswered read or search: waits the [pauses]-th pause and says to go on — for a list the user opened or is looking at.
     * A preload nobody looks at stops instead (the next run goes on). Past the last pause the list shows [State.stalled].
     */
    private suspend fun pause(key: ArtistLists.Key, entry: Entry, pauses: Int, background: Boolean): Boolean {
        if (background && !entry.watched()) return false
        if (pauses >= MAX_PAUSES) {
            entry.state.value = entry.state.value.copy(stalled = true)
            Timber.tag("ArtistLists").w("LIST_STALLED key=%s rows=%d total=%s", key.value, entry.state.value.rows.size, entry.total)
            return false
        }
        entry.state.value = entry.state.value.copy(retrying = true)
        delay(PAUSES_S[pauses] * 1_000L)
        return true
    }

    /** A list with nothing read yet in this process takes its copy kept on the phone, once: shown at once, as read and looked for then. */
    private suspend fun restore(context: Context, key: ArtistLists.Key, entry: Entry, background: Boolean) {
        val empty = synchronized(entry) { !entry.restoreTried && entry.tracks.isEmpty() && entry.rawRead == 0 }
        if (!empty) return
        val text = withContext(Dispatchers.IO) { store(context).read(fileOf(key)) }
        // Review fix: marked only once the read is done — a run cancelled during it leaves the next one to read it.
        synchronized(entry) { entry.restoreTried = true }
        val snapshot = text?.let { ListSnapshot.decode(key.value, it) } ?: return
        synchronized(entry) {
            if (entry.tracks.isNotEmpty() || entry.rawRead != 0) return
            entry.tracks = ArrayList(snapshot.tracks)
            entry.results = snapshot.songs.mapIndexedTo(ArrayList()) { index, song -> song ?: missingRow(key, snapshot.tracks[index], index) }
            snapshot.settled.mapTo(entry.settled) { ListMatchCache.keyOf(snapshot.tracks[it]) }
            entry.rawRead = snapshot.tracks.size
            entry.total = snapshot.tracks.size
            entry.sourceRead = true
            entry.fromEmbed = snapshot.fromEmbed
            entry.checkedAtMs = snapshot.checkedAtMs
            entry.savedSignature = signature(entry)
        }
        val line = "LIST_RESTORED key=%s rows=%d"
        if (background) Timber.tag("ArtistLists").d(line, key.value, snapshot.tracks.size) else Timber.tag("ArtistLists").i(line, key.value, snapshot.tracks.size)
        publish(key, entry, background)
    }

    /**
     * The source of a list read whole was last read [CHECK_EVERY_MS] ago or more, and not asked without an answer since the longest
     * pause of [PAUSES_S] ago.
     */
    private fun checkDue(entry: Entry): Boolean = synchronized(entry) {
        // A clock set back is no proof it was checked, or asked: due as well.
        val now = System.currentTimeMillis()
        val age = now - entry.checkedAtMs
        val sinceFailed = now - entry.checkFailedAtMs
        entry.sourceRead && entry.checkedAtMs > 0 && (age >= CHECK_EVERY_MS || age < 0) &&
            (sinceFailed >= PAUSES_S.last() * 1_000L || sinceFailed < 0)
    }

    /**
     * Owner 2026-12-04: «si algo se actualiza de esas listas solo pon la diferencia». The source of a list read whole is read again, whole:
     * a track it still has keeps its row (found or missing: no search), a new one is looked for in its place by the run that goes on, and
     * one it no longer has goes. A source that does not answer, or answers with no tracks, changes nothing: the list kept stays. True
     * when it applied a difference.
     */
    private suspend fun refresh(context: Context, key: ArtistLists.Key, entry: Entry, background: Boolean): Boolean {
        if (!synchronized(entry) { entry.sourceRead && entry.tracks.isNotEmpty() }) return false
        val fromEmbed = synchronized(entry) { entry.fromEmbed }
        val read = Entry()
        while (!read.sourceRead) {
            if (!readMore(context, key, read, background, secondSource = fromEmbed)) break
        }
        if (!read.sourceRead || read.tracks.isEmpty()) {
            // A read cut short by a cancellation is no answer: passed on, never counted.
            kotlin.coroutines.coroutineContext.ensureActive()
            Timber.tag("ArtistLists").w("LIST_CHECK_KEPT key=%s read=%s tracks=%d", key.value, read.sourceRead, read.tracks.size)
            synchronized(entry) { entry.checkFailedAtMs = System.currentTimeMillis() }
            return false
        }
        val (added, removed) = synchronized(entry) {
            val carried = ListSnapshot.carryOver(entry.tracks.map(ListMatchCache::keyOf), read.tracks.map(ListMatchCache::keyOf))
            val results = ArrayList<SongItem?>(read.tracks.size)
            read.tracks.forEachIndexed { index, track ->
                val row = carried[index].takeIf { it >= 0 }?.let { entry.results[it] }
                results.add(if (row != null && isMissingRow(row)) missingRow(key, track, index) else row)
            }
            val kept = carried.count { it >= 0 }
            val counts = (read.tracks.size - kept) to (entry.tracks.size - kept)
            entry.tracks = read.tracks
            entry.results = results
            entry.rawRead = read.rawRead
            entry.total = read.total
            entry.sourceRead = true
            entry.recheck = HashSet()
            entry.fromEmbed = read.fromEmbed
            entry.checkedAtMs = read.checkedAtMs
            counts
        }
        val line = "LIST_CHECKED key=%s tracks=%d added=%d removed=%d"
        val log = Timber.tag("ArtistLists")
        if (background) log.d(line, key.value, read.tracks.size, added, removed) else log.i(line, key.value, read.tracks.size, added, removed)
        publish(key, entry, background)
        return added > 0 || removed > 0
    }

    /** What the disk copy is compared by: a new one is written only when the rows or the check time changed. */
    private fun signature(entry: Entry): Int =
        31 * (31 * entry.checkedAtMs.hashCode() + entry.results.map { it?.id }.hashCode()) + settledIndexes(entry).hashCode()

    /** Indexes of [Entry.results] whose row is missing and settled ([Entry.settled]) — none while no song was found ([maySettle]); under the entry's lock. */
    private fun settledIndexes(entry: Entry): List<Int> =
        if (!maySettle(entry.results)) {
            emptyList()
        } else {
            entry.results.indices.filter { i -> entry.results[i]?.let(::isMissingRow) == true && ListMatchCache.keyOf(entry.tracks[i]) in entry.settled }
        }

    /** A run that ends with no song of the list found keeps none of its «missing» verdicts ([maySettle]): every one is asked again. */
    private fun unsettle(key: ArtistLists.Key, entry: Entry, cache: ListMatchCache) {
        val forgotten = synchronized(entry) {
            if (entry.settled.isEmpty() || maySettle(entry.results)) return
            entry.settled.toList().also {
                entry.searched.removeAll(it.toSet())
                entry.covered.removeAll(it.toSet())
                entry.settled = HashSet()
            }
        }
        playlistFillTried.remove(key.value)
        moreWaysTried.remove(key.value)
        cache.forgetMissing(forgotten)
    }

    /** A list read whole and looked for to the end is written to the phone (in the background) when it changed since the last write. */
    private fun keep(context: Context, key: ArtistLists.Key, entry: Entry) {
        scope.launch {
            // Review fix: the list is read and written under one lock, so a later write never carries an older list than an earlier one.
            synchronized(keepLock) {
                val (signature, snapshot) = synchronized(entry) {
                    val complete = entry.state.value.done && entry.sourceRead && entry.tracks.isNotEmpty() &&
                        entry.results.size == entry.tracks.size && entry.results.all { it != null }
                    if (!complete) return@launch
                    val signature = signature(entry)
                    if (signature == entry.savedSignature) return@launch
                    entry.savedSignature = signature
                    signature to ListSnapshot(
                        entry.checkedAtMs.takeIf { it > 0 } ?: System.currentTimeMillis(),
                        entry.tracks.toList(),
                        entry.results.map { row -> row?.takeUnless(::isMissingRow) },
                        settledIndexes(entry),
                        entry.fromEmbed,
                    )
                }
                if (!store(context).write(fileOf(key), ListSnapshot.encode(key.value, snapshot))) {
                    synchronized(entry) { if (entry.savedSignature == signature) entry.savedSignature = 0 }
                }
            }
        }
    }

    private val keepLock = Any()

    /** [background]: a preload's list ends at DEBUG (not in the shared app.log); a list the user opened, at INFO. */
    private fun publish(key: ArtistLists.Key, entry: Entry, background: Boolean) {
        val finished = synchronized(entry) {
            val rows = entry.results.filterNotNull()
            val total = entry.total ?: entry.tracks.size.takeIf { entry.sourceRead }
            val done = entry.sourceRead && entry.results.size == entry.tracks.size && entry.results.all { it != null } && entry.recheck.isEmpty()
            val wasDone = entry.state.value.done
            val settledMissing = settledIndexes(entry).mapTo(HashSet()) { entry.results[it]!!.id }
            val pending = !entry.sourceRead || entry.results.any { it == null }
            State(rows = distinctRows(rows), total = total, done = done, running = true, settledMissing = settledMissing, pending = pending)
                .also { entry.state.value = it }.takeIf { done && !wasDone && !entry.holdDone }
        }
        if (finished != null) {
            val ways = synchronized(entry) { entry.ways.clone() }
            val counts = arrayOf<Any?>(key.value, finished.rows.size, finished.songs.size, finished.rows.size - finished.songs.size, ways[0], ways[1], ways[2], ways[3])
            if (background) {
                Timber.tag("ArtistLists").d("LIST_DONE key=%s rows=%d found=%d missing=%d artist=%d album=%d playlist=%d search=%d", *counts)
            } else {
                Timber.tag("ArtistLists").i("LIST_DONE key=%s rows=%d found=%d missing=%d artist=%d album=%d playlist=%d search=%d", *counts)
            }
        }
    }

    /**
     * Owner 2026-12-05: «las playlist que vienen de otra plataforma quiero que busques todas las maneras posibles de completarlas». The
     * tracks of a list read whole that its searches left missing are looked for in more ways, every candidate still decided by the
     * strict matching of the searches ([ReleasePlaylistFill.assignStrict], [SpotifyImportRepository.matchListTrackMore]; rows
     * 832/842/843): the artist's own songs (the [WAYS_ARTISTS] artists with most missing tracks, one read each), the source albums
     * ([WAYS_ALBUMS]), for a playlist a community playlist that is that list (a release has [fillFromPlaylist]), and for
     * [WAYS_TRACKS] tracks the second page of their search and the search «title album». Once per list and process (again after
     * «Reintentar», or when a request went unanswered), only for a list the user opened or is looking at, one request at a time
     * behind the same search line (rule 7). What each way found is counted in LIST_DONE, told again when one found a song.
     */
    private suspend fun moreWays(context: Context, key: ArtistLists.Key, entry: Entry, cache: ListMatchCache, permits: Semaphore, background: Boolean) {
        if (background && !entry.watched()) return
        fun missingNow(): List<Pair<Int, SpotifyTrack>> = synchronized(entry) {
            entry.results.indices.filter { entry.results[it]?.let(::isMissingRow) == true }.map { it to entry.tracks[it] }
        }
        if (missingNow().isEmpty() || key.value in moreWaysTried) return
        var answered = true
        var found = false
        fun give(way: Int, songs: List<SongItem>?, official: Boolean, only: (SpotifyTrack) -> Boolean) {
            if (songs == null) {
                answered = false
                return
            }
            val (tracks, taken) = synchronized(entry) { entry.tracks.toList() to entry.results.filterNotNull().filterNot(::isMissingRow).mapTo(HashSet()) { it.id } }
            val filled = ReleasePlaylistFill.assignStrict(tracks, missingNow().filter { only(it.second) }.map { it.first }, songs, taken, official)
            synchronized(entry) {
                for ((index, song) in filled) {
                    entry.results[index] = song
                    entry.ways[way]++
                }
            }
            for ((index, song) in filled) cache.put(ListMatchCache.keyOf(tracks[index]), song)
            if (filled.isNotEmpty()) found = true
        }
        for (artist in ReleasePlaylistFill.mostMissing(missingNow().mapNotNull { it.second.artists.firstOrNull()?.name?.takeIf(String::isNotBlank) }, WAYS_ARTISTS)) {
            val wanted = iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy.matchKey(artist)
            val knownId = synchronized(entry) {
                entry.results.asSequence().filterNotNull().filterNot(::isMissingRow).flatMap { it.artists.asSequence() }
                    .firstOrNull { it.id?.startsWith("UC") == true && iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy.matchKey(it.name) == wanted }?.id
            }
            give(0, ReleasePlaylistFill.artistSongs(artist, knownId, permits), official = false) { it.artists.firstOrNull()?.name == artist }
        }
        val albums = missingNow().mapNotNull { (_, track) ->
            val album = track.album?.name?.takeIf(String::isNotBlank)
            val artist = track.artists.firstOrNull()?.name?.takeIf(String::isNotBlank)
            if (album == null || artist == null) null else album to artist
        }
        for ((album, artist) in ReleasePlaylistFill.mostMissing(albums, WAYS_ALBUMS)) {
            give(1, ReleasePlaylistFill.albumSongs(album, artist, permits), official = true) { it.album?.name == album }
        }
        if (!isRelease(key) && missingNow().isNotEmpty()) {
            val tracks = synchronized(entry) { entry.tracks.toList() }
            val title = titles[key.value]
            val artist = tracks.firstNotNullOfOrNull { it.artists.firstOrNull()?.name?.takeIf(String::isNotBlank) }
            if (title != null && artist != null) {
                val read = ReleasePlaylistFill.playlistSongs(title, artist, tracks, permits)
                give(2, read?.second, official = false) { true }
            }
        }
        val repository = SpotifyImportRepository.get(context)
        for ((index, track) in missingNow().take(WAYS_TRACKS)) {
            val match = permits.withPermit { repository.matchListTrackMore(track) }
            if (match is SpotifyImportRepository.ListMatch.Found) {
                val song = songOf(match.metadata)
                synchronized(entry) {
                    entry.results[index] = song
                    entry.ways[3]++
                }
                cache.put(ListMatchCache.keyOf(track), song)
                found = true
            } else if (match == SpotifyImportRepository.ListMatch.Retry) {
                answered = false
                break
            }
        }
        if (answered) moreWaysTried += key.value
        if (found) synchronized(entry) { entry.state.value = entry.state.value.copy(done = false) }
    }

    /**
     * Owner 2026-12-04: the last resort for a RELEASE list read whole with tracks still missing — a community / featured playlist that
     * is that release ([ReleasePlaylistFill]) gives the missing tracks it surely holds; each one found is kept in [ListMatchCache]. Once
     * per list and process (again after «Reintentar», or for a missing track searched since), and only for a list the user opened or is looking at (rule 7); a request that
     * went unanswered leaves it for a later run.
     */
    private suspend fun fillFromPlaylist(key: ArtistLists.Key, entry: Entry, cache: ListMatchCache, permits: Semaphore, background: Boolean) {
        if (!isRelease(key)) return
        if (background && !entry.watched()) return
        val (tracks, missing, taken) = synchronized(entry) {
            Triple(
                entry.tracks.toList(),
                entry.results.indices.filter { entry.results[it]?.let(::isMissingRow) == true },
                entry.results.filterNotNull().filterNot(::isMissingRow).mapTo(HashSet()) { it.id },
            )
        }
        if (missing.isEmpty()) return
        // Owner 2026-12-04: looked at again only for a missing track its searches left waiting for this step (not settled yet).
        val waiting = synchronized(entry) { missing.any { ListMatchCache.keyOf(tracks[it]).let { k -> k !in entry.covered && k !in entry.settled } } }
        if (key.value in playlistFillTried && !waiting) return
        // A release with no title or artist to look its playlist up by has no such step: its tracks count as looked at.
        val settleSearched = { filled: Map<Int, SongItem> ->
            synchronized(entry) {
                for (index in missing) {
                    val trackKey = ListMatchCache.keyOf(tracks[index])
                    if (index in filled) continue
                    entry.covered.add(trackKey)
                    if (trackKey in entry.searched) entry.settled.add(trackKey)
                }
            }
        }
        val title = releaseTitles[key.value] ?: titles[key.value] ?: return settleSearched(emptyMap())
        val artist = tracks.firstNotNullOfOrNull { it.artists.firstOrNull()?.name?.takeIf(String::isNotBlank) } ?: return settleSearched(emptyMap())
        val (playlistId, songs) = ReleasePlaylistFill.playlistSongs(title, artist, tracks, permits) ?: run {
            Timber.tag("ArtistLists").w("LIST_PLAYLIST_FILL key=%s unanswered", key.value)
            return
        }
        playlistFillTried += key.value
        val filled = if (songs.isEmpty()) emptyMap() else ReleasePlaylistFill.assign(title, tracks, missing, songs, taken)
        synchronized(entry) { for ((index, song) in filled) entry.results[index] = song }
        settleSearched(filled)
        for ((index, song) in filled) cache.put(ListMatchCache.keyOf(tracks[index]), song)
        val line = "LIST_PLAYLIST_FILL key=%s playlist=%s filled=%d missing=%d"
        val log = Timber.tag("ArtistLists")
        if (background) log.d(line, key.value, playlistId, filled.size, missing.size) else log.i(line, key.value, playlistId, filled.size, missing.size)
    }

    /** The same YouTube Music song twice in a list (a track listed twice) is one row: the lists key their rows by id. */
    private fun distinctRows(rows: List<SongItem>): List<SongItem> {
        val seen = HashSet<String>()
        return rows.filter { seen.add(it.id) }
    }

    /**
     * Review fix: the lengths of the tracks of [entry] on the same release as its [index]-th (not that one) — an upload titled as the
     * release is told by its length only ([iad1tya.echo.music.spotifyimport.UploadedVideoMatch.pick]). Null for a list that is no
     * release (a playlist: its tracks' albums are no guard, and no upload is taken there by the album's title). Asked only after a
     * cache miss (review fix: not for every row of a 2 000-track list).
     */
    private fun otherLengths(key: ArtistLists.Key, entry: Entry, index: Int): List<Long?>? = synchronized(entry) {
        if (!isRelease(key)) return@synchronized null
        val album = entry.tracks[index].album?.name?.takeIf { it.isNotBlank() } ?: return@synchronized emptyList()
        entry.tracks.filterIndexed { i, track -> i != index && track.album?.name == album }.map { it.durationMs.toLong().takeIf { ms -> ms > 0 } }
    }

    private fun isRelease(key: ArtistLists.Key): Boolean =
        key.kind == ArtistLists.Kind.APPLE_RELEASE || key.kind == ArtistLists.Kind.SPOTIFY_RELEASE || key.kind == ArtistLists.Kind.DEEZER_RELEASE

    /** [trackKey] was found missing by a search with users' uploads allowed: settled, or for a release once its playlist fill looked. */
    private fun noteSearched(key: ArtistLists.Key, entry: Entry, trackKey: String) {
        synchronized(entry) {
            entry.searched.add(trackKey)
            if (!isRelease(key) || trackKey in entry.covered) entry.settled.add(trackKey)
        }
    }

    /** Whether this run's searches may take users' uploads ([SpotifyImportRepository.matchListTrack], [iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed]). */
    private suspend fun uploadsAllowed(): Boolean =
        kotlin.coroutines.coroutineContext[iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed]?.allowed != false

    /** Whether this run is a release's last resort ([iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed.lastResort]). */
    private suspend fun lastResort(): Boolean =
        kotlin.coroutines.coroutineContext[iad1tya.echo.music.spotifyimport.UploadedVideoMatch.Allowed]?.lastResort == true

    /** The row of [track]: the match kept or found, or the track as missing; null when a search went unanswered. */
    private suspend fun matchOne(
        context: Context,
        repository: SpotifyImportRepository,
        cache: ListMatchCache,
        key: ArtistLists.Key,
        track: SpotifyTrack,
        index: Int,
        permits: Semaphore,
        searchedAll: Boolean,
        otherLengthsMs: () -> List<Long?>?,
        onSearchedAll: () -> Unit,
    ): SongItem? {
        val cacheKey = ListMatchCache.keyOf(track)
        // Owner 2026-12-21: a match kept before live releases were told from studio ones is used only if it is still the same kind.
        cache.get(cacheKey)?.takeIf { kept ->
            iad1tya.echo.music.spotifyimport.SpotifyTrackMatcher.sameLiveness(track.name, track.album?.name, kept.title, kept.album?.name)
        }?.let { return it }
        // Review fix: the last-resort run searches the tracks the official-only pass marked missing a moment ago (its list may have been
        // dropped from memory meanwhile: a new one starts with no rows, and only those marks).
        val marked = cache.isMissing(cacheKey)
        // Owner 2026-12-04: «por todos los medios posibles» — one the official-only pass marked is looked for with users' uploads too
        // ([searchedAll]) before it can count as settled.
        val uploads = uploadsAllowed()
        // Rule 7: also the last resort takes, without a search, one a search as wide as its own already found missing.
        val thoroughMark = cache.isMissingThorough(cacheKey, isRelease(key))
        if (marked && (thoroughMark || (!lastResort() && (searchedAll || !uploads)))) {
            if (thoroughMark) onSearchedAll()
            return missingRow(key, track, index)
        }
        // Rule 7: a track the official-only pass found missing is looked for with the video searches only (its song searches answered).
        val others = otherLengthsMs()
        return when (val match = permits.withPermit { repository.matchListTrack(track, others, videosOnly = marked) }) {
            is SpotifyImportRepository.ListMatch.Found -> songOf(match.metadata).also { cache.put(cacheKey, it) }
            SpotifyImportRepository.ListMatch.Missing -> {
                cache.markMissing(cacheKey, thorough = uploads, release = isRelease(key))
                if (uploads) onSearchedAll()
                missingRow(key, track, index)
            }
            SpotifyImportRepository.ListMatch.Retry -> null
        }
    }

    private fun missingRow(key: ArtistLists.Key, track: SpotifyTrack, index: Int) = SongItem(
        id = "$MISSING_PREFIX${key.value}~$index",
        title = track.name,
        artists = track.artists.map { com.music.innertube.models.Artist(name = it.name, id = null) },
        duration = (track.durationMs / 1000).takeIf { it > 0 },
        thumbnail = "",
        unavailable = true,
    )

    /**
     * Reads the next part of [key]'s source into [entry]: a page of a Spotify playlist or album, or the whole Apple list. False when the
     * source did not answer, or ended with no track at all ([readFailed]). [secondSource]: a Spotify playlist nothing could be read of
     * (no answer, or one with no song) is taken from its public embed page ([embedPage]).
     */
    private suspend fun readMore(context: Context, key: ArtistLists.Key, entry: Entry, background: Boolean, secondSource: Boolean = true): Boolean {
        val offset = entry.rawRead
        val page: SourcePage = when (key.kind) {
            ArtistLists.Kind.SPOTIFY_PLAYLIST -> spotifyRead(context, key, "playlist", offset) { Spotify.playlistTracks(key.id, limit = PAGE, offset = offset) }
                ?.let { paging -> SourcePage(paging.items.map { it.track }, paging.rawCount, paging.total) }
                .let { read -> if (secondSource && offset == 0 && read?.tracks?.any { it != null && it.name.isNotBlank() && !it.isLocal } != true) embedPage(key) ?: read else read }
            // Review fix: the album the artist page already read whole ([spotifyRelease]) is not read again.
            ArtistLists.Kind.SPOTIFY_RELEASE -> spotifyReleases[key.value]?.takeIf { offset == 0 && it.complete }
                ?.let { read -> SourcePage(read.tracks, read.tracks.size, read.tracks.size) }
                ?: spotifyRead(context, key, "album", offset) { Spotify.album(key.id, offset = offset, limit = ALBUM_PAGE) }
                    ?.let { album ->
                        if (album.name.isNotBlank()) releaseTitles[key.value] = album.name
                        SourcePage(album.tracks?.items.orEmpty().map { it.withAlbum(album.name) }, album.tracks?.items?.size ?: 0, album.tracks?.total ?: 0)
                    }
            ArtistLists.Kind.APPLE_PLAYLIST -> {
                val url = pageUrls[key.value] ?: "https://music.apple.com/${key.store}/playlist/${key.id}"
                AppleMusicArtistPage.fetchPlaylistTracks(url)?.map { it.toSpotifyTrack() }?.let { SourcePage(it, it.size, it.size) }
                    ?: run {
                        Timber.tag("ArtistLists").w("LIST_APPLE_READ_FAILED key=%s step=playlist_page", key.value)
                        null
                    }
            }
            ArtistLists.Kind.APPLE_RELEASE -> appleRelease(key)?.also { if (it.title.isNotBlank()) releaseTitles[key.value] = it.title }
                ?.tracks?.map { it.toSpotifyTrack() }?.let { SourcePage(it, it.size, it.size) }
                ?: run {
                    Timber.tag("ArtistLists").w("LIST_APPLE_READ_FAILED key=%s step=itunes_lookup", key.value)
                    null
                }
            ArtistLists.Kind.DEEZER_RELEASE -> deezerRelease(key, titles[key.value])
                ?.also { tracks -> tracks.firstNotNullOfOrNull { it.album?.takeIf(String::isNotBlank) }?.let { releaseTitles[key.value] = it } }
                ?.map { it.toSpotifyTrack() }?.let { SourcePage(it, it.size, it.size) }
                ?: run {
                    Timber.tag("ArtistLists").w("LIST_DEEZER_READ_FAILED key=%s", key.value)
                    null
                }
        } ?: return false
        val songs = page.tracks.count { it != null }
        val log = Timber.tag("ArtistLists")
        val line = "LIST_READ key=%s offset=%d raw=%d songs=%d total=%d"
        if (background) log.d(line, key.value, offset, page.rawCount, songs, page.total) else log.i(line, key.value, offset, page.rawCount, songs, page.total)
        if (offset == 0 && page.rawCount == 0) Timber.tag("ArtistLists").w("LIST_SOURCE_EMPTY key=%s total=%d", key.value, page.total)
        val usableSongs = page.tracks.count { it != null && it.name.isNotBlank() && !it.isLocal }
        synchronized(entry) {
            val whole = key.kind == ArtistLists.Kind.APPLE_PLAYLIST || key.kind == ArtistLists.Kind.APPLE_RELEASE ||
                key.kind == ArtistLists.Kind.DEEZER_RELEASE
            if (readFailed(sourceComplete(whole, page.rawCount, entry.rawRead + page.rawCount, page.total), entry.tracks.size + usableSongs)) {
                entry.rawRead = 0
                entry.total = null
                return false
            }
            if (offset == 0) entry.fromEmbed = page.embed
            for (track in page.tracks) {
                val usable = track?.takeIf { it.name.isNotBlank() && !it.isLocal } ?: continue
                entry.tracks.add(compact(usable))
                entry.results.add(null)
            }
            entry.rawRead += page.rawCount
            if (page.total > 0) entry.total = maxOf(page.total - (entry.rawRead - entry.tracks.size).coerceAtLeast(0), entry.tracks.size)
            entry.sourceRead = sourceComplete(whole, page.rawCount, entry.rawRead, page.total)
            if (entry.sourceRead) {
                entry.total = entry.tracks.size
                entry.checkedAtMs = System.currentTimeMillis()
            }
        }
        return true
    }

    private class SourcePage(val tracks: List<SpotifyTrack?>, val rawCount: Int, val total: Int, val embed: Boolean = false)

    /**
     * Owner 2026-12-05: «busques todas las maneras posibles de completarlas». The second source of a Spotify playlist: the songs of its
     * public embed page (no token), taken as the whole list; null when it gives none. A list already kept is checked against it only
     * when its tracks came from it ([Entry.fromEmbed]): one read from Spotify's own answer never is ([refresh]).
     */
    private suspend fun embedPage(key: ArtistLists.Key): SourcePage? =
        iad1tya.echo.music.utils.discovery.DiscoveryRepository.embedPlaylist(key.id)?.tracks
            ?.map { SpotifyTrack(id = it.id, name = it.title, artists = it.artists.map { name -> SpotifySimpleArtist(name = name) }, durationMs = it.durationMs) }
            ?.let { SourcePage(it, it.size, it.size, embed = true) }

    /**
     * A public Spotify read: with the session or anonymous token ([iad1tya.echo.music.spotify.SpotifyArtistInfo.withReadToken]), and
     * when that fails, with an anonymous token of its own ([iad1tya.echo.music.utils.discovery.DiscoveryRepository.anonymousRead]) — a
     * session token Spotify refuses or rate-limits no longer leaves the list empty. Null when both fail. Each try is given up after
     * [SPOTIFY_READ_TIMEOUT_MS]: a rate-limited read waits as long as Spotify's Retry-After asks, and the list must not hang on it.
     * Every failure logs the list id, the [step] ([offset]), the token and the HTTP status: `no_token` when no token could be had,
     * `timeout` when the try was given up, `-1` for a failure that is not an HTTP answer.
     */
    private suspend fun <T> spotifyRead(context: Context, key: ArtistLists.Key, step: String, offset: Int, read: suspend () -> Result<T>): T? {
        var status = "no_token"
        val tracked: suspend () -> Result<T> = {
            read().onFailure { status = ((it as? Spotify.SpotifyException)?.statusCode ?: -1).toString() }
        }
        val app = withTimeoutOrNull(SPOTIFY_READ_TIMEOUT_MS) { Answer(iad1tya.echo.music.spotify.SpotifyArtistInfo.withReadToken(context, tracked)) }
        app?.value?.let { return it }
        Timber.tag("ArtistLists").w(
            "LIST_SPOTIFY_READ_FAILED key=%s step=%s offset=%d token=app status=%s, trying anonymous",
            key.value, step, offset, if (app == null) "timeout" else status,
        )
        status = "no_token"
        val anonymous = withTimeoutOrNull(SPOTIFY_READ_TIMEOUT_MS) { Answer(iad1tya.echo.music.utils.discovery.DiscoveryRepository.anonymousRead(tracked)) }
        anonymous?.value?.let { return it }
        Timber.tag("ArtistLists").w(
            "LIST_SPOTIFY_READ_FAILED key=%s step=%s offset=%d token=anonymous status=%s",
            key.value, step, offset, if (anonymous == null) "timeout" else status,
        )
        return null
    }

    /** A read's answer, null included, told apart from a try given up ([withTimeoutOrNull]'s null). */
    private class Answer<T>(val value: T?)

    private const val SPOTIFY_READ_TIMEOUT_MS = 30_000L

    /** Only what the matching and the rows read: no artwork, no album artists (memory: a list can hold thousands). */
    private fun compact(track: SpotifyTrack) = SpotifyTrack(
        id = track.id,
        name = track.name,
        artists = track.artists.map { SpotifySimpleArtist(name = it.name) },
        album = track.album?.name?.takeIf { it.isNotBlank() }?.let { SpotifySimpleAlbum(name = it) },
        durationMs = track.durationMs,
    )

    /** [this] on the release [name] when Spotify gave the song no album of its own (an album's songs never carry one). */
    private fun SpotifyTrack.withAlbum(name: String?): SpotifyTrack =
        if (album?.name.isNullOrBlank() && !name.isNullOrBlank()) copy(album = SpotifySimpleAlbum(name = name)) else this

    private val CREDIT_SPLIT = Regex("\\s*(?:,|&)\\s*")

    /** The shape the Spotify import's matching reads: title, every credited artist, album and length. */
    private fun AppleMusicArtistPage.Track.toSpotifyTrack() = SpotifyTrack(
        name = title,
        artists = artists.flatMap { it.split(CREDIT_SPLIT) }.filter { it.isNotBlank() }.map { SpotifySimpleArtist(name = it) },
        album = album?.let { SpotifySimpleAlbum(name = it) },
        durationMs = durationMs?.toInt() ?: 0,
    )

    /** A YouTube Music match of the Spotify import's matching as the song item the artist page lists. */
    fun songOf(metadata: iad1tya.echo.music.models.MediaMetadata) = SongItem(
        id = metadata.id,
        title = metadata.title,
        artists = metadata.artists.map { com.music.innertube.models.Artist(name = it.name, id = it.id) },
        album = metadata.album?.let { com.music.innertube.models.Album(name = it.title, id = it.id) },
        duration = metadata.duration.takeIf { it > 0 },
        musicVideoType = metadata.musicVideoType,
        thumbnail = metadata.thumbnailUrl.orEmpty(),
        explicit = metadata.explicit,
    )
}
