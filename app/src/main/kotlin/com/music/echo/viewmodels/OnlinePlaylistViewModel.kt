

package iad1tya.echo.music.viewmodels

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.models.filterVideoSongs
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.constants.AccountEmailKey
import iad1tya.echo.music.utils.CompletedDataStore
import iad1tya.echo.music.utils.ImportFollowsAccounts
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.PlaylistCompletion
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.reportException
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class OnlinePlaylistViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    savedStateHandle: SavedStateHandle,
    private val database: MusicDatabase
) : ViewModel() {
    private val playlistId = savedStateHandle.get<String>("playlistId")!!
    private val autoSave = savedStateHandle.get<Boolean>("autoSave") ?: false
    private var hasAutoSaved = false

    val playlist = MutableStateFlow<PlaylistItem?>(null)

    // Raw playlist order as returned by YouTube (relatedness order). The public [playlistSongs] pins the
    // user's liked songs to the top; keeping the raw list separate lets continuations append cleanly.
    private val _rawSongs = MutableStateFlow<List<SongItem>>(emptyList())

    // Ids of songs the user has liked locally. Online SongItems carry no local `liked` flag, so we
    // cross-reference the DB to pin liked items to the top. Updates live as the user likes/unlikes.
    private val likedIds = database.likedSongIds()
        .map { it.toHashSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, HashSet())

    // Displayed list: liked songs pinned to the top, YouTube relatedness order preserved within each
    // group (sortedBy is stable). The screen builds both the row list AND the play queue from this, so
    // the tapped index stays aligned after the re-sort.
    //
    // Owner 2026-10-06 ("cualquier canción que ya no esté disponible no se la muestres… sin importar que
    // pertenezca a una lista mía"): songs YouTube Music greys out, or that are known unavailable, are left
    // out of the DISPLAYED list only — and therefore out of the queue built from it. [_rawSongs] keeps them,
    // so saving the playlist, the repair pass and pagination see exactly what YouTube returned.
    //
    // Row 972 (owner 2026-12-06): a list that mixes videos and songs shows its videos first, each group in the order
    // above. Here, so the rows and the queue agree, and every page that arrives later is placed the same way.
    val playlistSongs: StateFlow<List<SongItem>> =
        combine(_rawSongs, likedIds, iad1tya.echo.music.utils.UnavailableSongs.ids) { songs, liked, hidden ->
            songs.filterNot { it.unavailable || it.id in hidden }
                .sortedBy { if (it.id in liked) 0 else 1 }
                .let { list -> iad1tya.echo.music.utils.VideosFirst.order(list) { it.isVideoSong } }
        }.combine(iad1tya.echo.music.dislike.NotRecommended.live) { list, hidden ->
            hidden.withoutUnlessAll(list) { hides(it) }
        }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val relatedItems = MutableStateFlow<List<YTItem>>(emptyList())

    /** Beta9 D (owner 2026-12-10): the foot of the Spotify and Apple lists (row 975); nothing is read until the phone page reaches it. */
    val footer = ExternalListFooter(context, database, null, null, viewModelScope, youTubeListId = playlistId)

    private val _isLoading = MutableStateFlow(true)
    val isLoading = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()

    private val _isLoadingMore = MutableStateFlow(false)
    val isLoadingMore = _isLoadingMore.asStateFlow()

    val dbPlaylist = database.playlistByBrowseId(playlistId)
        .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private val _hasMorePages = MutableStateFlow(false)

    /** Row 1066: pages of the list still to come ([continuation] as state): the foot waits for the whole list. */
    val hasMorePages = _hasMorePages.asStateFlow()

    @Volatile
    var continuation: String? = null
        private set(value) {
            field = value
            _hasMorePages.value = value != null
        }

    private var proactiveLoadJob: Job? = null

    // Background "completion / repair" pass — swaps unplayable tracks for playable equivalents. Kept as its
    // own job so it can be cancelled/retried independently of paging and never blocks initial display.
    private var completionJob: Job? = null

    // True once EVERY page of the playlist has been loaded (continuation exhausted normally, not via an
    // error). Only then is the repaired list cached for the session — a failure-truncated load must be
    // repaired for display but retried (and re-completed) on the next open.
    @Volatile
    private var reachedEnd = false

    // Data saving: this open's first page as [OnlinePlaylistKept] (no songs yet); the whole list is kept on the phone with it.
    @Volatile
    private var keptTemplate: OnlinePlaylistKept? = null

    // The kept list's name for the account signed in when this open started.
    @Volatile
    private var keptName: String? = null

    companion object {
        // Per-playlist session cache of the repaired (completion-driven) song list, keyed by the kept list's name
        // ([OnlinePlaylistKept.nameOf]: account + playlist, so another account never gets this one's list), so
        // re-opening the same playlist shows the fully-playable list instantly and never re-runs the repair
        // network calls. Mirrors ArtistItemsViewModel.completedCache. In-memory only (no Room migration).
        private val completedCache =
            java.util.concurrent.ConcurrentHashMap<String, List<SongItem>>()

        /** Memory pressure (`App.onTrimMemory`): an open playlist keeps its own list; the next visit loads and repairs it again. */
        fun trimMemory() {
            completedCache.clear()
        }
    }

    init {
        fetchInitialPlaylistData()
    }

    private fun fetchInitialPlaylistData() {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            _error.value = null
            continuation = null
            reachedEnd = false
            keptTemplate = null
            proactiveLoadJob?.cancel()
            completionJob?.cancel()

            // Data saving: the list kept on the phone is shown at once (a failed read just leaves the network load as before).
            val hideVideos = context.dataStore.get(HideVideoSongsKey, false)
            val name = currentKeptName()
            keptName = name
            val kept = if (completedCache[name] == null) readKept(hideVideos) else null
            if (kept != null && playlist.value == null) {
                playlist.value = kept.playlist
                _rawSongs.value = kept.songs
            }
            // Row 1094: back to a list read whole this session, its kept header and that list show at once too (the network refreshes them).
            val shownFromMemory = completedCache[name]
            if (kept == null && shownFromMemory != null && playlist.value == null) {
                readKept(hideVideos)?.let {
                    playlist.value = it.playlist
                    _rawSongs.value = shownFromMemory
                }
            }

            YouTube.playlist(playlistId)
                .onSuccess { playlistPage ->
                    playlist.value = playlistPage.playlist
                    val pageIds = playlistPage.songs.map { it.id }
                    keptTemplate = OnlinePlaylistKept(
                        OnlinePlaylistKept.VERSION, playlistId, playlistPage.playlist, pageIds, hideVideos, emptyList(), System.currentTimeMillis(),
                    )
                    val pageSongs = applySongFilters(playlistPage.songs)
                    val unchanged = kept?.takeIf { it.sameAs(playlistPage.playlist, pageIds, hideVideos, System.currentTimeMillis()) }
                    _rawSongs.value = unchanged?.songs ?: pageSongs
                    relatedItems.value = playlistPage.related ?: emptyList()
                    // row 1093: the related shelves YouTube leaves for a second answer are read after the list is shown.
                    if (playlistPage.related == null) playlistPage.continuation?.let { token ->
                        viewModelScope.launch(Dispatchers.IO) { YouTube.playlistRelated(token).onSuccess { relatedItems.value = it } }
                    }
                    continuation = playlistPage.songsContinuation
                    _isLoading.value = false
                    refreshStoredThumbnail(playlistPage.playlist)

                    if (autoSave && !hasAutoSaved && _rawSongs.value.isNotEmpty()) {
                        hasAutoSaved = true
                        viewModelScope.launch(Dispatchers.IO) {
                            val existing = database.playlistByBrowseId(playlistId).first()
                            if (existing == null) {
                                database.withTransaction {
                                    val newPlaylist = iad1tya.echo.music.db.entities.PlaylistEntity(
                                        name = playlistPage.playlist.title,
                                        browseId = playlistPage.playlist.id,
                                        isEditable = playlistPage.playlist.isEditable,
                                    )
                                    database.insert(newPlaylist)
                                    val playlistObj = iad1tya.echo.music.db.entities.Playlist(
                                        playlist = newPlaylist,
                                        songCount = 0,
                                        songThumbnails = emptyList()
                                    )
                                    database.addSongToPlaylist(playlistObj, _rawSongs.value.map { it.id })
                                }
                            }
                        }
                    }

                    // Instant re-open: a fully-repaired list from earlier this session is the authority and
                    // needs no more network (the base fetch already gave us metadata/related). It was cached
                    // only after a COMPLETE load, so it holds every track — stop paging and publish in one
                    // shot instead of re-completing.
                    val cached = completedCache[name]
                    if (cached != null) {
                        _rawSongs.value = cached
                        continuation = null
                        reachedEnd = true
                        proactiveLoadJob?.cancel()
                        return@onSuccess
                    }

                    // Data saving: YouTube's first page is the kept one, so the kept whole list stands — no other page; the repair
                    // pass runs again (on the kept list, keeping its age) only when the last one did not get every answer.
                    if (unchanged != null) {
                        continuation = null
                        reachedEnd = true
                        if (unchanged.repairPending && unchanged.repairAttempts < OnlinePlaylistKept.MAX_REPAIR_ATTEMPTS) {
                            keptTemplate = keptTemplate?.copy(savedAt = unchanged.savedAt, repairAttempts = unchanged.repairAttempts)
                            launchPlaylistCompletion()
                        } else {
                            completedCache[name] = unchanged.songs
                        }
                        return@onSuccess
                    }

                    if (continuation != null) {
                        startProactiveBackgroundLoading()
                    } else {
                        // Single-page playlist: fully loaded now → repair it in the background, one-shot.
                        reachedEnd = true
                        launchPlaylistCompletion()
                    }
                }.onFailure { throwable ->
                    _error.value = throwable.message?.takeIf { it.isNotBlank() }
                        ?: throwable::class.java.simpleName
                        ?: "Failed to load playlist"
                    _isLoading.value = false
                    reportException(throwable)
                }
        }
    }

    private fun startProactiveBackgroundLoading() {
        proactiveLoadJob?.cancel() 
        proactiveLoadJob = viewModelScope.launch(Dispatchers.IO) {
            var currentProactiveToken = continuation
            while (currentProactiveToken != null && isActive) {
                
                if (_isLoadingMore.value) {
                    
                    
                    break 
                }

                YouTube.playlistContinuation(currentProactiveToken)
                    .onSuccess { playlistContinuationPage ->
                        val currentSongs = _rawSongs.value.toMutableList()
                        currentSongs.addAll(playlistContinuationPage.songs)
                        _rawSongs.value = applySongFilters(currentSongs)
                        currentProactiveToken = playlistContinuationPage.continuation

                        this@OnlinePlaylistViewModel.continuation = currentProactiveToken
                    }.onFailure { throwable ->
                        reportException(throwable)
                        currentProactiveToken = null
                    }
            }

            // The loop ended. If it was NOT pre-empted by a manual loadMore (which flips _isLoadingMore and
            // breaks / cancels this job), every page we could load is in → run the ONE background repair
            // pass over the full list. Cache only when the continuation drained cleanly (a mid-load failure
            // leaves continuation non-null, so it repairs for display but is not cached → retried next time).
            if (isActive && !_isLoadingMore.value) {
                reachedEnd = this@OnlinePlaylistViewModel.continuation == null
                launchPlaylistCompletion()
            }
        }
    }

    fun loadMoreSongs() {
        if (_isLoadingMore.value) return 
        
        val tokenForManualLoad = continuation ?: return 

        proactiveLoadJob?.cancel() 
        _isLoadingMore.value = true

        viewModelScope.launch(Dispatchers.IO) {
            YouTube.playlistContinuation(tokenForManualLoad)
                .onSuccess { playlistContinuationPage ->
                    val currentSongs = _rawSongs.value.toMutableList()
                    currentSongs.addAll(playlistContinuationPage.songs)
                    _rawSongs.value = applySongFilters(currentSongs)
                    continuation = playlistContinuationPage.continuation
                }.onFailure { throwable ->
                    reportException(throwable)
                }.also {
                    _isLoadingMore.value = false

                    if (continuation != null && isActive) {
                        startProactiveBackgroundLoading()
                    } else if (continuation == null && isActive) {
                        // Manual load drained the last page → nothing left to page. Run the repair pass now,
                        // since proactive loading won't be (re)started to reach the end.
                        reachedEnd = true
                        launchPlaylistCompletion()
                    }
                }
        }
    }

    /**
     * Launch the bounded background repair pass over the CURRENT full song list. Swaps unplayable tracks
     * (duration == null) for playable equivalents via [PlaylistCompletion], then publishes the repaired list
     * in ONE shot — never blocking initial display and keeping [continuation] alive. Idempotent: a no-op
     * repair never overwrites the live list.
     */
    private fun launchPlaylistCompletion() {
        completionJob?.cancel()
        completionJob = viewModelScope.launch(Dispatchers.IO) {
            val snapshot = _rawSongs.value
            if (snapshot.isEmpty()) return@launch
            val pass = try {
                PlaylistCompletion.completePlaylist(snapshot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val repaired = pass?.songs ?: snapshot
            // A lookup that failed or timed out is not «no equivalent»: such a pass is not final for the session.
            val answered = pass?.answered == true
            if (repaired !== snapshot && repaired != snapshot) {
                // Some track was actually swapped: cache (when the load was complete) and publish once.
                if (reachedEnd) keep(repaired, answered)
                publishRepaired(repaired, snapshot)
            } else if (reachedEnd) {
                // Nothing needed repair, but the list is final — cache it so re-open is instant and skips
                // the pass entirely. No publish (the live list is already identical).
                keep(repaired, answered)
            }
        }
    }

    /** The kept list, a song YouTube greyed out shown again once the unavailable marks no longer hold it ([UnavailableSongs]). */
    private fun readKept(hideVideos: Boolean): OnlinePlaylistKept? = runCatching {
        CompletedDataStore.shared(context.noBackupFilesDir).read(keptName ?: return null)
            ?.let { OnlinePlaylistKept.decode(playlistId, it) }
    }.getOrNull()?.takeIf { it.hideVideoSongs == hideVideos }?.let { kept ->
        kept.copy(songs = kept.songs.map { if (it.unavailable && !UnavailableSongs.isUnavailable(it.id)) it.copy(unavailable = false) else it })
    }

    /** The kept list's name for the account signed in now. */
    private fun currentKeptName(): String =
        OnlinePlaylistKept.nameOf(ImportFollowsAccounts.tagOf(context.dataStore.get(AccountEmailKey, "")), playlistId)

    /**
     * The whole list of this open, final for the session when [answered] and on the phone for the next one (off the main thread: called
     * from the repair pass). Nothing is kept once the account this open started with is no longer the one signed in.
     */
    private fun keep(songs: List<SongItem>, answered: Boolean) {
        val name = keptName ?: return
        if (name != currentKeptName()) return
        if (answered) completedCache[name] = songs
        val template = keptTemplate ?: return
        val attempts = if (answered) 0 else template.repairAttempts + 1
        runCatching {
            val store = CompletedDataStore.shared(context.noBackupFilesDir)
            store.write(name, OnlinePlaylistKept.encode(template.copy(songs = songs, repairPending = !answered, repairAttempts = attempts)))
            // Signed out while writing: App.forgetAccount may already have emptied the store, so this copy goes too.
            if (name != currentKeptName()) {
                store.remove(name)
                completedCache.remove(name)
            }
        }
    }

    /**
     * Publish [repaired] as the new raw list, merging in any songs the live list gained AFTER [snapshot]
     * (mirrors the merge discipline in ArtistItemsViewModel). [repaired] is the authority for the tracks it
     * covers; only genuinely-new live ids are appended (never a swapped-out original — those ids are in the
     * snapshot), so a late page can't be lost and a broken original can't be resurrected. Keeps continuation.
     */
    private fun publishRepaired(repaired: List<SongItem>, snapshot: List<SongItem>) {
        val repairedIds = repaired.mapTo(HashSet()) { it.id }
        val snapshotIds = snapshot.mapTo(HashSet()) { it.id }
        // Atomic read-modify-write so a page appended by a concurrent loadMoreSongs can't be lost.
        _rawSongs.update { liveNow ->
            val extras = liveNow.filter { it.id !in repairedIds && it.id !in snapshotIds }
            if (extras.isEmpty()) repaired else repaired + extras
        }
    }

    /**
     * Saved copies of online playlists capture thumbnailUrl ONCE at save-time and only account sync
     * (SyncUtils → DatabaseDao.update(entity, item)) ever refreshes it — YT/Spotify auto-mosaic URLs
     * rot when the playlist's content changes, leaving the Library tile dead for users without
     * login/ytmSync. Opening the playlist just fetched the fresh URL, so mirror it into the saved
     * entity. Custom covers (studio_square_thumbnail uploads or local content:// crops) are the
     * user's explicit choice and must never be overwritten. Queries the DAO directly instead of
     * [dbPlaylist].value because that StateFlow is Lazily-shared and may not have emitted yet.
     */
    private fun refreshStoredThumbnail(remotePlaylist: PlaylistItem) {
        val newThumbnailUrl = remotePlaylist.thumbnail ?: return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val saved = database.playlistByBrowseId(playlistId).first() ?: return@launch
                val current = saved.playlist.thumbnailUrl
                val isCustomCover = current != null &&
                    (current.contains("studio_square_thumbnail") || current.contains("content://"))
                if (!isCustomCover && current != newThumbnailUrl) {
                    database.query {
                        update(saved.playlist.copy(thumbnailUrl = newThumbnailUrl))
                    }
                }
            }.onFailure { reportException(it) }
        }
    }

    fun retry() {
        proactiveLoadJob?.cancel()
        fetchInitialPlaylistData()
    }

    private fun applySongFilters(songs: List<SongItem>): List<SongItem> {
        // Learn which songs YouTube Music greys out (and which came back) — see playlistSongs.
        iad1tya.echo.music.utils.UnavailableSongs.learnFrom(songs)
        val hideVideoSongs = context.dataStore.get(HideVideoSongsKey, false)
        val uniqueSongs = songs.distinctBy { it.id }
        if (!hideVideoSongs) return uniqueSongs

        val filtered = uniqueSongs.filterVideoSongs(true)
        // If filtering hides everything, keep original list to avoid false "empty playlist" UX.
        return if (filtered.isEmpty() && uniqueSongs.isNotEmpty()) uniqueSongs else filtered
    }

    override fun onCleared() {
        super.onCleared()
        proactiveLoadJob?.cancel()
        completionJob?.cancel()
    }
}
