package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.VideoSize

/**
 * Row 1048: whether [player] has drawn a frame of THIS video (per URL and per song), so the card, the full screen and the mini
 * keep the cover over the surface until then — never black while the next video loads. TvNowPlaying's rule (row 148).
 */
@Composable
internal fun rememberVideoFirstFrameShown(player: Player, videoUrl: String?, songId: String?): Boolean {
    var shown by remember(videoUrl, songId) { mutableStateOf(false) }
    DisposableEffect(player, videoUrl, songId) {
        shown = player.videoSize.width > 0
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                shown = true
            }
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                shown = videoSize.width > 0
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    return shown
}
