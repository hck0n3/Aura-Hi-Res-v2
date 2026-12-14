package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.memory.MemoryCache
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowRgb565
import coil3.request.bitmapConfig
import coil3.size.pxOrElse
import iad1tya.echo.music.utils.AutoOfflinePolicy
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.PhotoRetryGate
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.roundToInt

/*
 * Registry 1236 — owner 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada»; asked, for the 2×2 collage
 * YouTube serves as a list's picture → «Recortar la 1.ª», and for the grids Aura builds itself → «Sí, en todas».
 *
 * A list shows ONE cover. YouTube's own collage (one image of four covers, told exactly: [AuraCollage]) is cut to its top-left
 * cover by [AuraCollageDecoder], once per decode on the image loader's thread (the memory cache keeps the result: nothing per
 * frame; the picture is asked once at [AuraCollage.REQUEST_SIDE] and kept in the disk cache). Owner, same day:
 * «Las playlist que ya solo vienen con una portada de YouTube las dejas tal cual con la misma portada» — a list's own single
 * picture is drawn as it comes (the decoder returns it whole); the first song's cover stands in only where the list has
 * no picture at all, as before. A cover the user chose (the ✎, a custom upload) never goes through it.
 */

/**
 * Row 1236 review (2026-12-14): the collage is told EXACTLY, never guessed from its pixels. Measured on YouTube Music itself (YouTube
 * Music search, community lists, 12 searches; and the playlists of artists): YouTube serves a list's 2×2 collage as ONE picture on
 * `yt3.ggpht.com` / `yt3.googleusercontent.com` with only a size in its URL (`…=s1200`, `…=s576`), and that picture is ALWAYS
 * [SIDE] × [SIDE] px when asked at [REQUEST_SIDE] (151 of 151 collages: 142 community lists, 9 artists' playlists); every other
 * picture of that shape measured (YouTube Music's own designed covers — charts, «Released», editorial lists: 13 of 13) is served
 * at 1200 px, and a list's single picture uploaded by its maker comes as `…=w544-h544-l90-rj` or from `i.ytimg.com` (other shapes,
 * 29 of 29). Second review: lists of 2 and 3 songs are collages too (7 of 7 each, served at 1000: their covers repeated in the
 * 2×2, the first one top-left), and a list of 1 song comes from `i.ytimg.com` (48 of 48). So: a list's own picture with that URL
 * shape is asked at [REQUEST_SIDE], and cut to its top-left quarter only when it arrives at exactly [SIDE] × [SIDE]
 * ([AuraCollageDecoder], which reads the size before decoding anything).
 * The quarter is the first cover itself (the four are butted at the exact middle), at 500 px: sharper than any cover the app
 * draws from it. If YouTube ever changes its collage size, nothing is cut (the grid stays, as before row 1236). Pure, for test.
 */
internal object AuraCollage {
    /** The side, in px, of the collage YouTube makes of a list's first four covers. */
    const val SIDE = 1000

    /** The size the picture is asked at: above [SIDE], so a collage arrives whole and any other picture at its own size. */
    const val REQUEST_SIDE = 1200

    private val SHAPE = Regex("""^https://yt3\.(?:ggpht|googleusercontent)\.com/[^?#=\s]+=s\d+$""")

    /** The URL to ask for when [url] may be YouTube's collage of a list; null for any other picture (never cut). */
    fun requestUrl(url: String?): String? =
        if (url != null && SHAPE.matches(url)) url.substringBeforeLast('=') + "=s" + REQUEST_SIDE else null

    /** Whether a picture asked through [requestUrl] arrived as YouTube's collage. */
    fun isCollage(width: Int, height: Int): Boolean = width == SIDE && height == SIDE

    /** The largest power of two that keeps a picture of [side] px at or above [want] px once subsampled (1: decoded whole). */
    fun sampleSize(side: Int, want: Int): Int {
        if (want <= 0) return 1
        var sample = 1
        while (side / (sample * 2) >= want) sample *= 2
        return sample
    }
}

