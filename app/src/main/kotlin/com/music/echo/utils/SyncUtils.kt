

package iad1tya.echo.music.utils

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.utils.FULL_READ_MAX_PAGES
import com.music.innertube.utils.completed
import com.music.innertube.utils.completedStreaming
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.LastFullSyncKey
import iad1tya.echo.music.constants.SuppressedPlaylistIdsKey
import iad1tya.echo.music.constants.YtmAutoSyncFreqDaysKey
import iad1tya.echo.music.constants.YtmLastSyncKey
import iad1tya.echo.music.constants.YtmUploadSyncKey
import iad1tya.echo.music.constants.SYNC_COOLDOWN
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.db.entities.SongEntity
import iad1tya.echo.music.extensions.collectLatest
import iad1tya.echo.music.extensions.isInternetConnected
import iad1tya.echo.music.extensions.isSyncEnabled
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton

sealed class SyncOperation {
    /**
     * [includeUpload] gates the Aura -> YouTube upload pass. It is FALSE for the passive
     * [SyncUtils.tryAutoSync] path, which runs whenever Home/Library is opened (cooldown aside) — the
     * owner's standing battery/thermal gate means a whole-library upload must never ride along with an
     * app start. It is TRUE only for deliberate actions: the manual "Sincronizar todo", the
     * user-configured scheduled sync, and the explicit upload button.
     */
    data class FullSync(val includeUpload: Boolean = true) : SyncOperation()
    data object LikedSongs : SyncOperation()
    data object LibrarySongs : SyncOperation()
    data object UploadedSongs : SyncOperation()
    data object LikedAlbums : SyncOperation()
    data object UploadedAlbums : SyncOperation()
    data object ArtistsSubscriptions : SyncOperation()
    data object SavedPlaylists : SyncOperation()
    data object AutoSyncPlaylists : SyncOperation()
    data class SinglePlaylist(val browseId: String, val playlistId: String) : SyncOperation()
    data class LikeSong(val song: SongEntity) : SyncOperation()
    data object CleanupDuplicates : SyncOperation()
    data object ClearAllSynced : SyncOperation()
    data object MirrorLikedSongs : SyncOperation()

    /** Row 2102: what changed in the account's likes and subscriptions, see [SyncUtils.refreshAccountState]. */
    data object AccountRefresh : SyncOperation()
}

sealed class SyncStatus {
    data object Idle : SyncStatus()
    data object Syncing : SyncStatus()
    data class Error(val message: String) : SyncStatus()
    data object Completed : SyncStatus()
}

data class SyncState(
    val overallStatus: SyncStatus = SyncStatus.Idle,
    val likedSongs: SyncStatus = SyncStatus.Idle,
    val librarySongs: SyncStatus = SyncStatus.Idle,
    val uploadedSongs: SyncStatus = SyncStatus.Idle,
    val likedAlbums: SyncStatus = SyncStatus.Idle,
    val uploadedAlbums: SyncStatus = SyncStatus.Idle,
    val artists: SyncStatus = SyncStatus.Idle,
    val playlists: SyncStatus = SyncStatus.Idle,
    val currentOperation: String = ""
)

/**
 * HALLAZGO-056: decides whether a sync pull op may start. The BETA-012 log showed FOUR parallel
 * `FEmusic_library_privately_owned_tracks` browses landing within 31 ms — YouTube answered 429
 * (rateLimitExceeded) and the whole library rendered as an error. The root cause was
 * [SyncUtils.performFullSyncSuspend] bypassing the serial sync channel and running CONCURRENTLY
 * with a queued FullSync plus individual queued ops, so the same pull pass hit YouTube several
 * times at once. Rules:
 *  - two full syncs never overlap (the second coalesces into the running one);
 *  - an individual pull op never starts while a full sync is running (the full sync already
 *    covers every individual pass);
 *  - an individual op never overlaps another run of the SAME op;
 *  - otherwise the op starts.
 * Write/targeted ops (likes, single playlist, mirror, clear) are never gated by this.
 */
fun shouldStartSyncOp(isFullSync: Boolean, fullSyncRunning: Boolean, sameOpRunning: Boolean): Boolean {
    if (sameOpRunning) return false
    if (!isFullSync && fullSyncRunning) return false
    return true
}

/**
 * HALLAZGO-056 (full-sync composite): a down-only request (auto-sync) coalesces into ANY running
 * full sync, but an upload-carrying request (manual "Sincronizar todo", pull-to-refresh) only
 * coalesces when an upload pass is already in flight — a down-only run does not cover the upload,
 * and silently dropping it would change what the deliberate action does. When an upload run starts
 * next to a down-only run, the per-step single-flight guards keep every YouTube request unique.
 */
fun shouldStartFullSync(requestIncludeUpload: Boolean, fullSyncRunning: Boolean, uploadInFlight: Boolean): Boolean {
    if (!fullSyncRunning) return true
    if (!requestIncludeUpload) return false
    return !uploadInFlight
}

/**
 * HALLAZGO-028: true while ANY sync pass is in flight. `overallStatus` only transitions for the
 * FullSync composite and ClearAllSynced — individual ops (the four login pulls, single playlist,
 * likes...) only move their own per-op field — so "is anything syncing" must be derived from the
 * per-op statuses, not from `overallStatus` alone. Drives the Home "Sincronizando tu biblioteca…"
 * indicator: after login the UI used to look dead for minutes while the pulls ran with zero
 * feedback (owner read that as the app being broken/slow).
 */
fun anySyncActive(state: SyncState): Boolean =
    state.overallStatus == SyncStatus.Syncing ||
        state.likedSongs == SyncStatus.Syncing ||
        state.librarySongs == SyncStatus.Syncing ||
        state.uploadedSongs == SyncStatus.Syncing ||
        state.likedAlbums == SyncStatus.Syncing ||
        state.uploadedAlbums == SyncStatus.Syncing ||
        state.artists == SyncStatus.Syncing ||
        state.playlists == SyncStatus.Syncing

/**
 * ¿Esta sección de la biblioteca está TODAVÍA por llegar?
 *
 * 🔴 ORDEN DEL DUEÑO (2026-09-16): *"cuando uno inicia sesión con SimpMusic la biblioteca ya está
 * allí de un solo, sin estar esperando que cargue"*. La mitad de eso es que llegue antes
 * ([SyncUtils.syncLibraryAfterLogin] reordenado); la otra mitad es **no mentir mientras llega**.
 *
 * Hasta ahora las pantallas de biblioteca no miraban [SyncState] para nada — solo Home lo hacía —
 * así que en cuanto Room devolvía una lista vacía pintaban *"no tienes artistas"*. Eso no es un
 * estado de carga: es una afirmación, y es FALSA durante todo el rato que dura la sincronización.
 * Da igual lo rápido que llegue el dato: si mientras tanto la app asegura que no hay nada, el
 * usuario se lo cree y cierra.
 *
 * ## El caso que hace falta acertar, y que un `== Syncing` a secas falla
 * [SyncUtils.syncChannel] es **serial**. Mientras corre la pasada de "me gusta", la de listas está
 * encolada y su estado es `Idle`, no `Syncing` — no ha arrancado. O sea que preguntar solo por el
 * estado PROPIO de la sección deja la pestaña de listas diciendo "vacío" durante justo el rato en
 * que más falso es. Por eso `Idle` + *algo está sincronizando* también cuenta como pendiente: es
 * la forma de ver la cola, no solo lo que corre ahora mismo.
 *
 * `Completed` y `Error` devuelven false a propósito: ahí el vacío ya es verdad (o ya es un fallo
 * del que el usuario debe enterarse), y seguir mostrando "sincronizando" sería una rueda eterna.
 *
 * @param section el campo de [state] de esta sección (`state.artists`, `state.playlists`…).
 */
fun isSectionPending(section: SyncStatus, state: SyncState): Boolean =
    section == SyncStatus.Syncing || (section == SyncStatus.Idle && anySyncActive(state))

