package iad1tya.echo.music.ui.player

/**
 * Row 1181: which rendition of an animated cover's HLS ladder to play. Apple's ladder interleaves H.264 and HEVC
 * Main 10 and tops out around 2048×2732 at ~20 Mbps, for a muted decorative loop; ExoPlayer, left to itself (and
 * forced to the highest bitrate on HIGH-tier phones on Wi-Fi), took the top of it.
 *
 * Adapted from maxrave-dev/core@a2fcc46f (GPL-3.0), service/lyricsService/.../am/AMHlsVariant.kt
 * (`parseAMHlsVariants`, `pickAMRendition`). Aura adds [maxDimension]: the resolution cap that weak tiers and
 * metered networks already had (HALLAZGO-037, [canvasCapResolution]) still applies to the single rendition.
 */
data class CanvasHlsVariant(
    val uri: String,
    val width: Int,
    val height: Int,
    val bandwidth: Int,
    val codecs: String,
) {
    /** Every non-`avc1` rendition Apple ships here is HEVC Main 10, i.e. 10-bit. */
    val isH264: Boolean get() = codecs.startsWith("avc1")
}

private val STREAM_INF = Regex("""#EXT-X-STREAM-INF:([^\n]*)\r?\n(\S+)""")
private val RESOLUTION = Regex("""RESOLUTION=(\d+)x(\d+)""")
private val CODECS = Regex("CODECS=\"([^\"]+)\"")
private val AVERAGE_BANDWIDTH = Regex("""AVERAGE-BANDWIDTH=(\d+)""")

// Anchored so it cannot match the tail of AVERAGE-BANDWIDTH=.
private val BANDWIDTH = Regex("""(?:^|,)BANDWIDTH=(\d+)""")

/** The playable variants of a master playlist (`#EXT-X-I-FRAME-STREAM-INF` trick-play entries are not). */
fun parseCanvasHlsVariants(masterPlaylist: String, masterUrl: String): List<CanvasHlsVariant> =
    STREAM_INF.findAll(masterPlaylist).mapNotNull { match ->
        val attributes = match.groupValues[1]
        val resolution = RESOLUTION.find(attributes) ?: return@mapNotNull null
        val codecs = CODECS.find(attributes)?.groupValues?.get(1) ?: return@mapNotNull null
        val bandwidth = (AVERAGE_BANDWIDTH.find(attributes) ?: BANDWIDTH.find(attributes))
            ?.groupValues?.last()?.toIntOrNull() ?: return@mapNotNull null
        CanvasHlsVariant(
            uri = resolveAgainst(masterUrl, match.groupValues[2]),
            width = resolution.groupValues[1].toInt(),
            height = resolution.groupValues[2].toInt(),
            bandwidth = bandwidth,
            codecs = codecs,
        )
    }.toList()

/**
 * H.264 before HEVC Main 10 (cheaper to decode, whatever the bitrate), then the narrowest rendition that still covers
 * a [viewWidth]×[viewHeight] view, the cheapest of those. The loop is drawn zoomed to fill the view (center crop), so
 * covering it takes both `width >= viewWidth` and `height >= viewHeight` — i.e. a width of at least
 * max(viewWidth, viewHeight × width / height). With [maxDimension], only renditions within it; if none is, the
 * narrowest. If none covers the view, the largest.
 */
fun List<CanvasHlsVariant>.pickCanvasRendition(
    viewWidth: Int,
    viewHeight: Int,
    maxDimension: Int? = null,
): CanvasHlsVariant? {
    if (isEmpty()) return null
    val byCodec = filter { it.isH264 }.ifEmpty { this }
    val pool = if (maxDimension == null) {
        byCodec
    } else {
        byCodec.filter { it.width <= maxDimension && it.height <= maxDimension }
            .ifEmpty { return byCodec.minWith(compareBy<CanvasHlsVariant> { it.width }.thenBy { it.bandwidth }) }
    }
    val wideEnough = pool.filter { it.width >= viewWidth && it.height >= viewHeight }
    val targetWidth = if (wideEnough.isNotEmpty()) wideEnough.minOf { it.width } else pool.maxOf { it.width }
    return pool.filter { it.width == targetWidth }.minByOrNull { it.bandwidth }
}

private fun resolveAgainst(baseUrl: String, uri: String): String =
    when {
        uri.startsWith("http://") || uri.startsWith("https://") -> uri
        uri.startsWith("/") -> {
            val schemeEnd = baseUrl.indexOf("://").takeIf { it >= 0 }?.plus(3) ?: 0
            val root = baseUrl.indexOf('/', schemeEnd).takeIf { it >= 0 } ?: baseUrl.length
            baseUrl.substring(0, root) + uri
        }
        else -> baseUrl.substringBefore('?').substringBeforeLast('/', "") + "/" + uri
    }
