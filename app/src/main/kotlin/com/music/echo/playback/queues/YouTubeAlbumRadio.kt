

package iad1tya.echo.music.playback.queues

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext

class YouTubeAlbumRadio(
    private var playlistId: String,
    // See LocalAlbumRadio.contextId: same purpose, same gate. Without it, hasNextPage() never lets
    // MusicService hand off to Aura's own context/genre engine — YouTube's native album-radio
    // continuation just keeps paging forever, protected only by the single-song genre lane.
    override val contextId: String? = null,
    // Row 1039 (review 8): the «Reproduciendo desde» page when the album was opened as itself (AlbumEditions.asIsSourceRoute).
    val sourceRoute: String? = null,
) : Queue {
    override val preloadItem: MediaMetadata? = null

    private val endpoint: WatchEndpoint
        get() = WatchEndpoint(
            playlistId = playlistId
        )

    private var albumSongCount = 0
    private var continuation: String? = null
    private var firstTimeLoaded: Boolean = false

    override suspend fun getInitialStatus(): Queue.Status = withContext(IO) {
        val albumSongs = YouTube.albumSongs(playlistId).getOrThrow()
        // The ORIGINAL count: nextPage() drops the album's own rows from YouTube's watch list by position.
        albumSongCount = albumSongs.size
        // Owner 2026-10-06: greyed-out / known-unavailable tracks never enter the queue (the first, which
        // starts the queue, is kept — UnavailableSongs.keepPlayable).
        val (playable, index) = iad1tya.echo.music.utils.UnavailableSongs.keepPlayable(albumSongs, 0)
        Queue.Status(
            title = albumSongs.first().album?.name.orEmpty(),
            items = playable.map { it.toMediaItem() },
            mediaItemIndex = index
        )
    }

    override fun hasNextPage(): Boolean {
        if (contextId != null) return false
        return !firstTimeLoaded || continuation != null
    }

    override suspend fun nextPage(): List<MediaItem> = withContext(IO) {
        val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
        continuation = nextResult.continuation
        if (!firstTimeLoaded) {
            firstTimeLoaded = true
            nextResult.items.drop(albumSongCount).filterNot { it.unavailable }.map { it.toMediaItem() }
        } else {
            nextResult.items.filterNot { it.unavailable }.map { it.toMediaItem() }
        }
    }
}
