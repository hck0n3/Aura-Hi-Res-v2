package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1678, fresh review (2026-12-18): only what was really on screen counts as shown. */
class HomeImpressionsSeenTest {
    @Test
    fun `an item counts when at least half of it is inside the viewport`() {
        assertTrue(HomeImpressions.mostlyVisible(offset = 0, size = 100, start = 0, end = 300))
        assertTrue("half inside", HomeImpressions.mostlyVisible(offset = 250, size = 100, start = 0, end = 300))
        assertFalse("a third inside", HomeImpressions.mostlyVisible(offset = 267, size = 100, start = 0, end = 300))
        assertFalse("off to the side", HomeImpressions.mostlyVisible(offset = 400, size = 100, start = 0, end = 300))
        assertTrue("under the content padding", HomeImpressions.mostlyVisible(offset = -20, size = 100, start = -32, end = 300))
        assertFalse("scrolled past", HomeImpressions.mostlyVisible(offset = -90, size = 100, start = 0, end = 300))
        assertFalse("no size", HomeImpressions.mostlyVisible(offset = 0, size = 0, start = 0, end = 300))
    }

    @Test
    fun `the rows of the visible pages, never past the list`() {
        val ids = (1..10).map { "s$it" }
        assertEquals(listOf("s1", "s2", "s3", "s4"), HomeImpressions.pageIds(ids, listOf(0), 4))
        assertEquals(listOf("s5", "s6", "s7", "s8", "s9", "s10"), HomeImpressions.pageIds(ids, listOf(1, 2), 4))
        assertEquals(emptyList<String>(), HomeImpressions.pageIds(ids, listOf(5), 4))
    }

    @Test
    fun `only ids of a counted shelf, seen on screen, once a visit`() {
        val countable = setOf("a", "b", "c")
        assertEquals(listOf("a"), HomeImpressions.toCount(countable, linkedSetOf("a", "z"), emptySet()))
        assertEquals(listOf("b"), HomeImpressions.toCount(countable, linkedSetOf("a", "b"), setOf("a")))
        assertEquals(emptyList<String>(), HomeImpressions.toCount(countable, emptySet(), emptySet()))
    }

    @Test
    fun `fresh review 2 - a block of rows counts only its rows on screen`() {
        // 10 rows, one column, 1000 px from y = 0; the screen shows 0..450: rows 0-3 whole, row 4 (400..500) half.
        assertEquals((0..4).toList(), HomeImpressions.visibleRowIndexes(10, 1, 0f, 1000f, 0f, 450f))
        // Two columns: 5 rows of 200 px; 0..300 shows row 0 and half of row 1.
        assertEquals(listOf(0, 1, 2, 3), HomeImpressions.visibleRowIndexes(10, 2, 0f, 1000f, 0f, 300f))
        // An odd count: the last row has one item.
        assertEquals(listOf(4), HomeImpressions.visibleRowIndexes(5, 2, 0f, 600f, 400f, 600f))
        // A block taller than twice the screen still counts what is on screen.
        assertEquals(listOf(10, 11, 12), HomeImpressions.visibleRowIndexes(40, 1, -1000f, 4000f, 0f, 300f))
        assertTrue(HomeImpressions.visibleRowIndexes(10, 1, 0f, 1000f, 500f, 500f).isEmpty())
    }
}