/**
 * Row 1236 review (owner 2026-12-14, «No quiero cuadrícula en las listas», «Sí, en todas»): Spotify's own grid of a list
 * (`mosaic.scdn.co/<size>/<id1><id2><id3><id4>`, four 40-hex image ids) becomes its FIRST cover, `i.scdn.co/image/<id1>` — the
 * cover the mosaic draws top-left (measured: a mosaic of four known covers draws the first one there). Exact, nothing guessed;
 * any other URL is returned as it came. Pure, for test.
 */
internal fun auraSpotifyMosaicFirst(url: String): String =
    SPOTIFY_MOSAIC.matchEntire(url)?.let { "https://i.scdn.co/image/" + it.groupValues[1] } ?: url

private val SPOTIFY_MOSAIC = Regex("""^https://mosaic\.scdn\.co/\d+/([0-9a-f]{40})(?:[0-9a-f]{40}){3}$""")

/**
 * Row 1236: YouTube's collage of a list, asked through [AuraCollage.requestUrl], becomes its top-left cover; any other picture is
 * returned whole. Second review (rule 7): the picture's size is read first (bounds only), then ONLY the quarter is decoded
 * ([BitmapRegionDecoder]), subsampled to the largest power of two that keeps it at or above the size drawn — [targetPx], or the
 * cover's measured size when larger — and brought down to that size; a whole picture the same way. One decode per request on the
 * image loader's thread; the memory cache keeps the result: nothing per frame.
 * Third review (rule 7, memory): what Coil's own decoder does too — at most [AURA_COLLAGE_PARALLELISM] decodes at once, the
 * request's bitmap config honoured (RGB_565 for a JPEG where the loader allows it and ARGB_8888 was asked — low-end / light mode,
 * App.kt; never instead of a hardware bitmap — and a hardware bitmap where the request allows one, made from the cut picture), and
 * a quarter the region decoder cannot give is cut from the
 * whole picture (subsampled the same way) instead of losing the cover.
 */
