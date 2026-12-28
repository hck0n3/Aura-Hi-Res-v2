

@file:OptIn(ExperimentalCoroutinesApi::class)

package iad1tya.echo.music.viewmodels

import iad1tya.echo.music.db.getSongsByIdsFlowChunked
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import iad1tya.echo.music.constants.AlbumFilter
import iad1tya.echo.music.constants.AlbumFilterKey
import iad1tya.echo.music.constants.AlbumSortDescendingKey
import iad1tya.echo.music.constants.AlbumSortType
import iad1tya.echo.music.constants.AlbumSortTypeKey
import iad1tya.echo.music.constants.ArtistSongSortDescendingKey
import iad1tya.echo.music.constants.ArtistSongSortType
import iad1tya.echo.music.constants.ArtistSongSortTypeKey
import iad1tya.echo.music.constants.ArtistSortDescendingKey
import iad1tya.echo.music.constants.ArtistSortType
import iad1tya.echo.music.constants.ArtistSortTypeKey
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.constants.PlaylistSortDescendingKey
import iad1tya.echo.music.constants.PlaylistSortType
import iad1tya.echo.music.constants.PlaylistSortTypeKey
import iad1tya.echo.music.constants.SongFilter
import iad1tya.echo.music.constants.SongFilterKey
import iad1tya.echo.music.constants.SongSortDescendingKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.constants.SongSortTypeKey
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.cloud.withCloudSongsOf
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.extensions.filterExplicit
import iad1tya.echo.music.extensions.filterExplicitAlbums
import iad1tya.echo.music.extensions.filterVideoSongs
import iad1tya.echo.music.extensions.filterYoutubeShorts
import iad1tya.echo.music.extensions.reversed
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.playback.DownloadUtil
import iad1tya.echo.music.utils.ArtistPhotoByName
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PhotoRetryGate
import iad1tya.echo.music.utils.SyncUtils
import iad1tya.echo.music.utils.exportedSongIdsOnDeviceIn
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.likedFirst
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.Collator
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale
import javax.inject.Inject

/**
 * Apply the Library sort selector to the "exported" song list in memory.
 *
 * Every other Library branch hands (sortType, descending) to the DAO, which sorts in SQL. The
 * exported branch reads its rows with `SELECT * FROM song WHERE id IN (:ids)` — SQLite guarantees no
 * ordering for that — so the tab used to ignore the 4 sort options and the asc/desc arrow entirely.
 * Ordering rules mirror [iad1tya.echo.music.db.DatabaseDao.songs] / `likedSongs`; CREATE_DATE has no
 * SQL equivalent here (an exported song need not be in the library), so it falls back to the order of
 * the exported id list, i.e. the order the songs were exported.
 */
internal fun List<Song>.sortedAsExported(
    exportedSongIds: List<String>,
    sortType: SongSortType,
    descending: Boolean,
): List<Song> {
    val collator = Collator.getInstance(Locale.getDefault())
    collator.strength = Collator.PRIMARY
    val ascending = when (sortType) {
        SongSortType.CREATE_DATE -> {
            val exportPosition = exportedSongIds.withIndex().associate { (index, id) -> id to index }
            sortedBy { exportPosition[it.song.id] ?: Int.MAX_VALUE }
        }

        SongSortType.NAME -> sortedWith(compareBy(collator) { it.song.title })

        SongSortType.ARTIST ->
            sortedWith(
                compareBy<Song, String>(collator) { song ->
                    song.artists.joinToString("") { it.name }
                }.thenBy(collator) { it.album?.title.orEmpty() },
            )

        SongSortType.PLAY_TIME -> sortedBy { it.song.totalPlayTime }
    }
    return ascending.reversed(descending)
}

