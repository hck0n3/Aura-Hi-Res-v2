package iad1tya.echo.music.playback

/**
 * 980 (owner 2026-12-06, adopted from Levyra: «Que la siguiente canción empiece al instante: se descargan por
 * adelantado los primeros segundos de las 1–3 canciones siguientes»). Pure decisions of the head prefetch that
 * MusicService.preloadUpcomingItems runs after [PreloadPlanning]'s URL preload: which upcoming songs get the first
 * bytes of their stream written into playerCache — under the key the player itself reads — how many, and when
 * nothing is written at all.
 *
 * Byte tiers adapted from LUC4N3X/Levyra-deepsound@257240b (GPL-3.0): `QueuePrefetchPolicy.queuePrefetchPrimeBytes`
 * applied to `PlaybackWarmup`'s default prime of 384 KB — the next song 384 KB, the 2nd 192 KB, the 3rd 64 KB.
 */
object HeadPrefetchPlanning {

    /** At most the next three songs, and never more than the user's preload limit (the plan is already cut to it). */
    const val MAX_ITEMS = 3

    /** The next song's head (Levyra's default prime). Also the most a key written only by this prefetch can hold. */
    const val NEXT_HEAD_BYTES = 384L * 1024L
    private const val NEAR_DIVISOR = 2L
    private const val NEAR_MIN_BYTES = 128L * 1024L
    private const val FAR_BYTES = 64L * 1024L

    /**
     * Content-metadata name (media3's `custom_` namespace) stamped on a cache key before the prefetch writes its head.
     * A key that carries it, has no length recorded and holds no more than [NEXT_HEAD_BYTES] was never played past its
     * head: «En caché» must not list it ([headOnly]).
     */
    const val HEAD_MARKER = "custom_aura_head_prefetch"

    /** Row 2334: the next cloud song's head. Bigger: its file starts with its cover, and it is often lossless. */
    const val CLOUD_HEAD_BYTES = 2L * 1024L * 1024L

    /**
     * Row 2370: with «DJ Pro» on the next song's head holds the [PRO_SECONDS] it is measured on (`DjSections.SECS` and a little
     * more), or it would never be mixed that way; at most this much.
     */
    const val PRO_HEAD_BYTES = 4L * 1024L * 1024L
    private const val PRO_SECONDS = 96.0

    /** Of a stream of [contentLength] bytes and [seconds]; null when either is unknown, or it is not the next one. */
    private fun proHeadBytes(distanceIndex: Int, stream: Stream): Long? {
        if (distanceIndex != 0) return null
        val seconds = stream.seconds?.takeIf { it >= DjProPlanning.MIN_SONG_MS / 1_000.0 } ?: return null
        val length = stream.contentLength ?: return null
        return (length * PRO_SECONDS / seconds).toLong().coerceIn(NEXT_HEAD_BYTES, PRO_HEAD_BYTES)
    }

    /** What [HEAD_MARKER] says of a head of [bytes]: 1, or 2 when it is longer than [NEXT_HEAD_BYTES]. */
    fun markerFor(bytes: Long): Long = if (bytes > NEXT_HEAD_BYTES) 2L else 1L

    /** The most a key with [marker] holds that was never played past its head. */
    fun mostOf(marker: Long): Long = if (marker >= 2L) PRO_HEAD_BYTES else NEXT_HEAD_BYTES

    /** Bytes for the song at [distanceIndex] among the planned ones (0 = the next). */
    fun headBytes(distanceIndex: Int): Long = when {
        distanceIndex < 0 -> 0L
        distanceIndex == 0 -> NEXT_HEAD_BYTES
        distanceIndex == 1 -> (NEXT_HEAD_BYTES / NEAR_DIVISOR).coerceAtLeast(NEAR_MIN_BYTES).coerceAtMost(NEXT_HEAD_BYTES)
        else -> FAR_BYTES.coerceAtMost(NEXT_HEAD_BYTES)
    }

