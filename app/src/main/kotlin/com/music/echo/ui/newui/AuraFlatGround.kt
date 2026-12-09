package iad1tya.echo.music.ui.newui

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1022 — the new design's flat, TIDAL-like ground (owner 2026-12-09: «investigues las paletas de colores que utiliza TIDAL
 * para cambiar con las portadas y los reemplaces en Aura… lo más premium posible» and «los mismos colores que maneja el
 * reproductor en pantalla completa… para todo Aura»).
 *
 * TIDAL publishes nothing about it. Measured on the owner's two TIDAL screenshots: ONE flat colour per cover (no gradient, no
 * glow) — «Lover» → `#5D7388` (HSL 209°, 0.19, 0.45), «The Life of a Showgirl» → `#315D44` (146°, 0.31, 0.28). Both have the
 * same RGB chroma (max − min = 43), and their hue is the cover's most colourful mid-tone (Lover's sky, not its larger, paler
 * pink). The rule below reproduces both within a few RGB units on those covers ([NO VERIFICADO] on any other cover):
 *  1. hue: the 10° hue band carrying the most colour (chroma-weighted) among the cover's mid-tones, averaged with its
 *     neighbours;
 *  2. chroma: that band's own, capped at [MAX_CHROMA]; lightness: [LIGHTNESS_SCALE] of the band's lightness;
 *  3. saturation kept within [MIN_SATURATION]..[MAX_SATURATION] (a near-grey cover, below [GREY_BELOW], stays grey), lightness
 *     within [MIN_LIGHTNESS]..[MAX_LIGHTNESS];
 *  4. then darker in [LIGHTNESS_STEP] steps until white text reads at ≥ [MIN_WHITE_CONTRAST]:1.
 *
 * Pure ARGB maths (no `android.*`), once per cover off the main thread, so a JVM test pins it and it can be tuned here alone.
 */
internal object AuraFlatGround {

    /** No usable pixel at all. */
    const val FALLBACK_ARGB = 0xFF2A2A2A.toInt()

    const val HUE_BANDS = 36
    const val PIXEL_MIN_LIGHTNESS = 0.12f
    const val PIXEL_MAX_LIGHTNESS = 0.80f
    const val MAX_CHROMA = 43f / 255f
    const val LIGHTNESS_SCALE = 0.65f
    const val MIN_SATURATION = 0.10f
    const val MAX_SATURATION = 0.32f
    const val GREY_BELOW = 0.08f
    const val MIN_LIGHTNESS = 0.22f
    const val MAX_LIGHTNESS = 0.45f
    const val LIGHTNESS_STEP = 0.02f
    const val MIN_WHITE_CONTRAST = 4.5f

    /** At most this many pixels are read per cover (a 100 px decode is 10 000; a larger one from Coil's cache is strided). */
    const val MAX_SAMPLES = 10_000

    /** Stride, in both directions, that keeps a [width]×[height] cover within [MAX_SAMPLES]. */
    fun sampleStep(width: Int, height: Int): Int {
        var step = kotlin.math.ceil(kotlin.math.sqrt(width.toDouble() * height / MAX_SAMPLES)).toInt().coerceAtLeast(1)
        // The rounding up of each side can still add a row and a column: one more step then.
        while (((width + step - 1) / step).toLong() * ((height + step - 1) / step) > MAX_SAMPLES) step++
        return step
    }

