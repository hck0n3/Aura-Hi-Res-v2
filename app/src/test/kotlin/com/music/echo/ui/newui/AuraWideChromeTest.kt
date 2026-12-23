package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner round 2026-10-15 — the wide-window rules, pinned.
 *
 * "En el modo plegable no me gusta la interfaz, no se parece a la normal" had three measurable causes: the
 * "see all" grids stayed at two columns (300 dp tiles on an unfolded foldable), the album / artist / playlist
 * hero only left the full-width square at 840 dp (no foldable reaches it) and the Inicio card scale followed
 * the window width. Each is a number a refactor can silently put back.
 */
class AuraWideChromeTest {

    @Test
    fun `a phone keeps its two columns, wide panes get more`() {
        assertEquals(2, auraSeeAllColumns(360.dp))
        assertEquals(2, auraSeeAllColumns(411.dp))
        assertEquals(2, auraSeeAllColumns(430.dp))
        // Unfolded Z Fold content pane (725 dp window minus the 80 dp rail).
        assertEquals(3, auraSeeAllColumns(645.dp))
        assertTrue(auraSeeAllColumns(1000.dp) >= 4)
    }

    @Test
    fun `a grid of videos has the same columns, two on a phone, and its cells fill the row`() {
        // Row 971 (owner 2026-12-06, «como la captura»): no more one 300 dp poster per row on a phone.
        assertEquals(2, auraSeeAllColumns(10.dp))
        for (pane in listOf(360.dp, 411.dp, 430.dp, 645.dp, 1000.dp)) {
            val columns = auraSeeAllColumns(pane)
            val cell = auraSeeAllCellWidth(pane, columns)
            assertEquals(pane.value, (cell * columns + 14.dp * (columns - 1) + AuraSpacing.Gutter * 2).value, 0.01f)
        }
        assertTrue(auraSeeAllCellWidth(1000.dp, auraSeeAllColumns(1000.dp)) >= 168.dp)
    }

    @Test
    fun `the wide hero starts below any foldable and above any phone in portrait`() {
        assertTrue("a phone in portrait (<= 430 dp) keeps the square", AURA_WIDE_HERO_MIN_WIDTH > 430.dp)
        assertTrue("an unfolded foldable's pane (~645 dp) takes the band", AURA_WIDE_HERO_MIN_WIDTH <= 645.dp)
    }

    @Test
    fun `the Inicio card scale stops following the window at a large phone`() {
        assertEquals(430.dp, AURA_HOME_REFERENCE_MAX_WIDTH)
    }

    @Test
    fun `the player pane is phone sized on a foldable and follows its cover on a tablet`() {
        // Row 1998 (owner 2026-12-22, «B · La página manda»): 38 % of the window, the page keeps 62 %.
        assertEquals(316.16f, auraWidePlayerPaneWidth(832.dp, 750.dp, 52.dp, 114.dp).value, 0.01f) // unfolded Fold 7: the page gets ~516 dp (was 449)
        assertEquals(300.dp, auraWidePlayerPaneWidth(750.dp, 832.dp, 52.dp, 114.dp))
        // Row 2090: as wide as its cover can fill at that height, not a fixed 410 dp that left a hole; never past the drag's end.
        assertEquals(401.dp, auraWidePlayerPaneWidth(1280.dp, 800.dp, 52.dp, 114.dp))
        assertEquals(525.dp, auraWidePlayerPaneWidth(1480.dp, 924.dp, 52.dp, 114.dp))
        assertEquals(620.dp, auraWidePlayerPaneWidth(1920.dp, 1080.dp, 52.dp, 114.dp))
        assertEquals("a taller navigation bar", 377.dp, auraWidePlayerPaneWidth(1280.dp, 800.dp, 76.dp, 114.dp))
        assertEquals("a larger font", 371.dp, auraWidePlayerPaneWidth(1280.dp, 800.dp, 52.dp, 144.dp))
        assertEquals("the previous design keeps its cap", 410.dp, auraWidePlayerPaneWidth(1480.dp, 924.dp, 52.dp, textHeight = null))
        for (w in listOf(1280, 1480, 1920)) assertTrue("the page keeps 62 %", auraWidePlayerPaneWidth(w.dp, 2000.dp, 52.dp, 114.dp) <= w.dp * 0.3801f)
        assertEquals("a low window", 300.dp, auraWidePlayerPaneWidth(1280.dp, 500.dp, 52.dp, 114.dp))
        // The mini player's row keeps its own, wider measure.
        assertEquals(340.dp, auraWideMiniPaneWidth(725.dp))
        assertEquals(520.dp, auraWideMiniPaneWidth(1600.dp))
    }

