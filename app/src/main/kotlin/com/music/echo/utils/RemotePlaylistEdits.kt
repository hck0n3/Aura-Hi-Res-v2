package iad1tya.echo.music.utils

import android.content.Context
import android.widget.Toast
import com.music.innertube.YouTube
import com.music.innertube.utils.completed
import iad1tya.echo.music.R
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.time.LocalDateTime

/**
 * Quitar canciones de una playlist sincronizada con YouTube — EN YOUTUBE también.
 *
 * 🔴 Dueño (2026-10-07, fila 343): *"cuando elimino algo de las listas de reproducción que está
 * sincronizada en YouTube lo elimino y al segundo vuelve a aparecer"*.
 *
 * ## Por qué volvía
 * YouTube solo borra una entrada de una playlist si recibe su `setVideoId` (el id de ESA entrada, no el
 * de la canción). Las dos pantallas de playlist lo buscaban en la tabla `set_video_id`, que nada en la app
 * rellena nunca: la búsqueda devolvía siempre null, la llamada a YouTube no se hacía y nada lo registraba.
 * La canción se borraba solo en el móvil; la siguiente sincronización (que corre al abrir la playlist) veía
 * que YouTube aún la tenía y la volvía a poner. La selección múltiple ni siquiera intentaba avisar a YouTube,
 * y las canciones añadidas desde la app no guardaban su `setVideoId`, así que el menú de canción también se
 * saltaba la llamada.
 *
 * ## La regla
 * Todo borrado pasa por [removeInBackground]: usa el `setVideoId` guardado en la fila
 * ([PlaylistSongMap.setVideoId], que la sincronización sí rellena) y, si falta, lo resuelve con UNA lectura
 * de la playlist en YouTube ([resolveSetVideoIds]). Además marca la playlist como editada
 * (`lastUpdateTime`), que es lo que la sincronización en curso mira para no pisar el borrado
 * ([SyncUtils] — `editedDuringFetch`).
 *
 * Corre en su propio ámbito: cerrar el menú o salir de la pantalla no cancela la llamada a YouTube.
 * El registro solo lleva recuentos — ni ids ni títulos (AGENTS regla 4).
 */
object RemotePlaylistEdits {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One remote edit at a time, in the order they were asked: an "Undo" right after a removal must reach
    // YouTube AFTER that removal, never before it.
    private val order = Mutex()

    /**
     * Pura: el `setVideoId` de cada entrada a borrar ([toRemove] = pares songId → setVideoId local), en
     * el mismo orden. El local gana; si falta, se toma una entrada de la copia remota ([remote], pares
     * songId → setVideoId en su orden) de la misma canción que no esté ya usada por otra fila — así una
     * canción repetida en la playlist no borra dos veces la misma entrada.
     */
    fun resolveSetVideoIds(
        toRemove: List<Pair<String, String?>>,
        remote: List<Pair<String, String?>>,
    ): List<String?> {
        val used = toRemove.mapNotNull { it.second }.toMutableSet()
        return toRemove.map { (songId, local) ->
            local ?: remote.firstOrNull { (id, svid) -> id == songId && svid != null && svid !in used }
                ?.second
                ?.also { used += it }
        }
    }

    /**
     * Pure (row 1442): the rows of [asked] as they are NOW in the list ([current], its rows). A sync rebuild while the
     * question was open re-inserts every row with a new id and position, so the answer must not act on the old ones. A row
     * is kept when its id still holds the same entry; otherwise the same entry (same song and entry id) is looked up, or,
     * with no entry id, a copy of the same song not taken yet. One no longer in the list is dropped.
     */
    fun currentRows(asked: List<PlaylistSongMap>, current: List<PlaylistSongMap>): List<PlaylistSongMap> {
        val used = HashSet<Int>()
        fun sameEntry(a: PlaylistSongMap, c: PlaylistSongMap) =
            c.songId == a.songId && (a.setVideoId == null || c.setVideoId == a.setVideoId)
        return asked.mapNotNull { a ->
            val match = current.firstOrNull { it.id == a.id && it.id !in used && sameEntry(a, it) }
                ?: current.firstOrNull { it.id !in used && sameEntry(a, it) }
            match?.also { used += it.id }
        }
    }

    /** What removing songs from a list does with its account copy (owner 2026-12-16, row 1440). */
    enum class SongRemoval {
        /** Aura only: no account copy, or one this session may not or cannot change. */
        APP_ONLY,

        /** The user's own list on the signed-in account: ask «¿también de tu cuenta de Google?». */
        ASK,

        /** Aura's own copy of a Spotify list: the upload pass keeps it equal to the app anyway (row 833), so no question. */
        ACCOUNT,
    }

