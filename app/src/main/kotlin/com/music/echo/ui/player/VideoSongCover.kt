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
import kotlinx.coroutines.launch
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
 * A cover seen before starts from its last answer (never [VideoSongCover.Pending] again); see [VideoSongCoverCache.settled].
 */
@Composable
internal fun rememberVideoSongCover(albumId: String?, artistId: String?, pages: Boolean): VideoSongCover {
    val database = LocalDatabase.current
    val album = albumId?.takeIf { it.isNotBlank() }
    val artist = artistId?.takeIf { it.isNotBlank() }
    var answer by remember(album, artist, pages) {
        mutableStateOf(
            if (album == null && artist == null) VideoSongCover.None
            else VideoSongCoverCache.answered(album, artist, pages) ?: VideoSongCover.Pending,
        )
    }
    LaunchedEffect(album, artist, pages) {
        if (album == null && artist == null) return@LaunchedEffect
        if (VideoSongCoverCache.settled(album, artist, pages)) return@LaunchedEffect
        answer = VideoSongCoverCache.resolve(database, album, artist, pages) {
            // A cover already showing its last answer keeps it while the pages are asked again.
            if (answer == VideoSongCover.Pending) answer = VideoSongCover.Searching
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

    /** [answer] ([VideoSongCover.Found] or [VideoSongCover.None]); [real] = a real answer, else one «for now» stamped [at]. */
    private class Memo(val answer: VideoSongCover, val real: Boolean, val at: Long)

    private val answers = ConcurrentHashMap<String, Memo>()

    /** Lean mode's library-only answers are kept apart, so leaving Lean mode asks the pages. */
    private fun key(albumId: String?, artistId: String?, pages: Boolean) =
        "${albumId.orEmpty()}|${artistId.orEmpty()}|${if (pages) "" else "lean"}"

    /** This run's last answer for the cover (real or «for now»), or null when never resolved. */
    fun answered(albumId: String?, artistId: String?, pages: Boolean): VideoSongCover? = answers[key(albumId, artistId, pages)]?.answer

    /**
     * Nothing to ask again: a real answer, or one «for now» (a page failed, was not in time, or is waiting out its retry) younger
     * than [CanvasAlbumMemo.TIMED_OUT_TTL_MS] — so the cover reappears straight with it instead of reading the library each time.
     * Lean mode's «none» is never settled: the cover shows it at once and reads the library again (local, no network), so a photo
     * saved meanwhile (the artist page opened) appears.
     */
    fun settled(albumId: String?, artistId: String?, pages: Boolean): Boolean {
        val key = key(albumId, artistId, pages)
        val memo = answers[key] ?: return false
        // A page that was not in time and answered afterwards: the next appearance asks again (it is then cached, no new request).
        if (lateAnswers.remove(key)) return false
        return memo.real || pages && SystemClock.elapsedRealtime() - memo.at < CanvasAlbumMemo.TIMED_OUT_TTL_MS
    }

    private val lateAnswers: MutableSet<String> = ConcurrentHashMap.newKeySet()

    suspend fun resolve(
        database: MusicDatabase,
        albumId: String?,
        artistId: String?,
        pages: Boolean,
        beforeNetwork: suspend () -> Unit,
    ): VideoSongCover {
        // A REAL answer is kept for the run (in Lean mode, only a library hit); a page that failed or was not in time leaves an answer
        // «for now» that is asked again after the retry window.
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
                // Not in time: the request goes on in its own scope; if it then answers, the «for now» answer gives way.
                else scope.launch { if (fetch() !== FAILED) lateAnswers.add(key(albumId, artistId, pages)) }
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
        // Lean mode (no pages): only a library HIT is final.
        val real = if (pages) complete else answer is VideoSongCover.Found
        answers[key(albumId, artistId, pages)] = Memo(answer, real = real, at = SystemClock.elapsedRealtime())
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

    /** The artist page the TV and the artist bubbles share ([TvArtistPageCache], which spaces a failed one's retry the same way). */
    private suspend fun artistPage(artistId: String): PageAnswer =
        TvArtistPageCache.page(artistId)?.let { PageAnswer(it.artist.thumbnail) } ?: FAILED
}