@HiltViewModel
class LibrarySongsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    downloadUtil: DownloadUtil,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    // Row 801: one existence check for every sort and filter change (rule 7).
    private val exportedIdsOnDevice = exportedSongIdsOnDeviceIn(viewModelScope, context)

    val allSongs =
        context.dataStore.data
            .map {
                Pair(
                    Triple(
                        it[SongFilterKey].toEnum(SongFilter.LIKED),
                        it[SongSortTypeKey].toEnum(SongSortType.CREATE_DATE),
                        (it[SongSortDescendingKey] ?: true),
                    ),
                    Pair(it[HideExplicitKey] ?: false, it[HideVideoSongsKey] ?: false)
                )
            }.distinctUntilChanged()
            .flatMapLatest { (filterSort, hideConfig) ->
                val (filter, sortType, descending) = filterSort
                val (hideExplicit, hideVideoSongs) = hideConfig
                (when (filter) {
                    SongFilter.LIBRARY -> database.songs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    SongFilter.LIKED -> database.likedSongs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    SongFilter.DOWNLOADED -> database.downloadedSongs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    SongFilter.UPLOADED -> database.uploadedSongs(sortType, descending).map { it.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs) }
                    // Row 801 (H30): only exports whose file is still on the phone.
                    SongFilter.EXPORTED -> exportedIdsOnDevice.flatMapLatest { ids ->
                        // Until the first check answers: an empty list, not the previous filter's songs.
                        if (ids == null) return@flatMapLatest flowOf(emptyList())
                        // `WHERE id IN (...)` comes back unordered, so the sort selector is applied here.
                        database.getSongsByIdsFlowChunked(ids).map {
                            it.filterExplicit(hideExplicit)
                                .filterVideoSongs(hideVideoSongs)
                                .sortedAsExported(ids, sortType, descending)
                        }
                    }
                    // Final display step: pin liked songs to the top across every filter (stable — the
                    // user's chosen sort order is preserved within the liked and non-liked groups). For the
                    // LIKED filter this is a harmless no-op since every row is already liked.
                }).map { it.likedFirst() }
            }
            // Owner 2026-10-06: songs known to be unavailable are not shown (downloaded ones always are).
            .combine(iad1tya.echo.music.utils.UnavailableSongs.ids) { songs, hidden ->
                iad1tya.echo.music.utils.UnavailableSongs.hideUnavailable(songs, hidden)
            }
            .withoutNotRecommended { hides(it) }
            // Collapse the burst of emissions Room fires while a sync writes block after block: conflate
            // keeps only the latest list when Compose is still recomposing the previous one, so we don't
            // re-run the whole list build for every intermediate batch. On the idle (non-sync) path
            // emissions are infrequent, so conflate is a no-op and the latest value always arrives.
            .conflate()
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // In-memory search query over the songs currently in the library (the screen folds it into its list).
    val searchQuery = MutableStateFlow("")

    fun syncLikedSongs() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncLikedSongs() }
    }

    fun syncLibrarySongs() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncLibrarySongs() }
    }

    fun syncUploadedSongs() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncUploadedSongs() }
    }
}