    /**
     * Session gates: nothing is written with Data Saver on, under battery saver or High-Performance Mode (the preload
     * is url-only there), offline (manual or the player's offline session), without a validated network, in video
     * mode (the next songs play as video, not from this audio key) or with the song cache turned off (size 0, every
     * byte written would be evicted at once). Metered mobile data is allowed: the heads are small.
     */
    fun allowed(
        dataSaver: Boolean,
        urlOnlyPreload: Boolean,
        offline: Boolean,
        networkValidated: Boolean,
        videoMode: Boolean,
        songCacheDisabled: Boolean,
    ): Boolean = !dataSaver && !urlOnlyPreload && !offline && networkValidated && !videoMode && !songCacheDisabled

    /**
     * The live URL the resolver would serve for a song, as the prefetch sees it. [deliveredAsRequested]: the URL's
     * container is the quality the user asked for — otherwise the container guard may refuse that URL at play time
     * and the head would be wasted, or change which stream plays (registry #35/#40/#206).
     */
    data class Stream(
        val host: String?,
        val itag: String?,
        val contentLength: Long?,
        val deliveredAsRequested: Boolean,
        /** Row 2370: how long it is, or null. */
        val seconds: Double? = null,
    )

    data class Target(val mediaId: String, val bytes: Long)

    /**
     * [planned] cut to the songs that really play next: [playOrder] = the upcoming ids in the order the player plays them
     * (the shuffle order when shuffle is on), [limit] = the user's preload limit. Without shuffle both orders match and
     * [planned] comes back unchanged; with shuffle the queue's next positions are not the next songs, so only a planned
     * song among the next [limit] to play keeps its head (a head anywhere else is data spent for no skip).
     */
    fun inPlayOrder(planned: List<String>, playOrder: List<String>, limit: Int): List<String> {
        val plannedIds = planned.toSet()
        return playOrder.take(limit).distinct().filter { it in plannedIds }
    }

    /**
     * [planned] = the ids [PreloadPlanning.planItems] planned this pass, in play order ([inPlayOrder]; already cut to
     * the user's limit, without fully downloaded songs). [streamFor] returns the song's live, reusable URL, or null (never
     * resolved for the prefetch). Only YouTube streams (googlevideo with an itag: the key `yt-stream-<id>-<itag>`)
     * qualify; local songs never; a song whose whole stream fits in its head is skipped (never whole tracks).
     */
    fun targets(
        planned: List<String>,
        isLocalMediaId: (String) -> Boolean,
        pro: Boolean = false,
        streamFor: (String) -> Stream?,
    ): List<Target> = planned
        .take(MAX_ITEMS)
        .mapIndexedNotNull { index, mediaId ->
            if (isLocalMediaId(mediaId)) return@mapIndexedNotNull null
            val stream = streamFor(mediaId) ?: return@mapIndexedNotNull null
            if (!stream.deliveredAsRequested) return@mapIndexedNotNull null
            if (stream.host?.endsWith("googlevideo.com") != true || stream.itag.isNullOrBlank()) return@mapIndexedNotNull null
            val bytes = (if (pro) proHeadBytes(index, stream) else null) ?: headBytes(index)
            if (bytes <= 0L) return@mapIndexedNotNull null
            if (stream.contentLength != null && stream.contentLength in 1..bytes) return@mapIndexedNotNull null
            Target(mediaId, bytes)
        }

    /**
     * Write when the key holds nothing yet, or only a shorter head this prefetch wrote (the 2nd song became the next).
     * A key with bytes the player wrote (a listen copy, marked or not past its head) is never touched.
     */
    fun shouldWrite(cachedFromStart: Long, cachedTotal: Long, marked: Boolean, bytes: Long): Boolean =
        cachedFromStart < bytes && (cachedTotal == 0L || (marked && cachedTotal <= NEXT_HEAD_BYTES))

    /**
     * True for a key that holds only what this prefetch wrote: not a song the user has cached. [contentLengthKnown]: the
     * key has its total length recorded — the prefetch never records one, the player's cache layer does as soon as it
     * streams the song — so a short song played whole within [NEXT_HEAD_BYTES] still counts as cached. A cloud song's head records it:
     * there [contentLengthKnown] is whether it is all here, and [most] its own head's size.
     */
    fun headOnly(marked: Boolean, contentLengthKnown: Boolean, most: Long = NEXT_HEAD_BYTES, cachedTotal: () -> Long): Boolean =
        marked && !contentLengthKnown && cachedTotal() <= most
}
