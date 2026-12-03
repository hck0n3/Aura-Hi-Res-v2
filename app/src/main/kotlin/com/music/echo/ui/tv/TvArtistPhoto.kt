package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.music.innertube.YouTube
import iad1tya.echo.music.LocalDatabase
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/**
 * The artist's photo for the TV player's ground and its «Acerca del artista» (Spotify on TV): the library's own picture of
 * the artist (the artist row, filled by the library and the artist page from YouTube Music's header), else — once per artist
 * per run, only for a YouTube channel — the header photo of YouTube Music's artist page. Null while there is none: the caller
 * falls back to the cover. Nothing is logged.
 */
@Composable
internal fun rememberTvArtistPhoto(artistId: String?): String? {
    val database = LocalDatabase.current
    val row by remember(database, artistId) {
        if (artistId == null) flowOf(null) else database.artist(artistId)
    }.collectAsState(initial = null)
    val stored = row?.artist?.thumbnailUrl?.takeIf { it.isNotBlank() }
    var fetched by remember(artistId) { mutableStateOf(artistId?.let { TvArtistPhotoCache.photos[it] }) }
    LaunchedEffect(artistId, stored == null) {
        val id = artistId ?: return@LaunchedEffect
        if (stored != null || fetched != null || !tvFetchesArtistPhoto(id) || !TvArtistPhotoCache.tried.add(id)) return@LaunchedEffect
        val photo = withContext(Dispatchers.IO) {
            runCatching { YouTube.artist(id).getOrNull()?.artist?.thumbnail }.getOrNull()?.takeIf { it.isNotBlank() }
        }
        if (photo != null) {
            TvArtistPhotoCache.photos[id] = photo
            fetched = photo
        }
    }
    return stored ?: fetched
}

/** Only a YouTube Music channel has a page to ask (the `ArtistEntity.isYouTubeArtist` rule; local artists never). Pure. */
internal fun tvFetchesArtistPhoto(artistId: String): Boolean =
    artistId.startsWith("UC") || artistId.startsWith("FEmusic_library_privately_owned_artist")

/** One request per artist per run, hit or miss. */
private object TvArtistPhotoCache {
    val photos = ConcurrentHashMap<String, String>()
    val tried: MutableSet<String> = ConcurrentHashMap.newKeySet()
}
