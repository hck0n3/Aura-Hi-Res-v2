package iad1tya.echo.music.viewmodels

import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Data saving (owner 2026-12-06: «que se quede en caché a menos que algo cambie»): the last whole list of an online playlist (after
 * its repair pass), kept on the phone in the [iad1tya.echo.music.utils.CompletedDataStore] as [nameOf], per account. The next open
 * shows it at once; YouTube's first page is still read, and only when it no longer matches the kept one ([sameAs]: the song count
 * YouTube writes, the first page's ids, the «hide videos» setting, at most [ArtistCompletedData.CHECK_EVERY_MS] old) are the other
 * pages read again. [repairPending]: the repair pass did not get every answer, so it runs again on the kept list — after
 * [repairAttempts] such passes ([MAX_REPAIR_ATTEMPTS]) no more until the next full reload. Pure, for JVM tests.
 */
@Serializable
internal data class OnlinePlaylistKept(
    val v: Int,
    val id: String,
    val playlist: PlaylistItem,
    val firstPageIds: List<String>,
    val hideVideoSongs: Boolean,
    val songs: List<SongItem>,
    val savedAt: Long = 0L,
    val repairPending: Boolean = false,
    val repairAttempts: Int = 0,
) {
    fun sameAs(page: PlaylistItem, pageIds: List<String>, hideVideos: Boolean, nowMs: Long): Boolean =
        hideVideoSongs == hideVideos && playlist.songCountText == page.songCountText && firstPageIds == pageIds &&
            nowMs - savedAt in 0 until ArtistCompletedData.CHECK_EVERY_MS

    companion object {
        const val VERSION = 1
        const val MAX_REPAIR_ATTEMPTS = 3

        /** Every kept list's name starts with it (removed all at once when the account is forgotten). */
        const val PREFIX = "ytlist~"
        private val json = Json { ignoreUnknownKeys = true }

        /** [accountTag]: the signed-in account's tag ([iad1tya.echo.music.utils.ImportFollowsAccounts.tagOf]), null signed out. */
        fun nameOf(accountTag: String?, playlistId: String): String = "$PREFIX${accountTag ?: "out"}~$playlistId"

        fun encode(kept: OnlinePlaylistKept): String = json.encodeToString(serializer(), kept)

        /** [playlistId]'s kept list, or null for a text that is not a whole one of it (another list, another version, no songs). */
        fun decode(playlistId: String, text: String): OnlinePlaylistKept? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.v == VERSION && it.id == playlistId && it.songs.isNotEmpty() }
    }
}