internal class AuraCollageDecoder(
    private val result: SourceFetchResult,
    private val options: Options,
    private val targetPx: Int,
) : Decoder {
    override suspend fun decode(): DecodeResult? = AURA_COLLAGE_PERMITS.withPermit { runInterruptible { decodeBytes() } }

    private fun decodeBytes(): DecodeResult? {
        val bytes = result.source.source().use { it.readByteArray() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        val collage = AuraCollage.isCollage(width, height)
        val regionWidth = if (collage) width / 2 else width
        val regionHeight = if (collage) height / 2 else height
        val drawn = maxOf(options.size.width.pxOrElse { 0 }, options.size.height.pxOrElse { 0 })
        val want = maxOf(targetPx, drawn)
        // The picture is cut and scaled in software; a hardware one, where asked, is made from the result (below). RGB_565 only
        // where ARGB_8888 was asked, as Coil's own decoder (`configureConfig`): never in place of a hardware bitmap (App.kt, row 1278).
        val asked = options.bitmapConfig
        val software = if (asked == Bitmap.Config.HARDWARE) Bitmap.Config.ARGB_8888 else asked
        val config = if (options.allowRgb565 && asked == Bitmap.Config.ARGB_8888 && bounds.outMimeType == "image/jpeg") {
            Bitmap.Config.RGB_565
        } else {
            software
        }
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = AuraCollage.sampleSize(maxOf(regionWidth, regionHeight), want)
            inPreferredConfig = config
        }
        val decoded = when {
            // Its size could not be read: the picture whole, cut only if it is the collage.
            width <= 0 || height <= 0 -> decodeWhole(bytes, BitmapFactory.Options().apply { inPreferredConfig = config })
                ?.let { if (AuraCollage.isCollage(it.width, it.height)) topLeftQuarter(it) else it }
            collage -> decodeQuarter(bytes, regionWidth, regionHeight, decodeOptions)
                ?: decodeWhole(bytes, decodeOptions)?.let(::topLeftQuarter)
            else -> decodeWhole(bytes, decodeOptions)
        } ?: return null
        val longest = maxOf(decoded.width, decoded.height)
        val image = if (want <= 0 || longest <= want) {
            decoded
        } else {
            val scale = want.toFloat() / longest
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * scale).roundToInt().coerceAtLeast(1),
                (decoded.height * scale).roundToInt().coerceAtLeast(1),
                true,
            ).also { if (it !== decoded) decoded.recycle() }
        }
        val sampled = decodeOptions.inSampleSize > 1 || image !== decoded
        val out = if (asked == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.HARDWARE, false)?.also { image.recycle() } ?: image else image
        return DecodeResult(image = out.asImage(), isSampled = sampled)
    }

    /** Only the collage's first cover, decoded from the picture; null when the region decoder cannot give it. */
    private fun decodeQuarter(bytes: ByteArray, regionWidth: Int, regionHeight: Int, decodeOptions: BitmapFactory.Options): Bitmap? =
        try {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)?.let { region ->
                try {
                    region.decodeRegion(Rect(0, 0, regionWidth, regionHeight), decodeOptions)
                } finally {
                    region.recycle()
                }
            }
        } catch (_: java.io.IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }

    private fun decodeWhole(bytes: ByteArray, decodeOptions: BitmapFactory.Options): Bitmap? =
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)

    /** The collage's first cover, cut from the whole picture in memory (the region decoder could not give it). */
    private fun topLeftQuarter(picture: Bitmap): Bitmap =
        Bitmap.createBitmap(picture, 0, 0, (picture.width / 2).coerceAtLeast(1), (picture.height / 2).coerceAtLeast(1))
            .also { if (it !== picture) picture.recycle() }

    class Factory(private val targetPx: Int) : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
            AuraCollageDecoder(result, options, targetPx)

        override fun equals(other: Any?): Boolean = other is Factory && other.targetPx == targetPx
        override fun hashCode(): Int = targetPx
    }
}

/** At most this many list pictures decoded at once — Coil's own decoder's limit (rule 7: memory). */
internal const val AURA_COLLAGE_PARALLELISM = 4

private val AURA_COLLAGE_PERMITS = Semaphore(AURA_COLLAGE_PARALLELISM)

/** The size a list's own picture is brought to when its caller names none. */
internal const val AURA_LIST_ART_DEFAULT_PX = 512

/**
 * Row 1236: [picture] as a list's own picture: YouTube's collage shape asked at [AuraCollage.REQUEST_SIDE] and cut
 * ([AuraCollageDecoder], at [targetPx] or the size drawn when larger); anything else asked as it is. Every place that draws or reads
 * the colours of a list's own picture builds its request through this, so the cover, the page's colours and the TV's backdrop show
 * the same first cover. Its own memory-cache entry: a plain request of the same URL never gets the cut picture, nor the reverse.
 */
internal fun ImageRequest.Builder.auraListArt(picture: String, targetPx: Int): ImageRequest.Builder {
    val whole = AuraCollage.requestUrl(picture) ?: return data(picture)
    return data(whole)
        .memoryCacheKeyExtra(AURA_LIST_ART_CACHE_EXTRA, targetPx.toString())
        .decoderFactory(AuraCollageDecoder.Factory(targetPx))
}

private const val AURA_LIST_ART_CACHE_EXTRA = "auraListArt:v3"

/**
 * Row 1236 second/third review: [picture] as it is stored, when [auraListArt] asks it otherwise (a saved `…=s576`: the one in the
 * disk cache). Asked as it is when the whole one fails — offline after the update — so the list shows its stored picture rather
 * than no cover. Null when the request IS the stored picture (nothing else to try) or the picture is not of the collage's shape.
 */