    /**
     * Pure. [accountWritesAllowed] = signed in and not the guest profile. A list someone else owns cannot be edited on the
     * account, so it is never asked about: the song leaves Aura only (and stays out, [PlaylistLocalRemovals]).
     */
    fun songRemoval(playlist: PlaylistEntity?, accountWritesAllowed: Boolean): SongRemoval = when {
        playlist == null || playlist.browseId == null -> SongRemoval.APP_ONLY
        !accountWritesAllowed -> SongRemoval.APP_ONLY
        playlist.id.startsWith("SPOTIFY_") -> SongRemoval.ACCOUNT
        !playlist.isEditable -> SongRemoval.APP_ONLY
        else -> SongRemoval.ASK
    }

    /**
     * Borra [maps] (filas de UNA playlist local) en YouTube si esa playlist está sincronizada, sin
     * bloquear a quien llama. Llama a esto JUNTO al borrado local, no en su lugar.
     * [alsoOnAccount] = false («Solo de Aura», row 1440): the account is not touched and the songs are kept out of the
     * next sync ([PlaylistLocalRemovals]). With [context], a removal the account did not complete is said in a toast, and
     * the songs it did not remove are kept out of the next sync too (row 1441): they already left Aura.
     */
    fun removeInBackground(
        database: MusicDatabase,
        maps: List<PlaylistSongMap>,
        alsoOnAccount: Boolean = true,
        context: Context? = null,
    ) {
        val localPlaylistId = maps.firstOrNull()?.playlistId ?: return
        val appContext = context?.applicationContext
        scope.launch {
            var accountAsked = false
            var accountList: String? = null
            try {
                val playlist = database.playlist(localPlaylistId).first()?.playlist ?: return@launch
                // Stamp FIRST, before any network: a sync whose fetch is already in flight sees the edit and
                // stands down instead of rebuilding the playlist from a remote copy that still has the song.
                database.update(playlist.copy(lastUpdateTime = LocalDateTime.now()))
                val browseId = playlist.browseId ?: return@launch
                // Row 1440: «Solo de Aura», and the guest profile never writes to an account.
                if (!alsoOnAccount || GuestProfile.active) {
                    appContext?.let { PlaylistLocalRemovals.add(it, localPlaylistId, maps.map { m -> PlaylistLocalRemovals.entry(m.songId, m.setVideoId) }) }
                    Timber.i("PLAYLIST_REMOTE_remove app only: count=%d", maps.size)
                    return@launch
                }
                accountAsked = true
                accountList = browseId
                // Row 2103: written down before the first request, so an app closed halfway neither forgets the rest nor brings it back.
                val asked = maps.map { m -> PlaylistLocalRemovals.entry(m.songId, m.setVideoId) }
                appContext?.let { PlaylistLocalRemovals.add(it, localPlaylistId, asked) }
                AccountPush.queueInOrder(asked.distinct().map { AccountPushPolicy.Op.PLAYLIST_SONG_REMOVE to pushId(browseId, it) })
                val notRemoved = order.withLock { remove(browseId, maps) }
                if (notRemoved.isNotEmpty() && appContext != null) {
                    // Row 1441: the song left Aura but not the account; without this the next sync put it back.
                    PlaylistLocalRemovals.add(appContext, localPlaylistId, notRemoved)
                    retryLater(browseId, notRemoved)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, appContext.getString(R.string.remove_from_account_failed), Toast.LENGTH_LONG).show()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("PLAYLIST_REMOTE_remove failed: %s", privacySafeSummary(e))
                if (accountAsked && appContext != null) {
                    // Row 1441: none of them is known to have left the account; keep them all out of the next sync.
                    PlaylistLocalRemovals.add(appContext, localPlaylistId, maps.map { m -> PlaylistLocalRemovals.entry(m.songId, m.setVideoId) })
                    accountList?.let { retryLater(it, maps.map { m -> PlaylistLocalRemovals.entry(m.songId, m.setVideoId) }) }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(appContext, appContext.getString(R.string.remove_from_account_failed), Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    /** Row 2103: what the account did not remove is asked again until it does ([AccountPush]), not only hidden here. */
    private fun retryLater(browseId: String, entries: List<String>) = AccountPush.submitAll(
        AccountPushPolicy.Op.PLAYLIST_SONG_REMOVE,
        entries.map { pushId(browseId, it) },
    )

    private fun pushId(browseId: String, entry: String): String =
        PlaylistLocalRemovals.split(entry).let { (songId, setVideoId) -> AccountPush.playlistSongId(browseId, songId, setVideoId) }

    /**
     * "Deshacer" of a removal (row 345): the local row is restored by the caller; this puts the song back in
     * the YouTube copy too, so the next sync does not take it out again. YouTube appends it at the end; the
     * new entry's setVideoId is filled by the next sync ([PlaylistSyncGuard.setVideoIdBackfill]).
     */
    fun restoreInBackground(database: MusicDatabase, map: PlaylistSongMap, context: Context? = null) {
        val appContext = context?.applicationContext
        scope.launch {
            try {
                val playlist = database.playlist(map.playlistId).first()?.playlist ?: return@launch
                database.update(playlist.copy(lastUpdateTime = LocalDateTime.now()))
                val browseId = playlist.browseId ?: return@launch
                order.withLock {
                    val stillThere = AccountPush.dropPlaylistSongRemoval(browseId, map.songId)
                    // Row 2103: back in the list, so its account entry is no longer one to leave out of the sync.
                    appContext?.let { PlaylistLocalRemovals.forgetSong(it, map.playlistId, map.songId) }
                    if (stillThere) return@withLock
                    YouTube.addToPlaylist(browseId, map.songId).onFailure { e ->
                        if (e is CancellationException) throw e
                        Timber.w("PLAYLIST_REMOTE_restore failed: %s", privacySafeSummary(e))
                    }.onSuccess {
                        Timber.i("PLAYLIST_REMOTE_restore ok")
                        // Row 529: the user's other devices pull this list at once.
                        iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("PLAYLIST_REMOTE_restore failed: %s", privacySafeSummary(e))
            }
        }
    }

    /**
     * Songs just added to the local playlist [localPlaylistId] («+» on a suggestion, «Mejorar»): the YouTube copy gets them
     * too when that playlist is synced, in order with the other remote edits and in this own scope, so leaving the screen
     * does not cut the call. Counts only in the log.
     */
    fun addInBackground(database: MusicDatabase, localPlaylistId: String, songIds: List<String>) {
        if (songIds.isEmpty()) return
        scope.launch {
            try {
                val playlist = database.playlist(localPlaylistId).first()?.playlist ?: return@launch
                database.update(playlist.copy(lastUpdateTime = LocalDateTime.now()))
                val browseId = playlist.browseId ?: return@launch
                order.withLock {
                    var failed = 0
                    songIds.forEach { songId ->
                        YouTube.addToPlaylist(browseId, songId).onFailure { e ->
                            if (e is CancellationException) throw e
                            failed++
                            Timber.w("PLAYLIST_REMOTE_add failed: %s", privacySafeSummary(e))
                        }
                    }
                    Timber.i("PLAYLIST_REMOTE_add ok=%d failed=%d", songIds.size - failed, failed)
                    if (failed < songIds.size) iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w("PLAYLIST_REMOTE_add failed: %s", privacySafeSummary(e))
            }
        }
    }

    /** The entries ([PlaylistLocalRemovals.entry]) the account did not remove: unresolved or failed. Empty = all removed. */
    private suspend fun remove(browseId: String, maps: List<PlaylistSongMap>): List<String> {
        val remote = if (maps.any { it.setVideoId == null }) {
            YouTube.playlist(browseId).completed().getOrNull()?.songs
                ?.map { it.id to it.setVideoId }
                .orEmpty()
        } else {
            emptyList()
        }
        val setVideoIds = resolveSetVideoIds(maps.map { it.songId to it.setVideoId }, remote)
        var unresolved = 0
        var failed = 0
        val notRemoved = ArrayList<String>()
        maps.forEachIndexed { i, map ->
            val setVideoId = setVideoIds[i]
            if (setVideoId == null) {
                unresolved++
                notRemoved += PlaylistLocalRemovals.entry(map.songId, null)
                return@forEachIndexed
            }
            YouTube.removeFromPlaylist(browseId, map.songId, setVideoId).onFailure { e ->
                if (e is CancellationException) throw e
                failed++
                notRemoved += PlaylistLocalRemovals.entry(map.songId, setVideoId)
                Timber.w("PLAYLIST_REMOTE_remove failed: %s", privacySafeSummary(e))
            }.onSuccess {
                AccountPush.landed(AccountPushPolicy.Op.PLAYLIST_SONG_REMOVE, AccountPush.playlistSongId(browseId, map.songId, map.setVideoId))
                // Row 529: the user's other devices pull this list at once.
                iad1tya.echo.music.devicesync.DeviceSyncHub.controller?.libraryChanged("playlists")
            }
        }
        if (unresolved > 0 || failed > 0) {
            Timber.w(
                "PLAYLIST_REMOTE_remove incomplete: requested=%d unresolved=%d failed=%d",
                maps.size, unresolved, failed,
            )
            return notRemoved
        }
        Timber.i("PLAYLIST_REMOTE_remove ok: count=%d", maps.size)
        return emptyList()
    }
}
