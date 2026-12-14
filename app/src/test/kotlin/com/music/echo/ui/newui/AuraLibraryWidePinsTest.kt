package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1145: the new design's Biblioteca pinned grid follows the wide sizing rule (row 1133) on a wide pane — 3 covers across
 * from 600 dp, 4 from 840, 5 from 1100 — instead of BitChord's 140 dp count (5 columns of ~144 dp on an 800 dp pane). The phone
 * keeps BitChord's count.
 */
class AuraLibraryWidePinsTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }
        .let { File(it, "app/src/main/kotlin/com/music/echo") }

    private fun main(path: String) = File(root, path).readText()

    /** The pinned grid as the Library computes it for a pane [pane] dp wide (16 dp gutters). */
    private fun grid(pane: Float) =
        auraBitChordLibraryGrid((pane - 32f).dp, wideColumns = auraWideGridColumns(pane, AuraWideItem.Cover))

    @Test
    fun `a wide pane takes the rule's columns and the cards fill the row`() {
        for ((pane, columns) in listOf(600f to 3, 700f to 3, 760f to 3, 839f to 3, 840f to 4, 1024f to 4, 1099f to 4, 1100f to 5, 1366f to 5)) {
            val (n, width) = grid(pane)
            assertEquals("at $pane dp", columns, n)
            assertEquals("the row is filled exactly at $pane dp", pane - 32f, width.value * n + 12f * (n - 1), 0.05f)
        }
        // The reported case: an 800 dp pane had BitChord's 5 columns of ~144 dp; now 3 covers of 248 dp.
        assertEquals(5, auraBitChordLibraryGrid(768.dp).first)
        assertEquals(248f, grid(800f).second.value, 0.05f)
    }

    @Test
    fun `the phone keeps BitChord's count`() {
        for (pane in listOf(320f, 360f, 393f, 412f, 480f, 599f)) {
            assertEquals("at $pane dp", auraBitChordLibraryGrid((pane - 32f).dp), grid(pane))
        }
    }

    @Test
    fun `the Library reads the rule where it lays the pinned grid out`() {
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        val grid = tabs.substringAfter("val bitChordGrid = if (bitChordTitle != null) {").substringBefore("val columns = ")
        assertTrue(grid.contains("auraBitChordLibraryGrid("))
        assertTrue(grid.contains("wideColumns = auraWideGridColumns(auraWideSizingPaneDp(), AuraWideItem.Cover),"))
        val fn = main("ui/newui/AuraBitChordLibrary.kt")
        assertTrue(fn.contains("val columns = wideColumns ?: raw.coerceIn(AURA_BC_GRID_MIN_COLUMNS, AURA_BC_GRID_MAX_COLUMNS)"))
    }
}
