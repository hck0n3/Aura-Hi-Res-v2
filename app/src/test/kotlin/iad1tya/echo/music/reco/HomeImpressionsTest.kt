package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1678: what Inicio showed five times over three days and the user never touched goes last in its shelf. */
class HomeImpressionsTest {
    private fun shownOn(vararg days: Long, start: Map<String, HomeImpressions.Entry> = emptyMap()) =
        days.fold(start) { acc, day -> HomeImpressions.withShown(acc, listOf("a"), day) }

    @Test
    fun `five showings on three days sink it, fewer days or fewer showings do not`() {
        assertTrue("a" in HomeImpressions.sunk(shownOn(1, 1, 2, 2, 3)))
        assertFalse("five showings on two days", "a" in HomeImpressions.sunk(shownOn(1, 1, 1, 2, 2)))
        assertFalse("four showings on three days", "a" in HomeImpressions.sunk(shownOn(1, 2, 3, 3)))
        val e = shownOn(1, 1, 2, 2, 3).getValue("a")
        assertEquals(HomeImpressions.Entry(shows = 5, days = 3, lastDay = 3), e)
    }

    @Test
    fun `a touch resets it`() {
        val sunk = shownOn(1, 2, 3, 4, 5)
        val tapped = HomeImpressions.withTap(sunk, "a")
        assertFalse("a" in HomeImpressions.sunk(tapped))
        assertFalse("a" in HomeImpressions.sunk(shownOn(6, 7, 8, start = tapped)))
        assertTrue("a" in HomeImpressions.sunk(shownOn(6, 7, 8, 9, 10, start = tapped)))
        assertSame("nothing to forget", tapped, HomeImpressions.withTap(tapped, "b"))
    }

    @Test
    fun `sunk items go last, in their own order, and none is removed`() {
        val items = listOf("a", "b", "c", "d")
        assertEquals(listOf("a", "c", "b", "d"), HomeImpressions.sinkLast(items, setOf("b", "d")) { it })
        assertSame(items, HomeImpressions.sinkLast(items, setOf("x")) { it })
        assertSame(items, HomeImpressions.sinkLast(items, emptySet()) { it })
    }

    @Test
    fun `the store is capped, the ones shown longest ago leave first`() {
        var entries = emptyMap<String, HomeImpressions.Entry>()
        for (i in 0 until 5) entries = HomeImpressions.withShown(entries, listOf("s$i"), day = i.toLong(), cap = 3)
        assertEquals(setOf("s2", "s3", "s4"), entries.keys)
    }

    @Test
    fun `entries survive a write and a read, and garbage is ignored`() {
        val e = HomeImpressions.Entry(7, 4, 20_000L)
        assertEquals(e, HomeImpressions.decode(HomeImpressions.encode(e)))
        assertNull(HomeImpressions.decode("x,1,2"))
        assertNull(HomeImpressions.decode("1,2"))
        assertNull(HomeImpressions.decode(null))
        assertNull(HomeImpressions.decode("-1,2,3"))
    }

    @Test
    fun `Inicio's one shown set picks the same items and only reorders the sunk ones`() {
        val shown = iad1tya.echo.music.viewmodels.AuraHomeShown()
        shown.sunk = setOf("b")
        assertEquals(listOf("a", "c", "b"), shown.claim(listOf("a", "b", "c")) { it })
        assertNull("b is still claimed, never shown twice", shown.claim(listOf("b", "x")) { it })
    }
}