internal fun auraListArtStored(picture: String?): String? =
    picture?.takeIf { AuraCollage.requestUrl(it).let { whole -> whole != null && whole != it } }

/**
 * Row 1236 fourth to eighth review: a list's whole picture after its [auraListArtStored] picture stood in, for the covers outside
 * [AuraStableCoverImage] (the classic rows and cards, a list menu's header, the TV's backdrop). [failed]: the stored one is drawn;
 * [retried]: the whole one was asked again at least once (the rule is [AuraListArtWatch]). Pure, for test.
 */
internal data class AuraListArtRetry(
    /** The stored picture this state is for: another one starts afresh ([forStored]). */
    val stored: String? = null,
    /** The whole picture failed: the stored one is asked. */
    val failed: Boolean = false,
    /** The whole one was asked again at least once. */
    val retried: Boolean = false,
) {
    /** This state for [picture]: the same one, or a fresh one when the cover's stored picture changed. */
    fun forStored(picture: String?): AuraListArtRetry = if (picture == stored) this else AuraListArtRetry(stored = picture)

    /** The whole picture's request failed (its `onError`). */
    fun wholeFailed(): AuraListArtRetry = if (failed || stored == null) this else copy(failed = true)

    /** The whole one is asked again. */
    fun retry(): AuraListArtRetry = copy(failed = false, retried = true)
}

/**
 * One reading of [NetworkState], as the cover's watch sees it. [caps]: `capsEpoch`, bumped after [validated] was re-read.
 * [proof]: [AuraInternetProof]'s count (a picture just came over the network: the internet answers).
 */
internal data class AuraNetReading(
    val online: Boolean,
    val epoch: Long,
    val validated: Boolean,
    val lackedInternetEpoch: Long?,
    val caps: Long,
    val proof: Long = 0L,
    /** `validatedGains`: how many times the network became VALIDATED (row 1236 twelfth review). */
    val gains: Long = 0L,
) {
    /** The app reaches the internet: the screens' own reading (row 951, `AutoOfflinePolicy.reachable`), never a copy of it. */
    val reachable: Boolean get() = AutoOfflinePolicy.reachable(online, lackedInternetEpoch, epoch, validated)
}

/**
 * Row 1236 ninth/tenth review: proof that the internet answers, which no network event carries — the home Wi-Fi whose router lost
 * its line for a while keeps its epoch and its VALIDATED, so its return is seen by nothing else. Counted when a thumbnail drawn by
 * `ItemThumbnail` (songs, albums, artists, lists), `PlaylistThumbnail` or the TV's backdrop that is not standing in for a failed
 * whole picture draws a picture that came over the NETWORK (not a cache): one atomic increment, read only by the covers that
 * wait for theirs. So it comes only when something not cached is downloaded (the user scrolls or opens a screen); nothing polls.
 */
internal object AuraInternetProof {
    private val counted = MutableStateFlow(0L)
    val count: StateFlow<Long> = counted.asStateFlow()

    /** [result] came over the network: the internet answered. */
    fun note(result: SuccessResult) {
        if (result.dataSource == DataSource.NETWORK) counted.update { it + 1 }
    }
}

/** Which way a retry of the whole picture is due. */
internal enum class AuraListArtRetryWay { ARRIVAL, PROOF, TIME }

