package iad1tya.echo.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.music.innertube.YouTube
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.ui.tv.TvArtistPageCache
import iad1tya.echo.music.ui.tv.tvFetchesArtistPhoto
import iad1tya.echo.music.utils.AppForeground
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Row 1036 (owner 2026-12-09, «si no hay portadas oficiales de esa canción, pon la foto del artista»): what the player cover of a
 * video whose only art is a frame of the video shows instead.
 */
internal sealed interface VideoSongCover {
    /** The library has not answered yet (milliseconds): nothing is loaded, so the frame does not flash before the cover. */
    data object Pending : VideoSongCover

    /** Not in the library; the album or artist page is being asked: meanwhile the frame file the mini player already has. */
    data object Searching : VideoSongCover

    /** No usable cover: the frame, as before. */
    data object None : VideoSongCover

    data class Found(val url: String) : VideoSongCover
}

/**
 * The album's cover (the library's album row, else its YouTube Music album page), else the artist's photo (the library's artist
 * row, else the artist page shared with the TV and the artist bubbles); each candidate only if [isSizableCover]. Both ids null =
 * [VideoSongCover.None] at once, with no work. Pages are asked once per album / artist per run, only with the app on screen.
 * Nothing is logged.
 */
@Composable
internal fun rememberVideoSongCover(albumId: String?, artistId: String?): VideoSongCover {
    val database = LocalDatabase.current
    val album = albumId?.takeIf { it.isNotBlank() }
    val artist = artistId?.takeIf { it.isNotBlank() }
    var answer by remember(album, artist) {
        mutableStateOf(
            if (album == null && artist == null) VideoSongCover.None
            else VideoSongCoverCache.answered(album, artist) ?: VideoSongCover.Pending,
        )
    }
    LaunchedEffect(album, artist) {
        if (answer != VideoSongCover.Pending) return@LaunchedEffect
        answer = VideoSongCoverCache.resolve(database, album, artist) {
            answer = VideoSongCover.Searching
            AppForeground.visible.first { it }
        }
    }
    return answer
}

internal object VideoSongCoverCache {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val albumRequests = ConcurrentHashMap<String, Deferred<String?>>()
    private val answers = ConcurrentHashMap<String, VideoSongCover>()

    private fun key(albumId: String?, artistId: String?) = "${albumId.orEmpty()}|${artistId.orEmpty()}"

    /** This run's final answer ([VideoSongCover.Found] or [VideoSongCover.None]), or null when not resolved yet. */
    fun answered(albumId: String?, artistId: String?): VideoSongCover? = answers[key(albumId, artistId)]

    suspend fun resolve(
        database: MusicDatabase,
        albumId: String?,
        artistId: String?,
        beforeNetwork: suspend () -> Unit,
    ): VideoSongCover {
        val url = run {
            if (albumId != null) {
                withContext(Dispatchers.IO) { database.album(albumId).first()?.album?.thumbnailUrl }
                    ?.takeIf(::isSizableCover)?.let { return@run it }
                if (albumId.startsWith("MPREb")) {
                    beforeNetwork()
                    albumPageCover(albumId)?.takeIf(::isSizableCover)?.let { return@run it }
                }
            }
            if (artistId != null) {
                withContext(Dispatchers.IO) { database.artist(artistId).first()?.artist?.thumbnailUrl }
                    ?.takeIf(::isSizableCover)?.let { return@run it }
                if (tvFetchesArtistPhoto(artistId)) {
                    beforeNetwork()
                    TvArtistPageCache.page(artistId)?.artist?.thumbnail?.takeIf(::isSizableCover)?.let { return@run it }
                }
            }
            null
        }
        val answer = url?.let { VideoSongCover.Found(it) } ?: VideoSongCover.None
        answers[key(albumId, artistId)] = answer
        return answer
    }

    /** ONE album-page request per album per run, hit or miss, in its own scope (a cover that leaves mid-request does not repeat it). */
    private suspend fun albumPageCover(albumId: String): String? =
        albumRequests.computeIfAbsent(albumId) { id ->
            scope.async { runCatching { YouTube.album(id, withSongs = false).getOrNull()?.album?.thumbnail }.getOrNull() }
        }.await()
}
