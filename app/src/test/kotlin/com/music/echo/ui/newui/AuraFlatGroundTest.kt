package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows 1022 / 1065 — the new design's flat TIDAL-like ground ([AuraFlatGround]). Pure ARGB maths.
 *
 * Row 1065 (owner 2026-12-10, «más fiel a la portada, estilo TIDAL»): the five covers below are the owner's TIDAL screenshots
 * (rows 1022 and 1034), each as its 32-colour median-cut histogram (colour, share of 400) of the 100 px cover, next to the flat
 * colour TIDAL painted behind it. The row-1022 rule missed three of them by ΔE 6.9 / 26.2 / 18.0 (Oklab × 100; an olive for
 * «El Baúl», a dark navy for «Lluvia», half the colour for the lips); the Oklab rule must stay near all five.
 */
class AuraFlatGroundTest {

    private class Measured(val title: String, val tidal: Int, val swatches: List<Pair<Int, Int>>) {
        val pixels: IntArray get() = swatches.flatMap { (rgb, count) -> List(count) { 0xFF000000.toInt() or rgb } }.toIntArray()
    }

    private val measured = listOf(
        Measured(
            "«Dios bendiga al reggaetón»", tidal = 0xFF6A3523.toInt(),
            swatches = listOf(0x090301 to 104, 0x250901 to 49, 0x4C1907 to 28, 0x6A2C16 to 26, 0x514A3F to 26, 0x341606 to 25,
                0x542A15 to 23, 0x615D54 to 13, 0x793620 to 13, 0xA05038 to 12, 0x8B3C25 to 12, 0x311F13 to 11, 0x362C20 to 11,
                0x615445 to 6, 0x6D6B64 to 6, 0x7F4838 to 3, 0xA16F60 to 3, 0xC37A64 to 3, 0xD09C89 to 3, 0xC88873 to 3,
                0xAF6249 to 3, 0x6C6359 to 3, 0x9F614F to 3, 0xBE6B4E to 3, 0x914736 to 3, 0x7B7873 to 2, 0xDBB1A0 to 2,
                0xA97B6E to 1, 0xEED8CB to 1, 0xE4C0AE to 1, 0x989790 to 1, 0x86847E to 1),
        ),
        Measured(
            "«El Baúl»", tidal = 0xFF25190D.toInt(),
            swatches = listOf(0x0C0C06 to 202, 0x27200F to 50, 0x382912 to 25, 0x5B491C to 13, 0xD9BE58 to 12, 0x4A2B13 to 12,
                0x682E13 to 12, 0xA38439 to 6, 0x9B491E to 6, 0x9D6F2E to 6, 0xE6CE66 to 6, 0xF1D16E to 6, 0x514E37 to 3,
                0x6F612D to 3, 0xC1A949 to 3, 0xD8CAA6 to 3, 0xE2823A to 3, 0xF29D4B to 3, 0xFADA84 to 3, 0xB09942 to 3,
                0x79662D to 3, 0xF3E1B1 to 3, 0x817233 to 2, 0xC86629 to 2, 0xF7DE7B to 2, 0xA39A7B to 1, 0xCD7737 to 1,
                0xE0CF7F to 1, 0x92855B to 1, 0xB3A446 to 1, 0xB5A14F to 1, 0xF6D678 to 1),
        ),
        Measured(
            "«Lluvia (Remix)»", tidal = 0xFF567589.toInt(),
            swatches = listOf(0xF4DAD2 to 96, 0x1477B4 to 53, 0x054B7A to 52, 0xEECEC5 to 40, 0xC1BAB9 to 23, 0xF1D6C6 to 23,
                0xE7C8B8 to 20, 0x397193 to 12, 0xA29B97 to 12, 0x2B85BF to 12, 0x2C4957 to 6, 0x6495B6 to 6, 0xFEA800 to 5,
                0xFDB403 to 5, 0xBC8F1B to 3, 0x6E7E82 to 3, 0x395D75 to 3, 0x95AEBB to 3, 0xEE8C08 to 3, 0xEAB984 to 2,
                0xF3B61E to 2, 0x7C6929 to 2, 0xA3741E to 2, 0x968E5A to 2, 0xBE9C67 to 2, 0x77A7C0 to 2, 0x405C54 to 2,
                0x5C6648 to 1, 0xEE8960 to 1, 0xE8911B to 1, 0x69D4EE to 1, 0x65B3D5 to 1),
        ),
        Measured(
            "«Lover»", tidal = 0xFF5D7388.toInt(),
            swatches = listOf(0xF9BDD9 to 101, 0xFDDBD6 to 99, 0xDACEE1 to 50, 0xD8BDE3 to 25, 0xAEBFDB to 25, 0x6BB7DF to 13,
                0xCABCD3 to 13, 0x93BDE0 to 12, 0xDFACD9 to 6, 0xACA6A7 to 6, 0x82675A to 6, 0xACB2C4 to 6, 0xA28D7F to 3,
                0x8C7B71 to 3, 0xC7ACB9 to 3, 0x6E5D51 to 3, 0x8A91A6 to 3, 0x9E98A7 to 3, 0x4E4942 to 2, 0xA76C6C to 2,
                0xA58F89 to 2, 0xA58379 to 2, 0x74757E to 2, 0xD892B7 to 2, 0x4186C0 to 2, 0x7292BB to 2, 0x61554B to 2,
                0xA68B99 to 1, 0x276399 to 1, 0x48698D to 1, 0xD087A0 to 1, 0xCC7092 to 1),
        ),
        Measured(
            "«The Life of a Showgirl»", tidal = 0xFF315D44.toInt(),
            swatches = listOf(0x4A7349 to 50, 0x436136 to 49, 0x7E8A4D to 26, 0x857139 to 25, 0x3C502B to 25, 0x6AAA88 to 25,
                0x6B783E to 25, 0x56A181 to 25, 0x665529 to 13, 0x1B1F17 to 13, 0x24492D to 13, 0x4A9A7B to 12, 0x686B34 to 12,
                0x9C8D45 to 12, 0xAD4A2F to 7, 0x8BA880 to 6, 0xCFB37A to 6, 0x428C6C to 6, 0x8CC1A1 to 6, 0xA77043 to 6,
                0xB0944C to 6, 0xC9522F to 6, 0xD36D39 to 6, 0xB4CCA9 to 3, 0xBD9457 to 3, 0xD7914E to 3, 0x378869 to 2,
                0x399577 to 2, 0xBDDBC4 to 2, 0xDFEBDA to 1, 0x1F7A65 to 1, 0x238A70 to 1),
        ),
    )