/**
 * Row 1236 eighth/ninth review (owner's order to simplify, after seven rounds of «the one retry spent at the wrong moment»): there
 * is no single retry for ever. Each network gets its chances, as row 1003's covers do:
 *  · [AuraListArtRetryWay.ARRIVAL]: ONE retry per physical network arrival — a new network ([NetworkState.epoch], also one that
 *    came while the failed request hung) or Android validating it again (a hotel portal signed in, coverage back) — as soon as
 *    the app reaches the internet on it ([AuraNetReading.reachable]) on a reading after the arrival ([settled]: a `capsEpoch`
 *    later than the last one read BEFORE it — Android always follows `onAvailable` with `onCapabilitiesChanged`, so a stale
 *    `validated` is never read with the new epoch, and no further change is needed). Since API 29 an arrival also brings
 *    `onBlockedStatusChanged(false)`, a second epoch bump: it is the same arrival only when it is the very next epoch, the
 *    arrival's retry is still to be asked and no `capsEpoch` moved since the last reading. Any other new epoch is a new network:
 *    its own arrival (asked once a `capsEpoch` comes after it) and its own time and proof chances — so a physical arrival whose
 *    retry was asked and failed may be asked once more at its next capabilities change, never more;
 *  · [AuraListArtRetryWay.PROOF]: ONE retry per network when the internet is seen answering ([AuraInternetProof]: another
 *    picture of these thumbnails downloaded, not this cover's own) after this cover's latest failure — a line back that no
 *    network event shows (a router's uplink), once something else is downloaded;
 *  · [AuraListArtRetryWay.TIME]: ONE retry per network, [waitMs] after the failure AND after the network last arrived or lost
 *    something ([networkSinceMs]), if reachable then — or as soon as it is reachable after that. This is how a network that
 *    carries traffic but never validates (a VPN, IPv6 only — row 284) gets it.
 * A loss (`validated` true→false, `online` lost) never retries: it cancels a pending arrival or proof and restarts the wait.
 * Twelfth/thirteenth review: a VALIDATED gain is told by `validatedGains`, so one that happened while a request or a retry was
 * in flight (nothing read the network then; `validated` lost and back reads the same) is still an arrival once it fails — one
 * per gain. A
 * retry that failed never blocks the next network's chances, and the retries are bounded by the network's own changes: no
 * loop, no polling.
 */
