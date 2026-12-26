package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import iad1tya.echo.music.cloud.CloudAlbumRow
import iad1tya.echo.music.cloud.CloudAlbumSort
import iad1tya.echo.music.cloud.CloudArtistRow
import iad1tya.echo.music.cloud.CloudArtistSort
import iad1tya.echo.music.cloud.CloudBrowse
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.cloud.CloudLibraryPage
import iad1tya.echo.music.cloud.CloudLibraryStats
import iad1tya.echo.music.cloud.CloudLibraryStore
import iad1tya.echo.music.cloud.CloudLogLabel
import iad1tya.echo.music.cloud.CloudRepository
import iad1tya.echo.music.cloud.CloudSongFilter
import iad1tya.echo.music.cloud.CloudSongSort
import iad1tya.echo.music.cloud.CloudStreams
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.constants.CloudAlbumSortDescendingKey
import iad1tya.echo.music.constants.CloudAlbumSortKey
import iad1tya.echo.music.constants.CloudArtistSortDescendingKey
import iad1tya.echo.music.constants.CloudArtistSortKey
import iad1tya.echo.music.constants.CloudSongSortDescendingKey
import iad1tya.echo.music.constants.CloudSongSortKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.di.ApplicationScope
import iad1tya.echo.music.dislike.withoutNotRecommended
import iad1tya.echo.music.extensions.isInternetConnected
import iad1tya.echo.music.extensions.toEnum
import iad1tya.echo.music.utils.dataStore
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Registry row 1212 — Biblioteca ▸ «Nube». The songs come from the library itself (the rows the cloud index wrote, row 891),
 * so the page follows every index, wherever it was started. «Sincronizar» runs the SAME index as «Actualizar música de la
 * nube» in Ajustes ▸ Nube, only when the user asks (no timer, no polling, no sync on opening: battery rule 7; opening only starts the cloud's
 * engine so a tap plays sooner, owner 2026-12-24, and it stops by itself a minute later); it belongs
 * to the app, so leaving the page never stops it half-way.
 *
 * Owner 2026-12-21 («como otro reproductor, por álbumes, carpetas y canciones»): the same songs as albums, artists, folders,
 * shelves and search results ([CloudBrowse]), built off the main thread each time the library or the index changes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CloudLibraryViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val repository: CloudRepository,
    private val indexer: CloudLibraryIndexer,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    /** What the last «Sincronizar» did ([songs] in the cloud library, [complete] = every chosen folder read). */
    data class SyncResult(val songs: Int, val complete: Boolean)

    data class Ui(
        /** null while reading; false: nothing chosen yet, the page sends to Ajustes ▸ Nube. */
        val hasFolders: Boolean? = null,
        val syncing: Boolean = false,
        val result: SyncResult? = null,
        val failed: Boolean = false,
        /** Owner 2026-12-21: the cloud library's numbers, from the index on disk (no network). null while reading. */
        val stats: CloudLibraryStats? = null,
    )

    /** null while loading (the page draws nothing yet, as the other collections). */
    val songs: StateFlow<List<Song>?> = database.localSongs()
        .map { rows -> CloudLibraryPage.songsOf(rows, { it.id }, { it.song.title }) }
        .withoutNotRecommended { hides(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The last one built, for [CloudBrowse] to take from it what a like or a play did not change. */
    @Volatile
    private var built: CloudBrowse? = null

    /** null while loading. The folders come from the index on disk, what was heard last from the history: no network. */
    val browse: StateFlow<CloudBrowse?> = combine(songs.filterNotNull(), CloudLibraryStore.revision) { rows, _ -> rows }
        .mapLatest { rows ->
            val heard = database.recentPlayedSongIds(RECENT_LOOKBACK).filter { it.isCloudSongId() }
            CloudBrowse(rows, CloudLibraryStore.read(context).files, heard, previous = built).also { built = it }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    data class SongView(
        val filter: CloudSongFilter = CloudSongFilter.ALL,
        val sort: CloudSongSort = CloudSongSort.NAME,
        val descending: Boolean = false,
    )

    private val songFilter = MutableStateFlow(CloudSongFilter.ALL)

    /** null until the saved order is read, so the list is never drawn in one order and then in another. The filter starts at «Todo». */
    val songView: StateFlow<SongView?> = combine(songFilter, context.dataStore.data) { filter, prefs ->
        SongView(filter, prefs[CloudSongSortKey].toEnum(CloudSongSort.NAME), prefs[CloudSongSortDescendingKey] ?: false)
    }.distinctUntilChanged().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setSongView(view: SongView) {
        songFilter.value = view.filter
        viewModelScope.launch {
            context.dataStore.edit { prefs ->
                prefs[CloudSongSortKey] = view.sort.name
                prefs[CloudSongSortDescendingKey] = view.descending
            }
        }
    }

    /** «Canciones» as filtered and sorted; null while loading. */
    val songList: StateFlow<List<Song>?> = combine(browse.filterNotNull(), songView.filterNotNull()) { library, view -> library to view }
        .mapLatest { (library, view) ->
            CloudBrowse.sortSongs(CloudBrowse.filterSongs(library.songs, view.filter), view.sort, view.descending, library.addedMs)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** «Álbumes» and «Artistas» in the order chosen on their page (saved by its sort control); null while loading. */
    val albumList: StateFlow<List<CloudAlbumRow>?> = combine(browse.filterNotNull().map { it.albums }, context.dataStore.data) { albums, prefs ->
        Triple(albums, prefs[CloudAlbumSortKey].toEnum(CloudAlbumSort.NAME), prefs[CloudAlbumSortDescendingKey] ?: false)
    }.distinctUntilChanged()
        .mapLatest { (albums, sort, descending) -> CloudBrowse.sortAlbums(albums, sort, descending) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val artistList: StateFlow<List<CloudArtistRow>?> = combine(browse.filterNotNull().map { it.artists }, context.dataStore.data) { artists, prefs ->
        Triple(artists, prefs[CloudArtistSortKey].toEnum(CloudArtistSort.NAME), prefs[CloudArtistSortDescendingKey] ?: false)
    }.distinctUntilChanged()
        .mapLatest { (artists, sort, descending) -> CloudBrowse.sortArtists(artists, sort, descending) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    fun setQuery(text: String) {
        _query.value = text
    }

    private val _selection = MutableStateFlow<Set<String>?>(null)

    /** The songs marked, null when not selecting. Kept here, not in saved state: a whole big library may be marked. */
    val selection: StateFlow<Set<String>?> = _selection.asStateFlow()

    fun setSelection(ids: Set<String>?) {
        _selection.value = ids
    }

    /** What the search of the whole cloud finds; null while nothing is typed. */
    val found: StateFlow<CloudBrowse.Found?> = combine(browse.filterNotNull(), _query) { library, text -> library to text }
        .mapLatest { (library, text) -> if (text.isBlank()) null else library.search(text) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _ui = MutableStateFlow(Ui())
    val ui: StateFlow<Ui> = _ui.asStateFlow()

    /** Where a running import is (step, folders, songs, titles read): counts only. */
    val progress: StateFlow<CloudLibraryIndexer.Progress?> = indexer.progress

    private var work: Deferred<CloudLibraryIndexer.Summary>? = null

    private fun busy() = indexer.running.value || work?.isActive == true

    init {
        // An index started elsewhere (Ajustes ▸ Nube, the once-a-day one at start) shows here as running too.
        viewModelScope.launch {
            indexer.running.collect { running ->
                _ui.update { it.copy(syncing = busy()) }
                if (!running) _ui.update { it.copy(stats = repository.libraryStats()) }
            }
        }
    }

    /** Called when the page shows: the folders may have been chosen in Ajustes ▸ Nube meanwhile. A file read, no network. */
    fun loadFolders() {
        // Owner 2026-12-24 («le cuesta bastante en empezar a reproducir»): the cloud gets ready while the page shows.
        viewModelScope.launch(Dispatchers.IO) {
            if (!context.dataStore.data.first()[OfflineModeKey].let { it == true } && context.isInternetConnected()) {
                CloudStreams.prewarm(context)
            }
        }
        viewModelScope.launch {
            val hasFolders = CloudLibraryPage.hasFolders(repository.chosenFolders())
            _ui.update { it.copy(hasFolders = hasFolders) }
        }
    }

    /** Its result was seen: the card goes back to its place. A failure stays until the next try. */
    fun clearSyncResult() {
        _ui.update { it.copy(result = null) }
    }

    /** «Sincronizar» / pull to refresh. */
    fun sync() {
        if (_ui.value.syncing) return
        _ui.update { it.copy(syncing = true, failed = false) }
        val job = appScope.async { indexer.index(CloudLibraryIndexer.Trigger.USER) }
        work = job
        viewModelScope.launch {
            try {
                val summary = job.await()
                _ui.update { it.copy(syncing = busy(), result = SyncResult(summary.songs, summary.complete)) }
            } catch (e: CancellationException) {
                if (job.isCancelled) _ui.update { it.copy(syncing = busy()) }
                throw e
            } catch (e: Throwable) {
                // A stable label only (rule 4: never a folder, an account or rclone's text).
                Timber.tag("Cloud").w("cloud: library sync failed (%s)", CloudLogLabel.of(e))
                _ui.update { it.copy(syncing = busy(), failed = true) }
            }
        }
    }

    private companion object {
        /** The history's last different songs looked at for «Seguir escuchando» (the cloud's among them). */
        const val RECENT_LOOKBACK = 500
    }
}
