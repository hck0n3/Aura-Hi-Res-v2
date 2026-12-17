package iad1tya.echo.music.feature.radio

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Adapted from LUC4N3X/Levyra-deepsound@e9896d6eb642ea86963924f9c63b0218c065d8ab (GPL-3.0)
 * `feature/radio/LiveRadioViewModel.kt` — browse / search / favorites; no custom stations.
 */
data class LiveRadioUiState(
    val preference: RadioLanguagePreference = RadioLanguagePreferences.forDeviceLocale(),
    val stations: List<RadioStation> = emptyList(),
    val favorites: List<RadioStation> = emptyList(),
    val recent: List<RadioStation> = emptyList(),
    val category: RadioCategory = RadioCategory.Popular,
    val worldwideCountryCode: String? = null,
    val query: String = "",
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val canLoadMore: Boolean = true,
    val error: Boolean = false,
    /** uuid → cover URL. Apple artwork when the name matches, otherwise the station's own https icon. */
    val covers: Map<String, String> = emptyMap(),
) {
    val favoriteIds: Set<String> get() = favorites.mapTo(hashSetOf()) { it.uuid.lowercase(Locale.ROOT) }
}

@HiltViewModel
class LiveRadioViewModel @Inject constructor(
    @ApplicationContext context: Context,
) : ViewModel() {
    private val repository = RadioRepository(context.applicationContext)
    private val artwork = RadioArtworkResolver(context.applicationContext)
    private val _state = MutableStateFlow(LiveRadioUiState())
    val state: StateFlow<LiveRadioUiState> = _state.asStateFlow()
    private var browseJob: Job? = null
    private var searchJob: Job? = null
    private var activated = false
    private val favoritesMutex = Mutex()
    private var searchCursor: List<RadioSearchRequest>? = null
    private var coverJob: Job? = null

    init {
        viewModelScope.launch {
            repository.observeFavorites().collect { favorites ->
                _state.update { it.copy(favorites = favorites) }
                refreshCovers()
            }
        }
        viewModelScope.launch {
            repository.observeRecent().collect { recent ->
                _state.update { it.copy(recent = recent) }
                refreshCovers()
            }
        }
    }

    fun activate() {
        if (activated && _state.value.stations.isNotEmpty()) return
        activated = true
        val preference = RadioLanguagePreferences.forDeviceLocale()
        browseJob?.cancel()
        searchJob?.cancel()
        _state.update {
            it.copy(
                preference = preference,
                category = RadioCategory.Popular,
                query = "",
                loading = true,
                error = false,
            )
        }
        viewModelScope.launch {
            favoritesMutex.withLock {
                val favorites = repository.favorites()
                val worldwide = repository.worldwideCountry()
                _state.update {
                    it.copy(
                        favorites = favorites,
                        recent = repository.recent(),
                        worldwideCountryCode = worldwide,
                    )
                }
            }
            loadFirstPage(localeBoost = true)
        }
    }

    fun setQuery(value: String) {
        val clean = value.take(MAX_QUERY_LENGTH)
        searchCursor = null
        _state.update {
            it.copy(
                query = clean,
                stations = emptyList(),
                loading = clean.trim().length >= 2,
                loadingMore = false,
                canLoadMore = false,
                error = false,
            )
        }
        searchJob?.cancel()
        browseJob?.cancel()
        searchJob = viewModelScope.launch {
            if (clean.isBlank()) {
                delay(100L)
                // Audit phase 2 (2026-12-17): only Popular is locale-boosted; true here froze pagination in every other category.
                loadFirstPage(localeBoost = _state.value.category == RadioCategory.Popular)
                return@launch
            }
            if (clean.trim().length < 2) {
                _state.update { it.copy(loading = false, loadingMore = false) }
                return@launch
            }
            delay(SEARCH_DEBOUNCE_MS)
            loadSearchPage(clean, append = false)
        }
    }

    fun selectCategory(category: RadioCategory) {
        if (_state.value.category == category && _state.value.query.isBlank()) return
        searchJob?.cancel()
        _state.update { it.copy(category = category, query = "") }
        if (category == RadioCategory.Worldwide) {
            viewModelScope.launch {
                val code = repository.worldwideCountry()
                _state.update { it.copy(worldwideCountryCode = code) }
                if (!code.isNullOrBlank()) {
                    loadFirstPage(localeBoost = false)
                } else {
                    _state.update {
                        it.copy(
                            stations = emptyList(),
                            loading = false,
                            loadingMore = false,
                            canLoadMore = false,
                            error = false,
                        )
                    }
                }
            }
        } else {
            loadFirstPage(localeBoost = category == RadioCategory.Popular)
        }
    }

    fun setWorldwideCountry(countryCode: String) {
        val normalized = countryCode.trim().uppercase(Locale.ROOT).take(2)
        if (normalized.length != 2) return
        searchJob?.cancel()
        viewModelScope.launch {
            repository.setWorldwideCountry(normalized)
            _state.update {
                it.copy(
                    category = RadioCategory.Worldwide,
                    worldwideCountryCode = normalized,
                    query = "",
                )
            }
            loadFirstPage(localeBoost = false)
        }
    }

    fun retry() {
        if (_state.value.query.isNotBlank()) setQuery(_state.value.query) else loadFirstPage(_state.value.category == RadioCategory.Popular)
    }

    fun loadMore() {
        val snapshot = _state.value
        if (snapshot.loading || snapshot.loadingMore || !snapshot.canLoadMore) return
        _state.update { it.copy(loadingMore = true) }
        if (snapshot.query.isNotBlank()) {
            searchJob?.cancel()
            searchJob = viewModelScope.launch { loadSearchPage(snapshot.query, append = true) }
            return
        }
        browseJob?.cancel()
        val filter = currentFilter(offset = snapshot.stations.size)
        browseJob = viewModelScope.launch {
            runCatching { repository.discover(snapshot.preference, filter, localeBoost = false) }
                .onSuccess { additions ->
                    var changed = false
                    _state.update { current ->
                        if (current.query.isNotBlank() || current.category != filter.category) {
                            return@update current.copy(loadingMore = false)
                        }
                        val merged = filterAndRankRadioStations(current.stations + additions)
                            .take(MAX_VISIBLE_STATIONS)
                        val grew = merged.size > current.stations.size
                        changed = true
                        current.copy(
                            stations = merged,
                            loadingMore = false,
                            canLoadMore = grew && merged.size < MAX_VISIBLE_STATIONS && additions.size >= PAGE_SIZE / 2,
                            error = false,
                        )
                    }
                    if (changed) refreshCovers()
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    // Audit phase 2 (2026-12-17): same as a failed search page, no endless near-end retry.
                    _state.update { it.copy(loadingMore = false, error = true, canLoadMore = false) }
                }
        }
    }

    fun toggleFavorite(station: RadioStation) {
        viewModelScope.launch {
            favoritesMutex.withLock {
                runCatching {
                    val favorite = repository.favorites().none { it.uuid.equals(station.uuid, true) }
                    val favorites = repository.setFavorite(station, favorite)
                    _state.update { it.copy(favorites = favorites) }
                }
            }
        }
    }

    fun onStationPlayed(station: RadioStation) {
        viewModelScope.launch {
            runCatching {
                repository.recordRecent(station)
                repository.recordClick(station.uuid)
            }
        }
    }

    private suspend fun loadSearchPage(query: String, append: Boolean) {
        try {
            val page = repository.search(query, if (append) searchCursor else null)
            val previous = if (append) _state.value.stations else emptyList()
            val ranked = filterAndRankRadioSearchResults(previous + page.stations, query, requireLocalMatch = false)
            if (_state.value.query != query) return
            searchCursor = page.next
            _state.update {
                it.copy(
                    stations = ranked.take(MAX_SEARCH_STATIONS),
                    loading = false,
                    loadingMore = false,
                    canLoadMore = page.next.isNotEmpty() && ranked.size < MAX_SEARCH_STATIONS,
                    error = page.partialFailure,
                )
            }
            refreshCovers()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Audit phase 2 (2026-12-17): a failed NEXT page stops paginating. With canLoadMore left true the screen's
            // near-end effect re-fired loadMore() on every loadingMore flip: an endless retry loop while offline.
            _state.update { it.copy(loading = false, loadingMore = false, error = true, canLoadMore = if (append) false else it.canLoadMore) }
        }
    }

    private fun loadFirstPage(localeBoost: Boolean) {
        browseJob?.cancel()
        browseJob = viewModelScope.launch {
            _state.update { it.copy(loading = true, loadingMore = false, canLoadMore = true, error = false) }
            val snapshot = _state.value
            runCatching { repository.discover(snapshot.preference, currentFilter(), localeBoost) }
                .onSuccess { stations ->
                    _state.update {
                        it.copy(
                            stations = stations,
                            loading = false,
                            // localeBoost merges several country/language queries — an API offset of
                            // stations.size would skip/duplicate. Pagination resumes after a non-boosted page.
                            canLoadMore = !localeBoost && stations.size >= PAGE_SIZE / 2,
                            error = false,
                        )
                    }
                    refreshCovers()
                }
                .onFailure { error ->
                    if (error is CancellationException) throw error
                    _state.update { it.copy(loading = false, loadingMore = false, error = true) }
                }
        }
    }

    private fun refreshCovers() {
        coverJob?.cancel()
        coverJob = viewModelScope.launch {
            val snapshot = _state.value
            val stations = (snapshot.favorites + snapshot.recent + snapshot.stations)
                .distinctBy { it.uuid }
            val known = stations.mapNotNull { station ->
                artwork.cached(station.uuid)?.takeIf { it.isNotBlank() }?.let { station.uuid to it }
            }.toMap()
            if (known.isNotEmpty()) {
                _state.update { it.copy(covers = it.covers + known) }
            }
            val pending = stations.filter { artwork.cached(it.uuid) == null }.take(MAX_COVER_LOOKUPS)
            for (station in pending) {
                val url = artwork.resolve(station) ?: continue
                _state.update { it.copy(covers = it.covers + (station.uuid to url)) }
                if (artwork.limited) break
            }
        }
    }

    private fun currentFilter(offset: Int = 0): RadioFilter {
        val snapshot = _state.value
        // Popular: bias to the device locale. Genre chips: tag-only (worldwide). Worldwide: clicks.
        val country = when (snapshot.category) {
            RadioCategory.Popular -> snapshot.preference.primaryCountry
            RadioCategory.Worldwide -> snapshot.worldwideCountryCode?.takeIf { it.isNotBlank() }
            else -> null
        }
        return RadioFilter(
            category = snapshot.category,
            countryCode = country,
            language = null,
            offset = offset,
            limit = PAGE_SIZE,
        )
    }

    companion object {
        private const val PAGE_SIZE = 32
        private const val MAX_VISIBLE_STATIONS = 256
        private const val MAX_SEARCH_STATIONS = 256
        private const val MAX_QUERY_LENGTH = 80
        private const val SEARCH_DEBOUNCE_MS = 450L
        private const val MAX_COVER_LOOKUPS = 24

        fun factory(context: Context): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LiveRadioViewModel(context.applicationContext) as T
            }
        }
    }
}
