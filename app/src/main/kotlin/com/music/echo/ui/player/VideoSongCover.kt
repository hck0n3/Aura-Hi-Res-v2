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
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.tv.TvArtistPageCache
import iad1tya.echo.music.ui.tv.tvFetchesArtistPhoto
import iad1tya.echo.music.utils.AppForeground
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.update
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
 * The album's cover (the library's album row, else its YouTube Music album page), else the song's cover in Apple's store
 * ([AppleSongCover]), else the artist's photo (the library's artist row, else the artist page shared with the TV and the artist
 * bubbles); each candidate only if [isSizableCover] or Apple's own. All three null = [VideoSongCover.None] at once, with no work.
 * [pages] false (Lean mode): the library only. Pages are asked once per album / song / artist per run, only with the app on screen; a failed one is asked again after [CanvasAlbumMemo.TIMED_OUT_TTL_MS]. Nothing is logged.
 * A cover seen before starts from its last answer (never [VideoSongCover.Pending] again); see [VideoSongCoverCache.settled].
 */
@Composable
internal fun rememberVideoSongCover(albumId: String?, artistId: String?, song: MediaMetadata?, pages: Boolean): VideoSongCover {
    val database = LocalDatabase.current
    val album = albumId?.takeIf { it.isNotBlank() }
    val artist = artistId?.takeIf { it.isNotBlank() }
    var answer by remember(album, artist, song?.id, pages) {
        mutableStateOf(
            if (album == null && artist == null && song == null) VideoSongCover.None
            else VideoSongCoverCache.answered(album, artist, song?.id, pages) ?: VideoSongCover.Pending,
        )
    }
    LaunchedEffect(album, artist, song?.id, pages) {
        if (album == null && artist == null && song == null) return@LaunchedEffect
        do {
            answer = VideoSongCoverCache.answered(album, artist, song?.id, pages)
                ?.takeIf { VideoSongCoverCache.settled(album, artist, song?.id, pages) }
                ?: VideoSongCoverCache.resolve(database, album, artist, song, pages) {
                    // A cover already showing its last answer keeps it while the pages are asked again.
                    if (answer == VideoSongCover.Pending) answer = VideoSongCover.Searching
                    AppForeground.visible.first { it }
                }
        } while (VideoSongCoverCache.awaitBetter(album, artist, song?.id, pages, answer))
    }
    return answer
}

/** Row 2283: the cover [VideoSongCoverCache.coverOf] found for the song playing, for everything that shows it outside the big player. */
internal object PlayingSongCover {
    private var current by mutableStateOf<Pair<String, String>?>(null)

    fun set(songId: String, url: String?) {
        current = url?.let { songId to it }
    }

    fun isShownFor(songId: String): Boolean = current?.first == songId

    /** What [song] shows: that cover while it is the one playing, else its own picture. */
    fun of(song: MediaMetadata?): String? = current?.takeIf { it.first == song?.id }?.second ?: song?.thumbnailUrl
}

internal object VideoSongCoverCache {
    /** A page's answer: [url] null = the page has no cover. A request that failed has none ([FAILED]). */
    private class PageAnswer(val url: String?)

    private val FAILED = PageAnswer(null)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val albumRequests = ConcurrentHashMap<String, Deferred<PageAnswer>>()
    private val appleRequests = ConcurrentHashMap<String, Deferred<PageAnswer>>()
    private val failedAt = ConcurrentHashMap<String, Long>()

    /** [answer] ([VideoSongCover.Found] or [VideoSongCover.None]); [real] = a real answer, else one «for now» stamped [at]. */
    private class Memo(val answer: VideoSongCover, val real: Boolean, val at: Long)

    private val answers = ConcurrentHashMap<String, Memo>()

    /** Lean mode's library-only answers are kept apart, so leaving Lean mode asks the pages. */
    private fun key(albumId: String?, artistId: String?, songId: String?, pages: Boolean) =
        "${albumId.orEmpty()}|${artistId.orEmpty()}|${songId.orEmpty()}|${if (pages) "" else "lean"}"

    /** This run's last answer for the cover (real or «for now»), or null when never resolved. */
    fun answered(albumId: String?, artistId: String?, songId: String?, pages: Boolean): VideoSongCover? =
        answers[key(albumId, artistId, songId, pages)]?.answer

    /**
     * Nothing to ask again: a real answer, or one «for now» (a page failed, was not in time, or is waiting out its retry) younger
     * than [CanvasAlbumMemo.TIMED_OUT_TTL_MS] — so the cover reappears straight with it instead of reading the library each time.
     * Lean mode's «none» is never settled: the cover shows it at once and reads the library again (local, no network), so a photo
     * saved meanwhile (the artist page opened) appears.
     */
    fun settled(albumId: String?, artistId: String?, songId: String?, pages: Boolean): Boolean {
        val key = key(albumId, artistId, songId, pages)
        val memo = answers[key] ?: return false
        // A page that was not in time and answered afterwards: the next appearance asks again (it is then cached, no new request).
        if ((lateAnswers.value[key] ?: 0L) > memo.at) return false
        return memo.real || pages && SystemClock.elapsedRealtime() - memo.at < CanvasAlbumMemo.TIMED_OUT_TTL_MS
    }