    @Test
    fun `the five measured TIDAL covers - near TIDAL's own ground, none far off`() {
        val distances = measured.map { cover ->
            val ground = AuraFlatGround.groundArgb(cover.pixels)
            val distance = deltaE(ground, cover.tidal)
            assertTrue("${cover.title}: #${hex(ground)} vs TIDAL #${hex(cover.tidal)}, ΔE $distance", distance <= 12f)
            assertRules(ground)
            distance
        }
        // Owner 2026-12-12 (option B, «más de acuerdo con los colores de las portadas»): more of the cover's own colour than TIDAL's,
        // so the mean moves off TIDAL a little (6.3); none may go far off.
        assertTrue("mean ΔE ${distances.average()}", distances.average() <= 7.0)
    }

    @Test
    fun `a dark cover keeps a dark ground, a yellow or gold one goes to TIDAL's amber, never olive`() {
        // «El Baúl»: mostly black, a yellow wall — TIDAL paints a dark brown, the row-1022 rule an olive #685F3D.
        val baul = AuraFlatGround.groundArgb(measured[1].pixels)
        assertTrue("dark like TIDAL's: L ${oklab(baul)[0]}", oklab(baul)[0] <= AuraFlatGround.GROUND_MIN_LIGHTNESS + 0.06f)
        assertNotOlive(baul)
        // Review 2: its lightness into TIDAL's warm range too — ΔE 5.0 (#352311) → 1.7 (#2C1B0C).
        assertTrue("«El Baúl» #${hex(baul)}", deltaE(baul, measured[1].tidal) <= 3f)
        // Review of row 1065 (owner: no olive): bright yellow and gold covers went #817040 / #747544 / #797342 (olive, khaki).
        // Review 3: pure yellow (109.8°) and #808000 went #5C4C28 / #483C1E (86°, 88°) — inside the olive hues again.
        for (yellow in listOf(0xFFF2C21B, 0xFFD4AF37, 0xFFFFFF00, 0xFFFFF176, 0xFFFFD700, 0xFF808000).map { it.toInt() }) {
            val ground = AuraFlatGround.groundArgb(IntArray(200) { yellow })
            assertRules(ground)
            assertNotOlive(ground)
            assertTrue("#${hex(yellow)} → #${hex(ground)}: hue ${hue(ground)}",
                hueDistance(hue(ground), TIDAL_AMBER_HUE) <= 10f || chroma(ground) < AuraFlatGround.PIXEL_MIN_CHROMA)
        }
        // Review of row 1086: option B leaves the yellow-to-green covers exactly where row 1065 put them.
        for ((cover, ground) in listOf(0xFFF2C21B to 0xFF5C3C22, 0xFFFFD700 to 0xFF56381F, 0xFFFFC107 to 0xFF70502D, 0xFFFFFF00 to 0xFF564022)) {
            val got = AuraFlatGround.groundArgb(IntArray(200) { cover.toInt() })
            assertTrue("#${hex(cover.toInt())} → #${hex(got)}, row 1065 gave #${hex(ground.toInt())}", deltaE(got, ground.toInt()) <= 0.5f)
        }
        // Review 2: they all went to the one #5B4023; a pastel and a dark yellow keep their own lightness now.
        val pastel = AuraFlatGround.groundArgb(IntArray(200) { 0xFFFFF176.toInt() })
        val dark = AuraFlatGround.groundArgb(IntArray(200) { 0xFF808000.toInt() })
        assertTrue("#${hex(pastel)} vs #${hex(dark)}", oklab(pastel)[0] >= oklab(dark)[0] + 0.015f)
        assertTrue("#${hex(pastel)} vs #${hex(dark)}", deltaE(pastel, dark) >= 2f)
    }

