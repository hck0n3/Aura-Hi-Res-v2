package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.music.innertube.models.SongItem
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import iad1tya.echo.music.utils.UnavailableSongs
import iad1tya.echo.music.utils.rememberPreference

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
