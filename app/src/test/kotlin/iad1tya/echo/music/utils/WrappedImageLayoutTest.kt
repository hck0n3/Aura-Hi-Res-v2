package iad1tya.echo.music.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 910 — the shared recap card is a fixed 1080 x 1920 picture. With the 480 px artwork, a five-row list whose
 * rows wrap to three lines ran over the footer and off the bottom. [WrappedImageLayout] shrinks the artwork and the lines
 * and, last of all, leaves lines out, so the block always ends above the footer.
 */
class WrappedImageLayoutTest {
    // A StaticLayout row is about 1.17 x the text size high (the default font's line spacing).
    private fun rows(rows: Int): (Int, Float, Int) -> Float = { _, size, maxLines -> minOf(rows, maxLines) * size * 1.17f }

    // The picture's own numbers: 1920 high, a 96 margin, the 44 px footer (ascent ~ 0.93 x size), a line gap above it.
    private val bottom = 1920f - 96f - 44f * 0.93f - WrappedImageLayout.LINE_GAP

    // The title (96 px) and the subtitle (64 px) start at 260; then 72 before the artwork.
    private fun top(titleRows: Int, subtitleRows: Int) = 260f + titleRows * 96f * 1.17f + 24f + subtitleRows * 64f * 1.17f + 72f

    @Test
    fun `a short card keeps the picture as it always was`() {
        val plan = WrappedImageLayout.plan(top(1, 1), bottom, hasArt = true, lineCount = 5, lineHeight = rows(1))
        assertEquals(WrappedImageLayout.STEPS.first(), plan.step)
        assertEquals(480f, plan.step.artSize)
        assertEquals(5, plan.lineCount)
    }

    @Test
    fun `five rows of three lines no longer run over the footer`() {
        val tall = rows(3)
        val original = WrappedImageLayout.end(top(1, 1), true, WrappedImageLayout.STEPS.first(), 5, tall)
        assertTrue("the case that overflowed before: $original", original > bottom)
        val plan = WrappedImageLayout.plan(top(1, 1), bottom, hasArt = true, lineCount = 5, lineHeight = tall)
        assertEquals("every row still shown", 5, plan.lineCount)
        assertTrue(plan.step.artSize < 480f)
        assertTrue(WrappedImageLayout.end(top(1, 1), true, plan.step, plan.lineCount, tall) <= bottom)
    }

    @Test
    fun `whatever the title, the subtitle and the rows, the block ends above the footer`() {
        for (titleRows in 1..3) for (subtitleRows in 0..3) for (rowRows in 1..3) for (count in 0..8) for (hasArt in listOf(true, false)) {
            val top = top(titleRows, subtitleRows)
            val lineHeight = rows(rowRows)
            val plan = WrappedImageLayout.plan(top, bottom, hasArt, count, lineHeight)
            val end = WrappedImageLayout.end(top, hasArt, plan.step, plan.lineCount, lineHeight)
            assertTrue("t$titleRows s$subtitleRows r$rowRows n$count art=$hasArt ends at $end > $bottom", end <= bottom)
            assertTrue(plan.lineCount in 0..count)
        }
    }

    @Test
    fun `lines are left out only when even the tightest step overflows, and from the end`() {
        val top = 1400f
        val plan = WrappedImageLayout.plan(top, bottom, hasArt = false, lineCount = 8, lineHeight = rows(1))
        assertEquals(WrappedImageLayout.STEPS.last(), plan.step)
        assertTrue(plan.lineCount < 8)
        val oneMore = WrappedImageLayout.end(top, false, plan.step, plan.lineCount + 1, rows(1))
        assertTrue("the next line would have crossed the footer", oneMore > bottom)
    }

    @Test
    fun `the steps go from roomiest to tightest`() {
        WrappedImageLayout.STEPS.zipWithNext().forEach { (a, b) ->
            assertTrue(b.artSize <= a.artSize && b.lineSize <= a.lineSize && b.lineMaxLines <= a.lineMaxLines)
        }
    }
}