@Singleton
class SyncUtils @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: MusicDatabase,
    private val libraryUploadSync: LibraryUploadSync,
    private val downloadUtil: dagger.Lazy<iad1tya.echo.music.playback.DownloadUtil>,
) {
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            Timber.e(throwable, "Sync coroutine exception")
        }
    }

    private val syncJob = SupervisorJob()
    private val syncScope = CoroutineScope(Dispatchers.IO + syncJob + exceptionHandler)

    private val syncChannel = Channel<SyncOperation>(Channel.BUFFERED)
    private var processingJob: Job? = null

    /**
     * HALLAZGO-056: keys of the pull passes running RIGHT NOW, across every entry point (the serial
     * channel, the `*Suspend()` direct calls, [performFullSyncSuspend]). The channel alone cannot
     * dedupe — the direct suspend paths bypass it — so this set is what keeps one pull pass from
     * hitting YouTube twice at once (the 429 storm that broke the library on BETA-012).
     */
    private val inFlightOps = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    private val _syncState = MutableStateFlow(SyncState())
    val syncState: StateFlow<SyncState> = _syncState.asStateFlow()


    companion object {
        private const val MAX_RETRIES = 3
        private const val INITIAL_RETRY_DELAY_MS = 1000L

        /** app_prefs string-set: liked ids the account listed at the last successful liked-songs sync. */
        private const val LIKED_CONFIRMED_KEY = "liked_confirmed_on_account_ids"

        /** Row 2010: likes given back by an undo; the account was told to drop them, so they are not confirmed there any more. */
        fun forgetLikedOnAccount(context: Context, songIds: Set<String>) {
            val prefs = likedPrefs(context)
            val confirmed = prefs.getStringSet(LIKED_CONFIRMED_KEY, null) ?: return
            prefs.edit().putStringSet(LIKED_CONFIRMED_KEY, confirmed - songIds).apply()
        }

        /** Row 2102: what one account's lists held says nothing about the next one's (`App.forgetAccount`). */
        fun forgetAccountLists(context: Context) {
            likedPrefs(context).edit().remove(LIKED_CONFIRMED_KEY).apply()
            livePrefs(context).edit().clear().apply()
        }

        /** The guest signs in with another account: each profile keeps its own reference (the owner's file keeps its name). */
        private fun likedPrefs(context: Context) = context.getSharedPreferences(GuestProfile.prefsName("app_prefs"), Context.MODE_PRIVATE)

        private fun livePrefs(context: Context) = context.getSharedPreferences(GuestProfile.prefsName(LIVE_PREFS), Context.MODE_PRIVATE)

        /**
         * Row 2103: what the account's list [name] held at its last whole reads. Something of it that is missing there now was
         * removed on YouTube, so no upload may send it back ([LibraryUploadSync]).
         */
        fun heldOnAccount(context: Context, name: String): Set<String> = livePrefs(context).getStringSet(name + "_seen", null).orEmpty()

        fun likesHeldOnAccount(context: Context): Set<String> = likedPrefs(context).getStringSet(LIKED_CONFIRMED_KEY, null).orEmpty()

        /** Row 2102: when each list was last read whole, and the likes count YouTube showed over the ones it listed. */
        private const val LIVE_PREFS = "account_live_sync"
        private const val LIVE_SUBSCRIPTIONS_AT = "subscriptions_at"
        private const val LIVE_LIKES_AT = "likes_at"
        private const val LIVE_LIKES_EXTRA = "likes_extra"

        /** Missing from the last whole read, and new likes a paired device disagrees with: both wait for the next read. */
        private const val LIVE_LIKES_MISSING = "likes_missing"
        private const val LIVE_LIKES_DOUBT = "likes_doubt"
        const val LIVE_ALBUMS = "albums"
        private const val LOST_SONGS = "songs:"
        private const val LIVE_PLAYLISTS = "playlists"
        private const val LIVE_LIBRARY = "library"
        private const val LIVE_ARTISTS_MISSING = "artists_missing"

        /** Artists asked one by one per read before a follow is dropped (or a confirmed unfollow is taken back). */
        private const val MAX_CHANNEL_CHECKS = 30
        private const val CHANNEL_CHECK_SPACING_MS = 250L

        /** A subscription still listed this long after a confirmed unsubscribe is asked about. */
        private const val RESUBSCRIBED_AFTER_MINUTES = 60L

        /** Max local likes re-pushed to the account per sync, so a persistent failure cannot flood the network. */
        private const val LIKE_REPUSH_PER_SYNC = 25

        // HALLAZGO-056: single-flight keys for the coalescing guard below. One key per pull pass.
        // The full-sync composite has TWO keys: a down-only run and an upload-carrying run, because
        // a down-only run does not cover a deliberate upload request (see shouldStartFullSync).
        private const val OP_FULL_SYNC_DOWN = "FullSyncDown"
        private const val OP_FULL_SYNC_UPLOAD = "FullSyncUpload"
        /** Upper bound of local-only library songs pushed to the account in one sync pass. */
        private const val MAX_LIBRARY_PUSH_PER_RUN = 50
        private const val OP_LIKED_SONGS = "LikedSongs"
        private const val OP_LIBRARY_SONGS = "LibrarySongs"
        private const val OP_UPLOADED_SONGS = "UploadedSongs"
        private const val OP_LIKED_ALBUMS = "LikedAlbums"
        private const val OP_UPLOADED_ALBUMS = "UploadedAlbums"
        private const val OP_ARTISTS = "ArtistsSubscriptions"
        private const val OP_SAVED_PLAYLISTS = "SavedPlaylists"
        private const val OP_AUTO_SYNC_PLAYLISTS = "AutoSyncPlaylists"
        // How many rows we write per DB transaction during a sync. Whole blocks are written inside a
        // single withTransaction {} so Room's invalidation tracker emits ONCE per block (not once per
        // row) — this is what kills the Library "flicker" during a sync while still updating in near
        // real time (the list grows a block at a time). It also lets us drop the old per-row throttle
        // (the former DB_OPERATION_DELAY_MS) that made syncing 4000+ likes crawl.
        private const val SYNC_BATCH_SIZE = 300
        // SQLite caps the number of bound host parameters (historically 999). Chunk `id IN (...)`
        // lookups so a 4000+ liked-songs library never blows past that limit.
        private const val SQL_IN_CHUNK = 900
        // Max artist cover photos to fetch per sync run (bounded so it never hammers the network/API).
        private const val MAX_ARTIST_IMAGE_FETCH = 250
        // Both artist-sync network loops below (channelId backfill + missing-cover fetch) used to run
        // fully SERIAL — one artist, wait for the response, next artist — which is what made "your
        // artists" sit blank for a long stretch on an account following many artists (reported by the
        // owner: "cuesta que los artistas carguen su portada"). Bounded concurrency instead of either
        // extreme: unbounded parallel requests risk looking like automated traffic to YouTube's bot
        // detection (the exact failure mode this app spent all day fighting elsewhere), so this stays a
        // small, fixed-size batch rather than firing everything at once.
        private const val ARTIST_NETWORK_LOOKUP_CONCURRENCY = 5
        private val LastLikedSyncTimeKey = longPreferencesKey("last_liked_sync_time")
    }

    init {
        startProcessingQueue()
    }

    private fun startProcessingQueue() {
        processingJob = syncScope.launch {
            for (operation in syncChannel) {
                try {
                    processOperation(operation)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing sync operation: %s", operation.javaClass.simpleName)
                }
            }
        }
    }

    /**
     * HALLAZGO-056: runs a pull pass single-flight. If an overlapping run already covers it (same
     * pass in flight, or a full sync in flight for an individual pass) the call coalesces into a
     * no-op instead of firing duplicate YouTube requests — the duplicate browses were what earned
     * the 429 rateLimitExceeded storm on BETA-012. The [inFlightOps] add/remove bracket is what
     * makes the guard visible to EVERY entry point (channel processor, `*Suspend()`, full sync).
     */
    private suspend fun singleFlightOp(key: String, isFullSync: Boolean = false, block: suspend () -> Unit) {
        val fullSyncRunning = inFlightOps.contains(OP_FULL_SYNC_DOWN) || inFlightOps.contains(OP_FULL_SYNC_UPLOAD)
        if (!shouldStartSyncOp(isFullSync, fullSyncRunning, inFlightOps.contains(key))) {
            Timber.d("Sync op '$key' coalesced — an overlapping run already covers it (HALLAZGO-056)")
            return
        }
        if (!inFlightOps.add(key)) return // lost the add-race against a concurrent start of the same op
        try {
            block()
        } finally {
            inFlightOps.remove(key)
        }
    }

    /**
     * HALLAZGO-056: single-flight for the full-sync COMPOSITE. Down-only requests coalesce into any
     * running full sync; upload-carrying requests only coalesce into another upload run (a down-only
     * run does not cover the upload pass). Two overlapping composites can therefore only be one
     * down-only + one upload run, and their inner steps are individually single-flighted inside
     * [executeFullSync], so every YouTube request stays unique.
     */
    private suspend fun runFullSyncCoalesced(includeUpload: Boolean) {
        val uploadInFlight = inFlightOps.contains(OP_FULL_SYNC_UPLOAD)
        val fullSyncRunning = inFlightOps.contains(OP_FULL_SYNC_DOWN) || uploadInFlight
        if (!shouldStartFullSync(includeUpload, fullSyncRunning, uploadInFlight)) {
            Timber.d("Full sync coalesced — an overlapping run already covers it (HALLAZGO-056)")
            return
        }
        val key = if (includeUpload) OP_FULL_SYNC_UPLOAD else OP_FULL_SYNC_DOWN
        if (!inFlightOps.add(key)) return // lost the add-race against a concurrent start of the same kind
        try {
            executeFullSync(includeUpload)
        } finally {
            inFlightOps.remove(key)
        }
    }

    /**
     * Row 536 (owner 2026-10-30: *«que cuando esté conectado entre dispositivos la sincronización a la nube de YouTube no
     * intervenga»*): while the library is kept equal between the user's devices through the Worker, YouTube's PULL passes for likes
     * and playlists are skipped — two sources of truth is what duplicated and overwrote things. The pushes of the user's own actions
     * to their YouTube account are NOT affected.
     */
    private fun libraryOwnedByDevices(pass: String): Boolean {
        if (!iad1tya.echo.music.devicesync.DeviceSyncHub.libraryOwnedByDevices) return false
        Timber.i("LIB_SYNC YouTube pull skipped (library synced between devices): %s", pass)
        return true
    }

    /** Row 2113: what the user removed on any paired device; no pull brings it back. */
    private suspend fun removedOnDevices() = iad1tya.echo.music.devicesync.LibrarySyncAndroid.removedOnDevices(context)

    /** Row 2113: what the account in use had and lost, kept apart for the guest; null = signed out. */
    private fun accountLost() = AccountPush.accountTag()?.let {
        iad1tya.echo.music.devicesync.AccountLost(java.io.File(GuestProfile.dir(context.filesDir), "account_lost"), it)
    }

    private suspend fun noteLostAlbums(has: Set<String>): Set<String> {
        val here = database.syncSavedAlbumRows().map { it.id }
        val removed = removedOnDevices().albums
        return accountLost()?.note(LIVE_ALBUMS, here, removed, has).orEmpty()
    }

    private suspend fun noteLostPlaylists(has: Set<String>): Set<String> {
        val here = database.syncPlaylistRows().mapNotNull { it.browseId }
        val removed = removedOnDevices().lists
        val store = accountLost() ?: return emptySet()
        if (has.isNotEmpty()) store.prune((has + here).mapTo(HashSet()) { LOST_SONGS + it } + LIVE_ALBUMS + LIVE_PLAYLISTS)
        return store.note(LIVE_PLAYLISTS, here, removed, has)
    }

    /**
     * Row 834: the library-upload switch ([YtmUploadSyncKey]) is the user's permission for Aura to write their library to the account.
     * Fails closed like `LibraryUploadSync.isUploadEnabled`: an absent key or a failed read is "no".
     */
    private suspend fun isUploadSwitchOn(): Boolean = runCatching {
        context.dataStore.data.first()[YtmUploadSyncKey] ?: false
    }.getOrDefault(false)

    private suspend fun processOperation(operation: SyncOperation) {
        when (operation) {
            // PULL ops run single-flight (HALLAZGO-056): the channel is serial with ITSELF, but the
            // direct suspend entry points bypass it, so the same pass could otherwise run twice at once.
            is SyncOperation.FullSync -> runFullSyncCoalesced(operation.includeUpload)
            is SyncOperation.LikedSongs -> singleFlightOp(OP_LIKED_SONGS) { executeSyncLikedSongs() }
            is SyncOperation.LibrarySongs -> singleFlightOp(OP_LIBRARY_SONGS) { executeSyncLibrarySongs() }
            is SyncOperation.UploadedSongs -> singleFlightOp(OP_UPLOADED_SONGS) { executeSyncUploadedSongs() }
            is SyncOperation.LikedAlbums -> singleFlightOp(OP_LIKED_ALBUMS) { executeSyncLikedAlbums() }
            is SyncOperation.UploadedAlbums -> singleFlightOp(OP_UPLOADED_ALBUMS) { executeSyncUploadedAlbums() }
            is SyncOperation.ArtistsSubscriptions -> singleFlightOp(OP_ARTISTS) { executeSyncArtistsSubscriptions() }
            is SyncOperation.SavedPlaylists -> singleFlightOp(OP_SAVED_PLAYLISTS) { executeSyncSavedPlaylists() }
            is SyncOperation.AutoSyncPlaylists -> singleFlightOp(OP_AUTO_SYNC_PLAYLISTS) { executeSyncAutoSyncPlaylists() }
            // WRITE / targeted ops are NEVER coalesced: they carry deliberate user actions (a like,
            // one playlist, a mirror, a wipe) that must run exactly as requested.
            is SyncOperation.SinglePlaylist ->
                if (!libraryOwnedByDevices("playlist")) executeSyncPlaylist(operation.browseId, operation.playlistId)
                else dropSongsRemovedOnAccount(operation.browseId, operation.playlistId)
            is SyncOperation.AccountRefresh -> executeAccountRefresh()
            is SyncOperation.LikeSong -> executeLikeSong(operation.song)
            is SyncOperation.CleanupDuplicates -> executeCleanupDuplicatePlaylists()
            is SyncOperation.ClearAllSynced -> executeClearAllSyncedContent()
            is SyncOperation.MirrorLikedSongs -> executeMirrorLikedSongs()
        }
    }

    private suspend fun isLoggedIn(): Boolean {
        return try {
            val cookie = context.dataStore.data
                .map { it[InnerTubeCookieKey] }
                .first()
            cookie?.let { "SAPISID" in parseCookieString(it) } ?: false
        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
            Timber.e(e, "Error checking login status")
            false
        }
    }

    private suspend fun <T> withRetry(
        maxRetries: Int = MAX_RETRIES,
        initialDelay: Long = INITIAL_RETRY_DELAY_MS,
        block: suspend () -> T
    ): Result<T> {
        var currentDelay = initialDelay
        repeat(maxRetries) { attempt ->
            try {
                return Result.success(block())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                Timber.w(e, "Attempt ${attempt + 1}/$maxRetries failed")
                if (attempt == maxRetries - 1) {
                    return Result.failure(e)
                }
                delay(currentDelay)
                currentDelay *= 2
            }
        }
        return Result.failure(Exception("Max retries exceeded"))
    }

    private fun updateState(update: SyncState.() -> SyncState) {
        _syncState.value = _syncState.value.update()
    }

    // ---- Batched DB helpers (speed + real-time-without-flicker) ------------------------------------
    // The sync loops used to read each row back with `database.song(id).firstOrNull()` (N+1), then write
    // each row in its OWN `database.transaction {}` with a per-row `delay(50ms)`. That made Room re-emit
    // the FULL list per row (flicker) and dragged a 4000+ liked library out for minutes. Instead we now
    // load the existing rows once, decide in memory, and write in blocks — one transaction per block.

    /**
     * Load the existing [SongEntity] rows for [ids] in ONE (chunked) query instead of N+1
     * `database.song(id).firstOrNull()` reads. Chunked to stay under SQLite's bound-parameter cap.
     */
    private suspend fun loadExistingSongs(ids: List<String>): HashMap<String, SongEntity> {
        val map = HashMap<String, SongEntity>(ids.size.coerceAtLeast(0))
        if (ids.isEmpty()) return map
        ids.distinct().chunked(SQL_IN_CHUNK).forEach { chunk ->
            database.getSongsByIds(chunk).forEach { map[it.id] = it.song }
        }
        return map
    }

    /** Same as [loadExistingSongs] but for followed/synced artists. */
    private suspend fun loadExistingArtists(ids: List<String>): HashMap<String, ArtistEntity> {
        val map = HashMap<String, ArtistEntity>(ids.size.coerceAtLeast(0))
        if (ids.isEmpty()) return map
        ids.distinct().chunked(SQL_IN_CHUNK).forEach { chunk ->
            database.getArtistEntitiesByIds(chunk).forEach { map[it.id] = it }
        }
        return map
    }

    /**
     * Insert brand-new synced songs (+ their artists/maps) in blocks of [SYNC_BATCH_SIZE], each block in
     * its own transaction so Room emits once per block. [entities] and [mediaList] are index-aligned.
     */
    private suspend fun batchInsertSongs(entities: List<SongEntity>, mediaList: List<MediaMetadata>) {
        if (entities.isEmpty()) return
        entities.indices.chunked(SYNC_BATCH_SIZE).forEach { block ->
            val songBlock = block.map { entities[it] }
            val metaBlock = block.map { mediaList[it] }
            database.withTransaction {
                insertSongsWithArtists(songBlock, metaBlock)
            }
        }
    }

    /** Update existing songs in blocks of [SYNC_BATCH_SIZE], one transaction per block. */
    private suspend fun batchUpdateSongs(entities: List<SongEntity>) {
        if (entities.isEmpty()) return
        entities.chunked(SYNC_BATCH_SIZE).forEach { block ->
            database.withTransaction {
                updateSongs(block)
            }
        }
    }

    // ---- Per-page streaming inserts (HALLAZGO-028) --------------------------------------------------
    // After Google sign-in the four library pulls fetched up to 50 continuation pages BEFORE the
    // first row reached Room, so Home looked dead for minutes (owner read it as a broken restart).
    // These helpers run once per page, as pages arrive from completedStreaming: same differential
    // logic and same batched transactions as the old end-of-fetch pass, just sliced per page. A
    // page re-run after a fetch retry is harmless — the diff sees already-inserted rows as
    // existing and skips them. Passes that need the FULL remote list (reconciles, ytm stamping)
    // still run once after the last page, in each executor below.

    /**
     * One liked-songs page → Room. [startIndex] is the position of the page's first song in the
     * FULL remote list: new likes are stamped `likedDate = now - position` so the remote order
     * (newest first) survives across pages, exactly like the old single-pass stamp. KNOWN songs
     * keep their ORIGINAL likedDate (never rewritten on sync → preserves local order, no
     * accidental re-uploads).
     */
    private suspend fun insertLikedSongsPage(songs: List<SongItem>, now: LocalDateTime, startIndex: Int) {
        if (songs.isEmpty()) return
        val existing = loadExistingSongs(songs.map { it.id })
        val insertEntities = ArrayList<SongEntity>()
        val insertMeta = ArrayList<MediaMetadata>()
        val updateEntities = ArrayList<SongEntity>()
        songs.forEachIndexed { offset, song ->
            try {
                // The user unliked / disliked this song in Aura and that action has not landed on the account
                // yet (or landed seconds ago and the list is still catching up): the account's list is the
                // STALE side here. Re-liking it locally is what made an unlike "come back" (AccountPush).
                if (AccountPush.suppressesRemoteSongLike(song.id)) return@forEachIndexed
                val dbSong = existing[song.id]
                val isVideoSong = song.isVideoSong
                if (dbSong == null) {
                    val meta = song.toMediaMetadata()
                    insertMeta.add(meta)
                    insertEntities.add(
                        meta.toSongEntity().copy(
                            liked = true,
                            likedDate = now.minusSeconds((startIndex + offset).toLong()),
                            isVideo = isVideoSong,
                        )
                    )
                } else if (!dbSong.liked || dbSong.isVideo != isVideoSong) {
                    // Keep the original likedDate — never overwrite it with the sync timestamp.
                    // Row 622 (owner 2026-11-01: «lo que pongo en favoritos tiene que quedar arriba»): a song that was already in the
                    // library and is liked from the account used to get `liked = true` and NO date, and a null date sorts below
                    // everything. It now gets the same position-based stamp as a new row, unless it already had a date.
                    updateEntities.add(
                        dbSong.copy(
                            liked = true,
                            likedDate = dbSong.likedDate ?: now.minusSeconds((startIndex + offset).toLong()),
                            isVideo = isVideoSong,
                        ),
                    )
                }
            } catch (e: Exception) {
                // Never swallow coroutine cancellation: doing so let the sync loop keep
                // running after its job was cancelled, blasting through every song and
                // flooding logs / pegging the CPU (made playback fail right after a restore).
                if (e is CancellationException) throw e
                Timber.e(e, "Failed to process song")
            }
        }
        batchInsertSongs(insertEntities, insertMeta)
        batchUpdateSongs(updateEntities)
        Timber.d("Liked songs sync: page inserted ${insertEntities.size} new, updated ${updateEntities.size} (of ${songs.size})")
    }

    /**
     * One library-songs page → Room. toggleLibrary() keeps its existing behaviour: new songs get
     * inLibrary set (and are pushed to the account), known songs are only touched when they aren't
     * in the library yet. Pages are inserted in arrival order — the old pass reversed the FULL
     * accumulated list first, which only affected the order of the inLibrary timestamps inside one
     * batch, never which rows end up in the library.
     */
    private suspend fun insertLibrarySongsPage(items: List<YTItem>) {
        val pageSongs = items.filterIsInstance<SongItem>()
        if (pageSongs.isEmpty()) return
        val existing = loadExistingSongs(pageSongs.map { it.id })
        val insertEntities = ArrayList<SongEntity>()
        val insertMeta = ArrayList<MediaMetadata>()
        val updateEntities = ArrayList<SongEntity>()
        pageSongs.forEach { song ->
            try {
                // A removal from the library that has not landed on the account yet must not be undone by
                // the account's stale list (AccountPush).
                if (AccountPush.suppressesRemoteLibraryAdd(song.id)) return@forEach
                val dbSong = existing[song.id]
                // syncToYouTube = false: this row IS the account's own library entry, pushing an "add" back
                // for it only cost two requests per song (next + feedback) and could re-add a song the user
                // had just removed.
                if (dbSong == null) {
                    val meta = song.toMediaMetadata()
                    insertMeta.add(meta)
                    insertEntities.add(meta.toSongEntity().toggleLibrary(syncToYouTube = false))
                } else if (dbSong.inLibrary == null) {
                    updateEntities.add(dbSong.toggleLibrary(syncToYouTube = false))
                }
            } catch (e: Exception) {
                // Never swallow coroutine cancellation: doing so let the sync loop keep
                // running after its job was cancelled, blasting through every song and
                // flooding logs / pegging the CPU (made playback fail right after a restore).
                if (e is CancellationException) throw e
                Timber.e(e, "Failed to process song")
            }
        }
        batchInsertSongs(insertEntities, insertMeta)
        batchUpdateSongs(updateEntities)
        Timber.d("Library songs sync: page inserted ${insertEntities.size} new, updated ${updateEntities.size} (of ${pageSongs.size})")
    }

    /**
     * One artist-subscriptions page → Room. channelId lookups for the page run concurrently
     * (bounded), exactly like the old whole-list pass but scoped to the page, so the page's insert
     * is only gated on its own lookups.
     */
    private suspend fun insertArtistsPage(items: List<YTItem>, now: LocalDateTime) {
        val pageArtists = items.filterIsInstance<ArtistItem>()
        if (pageArtists.isEmpty()) return
        val existingArtists = loadExistingArtists(pageArtists.map { it.id })

        // Resolve missing channelIds CONCURRENTLY (bounded), not one getChannelId() network
        // round-trip per artist serially inside the loop below — that N+1 pattern gated the
        // WHOLE batched insert/update at the end of this function on every single lookup
        // finishing. thumbnailUrl comes from the SAME already-fetched library page below, not
        // from this lookup, so covers were sitting ready in memory but stuck waiting behind
        // it — reported by the owner as "cuesta que los artistas carguen su portada".
        val resolvedChannelIds: Map<String, String> = coroutineScope {
            val lookupSemaphore = Semaphore(ARTIST_NETWORK_LOOKUP_CONCURRENCY)
            pageArtists
                // Row 2102: not again for a row that already has it (it was one request per artist on EVERY sync).
                .filter { it.channelId == null && existingArtists[it.id]?.channelId.isNullOrBlank() && it.id.startsWith("UC") }
                .map { artist ->
                    async {
                        lookupSemaphore.withPermit {
                            val channelId = try {
                                YouTube.getChannelId(artist.id).takeIf { it.isNotEmpty() }
                            } catch (e: Exception) {
                                // Never swallow coroutine cancellation: doing so let the sync
                                // loop keep running after its job was cancelled, blasting
                                // through every song and flooding logs / pegging the CPU
                                // (made playback fail right after a restore).
                                if (e is CancellationException) throw e
                                null
                            }
                            artist.id to channelId
                        }
                    }
                }
                .awaitAll()
                .mapNotNull { (id, channelId) -> channelId?.let { id to it } }
                .toMap()
        }

        val artistsToInsert = ArrayList<ArtistEntity>()
        val artistsToUpdate = ArrayList<ArtistEntity>()
        pageArtists.forEach { artist ->
            try {
                val dbArtist = existingArtists[artist.id]
                val channelId = artist.channelId ?: resolvedChannelIds[artist.id]

                if (dbArtist == null) {
                    artistsToInsert.add(
                        ArtistEntity(
                            id = artist.id,
                            name = artist.title,
                            thumbnailUrl = artist.thumbnail,
                            channelId = channelId,
                            // This id came from the account's REAL subscription list, so the
                            // row is a deliberate follow by definition — stamp the follow
                            // column directly instead of relying on the backfill below
                            // (which is best-effort; registry #154).
                            bookmarkedAt = now,
                            followedByUserAt = now,
                        )
                    )
                } else {
                    // The user UNFOLLOWED this artist in Aura and the unsubscribe has not
                    // reached YouTube yet. Re-bookmarking it here would undo their unfollow
                    // on every sync — the same trap the saved-playlists sync already guards
                    // against with its tombstone check. Refresh the metadata, but leave the
                    // follow alone; LibraryUploadSync will finish the unsubscribe.
                    //
                    // Keyed off the POSITIVE intent marker, not off "bookmarkedAt is gone".
                    // A missing bookmark is also what a logout, a reset, a restore from an
                    // old backup or an artist row created incidentally by a song looks
                    // like, and none of those is a request to unsubscribe.
                    val pendingUnfollow = dbArtist.unfollowedByUserAt != null
                    val needsChannelIdUpdate = dbArtist.channelId == null && channelId != null
                    if (dbArtist.bookmarkedAt == null || needsChannelIdUpdate ||
                        dbArtist.name != artist.title || dbArtist.thumbnailUrl != artist.thumbnail) {
                        artistsToUpdate.add(
                            dbArtist.copy(
                                name = artist.title,
                                thumbnailUrl = artist.thumbnail,
                                channelId = channelId ?: dbArtist.channelId,
                                bookmarkedAt = if (pendingUnfollow) null
                                else dbArtist.bookmarkedAt ?: now,
                                lastUpdateTime = now
                            )
                        )
                    }
                }
            } catch (e: Exception) {
                // Never swallow coroutine cancellation: doing so let the sync loop keep
                // running after its job was cancelled, blasting through every song and
                // flooding logs / pegging the CPU (made playback fail right after a restore).
                if (e is CancellationException) throw e
                Timber.e(e, "Failed to process artist")
            }
        }
        artistsToInsert.chunked(SYNC_BATCH_SIZE).forEach { block ->
            database.withTransaction {
                // Row 716: a new spelling of a channel the user unfollowed under another spelling is not inserted as a
                // follow (it would resurrect «Suscrito» over an unfollow that has not reached the account yet). Read
                // inside the transaction, so a tap made during this page's lookups is seen.
                val spellings = artistEntitiesByIdsInTransaction(
                    block.flatMap { ArtistSyncPolicy.aliasIds(it.id) }.distinct(),
                ).associateBy { it.id }
                // Row 2102: nor one the user unfollowed under the artist's other id.
                val unfollowed = ArtistSyncPolicy.unfollowedSubscriptions(
                    block.flatMap { ArtistSyncPolicy.aliasIds(ArtistSyncPolicy.subscriptionKey(it)) }.distinct()
                        .chunked(SQL_IN_CHUNK).flatMap { artistRowsByChannelId(it) + artistEntitiesByIdsInTransaction(it) }
                        .distinctBy { it.id },
                    now,
                )
                insertArtists(
                    block.map { row ->
                        if (ArtistSyncPolicy.aliasHasPendingUnfollow(row.id, spellings) ||
                            ArtistSyncPolicy.subscriptionKey(row) in unfollowed
                        ) {
                            row.copy(bookmarkedAt = null, followedByUserAt = null)
                        } else {
                            row
                        }
                    },
                )
            }
        }
        artistsToUpdate.chunked(SYNC_BATCH_SIZE).forEach { block ->
            // Row 716: metadata only, against the current row — never the copy read before the lookups above.
            database.withTransaction {
                block.forEach { refreshSyncedArtistMetadata(it.id, it.name, it.thumbnailUrl, it.channelId, now) }
            }
        }
        Timber.d("Artist subscriptions sync: page inserted ${artistsToInsert.size} new, updated ${artistsToUpdate.size} (of ${pageArtists.size})")
    }

    /**
     * One saved-playlists page → Room (+ each playlist's own content sync). Playlists are handled
     * in arrival order — the old pass reversed the FULL list first, which only affected the order
     * of the bookmarkedAt timestamps inside one batch, never which playlists end up bookmarked.
     */
    private suspend fun syncSavedPlaylistsPage(items: List<YTItem>, suppressedIds: Set<String>) {
        val pagePlaylists = items.filterIsInstance<PlaylistItem>()
            .filterNot { it.id == "LM" || it.id == "SE" }
        if (pagePlaylists.isEmpty()) return

        val removed = removedOnDevices()
        val again = accountLost()?.savedAgain(LIVE_PLAYLISTS, removed.lists).orEmpty()
        for (playlist in pagePlaylists) {
            try {
                // Row 2103: deleted or un-saved in Aura moments ago; the account's list has not caught up yet.
                if (AccountPush.suppressesRemotePlaylistSave(playlist.id)) continue
                // Row 2113: deleted on another device; this account was never told (row 835). Saved again on YouTube: it comes back.
                if (removed.list(playlist.id) && playlist.id !in again) continue
                if (suppressedIds.contains(playlist.id)) {
                    Timber.d("syncSavedPlaylists: skipping ${playlist.title} (${playlist.id}) — suppressed by user")
                    continue
                }

                // Look at EVERY local row for this browseId, not just the bookmarked ones.
                // localPlaylists comes from a Library query (WHERE bookmarkedAt IS NOT NULL),
                // so a playlist the user REMOVED from the app read as "not present here" and
                // was re-inserted as a SECOND row — it reappeared in Library and the removal
                // undid itself on every sync (owner report).
                val existingRows = database.playlistsByBrowseIdBlocking(playlist.id)
                val bookmarkedRow = existingRows.firstOrNull { it.playlist.bookmarkedAt != null }

                // The user removed it on purpose (rows exist, none bookmarked): respect that.
                // Saving it again from the online playlist screen re-bookmarks the same row.
                if (existingRows.isNotEmpty() && bookmarkedRow == null) {
                    Timber.d("syncSavedPlaylists: skipping ${playlist.title} (${playlist.id}) — removed by the user")
                    continue
                }

                var playlistEntity = bookmarkedRow?.playlist

                if (playlistEntity == null) {
                    playlistEntity = PlaylistEntity(
                        name = playlist.title,
                        browseId = playlist.id,
                        thumbnailUrl = playlist.thumbnail,
                        isEditable = playlist.isEditable,
                        bookmarkedAt = LocalDateTime.now(),
                        remoteSongCount = playlist.songCountText?.let {
                            Regex("""\d+""").find(it)?.value?.toIntOrNull()
                        },
                        playEndpointParams = playlist.playEndpoint?.params,
                        shuffleEndpointParams = playlist.shuffleEndpoint?.params,
                        radioEndpointParams = playlist.radioEndpoint?.params
                    )
                    database.insert(playlistEntity)
                    if (playlist.id in again) accountLost()?.back(LIVE_PLAYLISTS, listOf(playlist.id))
                    Timber.d("syncSavedPlaylists: Created new playlist ${playlist.title} (${playlist.id})")
                } else {
                    database.update(playlistEntity, playlist)
                    Timber.d("syncSavedPlaylists: Updated existing playlist ${playlist.title} (${playlist.id})")
                }

                // Fila #317: a Spotify mirror linked to this YouTube playlist takes its songs from
                // Spotify — pulling the YouTube copy down here is what overwrote a fresh Spotify sync.
                if (!isSpotifyMirror(playlistEntity.id)) {
                    executeSyncPlaylist(playlist.id, playlistEntity.id)
                }
            } catch (e: Exception) {
                // Never swallow coroutine cancellation: doing so let the sync loop keep
                // running after its job was cancelled, blasting through every song and
                // flooding logs / pegging the CPU (made playback fail right after a restore).
                if (e is CancellationException) throw e
                Timber.e(e, "SYNC_PLAYLIST failed (saved playlist)")
            }
        }
    }

    /** Deliberate "Sincronizar todo": pulls everything down AND pushes the library up. */
    fun performFullSync() {
        syncScope.launch {
            syncChannel.send(SyncOperation.FullSync(includeUpload = true))
        }
    }

    suspend fun performFullSyncSuspend() {
        if (!isLoggedIn()) {
            Timber.w("Skipping full sync - user not logged in")
            return
        }
        // HALLAZGO-056: this entry point BYPASSES the serial channel (workers, "Sincronizar todo",
        // pull-to-refresh) — without the single-flight guard it ran concurrently with a queued FullSync
        // and fired the same pull passes at YouTube several times at once (the 429 storm).
        runFullSyncCoalesced(includeUpload = true)
    }

    fun tryAutoSync() {
        syncScope.launch {
            if (!isLoggedIn()) {
                Timber.d("Skipping auto sync - user not logged in")
                return@launch
            }

            if (!context.isSyncEnabled() || !context.isInternetConnected()) {
                return@launch
            }

            // OWNER REPORT 2026-09-14: the chosen cadence ("todos los días") was ignored here — every
            // Home/Library open past a 30-min cooldown re-ran the whole library pull. The cadence the
            // user picked is the cooldown now; "off" means no automatic pull on app open either.
            val freqDays = context.dataStore.get(YtmAutoSyncFreqDaysKey, YtmAutoSyncWorker.DEFAULT_FREQ_DAYS)
            if (freqDays <= 0) return@launch
            val cooldownSeconds = maxOf(SYNC_COOLDOWN, freqDays * 24L * 60 * 60)

            val lastSync = context.dataStore.get(LastFullSyncKey, 0L)
            val currentTime = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
            // A NEGATIVE elapsed means the wall clock was rolled back past the stored lastSync;
            // without the lower bound that would keep auto-sync blocked indefinitely (elapsed stays
            // < cooldown until the clock catches up). Treat clock drift as an expired cooldown.
            val elapsed = currentTime - lastSync
            if (lastSync > 0 && elapsed in 0 until cooldownSeconds) {
                return@launch
            }

            // DOWN-ONLY. This fires from HomeViewModel/LibraryViewModels, i.e. effectively on app
            // start (30-min cooldown aside). Uploading a whole library from here would put hundreds of
            // network writes behind opening the app — exactly what the battery/thermal gate forbids.
            // The upload runs on deliberate actions only (manual "Sincronizar todo", the scheduled
            // sync, the explicit button, or right after an import).
            syncChannel.send(SyncOperation.FullSync(includeUpload = false))

            context.dataStore.edit { settings ->
                settings[LastFullSyncKey] = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
            }
        }
    }

    fun runAllSyncs() {
        performFullSync()
    }

    fun likeSong(s: SongEntity) {
        // Row 519: every like path (the player heart, the song/queue/selection menus) ends here. A song that just became
        // liked is downloaded for offline (or adopted from the listen cache). The player heart already asked, with its
        // video-mode knowledge; the second ask for the same tap is dropped inside DownloadUtil.
        if (s.liked) {
            runCatching { downloadUtil.get().downloadOnLike(s.id, s.title, s.isVideo) }
        }
        // Row 528: the user's other devices refresh their likes at once.
        runCatching { iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("likes") }
        syncScope.launch {
            syncChannel.send(SyncOperation.LikeSong(s))
        }
    }

    fun syncLikedSongs() {
        syncScope.launch {
            syncChannel.send(SyncOperation.LikedSongs)
        }
    }

    /**
     * Manual, user-initiated "mirror favorites from my account": makes the local liked songs match
     * the YouTube account EXACTLY — adds the ones on the account and removes the local likes that are
     * no longer on it. Unlike the automatic sync (which is purely additive on purpose), this can remove
     * local likes, so it is ONLY ever run when the user explicitly taps the button and confirms.
     */
    fun mirrorLikedSongs() {
        syncScope.launch {
            syncChannel.send(SyncOperation.MirrorLikedSongs)
        }
    }

    suspend fun mirrorLikedSongsSuspend() = executeMirrorLikedSongs()

    fun syncLibrarySongs() {
        syncScope.launch {
            syncChannel.send(SyncOperation.LibrarySongs)
        }
    }

    fun syncUploadedSongs() {
        syncScope.launch {
            syncChannel.send(SyncOperation.UploadedSongs)
        }
    }

    fun syncLikedAlbums() {
        syncScope.launch {
            syncChannel.send(SyncOperation.LikedAlbums)
        }
    }

    fun syncUploadedAlbums() {
        syncScope.launch {
            syncChannel.send(SyncOperation.UploadedAlbums)
        }
    }

    fun syncArtistsSubscriptions() {
        syncScope.launch {
            syncChannel.send(SyncOperation.ArtistsSubscriptions)
        }
    }

    fun syncSavedPlaylists() {
        syncScope.launch {
            syncChannel.send(SyncOperation.SavedPlaylists)
        }
    }

    /**
     * HALLAZGO-061: the four library pulls enqueued together once a login is confirmed. Every
     * recovery path (login completion, the App cookie watcher, the cold-start check) goes through
     * this single entry point; the HALLAZGO-056 single-flight guard coalesces any overlap, so the
     * redundant enqueues from two paths firing close together never duplicate YouTube requests.
     *
     * ## El orden NO es decorativo — es lo único que decide qué ves primero
     *
     * 🔴 ORDEN DEL DUEÑO (2026-09-16): *"cuando uno inicia sesión con SimpMusic la biblioteca ya
     * está allí de un solo, sin estar esperando que cargue… tanto las suscripciones, me gustas y
     * listas"*.
     *
     * [syncChannel] es **estrictamente serial** (`for (operation in syncChannel)`), a propósito:
     * es lo que impide la tormenta de 429 de HALLAZGO-056. O sea que estas cuatro llamadas no son
     * cuatro cosas que arrancan a la vez, son una **cola**, y lo que se encola último no se ve
     * hasta que termina todo lo anterior.
     *
     * Con el orden viejo (me gusta → biblioteca → suscripciones → listas), las dos secciones que
     * él nombró iban **al final**, detrás de las dos pasadas sin cota:
     *
     *  · `executeSyncLikedSongs` transmite sus páginas (HALLAZGO-028), pero al terminar hace una
     *    reconciliación sobre la lista local ENTERA que puede disparar un `likeVideo` por canción
     *    que esté local y no remota. En una cuenta grande esa cola es la larga.
     *  · `executeSyncLibrarySongs` va detrás de ella.
     *
     * Resultado: las listas y las suscripciones tardaban lo que tardaban las otras dos, y la
     * biblioteca se veía vacía mientras tanto. No era lentitud de red, era el puesto en la cola.
     *
     * El orden nuevo pone delante lo **acotado y visible**:
     *
     *  1. **Listas guardadas** — un solo browse de biblioteca, y cada fila se crea mientras el
     *     resto de la página sigue bajando. Es además la sección que peor se ve vacía.
     *  2. **Suscripciones** — un browse más, con la resolución de channelIds ya acotada por
     *     semáforo dentro de `insertArtistsPage`.
     *  3. **Me gusta** — transmite página a página, así que sigue llenándose a la vista mientras
     *     tú ya estás mirando una biblioteca con cosas dentro.
     *  4. **Canciones de la biblioteca** — la última, porque es la que menos se echa en falta.
     *
     * **Por qué no se lanzan las cuatro en paralelo**, que sería lo obvio: la cola serial es la
     * defensa contra el 429 documentado en HALLAZGO-056, y este archivo ya resolvió exactamente
     * este problema una vez por ORDEN y no por concurrencia — ver el comentario de
     * `executeFullSync`, donde las listas se subieron desde el último puesto porque con cuentas
     * reales *"no me pone nunca las playlists"*. Se sigue el mismo precedente: cambiar el orden no
     * añade ni una sola petición, y por eso no puede empeorar nada.
     *
     * Las cuatro pasadas son independientes entre sí (ninguna lee lo que otra escribe), que es lo
     * que hace legítimo reordenarlas; [executeFullSync] ya las ejecuta en un orden distinto a este.
     */
    fun syncLibraryAfterLogin() {
        syncSavedPlaylists()
        syncArtistsSubscriptions()
        syncLikedSongs()
        syncLibrarySongs()
    }

    /**
     * HALLAZGO-061: epoch-millis stamp of the last COMPLETED liked-songs sync, 0 when none ever
     * finished. The cold-start recovery uses it to detect the stuck state left behind when the
     * login completion was cancelled before it could enqueue the library syncs.
     */
    suspend fun lastLikedSyncTimeMs(): Long =
        context.dataStore.data.first()[LastLikedSyncTimeKey] ?: 0L

    fun syncAutoSyncPlaylists() {
        syncScope.launch {
            syncChannel.send(SyncOperation.AutoSyncPlaylists)
        }
    }

    fun syncPlaylist(browseId: String, playlistId: String) {
        syncScope.launch {
            if (libraryOwnedByDevices("playlist")) return@launch
            executeSyncPlaylist(browseId, playlistId)
        }
    }

    /**
     * Manual, user-initiated "Sincronizar ahora" for one YouTube-linked playlist. Runs the SAME guarded
     * single-playlist sync as the background path (an empty or materially-truncated remote page never
     * wipes the local copy), and — unlike the fire-and-forget [syncPlaylist] above — returns whether it
     * actually reached YouTube and applied, so the caller can show a "Listo" / "Falló" toast.
     * Returns false (never throws) when the user is not signed into YouTube Music, so a signed-out tap
     * can never crash. Callers should still gate on their own cookie check to show the "sign in" hint.
     */
    suspend fun syncPlaylistNow(browseId: String, playlistId: String): Boolean {
        if (!isLoggedIn()) return false
        // Fila #317: for a Spotify mirror "sync now" means pushing its Spotify content UP to the linked
        // YouTube playlist (LibraryUploadSync.reconcileSpotifyMirrors), never pulling the old copy down.
        if (isSpotifyMirror(playlistId)) {
            return runCatching { libraryUploadSync.runUploadPass() }.isSuccess
        }
        // executeSyncPlaylist returns the nested Result from withRetry { YouTube.playlist(..).completed() }:
        // outer getOrNull() is null only if it threw, inner getOrNull() is null if the fetch failed after
        // retries, and isSuccess reflects the completed() page fetch itself.
        return runCatching { executeSyncPlaylist(browseId, playlistId) }
            .getOrNull()
            ?.getOrNull()
            ?.isSuccess == true
    }

    fun syncAllAlbums() {
        syncScope.launch {
            syncChannel.send(SyncOperation.LikedAlbums)
            syncChannel.send(SyncOperation.UploadedAlbums)
        }
    }

    fun clearAllSyncedContent() {
        syncScope.launch {
            syncChannel.send(SyncOperation.ClearAllSynced)
        }
    }

    

    // HALLAZGO-056: the `*Suspend()` entry points bypass the serial channel (YtmSyncWorker,
    // account settings), so they share the same single-flight guard as the queued ops.
    suspend fun syncLikedSongsSuspend() = singleFlightOp(OP_LIKED_SONGS) { executeSyncLikedSongs() }
    suspend fun syncLibrarySongsSuspend() = singleFlightOp(OP_LIBRARY_SONGS) { executeSyncLibrarySongs() }
    suspend fun syncUploadedSongsSuspend() = singleFlightOp(OP_UPLOADED_SONGS) { executeSyncUploadedSongs() }
    suspend fun syncLikedAlbumsSuspend() = singleFlightOp(OP_LIKED_ALBUMS) { executeSyncLikedAlbums() }
    suspend fun syncUploadedAlbumsSuspend() = singleFlightOp(OP_UPLOADED_ALBUMS) { executeSyncUploadedAlbums() }
    suspend fun syncArtistsSubscriptionsSuspend() = singleFlightOp(OP_ARTISTS) { executeSyncArtistsSubscriptions() }
    suspend fun syncSavedPlaylistsSuspend() = singleFlightOp(OP_SAVED_PLAYLISTS) { executeSyncSavedPlaylists() }
    suspend fun syncAutoSyncPlaylistsSuspend() = singleFlightOp(OP_AUTO_SYNC_PLAYLISTS) { executeSyncAutoSyncPlaylists() }
    suspend fun clearAllSyncedContentSuspend() = executeClearAllSyncedContent()

    

    private suspend fun executeFullSync(includeUpload: Boolean) = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping full sync - user not logged in")
            return@withContext
        }

        updateState { copy(overallStatus = SyncStatus.Syncing, currentOperation = "Starting full sync") }

        try {

            // HALLAZGO-056: every pull step runs single-flighted even INSIDE the composite, so an
            // overlapping down-only + upload full-sync pair can never fire the same browse twice.
            // isFullSync = true on purpose: these steps ARE the full sync, so they must not be
            // blocked by the "a full sync is running" rule — only by the same step running elsewhere.
            singleFlightOp(OP_LIKED_SONGS, isFullSync = true) { executeSyncLikedSongs() }

            singleFlightOp(OP_LIBRARY_SONGS, isFullSync = true) { executeSyncLibrarySongs() }

            // PLAYLISTS moved up — BEFORE the expensive album re-fetch + artist-image steps. They used to
            // run LAST, and on real-sized accounts the album/artist loops burned the whole ~10-min worker
            // budget → the worker was stopped and retried from the top → saved playlists were NEVER reached
            // ("no me pone nunca las playlists"). Running them early guarantees they complete.
            singleFlightOp(OP_SAVED_PLAYLISTS, isFullSync = true) { executeSyncSavedPlaylists() }

            // Repair rows created by the pre-0.6.137 bug: because the sync looked the playlist up through
            // a Library-filtered query, removing a synced playlist left an invisible row and the next sync
            // inserted a SECOND one for the same browseId. This collapses those pairs (keeping a saved,
            // fullest row and never collapsing onto a tombstone). Cheap: it only touches browseIds that
            // actually have more than one row. Until now this function had NO caller at all.
            executeCleanupDuplicatePlaylists()

            singleFlightOp(OP_AUTO_SYNC_PLAYLISTS, isFullSync = true) { executeSyncAutoSyncPlaylists() }

            singleFlightOp(OP_UPLOADED_SONGS, isFullSync = true) { executeSyncUploadedSongs() }

            singleFlightOp(OP_LIKED_ALBUMS, isFullSync = true) { executeSyncLikedAlbums() }

            singleFlightOp(OP_UPLOADED_ALBUMS, isFullSync = true) { executeSyncUploadedAlbums() }

            singleFlightOp(OP_ARTISTS, isFullSync = true) { executeSyncArtistsSubscriptions() }

            // UPLOAD last: every step above has just refreshed what the account already has, so the
            // uploader writes the smallest possible difference. It is bounded (see
            // LibraryUploadSync.MAX_REQUESTS_PER_RUN), no-ops when the user turned it off, and never
            // throws out of here — a failed upload must not mark the whole sync as failed.
            if (includeUpload) {
                runCatching { libraryUploadSync.runUploadPass() }
                    .onFailure {
                        if (it is CancellationException) throw it
                        Timber.w(it, "Library upload pass failed during full sync")
                    }
            }

            updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "") }
            // C3: stamp the REAL completion time (single source of truth for "last synced X ago"). Reached only
            // after a genuine full sync ran — we returned early above when not logged in — so the sync screen
            // shows a truthful timestamp instead of a placebo. Both the manual "sync all" and the scheduled
            // worker funnel through here.
            runCatching { context.dataStore.edit { it[YtmLastSyncKey] = System.currentTimeMillis() } }
            Timber.d("Full sync completed successfully")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
            Timber.e(e, "Error during full sync")
            updateState { copy(overallStatus = SyncStatus.Error(e.message ?: "Unknown error"), currentOperation = "") }
        }
    }

    private suspend fun executeLikeSong(s: SongEntity) = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping likeSong - user not logged in")
            return@withContext
        }

        // `s` is the snapshot taken at the tap and this op can sit behind a long sync in the serial
        // channel, so sending `s.liked` could undo a later tap (like, unlike, ... then the stale "like"
        // lands). SongEntity.toggleLike already pushed the tap through AccountPush; here we only make
        // sure the CURRENT local state is on record, for callers that flip the heart without it.
        val wantLiked = database.song(s.id).firstOrNull()?.song?.liked ?: s.liked
        val recorded = AccountPush.currentSongRatingOp(s.id)
        val alreadyRecorded = when (recorded) {
            AccountPushPolicy.Op.SONG_LIKE -> wantLiked
            AccountPushPolicy.Op.SONG_UNLIKE, AccountPushPolicy.Op.SONG_DISLIKE -> !wantLiked
            else -> false
        }
        if (!alreadyRecorded) {
            AccountPush.submit(
                if (wantLiked) AccountPushPolicy.Op.SONG_LIKE else AccountPushPolicy.Op.SONG_UNLIKE,
                s.id,
            )
        }

    }

    private suspend fun executeSyncLikedSongs() = withContext(Dispatchers.IO) {
        if (libraryOwnedByDevices("likedSongs")) return@withContext
        if (!isLoggedIn()) {
            Timber.w("Skipping syncLikedSongs - user not logged in")
            return@withContext
        }

        updateState { copy(likedSongs = SyncStatus.Syncing, currentOperation = "Syncing liked songs") }

        // HALLAZGO-028: stream each page into Room AS IT ARRIVES instead of downloading up to 50
        // pages before the first insert — after login, Home looked dead for minutes while this
        // pass fetched everything first. [insertLikedSongsPage] decides new/changed per page with
        // the same differential + batched-transaction logic as the old end-of-fetch pass; the
        // reconcile below needs the FULL remote list, so it still runs once after the last page.
        val now = LocalDateTime.now()
        // Row 2113: unliked on another device, which does not touch THIS account (row 835): a like the account already had is that old
        // one and stays out; one that was not there at the last read is a new like made on YouTube.
        val removed = removedOnDevices()
        val hadBefore = context.getSharedPreferences("app_prefs", Context.MODE_PRIVATE).getStringSet(LIKED_CONFIRMED_KEY, null)
        withRetry {
            var streamedIndex = 0
            YouTube.playlist("LM").completedStreaming { songs ->
                // Owner 2026-10-06: learn which liked songs YouTube Music greys out (they are then hidden
                // and never queued; the like itself is untouched — see UnavailableSongs).
                UnavailableSongs.learnFrom(songs)
                insertLikedSongsPage(songs.filterNot { removed.song(it.id) && hadBefore?.contains(it.id) != false }, now, streamedIndex)
                streamedIndex += songs.size
            }
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remoteSongs = page.songs
                    val remoteIds = remoteSongs.map { it.id }.toSet()
                    // Row 840: a read cut short (`songsContinuation != null`) is not the account's list: what it did not
                    // reach is neither unliked nor missing, so nothing below is dropped, re-sent or taken as the reference.
                    val remoteComplete = page.songsContinuation == null
                    libraryUploadSync.noteAccountRead(AccountReadLists.LIKED_SONGS, remoteComplete)
                    val localSongs = database.likedSongsByNameAsc().first()
                    val nowEpochMs = System.currentTimeMillis()
                    val lastLikedSyncMs = context.dataStore.data.first()[LastLikedSyncTimeKey] ?: 0L

                    // Owner 2026-10-13 ("marco favoritos y al día siguiente salen desmarcadas"): the live push
                    // on a tap is fire-and-forget and YouTube.likeVideo returns a Result nobody read, so a
                    // failed push left the like only on this phone — and the next sync below saw "not on the
                    // account" and DROPPED the heart. A local like is now dropped only if the account HAD it at
                    // the last successful sync (so its absence now really is an unlike made on YouTube). A like
                    // the account never confirmed is pushed again instead (bounded per sync).
                    val likeConfirmPrefs = likedPrefs(context)
                    val confirmedBefore: Set<String>? = likeConfirmPrefs.getStringSet(LIKED_CONFIRMED_KEY, null)
                    // Row 834 (owner 2026-11-24: «que no sincronice otras cosas que no tengan nada que ver con lo que estoy
                    // pidiendo»): this pass is a DOWN sync; sending local likes the account never had is a bulk write, so it
                    // only runs with the upload switch on. A like tapped while signed in is retried by AccountPush; one tapped
                    // while signed out, or one AccountPush gave up on, stays liked here but is not sent with the switch off.
                    var pushBudget = if (isUploadSwitchOn()) LIKE_REPUSH_PER_SYNC else 0
                    val beingRestored = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).songsBeingRestored()
                    localSongs.filterNot { !remoteComplete || it.id in remoteIds || it.song.isLocal }.forEach { song ->
                        try {
                            // Row 2010: a like still on its way to the account (or just landed) is not one undone on YouTube.
                            if (song.id in beingRestored || AccountPush.currentSongRatingOp(song.id) == AccountPushPolicy.Op.SONG_LIKE) return@forEach
                            val likedEpochMs = AccountLibraryReconcile.toEpochMilli(song.song.likedDate)
                            val shouldPush = AccountLibraryReconcile.shouldPushLocalMissing(
                                likedAtEpochMs = likedEpochMs,
                                lastSuccessfulSyncEpochMs = lastLikedSyncMs,
                                nowEpochMs = nowEpochMs,
                            )
                            val everOnAccount = confirmedBefore?.contains(song.id) == true
                            if (shouldPush || !everOnAccount) {
                                if (pushBudget > 0) {
                                    pushBudget--
                                    withRetry {
                                        YouTube.likeVideo(song.id, true).getOrThrow()
                                    }.onFailure { e ->
                                        Timber.w("Failed to re-push a local like to YouTube: %s", privacySafeSummary(e))
                                    }
                                }
                            } else if (AccountLibraryReconcile.remoteListSafeToDropMissing(remoteSongs.size, localSongs.size)) {
                                // Reconcile: User deliberately unliked this song on YouTube; update local state
                                database.update(song.song.copy(liked = false))
                            }
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to update song")
                        }
                    }

                    // C4 — DIFFERENTIAL + BATCHED: the new/changed pass now runs PER PAGE while
                    // the pages are still downloading (insertLikedSongsPage above); only this
                    // full-list reconcile is left for the end.

                    // NOTE: the removed bulk follow (`followArtistsWithContent`) used to run here and
                    // stamp every artist with content as followed — importing a liked song silently
                    // subscribed its artist everywhere. Artists only become followed through
                    // deliberate sources now; see the tombstone in DatabaseDao.kt (registry #154).
                    // Only a non-empty, complete read may become the "was on the account" reference.
                    // Row 2103: a list cut to less than half drops nothing above; what it lacks is still remembered as «the account had
                    // it», so no upload likes it again and [refreshLikes] can settle it with YouTube's own count.
                    val refused = if (AccountLibraryReconcile.remoteListSafeToDropMissing(remoteSongs.size, localSongs.size)) emptySet()
                    else confirmedBefore.orEmpty() intersect localSongs.map { it.id }.toSet()
                    if (remoteComplete && remoteIds.isNotEmpty()) {
                        likeConfirmPrefs.edit().putStringSet(LIKED_CONFIRMED_KEY, HashSet(remoteIds + refused)).apply()
                    }
                    // Row 840: the reference time of the drop decision above moves only with a whole read, like LIKED_CONFIRMED_KEY.
                    // The first stamp is still written (HALLAZGO-061 recovery reads 0 as «never synced»); nothing is dropped
                    // before a whole read fills LIKED_CONFIRMED_KEY, and that read stamps the time too.
                    if (remoteComplete || lastLikedSyncMs <= 0L) context.dataStore.edit { it[LastLikedSyncTimeKey] = nowEpochMs }
                    updateState { copy(likedSongs = SyncStatus.Completed) }
                    Timber.d("Synced ${remoteSongs.size} liked songs")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing liked songs")
                    updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "Failed to fetch liked songs from YouTube") // Row 2255
                updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync liked songs after retries")
            updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeMirrorLikedSongs() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping mirrorLikedSongs - user not logged in")
            return@withContext
        }

        updateState { copy(likedSongs = SyncStatus.Syncing, currentOperation = "Mirroring liked songs from account") }

        withRetry {
            YouTube.playlist("LM").completed(maxRequests = FULL_READ_MAX_PAGES)
        }.onSuccess { result ->
            result.onSuccess { page ->
                UnavailableSongs.learnFrom(page.songs)
                try {
                    val remoteSongs = page.songs
                    val remoteIds = remoteSongs.map { it.id }.toSet()

                    // SAFETY GUARD: never wipe the local favorites if the account came back empty (a
                    // failed/anomalous fetch). The canonical "LM" liked playlist via .completed() is the
                    // reliable source for likes (unlike the capped library views), but an empty result is
                    // always treated as an error, not "you unliked everything".
                    if (remoteIds.isEmpty()) {
                        Timber.w("mirrorLikedSongs: remote returned empty; aborting to avoid wiping favorites")
                        updateState { copy(likedSongs = SyncStatus.Error("Empty remote — aborted to protect favorites")) }
                        return@onSuccess
                    }

                    // 1) Additive: make sure everything on the account is liked locally. Decided in memory
                    // against one pre-loaded snapshot (no N+1) and written in batched transactions.
                    val now = LocalDateTime.now()
                    val existing = loadExistingSongs(remoteSongs.map { it.id })
                    val insertEntities = ArrayList<SongEntity>()
                    val insertMeta = ArrayList<MediaMetadata>()
                    val updateEntities = ArrayList<SongEntity>()
                    remoteSongs.forEachIndexed { index, song ->
                        try {
                            // Same veto as insertLikedSongsPage: a pending/just-confirmed unlike wins over the list.
                            if (AccountPush.suppressesRemoteSongLike(song.id)) return@forEachIndexed
                            val dbSong = existing[song.id]
                            val timestamp = now.minusSeconds(index.toLong())
                            val isVideoSong = song.isVideoSong
                            if (dbSong == null) {
                                val meta = song.toMediaMetadata()
                                insertMeta.add(meta)
                                insertEntities.add(
                                    meta.toSongEntity().copy(liked = true, likedDate = timestamp, isVideo = isVideoSong)
                                )
                            } else if (!dbSong.liked) {
                                updateEntities.add(dbSong.copy(liked = true, likedDate = timestamp, isVideo = isVideoSong))
                            }
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "mirrorLikedSongs: failed to add a song")
                        }
                    }
                    batchInsertSongs(insertEntities, insertMeta)
                    batchUpdateSongs(updateEntities)

                    // 2) Mirror: remove local likes that are no longer on the account. Local files are left
                    // alone. Done locally only — the account is the source of truth, so there's nothing to
                    // push up (the song is already not liked on the account).
                    // Row 840: only with the account's WHOLE list — a read cut short would unlike everything past the cut.
                    val localLiked = database.likedSongsByNameAsc().first()
                    val readComplete = page.songsContinuation == null
                    libraryUploadSync.noteAccountRead(AccountReadLists.LIKED_SONGS, readComplete)
                    if (!readComplete) {
                        Timber.w("mirrorLikedSongs: remote list incomplete (%d read); nothing unliked", remoteSongs.size)
                    }
                    val beingRestored = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).songsBeingRestored()
                    val toUnlike = localLiked
                        .filterNot { !readComplete || it.id in remoteIds || it.song.isLocal }
                        .filterNot { it.id in beingRestored || AccountPush.currentSongRatingOp(it.id) == AccountPushPolicy.Op.SONG_LIKE } // row 2010
                        .map { it.song.copy(liked = false, likedDate = null) }
                    batchUpdateSongs(toUnlike)

                    updateState { copy(likedSongs = SyncStatus.Completed) }
                    Timber.d("mirrorLikedSongs: mirrored ${remoteSongs.size} liked songs from account")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error mirroring liked songs")
                    updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "Failed to fetch liked songs from YouTube (mirror)") // Row 2255
                updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to mirror liked songs after retries")
            updateState { copy(likedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncLibrarySongs() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping syncLibrarySongs - user not logged in")
            return@withContext
        }

        updateState { copy(librarySongs = SyncStatus.Syncing, currentOperation = "Syncing library songs") }

        // HALLAZGO-028: stream each page into Room as it arrives (insertLibrarySongsPage) — the
        // old pass fetched up to 50 pages before the first insert. The push-up reconcile below
        // needs the FULL remote id set, so it still runs once after the last page.
        withRetry {
            YouTube.library("FEmusic_liked_videos").completedStreaming { items ->
                insertLibrarySongsPage(items)
            }
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remoteSongs = page.items.filterIsInstance<SongItem>()
                    val remoteIds = remoteSongs.map { it.id }.toSet()
                    val localSongs = database.songsByNameAsc().first()

                    // Additive only: NEVER drop a song from the local library just because it isn't in
                    // this remote "liked videos" page. That page is paginated/capped and routinely returns
                    // fewer items than the user actually has, and toggleLibrary() ALSO clears `liked` /
                    // `likedDate` — so reconciling against it silently un-liked thousands of favorites
                    // (4000 -> 1700). Push local-only library adds UP to the account instead, exactly like
                    // the liked-songs and liked-albums syncs already do.
                    // OWNER REPORT 2026-09-14 ("sincronizando nunca termina"): the walk is capped at 50
                    // pages, so on a big library every song past the cap looked "local-only" and was
                    // pushed up ONE REQUEST EACH on every app open — thousands of silent calls, the sync
                    // never finished. Push only when the remote list is complete, and at most a batch.
                    val remoteComplete = page.continuation == null
                    // Read before this pass moves it: what the account had and lost is never pushed back below.
                    val heldBefore = heldOnAccount(context, LIVE_LIBRARY)
                    if (remoteComplete) {
                        // Row 2103: removed from the library on YouTube. The like is apart (its own list decides), so only this mark.
                        val gone = removedOnAccount(LIVE_LIBRARY, remoteIds)
                        val (leave, keep) = localSongs.filter { it.id in gone && it.song.inLibrary != null && !it.song.isLocal }.partition {
                            !it.song.liked && AccountPush.currentLibraryOp(it.id) != AccountPushPolicy.Op.LIBRARY_ADD
                        }
                        lookAgain(LIVE_LIBRARY, keep.map { it.id })
                        leave.forEach { database.inLibrary(it.id, null) }
                    }
                    if (!remoteComplete) {
                        Timber.d("Library songs: remote list incomplete, skipping push-up of local-only songs")
                    }
                    // Row 834: adding songs to the account's library in bulk is a write the user allows with the upload switch.
                    // Row 835: never while the devices own the library: a like another device sent (syncSetLiked) also stamps
                    // inLibrary here, and pushing it would write that device's likes to this device's account.
                    val pushAllowed = isUploadSwitchOn() && !iad1tya.echo.music.devicesync.DeviceSyncHub.libraryOwnedByDevices
                    localSongs
                        .filterNot { !pushAllowed || !remoteComplete || it.id in remoteIds || it.song.isLocal }
                        .filterNot { it.id in heldBefore }
                        .take(MAX_LIBRARY_PUSH_PER_RUN)
                        .forEach { song ->
                        try {
                            if (song.song.inLibrary != null) {
                                withRetry {
                                    YouTube.toggleSongLibrary(song.id, true)
                                }.onFailure { e ->
                                    Timber.e(e, "Failed to add song to YouTube library")
                                }
                            }
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to push library song")
                        }
                    }

                    // The new/changed pass now runs PER PAGE while pages are still downloading
                    // (insertLibrarySongsPage above).

                    updateState { copy(librarySongs = SyncStatus.Completed) }
                    Timber.d("Synced ${remoteSongs.size} library songs")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing library songs")
                    updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "Failed to fetch library songs from YouTube") // Row 2255
                updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync library songs after retries")
            updateState { copy(librarySongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncUploadedSongs() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping syncUploadedSongs - user not logged in")
            return@withContext
        }

        updateState { copy(uploadedSongs = SyncStatus.Syncing, currentOperation = "Syncing uploaded songs") }

        withRetry {
            YouTube.library("FEmusic_library_privately_owned_tracks", tabIndex = 1).completed(maxRequests = FULL_READ_MAX_PAGES)
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remoteSongs = page.items.filterIsInstance<SongItem>().reversed()
                    val remoteIds = remoteSongs.map { it.id }.toSet()
                    val localSongs = database.uploadedSongsByNameAsc().first()

                    // NEVER un-flag from an EMPTY remote page while we still hold local uploads. "You have
                    // no uploads" and "we could not read your uploads" are indistinguishable at this layer,
                    // and getting it wrong strips the uploaded flag off the user's ENTIRE library — with
                    // backups covering library data only, that is unrecoverable. Requiring a non-empty
                    // remote list makes an unreadable response a no-op instead of a wipe; a user who really
                    // did delete everything upstream just keeps stale flags until a page comes back with
                    // content, which is the harmless direction to be wrong in.
                    // Row 837: nor from a read cut short (`page.continuation != null`): what it did not reach is not gone.
                    if (remoteSongs.isNotEmpty() && page.continuation == null) {
                        val songsToRemove = localSongs.filterNot { it.id in remoteIds }
                        batchUpdateSongs(songsToRemove.map { it.song.toggleUploaded() })
                    } else if (localSongs.isNotEmpty()) {
                        Timber.w("Uploads sync: remote list empty or incomplete (${remoteSongs.size} read) but ${localSongs.size} local uploads — skipping the un-flag pass")
                    }

                    // Decide new/changed in memory (no N+1) and write in batched transactions.
                    val existing = loadExistingSongs(remoteSongs.map { it.id })
                    val insertEntities = ArrayList<SongEntity>()
                    val insertMeta = ArrayList<MediaMetadata>()
                    val updateEntities = ArrayList<SongEntity>()
                    remoteSongs.forEach { song ->
                        try {
                            val dbSong = existing[song.id]
                            if (dbSong == null) {
                                val meta = song.toMediaMetadata()
                                insertMeta.add(meta)
                                insertEntities.add(meta.toSongEntity().toggleUploaded())
                            } else if (!dbSong.isUploaded) {
                                updateEntities.add(dbSong.toggleUploaded())
                            }
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to process song")
                        }
                    }
                    batchInsertSongs(insertEntities, insertMeta)
                    batchUpdateSongs(updateEntities)

                    updateState { copy(uploadedSongs = SyncStatus.Completed) }
                    Timber.d("Synced ${remoteSongs.size} uploaded songs (${insertEntities.size} new, ${updateEntities.size} updated)")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing uploaded songs")
                    updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                // Not an error path worth a stack trace: an account with nothing uploaded now comes
                // back as an empty page, so this only fires when the response shape was unusable.
                Timber.w("Could not read uploaded songs from YouTube: %s", privacySafeSummary(e))
                updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.w("Failed to sync uploaded songs after retries: %s", privacySafeSummary(e))
            updateState { copy(uploadedSongs = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncLikedAlbums() = withContext(Dispatchers.IO) {
        if (libraryOwnedByDevices("likedAlbums")) return@withContext
        if (!isLoggedIn()) {
            Timber.w("Skipping syncLikedAlbums - user not logged in")
            return@withContext
        }

        updateState { copy(likedAlbums = SyncStatus.Syncing, currentOperation = "Syncing liked albums") }

        withRetry {
            YouTube.library("FEmusic_liked_albums").completed(maxRequests = FULL_READ_MAX_PAGES)
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remoteAlbums = page.items.filterIsInstance<AlbumItem>().reversed()
                    val remoteIds = remoteAlbums.map { it.id }.toSet()
                    libraryUploadSync.noteAccountRead(AccountReadLists.LIKED_ALBUMS, page.continuation == null)
                    val localAlbums = database.albumsLikedByNameAsc().first()

                    // Additive only: do NOT un-favorite local albums that aren't in the remote account.
                    // We don't push app-favorites to the YouTube account, so removing them here made the
                    // user's favorite albums "disappear" on their own a few minutes after adding them.

                    val removed = removedOnDevices()
                    val again = if (page.continuation == null) noteLostAlbums(remoteIds) else emptySet()
                    remoteAlbums.forEach { album ->
                        try {
                            // An un-save that has not landed on the account yet must not be re-saved from its
                            // stale list (AccountPush).
                            if (AccountPush.suppressesRemotePlaylistSave(album.playlistId) || AccountPush.suppressesRemotePlaylistSave(album.id)) return@forEach
                            // Row 2113: un-saved on another device; this account was never told (row 835). Saved again on YouTube: it comes back.
                            if (removed.album(album.id) && album.id !in again) return@forEach
                            val dbAlbum = database.album(album.id).firstOrNull()
                            if (dbAlbum == null) {
                                // NEW album only: fetch the full page + insert. The old code called
                                // YouTube.album() for EVERY album every run (the dbAlbum==null check gated
                                // only the write, not the network) → hundreds of round-trips that burned the
                                // worker budget and starved later steps (notably playlists). Now only the
                                // missing albums hit the network.
                                YouTube.album(album.browseId).onSuccess { albumPage ->
                                    database.insert(albumPage)
                                    database.album(album.id).firstOrNull()?.let { newDbAlbum ->
                                        database.update(newDbAlbum.album.localToggleLike())
                                    }
                                }
                            } else if (dbAlbum.album.bookmarkedAt == null) {
                                // Already in the DB — just mark it favorited locally, no network call.
                                database.update(dbAlbum.album.localToggleLike())
                            }
                            if (album.id in again && database.album(album.id).firstOrNull()?.album?.bookmarkedAt != null) accountLost()?.back(LIVE_ALBUMS, listOf(album.id))
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to process album")
                        }
                    }

                    // NOTE: the removed bulk follow (`followArtistsWithContent`) used to run here and
                    // subscribe every album artist just because an album was liked/imported. That is
                    // not user intent; follows only come from deliberate sources now (registry #154).
                    updateState { copy(likedAlbums = SyncStatus.Completed) }
                    Timber.d("Synced ${remoteAlbums.size} liked albums")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing liked albums")
                    updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "Failed to fetch liked albums from YouTube") // Row 2255
                updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync liked albums after retries")
            updateState { copy(likedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncUploadedAlbums() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping syncUploadedAlbums - user not logged in")
            return@withContext
        }

        updateState { copy(uploadedAlbums = SyncStatus.Syncing, currentOperation = "Syncing uploaded albums") }

        withRetry {
            YouTube.library("FEmusic_library_privately_owned_releases").completed(maxRequests = FULL_READ_MAX_PAGES)
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remoteAlbums = page.items.filterIsInstance<AlbumItem>().reversed()
                    val remoteIds = remoteAlbums.map { it.id }.toSet()
                    val localAlbums = database.albumsUploadedByNameAsc().first()

                    // Same guard as the uploaded-songs pass: an empty remote page must never un-flag a
                    // non-empty local set — an unreadable response would otherwise wipe the whole library.
                    // Row 837: nor a read cut short (`page.continuation != null`).
                    val readComplete = page.continuation == null
                    if ((remoteAlbums.isEmpty() || !readComplete) && localAlbums.isNotEmpty()) {
                        Timber.w("Uploads sync: remote albums empty or incomplete (${remoteAlbums.size} read) but ${localAlbums.size} local — skipping the un-flag pass")
                    }
                    (if (remoteAlbums.isEmpty() || !readComplete) emptyList() else localAlbums.filterNot { it.id in remoteIds }).forEach { album ->
                        try {
                            database.update(album.album.toggleUploaded())
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to update album")
                        }
                    }

                    remoteAlbums.forEach { album ->
                        try {
                            val dbAlbum = database.album(album.id).firstOrNull()
                            if (dbAlbum == null) {
                                // Only NEW albums hit the network (was: every album, every run → starvation).
                                YouTube.album(album.browseId).onSuccess { albumPage ->
                                    database.insert(albumPage)
                                    database.album(album.id).firstOrNull()?.let { newDbAlbum ->
                                        database.update(newDbAlbum.album.toggleUploaded())
                                    }
                                }.onFailure { reportException(it) }
                            } else if (!dbAlbum.album.isUploaded) {
                                database.update(dbAlbum.album.toggleUploaded())
                            }
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to process album")
                        }
                    }

                    updateState { copy(uploadedAlbums = SyncStatus.Completed) }
                    Timber.d("Synced ${remoteAlbums.size} uploaded albums")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing uploaded albums")
                    updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                Timber.w("Could not read uploaded albums from YouTube: %s", privacySafeSummary(e))
                updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.w("Failed to sync uploaded albums after retries: %s", privacySafeSummary(e))
            updateState { copy(uploadedAlbums = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncArtistsSubscriptions() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) {
            Timber.w("Skipping syncArtistsSubscriptions - user not logged in")
            return@withContext
        }

        updateState { copy(artists = SyncStatus.Syncing, currentOperation = "Syncing artist subscriptions") }

        // HALLAZGO-028: stream each page into Room as it arrives (insertArtistsPage) — the old
        // pass fetched every page, resolved ALL missing channelIds, and only then wrote the first
        // row. The markArtistsSubscribedOnYtm stamp below needs the FULL remote id set, so it
        // still runs once after the last page.
        val now = LocalDateTime.now()
        withRetry {
            YouTube.library("FEmusic_library_corpus_artists").completedStreaming { items ->
                insertArtistsPage(items, now)
            }
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remoteArtists = page.items.filterIsInstance<ArtistItem>()
                    val remoteIds = remoteArtists.map { it.id }.toSet()
                    libraryUploadSync.noteAccountRead(AccountReadLists.ARTISTS, page.continuation == null)

                    // REMOVED — this pushed local follows UP as real YouTube subscriptions, and it was
                    // subscribing the user to artists they never chose.
                    //
                    // The intent was narrow (the handful of artists picked during onboarding), but the
                    // source it read is not: `artistsBookmarkedByNameAsc()` returns every artist with a
                    // bookmarkedAt, and `followArtistsWithContent()` sets that flag on EVERY artist that
                    // has so much as one song or album in the library — it runs after a liked-songs sync,
                    // after a Spotify import, after a library migration. So the chain was:
                    //   one song lands in the library -> its artist is auto-"followed" locally
                    //   -> the next sync SUBSCRIBES that artist on the user's real YouTube account.
                    // The owner reported exactly that: "me aparecen muchas suscripciones de cantantes que
                    // no sigo". Writing to someone's account is not a sync detail — it needs an explicit
                    // action, and there is no UI that asks for one.
                    //
                    // Syncing DOWN is untouched below: real YouTube subscriptions still populate "tus
                    // artistas". Local-only follows simply stay local, which is the safe direction.
                    // A deliberate "subscribe on YouTube" action can be added later as an explicit button.

                    // The new/changed pass (channelId lookups included) now runs PER PAGE while
                    // pages are still downloading (insertArtistsPage above).

                    // BACKFILL for the v39->v40 follow markers, and the thing that keeps the upload
                    // idempotent. These ids come from FEmusic_library_corpus_artists — the account's
                    // REAL channel subscriptions — so each one is, by definition, a follow the user
                    // made: stamp it followedByUserAt (if it had none) AND ytmSyncedAt. Consequences:
                    // LibraryUploadSync never re-subscribes them, and unfollowing one in Aura now
                    // correctly unsubscribes it upstream. Artists that only carry an incidental
                    // `bookmarkedAt` (legacy bulk-follow leftovers, registry #154) are NOT in this
                    // list and stay untouched — that is the whole point of the split
                    // ("suscripciones de cantantes que no sigo").
                    //
                    // This page can be PARTIAL (a paginated read that timed out returns fewer ids).
                    // That is now harmless: the statement only ever stamps rows towards "in sync", and
                    // an id that never arrives simply keeps its previous state. Nothing here can put a
                    // row into the pending-UNSUBSCRIBE state.
                    if (remoteIds.isNotEmpty()) {
                        runCatching { stampSubscriptions(remoteIds, now) }
                            .onFailure { if (it is CancellationException) throw it else Timber.w(it, "Could not stamp subscribed artists") }
                    }

                    // The other direction of the same mirror (owner 2026-10-20: the Library «Artistas» list
                    // must be EXCLUSIVELY what the account is subscribed to). Everything above only moves a
                    // row towards "followed", so a subscription removed on YouTube itself stayed in the list
                    // for ever. A COMPLETE walk (`page.continuation == null`: the streaming read leaves it
                    // non-null when the request cap, a failed page or a loop guard cut it short) is the
                    // proof; the policy refuses anything the account never confirmed. Local state only.
                    dropFollowsGoneFromAccount(page, now)

                    // NOTE: the removed bulk follow (`followArtistsWithContent`) used to run here and
                    // subscribe every artist with ANY content in the library — playing or liking a song
                    // was enough to make its artist appear under "tus artistas". Real channel
                    // subscriptions still show: `markArtistsSubscribedOnYtm` above stamps
                    // `followedByUserAt` for the ids read back from the account (registry #154).
                    updateState { copy(artists = SyncStatus.Completed) }
                    Timber.d("Synced ${remoteArtists.size} artist subscriptions")
                    // Fill in missing artist cover photos (e.g. artists that came in only via songs) —
                    // bounded + throttled so it doesn't hammer the network/API.
                    runCatching { fillMissingArtistImages() }
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing artist subscriptions")
                    updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "Failed to fetch artist subscriptions from YouTube") // Row 2255
                updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync artist subscriptions after retries")
            updateState { copy(artists = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    /** Row 716/2102: the stored rows the account's list speaks about, stamped as on the account. */
    private suspend fun stampSubscriptions(remoteIds: Set<String>, now: LocalDateTime) {
        val rows = subscriptionRows(remoteIds)
        ArtistSyncPolicy.rowsSeenOnAccount(remoteIds, rows, now).toList().chunked(SQL_IN_CHUNK).forEach { chunk ->
            database.markArtistsSubscribedOnYtm(chunk, now, ArtistSyncPolicy.confirmedUnfollowHoldSince(now))
        }
        takeBackResubscribed(remoteIds, rows, now)
    }

    /** The rows of the listed channels: the listed ids and the artist's other id, whichever of the two is stored. */
    private suspend fun subscriptionRows(remoteIds: Set<String>): List<ArtistEntity> {
        val listed = loadExistingArtists(remoteIds.toList())
        val channels = remoteIds.flatMapTo(LinkedHashSet()) {
            ArtistSyncPolicy.aliasIds(ArtistSyncPolicy.subscriptionKey(it, listed[it]?.channelId))
        }.toList()
        return (listed.values + loadExistingArtists(channels).values + channels.chunked(SQL_IN_CHUNK).flatMap { database.artistRowsByChannelId(it) })
            .distinctBy { it.id }
    }

    /**
     * Row 2102: a confirmed unfollow is held for 30 days because the account's list can lag (row 798), so an artist the user
     * subscribed to again on YouTube stayed «Suscribirse» here for a month. After an hour the account is asked about that artist
     * itself; only a list AND a signed-in answer that agree bring the follow back.
     */
    private suspend fun takeBackResubscribed(remoteIds: Set<String>, rows: List<ArtistEntity>, now: LocalDateTime) {
        val holdSince = now.minusMinutes(RESUBSCRIBED_AFTER_MINUTES)
        val listed = remoteIds.mapTo(HashSet()) { id -> ArtistSyncPolicy.subscriptionKey(id, rows.firstOrNull { it.id == id }?.channelId) }
        val held = rows.filter {
            ArtistSyncPolicy.isConfirmedUnfollow(it) && it.followedByUserAt == null && it.unfollowedByUserAt!!.isBefore(holdSince) &&
                ArtistSyncPolicy.subscriptionKey(it) in listed
        }.map { it.id }
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val due = held.filter { id -> resubscribeAskedAt[id].let { it == null || nowMs - it >= AccountLiveSync.RESUBSCRIBED_ASK_MS } }
            .shuffled().take(MAX_CHANNEL_CHECKS)
        due.forEach { resubscribeAskedAt[it] = nowMs }
        val account = AccountPush.accountTag()
        val back = askAccount(due).filterValues { it == true }.keys.toList()
        if (back.isEmpty() || AccountPush.accountTag() != account) return
        database.markArtistsSubscribedOnYtm(back, now, holdSince)
        Timber.i("ACCOUNT_LIVE resubscribed on YouTube count=%d", back.size)
    }

    /**
     * What the signed-in account says about each of [ids] (at most [MAX_CHANNEL_CHECKS]); one it did not answer about is left out and
     * null means its page has no subscribe button. The channel of each answer is remembered, so the list matches it next time.
     */
    private suspend fun askAccount(ids: List<String>): Map<String, Boolean?> {
        val answers = HashMap<String, Boolean?>()
        for (id in ids.shuffled().take(MAX_CHANNEL_CHECKS)) {
            delay(CHANNEL_CHECK_SPACING_MS)
            val answer = YouTube.channelSubscription(ArtistSyncPolicy.channelKey(id))
            answer.exceptionOrNull()?.let { if (it is CancellationException) throw it }
            answer.getOrNull()?.takeIf { it.signedIn }?.let {
                answers[id] = it.subscribed
                it.channelId?.takeIf { channel -> channel.startsWith("UC") }?.let { channel -> database.setArtistChannelIdIfMissing(id, channel) }
            }
        }
        return answers
    }

    /**
     * Row 2102: an artist missing from the list is not proof enough. The list names an artist by one of its two ids and its pages
     * can move while they are read (the owner's log: 17 follows dropped by one read), so the account is asked about each one and
     * only a signed-in «not subscribed» drops the follow. A channel whose page has no subscribe button cannot answer: that one is
     * dropped when two whole reads in a row miss it. Local state only.
     */
    private suspend fun dropFollowsGoneFromAccount(page: com.music.innertube.pages.LibraryPage, now: LocalDateTime) {
        val listedIds = page.items.filterIsInstance<ArtistItem>().map { it.id }.toSet()
        if (page.continuation != null || listedIds.isEmpty()) return
        val account = AccountPush.accountTag()
        val prefs = livePrefs(context)
        runCatching {
            val missing = ArtistSyncPolicy.followsGoneFromAccount(
                candidates = database.artistsFollowedAndSeenOnAccount(),
                remoteIds = listedIds + loadExistingArtists(listedIds.toList()).values.mapNotNull { it.channelId?.takeIf(String::isNotBlank) },
                readWasComplete = page.continuation == null,
                readStartedAt = now,
            )
            val missingBefore = prefs.getStringSet(LIVE_ARTISTS_MISSING, null).orEmpty()
            val followedToday = loadExistingArtists(missing).filterValues { it.followedByUserAt?.isAfter(now.minusDays(1)) == true }.keys
            val answers = askAccount(missing)
            if (AccountPush.accountTag() != account) return
            if (missing.isEmpty()) prefs.edit().putStringSet(LIVE_ARTISTS_MISSING, emptySet()).apply() else {
                val gone = answers.filter { (id, subscribed) -> subscribed == false || (subscribed == null && id in missingBefore) }.keys
                    // Row 2356: one followed today is dropped only when the read before this one missed it too.
                    .filterNot { it !in missingBefore && it in followedToday }
                // Without the ones dropped now: followed again, they start anew.
                prefs.edit().putStringSet(LIVE_ARTISTS_MISSING, (missing - gone.toSet()).toHashSet()).apply()
                gone.chunked(SQL_IN_CHUNK).forEach { database.clearFollowsGoneFromAccount(it) }
                Timber.i("ARTIST_FOLLOWS_GONE_FROM_ACCOUNT missing=%d count=%d", missing.size, gone.size)
            }
        }.onFailure { if (it is CancellationException) throw it else Timber.w(it, "Could not mirror removed subscriptions") }
    }

    // ---- Row 2102: the account's likes and subscriptions, live -------------------------------------------------

    private val refreshQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var subscriptionsAsked = false
    @Volatile private var lastRefreshAt = 0L
    private val resubscribeAskedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()
    private val artistAskedAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * Owner 2026-12-22: «necesito que las suscripciones, me gusta, no me gusta, todo eso se sincroniza en tiempo real con la cuenta
     * de YouTube». Brings what changed on the account since the last read: when the app comes to the screen, every
     * [AccountLiveSync.EVERY_MS] while it stays there, and when an artist's page disagrees with it. Two small requests; the whole
     * lists are read only when those say something else changed. Quiet: no «Sincronizando…» band. Apart from the library cadence.
     */
    fun refreshAccountState(subscriptionsNow: Boolean = false) {
        if (subscriptionsNow) subscriptionsAsked = true
        else if (android.os.SystemClock.elapsedRealtime() - lastRefreshAt < AccountLiveSync.MIN_GAP_MS && lastRefreshAt > 0L) return
        if (!refreshQueued.compareAndSet(false, true)) return
        syncScope.launch { syncChannel.send(SyncOperation.AccountRefresh) }
    }

    private suspend fun isLiveSyncOn(): Boolean =
        isLoggedIn() && context.isInternetConnected() && context.dataStore.data.first()[iad1tya.echo.music.constants.AccountLiveSyncKey] != false

    /** Row 678: albums, lists and their songs follow the account only where the library download is on and not set to «never». */
    private suspend fun isLibraryPullOn(): Boolean =
        context.isSyncEnabled() && context.dataStore.get(YtmAutoSyncFreqDaysKey, YtmAutoSyncWorker.DEFAULT_FREQ_DAYS) > 0

    private suspend fun executeAccountRefresh() = withContext(Dispatchers.IO) {
        refreshQueued.set(false)
        if (!isLiveSyncOn()) return@withContext
        lastRefreshAt = android.os.SystemClock.elapsedRealtime()
        AccountPush.flush(force = false)
        val asked = subscriptionsAsked
        subscriptionsAsked = false
        singleFlightOp(OP_ARTISTS) { refreshSubscriptions(asked) }
        singleFlightOp(OP_LIKED_SONGS) { refreshLikes() }
        if (!isLibraryPullOn()) return@withContext
        singleFlightOp(OP_LIKED_ALBUMS) { dropAlbumsRemovedOnAccount() }
        singleFlightOp(OP_SAVED_PLAYLISTS) { dropPlaylistsRemovedOnAccount() }
    }

    /**
     * An artist page opened: does the account agree with what Aura shows? The page never writes the follow (row 700): a
     * disagreement only makes the account's own list be read now, and that list decides.
     */
    suspend fun checkArtistOnAccount(artistId: String) {
        val key = ArtistSyncPolicy.channelKey(artistId)
        if (!key.startsWith("UC") || !isLiveSyncOn()) return
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val last = artistAskedAt[key]
        if (last != null && nowMs - last < AccountLiveSync.EVERY_MS) return
        artistAskedAt[key] = nowMs
        val answer = YouTube.channelSubscription(key).getOrNull()?.takeIf { it.signedIn && it.subscribed != null } ?: return
        val shown = database.isAnyArtistFollowed(ArtistSyncPolicy.aliasIds(artistId)).first()
        if (answer.subscribed != shown) refreshAccountState(subscriptionsNow = true)
    }

    private suspend fun refreshSubscriptions(asked: Boolean) {
        val prefs = livePrefs(context)
        val account = AccountPush.accountTag()
        val first = YouTube.library("FEmusic_library_corpus_artists").getOrElse {
            if (it is CancellationException) throw it
            Timber.w("ACCOUNT_LIVE subscriptions failed: %s", privacySafeSummary(it))
            return
        }
        if (AccountPush.accountTag() != account) return
        val now = LocalDateTime.now()
        val listed = first.items.filterIsInstance<ArtistItem>()
        if (listed.isEmpty()) return
        val stored = loadExistingArtists(listed.map { it.id })
        val fresh = listed.filter { stored[it.id]?.followedByUserAt == null || stored[it.id]?.ytmSyncedAt == null }
        if (fresh.isNotEmpty()) {
            insertArtistsPage(fresh, now)
            stampSubscriptions(fresh.map { it.id }.toSet(), now)
        }
        val every = if (asked) AccountLiveSync.FULL_SUBSCRIPTIONS_ASKED_MS else AccountLiveSync.FULL_SUBSCRIPTIONS_MS
        val nowMs = System.currentTimeMillis()
        if (!AccountLiveSync.due(prefs.getLong(LIVE_SUBSCRIPTIONS_AT, 0L), nowMs, every)) {
            // Read too recently: the disagreement an artist's page found is looked at on the next pass.
            if (asked) subscriptionsAsked = true
            return
        }
        val page = Result.success(first).completedStreaming {
            check(AccountPush.accountTag() == account) { "account changed" }
            insertArtistsPage(it, now)
        }.getOrElse {
            if (it is CancellationException) throw it
            return
        }
        if (AccountPush.accountTag() != account) return
        libraryUploadSync.noteAccountRead(AccountReadLists.ARTISTS, page.continuation == null)
        stampSubscriptions(page.items.filterIsInstance<ArtistItem>().map { it.id }.toSet(), now)
        dropFollowsGoneFromAccount(page, now)
        // A read cut short is tried again sooner, never on every pass.
        val readAt = if (page.continuation == null) nowMs else nowMs - AccountLiveSync.FULL_SUBSCRIPTIONS_MS + AccountLiveSync.CUT_READ_RETRY_MS
        prefs.edit().putLong(LIVE_SUBSCRIPTIONS_AT, readAt).apply()
        Timber.i("ACCOUNT_LIVE subscriptions read=%d complete=%b", page.items.size, page.continuation == null)
    }

    private fun likesOnAccount(): Set<String>? =
        likedPrefs(context).getStringSet(LIKED_CONFIRMED_KEY, null)

    private fun saveLikesOnAccount(ids: Set<String>) {
        likedPrefs(context).edit().putStringSet(LIKED_CONFIRMED_KEY, HashSet(ids)).apply()
    }

    /**
     * The likes changed on YouTube since the last read, also while the devices keep the library equal between them (row 536 skips the
     * whole pull there because a list that lags would undo what a device just did; see [AccountLiveSync.changes]).
     */
    private suspend fun refreshLikes() {
        val owned = iad1tya.echo.music.devicesync.DeviceSyncHub.libraryOwnedByDevices
        val before = likesOnAccount()
        val prefs = livePrefs(context)
        val account = AccountPush.accountTag()
        val nowMs = System.currentTimeMillis()
        if (before == null) {
            // Nothing to compare with yet: one whole read, and not again on every pass if it is cut short.
            if (!AccountLiveSync.due(prefs.getLong(LIVE_LIKES_AT, 0L), nowMs, AccountLiveSync.FULL_LIKES_MIN_GAP_MS)) return
            prefs.edit().putLong(LIVE_LIKES_AT, nowMs).apply()
            if (!owned) {
                executeSyncLikedSongs()
                return
            }
        }
        val first = YouTube.playlist("LM").getOrElse {
            if (it is CancellationException) throw it
            Timber.w("ACCOUNT_LIVE likes failed: %s", privacySafeSummary(it))
            return
        }
        if (first.songs.isEmpty()) return
        UnavailableSongs.learnFrom(first.songs)
        val count = AccountLiveSync.countOf(first.playlist.songCountText)
        val firstIds = first.songs.map { it.id }.toSet()
        val known = before.orEmpty()
        val extra = if (prefs.contains(LIVE_LIKES_EXTRA)) prefs.getInt(LIVE_LIKES_EXTRA, 0) else null
        val whole = before == null || AccountLiveSync.needsWholeLikes(
            count = count,
            expected = extra?.let { (known + firstIds).size + it },
            firstPageAllNew = firstIds.none { it in known },
            hasMore = first.songsContinuation != null,
            lastMs = prefs.getLong(LIVE_LIKES_AT, 0L),
            nowMs = nowMs,
        )
        val page = if (whole) Result.success(first).completed(maxRequests = FULL_READ_MAX_PAGES).getOrNull() ?: first else first
        val complete = page.songsContinuation == null
        val ids = page.songs.map { it.id }.toSet()
        // Signed out or switched while reading: this list is not the one of the account in use.
        if (AccountPush.accountTag() != account) return
        if (before == null) {
            // First read next to paired devices: only what changes from here on is the account's.
            if (complete) {
                saveLikesOnAccount(ids)
                prefs.edit().putLong(LIVE_LIKES_AT, nowMs).putInt(LIVE_LIKES_EXTRA, (count ?: ids.size) - ids.size).apply()
            }
            return
        }
        val exact = complete && count == ids.size
        val changes = AccountLiveSync.changes(known, ids, whole = complete, countAgrees = exact)
        val doubtedBefore = prefs.getStringSet(LIVE_LIKES_DOUBT, null).orEmpty()
        val doubted = if (!owned) emptySet() else {
            loadExistingSongs(changes.added.toList()).values.filter { !it.liked && it.id !in doubtedBefore }.mapTo(HashSet()) { it.id }
        }
        prefs.edit().putStringSet(LIVE_LIKES_DOUBT, HashSet(AccountLiveSync.stillInDoubt(doubted, doubtedBefore, ids, complete))).apply()
        val added = page.songs.filter { it.id in changes.added && it.id !in doubted }
        insertLikedSongsPage(added, LocalDateTime.now(), 0)

        val beingRestored = iad1tya.echo.music.dislike.DislikeStoreEntryPoint.get(context).songsBeingRestored()
        val gone = AccountLiveSync.goneLikes(
            missing = changes.removed,
            missingBefore = prefs.getStringSet(LIVE_LIKES_MISSING, null).orEmpty(),
            countAgrees = exact || (extra != null && count == ids.size + extra),
        )
        val waiting = changes.removed - gone
        val unliked = loadExistingSongs(gone.toList()).values.filter {
            it.liked && !it.isLocal && it.id !in beingRestored &&
                AccountPush.currentSongRatingOp(it.id) != AccountPushPolicy.Op.SONG_LIKE
        }
        batchUpdateSongs(unliked.map { it.copy(liked = false, likedDate = null) })

        // A whole list that looks cut (half the likes gone at once) is not taken as the new reference.
        val trusted = exact || complete && AccountLibraryReconcile.remoteListSafeToDropMissing(ids.size, known.size.coerceAtLeast(1))
        if (trusted) {
            saveLikesOnAccount(ids - doubted + waiting)
            prefs.edit().putLong(LIVE_LIKES_AT, nowMs).putStringSet(LIVE_LIKES_MISSING, HashSet(waiting)).apply {
                // Only once nothing waits: the count that does not fit is what makes the list be read whole again.
                if (waiting.isEmpty()) putInt(LIVE_LIKES_EXTRA, (count ?: ids.size) - ids.size)
            }.apply()
        } else {
            if (added.isNotEmpty()) saveLikesOnAccount(known + added.map { it.id })
            if (whole) prefs.edit().putLong(LIVE_LIKES_AT, nowMs).apply()
        }
        if (added.isNotEmpty() || unliked.isNotEmpty()) {
            runCatching { iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("likes") }
            Timber.i("ACCOUNT_LIVE likes added=%d removed=%d whole=%b", added.size, unliked.size, complete)
        }
    }

    // ---- Row 2103: what the user removes on YouTube leaves Aura too --------------------------------------------

    /** See [AccountLiveSync.removals]; [now] is a WHOLE read of the list [name]. */
    private suspend fun removedOnAccount(name: String, now: Set<String>): Set<String> {
        val prefs = livePrefs(context)
        val result = AccountLiveSync.removals(
            seen = prefs.getStringSet(name + "_seen", null),
            missingBefore = prefs.getStringSet(name + "_missing", null).orEmpty(),
            now = now,
        )
        prefs.edit().putLong(name + "_at", System.currentTimeMillis())
            .putStringSet(name + "_seen", HashSet(result.seen))
            .putStringSet(name + "_missing", HashSet(result.waiting))
            .apply()
        return result.gone
    }

    /** Gone from the account but left here for now (saved a moment ago): looked at again on the next read, not forgotten. */
    private fun lookAgain(name: String, ids: Collection<String>) {
        if (ids.isEmpty()) return
        val prefs = livePrefs(context)
        prefs.edit()
            .putStringSet(name + "_seen", HashSet(prefs.getStringSet(name + "_seen", null).orEmpty() + ids))
            .putStringSet(name + "_missing", HashSet(prefs.getStringSet(name + "_missing", null).orEmpty() + ids))
            .apply()
    }

    /** The whole list [browseId] on the account, when it is time to look; null = not now, or it could not be read to the end. */
    private suspend fun savedOnAccount(name: String, browseId: String): Set<String>? {
        val prefs = livePrefs(context)
        val every = if (prefs.getStringSet(name + "_missing", null).isNullOrEmpty()) AccountLiveSync.FULL_SUBSCRIPTIONS_MS else AccountLiveSync.SECOND_LOOK_MS
        if (!AccountLiveSync.due(prefs.getLong(name + "_at", 0L), System.currentTimeMillis(), every)) return null
        val account = AccountPush.accountTag()
        val page = YouTube.library(browseId).completed(maxRequests = FULL_READ_MAX_PAGES).getOrElse {
            if (it is CancellationException) throw it
            return null
        }
        if (AccountPush.accountTag() != account) return null
        if (page.continuation != null) {
            // Cut short: no proof of anything, and not tried again on every pass.
            prefs.edit().putLong(name + "_at", System.currentTimeMillis()).apply()
            return null
        }
        val ids = page.items.map { it.id }.toSet()
        if (name == LIVE_ALBUMS) noteLostAlbums(ids) else if (name == LIVE_PLAYLISTS) noteLostPlaylists(ids)
        return ids
    }

    /** Saved in Aura too recently for the account's list to be believed about it. */
    private fun justSaved(at: LocalDateTime?): Boolean = at != null && at.isAfter(LocalDateTime.now().minusHours(1))

    private suspend fun dropAlbumsRemovedOnAccount() {
        val gone = removedOnAccount(LIVE_ALBUMS, savedOnAccount(LIVE_ALBUMS, "FEmusic_liked_albums") ?: return)
        if (gone.isEmpty()) return
        val (albums, recent) = database.albumsLikedByNameAsc().first().map { it.album }.filter { it.id in gone && !it.isLocal }.partition {
            !justSaved(it.bookmarkedAt) && AccountPush.currentPlaylistOp(it.playlistId ?: it.id) != AccountPushPolicy.Op.PLAYLIST_SAVE
        }
        lookAgain(LIVE_ALBUMS, recent.map { it.id })
        // Only this column: the rows were read before, and something else may have changed since (row 716).
        albums.forEach { database.syncSetAlbumSaved(it.id, null) }
        if (albums.isNotEmpty()) runCatching { iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("albums") }
        Timber.i("ACCOUNT_LIVE albums removed on the account=%d here=%d", gone.size, albums.size)
    }

    private suspend fun dropPlaylistsRemovedOnAccount() {
        val gone = removedOnAccount(LIVE_PLAYLISTS, savedOnAccount(LIVE_PLAYLISTS, "FEmusic_liked_playlists") ?: return)
        // A Spotify mirror follows Spotify, not its copy on the account.
        val (lists, recent) = gone.flatMap { database.playlistsByBrowseIdBlocking(it) }.map { it.playlist }
            .filter { it.bookmarkedAt != null && !isSpotifyMirror(it.id) }.partition {
            !justSaved(it.bookmarkedAt) &&
                AccountPush.currentPlaylistOp(it.browseId.orEmpty()) != AccountPushPolicy.Op.PLAYLIST_SAVE
        }
        lookAgain(LIVE_PLAYLISTS, recent.mapNotNull { it.browseId })
        lists.forEach {
            database.delete(it)
            PlaylistLocalRemovals.forgetList(context, it.id)
        }
        if (lists.isNotEmpty()) runCatching { iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists") }
        if (gone.isNotEmpty()) Timber.i("ACCOUNT_LIVE lists removed on the account=%d here=%d", gone.size, lists.size)
    }

    /**
     * A list opened while the devices own the library (row 536: its content is not pulled then). Only the songs the user took out
     * on YouTube: the ones that carry YouTube's entry id, so the account had them, and that a whole read no longer has.
     */
    private suspend fun dropSongsRemovedOnAccount(browseId: String, playlistId: String) = withContext(Dispatchers.IO) {
        if (isSpotifyMirror(playlistId) || !isLiveSyncOn() || !isLibraryPullOn()) return@withContext
        val stampBefore = database.playlist(playlistId).first()?.playlist?.lastUpdateTime
        val page = YouTube.playlist(browseId).completed(maxRequests = FULL_READ_MAX_PAGES).getOrNull() ?: return@withContext
        if (page.songsContinuation != null) return@withContext
        val remote = page.songs.groupBy { it.id }
        val rows = database.playlistSongs(playlistId).first().map { it.map }
        val gone = rows.filter { it.setVideoId != null && it.songId !in remote }
        val countAgrees = AccountLiveSync.countOf(page.playlist.songCountText) == page.songs.size
        accountLost()?.note(LOST_SONGS + browseId, rows.map { it.songId }, removedOnDevices().run { membersOf(browseId) + membersOf(playlistId) }, remote.keys, sure = countAgrees)
        if (gone.isNotEmpty() && (countAgrees || (page.songs.isNotEmpty() && page.songs.size * 2 >= rows.size)) &&
            !PlaylistSyncGuard.standDown(
                localEmpty = rows.isEmpty(),
                editedBeforeFetch = stampBefore,
                editedNow = database.playlist(playlistId).first()?.playlist?.lastUpdateTime,
                now = LocalDateTime.now(),
            )
        ) {
            database.withTransaction {
                // From the end, so the positions still to be used do not move.
                gone.sortedByDescending { it.position }.forEach {
                    move(playlistId, it.position, Int.MAX_VALUE)
                    delete(it.copy(position = Int.MAX_VALUE))
                }
            }
            runCatching { iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists") }
            Timber.i("ACCOUNT_LIVE list songs removed on the account=%d", gone.size)
        }
        // The entry ids other rows lack, so a later removal is recognised too: only where the song is once on both sides.
        val single = rows.groupBy { it.songId }.filterValues { it.size == 1 }
        val fill = rows.filter { it.setVideoId == null && it.songId in single }
            .mapNotNull { row -> remote[row.songId]?.singleOrNull()?.setVideoId?.let { row.id to it } }
        if (fill.isNotEmpty()) database.withTransaction { fill.forEach { (id, entry) -> setPlaylistEntryId(id, entry) } }
    }

    /**
     * Fill missing artist cover photos. Many followed artists (especially those that came in only via
     * synced songs) have no image, so "your artists" shows blanks. Fetch each one's picture from its
     * artist page and store it. BOUNDED (max [MAX_ARTIST_IMAGE_FETCH] per run) and throttled so it never
     * hammers the network/API; re-running the sync fills more. Runs inside the background sync worker.
     */
    private suspend fun fillMissingArtistImages() = withContext(Dispatchers.IO) {
        if (!isLoggedIn()) return@withContext
        val missing = runCatching { database.bookmarkedArtistsMissingImage(MAX_ARTIST_IMAGE_FETCH) }
            .getOrNull().orEmpty()
        if (missing.isEmpty()) return@withContext
        // Was a plain serial `for` loop — one full artist-page fetch, THEN a 150ms sleep, THEN the
        // next artist — so an account with many followed-but-imageless artists (common: artists that
        // only entered the library via a synced song, per the class doc above) could sit blank for a
        // long stretch. Same bounded-concurrency treatment as the channelId backfill above, and for
        // the same reason: full unbounded parallelism risks looking like automated traffic to
        // YouTube's bot detection, so this stays a small fixed-size batch rather than one at a time OR
        // all at once.
        var filled = 0
        coroutineScope {
            val fetchSemaphore = Semaphore(ARTIST_NETWORK_LOOKUP_CONCURRENCY)
            missing.filterNot { it.isLocal || it.id.isBlank() }
                .map { a ->
                    async {
                        fetchSemaphore.withPermit {
                            try {
                                val thumb = YouTube.artist(a.id).getOrNull()?.artist?.thumbnail
                                if (!thumb.isNullOrBlank() && thumb != a.thumbnailUrl) {
                                    database.update(a.copy(thumbnailUrl = thumb))
                                    true
                                } else false
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                Timber.e(e, "Failed to fetch artist image")
                                false
                            }
                        }
                    }
                }
                .awaitAll()
                .let { results -> filled = results.count { it } }
        }
        Timber.d("Filled $filled missing artist images (of ${missing.size} checked)")
    }

    private suspend fun executeSyncSavedPlaylists() = withContext(Dispatchers.IO) {
        if (libraryOwnedByDevices("savedPlaylists")) return@withContext
        if (!isLoggedIn()) {
            Timber.w("Skipping syncSavedPlaylists - user not logged in")
            return@withContext
        }

        updateState { copy(playlists = SyncStatus.Syncing, currentOperation = "Syncing saved playlists") }

        // HALLAZGO-028: stream each page as it arrives — every playlist row is created/refreshed
        // and its own content sync starts while the rest of the playlist list is still
        // downloading (syncSavedPlaylistsPage).
        // Additive only: don't un-bookmark local saved playlists that are missing from this
        // remote page (it can be incomplete). Same reasoning as the liked songs/albums syncs.
        // (The old whole-library read that used to live here is gone: rows are now looked up
        // per browseId inside the loop, which is also what makes a removed playlist stay
        // removed. Keeping the unused query cost a COUNT subquery + thumbnail relation over
        // EVERY playlist on every sync.)
        val suppressedIds = runCatching {
            context.dataStore.get(SuppressedPlaylistIdsKey, "").split(',').filter { it.isNotBlank() }.toSet()
        }.getOrDefault(emptySet())

        withRetry {
            YouTube.library("FEmusic_liked_playlists").completedStreaming { items ->
                syncSavedPlaylistsPage(items, suppressedIds)
            }
        }.onSuccess { result ->
            result.onSuccess { page ->
                try {
                    val remotePlaylists = page.items.filterIsInstance<PlaylistItem>()
                        .filterNot { it.id == "LM" || it.id == "SE" }
                    libraryUploadSync.noteAccountRead(AccountReadLists.PLAYLISTS, page.continuation == null)
                    if (page.continuation == null) noteLostPlaylists(remotePlaylists.map { it.id }.toSet())

                    updateState { copy(playlists = SyncStatus.Completed) }
                    Timber.d("Synced ${remotePlaylists.size} saved playlists")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing saved playlists")
                    updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "syncSavedPlaylists: Failed to fetch playlists from YouTube") // Row 2255
                updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
            }
        }.onFailure { e ->
            Timber.e(e, "Failed to sync saved playlists after retries")
            updateState { copy(playlists = SyncStatus.Error(e.message ?: "Unknown error")) }
        }
    }

    private suspend fun executeSyncAutoSyncPlaylists() = withContext(Dispatchers.IO) {
        if (libraryOwnedByDevices("autoSyncPlaylists")) return@withContext
        if (!isLoggedIn()) {
            Timber.w("Skipping syncAutoSyncPlaylists - user not logged in")
            return@withContext
        }

        try {
            val autoSyncPlaylists = database.playlistsByNameAsc().first()
                .filter { it.playlist.isAutoSync && it.playlist.browseId != null && !isSpotifyMirror(it.playlist.id) }

            Timber.d("syncAutoSyncPlaylists: Found ${autoSyncPlaylists.size} playlists to sync")

            autoSyncPlaylists.forEach { playlist ->
                try {
                    executeSyncPlaylist(playlist.playlist.browseId!!, playlist.playlist.id)
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "SYNC_PLAYLIST failed (auto-sync playlist)")
                }
            }
        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
            Timber.e(e, "Error syncing auto-sync playlists")
        }
    }

    /**
     * Fila #317 (dueño, 2026-09-28): "las playlists que sincroniza de Spotify las sincroniza, pero luego
     * las reemplaza con el contenido anterior". A Spotify mirror (id `SPOTIFY_…`, see
     * SpotifyImportRepository.mirrorPlaylist) that the library uploader linked to a YouTube playlist is
     * refreshed from SPOTIFY; its YouTube copy is a downstream mirror, never the source.
     */
    private fun isSpotifyMirror(playlistId: String) = playlistId.startsWith("SPOTIFY_")

    private suspend fun executeSyncPlaylist(browseId: String, playlistId: String) = withContext(Dispatchers.IO) {
        // Auto / scheduled sync never calls executeClearAllSyncedContent — only explicit logout reset does.
        Timber.d("syncPlaylist: Starting sync for browseId=$browseId, playlistId=$playlistId")
        // Row 343: the local edit stamp BEFORE the fetch — compared again before the rebuild, so a removal
        // made while the remote copy was downloading is not overwritten by that (stale) copy.
        val editStampBeforeFetch = database.playlist(playlistId).first()?.playlist?.lastUpdateTime

        withRetry {
            YouTube.playlist(browseId).completed(maxRequests = FULL_READ_MAX_PAGES)
        }.onSuccess { result ->
            result.onSuccess { page ->
                // Owner 2026-10-06: learn greyed-out songs (hidden/never queued; the playlist rows stay).
                UnavailableSongs.learnFrom(page.songs)
                // Fila #317 — last line of defence for every other caller (single-playlist op, manual
                // "Sincronizar ahora"): never rebuild a Spotify mirror from its YouTube copy.
                if (isSpotifyMirror(playlistId)) {
                    Timber.d("syncPlaylist: Spotify mirror — Spotify is the source; YouTube copy not pulled down")
                    return@onSuccess
                }
                try {
                    val fetched = page.songs.map(SongItem::toMediaMetadata)
                    Timber.d("syncPlaylist: Fetched ${fetched.size} songs from remote")

                    // Row 2103: YouTube's own count of the list agrees with what was read, so a list the user emptied or cut
                    // to less than half there is believed.
                    val countAgrees = AccountLiveSync.countOf(page.playlist.songCountText) == fetched.size

                    if (fetched.isEmpty() && !countAgrees) {
                        // Do NOT clear the local playlist here. A successful-but-empty response is almost
                        // always a transient/anomalous fetch, and wiping the local copy permanently loses
                        // the user's songs. Leave the local playlist untouched.
                        Timber.w("syncPlaylist: Remote playlist returned empty; leaving local playlist intact")
                        return@onSuccess
                    }

                    // Row 840: the rebuild below replaces the local rows, so it needs the WHOLE remote list. A read cut
                    // short (`songsContinuation != null`) leaves the local playlist as it is until a read reaches the end.
                    if (page.songsContinuation != null) {
                        Timber.w("syncPlaylist: remote list incomplete (%d read); leaving local playlist intact", fetched.size)
                        return@onSuccess
                    }

                    val localRows = database.playlistSongs(playlistId).first()
                        .sortedBy { it.map.position }
                    val localIds = localRows.map { it.song.id }
                    // Row 1440 (owner 2026-12-16): songs removed «Solo de Aura» stay out of the local list while the account
                    // copy keeps them; one the local list has again is no longer hidden. Row 1441: matched by entry id when
                    // known (one of two copies), and forgotten here once the account copy (read in full above) no longer has it.
                    val hiddenLocally = PlaylistLocalRemovals.reconcile(
                        context,
                        playlistId,
                        localRows.map { it.song.id to it.map.setVideoId },
                        fetched.map { it.id to it.setVideoId },
                    )
                    // Row 2113: and the songs another device took out of the list, which this account was never told about (row 835).
                    // Never one the list has here, nor one the account had lost and has again: that one was added again on YouTube.
                    val removed = removedOnDevices()
                    val again = accountLost()?.note(LOST_SONGS + browseId, localIds, removed.membersOf(browseId) + removed.membersOf(playlistId), fetched.map { it.id }.toSet(), sure = countAgrees).orEmpty()
                    val songs = fetched.filterNot {
                        PlaylistLocalRemovals.isHidden(hiddenLocally, it.id, it.setVideoId) ||
                            (it.id !in again && it.id !in localIds && (removed.member(browseId, it.id) || removed.member(playlistId, it.id)))
                    }
                    val remoteIds = songs.map { it.id }

                    if (remoteIds == localIds) {
                        // Row 343: rows added from the app carry no setVideoId (YouTube's id of that entry),
                        // and without it a later removal cannot reach YouTube. Same songs in the same order,
                        // so position i here IS remote entry i: fill the gaps, no extra request.
                        val backfill = PlaylistSyncGuard.setVideoIdBackfill(
                            localRows.map { it.map.setVideoId },
                            songs.map { it.setVideoId },
                        )
                        if (backfill.isNotEmpty()) {
                            database.withTransaction {
                                backfill.forEach { (i, setVideoId) ->
                                    database.update(localRows[i].map.copy(setVideoId = setVideoId))
                                }
                            }
                            Timber.i("syncPlaylist: filled %d missing entry ids", backfill.size)
                        }
                        Timber.d("syncPlaylist: Local and remote are in sync, no changes needed")
                        return@onSuccess
                    }

                    // Row 343 (owner: "lo elimino y al segundo vuelve a aparecer"): never rebuild from the
                    // remote copy right after a local edit — the removal is still on its way to YouTube (or
                    // was made while this copy downloaded). The next sync reconciles once YouTube has it.
                    if (PlaylistSyncGuard.standDown(
                            localEmpty = localIds.isEmpty(),
                            editedBeforeFetch = editStampBeforeFetch,
                            editedNow = database.playlist(playlistId).first()?.playlist?.lastUpdateTime,
                            now = LocalDateTime.now(),
                        )
                    ) {
                        Timber.i("syncPlaylist: local edit in progress; rebuild skipped this round")
                        return@onSuccess
                    }

                    // Guard against a truncated/partial remote page wiping the playlist: if the remote came back
                    // MATERIALLY smaller than the local copy, treat it as a transient bad fetch and skip the
                    // destructive clear-and-replace (same spirit as the empty-response guard above). Real
                    // shrinks of <50% still sync on a later run when the full page returns.
                    if (localIds.isNotEmpty() && remoteIds.size < localIds.size / 2 && !countAgrees) {
                        Timber.w("syncPlaylist: remote (${remoteIds.size}) << local (${localIds.size}); skipping to avoid truncating the playlist")
                        return@onSuccess
                    }

                    Timber.d("syncPlaylist: Updating local playlist (remote: ${remoteIds.size}, local: ${localIds.size})")

                    // Row 511 (owner 2026-10-29: «que la sincronización guarde solo los cambios que hice canción por canción, no
                    // que reemplace las listas»): a song the USER added in the app that YouTube does not have yet (no entry id:
                    // it was never matched with a remote entry) is that user's change, still on its way. The rebuild below used
                    // to drop it — a failed push, an offline add — and the song silently vanished. It now stays at the end of
                    // the list and is sent to YouTube again. Rows that DO carry an entry id and are gone remotely were removed
                    // elsewhere: those follow the account, as before.
                    val remoteIdSet = remoteIds.toHashSet()
                    val pendingAdds = localRows.filter { it.map.setVideoId == null && it.song.id !in remoteIdSet }
                    // Load the songs that already exist ONCE (no per-row `song(id)` + `getSongByIdBlocking`
                    // reads inside the transaction). This whole playlist rebuild is already one transaction,
                    // so Room still emits a single time — the win here is dropping the N+1 reads.
                    val existing = loadExistingSongs(remoteIds)
                    database.withTransaction {
                        database.clearPlaylist(playlistId)
                        songs.forEachIndexed { idx, song ->
                            // Row 834: a song of a playlist is not a song saved to the library. Stamping `inLibrary` here put
                            // every song of every saved playlist in Library ▸ Songs, and the library pass then added them to the
                            // account's library one by one.
                            if (existing[song.id] == null) database.insert(song)
                            database.insert(
                                PlaylistSongMap(
                                    songId = song.id,
                                    playlistId = playlistId,
                                    position = idx,
                                    setVideoId = song.setVideoId
                                )
                            )
                        }
                        pendingAdds.forEachIndexed { k, row ->
                            database.insert(
                                PlaylistSongMap(
                                    songId = row.song.id,
                                    playlistId = playlistId,
                                    position = songs.size + k,
                                    setVideoId = null,
                                )
                            )
                        }
                    }
                    if (again.isNotEmpty()) accountLost()?.back(LOST_SONGS + browseId, remoteIds)
                    if (pendingAdds.isNotEmpty()) {
                        var pushed = 0
                        pendingAdds.forEach { row ->
                            YouTube.addToPlaylist(browseId, row.song.id).onSuccess { pushed++ }.onFailure { e ->
                                if (e is CancellationException) throw e
                            }
                        }
                        Timber.i("syncPlaylist: kept %d local-only additions, re-sent %d to YouTube", pendingAdds.size, pushed)
                    }
                    Timber.d("syncPlaylist: Successfully synced playlist")
                } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                    Timber.e(e, "Error processing playlist sync")
                }
            }.onFailure { e ->
                if (e !is CancellationException) Timber.e(e, "syncPlaylist: Failed to fetch playlist from YouTube") // Row 2255
            }
        }.onFailure { e ->
            Timber.e(e, "syncPlaylist: Failed after retries")
        }
    }

    private suspend fun executeCleanupDuplicatePlaylists() = withContext(Dispatchers.IO) {
        try {
            // Read EVERY row per browseId, not the Library-filtered list: the duplicates this repairs
            // were created precisely because an un-bookmarked row was invisible to that query, so the
            // old version of this cleanup could not see the pair it was meant to merge.
            val bookmarked = database.playlistsByNameAsc().first()
            val browseIds = bookmarked.mapNotNull { it.playlist.browseId }.distinct()
            val browseIdGroups = browseIds.associateWith { database.playlistsByBrowseIdBlocking(it) }

            for ((browseId, playlists) in browseIdGroups) {
                if (playlists.size > 1) {
                    Timber.w("Found ${playlists.size} duplicate playlists for one browseId")
                    // Keep the row the REST OF THE APP resolves — same order as playlistByBrowseId
                    // (saved first, then oldest). Picking by song count instead would delete the row the
                    // user actually sees, and its id is referenced elsewhere as "PL:<id>" (Speed Dial
                    // pins, widget targets, the enhanced-shuffle memory), leaving those dangling.
                    // The survivor's songs are refilled by the sync; a tombstone's are expendable.
                    // EXACTLY what playlistByBrowseId resolves: bookmarked first, then lowest rowId.
                    // playlistsByBrowseIdBlocking is already ORDER BY rowId, so "first bookmarked, else
                    // first" reproduces it. Tie-breaking on the TEXT id instead would disagree with rowId
                    // about half the time and delete the row the app actually shows.
                    val toKeep = playlists.firstOrNull { it.playlist.bookmarkedAt != null }
                        ?: playlists.first()

                    playlists.filter { it.id != toKeep.id }.forEach { duplicate ->
                        try {
                            Timber.d("Removing duplicate playlist: ${duplicate.playlist.name} (${duplicate.id})")
                            // clearPlaylist is redundant (playlist_song_map has onDelete = CASCADE) but
                            // harmless; the delete is what matters and it is a single statement, so no
                            // half-state is possible here.
                            database.delete(duplicate.playlist)
                        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
                            Timber.e(e, "Failed to remove duplicate playlist: ${duplicate.id}")
                        }
                    }
                }
            }
        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
            Timber.e(e, "Error cleaning up duplicate playlists")
        }
    }

    private suspend fun executeClearAllSyncedContent() = withContext(Dispatchers.IO) {
        Timber.d("clearAllSyncedContent: Starting cleanup")

        updateState { copy(overallStatus = SyncStatus.Syncing, currentOperation = "Clearing synced content") }

        try {
            database.withTransaction {
                // Bulk SQL UPDATEs — no longer load the entire library into memory and update row-by-row
                // (that was an OOM/multi-second-ANR risk on a 15-20k-song restored library).
                database.clearAllLikedSongs()
                database.clearAllLibrarySongs()
                database.clearAllLikedAlbums()
                database.clearAllBookmarkedArtists()
                database.clearAllUploadedSongs()
                database.clearAllUploadedAlbums()

                // Playlists are few; clear each synced playlist's song-map then delete the playlist row.
                // Includes TOMBSTONES (rows kept with bookmarkedAt = null so the sync won't resurrect a
                // playlist the user removed): a Library-filtered read would leave them behind, holding
                // their whole song map forever AND making the sync skip those playlists for good — after
                // a full reset the account's playlists must be able to come back.
                // Reads EVERY row with a browseId, tombstones included. Seeding this from a Library query
                // could not see a browseId whose only row is a tombstone — the normal state after the
                // user removes a synced playlist — so those rows survived the reset with their whole
                // song map AND kept the sync skipping those playlists for good.
                database.playlistsWithBrowseIdBlocking().forEach {
                    database.delete(it.playlist)  // playlist_song_map cascades
                }
            }

            
            context.dataStore.edit { settings ->
                settings[LastFullSyncKey] = LocalDateTime.now().toEpochSecond(ZoneOffset.UTC)
            }

            updateState { copy(overallStatus = SyncStatus.Completed, currentOperation = "") }
            Timber.d("clearAllSyncedContent: Cleanup completed successfully")
        } catch (e: Exception) {
                            // Never swallow coroutine cancellation: doing so let the sync loop keep
                            // running after its job was cancelled, blasting through every song and
                            // flooding logs / pegging the CPU (made playback fail right after a restore).
                            if (e is CancellationException) throw e
            Timber.e(e, "clearAllSyncedContent: Error during cleanup")
            updateState { copy(overallStatus = SyncStatus.Error(e.message ?: "Unknown error"), currentOperation = "") }
        }
    }
}
