package iad1tya.echo.music.ui.player

import android.os.SystemClock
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
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Row 1036 (owner 2026-12-09, «si no hay portadas oficiales de esa canción, pon la foto del artista»): what the player cover of a
 * video whose only art is a frame of the video shows instead.
 */
internal sealed interface VideoSongCover {
    /** The library has not answered yet (milliseconds): nothing is loaded, so the frame does not flash before the cover. */
    data object Pending : VideoSongCover

    /** Not in the library; the album or artist page is being asked: meanwhile the frame file the mini player already has. */
    data object Searching : VideoSongCover

    /** No usable cover (or no answer in time): the frame, as before. */
    data object None : VideoSongCover

    data class Found(val url: String) : VideoSongCover
}

/** How long the cover waits for a page before the frame stays (chosen, not measured: the request goes on and is used next time). */
private const val VIDEO_COVER_PAGE_WAIT_MS = 3_000L

/**
 * The album's cover (the library's album row, else its YouTube Music album page), else the artist's photo (the library's artist
 * row, else the artist page shared with the TV and the artist bubbles); each candidate only if [isSizableCover]. Both ids null =
 * [VideoSongCover.None] at once, with no work. [pages] false (Lean mode): the library only. Pages are asked once per album / artist
 * per run, only with the app on screen; a failed one is asked again after [CanvasAlbumMemo.TIMED_OUT_TTL_MS]. Nothing is logged.
 */
@Composable
internal fun rememberVideoSongCover(albumId: String?, artistId: String?, pages: Boolean): VideoSongCover {
    val database = LocalDatabase.current
    val album = albumId?.takeIf { it.isNotBlank() }
    val artist = artistId?.takeIf { it.isNotBlank() }
    var answer by remember(album, artist) {
        mutableStateOf(
            if (album == null && artist == null) VideoSongCover.None
            else VideoSongCoverCache.answered(album, artist) ?: VideoSongCover.Pending,
        )
    }
    LaunchedEffect(album, artist, pages) {
        if (album == null && artist == null) return@LaunchedEffect
        VideoSongCoverCache.answered(album, artist)?.let { answer = it; return@LaunchedEffect }
        answer = VideoSongCoverCache.resolve(database, album, artist, pages) {
            answer = VideoSongCover.Searching
            AppForeground.visible.first { it }
        }
    }
    return answer
}

internal object VideoSongCoverCache {
    /** A page's answer: [url] null = the page has no cover. A request that failed has none ([FAILED]). */
    private class PageAnswer(val url: String?)

    private val FAILED = PageAnswer(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val albumRequests = ConcurrentHashMap<String, Deferred<PageAnswer>>()
    private val failedAt = ConcurrentHashMap<String, Long>()
    private val answers = ConcurrentHashMap<String, VideoSongCover>()

    private fun key(albumId: String?, artistId: String?) = "${albumId.orEmpty()}|${artistId.orEmpty()}"

    /** This run's real answer ([VideoSongCover.Found] or [VideoSongCover.None]), or null when not answered yet. */
    fun answered(albumId: String?, artistId: String?): VideoSongCover? = answers[key(albumId, artistId)]

    suspend fun resolve(
        database: MusicDatabase,
        albumId: String?,
        artistId: String?,
        pages: Boolean,
        beforeNetwork: suspend () -> Unit,
    ): VideoSongCover {
        // Only a REAL answer is remembered: a page skipped (Lean mode), failed or still on its way leaves it unanswered.
        var complete = true
        var deadline = 0L
        suspend fun ask(page: String, exists: Boolean, fetch: suspend () -> PageAnswer): String? {
            if (!exists) return null
            val failed = failedAt[page]
            if (!pages || failed != null && SystemClock.elapsedRealtime() - failed < CanvasAlbumMemo.TIMED_OUT_TTL_MS) {
                complete = false
                return null
            }
            if (deadline == 0L) {
                beforeNetwork()
                deadline = SystemClock.elapsedRealtime() + VIDEO_COVER_PAGE_WAIT_MS
            }
            val left = deadline - SystemClock.elapsedRealtime()
            val answer = if (left > 0) withTimeoutOrNull(left) { fetch() } else null
            if (answer == null || answer === FAILED) {
                complete = false
                if (answer === FAILED) failedAt[page] = SystemClock.elapsedRealtime()
                return null
            }
            failedAt.remove(page)
            return answer.url?.takeIf(::isSizableCover)
        }

        val url = run {
            if (albumId != null) {
                withContext(Dispatchers.IO) { database.album(albumId).first()?.album?.thumbnailUrl }
                    ?.takeIf(::isSizableCover)?.let { return@run it }
                ask("album:$albumId", albumId.startsWith("MPREb")) { albumPage(albumId) }?.let { return@run it }
            }
            if (artistId != null) {
                withContext(Dispatchers.IO) { database.artist(artistId).first()?.artist?.thumbnailUrl }
                    ?.takeIf(::isSizableCover)?.let { return@run it }
                ask("artist:$artistId", tvFetchesArtistPhoto(artistId)) { artistPage(artistId) }?.let { return@run it }
            }
            null
        }
        val answer = url?.let { VideoSongCover.Found(it) } ?: VideoSongCover.None
        if (complete) answers[key(albumId, artistId)] = answer
        return answer
    }

    /** ONE album-page request per album per run, in its own scope (a cover that leaves mid-request does not repeat it); a failure is forgotten. */
    private suspend fun albumPage(albumId: String): PageAnswer {
        val request = albumRequests.computeIfAbsent(albumId) { id ->
            scope.async {
                runCatching { YouTube.album(id, withSongs = false).getOrNull() }.getOrNull()
                    ?.let { PageAnswer(it.album.thumbnail) } ?: FAILED
            }
        }
        return request.await().also { if (it === FAILED) albumRequests.remove(albumId, request) }
    }

    /** The artist page the TV and the artist bubbles share ([TvArtistPageCache]); a failure is forgotten there too. */
    private suspend fun artistPage(artistId: String): PageAnswer =
        TvArtistPageCache.page(artistId)?.let { PageAnswer(it.artist.thumbnail) }
            ?: FAILED.also { TvArtistPageCache.forgetFailure(artistId) }
}
