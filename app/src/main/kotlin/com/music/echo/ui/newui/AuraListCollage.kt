package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.size.pxOrElse
import kotlinx.coroutines.runInterruptible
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
 */
internal class AuraCollageDecoder(
    private val result: SourceFetchResult,
    private val options: Options,
    private val targetPx: Int,
) : Decoder {
    override suspend fun decode(): DecodeResult? = runInterruptible {
        val bytes = result.source.source().use { it.readByteArray() }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val width = bounds.outWidth
        val height = bounds.outHeight
        if (width <= 0 || height <= 0) return@runInterruptible null
        val collage = AuraCollage.isCollage(width, height)
        val regionWidth = if (collage) width / 2 else width
        val regionHeight = if (collage) height / 2 else height
        val drawn = maxOf(options.size.width.pxOrElse { 0 }, options.size.height.pxOrElse { 0 })
        val want = maxOf(targetPx, drawn)
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = AuraCollage.sampleSize(maxOf(regionWidth, regionHeight), want)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = (
            if (collage) {
                @Suppress("DEPRECATION")
                BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)?.let { region ->
                    try {
                        region.decodeRegion(Rect(0, 0, regionWidth, regionHeight), decodeOptions)
                    } finally {
                        region.recycle()
                    }
                }
            } else {
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOptions)
            }
            ) ?: return@runInterruptible null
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
            )
        }
        DecodeResult(image = image.asImage(), isSampled = maxOf(image.width, image.height) < maxOf(regionWidth, regionHeight))
    }

    class Factory(private val targetPx: Int) : Decoder.Factory {
        override fun create(result: SourceFetchResult, options: Options, imageLoader: ImageLoader): Decoder =
            AuraCollageDecoder(result, options, targetPx)

        override fun equals(other: Any?): Boolean = other is Factory && other.targetPx == targetPx
        override fun hashCode(): Int = targetPx
    }
}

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
 * Row 1236: the covers drawn under it are a list's OWN picture (its YouTube thumbnail), so [AuraCover] asks them through
 * [auraListArt]. Provided by a list's page header and Biblioteca's list cells only where the picture is the list's own (never
 * a song's cover standing in for it); everywhere else false. The frame («A · Pila») reads [AuraGeneratedCover.ownArt] instead (row 1236 review).
 */
internal val LocalAuraListArt = staticCompositionLocalOf { false }