@HiltViewModel
class LibraryArtistsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    // EXCLUSIVELY the artists the account is subscribed to (`followedByUserAt`, which the subscription
    // sync stamps and mirrors — SyncUtils.executeSyncArtistsSubscriptions). There is deliberately no
    // "everything the library has a song of" source any more: owner 2026-10-20, «me salen artistas y
    // cuando me meto me sale que no estoy suscrito … porque tengo una canción agregada de ese artista».
    // The old `ArtistFilterKey` (Me gusta / Biblioteca) is no longer read; a stored "Biblioteca" is inert.
    val allArtists =
        context.dataStore.data
            .map {
                it[ArtistSortTypeKey].toEnum(ArtistSortType.CREATE_DATE) to
                    (it[ArtistSortDescendingKey] ?: true)
            }.distinctUntilChanged()
            .flatMapLatest { (sortType, descending) ->
                database.artistsBookmarked(sortType, descending)
            }
            .withoutNotRecommended { hides(it) }
            .conflate() // collapse mid-sync emission bursts (see LibrarySongsViewModel)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    // In-memory search over the subscribed artists.
    val searchQuery = MutableStateFlow("")

    val filteredArtists =
        combine(allArtists, searchQuery) { list, query ->
            if (query.isBlank()) list
            else list.filter { it.artist.name.contains(query, ignoreCase = true) }
        }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncArtistsSubscriptions() }
    }

    private val refreshedArtistsThisSession = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    // Row 1003: a refresh that FAILED (a request was made) is asked again when the network comes back, or when the list is shown
    // again a minute and then ten after the failure — never because the list re-emitted (it does on every song write while music
    // plays). After three failures only a network change reopens it ([PhotoRetryGate]).
    private val refreshRetries = PhotoRetryGate()
    private val shown = MutableStateFlow(0)

    /** The artists list came on screen. */
    fun onShown() {
        shown.value++
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            // Row 1003 (owner 2026-12-06, «en cualquier lado que deba cargar portadas»): only an ANSWER marks an artist done. The
            // old filter marked every candidate before `take(10)`, so past the first ten none was ever asked, and a failure never again.
            var lastShown = -1
            combine(allArtists, NetworkState.online, NetworkState.epoch, shown) { artists, _, _, tick -> artists to tick }.collect { (artists, tick) ->
                val reShown = tick != lastShown
                lastShown = tick
                if (!NetworkState.online.value) return@collect
                artists
                    .map { it.artist }
                    .filter {
                        (it.thumbnailUrl == null || Duration.between(
                            it.lastUpdateTime,
                            LocalDateTime.now()
                        ) > Duration.ofDays(10)) && it.id !in refreshedArtistsThisSession &&
                            refreshRetries.mayTry(it.id, NetworkState.epoch.value, SystemClock.elapsedRealtime(), byTime = reShown)
                    }.take(10).forEach { artist ->
                        val epoch = NetworkState.epoch.value
                        if (!artist.isYouTubeArtist) {
                            // No channel to read: its photo by name, and only when it has none. Only a request that failed counts.
                            if (!artist.thumbnailUrl.isNullOrBlank()) {
                                refreshedArtistsThisSession.add(artist.id)
                                return@forEach
                            }
                            val answer = ArtistPhotoByName.fill(context, database, artist)
                            if (answer.settles) refreshedArtistsThisSession.add(artist.id)
                            if (answer == ArtistPhotoByName.Answer.Failed) {
                                refreshRetries.failed(artist.id, epoch, SystemClock.elapsedRealtime())
                            }
                            return@forEach
                        }
                        YouTube.artist(artist.id).onSuccess { artistPage ->
                            refreshedArtistsThisSession.add(artist.id)
                            database.query {
                                update(artist, artistPage)
                            }
                        }.onFailure {
                            refreshRetries.failed(artist.id, epoch, SystemClock.elapsedRealtime())
                        }
                    }
            }
        }
    }
}

@HiltViewModel
class LibraryAlbumsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    val allAlbums =
        context.dataStore.data
            .map {
                Pair(
                    Triple(
                        it[AlbumFilterKey].toEnum(AlbumFilter.LIKED),
                        it[AlbumSortTypeKey].toEnum(AlbumSortType.CREATE_DATE),
                        it[AlbumSortDescendingKey] ?: true,
                    ),
                    it[HideExplicitKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (filterSort, hideExplicit) ->
                val (filter, sortType, descending) = filterSort
                when (filter) {
                    AlbumFilter.LIKED -> database.albumsLiked(sortType, descending).map { it.filterExplicitAlbums(hideExplicit) }
                    AlbumFilter.LIBRARY -> database.albums(sortType, descending).map { it.filterExplicitAlbums(hideExplicit) }
                    AlbumFilter.UPLOADED -> database.albumsUploaded(sortType, descending).map { it.filterExplicitAlbums(hideExplicit) }
                }
            }
            .withoutNotRecommended { hides(it) }
            .conflate() // collapse mid-sync emission bursts (see LibrarySongsViewModel)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Row 627 (offline: only albums with downloads). Held here so Back finds it filled and the grid keeps its place. */
    val downloadedAlbumIds = database.albumIdsWithDownloads().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncLikedAlbums() }
    }

    init {
        viewModelScope.launch(Dispatchers.IO) {
            allAlbums.collect { albums ->
                albums
                    .filter {
                        it.album.songCount == 0
                    }.forEach { album ->
                        YouTube
                            .album(album.id)
                            .onSuccess { albumPage ->
                                database.query {
                                    update(album.album, albumPage, album.artists)
                                }
                            }.onFailure {
                                reportException(it)
                                if (it.message?.contains("NOT_FOUND") == true) {
                                    database.query {
                                        delete(album.album)
                                    }
                                }
                            }
                    }
            }
        }
    }
}

