package iad1tya.echo.music.reco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 1689 — «Que esos números se ajusten solos a ti»: one small step a week, only with enough plays, half to double. */
class QueueTuningTest {
    private fun t(hits: Int, skips: Int) = QueueHitStats.Tally(hits, skips)

    @Test
    fun `the owner's bounds and a small step`() {
        assertEquals(0.5, QueueTuning.MIN, 0.0)
        assertEquals(2.0, QueueTuning.MAX, 0.0)
        assertTrue(QueueTuning.STEP <= 0.1)
        assertEquals(2.0, QueueTuning.clamp(7.0), 1e-9)
        assertEquals(0.5, QueueTuning.clamp(0.0), 1e-9)
        assertEquals(1.0, QueueTuning.clamp(1.0), 0.0)
    }

    @Test
    fun `heard more with the lift goes up a step, less goes down, close stays`() {
        assertEquals(1.1, QueueTuning.step(1.0, t(18, 2), t(12, 8)), 1e-9)
        assertEquals(0.9, QueueTuning.step(1.0, t(10, 10), t(16, 4)), 1e-9)
        assertEquals(1.0, QueueTuning.step(1.0, t(15, 5), t(15, 6)), 1e-9)
        assertEquals("never past double", 2.0, QueueTuning.step(2.0, t(20, 0), t(0, 20)), 1e-9)
        assertEquals("never under half", 0.5, QueueTuning.step(0.5, t(0, 20), t(20, 0)), 1e-9)
    }

    @Test
    fun `too few plays on either side moves nothing`() {
        assertEquals(1.0, QueueTuning.step(1.0, t(19, 0), t(0, 40)), 0.0)
        assertEquals(1.0, QueueTuning.step(1.0, t(40, 0), t(0, 19)), 0.0)
    }

    @Test
    fun `each weight compares the songs with its lift against the rest`() {
        val week = QueueHitStats.Week(
            all = t(40, 20),
            lifts = mapOf(QueueHitStats.Lift.HOUR to t(20, 0), QueueHitStats.Lift.ROUTE to t(5, 15), QueueHitStats.Lift.CHAIN to t(3, 0)),
        )
        val m = QueueTuning.adjusted(QueueTuning.FACTORY, week)
        assertEquals(1.1, m.hour, 1e-9) // 100 % with against 50 % without
        assertEquals(0.9, m.route, 1e-9) // 25 % against 87.5 %
        assertEquals(1.0, m.chain, 0.0) // 3 plays: not enough
        assertEquals(1.0, m.outcome, 0.0) // never applied: nothing with it
        assertTrue(QueueTuning.FACTORY.isFactory)
    }

    @Test
    fun `the window is the four complete weeks before this one`() {
        val today = LocalDate.of(2026, 12, 18) // 2026-W51
        val weeks = mapOf(
            "2026-W51" to QueueHitStats.Week(t(100, 0)), // this week: not yet
            "2026-W50" to QueueHitStats.Week(t(1, 1)),
            "2026-W47" to QueueHitStats.Week(t(2, 0)),
            "2026-W46" to QueueHitStats.Week(t(50, 0)), // five weeks ago: out
        )
        assertEquals(t(3, 1), QueueTuning.window(weeks, today).all)
    }
}
