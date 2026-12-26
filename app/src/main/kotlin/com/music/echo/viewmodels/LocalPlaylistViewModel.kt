

package iad1tya.echo.music.viewmodels

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import iad1tya.echo.music.applicationScope
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.PlaylistSongSortDescendingKey
import iad1tya.echo.music.constants.PlaylistSongSortType
import iad1tya.echo.music.constants.PlaylistSongSortTypeKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.PlaylistSong
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.ui.utils.resize
import iad1tya.echo.music.extensions.reversed
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.reco.SuggestionMemory.seenLast
import iad1tya.echo.music.utils.ArtistPhotoByName
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PhotoRetryGate
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.dataStore
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.Collator
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/** How many suggestions the footer's "Suggested Songs" section shows — the fill target that decides
 *  whether the instant cache-only batch needs a background network top-up. */
private const val FOOTER_SUGGESTIONS = 5

/** How many suggestions the Add-Music sheet shows (the full batch size computed per pass). The
 *  network top-up (Phase B) also escalates when the cached relatedness pool fills less than HALF of
 *  this, so the sheet isn't mostly quickPicks padding even when the footer's 5 look fine. */
private const val SHEET_SUGGESTIONS = 20

/** «Mezcla inteligente»: the most its online top-up may make the user wait (fresh review, 2026-12-04: «~4-5 s»). */
private const val SMART_MIX_ONLINE_TIMEOUT_MS = 5_000L

/** Row 2140: the most a suggestion or a mix waits for YouTube's «How this was made» notes, inside its own bound. */
private const val AI_NOTES_WAIT_MS = 1_000L

/** Row 996: the most the first open keeps the shimmer waiting for the online top-up (same bound as the smart mix's). */
private const val FIRST_SUGGESTIONS_WAIT_MS = SMART_MIX_ONLINE_TIMEOUT_MS

/**
 * Row 996 (owner 2026-12-06: «cuando entro hay canciones que nada que ver; hasta que actualizo la lista salen las que sí»).
 * Pure decisions of the suggestions' two-phase flow. Outside «Ahorro de datos», only picks that FIT the list (row 586) count
 * as filled — a pool of misfits kept because nothing fits no longer skips the online top-up — and the first open keeps its
 * shimmer while that top-up runs instead of painting recently-played / newest-library filler. «Ahorro de datos» keeps the
 * previous behaviour exactly (instant batch at once, relatedness counted as before).
 */
internal object SuggestionsFirstLoad {
    fun needsTopUp(wasRefresh: Boolean, dataSaver: Boolean, freshHead: Int, related: Int, fitting: Int): Boolean =
        wasRefresh && (freshHead < FOOTER_SUGGESTIONS || (if (dataSaver) related else fitting) < SHEET_SUGGESTIONS / 2)

    fun holdFirstLoad(needsTopUp: Boolean, nonce: Int, dataSaver: Boolean): Boolean =
        needsTopUp && nonce == 0 && !dataSaver
}

/**
 * Row 996 (owner: save data): YouTube's related songs per seed song, kept for the whole process so reopening a list does not
 * repeat its lookups. Bounded: the [MAX_SEEDS] most recently used seeds (same bound as each screen's own memo), each for [TTL_MS];
 * an entry from a clock that went back is treated as expired. Only complete answers are put here (an empty one included).
 */
internal object RelatedSeedMemo {
    const val MAX_SEEDS = 64
    const val TTL_MS = 6L * 60 * 60 * 1000

    private class Kept(val items: List<SongItem>, val savedAt: Long)

    private val kept = object : LinkedHashMap<String, Kept>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Kept>): Boolean = size > MAX_SEEDS
    }

    @Synchronized
    fun get(seedId: String, now: Long = System.currentTimeMillis()): List<SongItem>? {
        val k = kept[seedId] ?: return null
        if (now < k.savedAt || now - k.savedAt >= TTL_MS) {
            kept.remove(seedId)
            return null
        }
        return k.items
    }

    @Synchronized
    fun put(seedId: String, items: List<SongItem>, now: Long = System.currentTimeMillis()) {
        kept[seedId] = Kept(items, now)
    }

    @Synchronized
    fun size(): Int = kept.size
}

/** A song as [iad1tya.echo.music.reco.SuggestionFit] reads it, with its year when it is known and trustworthy (owner 2026-12-16). */
internal fun songFitEntry(song: Song) = iad1tya.echo.music.reco.SuggestionFit.Entry(
    song.song.title,
    song.artists.map { it.name },
    song.album?.title,
    year = iad1tya.echo.music.reco.SuggestionFit.trustedYear(
        song.album?.title,
        // Review 2026-12-16: never the song's own year field, which for a YouTube song may be its upload year.
        song.album?.year ?: iad1tya.echo.music.playlistimport.MusicRequestEraYears.yearOf(song.id, song.album?.id, song.album?.title),
    ),
)

internal fun songFitEntry(item: SongItem) = iad1tya.echo.music.reco.SuggestionFit.Entry(
    item.title,
    item.artists.map { it.name },
    item.album?.name,
    year = iad1tya.echo.music.reco.SuggestionFit.trustedYear(item.album?.name, iad1tya.echo.music.playlistimport.MusicRequestEraYears.yearOf(item)),
)

