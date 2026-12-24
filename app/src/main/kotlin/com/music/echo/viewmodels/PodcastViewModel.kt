package iad1tya.echo.music.viewmodels

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import dagger.hilt.android.lifecycle.HiltViewModel
import iad1tya.echo.music.podcast.PodcastCategory
import iad1tya.echo.music.podcast.PodcastEpisode
import iad1tya.echo.music.podcast.PodcastProgressStore
import iad1tya.echo.music.podcast.PodcastRepository
import iad1tya.echo.music.podcast.PodcastShow
import iad1tya.echo.music.utils.discovery.CountryDetection
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PodcastViewModel @Inject constructor(
    private val repository: PodcastRepository,
    private val progressStore: PodcastProgressStore,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {

    // Optional deep-link arg: open a specific show straight away (e.g. tapped from the home).
    private val openFeedUrl: String? = savedStateHandle.get<String>("feedUrl")
        ?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        ?.takeIf { it.isNotBlank() }

    /** Per-episode listen progress (audio URL -> progress) for resume / "finished" state. */
    val progress = progressStore.progress.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    /** Record that an episode was started (for the "Continuar escuchando" history). */
    fun recordPlay(episode: PodcastEpisode, feedUrl: String?, fallbackArtwork: String? = null) {
        viewModelScope.launch { progressStore.recordPlay(episode, feedUrl, fallbackArtwork) }
    }

    val categories: List<PodcastCategory> = repository.categories

    val query = MutableStateFlow<String>("")
    val shows = MutableStateFlow<List<PodcastShow>>(emptyList())
    var searching by mutableStateOf(false)
        private set

    /** Trending shows per category for the catalog/empty state. */
    val trending = MutableStateFlow<Map<PodcastCategory, List<PodcastShow>>>(emptyMap())
    var loadingTrending by mutableStateOf(false)
        private set

    val selectedShow = MutableStateFlow<PodcastShow?>(null)
    val episodes = MutableStateFlow<List<PodcastEpisode>>(emptyList())
    var loadingEpisodes by mutableStateOf(false)
        private set

    val pinned = repository.pinnedShows.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Country (2-letter, lowercase) of the charts on screen; [REGION_UNKNOWN] until it is known. */
    val region = MutableStateFlow(REGION_UNKNOWN)

    /** What the region list ticks: the country picked by hand, or blank = «Según tu ubicación». */
    val pickedRegion = MutableStateFlow("")

    private companion object {
        /** What the page's «Lo más escuchado en: …» reads while the country is being found out. */
        const val REGION_UNKNOWN = "…"
    }

    private var trendingJob: Job? = null

    init {
        loadTrending()
        // Deep-link: open the requested show directly (matching a pinned show for full metadata).
        openFeedUrl?.let { feed ->
            viewModelScope.launch {
                val show = repository.pinnedShows.first().find { it.feedUrl == feed }
                    ?: PodcastShow(id = feed, title = "Podcast", author = "", artworkUrl = null, feedUrl = feed)
                openShow(show)
            }
        }
    }

    /** Blank = follow the device's location again. */
    fun setRegion(code: String) {
        val c = code.lowercase()
        if (c == pickedRegion.value && trending.value.isNotEmpty()) return
        pickedRegion.value = c
        region.value = c.ifBlank { REGION_UNKNOWN }
        trending.value = emptyMap()
        loadTrending { repository.saveRegion(c) }
    }

    /** One load at a time: a new region cancels the one in flight, whose late answers must not land under the new country. */
    private fun loadTrending(before: suspend () -> Unit = {}) {
        trendingJob?.cancel()
        trendingJob = viewModelScope.launch {
            loadingTrending = true
            before()
            pickedRegion.value = repository.savedRegion().orEmpty()
            region.value = repository.region()
            val noStore = !loadCharts(region.value)
            // Apple has no store in some countries: there, with nothing picked by hand, the US charts, named as such.
            // Not when it could not be asked: a cut in the connection must not bring the United States back.
            if (noStore && pickedRegion.value.isBlank() && region.value != CountryDetection.FALLBACK) {
                loadCharts(CountryDetection.FALLBACK)
                if (trending.value.isNotEmpty()) region.value = CountryDetection.FALLBACK
            }
            loadingTrending = false
        }
    }

    /** False only when Apple answered every category and had nothing for [country]. */
    private suspend fun loadCharts(country: String): Boolean = coroutineScope {
        repository.categories.map { cat ->
            async {
                val result = repository.top(cat, country)
                if (!result.isNullOrEmpty()) trending.update { it + (cat to result) }
                result == null || result.isNotEmpty()
            }
        }.awaitAll().any { it }
    }

    fun search() {
        val q = query.value.trim()
        if (q.isBlank()) return
        viewModelScope.launch {
            searching = true
            shows.value = runCatching { repository.search(q) }.getOrDefault(emptyList())
            searching = false
        }
    }

    fun openShow(show: PodcastShow) {
        selectedShow.value = show
        episodes.value = emptyList()
        viewModelScope.launch {
            loadingEpisodes = true
            val eps = runCatching { repository.episodes(show) }.getOrDefault(emptyList())
            episodes.value = eps
            // If the show was opened without a cover (e.g. via a deep-link), backfill it from the feed
            // so pinning it saves real artwork and the "Guardados" thumbnail shows.
            if (show.artworkUrl.isNullOrBlank()) {
                eps.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl?.let { art ->
                    selectedShow.value = show.copy(artworkUrl = art)
                }
            }
            loadingEpisodes = false
        }
    }

    fun closeShow() {
        selectedShow.value = null
        episodes.value = emptyList()
    }

    fun togglePin(show: PodcastShow) {
        viewModelScope.launch { repository.togglePin(show) }
    }

    fun isPinned(show: PodcastShow): Boolean = pinned.value.any { it.id == show.id }
}
