

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.utils.YouTubeUrlParser
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.SearchHistory
import iad1tya.echo.music.reco.SearchMemory
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.getNonBlocking
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class OnlineSearchSuggestionViewModel
@Inject
constructor(
    @ApplicationContext val context: Context,
    database: MusicDatabase,
    dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
) : ViewModel() {
    val query = MutableStateFlow("")

    // Owner 2026-12-17: the songs, albums and artists YouTube recommends while typing leave out artists with «No recomendar»
    // (the search results themselves are not filtered: the user searched on purpose). Kept live, read per keystroke.
    private val hiddenArtists: StateFlow<Pair<iad1tya.echo.music.dislike.DislikeStore.Disliked, Set<String>>> = dislikeStore.disliked
        .map { d ->
            d to (if (d.artists.isEmpty()) emptySet<String>() else runCatching { iad1tya.echo.music.releaseradar.dislikedArtistNames(database, d) }.getOrDefault(emptySet()))
        }
        .catch { emit(iad1tya.echo.music.dislike.DislikeStore.Disliked() to emptySet()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, iad1tya.echo.music.dislike.DislikeStore.Disliked() to emptySet())

    private fun YTItem.byHiddenArtist(): Boolean =
        hiddenArtists.value.let { (d, names) -> iad1tya.echo.music.dislike.DislikeMatch.byDislikedArtist(d, this, names) }
    private val _viewState = MutableStateFlow(SearchSuggestionViewState())
    val viewState = _viewState.asStateFlow()

    private val artistPages = SearchArtistPages(context)

    // The cover already looked up for a suggestion text (null = it names nothing with one): no text is asked twice.
    private val suggestionArtMemory = object : LinkedHashMap<String, YTItem?>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, YTItem?>?) = size > SUGGESTION_ART_MEMORY
    }

    init {
        viewModelScope.launch { SearchMemory.seedOnce(context, database) } // Row 2040
        viewModelScope.launch {
            query
                // Near-instant, YouTube-style suggestions from the very first letter. 80 ms is short
                // enough to feel immediate yet still coalesces a fast burst of keystrokes; flatMapLatest
                // cancels any in-flight request when the next character arrives, so no request pile-up.
                .debounce(80)
                .flatMapLatest { query ->
                    if (query.isEmpty()) {
                        database.searchHistory().map { history ->
                            SearchSuggestionViewState(
                                history = history,
                            )
                        }
                    } else {
                        val parsedUrl = YouTubeUrlParser.parse(query)
                        // getNonBlocking, no get: `get` es `runBlocking { data.first() }` y pasa por el
                        // actor del DataStore, esperando detrás de cualquier edit{} en vuelo. Eran DOS
                        // lecturas bloqueantes de disco POR TECLA en la ruta más sensible a la latencia
                        // de toda la app. El snapshot de proceso existe justo para esto.
                        val hideExplicit = context.dataStore.getNonBlocking(HideExplicitKey, false)
                        val hideVideoSongs = context.dataStore.getNonBlocking(HideVideoSongsKey, false)

                        // Row 2040: what he searches and opens, even with the visible history deleted. A link is no search.
                        val learned = if (parsedUrl != null) SearchMemory.Learned.EMPTY else {
                            hiddenArtists.value.let { (d, names) -> SearchMemory.learned(context, d, names, hideVideos = hideVideoSongs) }
                        }
                        val learnedArt = SearchMemory.art(query, learned)

                        database
                            .searchHistory(query)
                            .map { it.take(3) }
                            .flatMapLatest { history ->
                                // 🔴 ORDEN DEL DUEÑO (2026-09-16): *"cuando busco algo en SimpMusic las
                                // respuestas son full rápidas… hasta los resultados mientras voy
                                // escribiendo"*.
                                //
                                // Antes, TODO este bloque colgaba de un `YouTube.searchSuggestions(query)`
                                // resuelto ANTES de construir el flujo: el panel entero —incluido el
                                // HISTORIAL LOCAL, que es una consulta a Room y está listo al instante—
                                // esperaba al viaje de red en CADA tecla. Con red lenta eso es mirar el
                                // estado anterior mientras escribes, que es exactamente la diferencia que
                                // él nota. SimpMusic no hace esperar a nada local.
                                //
                                // Dos emisiones: lo que ya tenemos, y luego lo mismo enriquecido. El
                                // debounce de 80 ms y el flatMapLatest de arriba siguen igual — no eran
                                // el problema, y flatMapLatest cancela esta corrutina en cuanto llega la
                                // siguiente tecla, así que la emisión tardía nunca pisa a una más nueva.
                                flow {
                                    fun suggestions(remote: List<String>): List<String> =
                                        SearchMemory.suggestions(query, remote, learned)
                                            .filter { suggestionQuery ->
                                                history.none { it.query.equals(suggestionQuery, ignoreCase = true) }
                                            }
                                            .distinct()

                                    emit(
                                        SearchSuggestionViewState(
                                            history = history,
                                            suggestions = suggestions(emptyList()),
                                            suggestionArt = learnedArt,
                                            isFromLink = parsedUrl != null,
                                        )
                                    )

                                    val parsedItem =
                                        if (parsedUrl != null) fetchParsedUrlItem(parsedUrl) else null
                                    val result =
                                        if (parsedUrl != null) {
                                            null
                                        } else {
                                            YouTube.searchSuggestions(query, asAccount = true).getOrNull()
                                        }

                                    // Row 2287: the same answers, in the same order, as Aura PC.
                                    val found = result
                                        ?.recommendedItems
                                        ?.distinctBy { it.id }
                                        ?.let { shown(it, query, hideExplicit, hideVideoSongs) }
                                        ?.let { SearchMemory.lift(query, it, learned) }
                                        ?.let { SearchMemory.promote(query, listOf(it), learned) }
                                        .orEmpty().flatten()

                                    var suggested =
                                        SearchSuggestionViewState(
                                            history = history,
                                            suggestions = suggestions(result?.queries.orEmpty()),
                                            suggestionArt = learnedArt,
                                            items = listOfNotNull(parsedItem) + SearchPrediction.stage(found, null),
                                            isFromLink = parsedUrl != null
                                        )
                                    emit(suggested)

                                    val rows = suggested.suggestions.take(SUGGESTION_ART_ROWS)
                                    val ownByTitle = suggested.items.associateBy { it.title.lowercase() }
                                    val art = HashMap<String, YTItem>()
                                    rows.forEach { text ->
                                        (suggestionArtMemory[text] ?: ownByTitle[text.lowercase()])?.let { art[text] = it }
                                    }
                                    art.putAll(learnedArt)
                                    if (art.isNotEmpty()) emit(suggested.copy(suggestionArt = art.toMap()))
                                    // The artist's page and the covers are asked for side by side: neither waits for the other.
                                    coroutineScope {
                                        val page = async { SearchPrediction.artistOf(found)?.let { id -> artistPages.of(id)?.let { id to it } } }
                                        var filled = false
                                        suspend fun fillIn() {
                                            filled = true
                                            val (artistId, answer) = page.await() ?: return
                                            val fill = SearchPrediction.page(artistId, answer) { shown(it, query, hideExplicit, hideVideoSongs) }
                                            suggested = suggested.copy(items = SearchPrediction.stage(found, fill))
                                        }
                                        val unknown = rows.filter { it !in art && !suggestionArtMemory.containsKey(it) }
                                        if (unknown.isNotEmpty()) {
                                            // Only once the typing pauses: the next key cancels this coroutine (flatMapLatest above).
                                            delay(SUGGESTION_ART_PAUSE_MS)
                                            unknown.chunked(SUGGESTION_ART_PARALLEL).forEach { chunk ->
                                                val covers = chunk.map { text ->
                                                    async { text to suggestionArt(text, hideExplicit, hideVideoSongs) }
                                                }.awaitAll()
                                                covers.forEach { (text, item) -> if (item != null) art[text] = item }
                                                if (!filled && page.isCompleted) fillIn()
                                                emit(suggested.copy(suggestionArt = art.toMap()))
                                            }
                                        }
                                        if (!filled) {
                                            fillIn()
                                            emit(suggested.copy(suggestionArt = art.toMap()))
                                        }
                                    }
                                }
                            }
                    }
                }.collect {
                    _viewState.value = it
                }
        }
    }

    /** What may be offered while typing. An artist in «No recomendar» written whole is searched on purpose, and stays. */
    private fun shown(items: List<YTItem>, query: String, hideExplicit: Boolean, hideVideoSongs: Boolean): List<YTItem> =
        items.filterNot { it.byHiddenArtist() && !(it is ArtistItem && LiveSearchRules.key(it.title) == LiveSearchRules.key(query)) }
            .filterExplicit(hideExplicit)
            .filterVideoSongs(hideVideoSongs)
            .let { iad1tya.echo.music.utils.UnavailableSongs.playableOnly(it) }

    private suspend fun suggestionArt(text: String, hideExplicit: Boolean, hideVideoSongs: Boolean): YTItem? {
        val result = YouTube.searchSuggestions(text).getOrNull() ?: return null
        val item = result.recommendedItems
            .filterExplicit(hideExplicit)
            .filterVideoSongs(hideVideoSongs)
            .firstOrNull { !it.byHiddenArtist() }
        suggestionArtMemory[text] = item
        return item
    }

    private suspend fun fetchParsedUrlItem(parsedUrl: YouTubeUrlParser.ParsedUrl): YTItem? {
        timber.log.Timber.d("[LINK_PARSE_DEBUG] Fetching metadata for: $parsedUrl")
        return try {
            val item = when (parsedUrl) {
                is YouTubeUrlParser.ParsedUrl.Video -> {
                    YouTube.queue(listOf(parsedUrl.id)).getOrNull()?.firstOrNull()
                }

                is YouTubeUrlParser.ParsedUrl.Artist -> {
                    YouTube.artist(parsedUrl.id).getOrNull()?.artist
                }
            }
            timber.log.Timber.d("[LINK_PARSE_DEBUG] Fetch successful: ${item?.id} (${item?.javaClass?.simpleName})")
            item
        } catch (e: Exception) {
            // A real failure: to app.log, with the link TYPE only — never the pasted link or its id.
            if (e !is kotlinx.coroutines.CancellationException) {
                timber.log.Timber.w("Pasted %s link: metadata fetch failed: %s", parsedUrl.javaClass.simpleName, iad1tya.echo.music.utils.privacySafeSummary(e))
            }
            null
        }
    }
}

data class SearchSuggestionViewState(
    val history: List<SearchHistory> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val items: List<YTItem> = emptyList(),
    val isFromLink: Boolean = false,
    val suggestionArt: Map<String, YTItem> = emptyMap(),
)

private const val SUGGESTION_ART_ROWS = 8
private const val SUGGESTION_ART_PARALLEL = 4
private const val SUGGESTION_ART_PAUSE_MS = 350L
private const val SUGGESTION_ART_MEMORY = 200