    /**
     * Row 2283: with [shown] on screen, waits until a page that was not in time answers or the retry window passes; true at once when
     * someone else already got another answer, false when there is nothing better to wait for (a real answer, Lean mode).
     */
    suspend fun awaitBetter(albumId: String?, artistId: String?, songId: String?, pages: Boolean, shown: VideoSongCover): Boolean {
        val key = key(albumId, artistId, songId, pages)
        val memo = answers[key] ?: return false
        if (memo.answer != shown) return true
        if (memo.real || !pages) return false
        withTimeoutOrNull(CanvasAlbumMemo.TIMED_OUT_TTL_MS) { lateAnswers.first { (it[key] ?: 0L) > memo.at } }
        return true
    }

    /** Row 2283: the cover the big player shows for [song], with the same rules, answers and requests; null = its own picture. */
    fun coversOf(database: MusicDatabase, song: MediaMetadata): Flow<String?> = flow {
        if (!song.isVideoSong || !isVideoFrameCover(song.thumbnailUrl)) return@flow emit(null)
        val album = song.album?.id?.takeIf { it.isNotBlank() }
        val artist = song.artists.firstOrNull()?.id?.takeIf { it.isNotBlank() }
        val pages = !iad1tya.echo.music.utils.LeanMode.isOn()
        do {
            val answer = answered(album, artist, song.id, pages)?.takeIf { settled(album, artist, song.id, pages) }
                ?: resolve(database, album, artist, song, pages) { AppForeground.visible.first { it } }
            emit((answer as? VideoSongCover.Found)?.url)
        } while (awaitBetter(album, artist, song.id, pages, answer))
    }

    /** Key → when a page that was not in time answered. */
    private val lateAnswers = MutableStateFlow<Map<String, Long>>(emptyMap())

    suspend fun resolve(
        database: MusicDatabase,
        albumId: String?,
        artistId: String?,
        song: MediaMetadata?,
        pages: Boolean,
        beforeNetwork: suspend () -> Unit,
    ): VideoSongCover {
        // A REAL answer is kept for the run (in Lean mode, only a library hit); a page that failed or was not in time leaves an answer
        // «for now» that is asked again after the retry window.
        val startedAt = SystemClock.elapsedRealtime()
        var complete = true
        suspend fun ask(page: String, exists: Boolean, fetch: suspend () -> PageAnswer): String? {
            if (!exists) return null
            val failed = failedAt[page]
            if (!pages || failed != null && SystemClock.elapsedRealtime() - failed < CanvasAlbumMemo.TIMED_OUT_TTL_MS) {
                complete = false
                return null
            }
            beforeNetwork()
            val answer = withTimeoutOrNull(VIDEO_COVER_PAGE_WAIT_MS) { fetch() }
            if (answer == null || answer === FAILED) {
                complete = false
                if (answer === FAILED) failedAt[page] = SystemClock.elapsedRealtime()
                // Not in time: the request goes on in its own scope; if it then answers, the «for now» answer gives way.
                else scope.launch {
                    val late = fetch()
                    val now = SystemClock.elapsedRealtime()
                    if (late === FAILED) failedAt[page] = now else lateAnswers.update { it + (key(albumId, artistId, song?.id, pages) to now) }
                }
                return null
            }
            failedAt.remove(page)
            return answer.url?.takeIf { isSizableCover(it) || AppleSongCover.isAppleCover(it) }
        }

        val url = run {
            if (albumId != null) {
                withContext(Dispatchers.IO) { database.album(albumId).first()?.album?.thumbnailUrl }
                    ?.takeIf(::isSizableCover)?.let { return@run it }
                ask("album:$albumId", albumId.startsWith("MPREb")) { albumPage(albumId) }?.let { return@run it }
            }
            if (song != null) {
                ask("apple:${song.id}", song.title.isNotBlank()) { appleCover(database, song) }?.let { return@run it }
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
        answers[key(albumId, artistId, song?.id, pages)] = Memo(answer, real = real, at = startedAt)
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

    /** ONE search per song per run, like [albumPage]. A song played from Inicio brings no length: the library's, once it sounds. */
    private suspend fun appleCover(database: MusicDatabase, song: MediaMetadata): PageAnswer {
        val request = appleRequests.computeIfAbsent(song.id) {
            scope.async {
                runCatching {
                    val names = AppleSongCover.names(song.title, song.artists.firstOrNull()?.name)
                    val found = AppleSongCover.find(names, song.album?.title, canvasStorefront()) {
                        song.duration.takeIf { it > 0 } ?: withTimeoutOrNull(VIDEO_COVER_PAGE_WAIT_MS) {
                            database.song(song.id).mapNotNull { row -> row?.song?.duration?.takeIf { it > 0 } }.first()
                        }
                    }
                    if (found.complete) PageAnswer(found.cover?.url) else FAILED
                }.getOrDefault(FAILED)
            }
        }
        return request.await().also { if (it === FAILED) appleRequests.remove(song.id, request) }
    }

    /** The artist page the TV and the artist bubbles share ([TvArtistPageCache], which spaces a failed one's retry the same way). */
    private suspend fun artistPage(artistId: String): PageAnswer =
        TvArtistPageCache.page(artistId)?.let { PageAnswer(it.artist.thumbnail) } ?: FAILED
}