@HiltViewModel
class LibraryPlaylistsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    val allPlaylists =
        context.dataStore.data
            .map {
                Triple(
                    it[PlaylistSortTypeKey].toEnum(PlaylistSortType.CREATE_DATE),
                    it[PlaylistSortDescendingKey] ?: true,
                    it[HideYoutubeShortsKey] ?: false
                )
            }.distinctUntilChanged()
            .flatMapLatest { (sortType, descending, hideYoutubeShorts) ->
                // Row 1001 (owner 2026-12-06: «Fijadas en Inicio, nada en Biblioteca»): the two lists Aura builds live in Inicio only.
                database.playlists(sortType, descending).map { list ->
                    list.filterNot { it.id in iad1tya.echo.music.reco.AuraListHomePin.IDS }.filterYoutubeShorts(hideYoutubeShorts)
                }
            }
            .withoutNotRecommended { hides(it) }
            .conflate() // collapse mid-sync emission bursts (see LibrarySongsViewModel)
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /** Row 627 (offline: only playlists with downloads). Held here so Back finds it filled and the grid keeps its place. */
    val downloadedPlaylistIds = database.playlistIdsWithDownloads().stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    /**
     * Row 1090: the lists whose songs were played longest in the last 30 days, most first. Room reads it again when a play or a
     * list changes, only while Listas is on screen.
     */
    val mostPlayedIds: StateFlow<List<String>> =
        database.mostPlayedPlaylistIds(System.currentTimeMillis() - MOST_PLAYED_WINDOW_MS, limit = 40)
            .catch { emit(emptyList()) }
            .flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private companion object {
        const val MOST_PLAYED_WINDOW_MS = 30L * 24 * 60 * 60 * 1000
    }

    fun sync() {
        viewModelScope.launch(Dispatchers.IO) { syncUtils.syncSavedPlaylists() }
    }

    val topValue =
        context.dataStore.data
            .map { it[TopSize] ?: "50" }
            .distinctUntilChanged()
}

@HiltViewModel
class ArtistSongsViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val artistId = savedStateHandle.get<String>("artistId")!!

    // Row 965 / owner 2026-12-06: opened from the online artist page's «Tu biblioteca» → the same liked-only list; every other
    // way in (local / offline artist page, classic screen) keeps the wide library list.
    private val ownLibrary = savedStateHandle.get<Boolean>("ownLibrary") ?: false
    // The name the page's section matched with (ArtistViewModel.libraryMatchName: the library row's name or the page title), so an
    // artist with no row under this id lists here the same songs as there. Empty from every other way in: the row's name, as before.
    private val matchName = savedStateHandle.get<String>("matchName").orEmpty()
    val artist =
        database
            .artist(artistId)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    val songs =
        combine(
            artist.map { matchName.ifBlank { it?.artist?.name.orEmpty() } }.distinctUntilChanged(),
            context.dataStore.data
                .map {
                    Triple(
                        it[ArtistSongSortTypeKey].toEnum(ArtistSongSortType.CREATE_DATE) to (it[ArtistSongSortDescendingKey]
                            ?: true),
                        it[HideExplicitKey] ?: false,
                        // Same rule as the artist page's lists (ArtistViewModel): Data Saver hides videos too.
                        (it[HideVideoSongsKey] ?: false) || (it[DataSaverEnabledKey] ?: false)
                    )
                }.distinctUntilChanged(),
        ) { name, prefs -> name to prefs }
            .flatMapLatest { (name, prefs) ->
                val (sortDesc, hideExplicit, hideVideoSongs) = prefs
                val (sortType, descending) = sortDesc
                // Liked-only + same-name artist ids (YTM channel vs LA########).
                (if (ownLibrary) database.artistPageLibrarySongs(artistId, name) else database.artistLibraryOrLikedSongs(artistId, name)).let { own ->
                    // Owner 2026-12-22: the same songs as the page's section, the cloud's included, in the order the query gives.
                    if (!ownLibrary) own else own.withCloudSongsOf(database, name).map { all -> all.sortedBy { it.song.inLibrary ?: it.song.likedDate } }
                }.map { all ->
                    // Row 2332: an artist of the user's own files lists only those.
                    val list = if (iad1tya.echo.music.localmedia.isLocalArtistId(artistId)) all.filter { it.song.isLocal } else all
                    val sorted = when (sortType) {
                        ArtistSongSortType.CREATE_DATE -> list
                        ArtistSongSortType.NAME -> list.sortedBy { it.song.title.lowercase() }
                        ArtistSongSortType.PLAY_TIME -> list.sortedBy { it.song.totalPlayTime }
                    }.let { if (descending) it.asReversed() else it }
                    sorted.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs)
                }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
}