/** The tempos «Transición DJ» has measured, by song id. Empty when it never ran: the mix then keeps its order. */
internal fun measuredTempos(context: Context): Map<String, Double> = runCatching {
    val file = iad1tya.echo.music.utils.GuestProfile.dir(context.filesDir).resolve(iad1tya.echo.music.playback.DjTrackFactsStore.FILE_NAME)
    val out = HashMap<String, Double>()
    for ((id, f) in iad1tya.echo.music.playback.DjTrackFactsStore.read(file)) {
        iad1tya.echo.music.playback.QueueEnergy.tempoOf(f.bpmA, f.bpmZ)?.let { out[id] = it }
    }
    out
}.getOrDefault(emptyMap())

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class LocalPlaylistViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val syncUtils: SyncUtils,
    private val dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    val playlistId = savedStateHandle.get<String>("playlistId")!!
    val playlist =
        database
            .playlist(playlistId)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)
    val playlistSongs: StateFlow<List<PlaylistSong>> =
        combine(
            database.playlistSongs(playlistId),
            context.dataStore.data
                .map {
                    Triple(
                        it[PlaylistSongSortTypeKey].toEnum(PlaylistSongSortType.CUSTOM),
                        it[PlaylistSongSortDescendingKey] ?: true,
                        it[HideVideoSongsKey] ?: false
                    )
                }.distinctUntilChanged(),
        ) { songs, (sortType, sortDescending, hideVideoSongs) ->
            val filteredSongs = if (hideVideoSongs) {
                songs.filter { !it.song.song.isVideo }
            } else {
                songs
            }
            when (sortType) {
                PlaylistSongSortType.CUSTOM -> filteredSongs
                PlaylistSongSortType.CREATE_DATE -> filteredSongs.sortedBy { it.map.id }
                PlaylistSongSortType.NAME -> {
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    filteredSongs.sortedWith(compareBy(collator) { it.song.song.title })
                }
                PlaylistSongSortType.ARTIST -> {
                    val collator = Collator.getInstance(Locale.getDefault())
                    collator.strength = Collator.PRIMARY
                    filteredSongs
                        .sortedWith(compareBy(collator) { song -> song.song.artists.joinToString("") { it.name } })
                        .groupBy { it.song.album?.title }
                        .flatMap { (_, songsByAlbum) ->
                            songsByAlbum.sortedBy {
                                it.song.artists.joinToString(
                                    ""
                                ) { it.name }
                            }
                        }
                }

                PlaylistSongSortType.PLAY_TIME -> filteredSongs.sortedBy { it.song.song.totalPlayTime }
            }.reversed(sortDescending && sortType != PlaylistSongSortType.CUSTOM)
                // Pin LIKED songs to the top ("siempre arriba") — DISPLAY ONLY, stored positions untouched.
                // sortedBy is STABLE, so order within each group is preserved. The screen builds BOTH the
                // play queue and its start index from THIS list, so a tapped row plays the correct song.
                // EXCEPTION: NEVER re-pin in CUSTOM mode — that list is drag-reorderable, and pinning would
                // make the displayed index diverge from the stored position, so a drag would move the WRONG
                // song and corrupt the saved order (+ the YouTube sync). CUSTOM keeps the raw position order.
                .let { list ->
                    if (sortType == PlaylistSongSortType.CUSTOM) list
                    else list.sortedBy { if (it.song.song.liked) 0 else 1 }
                }
                // Row 972 (owner 2026-12-06): a list that mixes videos and songs shows (and plays) its videos first, each
                // group in the order above — in every sort, CUSTOM included. Stored positions are untouched: the screen's drag
                // commits through VideosFirst.storedIndex and keeps a dragged row inside its own group.
                .let { list -> iad1tya.echo.music.utils.VideosFirst.order(list) { it.song.song.isVideo } }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // "También te puede gustar" for a playlist the user FOLLOWS (row 427): the related shelf YouTube Music shows under any
    // playlist. Fetched once per open, only for a non-editable playlist that has a browseId, and never offline.
    private val _relatedItems = MutableStateFlow<List<com.music.innertube.models.YTItem>>(emptyList())
    val relatedItems: StateFlow<List<com.music.innertube.models.YTItem>> = _relatedItems
    private var relatedRequestedFor: String? = null

    fun loadRelated(browseId: String) {
        if (relatedRequestedFor == browseId) return
        relatedRequestedFor = browseId
        viewModelScope.launch(Dispatchers.IO) {
            YouTube.playlist(browseId).onSuccess { page ->
                // row 1093: YouTube.playlist no longer reads the continuation's related shelves itself.
                _relatedItems.value = page.related ?: page.continuation?.let { YouTube.playlistRelated(it).getOrNull() }.orEmpty()
            }
        }
    }

    // ---- Apple-Music-style "Add Music" feature ----------------------------------------------------

    // Bumped by refreshSuggestions(); its value doubles as a per-refresh shuffle/seed nonce (NOT a
    // latched boolean) so every tap rotates to fresh candidates.
    private val suggestionsRefresh = MutableStateFlow(0)

    // The SET of song ids in this playlist. Suggestions key off THIS (not the full playlistSongs, which
    // also re-emits on sort / hide-video changes) so the network + insert side effects don't re-run on
    // every reorder. NULL until the DB has answered: derived from the RAW Room flow (playlistSongs'
    // stateIn placeholder [] would otherwise emit synchronously, latching suggestionsLoaded in ms and
    // blanking the shimmer on first open of a non-empty playlist) — an empty list here is therefore
    // always a REAL "this playlist has 0 songs" result, never a placeholder.
    private val playlistSongIds: StateFlow<List<String>?> =
        database
            .playlistSongs(playlistId)
            .map { songs -> songs.map { it.song.id } }
            .distinctUntilChanged { old, new -> old.toSet() == new.toSet() }
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    /** Last accepted refresh tap — a SMALL debounce (only double-fire protection). The visible list
     *  now swaps instantly (cache-only Phase A), so this no longer needs to cover a network window. */
    private var lastRefreshTapMs = 0L

    private val _isRefreshingSuggestions = MutableStateFlow(false)

    /** Row 996: the first open's online top-up while the footer waits for it — the smart mix reuses it instead of
     *  starting its own lookups. Written only by the (serialized) suggestions flow. */
    @Volatile
    private var firstLoadTopUp: kotlinx.coroutines.Deferred<List<Song>>? = null

    /** True ONLY while the background network top-up (Phase B) is in flight — never during the instant
     *  cache-only swap. Drives just the refresh button's spinner/disable; the list already updated. */
    val isRefreshingSuggestions: StateFlow<Boolean> = _isRefreshingSuggestions

    private val _suggestionsLoaded = MutableStateFlow(false)

    /** False until the FIRST suggestion batch has been computed from REAL DB ids (even if it came back
     *  empty) — never latched on the ids flow's null start sentinel. Lets the footer distinguish
     *  "still computing the instant local-first pass" from "computed, genuinely empty" and show
     *  shimmer placeholders instead of a long blank on first open. */
    val suggestionsLoaded: StateFlow<Boolean> = _suggestionsLoaded

    /** «Mejorar»'s «✕»: suggestions the user dismissed this session. Each one is left out and its place refilled from the same
     *  ranked pool by an ordinary (non-refresh) recompute, so dismissing never empties the view. */
    private val dismissedSuggestions = MutableStateFlow<Set<String>>(emptySet())

    /** Row 2080: remembered for this list ([iad1tya.echo.music.reco.SuggestionMemory]), not only for the session. */
    fun dismissSuggestion(songId: String) {
        dismissedSuggestions.value = dismissedSuggestions.value + songId
        viewModelScope.launch(Dispatchers.IO) {
            memoryWrites.withLock {
                runCatching { iad1tya.echo.music.reco.SuggestionMemory.reject(context, playlistId, songId) }
            }
        }
    }

    /** «Deshacer» of «✕»: the song may be suggested for this list again. */
    fun undoDismissSuggestion(songId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            memoryWrites.withLock {
                runCatching { iad1tya.echo.music.reco.SuggestionMemory.forgive(context, playlistId, songId) }
            }
            rejectedBefore = rejectedBefore - songId
            dismissedSuggestions.update { it - songId }
        }
    }

    /** «✕» and its «Deshacer» reach the file in the order they were tapped. */
    private val memoryWrites = kotlinx.coroutines.sync.Mutex()

    /** Row 2080: the songs turned down for this list in earlier sessions or from the player («Quitar sugerencia»). */
    @Volatile
    private var rejectedBefore: Set<String> = emptySet()

    /** Row 2080: moves the sampled seeds one song a day; 0 under «Ahorro de datos» (no extra lookups there). */
    private var daySeedOffset = 0
    private var shownMemoryLoaded = false

    /** Before each suggestions pass: what was turned down for this list and, once per screen, what it showed on earlier days. */
    private suspend fun loadSuggestionMemory() {
        val entries = runCatching { iad1tya.echo.music.reco.SuggestionMemory.read(context) }.getOrDefault(emptyList())
        rejectedBefore = iad1tya.echo.music.reco.SuggestionMemory.rejected(entries, playlistId)
        if (shownMemoryLoaded) return
        shownMemoryLoaded = true
        if (context.dataStore.data.first()[iad1tya.echo.music.constants.DataSaverEnabledKey] == true) return
        val today = iad1tya.echo.music.reco.SuggestionMemory.today()
        daySeedOffset = today.mod(100_000)
        shownOnEarlierDays = iad1tya.echo.music.reco.SuggestionMemory.shownBefore(entries, playlistId, today)
    }

    /**
     * Row 2080: what the user really SAW on earlier days. Only an order (they go behind what he has not seen and fits as well),
     * never a reason to ask the network again: an exhausted pool must not cost lookups on every open (row 996).
     */
    private var shownOnEarlierDays: Set<String> = emptySet()

    /**
     * The batch of the last open or refresh, dismissed and added songs included, plus what later filled their places. A «✕», a
     * «+» or a «Deshacer» recomputes with it first, so the other rows stay where they are and an undone song comes back.
     */
    private var currentBatch = LinkedHashMap<String, Song>()

    private val seenIds: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val seenToSave: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** The rows that came on screen (main thread). Saved together a moment later: one write, not one per row. */
    fun onSuggestionsSeen(songIds: List<String>) {
        val fresh = songIds.filter(seenIds::add)
        if (fresh.isEmpty()) return
        seenToSave += fresh
        // The app's scope: leaving the page right away does not lose them. Whoever comes first writes for all; the others find none.
        context.applicationScope.launch(Dispatchers.IO) {
            kotlinx.coroutines.delay(1_500)
            val ids = seenToSave.toList().filter(seenToSave::remove)
            if (ids.isNotEmpty()) runCatching { iad1tya.echo.music.reco.SuggestionMemory.shown(context, playlistId, ids) }
        }
    }

    /** Row 2080: suggested song id → the title of the list's own song it is related to. Only real relations, never a guess. */
    private val _suggestionReasons = MutableStateFlow<Map<String, String>>(emptyMap())
    val suggestionReasons: StateFlow<Map<String, String>> = _suggestionReasons

    fun refreshSuggestions() {
        val now = System.currentTimeMillis()
        // Small debounce: reject only a rapid double-fire; a single tap swaps the list instantly.
        if (now - lastRefreshTapMs < 300) return
        lastRefreshTapMs = now
        suggestionsRefresh.value = suggestionsRefresh.value + 1
    }

    /** Most-played songs in the last ~30 days ("From Replay"). */
    val replaySongs: StateFlow<List<Song>> =
        database
            .mostPlayedSongs(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000, limit = 30)
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Recently added library songs, newest-first (inLibrary DESC). librarySongsForTaste orders by
     *  rowId (song-table insertion order), not library-add time, so reuse songsByCreateDateAsc
     *  (inLibrary ASC) reversed. */
    val recentlyAddedSongs: StateFlow<List<Song>> =
        database
            .songsByCreateDateAsc()
            .withoutNotRecommended { hides(it) }
            .map { it.asReversed().take(50) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The playlist's songs as [iad1tya.echo.music.reco.SuggestionFit] reads them (row 526). Empty until the list has loaded. */
    private suspend fun playlistEntriesForFit(@Suppress("UNUSED_PARAMETER") songIds: List<String>): List<iad1tya.echo.music.reco.SuggestionFit.Entry> =
        // Row 996: the screen's list may not have loaded yet when the first pass runs — read it from the DB then.
        playlistSongs.value.ifEmpty { database.playlistSongs(playlistId).first() }.map { ps -> fitEntry(ps.song) }

    private fun fitEntry(song: Song) = songFitEntry(song)

    private fun fitEntry(item: SongItem) = songFitEntry(item)

    /**
     * Owner 2026-12-16 («Mejorar lista … inteligente: género, años, artistas, idioma, religión»): what the smart queue knows of the
     * artists — learned style and language, stored faith tags, the seed-artist study — for [iad1tya.echo.music.reco.SuggestionFit].
     */
    private suspend fun fitKnowledge(): iad1tya.echo.music.reco.SuggestionFit.Knowledge = withContext(Dispatchers.IO) {
        // Row 1410: the same stored knowledge as the smart queue, sub-genre tags included.
        iad1tya.echo.music.reco.SuggestionFit.storedKnowledge(context)
    }

    /** Larger suggested list (~20) for the Add-Music sheet; the footer's 5 are derived from this so the
     *  (network-touching) computation runs ONCE, not twice. */
    val sheetSuggestedSongs: StateFlow<List<Song>> =
        combine(playlistSongIds, suggestionsRefresh, dismissedSuggestions) { ids, nonce, _ -> ids to nonce }
            .flatMapLatest { (ids, nonce) ->
                flow {
                    // NULL = the DB hasn't answered yet (the ids flow's start sentinel). Emit nothing and
                    // DON'T latch suggestionsLoaded — the footer keeps its shimmer instead of blanking
                    // then popping. A real [] from the DB (playlist with 0 songs) falls through: the
                    // compute early-returns empty and the flag latches → loaded, genuinely no suggestions.
                    if (ids == null) return@flow
                    loadSuggestionMemory()
                    // Snapshot the refresh flag BEFORE Phase A runs — Phase A is recordShown=false so it
                    // won't latch lastAppliedNonce, keeping this accurate for the branch below.
                    val wasRefresh = nonce > lastAppliedNonce

                    // ── Phase A — INSTANT swap. On a refresh tap: local DB relatedSongs ∪ already-cached
                    // online only, ZERO network, so the footer's 5 change with no round-trip wait; it does
                    // not record the batch as shown / latch the nonce yet (that decision is made below).
                    // On a per-'+'-add recompute (not a refresh): forceNetwork = null keeps the
                    // pre-existing heuristic — the bounded network fetch still kicks in when the local
                    // pool alone can't fill the batch (recordShown stays false: no recording/latching).
                    val instant = computeSuggestions(
                        ids,
                        limit = SHEET_SUGGESTIONS,
                        seed = nonce,
                        forceNetwork = if (wasRefresh) false else null,
                        recordShown = false,
                    )
                    // Snapshot before Phase B can overwrite these counters.
                    val instantFitting = lastComputeFittingCount
                    val dataSaver = context.dataStore.data.first()[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false
                    // Escalate to the network top-up when the instant batch can't satisfy either
                    // surface: (a) the footer's head isn't 5 FRESH (never-shown) picks — an exhausted
                    // cache otherwise re-records and repeats the same batch forever (recycle stays the
                    // last-resort fallback inside computeSuggestions); or (b) the cached relatedness
                    // pool filled less than half the sheet, i.e. it's mostly quickPicks padding.
                    val needsTopUp = SuggestionsFirstLoad.needsTopUp(
                        wasRefresh,
                        dataSaver,
                        freshHead = lastComputeFreshHeadCount,
                        related = lastComputeRelatednessCount,
                        fitting = instantFitting,
                    )
                    val holdForTopUp = SuggestionsFirstLoad.holdFirstLoad(needsTopUp, nonce, dataSaver)
                    if (!holdForTopUp) {
                        emit(instant)
                        // First batch is in hand — the footer can stop showing shimmer (an empty result while
                        // a refresh is still running keeps shimmer via isRefreshingSuggestions below).
                        _suggestionsLoaded.value = true
                    }

                    if (wasRefresh) {
                        if (needsTopUp) {
                            // ── Phase B — BACKGROUND top-up: hit the existing bounded (≤3) network fetch
                            // and re-emit when it arrives. The spinner/isRefreshing shows ONLY here, and
                            // ONLY for a genuine user refresh tap (nonce>0). The INITIAL auto-load runs at
                            // nonce==0 (wasRefresh is true only because lastAppliedNonce starts at -1); if
                            // it flipped isRefreshing it would disable the refresh button during first
                            // open and silently eat the user's first tap. So gate the state on nonce>0.
                            val showRefreshingState = nonce > 0
                            if (showRefreshingState) _isRefreshingSuggestions.value = true
                            try {
                                coroutineScope {
                                    val topped = async {
                                        computeSuggestions(
                                            ids,
                                            limit = SHEET_SUGGESTIONS,
                                            seed = nonce,
                                            forceNetwork = true,
                                            recordShown = true,
                                        )
                                    }
                                    if (holdForTopUp) firstLoadTopUp = topped
                                    // Row 996: a held first open paints the instant batch only if the top-up is slow AND
                                    // relatedness already found fitting picks (fitting>0) — never paint backfill/filler, keep shimmer.
                                    if (holdForTopUp && withTimeoutOrNull(FIRST_SUGGESTIONS_WAIT_MS) { topped.await() } == null) {
                                        if (instantFitting > 0) {
                                            emit(instant)
                                            _suggestionsLoaded.value = true
                                        }
                                    }
                                    emit(topped.await())
                                    _suggestionsLoaded.value = true
                                }
                            } finally {
                                firstLoadTopUp = null
                                if (showRefreshingState) _isRefreshingSuggestions.value = false
                            }
                        } else {
                            // Cache filled the footer — the instant list is final. Record it as shown so
                            // infinite-no-repeat advances, and latch the nonce so a following per-'+'-add
                            // recompute stays stable (same-nonce → isRefresh=false). Library-backfill
                            // padding (if any) never enters the no-repeat memory.
                            recordBatchShown(
                                instant.map { it.id }.filter { it !in lastComputeBackfillIds },
                                nonce,
                            )
                        }
                    }
                }
            }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Photos the «Artistas destacados» loop (init) found on this screen, by artist id (owner 2026-12-16). */
    private val featuredPhotos = MutableStateFlow<Map<String, String>>(emptyMap())

    /** Artists for the "Featured Artists" row: the playlist's own artists most-frequent first; if
     *  fewer than 6, topped up with the artists of the top suggested songs so the row still looks
     *  full — still 100% content-derived. Artists with a blank id or name are dropped, and
     *  duplicates (same id OR same normalized name) collapse into one avatar. */
    val featuredArtists: StateFlow<List<ArtistEntity>> =
        combine(playlistSongs, sheetSuggestedSongs, featuredPhotos) { songs, suggested, photos ->
            val byId = LinkedHashMap<String, ArtistEntity>()
            val count = HashMap<String, Int>()
            songs.forEach { ps ->
                ps.song.artists.forEach { artist ->
                    if (artist.id.isBlank() || artist.name.isBlank()) return@forEach
                    byId.putIfAbsent(artist.id, artist)
                    count[artist.id] = (count[artist.id] ?: 0) + 1
                }
            }
            val result = byId.values
                .sortedByDescending { count[it.id] ?: 0 }
                .distinctBy { it.name.trim().lowercase() }
                .toMutableList()
            if (result.size < 6) {
                val seenIds = result.mapTo(HashSet()) { it.id }
                val seenNames = result.mapTo(HashSet()) { it.name.trim().lowercase() }
                outer@ for (song in suggested) {
                    for (artist in song.artists) {
                        if (result.size >= 6) break@outer
                        if (artist.id.isBlank() || artist.name.isBlank()) continue
                        val nameKey = artist.name.trim().lowercase()
                        if (artist.id in seenIds || nameKey in seenNames) continue
                        result += artist
                        seenIds += artist.id
                        seenNames += nameKey
                    }
                }
            }
            // Owner 2026-12-16 («no termina de cargar las vistas miniaturas de los artistas»): an artist taken from the suggested
            // songs is a one-time copy that never sees the photo stored for it, so the photo found below is drawn from here.
            result.take(12).map { artist ->
                if (artist.thumbnailUrl.isNullOrBlank()) photos[artist.id]?.let { artist.copy(thumbnailUrl = it) } ?: artist else artist
            }
        }
            .withoutNotRecommended { hidesArtist(it.id, it.name) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Row 1003: bumped each time «Artistas destacados» comes on screen, so a photo that failed is asked again then. */
    private val featuredArtistsShown = MutableStateFlow(0)

    fun onFeaturedArtistsShown() {
        featuredArtistsShown.value++
    }

    /** Footer's 5 suggestions — the head of [sheetSuggestedSongs] (single shared computation). */
    val suggestedSongs: StateFlow<List<Song>> =
        sheetSuggestedSongs
            .map { it.take(5) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** The user's whole library (multi-select source), newest-first. */
    val librarySongs: StateFlow<List<Song>> =
        database
            .songsByCreateDateAsc()
            .map { it.asReversed() }
            .withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    fun onSearchQuery(q: String) {
        _searchQuery.value = q
    }

    private val _searchLoading = MutableStateFlow(false)

    /** True while a global YouTube-Music search is in flight, so the sheet can tell "loading" apart from
     *  "no results" instead of spinning forever on a zero-result / failed search. */
    val searchLoading: StateFlow<Boolean> = _searchLoading

    /** Global YouTube Music song search for the Add-Music sheet (debounced). */
    val searchResults: StateFlow<List<SongItem>> =
        _searchQuery
            .debounce(350)
            .distinctUntilChanged()
            .flatMapLatest { q ->
                flow {
                    if (q.isBlank()) {
                        _searchLoading.value = false
                        emit(emptyList())
                        return@flow
                    }
                    _searchLoading.value = true
                    emit(emptyList()) // drop stale results while the new query loads
                    try {
                        val items = YouTube
                            .search(q, YouTube.SearchFilter.FILTER_SONG)
                            .getOrNull()
                            ?.items
                            .orEmpty()
                            .filterIsInstance<SongItem>()
                            .distinctBy { it.id }
                        emit(items)
                    } finally {
                        _searchLoading.value = false
                    }
                }.flowOn(Dispatchers.IO)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Add local songs (by id) to THIS playlist, skipping duplicates. */
    fun addLocalSongs(songIds: List<String>, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            val added = addByIds(songIds)
            withContext(Dispatchers.Main) { onDone(added) }
        }
    }

    /** Insert online songs into the DB then add them to THIS playlist, skipping duplicates. */
    fun addOnlineSongs(items: List<SongItem>, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch(Dispatchers.IO) {
            items.forEach { database.insert(it.toMediaMetadata()) }
            val added = addByIds(items.map { it.id })
            withContext(Dispatchers.Main) { onDone(added) }
        }
    }

    private suspend fun addByIds(songIds: List<String>): Int {
        if (songIds.isEmpty()) return 0
        val pl = playlist.value ?: return 0
        val duplicates = database.playlistDuplicates(pl.id, songIds)
        val toAdd = songIds.filter { it !in duplicates }
        if (toAdd.isEmpty()) return 0
        database.addSongToPlaylist(pl, toAdd)
        sessionAddedIds += toAdd
        // A synced playlist gets the songs on YouTube too (row 343's remote-edit path: ordered, survives leaving the screen).
        iad1tya.echo.music.utils.RemotePlaylistEdits.addInBackground(database, pl.id, toAdd)
        return toAdd.size
    }

    /** Ids surfaced by earlier suggestion batches this session — excluded on an EXPLICIT refresh so
     *  every tap yields fresh candidates. When the pool runs dry the engine EXPANDS it (new seeds,
     *  see step 6 of [computeSuggestions]) instead of recycling; this set is cleared only as the
     *  last-resort fallback when an expansion round adds nothing (offline / tiny corpus), so the
     *  section never goes empty. Doubles as the seed pool for suggestion-of-suggestion expansion.
     *  Only touched from the (serialized) suggestions flow. */
    private val shownSuggestionIds = mutableSetOf<String>()

    /** Seeds whose online-related fetch COMPLETED this session (even with an empty result), so seed
     *  rotation never re-spends network on them — over successive refreshes this walks through ALL
     *  playlist songs, then through previously shown suggestions. FAILED fetches (offline) are NOT
     *  recorded, so a later refresh retries them (offline → online recovery). Concurrent set because
     *  parallel fetch coroutines write it. */
    private val usedOnlineSeeds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Highest refresh nonce whose batch has been applied. Lets [computeSuggestions] tell an explicit
     *  refresh (nonce bumped → rotate to fresh candidates, record the new batch) apart from an id-set
     *  recompute (a song was added → keep the visible list stable minus the now-in-playlist songs).
     *  Starts at -1 so the very first compute (nonce 0) counts as a refresh and records its batch. */
    private var lastAppliedNonce = -1

    /** Size of the last compute's RELATEDNESS pool (candidates chosen from local+cache related songs,
     *  BEFORE the quickPicks backfill pads the batch). The two-phase flow reads this after the instant
     *  cache-only pass to decide if a background network top-up is needed: if the cached pool alone
     *  couldn't fill the footer's 5, quickPicks padding is standing in and Phase B fetches real ones.
     *  Only written from the (serialized) suggestions flow. */
    private var lastComputeRelatednessCount = 0

    /** Row 996: the same pool, but 0 when it is only misfits kept because nothing fits the list (row 586). */
    private var lastComputeFittingCount = 0

    /** How many of the last compute's HEAD picks (the footer's [FOOTER_SUGGESTIONS]) were FRESH —
     *  not in [shownSuggestionIds] at compute time (measured BEFORE the batch is recorded). The
     *  two-phase flow gates Phase B on this rather than the total: an exhausted cache can still fill
     *  the batch with already-shown songs, and without the freshness signal it would re-record and
     *  repeat the same batch forever. Only written from the (serialized) suggestions flow. */
    private var lastComputeFreshHeadCount = 0

    /** Ids the last compute's 7b LIBRARY backfill contributed. These must never be recorded into
     *  [shownSuggestionIds] — they aren't real relatedness picks, and if Phase B's network top-up
     *  fails they must remain suggestable on future refreshes instead of being excluded as seen.
     *  Only written from the (serialized) suggestions flow. */
    private var lastComputeBackfillIds: Set<String> = emptySet()

    /** Online related-songs memo, one entry per seed id — recomputes never re-hit the network for a
     *  seed already fetched. Bounded, access-ordered LRU (64 seeds) so a long session hopping across
     *  playlists can't grow it without bound; evicting a seed only costs a potential re-fetch.
     *  FAILED fetches are NOT cached (nor recorded in [usedOnlineSeeds]) so a later explicit refresh
     *  retries them (offline → online recovery); successful-but-EMPTY fetches are not cached either
     *  but ARE in [usedOnlineSeeds] — the engine treats those as known-empty and never re-spends
     *  network on them. Synchronized wrapper because parallel fetch coroutines write it; NEVER
     *  iterate it directly — snapshot under `synchronized(onlineRelatedCache)` first. */
    private val onlineRelatedCache: MutableMap<String, List<SongItem>> =
        java.util.Collections.synchronizedMap(
            object : LinkedHashMap<String, List<SongItem>>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<SongItem>>): Boolean {
                    val evict = size > 64
                    // Keep the invariant "in usedOnlineSeeds but NOT cached == fetch succeeded EMPTY":
                    // an evicted seed had results, so drop it from usedOnlineSeeds too — if rotation
                    // lands on it again it re-fetches instead of being mistaken for known-empty.
                    if (evict) usedOnlineSeeds.remove(eldest.key)
                    return evict
                }
            },
        )

    /** Ids added to the playlist through this ViewModel this session — extra exclusion guard while
     *  the Room id-set flow re-emits. ConcurrentHashMap-backed set: written from add paths, iterated
     *  by the engine — its weakly-consistent iterator never throws ConcurrentModificationException. */
    private val sessionAddedIds: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Online suggestion ids already persisted by this ViewModel — bounds the DB insert to at most
     *  ONE call per id per session (insert() is IGNORE-on-conflict anyway, so this is belt-and-braces). */
    private val insertedOnlineIds = mutableSetOf<String>()

    /**
     * Suggestion engine — "the playlist's own content, ranked":
     *  1. SEEDS: up to 8 of the playlist's OWN songs, stride-sampled so they SPREAD across the whole
     *     playlist (never just the first song); the sample window rotates with each refresh nonce.
     *  2. LOCAL layer: database.relatedSongs(seed) for every sampled seed.
     *  3. ONLINE layer (YouTube's relatedness algorithm): next(seed).relatedEndpoint → related() for
     *     up to 3 of the sampled seeds, fetched in parallel and memoized per seed. Cached results are
     *     always blended in; the NETWORK is hit only on an explicit refresh or when the local pool
     *     can't fill [limit] — so per-'+'-add recomputes never touch the network.
     *  4. RANK by relatedness frequency (how many DISTINCT seeds a candidate is related to), with
     *     round-robin over the interleaved local/online seed lists as the tiebreak so no single seed
     *     or layer dominates the head of the list.
     *  5. ARTIST DIVERSITY: at most 2 songs per primary artist in the top list (overflow goes to the
     *     tail), so 5 footer suggestions are never one artist.
     *  6. EXCLUDES playlist songs and songs added this session always; previously shown batches are
     *     excluded ONLY on an explicit refresh — an id-set recompute after a '+' add keeps the
     *     visible list stable minus the just-added songs. When never-shown candidates can't fill a
     *     refresh batch, the pool EXPANDS (cache-wide blend, then up to the remaining per-tap fetch
     *     budget of new seeds: unused playlist songs first, then shown suggestions one hop deeper),
     *     so refreshes keep yielding NEW songs indefinitely; only a zero-yield expansion (offline /
     *     tiny corpus) falls back to recycling so the section never goes empty.
     *  7. BACKFILL from quickPicks (recently/most played) when relatedness alone can't fill [limit]
     *     — restores the "playlist content + recently played" blend, offline-safe.
     */
    private suspend fun computeSuggestions(
        songIds: List<String>,
        limit: Int,
        seed: Int = 0,
        // When non-null, OVERRIDES the network-permission heuristic: false = local DB + already-cached
        // online only (the instant Phase A, zero round-trips); true = allow the ≤3 related fetches
        // (the background Phase B top-up). null keeps today's per-add/first-load heuristic untouched.
        forceNetwork: Boolean? = null,
        // When false, the batch is NOT recorded as shown and the nonce is NOT latched — the two-phase
        // flow records the batch the user actually keeps (instant if it fills, else the topped-up one).
        recordShown: Boolean = true,
    ): List<Song> {
        if (songIds.isEmpty()) return emptyList()
        // Explicit refresh (nonce bumped) vs. id-set recompute (a song was added): only a refresh may
        // rotate the batch; per-add recomputes stay deterministic so the visible list is stable.
        val isRefresh = seed > lastAppliedNonce
        val excluded = songIds.toHashSet() + sessionAddedIds + dismissedSuggestions.value + rejectedBefore
        // «No me gusta»: one snapshot per computation; a disliked song, artist or album is never suggested (any layer).
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        // Row 2140: what is already known to be AI-generated is never suggested; the songs of the network are asked about as they come (AI_NOTES_WAIT_MS at most).
        var aiMusic = iad1tya.echo.music.reco.AiMusic.knowledge(context)
        fun isDisliked(song: Song) = iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, song) ||
            aiMusic.isAi(iad1tya.echo.music.reco.AiMusic.track(song))
        fun isDisliked(item: SongItem) = aiMusic.isAi(item) ||
            iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, item.id, item.artists.map { it.id }, item.album?.id, item.title, item.artists.firstOrNull()?.name)

        // 1. Stride-sampled seeds, rotated by the refresh nonce.
        val seedCount = minOf(8, songIds.size)
        val stride = maxOf(1, songIds.size / seedCount)
        val seedSongs = List(seedCount) { i -> songIds[(seed + daySeedOffset + i * stride).mod(songIds.size)] }
            .distinct()

        // 2. LOCAL layer first — it's free and decides whether the online layer needs the network.
        val localBySeed: List<Pair<String, List<Song>>> =
            seedSongs.map { sid -> sid to database.relatedSongs(sid).distinctBy { it.id } }
        val localPoolSize = localBySeed
            .asSequence()
            .flatMap { it.second }
            .filter { it.id !in excluded && !isDisliked(it) }
            .map { it.id }
            .distinct()
            .count()

        // 3. ONLINE layer: cached per-seed results are always blended in (free, and keeps per-add
        // recomputes deterministic), but the NETWORK is hit only on an explicit refresh or when the
        // local pool can't fill [limit] by itself — per-add recomputes are pure-local + cache.
        // Fetches run in parallel and fail soft (offline-safe).
        val allowNetwork = forceNetwork ?: (isRefresh || localPoolSize < limit)
        if (allowNetwork) {
            val rows = localBySeed.maxOfOrNull { it.second.size } ?: 0
            val inTurn = (0 until rows).flatMap { j -> localBySeed.mapNotNull { it.second.getOrNull(j) } }.filter { it.id !in excluded }
            iad1tya.echo.music.reco.AiMusic.prefetch(context, inTurn.map { iad1tya.echo.music.reco.AiMusic.track(it) })
        }
        val onlineSeeds = seedSongs.take(3)
        // HARD per-tap network bound: at most 3 related-fetch attempts per compute, SHARED between
        // this base layer and the expansion pass in step 6 (cache hits are free and don't count).
        // Zero when the network is disallowed (Phase A / per-add) so step 6b never fetches either.
        var networkBudget = if (allowNetwork) 3 else 0
        if (allowNetwork) {
            // Count only seeds that will REALLY hit the network: not cached AND not known-empty
            // (in usedOnlineSeeds without a cache entry = an earlier fetch SUCCEEDED with zero
            // results — re-fetching those would burn the tap budget for nothing).
            networkBudget = (
                networkBudget - onlineSeeds.count {
                    !onlineRelatedCache.containsKey(it) && it !in usedOnlineSeeds
                }
            ).coerceAtLeast(0)
        }
        val onlineBySeed: List<Pair<String, List<SongItem>>> = coroutineScope {
            onlineSeeds.map { sid ->
                async {
                    val cached = onlineRelatedCache[sid]
                    val items = when {
                        cached != null -> cached
                        // Known-empty: an earlier fetch this session SUCCEEDED with no results
                        // (empty results aren't cached) — don't re-spend network on it.
                        sid in usedOnlineSeeds -> emptyList()
                        allowNetwork ->
                            runCatching { onlineRelatedItems(sid) }
                                .onSuccess { usedOnlineSeeds += sid }
                                .getOrDefault(emptyList())
                                .also { if (it.isNotEmpty()) onlineRelatedCache[sid] = it }
                        else -> emptyList()
                    }
                    sid to items
                }
            }.awaitAll()
        }

        // Asked while the related songs came; the rest of the wait is short.
        if (allowNetwork) {
            val rows = onlineBySeed.maxOfOrNull { it.second.size } ?: 0
            val inTurn = (0 until rows).flatMap { j -> onlineBySeed.mapNotNull { it.second.getOrNull(j) } }
            aiMusic = iad1tya.echo.music.reco.AiMusic.learn(context, inTurn.map { iad1tya.echo.music.reco.AiMusic.track(it) }, AI_NOTES_WAIT_MS)
        }

        // 4. Accumulate candidates round-robin (position j of every seed list, then j+1, …); count
        // how many DISTINCT seeds each candidate is related to.
        val seedHits = HashMap<String, MutableSet<String>>()
        val orderIds = LinkedHashSet<String>() // round-robin first-seen order = the tiebreak
        val localById = HashMap<String, Song>()
        val onlineById = HashMap<String, SongItem>()

        fun offerLocal(seedId: String, song: Song) {
            if (song.id in excluded || isDisliked(song)) return
            seedHits.getOrPut(song.id) { mutableSetOf() } += seedId
            orderIds += song.id
            localById.putIfAbsent(song.id, song)
        }

        fun offerOnline(seedId: String, item: SongItem) {
            if (item.id in excluded || isDisliked(item)) return
            seedHits.getOrPut(item.id) { mutableSetOf() } += seedId
            orderIds += item.id
            onlineById.putIfAbsent(item.id, item)
        }

        // ONE round-robin over ALL seed lists, local and online lanes interleaved
        // (local[0], online[0], local[1], online[1], …) so the online layer genuinely blends into
        // the head of the ranking instead of trailing after every local candidate.
        val lanes = ArrayList<Pair<String, List<Any>>>()
        for (i in 0 until maxOf(localBySeed.size, onlineBySeed.size)) {
            localBySeed.getOrNull(i)?.let { (sid, list) -> lanes += sid to list }
            onlineBySeed.getOrNull(i)?.let { (sid, list) -> lanes += sid to list }
        }
        val maxLane = lanes.maxOfOrNull { it.second.size } ?: 0
        for (j in 0 until maxLane) {
            lanes.forEach { (sid, list) ->
                when (val candidate = list.getOrNull(j)) {
                    is Song -> offerLocal(sid, candidate)
                    is SongItem -> offerOnline(sid, candidate)
                }
            }
        }

        // Row 2080: a recompute without a refresh keeps the batch on screen (see [currentBatch]).
        val keptBatch: Set<String> = if (isRefresh) emptySet() else {
            currentBatch.values.filter { it.id !in excluded && !isDisliked(it) }
                .onEach { localById.putIfAbsent(it.id, it) }
                .mapTo(LinkedHashSet()) { it.id }
        }

        fun rank(): List<String> {
            val firstSeen = orderIds.withIndex().associate { (i, id) -> id to i }
            return orderIds.sortedWith(
                compareByDescending<String> { seedHits[it]?.size ?: 0 }
                    .thenBy { firstSeen[it] ?: Int.MAX_VALUE },
            )
        }
        var ranked = rank()

        // 6. Cross-refresh memory — applied ONLY on an explicit refresh: prefer never-shown
        // candidates. When they can't fill a batch, EXPAND the pool instead of recycling:
        //   6a. FREE: blend in every seed already fetched this session (pure cache, zero network)
        //       that this tap's stride sample missed.
        //   6b. NETWORK (bounded by the shared 3-fetch-per-tap budget): fetch related for seeds
        //       never used this session — the playlist's own songs first (successive taps walk the
        //       WHOLE playlist because used seeds are skipped), then previously SHOWN suggestions
        //       one hop deeper (suggestion-of-suggestion — still content-derived; depth needs no
        //       explicit bookkeeping since an id only becomes a seed after it has been shown).
        //   6c. Only if expansion adds ZERO never-shown candidates (offline / tiny corpus) fall
        //       back to recycling: clear the memory so the section never goes empty — repeats are
        //       acceptable there.
        // Same-nonce recomputes (a song was added) skip all of this — the current batch IS in
        // shownSuggestionIds, so excluding it would replace the whole visible list on every '+' add.
        // A refresh's never-shown songs stay ahead of the ones already shown when the fit ranks them (below).
        var freshGroup: Set<String>? = null
        val ordered = if (isRefresh) {
            var fresh = ranked.filter { it !in shownSuggestionIds }
            if (fresh.size < limit) {
                // 6a. Cache-wide blend — free candidates from seeds fetched on earlier taps.
                // Snapshot under the wrapper's lock: the LRU map is a synchronizedMap and parallel
                // fetch coroutines mutate it, so direct iteration could throw CME.
                val cacheSnapshot = synchronized(onlineRelatedCache) {
                    onlineRelatedCache.entries.map { it.key to it.value }
                }
                cacheSnapshot.forEach { (sid, items) ->
                    items.forEach { offerOnline(sid, it) }
                }
                // 6b. Bounded network expansion with never-used seeds.
                if (networkBudget > 0) {
                    val expansionSeeds =
                        (songIds.asSequence() +
                            shownSuggestionIds.asSequence().filter { it !in excluded })
                            .filter { it !in usedOnlineSeeds && !onlineRelatedCache.containsKey(it) }
                            .distinct()
                            .take(networkBudget)
                            .toList()
                    val fetched: List<Pair<String, List<SongItem>>> = coroutineScope {
                        expansionSeeds.map { sid ->
                            async {
                                val items = runCatching { onlineRelatedItems(sid) }
                                    .onSuccess { usedOnlineSeeds += sid }
                                    .getOrDefault(emptyList())
                                if (items.isNotEmpty()) onlineRelatedCache[sid] = items
                                sid to items
                            }
                        }.awaitAll()
                    }
                    aiMusic = iad1tya.echo.music.reco.AiMusic.learn(
                        context, fetched.flatMap { it.second }.map { iad1tya.echo.music.reco.AiMusic.track(it) }, AI_NOTES_WAIT_MS,
                    )
                    // Round-robin offer so no single expansion seed dominates the tiebreak order.
                    val maxRow = fetched.maxOfOrNull { it.second.size } ?: 0
                    for (j in 0 until maxRow) {
                        fetched.forEach { (sid, list) ->
                            list.getOrNull(j)?.let { offerOnline(sid, it) }
                        }
                    }
                }
                ranked = rank()
                val expandedFresh = ranked.filter { it !in shownSuggestionIds }
                if (expandedFresh.size > fresh.size) {
                    fresh = expandedFresh
                } else if (allowNetwork) {
                    // 6c. Network expansion yielded nothing new — recycle fallback so the section never
                    // goes empty. SKIPPED on the cache-only instant pass (Phase A, allowNetwork=false):
                    // the following background top-up may still find fresh songs, so don't wipe the
                    // no-repeat memory prematurely.
                    shownSuggestionIds.clear()
                }
            }
            val freshSet = fresh.toHashSet()
            freshGroup = freshSet
            // Row 2080: the fit below keeps this order among equals, so what was seen on earlier days ends behind what fits as well.
            seenLast(fresh, shownOnEarlierDays) + seenLast(ranked.filter { it !in freshSet }, shownOnEarlierDays)
        } else {
            seenLast(ranked.filter { it !in keptBatch }, shownOnEarlierDays)
        }

        // Row 526 (owner 2026-10-29: «mejora las canciones sugeridas»): what plainly does not belong to the playlist — another
        // style, another language, secular songs in a Christian list — goes behind everything that fits. Same ranking otherwise.
        val fitProfile = runCatching {
            val playlistEntries = playlistEntriesForFit(songIds)
            iad1tya.echo.music.reco.SuggestionFit.profileOf(
                playlistEntries,
                iad1tya.echo.music.reco.GenreCache.snapshot(context),
                name = (playlist.value ?: database.playlist(playlistId).first())?.playlist?.name,
                knowledge = fitKnowledge(),
            )
        }.getOrNull()
        // Owner 2026-12-16: the songs that clearly fit (style, language, years, faith, the list's artists) come first, then the
        // unknown ones, each in the relatedness order.
        val fitted = if (fitProfile == null) ordered else iad1tya.echo.music.reco.SuggestionFit.order(
            fitProfile,
            ordered,
            group = { id -> if (freshGroup?.contains(id) == false) 1 else 0 },
        ) { id ->
            localById[id]?.let { fitEntry(it) } ?: onlineById[id]?.let { fitEntry(it) }
        }
        if (fitProfile != null && fitProfile.judges) {
            // Counts only (AGENTS.md rule 4).
            timber.log.Timber.tag("SUGGEST").i(
                "SUGGEST_FIT styles=%s lang=%s christian=%b secular=%b era=%b moved=%d of %d",
                fitProfile.target.styles?.sorted()?.joinToString("+") ?: "unknown",
                fitProfile.target.language ?: "unknown",
                fitProfile.target.christian,
                fitProfile.secular,
                fitProfile.target.era != null,
                fitted.indices.count { fitted[it] != ordered[it] },
                ordered.size,
            )
        }

        // Row 586 (owner 2026-10-31) + owner 2026-12-10: with a profile that says something (style/language/faith), a song that
        // plainly does not belong is left out of the picks and of both backfills — including when NOTHING fits (no secular/misfit
        // filler; Christian lists never fall back to secular). An inactive/unread profile is not judged.
        // Owner 2026-12-16: a list known to be secular is judged too (proven-Christian songs stay out).
        val profileActive = fitProfile != null && fitProfile.judges
        // Owner 2026-12-15 («nada de mejoras a lo loco»): a list Aura cannot read is not padded with whatever was played
        // lately or added last — the two backfills then offer only the list's own artists.
        fun fitsPlaylist(song: Song): Boolean = when {
            fitProfile == null -> true
            // Owner 2026-12-21 (chose «Solo las que encajan seguro»): a backfill song has no relation to the list, so it must be known to fit.
            fitProfile.active -> iad1tya.echo.music.reco.SuggestionFit.surelyFits(fitProfile, fitEntry(song))
            else -> song.artists.any { it.name.trim().lowercase() in fitProfile.ownArtists }
        }
        // Owner 2026-12-15: a song already in the list under another link (its video, a remaster, a re-upload) is never offered.
        // Read unfiltered («Ocultar vídeos» hides the list's videos from the screen, not from this check).
        val inListKeys = runCatching {
            database.playlistSongs(playlistId).first()
                .mapTo(HashSet()) { iad1tya.echo.music.playback.NoRepeatKey.queueOf(it.song.song.title, it.song.artists.firstOrNull()?.name) }
        }.getOrDefault(HashSet())
        fun keyOf(id: String): String? = localById[id]?.let { iad1tya.echo.music.playback.NoRepeatKey.queueOf(it.song.title, it.artists.firstOrNull()?.name) }
            ?: onlineById[id]?.let { iad1tya.echo.music.playback.NoRepeatKey.queueOf(it.title, it.artists.firstOrNull()?.name) }
        val fittingOnly = if (profileActive) {
            fitted.filter { id ->
                val entry = localById[id]?.let { fitEntry(it) } ?: onlineById[id]?.let { fitEntry(it) }
                entry == null || iad1tya.echo.music.reco.SuggestionFit.fits(fitProfile!!, entry)
            }
        } else {
            fitted
        }
        // Owner 2026-12-21: with enough songs KNOWN to fit ([SuggestionFit.surelyFits]) to fill the footer, the unknown ones stay out;
        // with fewer, they still fill in behind them so the section never goes empty. Counted as the loop below picks: never a
        // song already in the list or picked twice under another link, and on a refresh only the never-shown ones (no repeats).
        fun pickable(ids: List<String>): Int {
            val keys = HashSet(inListKeys)
            return ids.count { id -> keyOf(id)?.let(keys::add) != false }
        }
        val sureOnly = if (fitProfile != null && fitProfile.active) {
            fittingOnly.filter { id ->
                (localById[id]?.let { fitEntry(it) } ?: onlineById[id]?.let { fitEntry(it) })
                    ?.let { iad1tya.echo.music.reco.SuggestionFit.surelyFits(fitProfile, it) } == true
            }.takeIf { sure -> pickable(sure.filter { freshGroup?.contains(it) != false }) >= FOOTER_SUGGESTIONS } ?: fittingOnly
        } else {
            fittingOnly
        }
        val fittedForPicking = if (profileActive) sureOnly else fitted

        // 5. Artist-diversity pass: greedy max 2 per primary artist; overflow appended at the tail.
        fun primaryArtist(id: String): String =
            localById[id]?.artists?.firstOrNull()?.id
                ?: onlineById[id]?.artists?.firstOrNull()?.id
                ?: id
        val perArtist = HashMap<String, Int>()
        val head = ArrayList<String>()
        val overflow = ArrayList<String>()
        val seenSongKeys = HashSet(inListKeys)
        // Row 2080: the batch on screen first, exactly as it is (its own backfills and unknown songs too); the rest only fills gaps.
        for (id in keptBatch) {
            if (keyOf(id)?.let(seenSongKeys::add) == false) continue
            perArtist.merge(primaryArtist(id), 1, Int::plus)
            head += id
        }
        for (id in fittedForPicking) {
            if (keyOf(id)?.let(seenSongKeys::add) == false) continue
            val key = primaryArtist(id)
            val n = perArtist[key] ?: 0
            if (n < 2) {
                perArtist[key] = n + 1
                head += id
            } else {
                overflow += id
            }
        }
        val chosen = (head + overflow).take(limit).toMutableList()
        // Remember how many came from RELATEDNESS (before the quickPicks pad) — the two-phase flow
        // uses this to decide whether the instant cache-only batch needs a network top-up.
        // «Ahorro de datos» keeps its previous count (row 996): what relatedness gave before the sure-only cut above.
        lastComputeRelatednessCount = minOf(limit, pickable(if (profileActive) fittingOnly else fitted))
        lastComputeFittingCount = if (profileActive && fittingOnly.isEmpty()) 0 else chosen.size
        // Owner 2026-12-16: the two backfills never offer a second version of a song already in the list or already picked.
        val chosenKeys = HashSet(inListKeys).apply { chosen.forEach { id -> keyOf(id)?.let(::add) } }
        fun newSong(song: Song) = chosenKeys.add(iad1tya.echo.music.playback.NoRepeatKey.queueOf(song.song.title, song.artists.firstOrNull()?.name))

        // 7. Recently-played backfill (quickPicks) if relatedness alone couldn't fill the batch.
        if (chosen.size < limit) {
            val chosenSet = chosen.toHashSet()
            database.quickPicks().first()
                .asSequence()
                .filter { it.id !in excluded && it.id !in chosenSet && !isDisliked(it) && fitsPlaylist(it) && newSong(it) }
                .take(limit - chosen.size)
                .forEach { qp ->
                    localById.putIfAbsent(qp.id, qp)
                    chosen += qp.id
                }
        }

        // 7b. Library backfill — LAST-resort local content so the instant Phase A pass (zero network)
        // NEVER paints blank on a freshly-imported/light-usage library, where relatedSongs is empty and
        // quickPicks is tiny. Newest-added library songs (bounded SQL LIMIT — never materialize the
        // whole library), offline-safe, excluding playlist + session songs. Runs ONLY when the batch is
        // TRULY sparse (can't even fill the footer's picks) — the sheet may show fewer than [limit]
        // real picks rather than be diluted with unrelated library songs. Backfill ids are remembered
        // so they are never recorded as "shown": if Phase B's network top-up fails, they must stay
        // suggestable on future refreshes instead of being excluded as already-seen.
        val libraryBackfillIds = mutableSetOf<String>()
        if (chosen.size < FOOTER_SUGGESTIONS) {
            val chosenSet = chosen.toHashSet()
            database.songsByCreateDateDesc(limit = 50).first()
                .asSequence()
                .filter { it.id !in excluded && it.id !in chosenSet && !isDisliked(it) && fitsPlaylist(it) && newSong(it) }
                .take(limit - chosen.size)
                .forEach { lib ->
                    localById.putIfAbsent(lib.id, lib)
                    chosen += lib.id
                    libraryBackfillIds += lib.id
                }
        }
        lastComputeBackfillIds = libraryBackfillIds

        val result = chosen.mapNotNull { id ->
            localById[id] ?: onlineById[id]?.let { resolveOnlineSong(it) }
        }
        if (isRefresh) currentBatch = LinkedHashMap()
        result.forEach { currentBatch.putIfAbsent(it.id, it) }
        // Row 2080: why each one is here — the list's song it is related to; a backfill or a relation to a former suggestion has none.
        val ownIds = songIds.toHashSet()
        val seedOf = chosen.mapNotNull { id -> seedHits[id]?.firstOrNull { it in ownIds }?.let { id to it } }.toMap()
        if (seedOf.isNotEmpty()) {
            val titles = listTitles()
            _suggestionReasons.update { old -> old + seedOf.mapNotNull { (id, sid) -> titles[sid]?.let { id to it } } }
        }
        // Freshness of the HEAD (the footer's picks), measured BEFORE any recording below mutates
        // shownSuggestionIds — the two-phase flow reads this to decide if Phase B must escalate.
        lastComputeFreshHeadCount =
            result.take(FOOTER_SUGGESTIONS).count { it.id !in shownSuggestionIds }
        // Record the batch as "shown" (and latch the nonce) ONLY for explicit refreshes AND only when
        // this compute is the one the user keeps (recordShown) — same-nonce recomputes must not feed
        // the exclusion memory, and the instant Phase A defers recording to the flow so a following
        // network top-up records the batch actually shown. Library-backfill padding is filtered out:
        // it was never a real pick, so it must not enter the no-repeat memory.
        if (isRefresh && recordShown) {
            recordBatchShown(result.map { it.id }.filter { it !in libraryBackfillIds }, seed)
        }
        return result
    }

    /** Record a suggestion batch as shown (feeding infinite-no-repeat) and latch its nonce. Capped at
     *  the ~1000 most-recent shown ids (LinkedHashSet insertion order ≈ recency; order only matters for
     *  recycling): trimmed old ids simply become suggestable again, which the recycle fallback tolerates
     *  by design. Only called from the (serialized) suggestions flow. */
    private fun recordBatchShown(resultIds: List<String>, nonce: Int) {
        shownSuggestionIds += resultIds
        if (shownSuggestionIds.size > 1000) {
            val iterator = shownSuggestionIds.iterator()
            repeat(shownSuggestionIds.size - 1000) {
                iterator.next()
                iterator.remove()
            }
        }
        lastAppliedNonce = nonce
    }

    private suspend fun listTitles(): Map<String, String> =
        playlistSongs.value.ifEmpty { database.playlistSongs(playlistId).first() }.associate { it.song.id to it.song.song.title }

    /**
     * «Mezcla inteligente» (owner-approved, like Spotify's Smart Shuffle): the [songs] not yet heard in this lap ([heardIds] =
     * the lap's memory, empty to start over), shuffled, with K (computed on them) new songs woven in at positions 3, 6, 9… —
     * see [iad1tya.echo.music.playback.SmartMixWeave]. Built here so the player only has to play it in order. [onReady] gets
     * the queue and how many of it are suggestions: with the whole lap heard the queue is only suggestions; an empty queue
     * (no suggestion found then) or 0 suggestions both mean the caller plays the ordinary shuffle instead. [isFullyCached] = MusicService.isSongFullyCached (off the main thread).
     */
    fun buildSmartMix(
        songs: List<PlaylistSong>,
        heardIds: Set<String>,
        isFullyCached: (String) -> Boolean,
        onReady: (items: List<androidx.media3.common.MediaItem>, suggestions: Int) -> Unit,
    ) {
        if (_smartMixBuilding.value) return
        _smartMixBuilding.value = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // What playQueue would drop AFTER the weave (a duplicate row, a video while «hide videos» / data saver is on,
                // an unavailable song not on disk) goes before it, so the queue that plays keeps one suggestion in three and
                // never two together.
                val prefs = context.dataStore.data.first()
                val hideVideos = (prefs[HideVideoSongsKey] ?: false) ||
                    (prefs[iad1tya.echo.music.constants.DataSaverEnabledKey] ?: false)
                val unavailableIds = iad1tya.echo.music.utils.UnavailableSongs.ids.value
                val playable = iad1tya.echo.music.playback.SmartMixWeave.playableOwn(
                    songs,
                    id = { it.song.id },
                    isHidden = { hideVideos && it.song.song.isVideo },
                    isUnavailable = { it in unavailableIds && !isFullyCached(it) },
                )
                val own = iad1tya.echo.music.playback.SmartMixWeave.orderOwn(
                    playable,
                    heard = { it.song.id in heardIds },
                    artistOf = { ps -> ps.song.artists.firstOrNull()?.let { it.id.ifBlank { it.name } } },
                    random = kotlin.random.Random.Default,
                )
                // Owner 2026-12-21 («si ya escuché todas las canciones … tiene que continuar de acuerdo a su contenido … sin repetir
                // nada»): with the whole lap heard, the mix is only new songs that fit the list, never the list again.
                val allHeard = own.isEmpty() && playable.isNotEmpty()
                val k = if (allHeard) {
                    iad1tya.echo.music.playback.SmartMixWeave.MAX_SUGGESTIONS
                } else {
                    iad1tya.echo.music.playback.SmartMixWeave.suggestionCount(own.size)
                }
                val suggestions = if (k > 0) {
                    runCatching { smartMixSuggestions(songs.mapTo(HashSet()) { it.song.id }, k, hideVideos) }.getOrDefault(emptyList())
                        .let { found -> iad1tya.echo.music.reco.AiMusic.without(context, found, "smart_mix", AI_NOTES_WAIT_MS) { mi -> mi.metadata?.let { iad1tya.echo.music.reco.AiMusic.track(it) } } }
                } else {
                    emptyList()
                }
                val items = if (allHeard) {
                    suggestions
                } else {
                    val tempos = measuredTempos(context)
                    // Row 2080: then neighbours of close tempo, among the own songs «Transición DJ» already measured.
                    iad1tya.echo.music.playback.SmartMixWeave.smoothTempo(
                        iad1tya.echo.music.playback.SmartMixWeave.weave(own.map { it.song.toMediaItem() }, suggestions),
                        tempoOf = { if (iad1tya.echo.music.playback.SmartMix.isSuggestion(it)) null else tempos[it.mediaId] },
                        artistOf = { it.metadata?.artists?.firstOrNull()?.name?.lowercase() },
                    )
                }
                withContext(Dispatchers.Main) { onReady(items, items.size - own.size) }
            } finally {
                _smartMixBuilding.value = false
            }
        }
    }

    private val _smartMixBuilding = MutableStateFlow(false)

    /** True while [buildSmartMix] works: the screen shows it on «Aleatorio» and takes no second request. */
    val smartMixBuilding: StateFlow<Boolean> = _smartMixBuilding

    /**
     * Up to [limit] suggestions for the smart mix, as queue items marked [iad1tya.echo.music.models.MediaMetadata.smartMixSuggestion]:
     * first the suggestions this list already computed ([sheetSuggestedSongs]), then — only when they fall short — the
     * related songs already fetched this session and at most 3 more related fetches (the engine's own per-tap bound). Never a
     * song of the list, of the library or liked, «No me gusta» or unavailable ([iad1tya.echo.music.playback.SmartMixWeave.pickSuggestions]).
     */
    private suspend fun smartMixSuggestions(
        playlistIds: Set<String>,
        limit: Int,
        hideVideos: Boolean,
    ): List<androidx.media3.common.MediaItem> {
        val disliked = runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())
        // Row 2080: read again here — «Quitar sugerencia» in the player writes it while this screen is still alive.
        rejectedBefore = runCatching {
            iad1tya.echo.music.reco.SuggestionMemory.rejected(iad1tya.echo.music.reco.SuggestionMemory.read(context), playlistId)
        }.getOrDefault(rejectedBefore)
        val excluded = playlistIds + sessionAddedIds + dismissedSuggestions.value + rejectedBefore
        val unavailable: (String) -> Boolean = { iad1tya.echo.music.utils.UnavailableSongs.isUnavailable(it) }
        // Row 996: the first open's top-up is still running — wait for it (same cap) instead of a second set of lookups.
        val pendingFirstLoad = firstLoadTopUp
        val waited = pendingFirstLoad?.let { job ->
            withTimeoutOrNull(SMART_MIX_ONLINE_TIMEOUT_MS) { runCatching { job.await() }.getOrNull() }
        }
        // Row 2140: a mix brings no AI-generated music.
        var aiMusic = iad1tya.echo.music.reco.AiMusic.knowledge(context)
        val local = iad1tya.echo.music.playback.SmartMixWeave.pickSuggestions(
            candidates = waited ?: sheetSuggestedSongs.value,
            limit = limit,
            id = { it.id },
            excludedIds = excluded,
            // Owner 2026-12-21 («sin repetir nada»): a song already heard (any play) is not suggested again either.
            isOwned = { it.song.liked || it.song.inLibrary != null || it.song.totalPlayTime > 0 },
            isDisliked = {
                aiMusic.isAi(iad1tya.echo.music.reco.AiMusic.track(it)) || iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, it)
            },
            isUnavailable = unavailable,
            isHidden = { hideVideos && it.song.isVideo },
        )
        val picked = local.mapTo(ArrayList<androidx.media3.common.MediaItem>()) {
            it.toMediaMetadata().copy(smartMixSuggestion = true).toMediaItem()
        }
        val listReasons = _suggestionReasons.value
        iad1tya.echo.music.playback.SmartMix.rememberReasons(
            local.map { it.id },
            local.mapNotNull { song -> listReasons[song.id]?.let { song.id to it } }.toMap(),
        )
        if (picked.size >= limit) return picked

        val taken = excluded + local.map { it.id }
        val fitProfile = runCatching {
            iad1tya.echo.music.reco.SuggestionFit.profileOf(
                playlistEntriesForFit(playlistIds.toList()),
                iad1tya.echo.music.reco.GenreCache.snapshot(context),
                name = (playlist.value ?: database.playlist(playlistId).first())?.playlist?.name,
                knowledge = fitKnowledge(),
            )
        }.getOrNull()
        val profileActive = fitProfile != null && fitProfile.judges
        // Owner 2026-12-16: a song already in the list, or already woven in, is not offered again under another link.
        fun itemKey(item: SongItem) = iad1tya.echo.music.playback.NoRepeatKey.queueOf(item.title, item.artists.firstOrNull()?.name)
        val mixKeys = runCatching {
            database.playlistSongs(playlistId).first()
                .mapTo(HashSet()) { iad1tya.echo.music.playback.NoRepeatKey.queueOf(it.song.song.title, it.song.artists.firstOrNull()?.name) }
        }.getOrDefault(HashSet()).apply {
            local.forEach { add(iad1tya.echo.music.playback.NoRepeatKey.queueOf(it.song.title, it.artists.firstOrNull()?.name)) }
        }
        val titles = listTitles()
        fun pickOnline(bySeed: Map<String, List<SongItem>>) {
            val found = bySeed.values.flatten()
            val items = found.filter { itemKey(it) !in mixKeys }.distinctBy(::itemKey)
            val candidates = if (!profileActive) {
                items
            } else {
                items.filter { item -> iad1tya.echo.music.reco.SuggestionFit.fits(fitProfile!!, fitEntry(item)) }
            }
            val more = iad1tya.echo.music.playback.SmartMixWeave.pickSuggestions(
                candidates = candidates,
                limit = limit - picked.size,
                id = { it.id },
                excludedIds = taken + picked.map { it.mediaId },
                isOwned = { item ->
                    database.getSongByIdBlocking(item.id)?.song?.let { it.liked || it.inLibrary != null || it.totalPlayTime > 0 } == true
                },
                isDisliked = { item ->
                    aiMusic.isAi(item) || iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, item.id, item.artists.map { it.id }, item.album?.id, item.title, item.artists.firstOrNull()?.name)
                },
                isUnavailable = unavailable,
                isHidden = { item -> hideVideos && item.toMediaMetadata().isVideoSong },
            )
            more.forEach {
                mixKeys += itemKey(it)
                picked += it.toMediaMetadata().copy(smartMixSuggestion = true).toMediaItem()
            }
            iad1tya.echo.music.playback.SmartMix.rememberReasons(
                more.map { it.id },
                more.mapNotNull { song ->
                    bySeed.entries.firstOrNull { (sid, list) -> sid in titles && list.any { it.id == song.id } }
                        ?.let { song.id to titles.getValue(it.key) }
                }.toMap(),
            )
        }

        pickOnline(synchronized(onlineRelatedCache) { onlineRelatedCache.toMap() })
        if (picked.size >= limit || pendingFirstLoad != null) return picked
        val seeds = playlistIds.shuffled()
            .filter { it !in usedOnlineSeeds && !onlineRelatedCache.containsKey(it) }
            .take(3)
        // Bounded: the user is waiting for music. What has not arrived by then is simply not used.
        val fetched = withTimeoutOrNull(SMART_MIX_ONLINE_TIMEOUT_MS) {
            coroutineScope {
                seeds.map { sid ->
                    async {
                        runCatching { onlineRelatedItems(sid) }
                            .onSuccess { usedOnlineSeeds += sid }
                            .getOrDefault(emptyList())
                            .also { if (it.isNotEmpty()) onlineRelatedCache[sid] = it }
                            .let { sid to it }
                    }
                }.awaitAll()
            }
        }.orEmpty()
        aiMusic = iad1tya.echo.music.reco.AiMusic.learn(
            context, fetched.flatMap { it.second }.map { iad1tya.echo.music.reco.AiMusic.track(it) }, AI_NOTES_WAIT_MS,
        )
        pickOnline(fetched.toMap())
        return picked
    }

    /** Raw online-related candidates for one seed (YouTube's own relatedness). No DB writes here —
     *  only the songs that make the FINAL list get persisted (see [resolveOnlineSong]). */
    private suspend fun onlineRelatedItems(seedId: String): List<SongItem> {
        // Row 996: reopening a list reuses what this process already fetched for the seed (bounded, 6 h).
        RelatedSeedMemo.get(seedId)?.let { return it }
        val next = YouTube.next(WatchEndpoint(videoId = seedId)).getOrNull()
        val fromNext = next?.items.orEmpty()
        val endpoint = next?.relatedEndpoint
        val related = endpoint?.let { YouTube.related(it).getOrNull() }
        val fromRelated = related?.songs.orEmpty()
        val items = (fromNext + fromRelated).distinctBy { it.id }
        iad1tya.echo.music.reco.AiMusic.prefetch(context, items.map { iad1tya.echo.music.reco.AiMusic.track(it) })
        // Only a complete answer is kept: a failed call (offline) must be retried later, not remembered as empty.
        if (next != null && (endpoint == null || related != null)) RelatedSeedMemo.put(seedId, items)
        return items
    }

    /** Persist an online suggestion (at most one insert per id per session; insert() is
     *  IGNORE-on-conflict and never clobbers liked/library flags) and resolve it as a [Song] so the
     *  "+" (add-by-id) path can find it. */
    private suspend fun resolveOnlineSong(item: SongItem): Song? {
        if (item.id !in insertedOnlineIds) {
            database.insert(item.toMediaMetadata())
            insertedOnlineIds += item.id
        }
        return database.song(item.id).first()
    }

    init {
        viewModelScope.launch {

            playlist.first { it != null }?.playlist?.browseId?.let { browseId ->
                syncUtils.syncPlaylist(browseId, playlistId)
            }
        }

        // "Artistas destacados" avatars (owner 2026-10-15: «no carga la portada de todos los artistas»). The artists
        // come from the songs' artist rows, which have NO thumbnail until someone opens that artist's page — so the
        // row drew the empty placeholder for most of them. Fetch the missing ones from YouTube, once per artist per
        // screen, and store them: the row re-emits by itself (Room invalidates the relation), and the next playlist
        // finds them already filled. Nothing user-visible is logged.
        // Row 1003 (owner 2026-12-06, «no siempre cargan todas las portadas»): an artist without a channel id is found by name
        // (ArtistPhotoByName), and only an answer settles an artist: a failed lookup is asked again when the row is shown again or
        // the network comes back (PhotoRetryGate), never in a loop.
        viewModelScope.launch(Dispatchers.IO) {
            val settled = HashSet<String>()
            val gate = PhotoRetryGate()
            combine(featuredArtists, NetworkState.online, NetworkState.epoch, featuredArtistsShown) { artists, _, _, _ -> artists }.collect { artists ->
                for (artist in artists) {
                    if (!artist.thumbnailUrl.isNullOrBlank() || artist.id in settled) continue
                    if (!artist.isYouTubeArtist) {
                        val answer = ArtistPhotoByName.fill(context, database, artist)
                        if (answer is ArtistPhotoByName.Answer.Photo) featuredPhotos.value = featuredPhotos.value + (artist.id to answer.url)
                        if (answer.settles) settled += artist.id
                        continue
                    }
                    if (!NetworkState.online.value || !gate.mayTry(artist.id, NetworkState.epoch.value, SystemClock.elapsedRealtime())) continue
                    val epoch = NetworkState.epoch.value
                    val page = runCatching { YouTube.artist(artist.id).getOrNull() }.getOrNull()
                    if (page == null) {
                        gate.failed(artist.id, epoch, SystemClock.elapsedRealtime())
                        continue
                    }
                    settled += artist.id
                    val thumbnail = page.artist.thumbnail
                        ?.takeIf { it.isNotBlank() }
                        ?.resize(544, 544)
                        ?: continue
                    featuredPhotos.value = featuredPhotos.value + (artist.id to thumbnail)
                    database.query {
                        getArtistById(artist.id)
                            ?.takeIf { it.thumbnailUrl.isNullOrBlank() }
                            ?.let { update(it.copy(thumbnailUrl = thumbnail, lastUpdateTime = java.time.LocalDateTime.now())) }
                    }
                }
            }
        }

        viewModelScope.launch {
            val sortedSongs =
                playlistSongs.first().sortedWith(compareBy({ it.map.position }, { it.map.id }))
            database.transaction {
                sortedSongs.forEachIndexed { index, playlistSong ->
                    if (playlistSong.map.position != index) {
                        update(playlistSong.map.copy(position = index))
                    }
                }
            }
        }
    }
}
