package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.models.filterYoutubeShorts
import com.music.innertube.pages.SearchSummaryPage
import com.music.innertube.utils.YouTubeUrlParser
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.dislike.DislikeMatch
import iad1tya.echo.music.dislike.DislikeStore
import iad1tya.echo.music.models.ItemsPage
import iad1tya.echo.music.reco.SearchMemory
import iad1tya.echo.music.releaseradar.dislikedArtistNames
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.getNonBlocking
import iad1tya.echo.music.utils.privacySafeSummary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber
import javax.inject.Inject

/**
 * Buscar while typing (registry row 977, owner 2026-12-06: «mientras escribo debe comportarse como la búsqueda de la app
 * Levyra-deepsound»). Every keystroke starts over and cancels what the previous one was doing (`collectLatest`), so a late
 * answer for an old query is never shown; each answer is also checked against the query it was asked for.
 *
 * Per keystroke, from [LiveSearchRules.MIN_CHARS] characters:
 *  1. at once: a remembered answer for this query ([LiveSearchRules.MemoCache], 5 min), or the previous results while the
 *     new ones load if one query grew out of the other; the matching history and the library matches (Room, no network);
 *  2. after [LiveSearchRules.SUGGESTION_DEBOUNCE_MS]: the suggestion call — query suggestions plus the songs, artists and
 *     albums it already names, shown as provisional results;
 *  3. when those suggestions arrive, or [LiveSearchRules.FULL_SEARCH_CAP_MS] after the keystroke at the latest: the full search
 *     (the same `searchSummary` and the same filters as the results page), which follows them (row 2287).
 * One character only brings the history and the suggestions. A pasted link is not searched here (the panel that fetches the
 * item it names handles it). The query text is user data: it is never logged.
 */