    @Test
    fun `lime is never olive, the greens keep theirs, and the yellow-to-green hues have no cliff`() {
        // Review 2: #CDDC39 / #C0CA33 / #AFB42B went to #5B4023 (brown) next to #9ACD32's #657A45 — ΔE 16.6 for 0.25° of hue.
        // Review 3: never olive either — they go amber or, still in the olive hues, a warm neutral. Review 4: a dark khaki
        // #474C1B (114.5°, L 0.40) came out #2D281D, hue 86.4° and chroma 0.0205 once rounded to 8 bits — olive by a hair.
        for (lime in listOf(0xFFAFB42B, 0xFFC0CA33, 0xFFCDDC39, 0xFF474C1B).map { it.toInt() }) {
            val ground = AuraFlatGround.groundArgb(IntArray(200) { lime })
            assertRules(ground)
            assertNotOlive(ground)
        }
        val green = AuraFlatGround.groundArgb(IntArray(200) { 0xFF9ACD32.toInt() })
        assertTrue("#${hex(green)}: hue ${hue(green)}", hue(green) >= AuraFlatGround.OLIVE_HUE_MAX && chroma(green) > 0.075f)
        // Neighbouring covers stay near (measured 5.0 / 1.9 / 4.3). #CDDC39 → #9ACD32 is left out: 12° of cover hue apart, a warm
        // neutral (never olive) next to an untouched green, ΔE 17.9 — the quarter-degree sweep below is what pins continuity.
        val chain = listOf(0xFFFFFF00, 0xFFAFB42B, 0xFFC0CA33, 0xFFCDDC39).map { c -> AuraFlatGround.groundArgb(IntArray(200) { c.toInt() }) }
        chain.zipWithNext { a, b -> assertTrue("#${hex(a)} then #${hex(b)}: ΔE ${deltaE(a, b)}", deltaE(a, b) <= 7f) }
        // Every quarter degree of HSL hue from orange to green (measured: at most 2.4; the review-1 rule 16.6), never olive.
        for ((s, l) in listOf(1f to 0.5f, 0.6f to 0.3f, 0.8f to 0.7f, 1f to 0.25f, 0.4f to 0.5f)) {
            var previous = AuraFlatGround.groundArgb(intArrayOf(hslProbe(20f, s, l)))
            for (i in 1..400) {
                val ground = AuraFlatGround.groundArgb(intArrayOf(hslProbe(20f + i * 0.25f, s, l)))
                assertTrue("$s/$l at ${20f + i * 0.25f}: #${hex(previous)} → #${hex(ground)}", deltaE(previous, ground) <= 3f)
                assertNotOlive(ground)
                previous = ground
            }
        }
    }

