package iad1tya.echo.music.ui.newui

import android.graphics.Bitmap
import androidx.compose.runtime.staticCompositionLocalOf
import coil3.size.Size as CoilSize
import coil3.transform.Transformation
import kotlin.math.abs

/*
 * Registry 1236 — owner 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada»; asked, for the 2×2 collage
 * YouTube serves as a list's picture → «Recortar la 1.ª», and for the grids Aura builds itself → «Sí, en todas».
 *
 * A list shows ONE cover. YouTube's own collage (one image of four covers) is cut to its top-left cover by [AuraCollageTopLeft], once
 * per decode on the image loader's thread (the memory cache keeps the result: nothing per frame, nothing fetched). Owner, same day:
 * «Las playlist que ya solo vienen con una portada de YouTube las dejas tal cual con la misma portada» — a list's own single
 * picture is drawn as it comes (the transformation returns it untouched); the first song's cover stands in only where the list has
 * no picture at all, as before. A cover the user chose (the ✎, a custom upload) never goes through it.
 */

/**
 * The seam test behind [AuraCollageTopLeft]. HEURISTIC: it cannot know an image is a collage, only that its two midlines are much
 * sharper steps than anything else in the picture, which is what four different covers butted 2×2 look like. Pure, for test.
 *
 * For each midline (the row between the top and bottom halves, the column between the left and right halves) the line is cut into
 * [SEGMENTS] stretches. In each stretch, the step across the midline (mean colour difference between the pixels [GAP] apart that
 * straddle it) is compared with the image's ordinary change over the same gap in that stretch (the MEDIAN over every other position
 * across). A stretch is strong when its step is at least [RATIO] times that median and at least [MIN_STEP]. A midline is strong
 * when [MIN_STRONG_SEGMENTS] of its [SEGMENTS] stretches are; a collage needs BOTH midlines strong.
 *
 * The thresholds are chosen to be conservative (a miss leaves YouTube's picture as it was; a false hit would crop a real cover):
 *  · [GAP] = 3 px: the decoder's scaling may soften the seam over a pixel or two; three pixels apart still straddle it.
 *  · [RATIO] = 4: a photo's own edges are rarely four times its typical change all along a line, let alone on two crossing lines
 *    exactly through the centre.
 *  · [MIN_STEP] = 16 (of 255, mean of R, G and B): two tiles of nearly the same flat colour are not told apart.
 *  · [MIN_STRONG_SEGMENTS] = 6 of 8: two covers that meet on the same dark edge (a black border) may hide a stretch or two.
 *  · [MIN_SIDE] = 32 px: below that there are too few rows for a median.
 */
internal object AuraCollageSeam {
    const val MIN_SIDE = 32
    const val GAP = 3
    const val SEGMENTS = 8
    const val MIN_STRONG_SEGMENTS = 6
    const val RATIO = 4f
    const val MIN_STEP = 16f

    /** [pixels]: ARGB, row by row, [width] × [height] (as `Bitmap.getPixels` gives them). */
    fun isCollage(pixels: IntArray, width: Int, height: Int): Boolean {
        if (width < MIN_SIDE || height < MIN_SIDE || pixels.size < width * height) return false
        return midlineStrong(pixels, width, height, horizontal = true) &&
            midlineStrong(pixels, width, height, horizontal = false)
    }

    /** [horizontal]: the row between the top and bottom halves; else the column between the left and right halves. */
    private fun midlineStrong(pixels: IntArray, width: Int, height: Int, horizontal: Boolean): Boolean {
        val length = if (horizontal) width else height
        val depth = if (horizontal) height else width
        fun at(along: Int, across: Int) = if (horizontal) pixels[across * width + along] else pixels[along * width + across]
        fun step(along: Int, before: Int, after: Int) = difference(at(along, before), at(along, after))

        // The second half starts at depth / 2; one pixel either way is tried, and the one with the largest step is kept.
        val middle = depth / 2
        val start = (middle - 1..middle + 1).maxBy { first ->
            var sum = 0f
            for (along in 0 until length) sum += step(along, first - GAP + 1, first + 1)
            sum
        }
        val before = start - GAP + 1
        val after = start + 1

        var strong = 0
        val positions = depth - GAP
        val means = FloatArray(positions)
        for (segment in 0 until SEGMENTS) {
            val from = segment * length / SEGMENTS
            val to = (segment + 1) * length / SEGMENTS
            if (to <= from) continue
            val count = (to - from).toFloat()
            var seam = 0f
            for (along in from until to) seam += step(along, before, after)
            seam /= count
            for (across in 0 until positions) {
                var sum = 0f
                for (along in from until to) sum += step(along, across, across + GAP)
                means[across] = sum / count
            }
            val typical = median(means)
            if (seam >= MIN_STEP && seam >= RATIO * typical) strong++
        }
        return strong >= MIN_STRONG_SEGMENTS
    }

    /** Mean absolute difference of R, G and B (0–255). */
    private fun difference(a: Int, b: Int): Float =
        (abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) + abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) + abs((a and 0xFF) - (b and 0xFF))) / 3f

    private fun median(values: FloatArray): Float {
        val sorted = values.sortedArray()
        return sorted[sorted.size / 2]
    }
}

/**
 * Row 1236: a list's picture from YouTube that [AuraCollageSeam] reads as a 2×2 collage becomes its top-left cover (one pixel short
 * of the middle, so a seam softened by scaling is not drawn as a line); anything else is returned as it came. Runs once per decode
 * on the image loader's thread; the memory cache keeps the result under [cacheKey].
 */
internal object AuraCollageTopLeft : Transformation() {
    override val cacheKey = "auraCollageTopLeft:v1"

    override suspend fun transform(input: Bitmap, size: CoilSize): Bitmap {
        val width = input.width
        val height = input.height
        if (width < AuraCollageSeam.MIN_SIDE || height < AuraCollageSeam.MIN_SIDE) return input
        val software = if (input.config == Bitmap.Config.HARDWARE) input.copy(Bitmap.Config.ARGB_8888, false) else input
        val pixels = IntArray(width * height)
        software.getPixels(pixels, 0, width, 0, 0, width, height)
        if (!AuraCollageSeam.isCollage(pixels, width, height)) return input
        return Bitmap.createBitmap(software, 0, 0, width / 2 - 1, height / 2 - 1)
    }
}

/**
 * Whether a list's picture may go through [AuraCollageTopLeft]: a picture from YouTube ([auraFrameArtFromYoutube]: never a cover the
 * user uploaded, a local crop nor a Spotify/Apple artwork). Pure, for test.
 */
internal fun auraCollageCropApplies(url: String?): Boolean = !url.isNullOrBlank() && auraFrameArtFromYoutube(url)

/**
 * Row 1236: the covers drawn under it are a list's OWN picture (its YouTube thumbnail), so [AuraCover] passes them through
 * [AuraCollageTopLeft]. Provided by a list's page header and Biblioteca's list cells only where the picture is the list's own (never
 * a song's cover standing in for it); everywhere else false. The frame («A · Pila») reads [AuraGeneratedCover.ownArt] instead (row 1236 review).
 */
internal val LocalAuraListArt = staticCompositionLocalOf { false }
