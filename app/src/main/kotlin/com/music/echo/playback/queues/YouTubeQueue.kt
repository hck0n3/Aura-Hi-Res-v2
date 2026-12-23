

package iad1tya.echo.music.playback.queues

import androidx.media3.common.MediaItem
import com.music.innertube.YouTube
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class YouTubeQueue(
    private var endpoint: WatchEndpoint,
    override val preloadItem: MediaMetadata? = null,
    /**
     * True when Aura seeded this queue as automatic radio/related (not a user tapping a single song /
     * playlist endpoint). Gates NO_MUSIC skip + auto-append non-music filter.
     */
    val automaticRadio: Boolean = false,
    /**
     * Owner-approved «Radio de artista mejorada»: rebuilds each page of this radio ([ArtistRadioShaper]). Null = the pages
     * exactly as YouTube returns them. The queue stays a YouTubeQueue with the same endpoint, so the service treats it
     * exactly as before (pagination, filters, metrics, continuation).
     */
    private val shaper: PageShaper? = null,
    /** «Iniciar radio» or «Suena parecido»: he asked for similar music, so the singer's own songs do not go first (row 2191). */
    val similarRadio: Boolean = false,
) : Queue {
    /** Rebuilds the pages of a [YouTubeQueue]; a failure or a too short first page keeps YouTube's page as it came. */
    interface PageShaper {
        /** Loads what the first page needs; runs while the first page is fetched, waited for at most [WARM_WAIT_MS]. */
        suspend fun warmUp()
        suspend fun shapeFirst(page: List<SongItem>): List<SongItem>
        /** [last]: YouTube has no more pages after [page]. */
        suspend fun shapeNext(page: List<SongItem>, last: Boolean): List<SongItem>
        /** Songs still to come after YouTube's pages run out. */
        fun hasPending(): Boolean
        /** What the smart queue counts as already heard (rows 645/650), read-only: not picked on the pages after the first. */
        fun useHeard(heard: (SongItem) -> Boolean)
    }

    /** True for a radio whose pages a [PageShaper] builds: the service keeps their order and adds no songs of its own. */
    val isShaped: Boolean get() = shaper != null

    /** See [PageShaper.useHeard]; no-op without a shaper. */
    fun useHeard(heard: (SongItem) -> Boolean) {
        shaper?.useHeard(heard)
    }

    /**
     * Read-only exposure of the seed endpoint's playlist context for the send-playback-metrics
     * ping (SimpMusic queueData.playlistId). The underlying endpoint keeps mutating as pagination
     * advances, so this is a snapshot of the CONTEXT the queue was started from, read fresh.
     */
    val metricsPlaylistId: String? get() = endpoint.playlistId?.takeIf { it.isNotBlank() }
    val isSongRadio: Boolean = endpoint.videoId != null &&
        endpoint.playlistId.let { it.isNullOrBlank() || it.startsWith("RDAMVM") }
    private var continuation: String? = null
    private val maxRetries = 3

    /**
     * The first page, once: asked twice (the remote-control fallback of `MusicService.playQueue` sends the queue to the other
     * device, then plays it here), the second call used to fetch page two and, with a shaper, warm it up again.
     */
    @Volatile private var initialStatus: Queue.Status? = null

    override suspend fun getInitialStatus(): Queue.Status =
        initialStatus ?: loadInitialStatus().also { initialStatus = it }

    private suspend fun loadInitialStatus(): Queue.Status {
        return withContext(IO) {
            var lastException: Throwable? = null
            val warm = shaper?.let { s -> async { runCatching { s.warmUp() } } }
            
            for (attempt in 0..maxRetries) {
                try {
                    val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    // Owner 2026-10-06 ("no muestres canciones no disponibles"): rows YouTube itself labels
                    // unplayable never enter the queue — except the one the queue starts ON, which the
                    // user picked (the player then explains and skips it, as before).
                    val current = nextResult.currentIndex ?: 0
                    val kept = nextResult.items.withIndex().filter { (i, song) -> i == current || !song.unavailable }
                    if (shaper != null) {
                        // The first song never waits long on the shaper: past WARM_WAIT_MS it goes out with what is known.
                        warm?.let { w -> if (withTimeoutOrNull(WARM_WAIT_MS) { w.await() } == null) w.cancel() }
                        val shaped = runCatching { shaper.shapeFirst(nextResult.items.filterNot { it.unavailable }) }.getOrNull()
                        // A first page of only a few songs would make the radio end before it starts: YouTube's page then.
                        if (shaped != null && shaped.size >= MIN_SHAPED_FIRST_PAGE) {
                            return@withContext Queue.Status(title = nextResult.title, items = shaped.map { it.toMediaItem() }, mediaItemIndex = 0)
                        }
                    }
                    return@withContext Queue.Status(
                        title = nextResult.title,
                        items = kept.map { it.value.toMediaItem() },
                        mediaItemIndex = kept.indexOfFirst { it.index == current }.coerceAtLeast(0),
                    )
                } catch (e: Exception) {
                    lastException = e
                    
                    if (attempt == 0 && endpoint.videoId != null && endpoint.playlistId == null) {
                        endpoint = WatchEndpoint(
                            videoId = endpoint.videoId,
                            playlistId = "RDAMVM${endpoint.videoId}"
                        )
                    }
                }
            }
            throw lastException ?: Exception("Failed to get initial status")
        }
    }

    override fun hasNextPage(): Boolean = continuation != null || shaper?.hasPending() == true

    /**
     * Fetch the next page. On failure the continuation is KEPT so a later attempt can resume.
     *
     * This used to be a one-way latch and is the main cause of "the infinite queue works sometimes":
     * `retryCount` is an INSTANCE field that was never reset on entry, so three failures ANYWHERE in the
     * session — not even consecutive ones — hit `continuation = null`. After that `hasNextPage()` is false
     * forever for this queue (the continuation is only repopulated by a SUCCESSFUL fetch, and MusicService
     * only calls nextPage() when hasNextPage() is true), so a single lift/tunnel/WiFi-to-data handover
     * killed autoplay permanently — and it stayed dead after the network came back, with no error shown.
     *
     * A network failure is NOT "there are no more pages": those two must not share a signal. The
     * continuation is now only ever replaced by a successful response, and the retry budget is per CALL.
     */
    override suspend fun nextPage(): List<MediaItem> {
        return withContext(IO) {
            // YouTube's pages ran out but the shaper still has songs: no fetch (a null continuation would refetch page one).
            if (shaper != null && continuation == null) {
                return@withContext runCatching { shaper.shapeNext(emptyList(), last = true) }.getOrDefault(emptyList()).map { it.toMediaItem() }
            }
            var lastException: Throwable? = null
            for (attempt in 0..maxRetries) {
                try {
                    val nextResult = YouTube.next(endpoint, continuation).getOrThrow()
                    endpoint = nextResult.endpoint
                    continuation = nextResult.continuation
                    val page = nextResult.items.filterNot { it.unavailable }
                    if (shaper != null) {
                        runCatching { shaper.shapeNext(page, last = continuation == null) }.getOrNull()
                            ?.let { shaped -> return@withContext shaped.map { it.toMediaItem() } }
                    }
                    return@withContext page.map { it.toMediaItem() }
                } catch (e: Exception) {
                    lastException = e
                    // Brief backoff: the old loop burned all its attempts within milliseconds, so a blip that
                    // lasted a second consumed the whole budget. Skipped after the final attempt.
                    if (attempt < maxRetries) {
                        kotlinx.coroutines.delay(RETRY_BACKOFF_MS * (attempt + 1))
                    }
                }
            }
            // Continuation deliberately left INTACT — the caller sees the failure and can simply try again
            // on the next transition, which is what makes autoplay survive a transient outage.
            throw lastException ?: Exception("Failed to get next page")
        }
    }

    companion object {
        /** Base backoff between page retries; multiplied by the attempt number. */
        private const val RETRY_BACKOFF_MS = 400L
        /** Longest the first page waits on [PageShaper.warmUp] (the artist page, when the screen had none). */
        private const val WARM_WAIT_MS = 1_500L
        /** A shaped first page shorter than this gives way to YouTube's page. */
        internal const val MIN_SHAPED_FIRST_PAGE = 5

        fun radio(song: MediaMetadata, similar: Boolean = false): YouTubeQueue {
            return YouTubeQueue(
                WatchEndpoint(videoId = song.id),
                song,
                automaticRadio = true,
                similarRadio = similar,
            )
        }
    }
}