@HiltViewModel
class LiveSearchViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    dislikeStore: DislikeStore,
) : ViewModel() {
    /** What the field holds; the panel writes it on every keystroke. */
    val query = MutableStateFlow("")

    /** null = «Todo»; a type chip loads that type's own paged search ([filtered]). */
    val filter = MutableStateFlow<YouTube.SearchFilter?>(null)

    private val _state = MutableStateFlow(LiveSearchState())
    val state: StateFlow<LiveSearchState> = _state.asStateFlow()

    private val _filtered = MutableStateFlow(LiveFilteredPage())
    val filtered: StateFlow<LiveFilteredPage> = _filtered.asStateFlow()

    private val retries = MutableStateFlow(0)
    private var moreJob: Job? = null

    private val suggestionMemo =
        LiveSearchRules.MemoCache<LiveSuggestions>(LiveSearchRules.SUGGESTION_MEMO, LiveSearchRules.MEMO_TTL_MS)
    private val resultMemo =
        LiveSearchRules.MemoCache<SearchSummaryPage>(LiveSearchRules.RESULT_MEMO, LiveSearchRules.MEMO_TTL_MS)

    private val artistPages = SearchArtistPages(context)

    // The cover already looked up for a chip's text (null = it names nothing with one): no text is asked twice.
    private val artMemory = object : LinkedHashMap<String, YTItem?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YTItem?>?) = size > ART_MEMORY
    }

    // Row 2040: an artist in «No recomendar» is neither suggested nor moved up by what was learned of the searches.
    private val hiddenArtists: StateFlow<Pair<DislikeStore.Disliked, Set<String>>> = dislikeStore.disliked
        .map { d ->
            d to (if (d.artists.isEmpty()) emptySet<String>() else runCatching { dislikedArtistNames(database, d) }.getOrDefault(emptySet()))
        }
        .catch { emit(DislikeStore.Disliked() to emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, DislikeStore.Disliked() to emptySet())

    private suspend fun learned(): SearchMemory.Learned =
        hiddenArtists.value.let { (disliked, names) ->
            SearchMemory.learned(context, disliked, names, hideVideos = context.dataStore.getNonBlocking(HideVideoSongsKey, false))
        }

    init {
        viewModelScope.launch { SearchMemory.seedOnce(context, database) }
        viewModelScope.launch {
            combine(query.map(LiveSearchRules::clean).distinctUntilChanged(), retries) { text, _ -> text }
                .collectLatest { text -> search(text) }
        }
        viewModelScope.launch {
            combine(query.map(LiveSearchRules::clean).distinctUntilChanged(), filter, retries) { text, f, _ -> text to f }
                .collectLatest { (text, f) -> loadFiltered(text, f) }
        }
    }

    /** The full search (or the type chip's page) failed: ask again for the same text. */
    fun retry() {
        retries.value++
    }

    private data class Flags(val hideExplicit: Boolean, val hideVideos: Boolean, val hideShorts: Boolean) {
        /** The remembered answers were filtered with these flags: another combination is another entry. */
        fun memoKey(key: String) = "${if (hideExplicit) 1 else 0}${if (hideVideos) 1 else 0}${if (hideShorts) 1 else 0}|$key"
    }

    // The process snapshot, not a DataStore read: this runs on every keystroke (see OnlineSearchSuggestionViewModel).
    private fun flags() = Flags(
        hideExplicit = context.dataStore.getNonBlocking(HideExplicitKey, false),
        hideVideos = context.dataStore.getNonBlocking(HideVideoSongsKey, false),
        hideShorts = context.dataStore.getNonBlocking(HideYoutubeShortsKey, false),
    )

    private fun publish(next: LiveSearchState, flags: Flags) {
        _state.value = next.copy(view = LiveSearchRules.view(next, flags.hideVideos))
    }

    /** Applies [change] only while [key] is still the query on screen. */
    private fun update(key: String, flags: Flags, change: (LiveSearchState) -> LiveSearchState) {
        val now = _state.value
        if (now.key != key) return
        publish(change(now), flags)
    }

    private suspend fun search(text: String) {
        val key = LiveSearchRules.key(text)
        val previous = _state.value
        if (key.isEmpty() || YouTubeUrlParser.parse(text) != null) {
            // Cleared (row 976) or a link: whatever is typed next is another search, so it starts on «Todo».
            if (previous.key.isNotEmpty()) filter.value = null
            _state.value = LiveSearchState(text = text, key = key)
            return
        }
        val flags = flags()
        val memoKey = flags.memoKey(key)
        val searchable = LiveSearchRules.isSearchable(text)
        val related = LiveSearchRules.related(previous.key, key)
        val learned = learned()
        // Another search (not a letter typed or deleted on the same one) starts on «Todo».
        if (!related && previous.key.isNotEmpty()) filter.value = null
        val cachedSuggestions = suggestionMemo.get(memoKey)?.let { it.copy(items = withoutHidden(it.items, key)) }
        val cachedSummary = if (searchable) resultMemo.get(memoKey) else null
        publish(
            LiveSearchState(
                text = text,
                key = key,
                history = if (related) previous.history else emptyList(),
                suggestions = cachedSuggestions ?: previous.suggestions,
                page = previous.page,
                summary = cachedSummary ?: previous.summary,
                summaryKey = if (cachedSummary != null) key else previous.summaryKey,
                library = if (searchable) previous.library else emptyList(),
                libraryKey = if (searchable) previous.libraryKey else "",
                loading = searchable && cachedSummary == null,
                art = previous.art.filterKeys { it in previous.view.chips } + SearchMemory.art(text, learned),
                learned = learned,
            ),
            flags,
        )
        coroutineScope {
            // The 3 latest searches that start the same, kept live so ✕ and «Borrar todo» show at once.
            launch {
                database.searchHistory(text)
                    .map { it.take(HISTORY_ROWS) }
                    .distinctUntilChanged()
                    .collect { history -> update(key, flags) { it.copy(history = history) } }
            }
            val suggestions = async {
                cachedSuggestions ?: run {
                    delay(LiveSearchRules.SUGGESTION_DEBOUNCE_MS)
                    fetchSuggestions(text, key, flags)?.also { suggestionMemo.put(memoKey, it) }
                        ?.let { it.copy(items = withoutHidden(it.items, key)) }
                }
            }
            launch {
                val answer = suggestions.await() ?: return@launch
                update(key, flags) { it.copy(suggestions = answer) }
                if (searchable) launch { loadPage(key, flags) }
                loadArt(key, flags)
            }
            if (!searchable) return@coroutineScope
            launch { loadLibrary(text, key, flags) }
            if (cachedSummary == null) {
                // The full search starts when the suggestions are in, or at the cap if they are slow.
                withTimeoutOrNull(LiveSearchRules.FULL_SEARCH_CAP_MS) { suggestions.join() }
                loadSummary(text, key, memoKey, flags)
            }
        }
    }

    private suspend fun fetchSuggestions(text: String, key: String, flags: Flags): LiveSuggestions? {
        val result = YouTube.searchSuggestions(text, asAccount = true)
        currentCoroutineContext().ensureActive()
        val answer = result.getOrNull() ?: return null
        return LiveSuggestions(
            key = key,
            queries = answer.queries,
            items = answer.recommendedItems
                .distinctBy { it.id }
                .filterExplicit(flags.hideExplicit)
                .filterVideoSongs(flags.hideVideos)
                .let { UnavailableSongs.playableOnly(it) },
        )
    }

    /**
     * Row 2287: while typing, the artists in «No recomendar» are not suggested, as on the PC. One written whole ([key]) is searched on
     * purpose, and stays.
     */
    private fun withoutHidden(items: List<YTItem>, key: String): List<YTItem> = hiddenArtists.value.let { (disliked, names) ->
        items.filterNot { DislikeMatch.byDislikedArtist(disliked, it, names) && !(it is ArtistItem && LiveSearchRules.key(it.title) == key) }
    }

    /** The music of the best match's artist, for what the suggestions leave empty. */
    private suspend fun loadPage(key: String, flags: Flags) {
        val now = _state.value
        val artistId = LiveSearchRules.pageArtist(now) ?: return
        if (now.key != key || now.page?.artistId == artistId) return
        val page = artistPages.of(artistId) ?: return
        val fill = SearchPrediction.page(artistId, page) { items ->
            UnavailableSongs.playableOnly(withoutHidden(items, key))
                .filterExplicit(flags.hideExplicit)
                .filterVideoSongs(flags.hideVideos)
        }
        update(key, flags) { it.copy(page = fill) }
    }

    private suspend fun loadSummary(text: String, key: String, memoKey: String, flags: Flags) {
        // The results page's 3 tries with a growing pause; the next keystroke cancels them.
        var page: SearchSummaryPage? = null
        var attempt = 0
        while (page == null && attempt < SUMMARY_TRIES) {
            if (attempt > 0) delay(SUMMARY_RETRY_MS * attempt)
            val result = YouTube.searchSummary(text)
            currentCoroutineContext().ensureActive()
            page = result.getOrNull()?.let { found ->
                UnavailableSongs.playableOnly(
                    found.filterExplicit(flags.hideExplicit).filterVideoSongs(flags.hideVideos).filterYoutubeShorts(flags.hideShorts),
                )
            }
            if (page == null) {
                result.exceptionOrNull()?.takeIf { it !is CancellationException }?.let {
                    Timber.w("LiveSearch: full search failed (try %d): %s", attempt + 1, privacySafeSummary(it))
                }
            }
            attempt++
        }
        val answer = page
        if (answer == null) {
            update(key, flags) { it.copy(loading = false, failed = true) }
            return
        }
        resultMemo.put(memoKey, answer)
        update(key, flags) { it.copy(summary = answer, summaryKey = key, loading = false, failed = false) }
    }

    private suspend fun loadLibrary(text: String, key: String, flags: Flags) {
        val preview = LocalSearchViewModel.PREVIEW_SIZE
        val found = combine(
            database.searchSongs(text, preview),
            database.searchArtists(text, preview),
            database.searchAlbums(text, preview),
            database.searchPlaylists(text, preview),
        ) { songs, artists, albums, playlists ->
            (songs.filterNot { flags.hideVideos && it.song.isVideo } + artists + albums + playlists)
                .distinctBy { it.id }
                .take(LiveSearchRules.LIBRARY_LIMIT)
        }.first()
        update(key, flags) { it.copy(library = found, libraryKey = key) }
    }

    /**
     * The cover of what each chip names: from what is already on screen at once, the rest only once the typing pauses (the next
     * keystroke cancels this), a few at a time.
     */
    private suspend fun loadArt(key: String, flags: Flags) {
        fun known(): HashMap<String, YTItem> {
            val now = _state.value
            val onScreen = (now.view.sections.all() + now.suggestions?.items.orEmpty()).associateBy { it.title.lowercase() }
            val art = HashMap(now.art)
            now.view.chips.forEach { text -> (artMemory[text] ?: onScreen[text.lowercase()])?.let { art[text] = it } }
            return art
        }
        var art = known()
        update(key, flags) { it.copy(art = art.toMap()) }
        delay(ART_PAUSE_MS)
        art = known()
        val unknown = _state.value.view.chips.filter { it !in art && !artMemory.containsKey(it) }
        unknown.chunked(ART_PARALLEL).forEach { chunk ->
            val found = coroutineScope {
                chunk.map { text -> async { text to suggestionArt(text, flags) } }.awaitAll()
            }
            currentCoroutineContext().ensureActive()
            found.forEach { (text, item) -> if (item != null) art[text] = item }
            update(key, flags) { it.copy(art = art.toMap()) }
        }
    }

    private suspend fun suggestionArt(text: String, flags: Flags): YTItem? {
        val result = YouTube.searchSuggestions(text)
        currentCoroutineContext().ensureActive()
        val item = result.getOrNull()?.recommendedItems
            ?.filterExplicit(flags.hideExplicit)
            ?.filterVideoSongs(flags.hideVideos)
            ?.firstOrNull()
        if (result.isSuccess) artMemory[text] = item
        return item
    }

    // ── A type chip: that type's own paged search, as the results page's chips ────────────────────────────────────────────

    private suspend fun loadFiltered(text: String, filter: YouTube.SearchFilter?) {
        if (filter == null || !LiveSearchRules.isSearchable(text) || YouTubeUrlParser.parse(text) != null) {
            _filtered.value = LiveFilteredPage()
            return
        }
        val key = LiveSearchRules.key(text)
        val now = _filtered.value
        if (now.key == key && now.filter == filter && now.page != null && !now.failed) return
        // The previous page of the same chip stays on screen while the new one loads.
        _filtered.value = if (now.filter == filter) now.copy(loading = true, failed = false) else LiveFilteredPage(loading = true)
        delay(LiveSearchRules.SUGGESTION_DEBOUNCE_MS)
        val flags = flags()
        val result = YouTube.search(text, filter)
        currentCoroutineContext().ensureActive()
        val answer = result.getOrNull()
        _filtered.value = if (answer == null) {
            // The page kept while loading belongs to an earlier query: it goes, and the chip offers «Reintentar» instead.
            LiveFilteredPage(key = key, filter = filter, failed = true)
        } else {
            LiveFilteredPage(
                key = key,
                filter = filter,
                page = ItemsPage(
                    SearchMemory.lift(text, filterItems(answer.items.distinctBy { it.id }, filter, flags), learned()),
                    answer.continuation,
                ),
            )
        }
    }

    /** The next page of the type chip, when its loading row comes into view. */
    fun loadMore() {
        val now = _filtered.value
        val page = now.page ?: return
        val continuation = page.continuation ?: return
        val filter = now.filter ?: return
        if (moreJob?.isActive == true) return
        moreJob = viewModelScope.launch {
            val answer = YouTube.searchContinuation(continuation).getOrNull() ?: return@launch
            val current = _filtered.value
            val currentPage = current.page
            if (current.key != now.key || current.filter != filter || currentPage?.continuation != continuation) return@launch
            _filtered.value = current.copy(
                page = ItemsPage(
                    (currentPage.items + filterItems(answer.items, filter, flags())).distinctBy { it.id },
                    answer.continuation,
                ),
            )
        }
    }

    // The same filtering as the results page's chips (OnlineSearchViewModel.loadFiltered): the Vídeos chip ignores «Ocultar vídeos».
    private fun filterItems(items: List<YTItem>, filter: YouTube.SearchFilter, flags: Flags): List<YTItem> =
        UnavailableSongs.playableOnly(items)
            .filterExplicit(flags.hideExplicit)
            .let { if (filter == YouTube.SearchFilter.FILTER_VIDEO) it else it.filterVideoSongs(flags.hideVideos) }
            .filterYoutubeShorts(flags.hideShorts)

    private companion object {
        const val HISTORY_ROWS = 3
        const val SUMMARY_TRIES = 3
        const val SUMMARY_RETRY_MS = 700L
        const val ART_PAUSE_MS = 350L
        const val ART_PARALLEL = 4
        const val ART_MEMORY = 200
    }
}

/** A type chip's page for the query [key] (null page = not loaded yet). */
data class LiveFilteredPage(
    val key: String = "",
    val filter: YouTube.SearchFilter? = null,
    val page: ItemsPage? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
)
