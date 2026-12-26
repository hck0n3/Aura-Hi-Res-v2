package iad1tya.echo.music.ui.tv

import com.music.innertube.models.BrowseEndpoint
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.VideoCompatibility
import iad1tya.echo.music.playback.queues.ArtistVideosQueue
import iad1tya.echo.music.ui.newui.playArtistMusicVideo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Owner 2026-12-08 (TV): a video picked anywhere — a list, the history, the local songs — opens as a video in the full player, and
 * picking the video that is already playing in video mode opens the player instead of pausing it. MainActivity owns the player
 * sheet, so the open is a request it collects.
 */
internal object TvPlayerOpen {
    private val _requests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val requests: SharedFlow<Unit> = _requests

    fun request() {
        _requests.tryEmit(Unit)
    }
}

/** A row that opens as a video: a video, unless its formats already failed on this device ([VideoCompatibility]). */
internal fun tvPicksVideo(isVideo: Boolean, id: String): Boolean = isVideo && !VideoCompatibility.isKnownIncompatible(id)

internal fun tvPlayVideo(scope: CoroutineScope, playerConnection: PlayerConnection, videoId: String, play: () -> Unit) =
    playArtistMusicVideo(scope, playerConnection, videoId, TvPlayerOpen::request, play)

/**
 * Owner 2026-12-26 (TV): a video picked in an artist's videos section goes on with the section's other videos ([ArtistVideosQueue]), not
 * with the radio of that video. [musicVideos]: the music videos shelf, always video mode; any other videos section, [tvPicksVideo]'s rule.
 */
internal fun tvPlayArtistVideo(
    scope: CoroutineScope,
    playerConnection: PlayerConnection,
    title: String,
    section: List<YTItem>,
    more: BrowseEndpoint?,
    musicVideos: Boolean,
    video: SongItem,
) {
    val play = { playerConnection.playQueue(ArtistVideosQueue(title, section.filterIsInstance<SongItem>(), video, more)) }
    if (musicVideos || tvPicksVideo(video.isVideoSong, video.id)) tvPlayVideo(scope, playerConnection, video.id, play) else play()
}