    @Test
    fun `a saturated cover reaches TIDAL's own most colourful ground, never more`() {
        // Review of row 1065: the cap was 0.07, under TIDAL's own lips ground (C 0.081) — a dark red came out greyer than TIDAL.
        // Owner 2026-12-12 (option B): the cap rises to 0.13, the yellow-to-green hues keep TIDAL's 0.081.
        assertEquals(0.13f, AuraFlatGround.MAX_GROUND_CHROMA, 0.0005f)
        assertEquals(0.081f, AuraFlatGround.TIDAL_MAX_CHROMA, 0.0005f)
        assertTrue(AuraFlatGround.MAX_GROUND_CHROMA >= chroma(0xFF6A3523.toInt()) - 0.001f)
        for (red in listOf(0xFF8B0000, 0xFFFF0000).map { it.toInt() }) {
            val ground = AuraFlatGround.groundArgb(IntArray(200) { red })
            assertRules(ground)
            assertTrue("#${hex(red)} → #${hex(ground)}: chroma ${chroma(ground)}", chroma(ground) > 0.075f)
        }
    }

    /**
     * Olive (review 3): a ground in the olive hues ([AuraFlatGround.OLIVE_HUE_MIN]..[AuraFlatGround.OLIVE_HUE_MAX]) with some colour
     * (≥ [AuraFlatGround.PIXEL_MIN_CHROMA], the recipe's own line for «a pixel with colour»).
     */
    private fun assertNotOlive(ground: Int) {
        if (chroma(ground) < AuraFlatGround.PIXEL_MIN_CHROMA) return
        val h = hue(ground)
        assertTrue("#${hex(ground)} olive: hue $h, chroma ${chroma(ground)}",
            h !in AuraFlatGround.OLIVE_HUE_MIN..AuraFlatGround.OLIVE_HUE_MAX)
    }

    /** TIDAL's own ground for «El Baúl» (`#25190D`): its amber hue. */
    private val TIDAL_AMBER_HUE = 65.5f

    @Test
    fun `a black-and-white cover stays grey, a black one is a dark grey, no pixels is the fallback`() {
        val bw = AuraFlatGround.groundArgb(cover(0xFF101010.toInt() to 300, 0xFFF0F0F0.toInt() to 300, 0xFF808080.toInt() to 100))
        assertTrue(chroma(bw) < 0.005f)
        assertRules(bw)
        val black = AuraFlatGround.groundArgb(cover(0xFF000000.toInt() to 400))
        assertTrue(chroma(black) < 0.005f)
        assertEquals(AuraFlatGround.GROUND_MIN_LIGHTNESS, oklab(black)[0], 0.01f)
        assertEquals(AuraFlatGround.FALLBACK_ARGB, AuraFlatGround.groundArgb(IntArray(0)))
        assertEquals(AuraFlatGround.FALLBACK_ARGB, AuraFlatGround.groundArgb(intArrayOf(0x00FF0000, 0x10FFFFFF)))
    }

    @Test
    fun `every hue at every lightness keeps the clamps, the cover's hue and white text at 4_5 to 1`() {
        for (h in 0 until 360 step 5) {
            for (l in listOf(0.15f, 0.3f, 0.5f, 0.7f)) {
                for (s in listOf(0.2f, 0.6f, 1f)) {
                    val probe = hslProbe(h.toFloat(), s, l)
                    val ground = AuraFlatGround.groundArgb(intArrayOf(probe))
                    assertRules(ground)
                    assertNotOlive(ground)
                    if (chroma(probe) > 0.06f && chroma(ground) > 0.02f) {
                        // A yellow or gold hue moves towards amber by degrees (reviews 2 and 3 of row 1065); every other keeps its own.
                        val want = hue(probe) - AuraFlatGround.AMBER_SHIFT * AuraFlatGround.amberWeight(hue(probe))
                        assertTrue("hue for $h/$s/$l", hueDistance(hue(ground), want) <= 8f)
                    }
                }
            }
        }
    }

