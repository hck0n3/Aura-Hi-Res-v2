package iad1tya.echo.music.viewmodels

import android.content.Context
import android.widget.Toast
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.reco.GenreCache
import iad1tya.echo.music.spotify.models.SpotifySimpleArtist
import iad1tya.echo.music.spotify.models.SpotifyTrack
import iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy
import iad1tya.echo.music.spotifyimport.SpotifyImportRepository
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionMatch
import iad1tya.echo.music.utils.AppleMusicArtistPage
import iad1tya.echo.music.utils.discovery.DiscoveryParsers
import iad1tya.echo.music.utils.discovery.DiscoveryRepository
import iad1tya.echo.music.utils.discovery.DiscoveryRules
import iad1tya.echo.music.utils.discovery.GenreTileArt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDate
import javax.inject.Inject

/**
 * Owner 2026-12-03 («usa lo que Aura ya puede leer de Spotify, Apple Music y YouTube Music para mejorar la app»): the discovery shelves
 * of Inicio («Lo más escuchado en tu país», «Lanzamientos de la semana», «Listas editoriales de tus géneros», «Descubre por artistas
 * parecidos»), Buscar (Spotify's categories) and Estadísticas («Popularidad»).
 *
 * Each screen asks only for its own part ([loadHome], [loadExplore], [loadPopularity]); every load runs once per
 * instance, on IO, AFTER the screen's own content (the screen decides when), and its shelf stays null — hidden — until it has
 * something or for good when it fails. Network work and caches live in [DiscoveryRepository]; the choices in [DiscoveryRules].
 * Nothing about the user's listening leaves the phone except the names of their top artists (Spotify search) and the country.
 */
