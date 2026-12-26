package iad1tya.echo.music.playback.queues

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import iad1tya.echo.music.utils.UnavailableSongs
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * An artist's videos section played from [video] on (owner 2026-12-26, TV): the videos [shown], in their order, then what the
 * first page of the section's own YouTube list adds ([more], its «Ver todo»). [video] starts at once ([preloadItem]) while that list is read; without it the
 * queue is the videos shown. No pages of its own: after the section, the infinite queue goes on as after any list.
 */
class ArtistVideosQueue(
    private val title: String,
    private val shown: List<SongItem>,
    private val video: SongItem,
    private val more: BrowseEndpoint?,
) : Queue {
    override val preloadItem: MediaMetadata = video.toMediaMetadata()

    override suspend fun getInitialStatus(): Queue.Status = withContext(IO) {
        val list = more?.let { withTimeoutOrNull(LIST_WAIT_MS) { YouTube.artistItems(it).getOrNull() } }?.items.orEmpty()
        val videos = sectionVideos(shown, video, list)
        Queue.Status(
            title = title,
            items = videos.map { it.toMediaItem() },
            mediaItemIndex = videos.indexOfFirst { it.id == video.id },
        )
    }

    override fun hasNextPage(): Boolean = false

    override suspend fun nextPage(): List<MediaItem> = throw UnsupportedOperationException()

    companion object {
        /** The longest the rest of the section is waited for: an upper bound, not a measured time. The video already plays, alone in the queue. */
        private const val LIST_WAIT_MS = 5_000L

        /**
         * [shown] and then what [list] adds, each video once, with the rules of the «Ver todo» page (music videos only, none known to be
         * unavailable). [video], the one picked, is always there.
         */
        internal fun sectionVideos(shown: List<SongItem>, video: SongItem, list: List<YTItem>): List<SongItem> {
            val section = if (shown.any { it.id == video.id }) shown else listOf(video) + shown
            val rest = UnavailableSongs.playableOnly(ArtistMusicVideos.officialOnly(list)).filterIsInstance<SongItem>()
            return (section + rest).distinctBy { it.id }
        }
    }
}
