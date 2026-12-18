package iad1tya.echo.music.reco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1689 — «Que esos números se ajusten solos a ti»: each batch tries each weight a little UP or DOWN at random; once a
 * week the arm heard more says which way the weight takes one small step, only with enough plays, half to double.
 */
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
    fun `each batch tries the weights up or down, inside the bounds`() {
        assertEquals(0.2, QueueTuning.PROBE, 0.0)
        val m = QueueTuning.Multipliers(hour = 1.0, chain = 2.0, route = 0.5, outcome = 1.5)
        val b = QueueTuning.probed(m, setOf(QueueTuning.Weight.HOUR, QueueTuning.Weight.CHAIN))
        assertEquals(1.2, b.hour, 1e-9)
        assertEquals("never past double", 2.0, b.chain, 1e-9)
        assertEquals("never under half", 0.5, b.route, 1e-9)
        assertEquals(1.2, b.outcome, 1e-9)
    }

    @Test
    fun `the up arm heard more goes up a step, the down arm heard more goes down, close stays`() {
        assertEquals(1.1, QueueTuning.step(1.0, up = t(18, 2), down = t(12, 8)), 1e-9)
        assertEquals(0.9, QueueTuning.step(1.0, up = t(10, 10), down = t(16, 4)), 1e-9)
        assertEquals(1.0, QueueTuning.step(1.0, up = t(15, 5), down = t(15, 6)), 1e-9)
        assertEquals(2.0, QueueTuning.step(2.0, up = t(20, 0), down = t(0, 20)), 1e-9)
        assertEquals(0.5, QueueTuning.step(0.5, up = t(0, 20), down = t(20, 0)), 1e-9)
    }

    @Test
    fun `too few plays in either arm moves nothing`() {
        assertEquals(1.0, QueueTuning.step(1.0, up = t(19, 0), down = t(0, 40)), 0.0)
        assertEquals(1.0, QueueTuning.step(1.0, up = t(40, 0), down = t(0, 19)), 0.0)
    }

    @Test
    fun `liked songs that the lift moved do not ratchet the weight up when both arms do the same`() {
        // The old placebo: songs with the lift were always heard more than the rest. Both arms are liked songs alike: no move.
        val week = QueueHitStats.Week(
            all = t(60, 40),
            lifts = mapOf(QueueHitStats.Lift.HOUR to t(36, 4)),
            arms = mapOf("HOUR.UP" to t(18, 2), "HOUR.DOWN" to t(18, 2)),
        )
        assertEquals(QueueTuning.FACTORY, QueueTuning.adjusted(QueueTuning.FACTORY, week))
    }

    @Test
    fun `each weight compares its own arms, weeks without arms add nothing`() {
        val week = QueueHitStats.Week(
            all = t(40, 20),
            lifts = mapOf(QueueHitStats.Lift.HOUR to t(40, 0)),
            arms = mapOf(
                "HOUR.UP" to t(20, 0), "HOUR.DOWN" to t(10, 10),
                "ROUTE.UP" to t(5, 15), "ROUTE.DOWN" to t(15, 5),
                "CHAIN.UP" to t(3, 0), "CHAIN.DOWN" to t(0, 3),
            ),
        )
        val m = QueueTuning.adjusted(QueueTuning.FACTORY, week)
        assertEquals(1.1, m.hour, 1e-9)
        assertEquals(0.9, m.route, 1e-9)
        assertEquals(1.0, m.chain, 0.0) // too few plays
        assertEquals(1.0, m.outcome, 0.0) // no arms at all
        assertEquals(QueueTuning.FACTORY, QueueTuning.adjusted(QueueTuning.FACTORY, QueueHitStats.Week(t(100, 0), mapOf(QueueHitStats.Lift.HOUR to t(90, 0)))))
        assertTrue(QueueTuning.FACTORY.isFactory)
    }

    @Test
    fun `the window is the four complete weeks before this one`() {
        val today = LocalDate.of(2026, 12, 18) // 2026-W51
        val weeks = mapOf(
            "2026-W51" to QueueHitStats.Week(t(100, 0)), // this week: not yet
            "2026-W50" to QueueHitStats.Week(t(1, 1), arms = mapOf("HOUR.UP" to t(1, 0))),
            "2026-W47" to QueueHitStats.Week(t(2, 0), arms = mapOf("HOUR.UP" to t(1, 1))),
            "2026-W46" to QueueHitStats.Week(t(50, 0)), // five weeks ago: out
        )
        val w = QueueTuning.window(weeks, today)
        assertEquals(t(3, 1), w.all)
        assertEquals(t(2, 1), w.arms["HOUR.UP"])
    }
}