@HiltViewModel
class LibraryMixViewModel
@Inject
constructor(
    @ApplicationContext context: Context,
    database: MusicDatabase,
    private val syncUtils: SyncUtils,
) : ViewModel() {
    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing = _isRefreshing.asStateFlow()

    val syncAllLibrary = {
         viewModelScope.launch(Dispatchers.IO) {
             syncUtils.tryAutoSync()
         }
    }

    fun refresh() {
        viewModelScope.launch(Dispatchers.IO) {
            _isRefreshing.value = true
            try {
                syncUtils.performFullSyncSuspend()
            } finally {
                // Cancel/throw must never leave PullToRefresh spinning forever.
                _isRefreshing.value = false
            }
        }
    }

    val topValue =
        context.dataStore.data
            .map { it[TopSize] ?: "50" }
            .distinctUntilChanged()
    var artists =
        database
            .artistsBookmarked(
                ArtistSortType.CREATE_DATE,
                true,
            ).withoutNotRecommended { hides(it) }
            .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    var albums = context.dataStore.data
        .map { it[HideExplicitKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideExplicit ->
            database.albumsLiked(AlbumSortType.CREATE_DATE, true).map { it.filterExplicitAlbums(hideExplicit) }
        }.withoutNotRecommended { hides(it) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
    var playlists = context.dataStore.data
        .map { it[HideYoutubeShortsKey] ?: false }
        .distinctUntilChanged()
        .flatMapLatest { hideYoutubeShorts ->
            database.playlists(PlaylistSortType.CREATE_DATE, true).map { it.filterYoutubeShorts(hideYoutubeShorts) }
        }.withoutNotRecommended { hides(it) }
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            albums.collect { albums ->
                albums
                    .filter {
                        it.album.songCount == 0
                    }.forEach { album ->
                        YouTube
                            .album(album.id)
                            .onSuccess { albumPage ->
                                database.query {
                                    update(album.album, albumPage, album.artists)
                                }
                            }.onFailure {
                                reportException(it)
                                if (it.message?.contains("NOT_FOUND") == true) {
                                    database.query {
                                        delete(album.album)
                                    }
                                }
                            }
                    }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            artists.collect { artists ->
                artists
                    .map { it.artist }
                    .filter {
                        it.thumbnailUrl == null ||
                                Duration.between(
                                    it.lastUpdateTime,
                                    LocalDateTime.now(),
                                ) > Duration.ofDays(10)
                    }.forEach { artist ->
                        YouTube.artist(artist.id).onSuccess { artistPage ->
                            database.query {
                                update(artist, artistPage)
                            }
                        }
                    }
            }
        }
    }
}
