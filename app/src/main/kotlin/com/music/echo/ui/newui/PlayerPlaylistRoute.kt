package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.db.DatabaseDao
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.playback.queues.ListQueue
import kotlinx.coroutines.flow.first

/**
 * Where the player's «Ir a la lista» chip leads (owner 2026-11-22): it exists only while the playing song is in at least one of
 * YOUR playlists, wherever it is playing from. One list opens it; several ask which. The playing context no longer decides —
 * a YouTube list you only played (`OL:`, never saved) is not yours, and a song of yours playing from an album or a radio is.
 */
internal object PlayerPlaylistRoute {
    sealed interface Door {
        data object None : Door
        data class Open(val route: String) : Door
        data class Choose(val playlists: List<PlaylistEntity>) : Door
    }

    /** The special and generated lists, excluded like the library sync does (`DatabaseDao.syncPlaylistRows`). */
    private val generatedIds = setOf(
        PlaylistEntity.LIKED_PLAYLIST_ID,
        PlaylistEntity.DOWNLOADED_PLAYLIST_ID,
        iad1tya.echo.music.reco.AutoRecoPlaylistWorker.PLAYLIST_ID,
        iad1tya.echo.music.reco.WeeklyDiscoveryWorker.PLAYLIST_ID,
        iad1tya.echo.music.releaseradar.RadarPlaylist.PLAYLIST_ID,
    )

    /**
     * Yours = exactly what the Library lists (every Library playlist query requires `bookmarkedAt IS NOT NULL`), minus the
     * generated ones. A YouTube list you removed stays as a tombstone with `bookmarkedAt = null`, a list only browsed is never
     * bookmarked, and an unbookmarked local row cannot be found in the Library — the chip must not lead to any of them.
     */
    fun isUsersPlaylist(playlist: PlaylistEntity): Boolean =
        playlist.bookmarkedAt != null && playlist.id !in generatedIds

    fun usersPlaylists(containing: List<PlaylistEntity>): List<PlaylistEntity> =
        containing.filter(::isUsersPlaylist).distinctBy { it.id }

    /** The song is IN this list, so the row has songs: the Library opens such a list on its local page too (`Library.kt`). */
    fun route(playlistId: String): String = "local_playlist/$playlistId"

    /** What [sourceRoute] asks the database ([DatabaseLookup] in the app, a fake in the tests). */
    interface Lookup {
        suspend fun playlistExists(id: String): Boolean

        /** The saved (bookmarked) local row of a YouTube list, or null. */
        suspend fun savedPlaylistFor(browseId: String): SavedList?
    }

    /** What decides where the Library opens a saved YouTube list ([opensOnline]). */
    data class SavedList(val id: String, val isEditable: Boolean, val songCount: Int, val remoteSongCount: Int?)

    /**
     * The Library's own routing (`AuraLibraryTabs.kt`, copied from `LibraryPlaylistGridItem`): a saved YouTube list whose songs were
     * never fetched opens online — its local page would be empty.
     */
    fun opensOnline(list: SavedList): Boolean = !list.isEditable && list.songCount == 0 && list.remoteSongCount != 0

    class DatabaseLookup(private val database: DatabaseDao) : Lookup {
        override suspend fun playlistExists(id: String): Boolean = database.getPlaylistById(id) != null

        override suspend fun savedPlaylistFor(browseId: String): SavedList? =
            listOf(browseId, "VL$browseId").firstNotNullOfOrNull { key ->
                database.playlistByBrowseId(key).first()?.takeIf { it.playlist.bookmarkedAt != null }
                    ?.let { SavedList(it.id, it.playlist.isEditable, it.songCount, it.playlist.remoteSongCount) }
            }
    }

    /**
     * The «Reproduciendo desde» line opens a page only for the queue this player is showing: not in a Listen Together room, not
     * while it mirrors another device (row 537), and only with the queue's title to name it.
     */
    fun sourceDoorShown(inRoom: Boolean, mirroringAnotherDevice: Boolean, queueTitle: String?): Boolean =
        !inRoom && !mirroringAnotherDevice && !queueTitle.isNullOrBlank()

    /**
     * Owner 2026-12-06 («si estoy en una lista mía o no, desde el reproductor me permita volver a esa lista»): the page of the
     * list the queue was started from, yours or not. [explicitRoute] ([iad1tya.echo.music.playback.queues.ListQueue.sourceRoute])
     * wins: a list of another platform, or none at all for another device's queue. Otherwise it is read from the queue's Enhanced
     * Shuffle context ([iad1tya.echo.music.playback.ShuffleContexts]). Null when there is no list to go back to: a radio, a mix
     * (`AP:taste-mix`), «Pedir música» (`MR:`), a search, the whole library (`LIB:`), a list deleted since. A saved YouTube list
     * opens where the Library opens it (its local page, like «Ir a la lista», unless its songs were never fetched); «Mi top» opens at the user's own size ([topSize]).
     */
    suspend fun sourceRoute(explicitRoute: String?, contextId: String?, topSize: String, lookup: Lookup): String? {
        if (explicitRoute != null) return explicitRoute.takeIf { it != ListQueue.NO_SOURCE_ROUTE }
        val id = contextId ?: return null
        fun after(prefix: String): String? = if (id.startsWith(prefix)) id.removePrefix(prefix).takeIf { it.isNotBlank() } else null
        after("PL:")?.let { return if (lookup.playlistExists(it)) route(it) else null }
        after("OL:")?.let { browseId ->
            return lookup.savedPlaylistFor(browseId)?.takeUnless(::opensOnline)?.let { route(it.id) } ?: "online_playlist/$browseId"
        }
        // Row 1039 (review 8): a plain album queue opens the album's better edition when known; one started from the album opened as
        // itself carries that page as [explicitRoute] (AlbumEditions.asIsSourceRoute), saved with the queue.
        after("AL:")?.let { return "album/" + iad1tya.echo.music.viewmodels.AlbumEditions.openId(it) }
        after("AR:")?.let { return "artist/$it" }
        return when (id) {
            "AP:liked", "AP:downloaded", "AP:exported", "AP:exported_videos" -> "auto_playlist/" + id.removePrefix("AP:")
            "AP:cached" -> "cache_playlist/cached"
            else -> if (id.startsWith("AP:top:")) "top_playlist/$topSize" else null
        }
    }

    fun door(containing: List<PlaylistEntity>): Door {
        val mine = usersPlaylists(containing)
        return when (mine.size) {
            0 -> Door.None
            1 -> Door.Open(route(mine.single().id))
            else -> Door.Choose(mine)
        }
    }
}