@HiltViewModel
class DiscoveryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val dislikeStore: iad1tya.echo.music.dislike.DislikeStore,
) : ViewModel() {

    /** «Descubre por artistas parecidos»: an artist new to the user, the seed it came from and its most popular song. */
    data class SimilarArtist(val name: String, val imageUrl: String?, val becauseOf: String, val song: SongItem)

    /** One editorial playlist of a category that fits the user's genres. */
    data class EditorialPick(val category: DiscoveryParsers.SpotifyCategory, val playlist: DiscoveryParsers.SpotifyPlaylistCard)

    /** «Popularidad»: the discoverer score and the user's artists with Spotify's monthly listeners, least known first. */
    data class Popularity(val score: Int, val artists: List<ArtistListeners>)

    data class ArtistListeners(val artistId: String, val name: String, val thumbnailUrl: String?, val monthlyListeners: Long)

    private val _charts = MutableStateFlow<DiscoveryRepository.CountryCharts?>(null)
    val charts: StateFlow<DiscoveryRepository.CountryCharts?> = _charts.asStateFlow()

    private val _releases = MutableStateFlow<List<DiscoveryParsers.ItunesEntry>?>(null)
    val releases: StateFlow<List<DiscoveryParsers.ItunesEntry>?> = _releases.asStateFlow()

    private val _editorial = MutableStateFlow<List<EditorialPick>?>(null)
    val editorial: StateFlow<List<EditorialPick>?> = _editorial.asStateFlow()

    private val _similar = MutableStateFlow<List<SimilarArtist>?>(null)
    val similar: StateFlow<List<SimilarArtist>?> = _similar.asStateFlow()

    private val _categories = MutableStateFlow<List<DiscoveryParsers.SpotifyCategory>?>(null)
    val categories: StateFlow<List<DiscoveryParsers.SpotifyCategory>?> = _categories.asStateFlow()

    private val _popularity = MutableStateFlow<Popularity?>(null)
    val popularity: StateFlow<Popularity?> = _popularity.asStateFlow()

    /**
     * The artists subscribed in Aura (row 366's local source of «followed»), [DiscoveryRules.fold]ed. Owner 2026-12-04: the genre
     * releases are only theirs, and a follow or unfollow filters the page already read again, without asking Apple.
     */
    private val followedKeys: Flow<Set<String>> = database.followedArtistNames()
        .map { names ->
            val keys: Set<String> = names.mapNotNullTo(HashSet()) { DiscoveryRules.fold(it).ifEmpty { null } }
            keys
        }
        .catch { emit(emptySet()) }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    /** Novedades' «Lanzamientos por género»: Apple's genres for the country, those of the user's taste first; null = not shown. */
    private val _genres = MutableStateFlow<List<DiscoveryParsers.AppleGenre>?>(null)
    val genres: StateFlow<List<DiscoveryParsers.AppleGenre>?> =
        combine(_genres, followedKeys) { genres, followed -> genres?.takeIf { followed.isNotEmpty() } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The genre whose releases are shown; null until one fits the user's taste or a chip is tapped. */
    private val _genre = MutableStateFlow<DiscoveryParsers.AppleGenre?>(null)
    val genre: StateFlow<DiscoveryParsers.AppleGenre?> = _genre.asStateFlow()

    /** All of [genre]'s releases as Apple gave them; null while they load or when Apple gave none. */
    private val genrePage = MutableStateFlow<DiscoveryRepository.GenreReleases?>(null)

    /**
     * Row 970 (screen audit #15): [genre]'s releases did not load (Apple did not answer, or gave none). [genreReleases] is null
     * both while loading and then, so the shelf showed nothing either way; now it shows a spinner, then this retry message.
     */
    private val _genreFailed = MutableStateFlow(false)
    val genreFailed: StateFlow<Boolean> = _genreFailed.asStateFlow()

    /** [genrePage] by artists the user follows (both lists empty: none is theirs); null while it loads or when Apple gave none. */
    val genreReleases: StateFlow<DiscoveryRepository.GenreReleases?> =
        combine(genrePage, followedKeys) { page, followed ->
            page?.let {
                DiscoveryRepository.GenreReleases(
                    albums = DiscoveryRules.byFollowedArtists(it.albums, followed) { item -> item.artist },
                    songs = DiscoveryRules.byFollowedArtists(it.songs, followed) { item -> item.artist },
                )
            }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * The key of the card whose tap is finding its song, album or list on YouTube Music (the card shows a spinner); null when none.
     * One tap at a time: others are ignored while it works.
     */
    private val _working = MutableStateFlow<String?>(null)
    val working: StateFlow<String?> = _working.asStateFlow()

    private var homeStarted = false
    private var homeTrendsStarted = false
    private var exploreStarted = false
    private var genresStarted = false
    private var genreJob: Job? = null
    private var popularityJob: Job? = null
    private var popularityFor: List<String> = emptyList()
    private var tapJob: Job? = null

    /** The content country of the last load (Apple's store for a release's own song list). */
    private var country = "us"

    /** The content country's name in the app's language, for the shelves' labels; null before the first load. */
    private val _countryName = MutableStateFlow<String?>(null)
    val countryName: StateFlow<String?> = _countryName.asStateFlow()

    private fun rememberCountry(code: String) {
        country = code
        _countryName.value = runCatching { java.util.Locale("", code.uppercase(java.util.Locale.ROOT)).displayCountry }
            .getOrNull()?.takeIf { it.isNotBlank() }
    }

    private data class Taste(val topGenres: List<String>, val seeds: List<String>)

    private suspend fun taste(): Taste = withContext(Dispatchers.IO) {
        val since = System.currentTimeMillis() - TASTE_WINDOW_MS
        val top = runCatching { database.mostPlayedArtists(since, limit = TASTE_ARTISTS).first() }.getOrDefault(emptyList())
        val genres = runCatching { GenreCache.snapshot(context) }.getOrDefault(emptyMap())
        Taste(
            topGenres = DiscoveryRules.topGenres(top.map { it.artist.name to (it.timeListened ?: 0).toLong() }, genres),
            // Not always the same top artists: a weighted draw among the first SIMILAR_SEED_POOL, the same one all day (no new
            // requests on every return to Inicio), another the next day.
            seeds = DiscoveryRules.weightedSample(
                top.map { it.artist.name }.filter { it.isNotBlank() }, SIMILAR_SEEDS, SIMILAR_SEED_POOL,
                kotlin.random.Random(LocalDate.now().toEpochDay()),
            ),
        )
    }

    // ── Inicio ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Inicio's taste shelves (the editorial lists of the user's genres, «Descubre por artistas parecidos»), shown in every mode of
     * Inicio; call once Inicio's own shelves have loaded. Idempotent.
     */
    fun loadHome() {
        if (homeStarted) return
        homeStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            val taste = taste()
            Timber.tag(TAG).i("HOME genres=%d seeds=%d", taste.topGenres.size, taste.seeds.size)
            launch { _editorial.value = loadEditorial(taste.topGenres) }
            launch { _similar.value = loadSimilar(taste.seeds) }
        }
    }

    /**
     * «Lo más escuchado en tu país» and «Lanzamientos de la semana»: only for the «Híbrido» and «Todo» modes of Inicio, so «Solo mi
     * gusto» never asks for them. Call once Inicio's own shelves have loaded. Idempotent.
     */
    fun loadHomeTrends() {
        if (homeTrendsStarted) return
        homeTrendsStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            val country = DiscoveryRepository.contentCountry(context).also(::rememberCountry)
            // Owner 2026-12-17: an artist with «No recomendar» is not suggested in the country's top nor the week's releases.
            val hidden = dislikedNames()
            launch {
                _charts.value = DiscoveryRepository.countryCharts(context, country)?.let { charts ->
                    if (hidden.isEmpty()) charts else charts.copy(
                        songs = charts.songs.filterNot { it.artist.trim().lowercase() in hidden },
                        albums = charts.albums.filterNot { it.artist.trim().lowercase() in hidden },
                    )
                }
            }
            launch {
                val entries = DiscoveryRepository.weekReleases(context, country)
                    ?.filterNot { it.artist.trim().lowercase() in hidden } ?: return@launch
                _releases.value = DiscoveryRules.rankNewReleases(entries, taste().topGenres, LocalDate.now(), RELEASES_SHOWN)
                    .takeIf { it.isNotEmpty() }
            }
        }
    }

    private suspend fun loadEditorial(topGenres: List<String>): List<EditorialPick>? {
        if (topGenres.isEmpty()) return null
        val grid = DiscoveryRepository.spotifyCategories(context) ?: return null
        val categories = DiscoveryRules.categoriesForGenres(topGenres, grid, EDITORIAL_CATEGORIES)
        if (categories.isEmpty()) return null
        val shelves = categories.mapNotNull { category -> DiscoveryRepository.categoryShelves(category.id)?.let { category to it } }
        return DiscoveryRules.interleavePlaylists(shelves, EDITORIAL_PER_CATEGORY, EDITORIAL_SHOWN)
            .map { (category, playlist) -> EditorialPick(category, playlist) }
            .takeIf { it.isNotEmpty() }
    }

    private class Candidate(val name: String, val imageUrl: String?, val seed: String)

    /** The «No recomendar» snapshot (empty when unreadable). */
    private suspend fun disliked(): iad1tya.echo.music.dislike.DislikeStore.Disliked =
        runCatching { dislikeStore.snapshot() }.getOrDefault(iad1tya.echo.music.dislike.DislikeStore.Disliked())

    /** The lowercased names of the artists with «No recomendar», for sources that give a name and no channel id. */
    private suspend fun dislikedNames(): Set<String> = withContext(Dispatchers.IO) {
        val d = disliked()
        if (d.artists.isEmpty()) emptySet() else runCatching { iad1tya.echo.music.releaseradar.dislikedArtistNames(database, d) }.getOrDefault(emptySet())
    }

    private suspend fun loadSimilar(seeds: List<String>): List<SimilarArtist>? {
        if (seeds.isEmpty()) return null
        // Owner 2026-12-17: an artist with «No recomendar» is never suggested in «Descubre por artistas parecidos».
        val disliked = disliked()
        val hidden = dislikedNames()
        val known = withContext(Dispatchers.IO) {
            val names = runCatching { database.allArtistsByPlayTime().first().map { it.artist.name } }.getOrDefault(emptyList()) +
                runCatching { database.artistsByNameAsc().first().map { it.artist.name } }.getOrDefault(emptyList()) +
                seeds
            names.map(DiscoveryRules::fold).filterTo(HashSet()) { it.isNotEmpty() }
        }
        // Only Apple's fallback needs the country, so the Spotify shelves never wait for it (it can need a request on Wi-Fi).
        var appleStore: String? = null
        val perSeed = seeds.map { seed ->
            val spotify = DiscoveryRepository.artistFacts(context, seed)?.related.orEmpty()
                .map { Candidate(it.name, it.imageUrl, seed) }
            // Apple's «Artistas similares» when Spotify gave nothing for this artist (two requests, no token).
            spotify.ifEmpty {
                val store = appleStore ?: DiscoveryRepository.contentCountry(context).also { appleStore = it }
                runCatching { AppleMusicArtistPage.fetch(seed, store)?.similarArtists }.getOrNull().orEmpty()
                    .map { Candidate(it.name, null, seed) }
            }
        }
        val picked = DiscoveryRules.newToYou(
            perSeed.map { candidates -> candidates.filterNot { it.name.trim().lowercase() in hidden } },
            { it.name }, known, SIMILAR_CANDIDATES,
        )
        val gate = Semaphore(SEARCH_CONCURRENCY)
        val found = coroutineScope {
            picked.map { candidate ->
                async { gate.withPermit { popularSong(candidate.name)?.let { SimilarArtist(candidate.name, candidate.imageUrl, candidate.seed, it) } } }
            }.awaitAll()
        }.filterNotNull().distinctBy { it.song.id }
            .filterNot { iad1tya.echo.music.dislike.DislikeMatch.byDislikedArtist(disliked, it.song, hidden) }
            .let { all -> iad1tya.echo.music.reco.AiMusic.without(context, all, "similar") { iad1tya.echo.music.reco.AiMusic.track(it.song) } }
        Timber.tag(TAG).i("SIMILAR seeds=%d candidates=%d shown=%d", seeds.size, picked.size, found.size)
        // Each artist keeps the sub-genre, language and faith of the artist it came from, else the language(s) and faith of the
        // user's taste, as Inicio's «Mix diario» (rows 1412 and 1430). Stored knowledge only; unknown is never held against one,
        // and a shelf the fit would leave below its minimum stays as it came (row 1431).
        val read = iad1tya.echo.music.reco.SuggestionTaste.read(context, database)
        val seedFits = HashMap<String, iad1tya.echo.music.reco.SuggestionFit.Profile>()
        val fitting = found.filter { artist ->
            val seedFit = seedFits.getOrPut(artist.becauseOf) {
                iad1tya.echo.music.reco.SuggestionFit.seedOrTaste(
                    iad1tya.echo.music.reco.SuggestionFit.seedProfile(
                        iad1tya.echo.music.reco.SuggestionFit.Entry("", listOf(artist.becauseOf)), read.genres, read.knowledge,
                    ),
                    read.taste,
                )
            }
            iad1tya.echo.music.reco.SuggestionFit.fits(
                seedFit,
                iad1tya.echo.music.reco.SuggestionFit.Entry(artist.song.title, artist.song.artists.map { it.name }, artist.song.album?.name),
            )
        }
        return (if (fitting.size >= MIN_SHELF) fitting else found).takeIf { it.size >= MIN_SHELF }
    }

    /** The first song YouTube Music lists for [artistName] that really is theirs (its most popular one). One search. */
    private suspend fun popularSong(artistName: String): SongItem? = try {
        YouTube.search(artistName, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items
            ?.filterIsInstance<SongItem>()
            ?.firstOrNull { song -> !song.unavailable && song.artists.any { SuggestionMatch.artistMatches(it.name, artistName) } }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    // ── Novedades ──────────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * Owner 2026-12-03 («Lanzamientos por género» in Novedades): Apple Music's genres for the content country (one request a day),
     * the user's genres first, and the releases of the one that fits best (one request a day per genre). Idempotent once it has
     * answered; called again (Novedades' pull to refresh) after Apple failed, it asks again, and a chosen genre whose releases
     * failed is asked again too.
     */
    fun loadGenres() {
        if (genresStarted) {
            _genre.value?.let(::selectGenre)
            return
        }
        genresStarted = true
        viewModelScope.launch {
            val (genres, top) = withContext(Dispatchers.IO) {
                // Owner 2026-12-04: only the followed artists' releases are shown; Apple is not asked until the user follows someone.
                followedKeys.firstOrNull { it.isNotEmpty() } ?: return@withContext null
                val country = DiscoveryRepository.contentCountry(context).also(::rememberCountry)
                DiscoveryRepository.appleGenres(context, country)?.let { it to taste().topGenres }
            } ?: run {
                genresStarted = false
                return@launch
            }
            _genres.value = DiscoveryRules.orderGenres(genres, top)
            // On the main thread, like a tap: [selectGenre] swaps [genreJob].
            DiscoveryRules.preferredGenre(genres, top)?.let(::selectGenre)
        }
    }

    /** Shows [genre]'s releases (a chip was tapped); the one already shown or loading is not asked again. */
    fun selectGenre(genre: DiscoveryParsers.AppleGenre) {
        if (_genre.value?.curatorId == genre.curatorId && (genrePage.value != null || genreJob?.isActive == true)) return
        _genre.value = genre
        genrePage.value = null
        _genreFailed.value = false
        genreJob?.cancel()
        genreJob = viewModelScope.launch(Dispatchers.IO) {
            val page = DiscoveryRepository.genreReleases(context, country, genre.curatorId)
            genrePage.value = page
            _genreFailed.value = page == null
        }
    }

    // ── Buscar ─────────────────────────────────────────────────────────────────────────────────────────────────────

    /** Spotify's categories for Buscar ▸ Explorar. Idempotent. */
    fun loadExplore() {
        if (exploreStarted) return
        exploreStarted = true
        viewModelScope.launch(Dispatchers.IO) { _categories.value = DiscoveryRepository.spotifyCategories(context) }
    }

    /** The playlists of a category, for its sheet; null when Spotify did not answer. */
    suspend fun categoryPlaylists(categoryId: String): List<DiscoveryParsers.SpotifyPlaylistCard>? =
        DiscoveryRepository.categoryShelves(categoryId)?.flatMap { it.playlists }?.distinctBy { it.id }?.take(CATEGORY_PLAYLISTS)

    // ── Inside a genre / mood ──────────────────────────────────────────────────────────────────────────────────────

    /**
     * Owner 2026-12-06 (G1, «también mostrar las listas que genera Spotify y Apple Music para esos apartados»): Spotify's and Apple
     * Music's editorial lists of the genre / mood page open, as list tiles ([ArtistLists.tile]: a tap opens the songs matched on YouTube
     * Music, never playback); null = no shelf.
     */
    private val _genrePageSpotify = MutableStateFlow<List<PlaylistItem>?>(null)
    val genrePageSpotify: StateFlow<List<PlaylistItem>?> = _genrePageSpotify.asStateFlow()

    private val _genrePageApple = MutableStateFlow<List<PlaylistItem>?>(null)
    val genrePageApple: StateFlow<List<PlaylistItem>?> = _genrePageApple.asStateFlow()

    private var genrePageStarted = false

    /**
     * The lists of the page titled [title] (YouTube Music's own title of the page): Spotify's category of that name
     * ([DiscoveryRules.categoryForPage]) and Apple Music's page of that name ([GenreTileArt.appleMatch], the rule of the page's image).
     * Call once the page's YouTube Music content is shown. Idempotent.
     */
    fun loadGenrePage(title: String?) {
        if (genrePageStarted || title.isNullOrBlank()) return
        genrePageStarted = true
        viewModelScope.launch(Dispatchers.IO) {
            launch {
                val grid = DiscoveryRepository.spotifyCategories(context) ?: return@launch
                val category = DiscoveryRules.categoryForPage(title, grid) ?: return@launch
                _genrePageSpotify.value = categoryPlaylists(category.id)
                    ?.mapNotNull { card -> ArtistLists.spotifyKey(card.id)?.let { ArtistLists.tile(it, card.title, "Spotify", card.imageUrl) } }
                    ?.takeIf { it.isNotEmpty() }
            }
            launch {
                val store = DiscoveryRepository.contentCountry(context)
                val curatorId = DiscoveryRepository.appleCurators(context, store)?.let { GenreTileArt.appleMatch(title, it) } ?: return@launch
                _genrePageApple.value = DiscoveryRepository.curatorPlaylists(context, store, curatorId)
                    ?.take(CATEGORY_PLAYLISTS)
                    ?.mapNotNull { list ->
                        ArtistLists.appleKey(ArtistLists.Kind.APPLE_PLAYLIST, store, list.appleId)
                            ?.let { ArtistLists.tile(it, list.title, "Apple Music", list.artworkUrl) }
                    }
                    ?.takeIf { it.isNotEmpty() }
            }
        }
    }

    // ── Estadísticas ───────────────────────────────────────────────────────────────────────────────────────────────

    /**
     * «Popularidad» of the user's top [artists] (id, name, thumbnail, listening time) of the selected period: Spotify's monthly listeners
     * of at most [POPULARITY_ARTISTS] of them (two requests per artist, once per session). Runs again only when the artists change.
     */
    fun loadPopularity(artists: List<iad1tya.echo.music.db.entities.Artist>) {
        val top = artists.filter { it.artist.name.isNotBlank() && !it.artist.isLocal }.take(POPULARITY_ARTISTS)
        val ids = top.map { it.id }
        if (ids == popularityFor) return
        popularityFor = ids
        popularityJob?.cancel()
        if (top.isEmpty()) {
            _popularity.value = null
            return
        }
        popularityJob = viewModelScope.launch(Dispatchers.IO) {
            val gate = Semaphore(SPOTIFY_CONCURRENCY)
            val rows = coroutineScope {
                top.map { artist ->
                    async {
                        gate.withPermit {
                            val listeners = DiscoveryRepository.artistFacts(context, artist.artist.name)?.monthlyListeners
                            listeners?.let { artist to it }
                        }
                    }
                }.awaitAll()
            }.filterNotNull()
            val score = DiscoveryRules.discovererScore(rows.map { (artist, listeners) -> listeners to (artist.timeListened ?: 0).toLong() })
            Timber.tag(TAG).i("POPULARITY artists=%d with_listeners=%d", top.size, rows.size)
            _popularity.value = if (score == null || rows.size < MIN_POPULARITY_ARTISTS) {
                null
            } else {
                Popularity(
                    score,
                    rows.sortedBy { it.second }
                        .map { (artist, listeners) -> ArtistListeners(artist.id, artist.artist.name, artist.artist.thumbnailUrl, listeners) },
                )
            }
        }
    }

    // ── Taps ───────────────────────────────────────────────────────────────────────────────────────────────────────

    private fun track(title: String, artist: String, durationMs: Int) = SpotifyTrack(
        name = title,
        artists = artist.split(CREDIT_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }.map { SpotifySimpleArtist(name = it) },
        durationMs = durationMs,
    )

    private fun toast(resId: Int) {
        viewModelScope.launch(Dispatchers.Main) { Toast.makeText(context, resId, Toast.LENGTH_SHORT).show() }
    }

    private fun runTap(key: String, block: suspend () -> Unit) {
        if (tapJob?.isActive == true) return
        tapJob = viewModelScope.launch {
            _working.value = key
            try {
                block()
            } finally {
                _working.value = null
            }
        }
    }

    /**
     * A chart or release song found on YouTube Music with the Spotify import's strict matching; [onFound] runs on Main. [key]: the
     * tapped card ([working]).
     */
    fun findSong(key: String, title: String, artist: String, durationMs: Int, onFound: (MediaMetadata) -> Unit) = runTap(key) {
        val match = withContext(Dispatchers.IO) {
            runCatching { SpotifyImportRepository.get(context).matchExternalTracks(listOf(track(title, artist, durationMs)), limit = 1).firstOrNull() }
                .getOrNull()
        }
        if (match != null) onFound(match) else toast(R.string.external_link_not_found)
    }

    /** Every song of the country chart found on YouTube Music (at most [DiscoveryRepository.CHART_SONGS]), in chart order. */
    fun findChart(key: String, songs: List<DiscoveryRepository.ChartSong>, onFound: (List<MediaMetadata>) -> Unit) = runTap(key) {
        val matched = withContext(Dispatchers.IO) {
            runCatching {
                SpotifyImportRepository.get(context)
                    .matchExternalTracks(songs.map { track(it.title, it.artist, it.durationMs) }, limit = DiscoveryRepository.CHART_SONGS)
                    .filterNotNull()
                    .distinctBy { it.id }
            }.getOrDefault(emptyList())
        }
        if (matched.isNotEmpty()) onFound(matched) else toast(R.string.external_link_not_found)
    }

    /**
     * An album of the charts or the week's releases: its YouTube Music album when one has the same title and one of the same artists
     * (the Spotify import's rule); else, with [appleReleaseId] (a release of the week), the release's own song list.
     */
    fun findAlbum(
        key: String,
        title: String,
        artist: String,
        appleReleaseId: String?,
        onAlbum: (String) -> Unit,
        onReleaseList: (iad1tya.echo.music.ui.screens.artist.ArtistLists.Key) -> Unit,
    ) = runTap(key) {
        // Apple names a single «X - Single» and an EP «X - EP»; YouTube Music names the album «X» (as the radar compares them).
        val title = iad1tya.echo.music.utils.ExternalCatalog.itunesCollectionTitle(title)
        val album = withContext(Dispatchers.IO) {
            try {
                YouTube.search("$artist $title".trim(), YouTube.SearchFilter.FILTER_ALBUM).getOrNull()?.items
                    ?.filterIsInstance<AlbumItem>()
                    ?.firstOrNull { item ->
                        SpotifyExactImportPolicy.isSameAlbum(
                            spotifyTitle = title,
                            spotifyArtists = artist.split(CREDIT_SPLIT).map { it.trim() }.filter { it.isNotEmpty() },
                            youTubeTitle = item.title,
                            youTubeArtists = item.artists.orEmpty().map { it.name },
                        )
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
        val releaseKey = appleReleaseId?.let { id ->
            iad1tya.echo.music.ui.screens.artist.ArtistLists.appleKey(iad1tya.echo.music.ui.screens.artist.ArtistLists.Kind.APPLE_RELEASE, country, id)
        }
        when {
            album != null -> onAlbum(album.browseId)
            releaseKey != null -> onReleaseList(releaseKey)
            else -> toast(R.string.external_link_not_found)
        }
    }

    companion object {
        private const val TAG = "Discovery"

        /** The listening that defines the user's genres and seed artists: the last 90 days. */
        private const val TASTE_WINDOW_MS = 90L * 24 * 60 * 60 * 1000
        private const val TASTE_ARTISTS = 50

        const val RELEASES_SHOWN = 15
        private const val EDITORIAL_CATEGORIES = 2
        private const val EDITORIAL_PER_CATEGORY = 6
        const val EDITORIAL_SHOWN = 10
        private const val CATEGORY_PLAYLISTS = 30

        /** Seed artists (each: one Spotify search and one overview, or Apple's page instead) and new artists looked for. */
        private const val SIMILAR_SEEDS = 4
        private const val SIMILAR_SEED_POOL = 10
        const val SIMILAR_CANDIDATES = 10
        private const val SEARCH_CONCURRENCY = 3

        /** Top artists of Estadísticas whose monthly listeners are read, and how many must answer for a score. */
        const val POPULARITY_ARTISTS = 8
        private const val MIN_POPULARITY_ARTISTS = 3
        private const val SPOTIFY_CONCURRENCY = 2

        /** Like the rest of Inicio (`AURA_HOME_MIN_SHELF`): a shelf with fewer is not shown. */
        const val MIN_SHELF = 3

        private val CREDIT_SPLIT = Regex("\\s*(?:,|&)\\s*")
    }
}