internal data class AuraListArtWatch(
    val failedAtMs: Long,
    /** The network epoch this cover last saw (at a failure: the one its request STARTED on). */
    val epoch: Long,
    /** The last `capsEpoch` read (at a failure: the one its request started on). */
    val lastCaps: Long,
    /** The `capsEpoch` read last before the current arrival. */
    val capsAtArrival: Long,
    /** A reading after the current arrival was seen (`capsEpoch` moved on from [capsAtArrival]). */
    val settled: Boolean,
    val online: Boolean,
    val validated: Boolean,
    /** When the network last arrived or lost something. */
    val networkSinceMs: Long,
    /** The [AuraInternetProof] count last read. */
    val proofSeen: Long = 0L,
    /** An arrival whose one retry was not asked yet. */
    val arrivalPending: Boolean = false,
    /** A proof of internet whose one retry was not asked yet; [proofUsed]: this network's was asked. */
    val proofPending: Boolean = false,
    val proofUsed: Boolean = false,
    /** This network's one time retry was asked. */
    val timeUsed: Boolean = false,
    /** The `validatedGains` last read: one that moved is a gain, even if `validated` reads as it was (lost and back unseen). */
    val gainsSeen: Long = 0L,
) {
    /**
     * The whole one failed again after a retry: the network's chances so far stay spent, and only a proof after this failure
     * counts ([proof]: the count now; what other covers proved while the retry was in flight is no proof for it).
     */
    fun retryFailed(nowMs: Long, proof: Long): AuraListArtWatch = copy(failedAtMs = nowMs, proofSeen = proof)

    /** The network read again at [nowMs]. */
    fun seen(nowMs: Long, now: AuraNetReading): AuraListArtWatch {
        val next = when {
            // The same arrival's second epoch (API 29+: onBlockedStatusChanged): the very next one, its retry still to be asked,
            // no capsEpoch since the last reading. Anything else is a new network (below). Eleventh review: a merge never leaves
            // fewer chances than a fresh arrival — a real next network read before its caps (a lingering arrival, its time or
            // proof spent) gets them back, with its own wait; the one arrival retry stays one.
            now.epoch == epoch + 1 && arrivalPending && now.caps == lastCaps -> copy(
                epoch = now.epoch,
                settled = settled || now.caps != capsAtArrival,
                online = now.online,
                validated = now.validated,
                networkSinceMs = if (timeUsed || proofUsed) nowMs else networkSinceMs,
                proofUsed = false,
                timeUsed = false,
            )
            now.epoch != epoch -> copy(
                epoch = now.epoch,
                capsAtArrival = lastCaps,
                settled = now.caps != lastCaps,
                online = now.online,
                validated = now.validated,
                networkSinceMs = nowMs,
                arrivalPending = true,
                proofPending = false,
                proofUsed = false,
                timeUsed = false,
            )
            // Until a reading after the arrival, its values are only noted (never a loss or a gain read off a stale one).
            !settled -> copy(settled = now.caps != capsAtArrival, online = now.online, validated = now.validated)
            validated && !now.validated || online && !now.online -> copy(
                online = now.online,
                validated = now.validated,
                networkSinceMs = nowMs,
                arrivalPending = false,
                proofPending = false,
            )
            !validated && now.validated || now.gains != gainsSeen && now.validated ->
                copy(online = now.online, validated = true, arrivalPending = true)
            else -> copy(online = now.online)
        }
        val proved = now.proof != proofSeen && !next.proofUsed
        return next.copy(lastCaps = now.caps, proofSeen = now.proof, proofPending = next.proofPending || proved, gainsSeen = now.gains)
    }

    /** The retry due now, if any. [standInDone]: the stored picture's request ended (painted, or failed too). */
    fun due(nowMs: Long, now: AuraNetReading, standInDone: Boolean, waitMs: Long): AuraListArtRetryWay? = when {
        !standInDone || !now.reachable -> null
        arrivalPending && settled -> AuraListArtRetryWay.ARRIVAL
        proofPending -> AuraListArtRetryWay.PROOF
        !timeUsed && nowMs >= maxOf(failedAtMs, networkSinceMs) + waitMs -> AuraListArtRetryWay.TIME
        else -> null
    }

    /** [way]'s chance is spent. */
    fun spent(way: AuraListArtRetryWay): AuraListArtWatch = when (way) {
        AuraListArtRetryWay.ARRIVAL -> copy(arrivalPending = false)
        AuraListArtRetryWay.PROOF -> copy(proofPending = false, proofUsed = true)
        AuraListArtRetryWay.TIME -> copy(timeUsed = true)
    }

    /** How long until this network's time retry may be due (0: now); null when it was asked. */
    fun waitLeftMs(nowMs: Long, waitMs: Long): Long? =
        if (timeUsed) null else (maxOf(failedAtMs, networkSinceMs) + waitMs - nowMs).coerceAtLeast(0L)

    companion object {
        /**
         * The whole one's first failure at [nowMs]; its request started on [startEpoch] with `capsEpoch` [startCaps] and
         * `validatedGains` [startGains]; read [now]. A network that arrived while it hung is an arrival, settled by the `capsEpoch`
         * its arrival brought since the start; so is a VALIDATED gain since the start (a data stall and back, same epoch).
         */
        fun failed(
            nowMs: Long,
            startEpoch: Long,
            startCaps: Long,
            now: AuraNetReading,
            startGains: Long = now.gains,
        ): AuraListArtWatch = AuraListArtWatch(
            failedAtMs = nowMs,
            epoch = startEpoch,
            lastCaps = startCaps,
            capsAtArrival = startCaps,
            settled = true,
            online = now.online,
            validated = now.validated,
            networkSinceMs = nowMs,
            proofSeen = now.proof,
            gainsSeen = startGains,
        ).seen(nowMs, now)
    }
}

/**
 * What `PlaylistThumbnail` draws: the songs' covers stand in for a single list picture that failed ([primaryFailed]) — when the
 * list has its own stored picture ([ownStored]), only while its whole one failed ([wholeFailed]). Empty: nothing to draw (row 1236
 * eleventh review: a whole one failing into it has no stand-in, so its watch must not wait for one).
 */
