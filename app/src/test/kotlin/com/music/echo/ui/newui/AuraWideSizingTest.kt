package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1133 (owner 2026-12-13, «no aprovecha los espacios… asociar con los tamaños de Apple Music en todos los dispositivos»): the
 * one sizing rule of the new design's shelves and grids on a wide pane (AuraWideSizing.kt), pinned as the table the owner
 * approved with the mockups (mock20): items per row by band, the margin and gap, the shelf width with 30 % of the next item
 * peeking, and the grid width that fills the row. A phone-width pane keeps today's sizes.
 */
class AuraWideSizingTest {

    private val delta = 0.01f

    private data class Row(val pane: Float, val margin: Float, val gap: Float, val covers: Int, val artists: Int, val videos: Int, val songs: Int)

    private val table = listOf(
        Row(600f, 24f, 18f, 3, 5, 2, 2),
        Row(690f, 24f, 18f, 3, 5, 2, 2),
        Row(800f, 24f, 18f, 3, 5, 2, 2),
        Row(840f, 24f, 18f, 4, 6, 2, 3),
        Row(1024f, 40f, 20f, 4, 6, 2, 3),
        Row(1194f, 40f, 20f, 5, 8, 3, 3),
        Row(1280f, 40f, 20f, 5, 8, 3, 3),
        Row(1366f, 40f, 20f, 5, 8, 3, 3),
    )

    @Test
    fun `a phone-width pane keeps today's sizes`() {
        for (pane in listOf(0f, 360f, 411f, 599.9f)) {
            assertNull("$pane", auraWideBandOf(pane))
            for (item in AuraWideItem.entries) {
                assertNull("$pane $item", auraWideItemsPerRow(pane, item))
                assertNull("$pane $item", auraWideShelfItemWidthDp(pane, item))
                assertNull("$pane $item", auraWideGridItemWidthDp(pane, item))
            }
        }
        // The new Inicio's fixed phone cards, unchanged at 360 dp and by default.
        assertEquals(150.dp, auraNewHomeCardWidth(AuraContentKind.Album, 1f, 360f))
        assertEquals(150.dp, auraNewHomeCardWidth(AuraContentKind.Artist, 1f, 360f))
        assertEquals(248.dp, auraNewHomeCardWidth(AuraContentKind.Video, 1f, 360f))
        assertEquals(150.dp, auraNewHomeCardWidth(AuraContentKind.Album, 1f))
    }

    @Test
    fun `items per row, margin and gap follow the approved table`() {
        for (row in table) {
            val band = auraWideBandOf(row.pane) ?: error("no band at ${row.pane}")
            assertEquals("${row.pane}", row.margin, band.marginDp, 0f)
            assertEquals("${row.pane}", row.gap, band.gapDp, 0f)
            assertEquals("${row.pane}", row.covers, auraWideItemsPerRow(row.pane, AuraWideItem.Cover))
            assertEquals("${row.pane}", row.artists, auraWideItemsPerRow(row.pane, AuraWideItem.Artist))
            assertEquals("${row.pane}", row.videos, auraWideItemsPerRow(row.pane, AuraWideItem.Video))
            assertEquals("${row.pane}", row.songs, auraWideItemsPerRow(row.pane, AuraWideItem.SongColumn))
            assertEquals("${row.pane}", row.covers, auraWideGridColumns(row.pane, AuraWideItem.Cover))
        }
        // The band edges: 839 / 840, 999 / 1000, 1099 / 1100.
        assertEquals(3, auraWideItemsPerRow(839f, AuraWideItem.Cover))
        assertEquals(4, auraWideItemsPerRow(840f, AuraWideItem.Cover))
        assertEquals(24f, auraWideBandOf(999f)!!.marginDp, 0f)
        assertEquals(40f, auraWideBandOf(1000f)!!.marginDp, 0f)
        assertEquals(4, auraWideItemsPerRow(1099f, AuraWideItem.Cover))
        assertEquals(5, auraWideItemsPerRow(1100f, AuraWideItem.Cover))
    }

    @Test
    fun `a shelf shows N items and 30 percent of the next one`() {
        for (row in table) {
            for ((item, n) in listOf(AuraWideItem.Cover to row.covers, AuraWideItem.Artist to row.artists, AuraWideItem.Video to row.videos)) {
                val w = auraWideShelfItemWidthDp(row.pane, item) ?: error("no width")
                assertEquals("${row.pane} $item", (row.pane - row.margin - n * row.gap) / (n + 0.3f), w, delta)
                // margin + N × (item + gap) + 0.3 item = the pane.
                assertEquals("${row.pane} $item", row.pane, row.margin + n * (w + row.gap) + 0.3f * w, delta)
            }
        }
        // The mockups' measures (mock20 README): Fold 690 → 185, tablet in portrait 800 → 218, in landscape 1280 → 215.
        assertEquals(185.45f, auraWideShelfItemWidthDp(690f, AuraWideItem.Cover)!!, delta)
        assertEquals(108.68f, auraWideShelfItemWidthDp(690f, AuraWideItem.Artist)!!, delta)
        assertEquals(273.91f, auraWideShelfItemWidthDp(690f, AuraWideItem.Video)!!, delta)
        assertEquals(218.79f, auraWideShelfItemWidthDp(800f, AuraWideItem.Cover)!!, delta)
        assertEquals(215.09f, auraWideShelfItemWidthDp(1280f, AuraWideItem.Cover)!!, delta)
        assertEquals(130.12f, auraWideShelfItemWidthDp(1280f, AuraWideItem.Artist)!!, delta)
        assertEquals(357.58f, auraWideShelfItemWidthDp(1280f, AuraWideItem.Video)!!, delta)
        // Apple Music's own album cover at 1194 dp is 198.5 dp.
        assertEquals(198.87f, auraWideShelfItemWidthDp(1194f, AuraWideItem.Cover)!!, delta)
        // Song columns show a sliver (12 %) of the next column.
        assertEquals((690f - 24f - 2 * 18f) / 2.12f, auraWideShelfItemWidthDp(690f, AuraWideItem.SongColumn)!!, delta)
    }