    @Test
    fun `the divider keeps the player and the page usable at both ends`() {
        for (window in listOf(600.dp, 750.dp, 832.dp, 1280.dp, 1920.dp)) {
            for (fraction in listOf(0.01f, 0.3f, 0.5f, 0.9f)) {
                val pane = auraWidePlayerPaneWidth(window, 800.dp, 52.dp, 114.dp, fraction)
                assertTrue("$window $fraction: $pane", pane >= 288.dp && pane <= 620.dp)
                assertTrue("$window $fraction: the page", window - pane >= minOf(360.dp, window - 300.dp))
            }
        }
        assertEquals("a share kept across a fold follows the window", 416.dp, auraWidePlayerPaneWidth(832.dp, 750.dp, 52.dp, 114.dp, 0.5f))
        assertEquals("never moved", auraWidePlayerPaneWidth(832.dp, 750.dp, 52.dp, 114.dp), auraWidePlayerPaneWidth(832.dp, 750.dp, 52.dp, 114.dp, 0f))
    }

    @Test
    fun `the nav capsule shares the row with the mini player and is wide when alone`() {
        val window = 829.dp
        val pane = auraWideMiniPaneWidth(window)
        val withPlayer = auraWideNavWidth(window, playerVisible = true)
        // capsule + gap + pane + both outer margins fill the row exactly
        assertEquals(
            window.value,
            (withPlayer + AuraWideNavGap + pane + AuraFloatingInset * 2).value,
            0.01f,
        )
        assertEquals(720.dp, auraWideNavWidth(1200.dp, playerVisible = false))
        assertTrue(auraWideNavWidth(829.dp, playerVisible = false) > withPlayer)
    }

    @Test
    fun `the two cards share one centred gap and never overlap or leave the window`() {
        // 1800 x 2000 px window, a 828 px pane, 26 px gap (10 dp at ~2.6x).
        val (left, right) = auraSplitCardRects(1800f, 2000f, 828f, 26f, top = 140f, bottom = 8f)
        assertEquals(26f, left.left, 0f)
        assertEquals(1800f - 26f, right.right, 0f)
        // The gap between the cards is the whole gap, centred on the pane boundary (x = 972).
        assertEquals(26f, right.left - left.right, 0f)
        assertEquals(972f, (left.right + right.left) / 2f, 0f)
        // Same vertical extent, inside the window.
        assertEquals(left.top, right.top, 0f)
        assertEquals(left.bottom, right.bottom, 0f)
        assertTrue(left.top >= 0f && left.bottom <= 2000f)
        assertTrue(left.right < right.left)
    }

    @Test
    fun `the header puts the buttons on their own line only when the title does not fit beside them`() {
        // A 411 dp phone at 2.6x: 1069 px wide, 40 dp gutters -> ~ 965 px for the row; five 48 dp buttons ~ 650 px.
        val gap = 21
        // «Aura Hi-Res» at 29 sp needs ~ 440 px: it did NOT fit beside the buttons (and ended in «…»).
        assertTrue(!auraHeaderFitsOneRow(titleWidth = 440, actionsWidth = 650, availableWidth = 965, gap = gap))
        // The same title on a Z Fold 7 (750 dp): plenty of room, the one-row header is unchanged.
        assertTrue(auraHeaderFitsOneRow(titleWidth = 440, actionsWidth = 650, availableWidth = 1700, gap = gap))
        // A short title beside fewer buttons still shares the row.
        assertTrue(auraHeaderFitsOneRow(titleWidth = 200, actionsWidth = 260, availableWidth = 965, gap = gap))
        // Exactly full is fine; one pixel over is not.
        assertTrue(auraHeaderFitsOneRow(titleWidth = 100, actionsWidth = 100, availableWidth = 221, gap = 21))
        assertTrue(!auraHeaderFitsOneRow(titleWidth = 100, actionsWidth = 100, availableWidth = 220, gap = 21))
    }

    @Test
    fun `the cover frame line softens with the cover size and keeps the full line on thumbnails`() {
        assertEquals(1f, auraArtworkEdgeStrength(48f), 1e-6f)
        assertEquals(1f, auraArtworkEdgeStrength(120f), 1e-6f)
        assertEquals(ARTWORK_EDGE_MIN_STRENGTH, auraArtworkEdgeStrength(260f), 1e-6f)
        val mid = auraArtworkEdgeStrength(180f)
        assertTrue(mid < 1f && mid > ARTWORK_EDGE_MIN_STRENGTH)
        // Monotonic: a bigger cover never gets a stronger line.
        var previous = 1f
        for (dp in 100..300 step 10) {
            val v = auraArtworkEdgeStrength(dp.toFloat())
            assertTrue(v <= previous + 1e-6f)
            previous = v
        }
    }

    @Test
    fun `row 1998 - no button of the player pane's bottom row is under 48 dp at any width it can be dragged to`() {
        for (window in 600..1920 step 10) {
            for (percent in 0..100 step 2) {
                val pane = auraWidePlayerPaneWidth(window.dp, 800.dp, 52.dp, 114.dp, percent / 100f)
                val buttons = if (pane >= AURA_PANE_SEVEN_BUTTONS_MIN) 7 else 6
                val each = (pane - auraPaneRowSidePadding(pane) * 2) / buttons
                assertTrue("$window $percent %: $each", each.value >= 47.99f)
            }
        }
    }
}