internal fun auraListArtShown(
    thumbnails: List<String>,
    fallbacks: List<String>,
    primaryFailed: Boolean,
    ownStored: Boolean,
    wholeFailed: Boolean,
): List<String> = if (thumbnails.size == 1 && primaryFailed && (!ownStored || wholeFailed)) fallbacks else thumbnails

/**
 * [AuraListArtRetry] held for one cover, with its [AuraListArtWatch]. [standInKey]: the memory-cache key of the stored picture
 * once drawn, so the whole one's retry keeps it on screen while it loads (`placeholderMemoryCacheKey`; [retrying]: the caller
 * drops its own placeholder then) instead of the logo or a blank backdrop (row 940). Only the failure and the retry are snapshot
 * state: a request's start, the stored picture's end and its key, and the watch are plain fields, never observed (every list
 * cover's `onLoading`, every stand-in's paint and every network reading would otherwise recompose it once more). They are read
 * when a retry is decided, and the retry's own write recomposes the cover that then reads [standInKey].
 */
@Stable
internal class AuraListArtWhole internal constructor(
    private val holder: MutableState<AuraListArtRetry>,
    private val stored: String?,
) {
    internal val state: AuraListArtRetry get() = holder.value.forStored(stored)

    /** The whole picture failed: the stored one is asked. */
    val failed: Boolean get() = state.failed

    /** Not snapshot state on purpose (see above). */
    var standInKey: MemoryCache.Key? = null
        private set

    /** The whole one is being asked again over the stored one already drawn. */
    val retrying: Boolean get() = !state.failed && state.retried && standInKey != null

    /** The whole one is drawn after a retry (the TV's wash reads its colours again then). */
    val recovered: Boolean get() = !state.failed && state.retried

    /** Not snapshot state on purpose: read only when the request fails. */
    private var startEpoch: Long? = null
    private var startCaps: Long? = null
    private var startGains: Long? = null

    /** Not snapshot state on purpose: the stored picture's request ended (painted, or failed too). */
    private var standInDone = false

    /** Not snapshot state on purpose: the network as this cover saw it since its whole picture failed. */
    private var watch: AuraListArtWatch? = null

    /** A request's `onLoading`: the whole one's start is noted, nothing observed is written. */
    fun started() {
        if (state.failed) return
        // capsEpoch BEFORE epoch: NetworkState writes the epoch first and the caps after, so this order never reads an old
        // epoch with the new network's caps.
        startCaps = NetworkState.capsEpoch.value
        startEpoch = NetworkState.epoch.value
        startGains = NetworkState.validatedGains.value
    }

    /**
     * A request's `onError`: the whole one's failure, or the stored one's (which then stood in as far as it could). [standIn]:
     * something is drawn in the whole one's place; false (nothing left to draw), its turn is over at once, so the retries go on.
     */
    fun markFailed(standIn: Boolean = true) {
        val now = state
        if (now.failed) {
            standInDone = true
        } else {
            val at = SystemClock.elapsedRealtime()
            val reading = readNetwork()
            standInDone = !standIn
            watch = watch?.takeIf { now.retried }?.retryFailed(at, reading.proof)
                ?: AuraListArtWatch.failed(
                    at,
                    startEpoch ?: reading.epoch,
                    startCaps ?: reading.caps,
                    reading,
                    startGains ?: reading.gains,
                )
            holder.value = now.wholeFailed()
        }
        retryIfDue()
    }

    /** A request's `onSuccess`: the stored picture's key is kept while it is the one drawn. */
    fun painted(key: MemoryCache.Key?) {
        if (!state.failed) return
        standInKey = key
        standInDone = true
        retryIfDue()
    }

    /**
     * Nothing is drawn in the whole one's place any more (the songs' covers standing in are gone, their request cancelled with no
     * callback): the stand-in's turn is over, the retries go on (row 1236 twelfth review).
     */
    fun standInGone() {
        if (!state.failed) return
        standInDone = true
        retryIfDue()
    }

    /** The network read again; the whole one asked again when a retry is due ([AuraListArtWatch]). */
    internal fun retryIfDue() {
        val now = state
        if (!now.failed) return
        val at = SystemClock.elapsedRealtime()
        val reading = readNetwork()
        val seen = watch?.seen(at, reading) ?: return
        val way = seen.due(at, reading, standInDone, PhotoRetryGate.RETRY_AFTER_MS)
        watch = if (way != null) seen.spent(way) else seen
        if (way != null) {
            startEpoch = null
            startCaps = null
            startGains = null
            holder.value = now.retry()
        }
    }

    /** How long until this network's time retry may be due; null when there is none to wait for. */
    internal fun waitLeftMs(): Long? = watch?.waitLeftMs(SystemClock.elapsedRealtime(), PhotoRetryGate.RETRY_AFTER_MS)

    private fun readNetwork(): AuraNetReading {
        // capsEpoch BEFORE epoch (see [started]): never an old epoch read with the new network's caps.
        val caps = NetworkState.capsEpoch.value
        // validated BEFORE validatedGains (thirteenth review): NetworkState bumps the count before setting validated, so a
        // `validated` read as true always comes with its gain counted — never (old count, true), which would be two arrivals.
        val validated = NetworkState.validated.value
        val gains = NetworkState.validatedGains.value
        return AuraNetReading(
            online = NetworkState.online.value,
            epoch = NetworkState.epoch.value,
            validated = validated,
            lackedInternetEpoch = NetworkState.lackedInternetEpoch.value,
            caps = caps,
            proof = AuraInternetProof.count.value,
            gains = gains,
        )
    }
}

