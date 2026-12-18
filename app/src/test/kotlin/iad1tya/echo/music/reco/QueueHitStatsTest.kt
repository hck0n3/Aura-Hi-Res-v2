package iad1tya.echo.music.reco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1688 — «Medir si acierta»: the weekly count of the queue's songs heard or skipped, and the lifts each one had. */
class QueueHitStatsTest {
    @Test
    fun `flags keep each lift apart`() {
        val f = QueueHitStats.flags(hour = true, chain = false, route = true, outcome = false, taste = false, genre = true)
        assertTrue(QueueHitStats.has(f, QueueHitStats.Lift.HOUR))
        assertTrue(QueueHitStats.has(f, QueueHitStats.Lift.ROUTE))
        assertTrue(QueueHitStats.has(f, QueueHitStats.Lift.GENRE))
        assertFalse(QueueHitStats.has(f, QueueHitStats.Lift.CHAIN))
        assertFalse(QueueHitStats.has(f, QueueHitStats.Lift.ENERGY))
        assertEquals(0, QueueHitStats.flags(false, false, false, false, false, false))
    }

    @Test
    fun `a play counts in the week, under each of its lifts and under its reason`() {
        val chain = QueueHitStats.bit(QueueHitStats.Lift.CHAIN)
        var w = QueueHitStats.withPlay(null, hit = true, flags = chain or QueueHitStats.bit(QueueHitStats.Lift.ENERGY), reason = "CHAIN_SONG")
        w = QueueHitStats.withPlay(w, hit = false, flags = 0, reason = "SIMILAR")
        w = QueueHitStats.withPlay(w, hit = false, flags = chain, reason = null)
        assertEquals(QueueHitStats.Tally(1, 2), w.all)
        assertEquals(QueueHitStats.Tally(1, 1), w.lifts[QueueHitStats.Lift.CHAIN])
        assertEquals(QueueHitStats.Tally(1, 0), w.lifts[QueueHitStats.Lift.ENERGY])
        assertNull(w.lifts[QueueHitStats.Lift.HOUR])
        assertEquals(QueueHitStats.Tally(1, 0), w.reasons["CHAIN_SONG"])
        assertEquals(QueueHitStats.Tally(0, 1), w.reasons["SIMILAR"])
        assertEquals(w, QueueHitStats.decode(QueueHitStats.encode(w)))
    }

    @Test
    fun `every probed play counts under the four arms its batch drew, whatever its lifts`() {
        val route = QueueHitStats.bit(QueueHitStats.Lift.ROUTE)
        val f = QueueHitStats.withArms(route, setOf(QueueHitStats.Lift.HOUR, QueueHitStats.Lift.CHAIN, QueueHitStats.Lift.TASTE))
        var w = QueueHitStats.withPlay(null, hit = true, flags = f, reason = null)
        w = QueueHitStats.withPlay(w, hit = false, flags = QueueHitStats.withArms(0, emptySet()), reason = null)
        w = QueueHitStats.withPlay(w, hit = true, flags = route, reason = null) // not probed: no arm
        assertEquals(QueueHitStats.Tally(1, 0), w.arms["HOUR.UP"])
        assertEquals(QueueHitStats.Tally(1, 0), w.arms["CHAIN.UP"])
        assertEquals(QueueHitStats.Tally(1, 1), w.arms["ROUTE.DOWN"])
        assertEquals(QueueHitStats.Tally(1, 1), w.arms["OUTCOME.DOWN"])
        assertEquals(QueueHitStats.Tally(0, 1), w.arms["HOUR.DOWN"])
        assertEquals("only the four tuned weights have arms", 6, w.arms.size)
        assertEquals(QueueHitStats.Tally(2, 0), w.lifts[QueueHitStats.Lift.ROUTE])
        assertEquals(QueueHitStats.Tally(2, 1), w.all)
        assertEquals(w, QueueHitStats.decode(QueueHitStats.encode(w)))
        assertTrue("an old week has no arms", QueueHitStats.decode("all=3,1;l.HOUR=2,1")!!.arms.isEmpty())
    }

    @Test
    fun `decoding is tolerant`() {
        assertNull(QueueHitStats.decode(null))
        assertNull(QueueHitStats.decode("garbage"))
        assertNull(QueueHitStats.decode("l.HOUR=1,2"))
        val w = QueueHitStats.decode("all=3,1;l.NOPE=1,1;l.HOUR=2,x;r.SIMILAR=1,0")!!
        assertEquals(QueueHitStats.Tally(3, 1), w.all)
        assertTrue(w.lifts.isEmpty())
        assertEquals(QueueHitStats.Tally(1, 0), w.reasons["SIMILAR"])
    }

    @Test
    fun `ISO weeks, their age, and only the newest are kept`() {
        assertEquals("2026-W51", QueueHitStats.weekKey(LocalDate.of(2026, 12, 18)))
        assertEquals("2026-W53", QueueHitStats.weekKey(LocalDate.of(2027, 1, 1)))
        assertEquals(LocalDate.of(2026, 12, 14), QueueHitStats.mondayOf("2026-W51"))
        val today = LocalDate.of(2026, 12, 18)
        assertEquals(0, QueueHitStats.weeksAgo("2026-W51", today))
        assertEquals(1, QueueHitStats.weeksAgo("2026-W50", today))
        assertEquals(2, QueueHitStats.weeksAgo("2027-W01", LocalDate.of(2027, 1, 18)))
        assertNull(QueueHitStats.weeksAgo("nope", today))
        val keys = (1..30).map { String.format("2026-W%02d", it) } + "junk"
        val gone = QueueHitStats.evicted(keys)
        assertEquals(5, gone.size)
        assertTrue("junk" in gone && "2026-W01" in gone && "2026-W04" in gone && "2026-W05" !in gone)
    }

    @Test
    fun `the screen's rows, newest first, empty weeks and future weeks left out`() {
        val today = LocalDate.of(2026, 12, 18)
        val weeks = mapOf(
            "2026-W51" to QueueHitStats.Week(QueueHitStats.Tally(3, 1)),
            "2026-W49" to QueueHitStats.Week(QueueHitStats.Tally(1, 2)),
            "2026-W50" to QueueHitStats.Week(QueueHitStats.Tally(0, 0)),
            "2027-W02" to QueueHitStats.Week(QueueHitStats.Tally(5, 0)),
        )
        val rows = QueueHitStats.rows(weeks, today)
        assertEquals(listOf(0, 2), rows.map { it.weeksAgo })
        assertEquals(75, rows[0].percent)
        assertEquals(33, rows[1].percent)
        assertEquals(1, QueueHitStats.rows(weeks, today, max = 1).size)
    }
}
