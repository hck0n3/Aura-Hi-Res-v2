package iad1tya.echo.music.ui.tv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.music.innertube.YouTube
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.LocalDatabase
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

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
    var fetched by remember(artistId) { mutableStateOf(artistId?.let { TvArtistPageCache.cached(it)?.tvPhoto() }) }
    LaunchedEffect(artistId, stored == null) {
        val id = artistId ?: return@LaunchedEffect
        if (stored != null || fetched != null || !tvFetchesArtistPhoto(id)) return@LaunchedEffect
        // Room's own first answer, not collectAsState's initial null: a photo the library has costs no request.
        if (database.artist(id).first()?.artist?.thumbnailUrl?.isNotBlank() == true) return@LaunchedEffect
        val photo = TvArtistPageCache.page(id)?.tvPhoto()
        if (photo != null) fetched = photo
    }
    return stored ?: fetched
}

private fun ArtistPage.tvPhoto(): String? = artist.thumbnail?.takeIf { it.isNotBlank() }

/** Only a YouTube Music channel has a page to ask (the `ArtistEntity.isYouTubeArtist` rule; local artists never). Pure. */
internal fun tvFetchesArtistPhoto(artistId: String): Boolean =
    artistId.startsWith("UC") || artistId.startsWith("FEmusic_library_privately_owned_artist")

/**
 * YouTube Music's artist page for the TV player's photo and its «Información» panel, shared by both: ONE request per artist per
 * run, hit or miss, even when both ask at once. The request runs in its own scope, so a screen that leaves mid-request does not
 * cancel it into a second one later. Only what the TV reads is kept (the header, bio and counts; never the shelves).
 */
internal object TvArtistPageCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requests = ConcurrentHashMap<String, Deferred<ArtistPage?>>()
    private val pages = ConcurrentHashMap<String, ArtistPage>()

    /** The page already answered, or null (not asked yet, in flight, or a miss). */
    fun cached(artistId: String): ArtistPage? = pages[artistId]

    suspend fun page(artistId: String): ArtistPage? =
        requests.computeIfAbsent(artistId) { id ->
            scope.async {
                runCatching { YouTube.artist(id).getOrNull() }.getOrNull()
                    ?.copy(sections = emptyList())
                    ?.also { pages[id] = it }
            }
        }.await()

    /** Row 1036: drops a request that FAILED (no page), so a later [page] asks again; an answered page is kept. */
    fun forgetFailure(artistId: String) {
        val request = requests[artistId] ?: return
        if (request.isCompleted && pages[artistId] == null) requests.remove(artistId, request)
    }
}
