package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.VideoCompatibility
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