    /**
     * The flat ground for a cover given as the first [size] ARGB [pixels] (a sample of it is enough: the caller strides to
     * ≤ [MAX_SAMPLES]; mostly-transparent pixels are skipped). Two passes, no allocation per pixel.
     */
    fun groundArgb(pixels: IntArray, size: Int = pixels.size): Int {
        val bands = FloatArray(HUE_BANDS)
        var count = 0
        var lightnessSum = 0f
        for (i in 0 until size) {
            val argb = pixels[i]
            if ((argb ushr 24) < 0x80) continue
            val lightness = lightnessOf(argb)
            count++
            lightnessSum += lightness
            if (lightness in PIXEL_MIN_LIGHTNESS..PIXEL_MAX_LIGHTNESS) bands[band(hueOf(argb))] += chromaOf(argb)
        }
        if (count == 0) return FALLBACK_ARGB
        var winner = 0
        for (i in 1 until HUE_BANDS) if (bands[i] > bands[winner]) winner = i

        var x = 0.0
        var y = 0.0
        var weight = 0f
        var weightedLightness = 0f
        var weightedChroma = 0f
        if (bands[winner] > 0f) {
            for (i in 0 until size) {
                val argb = pixels[i]
                if ((argb ushr 24) < 0x80) continue
                val lightness = lightnessOf(argb)
                val chroma = chromaOf(argb)
                if (lightness !in PIXEL_MIN_LIGHTNESS..PIXEL_MAX_LIGHTNESS || chroma <= 0f) continue
                val hue = hueOf(argb)
                val distance = abs(band(hue) - winner).let { minOf(it, HUE_BANDS - it) }
                if (distance > 1) continue
                val radians = Math.toRadians(hue.toDouble())
                x += chroma * cos(radians)
                y += chroma * sin(radians)
                weight += chroma
                weightedLightness += chroma * lightness
                weightedChroma += chroma * chroma
            }
        }

        val hue: Float
        var saturation: Float
        var lightness: Float
        if (weight <= 0f) {
            // A black-and-white cover: a neutral ground at the cover's own (scaled) lightness, never an invented hue.
            hue = 0f
            saturation = 0f
            lightness = (lightnessSum / count * LIGHTNESS_SCALE).coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS)
        } else {
            hue = ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
            lightness = (weightedLightness / weight * LIGHTNESS_SCALE).coerceIn(MIN_LIGHTNESS, MAX_LIGHTNESS)
            val chroma = minOf(weightedChroma / weight, MAX_CHROMA)
            saturation = (chroma / (1f - abs(2f * lightness - 1f))).coerceAtMost(1f)
            if (saturation >= GREY_BELOW) saturation = saturation.coerceIn(MIN_SATURATION, MAX_SATURATION)
        }
        var ground = hslToArgb(hue, saturation, lightness)
        while (whiteContrast(ground) < MIN_WHITE_CONTRAST && lightness > 0f) {
            lightness = (lightness - LIGHTNESS_STEP).coerceAtLeast(0f)
            ground = hslToArgb(hue, saturation, lightness)
        }
        return ground
    }

    /** WCAG contrast of white text on [argb]. */
    fun whiteContrast(argb: Int): Float = 1.05f / (relativeLuminance(argb) + 0.05f)

    /**
     * Row 1049 — a tone of this palette for [hue] (degrees) with no cover behind it (the lists' frames): TIDAL's chroma
     * ([MAX_CHROMA], both measured grounds' 43) at the middle of [MIN_LIGHTNESS]..[MAX_LIGHTNESS], its saturation kept within
     * [MIN_SATURATION]..[MAX_SATURATION] (always coloured, never grey), then step 4's darkening until white reads at
     * ≥ [MIN_WHITE_CONTRAST]:1.
     */
    fun toneArgb(hue: Float): Int {
        var lightness = (MIN_LIGHTNESS + MAX_LIGHTNESS) / 2f
        val saturation = (MAX_CHROMA / (1f - abs(2f * lightness - 1f))).coerceIn(MIN_SATURATION, MAX_SATURATION)
        var tone = hslToArgb(hue, saturation, lightness)
        while (whiteContrast(tone) < MIN_WHITE_CONTRAST && lightness > 0f) {
            lightness = (lightness - LIGHTNESS_STEP).coerceAtLeast(0f)
            tone = hslToArgb(hue, saturation, lightness)
        }
        return tone
    }

    /** [hue 0..360, HSL lightness 0..1, chroma (max − min) 0..1] of [argb], for tests. */
    fun hlc(argb: Int): FloatArray = floatArrayOf(hueOf(argb), lightnessOf(argb), chromaOf(argb))

    private fun chromaOf(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (maxOf(r, g, b) - minOf(r, g, b)) / 255f
    }

    private fun lightnessOf(argb: Int): Float {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (maxOf(r, g, b) + minOf(r, g, b)) / 510f
    }

    private fun hueOf(argb: Int): Float {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val max = maxOf(r, g, b)
        val chroma = max - minOf(r, g, b)
        val hue = when {
            chroma <= 0f -> 0f
            max == r -> 60f * (((g - b) / chroma) % 6f)
            max == g -> 60f * ((b - r) / chroma + 2f)
            else -> 60f * ((r - g) / chroma + 4f)
        }
        return if (hue < 0f) hue + 360f else hue
    }

    /** [argb]'s HSL saturation and lightness, for tests. */
    fun saturationAndLightness(argb: Int): Pair<Float, Float> {
        val (_, lightness, chroma) = hlc(argb)
        val saturation = if (chroma <= 0f) 0f else chroma / (1f - abs(2f * lightness - 1f))
        return saturation to lightness
    }

    private fun band(hue: Float): Int = (hue / 360f * HUE_BANDS).toInt().coerceIn(0, HUE_BANDS - 1)

    private fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Int {
        val c = (1f - abs(2f * lightness - 1f)) * saturation
        val hPrime = (hue % 360f) / 60f
        val x = c * (1f - abs(hPrime % 2f - 1f))
        val (r1, g1, b1) = when (hPrime.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = lightness - c / 2f
        fun channel(v: Float) = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(r1) shl 16) or (channel(g1) shl 8) or channel(b1)
    }

    private fun relativeLuminance(argb: Int): Float {
        fun linear(v: Int): Float {
            val c = v / 255f
            return if (c <= 0.03928f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        }
        return 0.2126f * linear((argb shr 16) and 0xFF) +
            0.7152f * linear((argb shr 8) and 0xFF) +
            0.0722f * linear(argb and 0xFF)
    }
}
