package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.music.innertube.models.SongItem
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Owner-approved «Videos musicales»: the Apple videos of the artist [artistId] matched on YouTube ([ArtistMusicVideos.state]) as the
 * artist page shows them — none with «Ocultar vídeos» on, and without the ones known to be unavailable, the filters YouTube Music's own
 * shelves go through ([iad1tya.echo.music.viewmodels.ArtistViewModel.fetchArtistsFromYTM]). Shared by the Aura artist page and the TV one.
 */
@Composable
internal fun rememberArtistAppleMusicVideos(artistId: String): List<SongItem> {
    val videos by remember(artistId) { ArtistMusicVideos.state(artistId) }.collectAsState()
    val hideVideoSongs by rememberPreference(HideVideoSongsKey, defaultValue = false)
    val hidden by UnavailableSongs.ids.collectAsState()
    return remember(videos, hideVideoSongs, hidden) {
        if (hideVideoSongs) emptyList() else UnavailableSongs.visible(videos, hidden) { it.id }
    }
}

/**
 * The longest a tap on a music video waits for the player to switch to it before giving up on video mode: an upper bound so the wait
 * never outlives the tap, not a measured time.
 */
private const val MUSIC_VIDEO_SWITCH_WAIT_MS = 15_000L

/**
 * A tap on a video of the artist's music videos shelf (the artist page, its «ver todos», phone and TV): the video plays in video mode.
 * The video already playing is not restarted nor paused — it goes to video mode, and only a tap while in video mode pauses / resumes it
 * (or, given [openPlayer] — the TV — opens the full player).
 * Any other video is started by [play], and video mode is asked for once the player's current item is that video (a queue is loaded
 * asynchronously: asking at once would act on the song that was playing). If the player switches to something else first, nothing.
 */
internal fun playArtistMusicVideo(
    scope: CoroutineScope,
    playerConnection: PlayerConnection,
    videoId: String,
    play: () -> Unit,
    openPlayer: (() -> Unit)? = null,
) {
    val current = playerConnection.mediaMetadata.value?.id
    if (current == videoId) {
        if (playerConnection.videoMode.value) openPlayer?.invoke() ?: playerConnection.togglePlayPause()
        else playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)
        return
    }
    play()
    scope.launch {
        val next = withTimeoutOrNull(MUSIC_VIDEO_SWITCH_WAIT_MS) {
            playerConnection.mediaMetadata.first { it != null && it.id != current }
        }
        if (next?.id == videoId) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)
    }
}
