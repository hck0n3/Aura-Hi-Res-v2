package iad1tya.echo.music.ui.screens.equalizer.axion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1144: «Estudio» (row 1132) with large font. The band labels under the curve never overlap (their text stops
 * growing at 1.5× and they are thinned out when they still do not fit), and the Auto-EQ row puts «Quitar Auto-EQ»
 * under its title with large font so the title wraps to its two lines instead of being cut.
 */
class EqLargeFontGuardTest {
    private val root: java.io.File by lazy {
        generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .firstOrNull { java.io.File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val screen: String by lazy {
        java.io.File(root, "app/src/main/kotlin/com/music/echo/ui/screens/equalizer/axion/AxionEqScreen.kt").readText()
    }

    /** The curve's band X positions on a curve [width] wide with a 14 dp inset (as [eqCurveX] places them). */
    private fun xs(width: Float, inset: Float = 14f) = FloatArray(10) { inset + (width - 2f * inset) * it / 9f }

    /** Rough label widths (≈ 0.55 em a character) for "31" … "16k" at [textSize]. */
    private fun widths(textSize: Float) =
        listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k").map { it.length * 0.55f * textSize }.toFloatArray()

    private fun assertNoOverlap(xs: FloatArray, widths: FloatArray, gap: Float, shown: BooleanArray) {
        val on = shown.indices.filter { shown[it] }
        for (a in on) for (b in on) if (a < b) {
            assertTrue("labels $a and $b overlap", xs[b] - xs[a] >= (widths[a] + widths[b]) / 2f + gap)
        }
    }

    /** A 360 dp phone: 360 − 2·16 (page) − 2·12 (panel) = 304 dp of curve. */
    private val phoneCurve = 304f

    @Test
    fun `at normal font on a phone every label is drawn`() {
        val x = xs(phoneCurve)
        val w = widths(10f)
        assertTrue(eqCurveLabelsShown(x, w, 4f, selected = 3).all { it })
    }

    @Test
    fun `at the capped size on a 360 dp phone every label still fits`() {
        val x = xs(phoneCurve)
        val w = widths(15f) // 10 sp capped at 1.5×
        val shown = eqCurveLabelsShown(x, w, 4f, selected = 3)
        assertNoOverlap(x, w, 4f, shown)
        assertTrue(shown.all { it })
    }

    @Test
    fun `labels too wide for their columns are thinned out and never overlap`() {
        val x = xs(phoneCurve)
        val w = widths(20f) // what 200 % font gave before the cap
        for (selected in -1 until 10) {
            val shown = eqCurveLabelsShown(x, w, 4f, selected)
            assertNoOverlap(x, w, 4f, shown)
            if (selected >= 0) assertTrue("the selected band is always named", shown[selected])
            assertFalse("some labels must go at this size", shown.all { it })
        }
    }

    @Test
    fun `no width ever makes labels overlap`() {
        for (width in listOf(120f, 200f, 260f, 300f, 400f, 600f)) for (size in listOf(8f, 10f, 15f, 20f, 30f)) {
            val x = xs(width)
            val w = widths(size)
            for (selected in -1 until 10) assertNoOverlap(x, w, 4f, eqCurveLabelsShown(x, w, 4f, selected))
        }
    }

    @Test
    fun `nothing selected gives an even stride from the first band`() {
        val shown = eqCurveLabelsShown(xs(phoneCurve), widths(20f), 4f, selected = -1)
        assertTrue(shown[0])
        val stride = shown.indexOfFirst { it }.let { first -> (first + 1 until 10).first { shown[it] } - first }
        for (i in 0 until 10) assertEquals(i % stride == 0, shown[i])
    }

    @Test
    fun `the label canvas uses the cap and the thinning`() {
        val labels = screen.substringAfter("private fun EqCurveFrequencyLabels(").substringBefore("internal fun eqCurveLabelsShown(")
        assertTrue(labels.contains("textSize = minOf(10.sp.toPx(), (10f * EQ_CURVE_LABEL_MAX_FONT_SCALE).dp.toPx())"))
        assertTrue(labels.contains("val shown = eqCurveLabelsShown(xs, widths, EQ_CURVE_LABEL_GAP.toPx(), selectedBand)"))
        assertTrue(labels.contains("if (!shown[i]) continue"))
        assertTrue(screen.contains("minOf(16.sp.toDp(), (16f * EQ_CURVE_LABEL_MAX_FONT_SCALE).dp)"))
    }

    @Test
    fun `the group row puts its trailing control under the title with large font`() {
        val row = screen.substringAfter("private fun EqGroupRow(").substringBefore("private fun EqGroupSlot(")
        assertTrue(row.contains("val trailingBelow = trailing != null && LocalDensity.current.fontScale >= 1.3f"))
        assertTrue(row.contains("if (trailingBelow) trailing?.invoke()"))
        assertTrue(row.contains("if (!trailingBelow) trailing?.invoke()"))
    }
}