    @Test
    fun `the sampler stays within MAX_SAMPLES and only the first size pixels count`() {
        for ((w, h) in listOf(1 to 1, 100 to 100, 101 to 99, 201 to 199, 256 to 256, 1200 to 1200, 1201 to 1199, 4000 to 3000)) {
            val stride = AuraFlatGround.sampleStep(w, h)
            val taken = ((w + stride - 1) / stride).toLong() * ((h + stride - 1) / stride)
            assertTrue("$w×$h → $taken", taken <= AuraFlatGround.MAX_SAMPLES)
        }
        assertEquals(1, AuraFlatGround.sampleStep(100, 100))
        val blue = cover(0xFF3C78C8.toInt() to 50)
        val padded = blue + IntArray(50) { 0xFFE0402A.toInt() }
        assertEquals(AuraFlatGround.groundArgb(blue), AuraFlatGround.groundArgb(padded, blue.size))
    }

    /** The row-1065 clamps every ground keeps: opaque, white text ≥ 4.5:1, Oklab lightness and chroma within their caps. */
    private fun assertRules(ground: Int) {
        assertEquals("opaque", 0xFF, ground ushr 24)
        assertTrue("white text ≥ 4.5:1 on #${hex(ground)}", AuraFlatGround.whiteContrast(ground) >= AuraFlatGround.MIN_WHITE_CONTRAST)
        val (l, _, _) = oklab(ground)
        assertTrue("lightness $l on #${hex(ground)}", l <= AuraFlatGround.GROUND_MAX_LIGHTNESS + 0.01f)
        assertTrue("chroma ${chroma(ground)} on #${hex(ground)}", chroma(ground) <= AuraFlatGround.MAX_GROUND_CHROMA + 0.006f)
    }

    private fun cover(vararg parts: Pair<Int, Int>): IntArray =
        parts.flatMap { (argb, count) -> List(count) { argb } }.toIntArray()

    private fun hex(argb: Int) = "%06X".format(argb and 0xFFFFFF)

    private fun oklab(argb: Int): FloatArray {
        fun linear(v: Int): Double {
            val c = v / 255.0
            return if (c <= 0.04045) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
        }
        val r = linear((argb shr 16) and 0xFF)
        val g = linear((argb shr 8) and 0xFF)
        val b = linear(argb and 0xFF)
        val l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b)
        val m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b)
        val s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b)
        return floatArrayOf(
            (0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s).toFloat(),
            (1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s).toFloat(),
            (0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s).toFloat(),
        )
    }

    private fun chroma(argb: Int) = oklab(argb).let { kotlin.math.hypot(it[1], it[2]) }

    private fun hue(argb: Int) = oklab(argb).let { ((Math.toDegrees(kotlin.math.atan2(it[2], it[1]).toDouble()) + 360.0) % 360.0).toFloat() }

    private fun hueDistance(a: Float, b: Float) = kotlin.math.abs(a - b).let { minOf(it, 360f - it) }

    /** Oklab distance × 100 (ΔE). */
    private fun deltaE(x: Int, y: Int): Float {
        val p = oklab(x)
        val q = oklab(y)
        return 100f * kotlin.math.sqrt((p[0] - q[0]) * (p[0] - q[0]) + (p[1] - q[1]) * (p[1] - q[1]) + (p[2] - q[2]) * (p[2] - q[2]))
    }

    private fun hslProbe(h: Float, s: Float, l: Float): Int {
        val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
        val hp = h / 60f
        val x = c * (1f - kotlin.math.abs(hp % 2f - 1f))
        val (r, g, b) = when (hp.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val m = l - c / 2f
        fun ch(v: Float) = ((v + m) * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
    }
}
