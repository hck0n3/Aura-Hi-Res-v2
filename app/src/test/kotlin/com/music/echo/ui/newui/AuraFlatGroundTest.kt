package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1022 — the new design's flat TIDAL-like ground ([AuraFlatGround]). Pure ARGB maths. The two «TIDAL» cases are rough
 * stand-ins for the covers of the owner's screenshots (Lover: mostly pale pink with a blue sky; The Life of a Showgirl: teal
 * water, olive and an orange title), and TIDAL's grounds were measured on those screenshots: `#5D7388` and `#315D44`.
 */
class AuraFlatGroundTest {

    private fun cover(vararg parts: Pair<Int, Int>): IntArray =
        parts.flatMap { (argb, count) -> List(count) { argb } }.toIntArray()

    private fun hue(argb: Int) = AuraFlatGround.hlc(argb)[0]

    private fun hueDistance(a: Float, b: Float) = kotlin.math.abs(a - b).let { minOf(it, 360f - it) }

    private fun assertTidalRules(ground: Int) {
        val (saturation, lightness) = AuraFlatGround.saturationAndLightness(ground)
        assertEquals("opaque", 0xFF, ground ushr 24)
        assertTrue("white text ≥ 4.5:1 on ${Integer.toHexString(ground)}", AuraFlatGround.whiteContrast(ground) >= 4.5f)
        assertTrue("lightness ≤ 0.45 (${lightness})", lightness <= AuraFlatGround.MAX_LIGHTNESS + 0.01f)
        if (saturation >= AuraFlatGround.GREY_BELOW) {
            assertTrue("saturation 0.10..0.32 ($saturation)", saturation in 0.09f..0.34f)
        }
    }

    @Test
    fun `Lover-like cover - the sky's blue, not the larger pale pink, like TIDAL's 5D7388`() {
        val ground = AuraFlatGround.groundArgb(
            cover(0xFFFBCCD8.toInt() to 500, 0xFFDACEE1.toInt() to 120, 0xFF6BB7DF.toInt() to 60, 0xFF93BDE0.toInt() to 40, 0xFF4186C0.toInt() to 10),
        )
        assertTrue("hue ${hue(ground)}", hueDistance(hue(ground), 209f) <= 12f)
        val (saturation, lightness) = AuraFlatGround.saturationAndLightness(ground)
        assertTrue("saturation $saturation", saturation in 0.12f..0.32f)
        assertTrue("lightness $lightness", lightness in 0.36f..0.45f)
        assertTidalRules(ground)
    }

    @Test
    fun `Showgirl-like cover - the water's green, like TIDAL's 315D44`() {
        val ground = AuraFlatGround.groundArgb(
            cover(0xFF56A181.toInt() to 300, 0xFF4A9A7B.toInt() to 200, 0xFF2F8A6E.toInt() to 100, 0xFF7E8A4D.toInt() to 150, 0xFFCE6034.toInt() to 60),
        )
        assertTrue("hue ${hue(ground)}", hueDistance(hue(ground), 150f) <= 12f)
        val (_, lightness) = AuraFlatGround.saturationAndLightness(ground)
        assertTrue("lightness $lightness", lightness in 0.24f..0.34f)
        assertTidalRules(ground)
    }

    @Test
    fun `a black-and-white cover stays grey, a black one is a dark grey, no pixels is the fallback`() {
        val bw = AuraFlatGround.groundArgb(cover(0xFF101010.toInt() to 300, 0xFFF0F0F0.toInt() to 300, 0xFF808080.toInt() to 100))
        assertEquals(0f, AuraFlatGround.saturationAndLightness(bw).first, 0.001f)
        assertTidalRules(bw)
        val black = AuraFlatGround.groundArgb(cover(0xFF000000.toInt() to 400))
        assertEquals(0xFF383838.toInt(), black)
        assertEquals(AuraFlatGround.FALLBACK_ARGB, AuraFlatGround.groundArgb(IntArray(0)))
        assertEquals(AuraFlatGround.FALLBACK_ARGB, AuraFlatGround.groundArgb(intArrayOf(0x00FF0000, 0x10FFFFFF)))
    }

    @Test
    fun `every hue at every lightness keeps the clamps and white text at 4_5 to 1`() {
        for (h in 0 until 360 step 5) {
            for (l in listOf(0.15f, 0.3f, 0.5f, 0.7f)) {
                for (s in listOf(0.2f, 0.6f, 1f)) {
                    val c = (1f - kotlin.math.abs(2f * l - 1f)) * s
                    val seed = AuraFlatGround.groundArgb(intArrayOf(hslProbe(h.toFloat(), s, l)))
                    assertTidalRules(seed)
                    if (c > 0.15f) assertTrue("hue kept for $h", hueDistance(hue(seed), h.toFloat()) <= 8f)
                }
            }
        }
    }

    @Test
    fun `a bright yellow cover is darkened until white reads`() {
        val ground = AuraFlatGround.groundArgb(cover(0xFFF2C21B.toInt() to 200))
        assertTidalRules(ground)
        assertTrue(AuraFlatGround.saturationAndLightness(ground).second < AuraFlatGround.MAX_LIGHTNESS)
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
