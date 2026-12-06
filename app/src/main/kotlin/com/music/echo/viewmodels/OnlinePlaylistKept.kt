package iad1tya.echo.music.viewmodels

import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Data saving (owner 2026-12-06: «que se quede en caché a menos que algo cambie»): the last whole list of an online playlist (after
 * its repair pass), kept on the phone in the [iad1tya.echo.music.utils.CompletedDataStore] as [nameOf]. The next open shows it at
 * once; YouTube's first page is still read, and only when it no longer matches the kept one ([sameAs]: the song count YouTube writes,
 * the first page's ids, the «hide videos» setting) are the other pages read again. Pure, for JVM tests.
 */
@Serializable
internal data class OnlinePlaylistKept(
    val v: Int,
    val id: String,
    val playlist: PlaylistItem,
    val firstPageIds: List<String>,
    val hideVideoSongs: Boolean,
    val songs: List<SongItem>,
) {
    fun sameAs(page: PlaylistItem, pageIds: List<String>, hideVideos: Boolean): Boolean =
        hideVideoSongs == hideVideos && playlist.songCountText == page.songCountText && firstPageIds == pageIds

    companion object {
        const val VERSION = 1
        private val json = Json { ignoreUnknownKeys = true }

        fun nameOf(playlistId: String): String = "ytlist~$playlistId"

        fun encode(kept: OnlinePlaylistKept): String = json.encodeToString(serializer(), kept)

        /** [playlistId]'s kept list, or null for a text that is not a whole one of it (another list, another version, no songs). */
        fun decode(playlistId: String, text: String): OnlinePlaylistKept? =
            runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
                ?.takeIf { it.v == VERSION && it.id == playlistId && it.songs.isNotEmpty() }
    }
}