    @Test
    fun `a grid fills the row exactly between its margins`() {
        for (row in table) {
            val n = row.covers
            val w = auraWideGridItemWidthDp(row.pane, AuraWideItem.Cover) ?: error("no width")
            assertEquals("${row.pane}", row.pane, 2 * row.margin + n * w + (n - 1) * row.gap, delta)
        }
    }

    @Test
    fun `covers stay bounded on every wide pane up to a large tablet, and the user scale still applies`() {
        var pane = 600f
        while (pane <= 1366f) {
            val w = auraWideShelfItemWidthDp(pane, AuraWideItem.Cover)!!
            assertTrue("$pane → $w", w in 150f..232f)
            pane += 1f
        }
        assertEquals(185.45f * 0.8f, auraNewHomeCardWidth(AuraContentKind.Album, 0.8f, 690f).value, delta)
        assertEquals(108.68f, auraNewHomeCardWidth(AuraContentKind.Artist, 1f, 690f).value, delta)
        assertEquals(273.91f, auraNewHomeCardWidth(AuraContentKind.Video, 1f, 690f).value, delta)
        assertEquals(AuraWideItem.Cover, auraWideItemOf(AuraContentKind.Single))
        assertEquals(AuraWideItem.Cover, auraWideItemOf(AuraContentKind.Song))
    }

    /** Row 1146: past 1366 dp items keep their 1366 dp size and more of them fit, instead of growing to ~328 dp at 1920. */
    @Test
    fun `past 1366 dp items stop growing and more of them fit`() {
        assertEquals(1366f, AURA_WIDE_ITEM_CAP_PANE_DP, 0f)
        val shelfCap = AuraWideItem.entries.filter { it != AuraWideItem.SongColumn }
            .associateWith { auraWideShelfItemWidthDp(1366f, it)!! }
        assertEquals(231.32f, shelfCap.getValue(AuraWideItem.Cover), delta)
        assertEquals(140.48f, shelfCap.getValue(AuraWideItem.Artist), delta)
        assertEquals(383.64f, shelfCap.getValue(AuraWideItem.Video), delta)
        val gridCap = auraWideGridItemWidthDp(1366f, AuraWideItem.Cover)!!
        assertEquals(241.2f, gridCap, delta)
        // The 1920 dp case of the review: covers were ~328 dp.
        assertEquals(231.32f, auraWideShelfItemWidthDp(1920f, AuraWideItem.Cover)!!, delta)
        assertEquals(8, auraWideGridColumns(1920f, AuraWideItem.Cover))
        assertEquals(212.5f, auraWideGridItemWidthDp(1920f, AuraWideItem.Cover)!!, delta)
        var previousColumns = 0
        var pane = 1100f
        while (pane <= 3000f) {
            for ((item, cap) in shelfCap) {
                val w = auraWideShelfItemWidthDp(pane, item)!!
                assertTrue("$pane $item: $w", w <= cap + delta)
                if (pane > 1366f) assertEquals("$pane $item", cap, w, delta)
            }
            val columns = auraWideGridColumns(pane, AuraWideItem.Cover)!!
            assertTrue("$pane: at least the band's 5", columns >= 5)
            assertTrue("$pane: columns never drop as the pane grows", columns >= previousColumns)
            previousColumns = columns
            val cell = auraWideGridItemWidthDp(pane, AuraWideItem.Cover)!!
            assertTrue("$pane: cell $cell", cell <= gridCap + delta)
            assertEquals("$pane: the grid still fills the row", pane, 2 * 40f + columns * cell + (columns - 1) * 20f, delta)
            for (item in listOf(AuraWideItem.Artist, AuraWideItem.Video)) {
                assertTrue("$pane $item", auraWideGridItemWidthDp(pane, item)!! <= auraWideGridItemWidthDp(1366f, item)!! + delta)
            }
            pane += 1f
        }
        // Song columns are not capped: they keep taking their share of the row.
        assertTrue(auraWideShelfItemWidthDp(1920f, AuraWideItem.SongColumn)!! > auraWideShelfItemWidthDp(1366f, AuraWideItem.SongColumn)!!)
        assertEquals(3, auraWideGridColumns(1920f, AuraWideItem.SongColumn))
    }
}