/** [AuraListArtWhole] for a cover whose list picture as stored is [stored] (null: nothing to fall back to, nothing retried). */
@Composable
internal fun rememberAuraListArtWhole(stored: String?): AuraListArtWhole {
    // Keyed on the stored picture (twelfth review): a cover whose picture went A → B → A starts afresh, never with A's old failure
    // and no watch (which would never retry).
    val holder = remember(stored) { mutableStateOf(AuraListArtRetry(stored = stored)) }
    val whole = remember(holder, stored) { AuraListArtWhole(holder, stored) }
    val state = whole.state
    if (state.failed && state.stored != null) {
        // Woken by the network's own events and the internet's proofs only. Rule 7: the one pending delay of this failed cover, up
        // to its network's time retry; an event replaces it, the cover leaving the screen (or its retry) cancels it. Never a loop.
        LaunchedEffect(whole) {
            combine(
                listOf<Flow<Any?>>(
                    NetworkState.online,
                    NetworkState.epoch,
                    NetworkState.validated,
                    NetworkState.lackedInternetEpoch,
                    NetworkState.capsEpoch,
                    NetworkState.validatedGains,
                    AuraInternetProof.count,
                ),
            ) { }
                .collectLatest {
                    whole.retryIfDue()
                    val left = whole.waitLeftMs() ?: return@collectLatest
                    delay(left)
                    whole.retryIfDue()
                }
        }
    }
    return whole
}

/** The whole picture of a list asked over its stored one while [whole] retries it ([AuraListArtWhole.standInKey]). */
internal fun ImageRequest.Builder.auraListArtOver(whole: AuraListArtWhole): ImageRequest.Builder =
    whole.standInKey?.takeIf { whole.retrying }?.let { placeholderMemoryCacheKey(it) } ?: this

/**
 * Row 1236: the covers drawn under it are a list's OWN picture (its YouTube thumbnail), so [AuraCover] asks them through
 * [auraListArt]. Provided by a list's page header and Biblioteca's list cells only where the picture is the list's own (never
 * a song's cover standing in for it); everywhere else false. The frame («A · Pila») reads [AuraGeneratedCover.ownArt] instead (row 1236 review).
 */
internal val LocalAuraListArt = staticCompositionLocalOf { false }
