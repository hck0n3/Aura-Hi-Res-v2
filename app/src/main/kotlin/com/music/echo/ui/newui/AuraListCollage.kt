package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.size.Size as CoilSize
import coil3.transform.Transformation
import coil3.request.ImageRequest
import coil3.request.transformations
import kotlin.math.roundToInt

/*
 * Registry 1236 — owner 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada»; asked, for the 2×2 collage
 * YouTube serves as a list's picture → «Recortar la 1.ª», and for the grids Aura builds itself → «Sí, en todas».
 *
 * A list shows ONE cover. YouTube's own collage (one image of four covers, told exactly: [AuraCollage]) is cut to its top-left
 * cover by [AuraCollageTopLeft], once per decode on the image loader's thread (the memory cache keeps the result: nothing per
 * frame; the picture is asked once at [AuraCollage.REQUEST_SIDE] and kept in the disk cache). Owner, same day:
 * «Las playlist que ya solo vienen con una portada de YouTube las dejas tal cual con la misma portada» — a list's own single
 * picture is drawn as it comes (the transformation returns it untouched); the first song's cover stands in only where the list has
 * no picture at all, as before. A cover the user chose (the ✎, a custom upload) never goes through it.
 */

/**
 * Row 1236 review (2026-12-14): the collage is told EXACTLY, never guessed from its pixels. Measured on YouTube Music itself (YouTube
 * Music search, community lists, 12 searches; and the playlists of artists): YouTube serves a list's 2×2 collage as ONE picture on
 * `yt3.ggpht.com` / `yt3.googleusercontent.com` with only a size in its URL (`…=s1200`, `…=s576`), and that picture is ALWAYS
 * [SIDE] × [SIDE] px when asked at [REQUEST_SIDE] (151 of 151 collages: 142 community lists, 9 artists' playlists); every other
 * picture of that shape measured (YouTube Music's own designed covers — charts, «Released», editorial lists: 13 of 13) is served
 * at 1200 px, and a list's single picture uploaded by its maker comes as `…=w544-h544-l90-rj` or from `i.ytimg.com` (other shapes,
 * 29 of 29). So: a list's own picture with that URL shape is asked at [REQUEST_SIDE], whole
 * ([coil3.size.Size.ORIGINAL]), and cut to its top-left quarter only when it arrives at exactly [SIDE] × [SIDE] ([AuraCollageTopLeft]).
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
 * returned as it came. Both are brought down to [targetPx] on their longest side (the picture is decoded whole to read its size),
 * so the memory cache holds what the cover draws. Runs once per decode on the image loader's thread; nothing per frame.
 */
internal class AuraCollageTopLeft(private val targetPx: Int) : Transformation() {
    override val cacheKey = "auraCollageTopLeft:v2:$targetPx"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val cut = if (AuraCollage.isCollage(input.width, input.height)) {
            val software = if (input.config == Bitmap.Config.HARDWARE) input.copy(Bitmap.Config.ARGB_8888, false) else input
            Bitmap.createBitmap(software, 0, 0, input.width / 2, input.height / 2)
        } else {
            input
        }
        val longest = maxOf(cut.width, cut.height)
        if (targetPx <= 0 || longest <= targetPx) return cut
        val scale = targetPx.toFloat() / longest
        return Bitmap.createScaledBitmap(
            cut,
            (cut.width * scale).roundToInt().coerceAtLeast(1),
            (cut.height * scale).roundToInt().coerceAtLeast(1),
            true,
        )
    }

    override fun equals(other: Any?): Boolean = other is AuraCollageTopLeft && other.targetPx == targetPx
    override fun hashCode(): Int = targetPx
}

/** The size a list's own picture is brought to when its caller names none. */
internal const val AURA_LIST_ART_DEFAULT_PX = 512

/**
 * Row 1236: [picture] as a list's own picture: YouTube's collage shape asked whole and cut ([AuraCollageTopLeft], brought to
 * [targetPx]); anything else asked as it is. Every place that draws or reads the colours of a list's own picture builds its
 * request through this, so the cover, the page's colours and the TV's backdrop show the same first cover.
 */
internal fun ImageRequest.Builder.auraListArt(picture: String, targetPx: Int): ImageRequest.Builder {
    val whole = AuraCollage.requestUrl(picture) ?: return data(picture)
    return data(whole).size(CoilSize.ORIGINAL).transformations(AuraCollageTopLeft(targetPx))
}

/**
 * Row 1236: the covers drawn under it are a list's OWN picture (its YouTube thumbnail), so [AuraCover] asks them through
 * [auraListArt]. Provided by a list's page header and Biblioteca's list cells only where the picture is the list's own (never
 * a song's cover standing in for it); everywhere else false. The frame («A · Pila») reads [AuraGeneratedCover.ownArt] instead (row 1236 review).
 */
internal val LocalAuraListArt = staticCompositionLocalOf { false }
