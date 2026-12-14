package iad1tya.echo.music.ui.newui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Row 1090 (fresh review): the «Destacada» grid has three columns on every phone, four with «Pequeño». */
class AuraLibraryFeaturedCellTest {
    /** What `GridCells.Adaptive` draws: floor((width + gap) / (min + gap)). */
    private fun columns(pane: Float, gutter: Float, big: Boolean): Int {
        val cell = auraLibraryFeaturedCellDp(pane, gutter, big)!!
        return ((pane - 2 * gutter + 11f) / (cell + 11f)).toInt()
    }

    @Test
    fun `three columns, four with Pequeño, from 320 to 599 dp`() {
        for (pane in listOf(320f, 360f, 384f, 393f, 412f, 480f, 599f)) {
            for (gutter in listOf(16f, 21f)) {
                assertEquals("$pane/$gutter", 3, columns(pane, gutter, big = true))
                assertEquals("$pane/$gutter", 4, columns(pane, gutter, big = false))
            }
        }
    }

    @Test
    fun `wider panes keep their own sizes`() {
        assertNull(auraLibraryFeaturedCellDp(600f, 16f, true))
    }
}
