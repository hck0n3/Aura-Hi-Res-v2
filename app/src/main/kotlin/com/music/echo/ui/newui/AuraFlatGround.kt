package iad1tya.echo.music.ui.newui

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1022 — the new design's flat, TIDAL-like ground (owner 2026-12-09: «investigues las paletas de colores que utiliza TIDAL
 * para cambiar con las portadas y los reemplaces en Aura… lo más premium posible» and «los mismos colores que maneja el
 * reproductor en pantalla completa… para todo Aura»). TIDAL publishes nothing about it: ONE flat colour per cover.
 *
 * Row 1065 (owner 2026-12-10, «más fiel a la portada, estilo TIDAL»): [groundArgb] works in Oklab now. The row-1022 rule (HSL,
 * fitted to two covers) missed on the owner's three later TIDAL screenshots — measured on the 100 px cover against the ground
 * TIDAL painted next to it (ΔE = Oklab distance × 100): «Dios bendiga al reggaetón» TIDAL `#6A3523`, before `#4A3026` (ΔE 6.9,
 * half the colour), «El Baúl» `#25190D`, before `#685F3D` (ΔE 26.2, an olive), «Lluvia» `#567589`, before `#2A4251` (ΔE 18.0);
 * now `#572B1C` (5.1), `#2C2812` (5.4), `#406A8B` (4.5); «Lover» `#5D7388` and «Showgirl» `#315D44` go from 0.9 / 1.7 to
 * 2.9 / 9.4 (mean 10.7 → 5.4, worst 26.2 → 9.4). The rule:
 *  1. hue: the 15° Oklab hue band (with its two neighbours) carrying the most chroma among the cover's pixels with some colour
 *     ([PIXEL_MIN_CHROMA]) and a lightness a ground can show ([PIXEL_MIN_LIGHTNESS]..[PIXEL_MAX_LIGHTNESS]) — all its coloured
 *     pixels when none has such a lightness (an all-pastel cover);
 *  2. lightness: those pixels' own (chroma-weighted), but never more than [MEDIAN_HEADROOM] above the cover's median — a dark
 *     cover keeps a dark ground — within [GROUND_MIN_LIGHTNESS]..[GROUND_MAX_LIGHTNESS] (TIDAL's darkest and lightest measured);
 *  3. chroma: theirs, at most [MAX_GROUND_CHROMA] and [MAX_RELATIVE_CHROMA] of the most colourful in-gamut colour at that
 *     lightness and hue (TIDAL's highest measured: 0.65, [TIDAL_RELATIVE_CHROMA]; option B raised both, row 1086) — no colour at the gamut's edge, where a dark yellow turns olive;
 *  4. then darker in [GROUND_LIGHTNESS_STEP] steps until white text reads at ≥ [MIN_WHITE_CONTRAST]:1.
 * Review of row 1065 (the owner rejected olive): a yellow or gold hue moves towards TIDAL's own answer to «El Baúl», amber;
 * reviews 2 and 3 made it graded and never olive ([amberWeight], [oliveWeight]: the old 85°..115° switch sent `#F2C21B`,
 * `#FFFF00`, `#FFF176`, `#808000` and the limes all to one brown `#5B4023`, next to `#9ACD32`'s `#657A45` — ΔE 16.6 for 0.25° of
 * hue; now at most 2.4, and no ground of hue 85°..115° with chroma ≥ 0.02): `#F2C21B` `#5C3C22`, `#FFFF00` `#564022`, `#FFF176`
 * `#573D21`, `#808000` `#3C2B16`, limes `#AFB42B` `#46341B`, `#CDDC39` `#48433B` (a warm neutral), `#9ACD32` still `#657A45`;
 * «El Baúl» `#2C2812` → `#352311` → `#2C1B0C` (ΔE 5.4 → 5.0 → 1.7), the other four unchanged. And [MAX_GROUND_CHROMA] is TIDAL's own measured
 * maximum, 0.081 (it was 0.07, under it): a dark red cover `#8B0000` goes `#683831` → `#6D352D`, pure red `#96625A` → `#9B5F56`;
 * on the five, lips 5.1 → 4.9, Lluvia 4.5 → 5.2, Lover 2.9 → 4.0 (more colour than TIDAL's own, the owner's «menos gris»), mean
 * 5.4 → 5.7.
 * A cover with no coloured pixel stays grey. [HUE_BANDS], the pixel window, [MEDIAN_HEADROOM] and [MAX_GROUND_CHROMA] are the
 * best fit on these five (left out one at a time and fitted on the other four: mean ΔE 8.2 on the one left out).
 * [NO VERIFICADO] beyond these five covers.
 *
 * Pure ARGB maths (no `android.*`), once per cover off the main thread, so a JVM test pins it and it can be tuned here alone.
 */
internal object AuraFlatGround {

    /** No usable pixel at all. */
    const val FALLBACK_ARGB = 0xFF2A2A2A.toInt()

    // Row 1065: the cover's ground ([groundArgb]), Oklab lightness and chroma.
    const val HUE_BANDS = 24
    const val PIXEL_MIN_LIGHTNESS = 0.20f
    const val PIXEL_MAX_LIGHTNESS = 0.75f
    const val PIXEL_MIN_CHROMA = 0.02f
    const val GROUND_MIN_LIGHTNESS = 0.23f
    const val GROUND_MAX_LIGHTNESS = 0.55f
    const val MEDIAN_HEADROOM = 0.05f
    // Review of row 1065: TIDAL's most colourful ground measured (the lips', C 0.081; it was 0.07, below TIDAL's own).
    // Owner 2026-12-12 («quiero que esa paleta la mejores, que quede más de acuerdo con los colores de las portadas»), option B of
    // the comparison page («Más color + el que más se ve»): the cover's own colour, 1.6× its measured chroma, up to 0.13 and 85 % of
    // the most colourful in-gamut colour (white text still reads, step 4 below); the hue the cover SHOWS most wins.
    const val MAX_GROUND_CHROMA = 0.13f
    const val MAX_RELATIVE_CHROMA = 0.85f
    const val CHROMA_BOOST = 1.6f

    // Option B's vote by area: a clearly coloured pixel counts 1, a faint one [AREA_VOTE_FAINT], so a large field of one colour
    // beats a few very saturated details (a small red logo on a blue cover).
    const val AREA_VOTE_CHROMA = 0.04f
    const val AREA_VOTE_FAINT = 0.25f

    // The yellow-to-green hues keep row 1065's recipe whole (TIDAL's cap [TIDAL_MAX_CHROMA], no boost): its amber and olive rules
    // are tuned there and B's extra colour made them jump between neighbouring covers. B's extra fades in by a raised cosine from
    // [YELLOW_GREEN_FULL_MIN]..[YELLOW_GREEN_FULL_MAX] out to [YELLOW_GREEN_FROM] and [YELLOW_GREEN_TO].
    const val TIDAL_MAX_CHROMA = 0.081f
    const val TIDAL_RELATIVE_CHROMA = 0.65f
    const val YELLOW_GREEN_FROM = 55f
    const val YELLOW_GREEN_FULL_MIN = 75f
    const val YELLOW_GREEN_FULL_MAX = 125f
    const val YELLOW_GREEN_TO = 145f
    const val GROUND_LIGHTNESS_STEP = 0.01f
    const val MIN_WHITE_CONTRAST = 4.5f

    // Row 1065 (review 3): a yellow / gold cover ([amberWeight]: 0 at [AMBER_FROM_MIN] and [AMBER_FROM_MAX], whole on
    // [AMBER_FULL_MIN]..[AMBER_FULL_MAX], pure yellow 109.8° included) moves its hue down by [AMBER_SHIFT] towards TIDAL's «El Baúl»
    // amber (65.5°) and its lightness into TIDAL's warm grounds' range (up to the lips', L 0.394).
    const val AMBER_FROM_MIN = 75f
    const val AMBER_FULL_MIN = 95f
    const val AMBER_FULL_MAX = 112f
    const val AMBER_FROM_MAX = 125f
    const val AMBER_SHIFT = 37f
    const val WARM_MAX_LIGHTNESS = 0.394f
    // Row 1065 (review 3): a ground still in the olive hues ([OLIVE_HUE_MIN]..[OLIVE_HUE_MAX]) fades to [OLIVE_MAX_CHROMA], a warm
    // neutral: under [PIXEL_MIN_CHROMA] (the recipe's own «no colour») by 8-bit rounding's ~0.004, and whole [OLIVE_HUE_MARGIN]
    // outside the band too (rounding moves a grey-ish ground's hue that much: 3° left #474C1B olive, review 4; with 4° an
    // exhaustive sweep of every 8-bit cover colour of hue 60°..135° gives no olive ground, the most chroma in the band 0.0174);
    // faded in from 75° and out by 125°.
    const val OLIVE_HUE_MIN = 85f
    const val OLIVE_HUE_MAX = 115f
    const val OLIVE_MAX_CHROMA = 0.015f
    const val OLIVE_HUE_MARGIN = 4f
    const val OLIVE_FADE_MIN = 75f
    const val OLIVE_FADE_MAX = 125f

    // Row 1049: the lists' frames' tones ([toneArgb]), HSL — unchanged.
    const val MAX_CHROMA = 43f / 255f
    const val MIN_SATURATION = 0.10f
    const val MAX_SATURATION = 0.32f
    const val MIN_LIGHTNESS = 0.22f
    const val MAX_LIGHTNESS = 0.45f
    const val LIGHTNESS_STEP = 0.02f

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
        // The same votes from every lightness: only for a cover with no colour a ground can show (all pastel, all bright yellow).
        val anyLightnessBands = FloatArray(HUE_BANDS)
        val lightnessHistogram = IntArray(LIGHTNESS_BINS)
        val lab = FloatArray(3)
        var count = 0
        var lightnessSum = 0f
        for (i in 0 until size) {
            val argb = pixels[i]
            if ((argb ushr 24) < 0x80) continue
            oklab(argb, lab)
            count++
            lightnessSum += lab[0]
            lightnessHistogram[(lab[0] * LIGHTNESS_BINS).toInt().coerceIn(0, LIGHTNESS_BINS - 1)]++
            val chroma = hypot(lab[1], lab[2])
            if (chroma < PIXEL_MIN_CHROMA) continue
            val hueBand = band(oklabHue(lab[1], lab[2]))
            val vote = if (chroma >= AREA_VOTE_CHROMA) 1f else AREA_VOTE_FAINT
            anyLightnessBands[hueBand] += vote
            if (lab[0] in PIXEL_MIN_LIGHTNESS..PIXEL_MAX_LIGHTNESS) bands[hueBand] += vote
        }
        if (count == 0) return FALLBACK_ARGB
        val anyLightness = bands.none { it > 0f }
        val votes = if (anyLightness) anyLightnessBands else bands
        var winner = 0
        for (i in 1 until HUE_BANDS) if (bandWithNeighbours(votes, i) > bandWithNeighbours(votes, winner)) winner = i

        var a = 0f
        var b = 0f
        var weight = 0f
        var weightedLightness = 0f
        var weightedChroma = 0f
        if (votes.any { it > 0f }) {
            for (i in 0 until size) {
                val argb = pixels[i]
                if ((argb ushr 24) < 0x80) continue
                oklab(argb, lab)
                val chroma = hypot(lab[1], lab[2])
                if (chroma < PIXEL_MIN_CHROMA || (!anyLightness && lab[0] !in PIXEL_MIN_LIGHTNESS..PIXEL_MAX_LIGHTNESS)) continue
                val distance = abs(band(oklabHue(lab[1], lab[2])) - winner).let { minOf(it, HUE_BANDS - it) }
                if (distance > 1) continue
                a += lab[1] * chroma
                b += lab[2] * chroma
                weight += chroma
                weightedLightness += lab[0] * chroma
                weightedChroma += chroma * chroma
            }
        }

        // The median lightness (the histogram's), so a mostly dark cover keeps a dark ground.
        var below = 0
        var medianBin = 0
        while (medianBin < LIGHTNESS_BINS - 1 && below + lightnessHistogram[medianBin] <= count / 2) {
            below += lightnessHistogram[medianBin++]
        }
        val darkCeiling = (medianBin + 0.5f) / LIGHTNESS_BINS + MEDIAN_HEADROOM

        var hue = 0f
        var chroma = 0f
        var lightness: Float
        // Review of row 1086: how far the cover's OWN hue (before the amber shift below) keeps row 1065's recipe, for the boost,
        // the cap and the gamut share alike — a gold cover shifted towards amber kept TIDAL's boost but lost its cap.
        var keep = 0f
        if (weight <= 0f) {
            // A black-and-white cover: a neutral ground at the cover's own lightness, never an invented hue.
            lightness = minOf(lightnessSum / count, darkCeiling)
        } else {
            hue = oklabHue(a, b)
            lightness = minOf(weightedLightness / weight, darkCeiling)
            keep = yellowGreenWeight(hue)
            chroma = weightedChroma / weight * (1f + (CHROMA_BOOST - 1f) * (1f - keep))
        }
        // The cover's own lightness, into TIDAL's warm range: a pastel yellow stays lighter than a dark one.
        val warm = GROUND_MIN_LIGHTNESS + (lightness.coerceIn(GROUND_MIN_LIGHTNESS, 1f) - GROUND_MIN_LIGHTNESS) *
            (WARM_MAX_LIGHTNESS - GROUND_MIN_LIGHTNESS) / (1f - GROUND_MIN_LIGHTNESS)
        lightness = lightness.coerceIn(GROUND_MIN_LIGHTNESS, GROUND_MAX_LIGHTNESS)
        val amber = amberWeight(hue)
        lightness += (warm - lightness) * amber
        hue -= AMBER_SHIFT * amber
        val chromaCap = TIDAL_MAX_CHROMA - (TIDAL_MAX_CHROMA - OLIVE_MAX_CHROMA) * oliveWeight(hue) +
            (MAX_GROUND_CHROMA - TIDAL_MAX_CHROMA) * (1f - keep)
        val relative = TIDAL_RELATIVE_CHROMA + (MAX_RELATIVE_CHROMA - TIDAL_RELATIVE_CHROMA) * (1f - keep)
        while (true) {
            val ground = oklchToArgb(lightness, minOf(chroma, chromaCap, relative * maxChroma(lightness, hue)), hue)
            if (whiteContrast(ground) >= MIN_WHITE_CONTRAST || lightness <= 0f) return ground
            lightness = (lightness - GROUND_LIGHTNESS_STEP).coerceAtLeast(0f)
        }
    }

    private const val LIGHTNESS_BINS = 256

    /** How far a [hue] is a yellow-to-green one, where row 1065's recipe stays whole (see [TIDAL_MAX_CHROMA]). */
    fun yellowGreenWeight(hue: Float): Float =
        plateau(hue, YELLOW_GREEN_FROM, YELLOW_GREEN_FULL_MIN, YELLOW_GREEN_FULL_MAX, YELLOW_GREEN_TO)

    /** How far a cover's [hue] is a yellow / gold one: 1 on [AMBER_FULL_MIN]..[AMBER_FULL_MAX], 0 outside the edges, a raised cosine between. */
    fun amberWeight(hue: Float): Float = plateau(hue, AMBER_FROM_MIN, AMBER_FULL_MIN, AMBER_FULL_MAX, AMBER_FROM_MAX)

    /** How far a ground's [hue] is an olive one: 1 on [OLIVE_HUE_MIN]..[OLIVE_HUE_MAX] and [OLIVE_HUE_MARGIN] around it, 0 outside the fades, a raised cosine between. */
    fun oliveWeight(hue: Float): Float =
        plateau(hue, OLIVE_FADE_MIN, OLIVE_HUE_MIN - OLIVE_HUE_MARGIN, OLIVE_HUE_MAX + OLIVE_HUE_MARGIN, OLIVE_FADE_MAX)

    private fun plateau(hue: Float, from: Float, fullFrom: Float, fullTo: Float, to: Float): Float {
        if (hue <= from || hue >= to) return 0f
        if (hue in fullFrom..fullTo) return 1f
        val t = if (hue < fullFrom) (hue - from) / (fullFrom - from) else (to - hue) / (to - fullTo)
        return 0.5f - 0.5f * cos(Math.PI * t).toFloat()
    }

    private fun bandWithNeighbours(bands: FloatArray, i: Int): Float =
        bands[(i + HUE_BANDS - 1) % HUE_BANDS] + bands[i] + bands[(i + 1) % HUE_BANDS]

    private fun band(hue: Float): Int = (hue / 360f * HUE_BANDS).toInt().coerceIn(0, HUE_BANDS - 1)

    private fun oklabHue(a: Float, b: Float): Float = ((Math.toDegrees(atan2(b, a).toDouble()) + 360.0) % 360.0).toFloat()

    /** sRGB channel (0..255) → linear light, once. */
    private val linearOf = FloatArray(256) {
        val c = it / 255f
        if (c <= 0.04045f) c / 12.92f else Math.pow(((c + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
    }

    /** [argb] → Oklab (L, a, b) into [out] (Björn Ottosson's matrices). */
    private fun oklab(argb: Int, out: FloatArray) {
        val r = linearOf[(argb shr 16) and 0xFF]
        val g = linearOf[(argb shr 8) and 0xFF]
        val bl = linearOf[argb and 0xFF]
        val l = cbrt(0.4122214708f * r + 0.5363325363f * g + 0.0514459929f * bl)
        val m = cbrt(0.2119034982f * r + 0.6806995451f * g + 0.1073969566f * bl)
        val s = cbrt(0.0883024619f * r + 0.2817188376f * g + 0.6299787005f * bl)
        out[0] = 0.2104542553f * l + 0.7936177850f * m - 0.0040720468f * s
        out[1] = 1.9779984951f * l - 2.4285922050f * m + 0.4505937099f * s
        out[2] = 0.0259040371f * l + 0.7827717662f * m - 0.8086757660f * s
    }

    /** Oklab → encoded sRGB (0..1, unclamped) into [out]. */
    private fun srgbOf(lightness: Float, a: Float, b: Float, out: FloatArray) {
        val l = lightness + 0.3963377774f * a + 0.2158037573f * b
        val m = lightness - 0.1055613458f * a - 0.0638541728f * b
        val s = lightness - 0.0894841775f * a - 1.2914855480f * b
        val l3 = l * l * l
        val m3 = m * m * m
        val s3 = s * s * s
        out[0] = encode(4.0767416621f * l3 - 3.3077115913f * m3 + 0.2309699292f * s3)
        out[1] = encode(-1.2684380046f * l3 + 2.6097574011f * m3 - 0.3413193965f * s3)
        out[2] = encode(-0.0041960863f * l3 - 0.7034186147f * m3 + 1.7076147010f * s3)
    }

    private fun encode(linear: Float): Float =
        if (linear <= 0.0031308f) 12.92f * linear else (1.055 * Math.pow(linear.toDouble(), 1.0 / 2.4) - 0.055).toFloat()

    /** The most chroma an sRGB colour of Oklab [lightness] and [hue] can have (bisection, once per cover). */
    private fun maxChroma(lightness: Float, hue: Float): Float {
        val radians = Math.toRadians(hue.toDouble())
        val cosine = cos(radians).toFloat()
        val sine = sin(radians).toFloat()
        val rgb = FloatArray(3)
        var low = 0f
        var high = 0.4f
        repeat(20) {
            val mid = (low + high) / 2f
            srgbOf(lightness, mid * cosine, mid * sine, rgb)
            if (rgb.all { it in -1e-4f..1.0001f }) low = mid else high = mid
        }
        return low
    }

    private fun oklchToArgb(lightness: Float, chroma: Float, hue: Float): Int {
        val radians = Math.toRadians(hue.toDouble())
        val rgb = FloatArray(3)
        srgbOf(lightness, chroma * cos(radians).toFloat(), chroma * sin(radians).toFloat(), rgb)
        fun channel(v: Float) = (v * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (channel(rgb[0]) shl 16) or (channel(rgb[1]) shl 8) or channel(rgb[2])
    }

    /** WCAG contrast of white text on [argb]. */
    fun whiteContrast(argb: Int): Float = 1.05f / (relativeLuminance(argb) + 0.05f)

    /**
     * Row 1049 — a tone of this palette for [hue] (degrees) with no cover behind it (the lists' frames): TIDAL's chroma
     * ([MAX_CHROMA], both measured grounds' 43) at the middle of [MIN_LIGHTNESS]..[MAX_LIGHTNESS], its saturation kept within
     * [MIN_SATURATION]..[MAX_SATURATION] (always coloured, never grey), then darker in [LIGHTNESS_STEP] steps until white reads at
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
