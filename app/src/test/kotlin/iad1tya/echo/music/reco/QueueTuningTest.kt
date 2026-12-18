package iad1tya.echo.music.reco

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1689 — «Que esos números se ajusten solos a ti»: each batch tries each weight a little UP or DOWN at random and every
 * play counts under its batch's arms; once a week a weight takes one small step only when one arm is heard significantly more, on the
 * evidence gathered after its last move or reset, half to double.
 */
class QueueTuningTest {
    private fun t(hits: Int, skips: Int) = QueueHitStats.Tally(hits, skips)

    private val today: LocalDate = LocalDate.of(2026, 12, 18) // 2026-W51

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
    fun `only a significant difference moves a weight`() {
        assertEquals(2.0, QueueTuning.Z_MIN, 0.0)
        assertEquals(40, QueueTuning.MIN_SAMPLES)
        // 80 % against 60 % over 100 plays each: z ≈ 3.1
        assertEquals(1.1, QueueTuning.step(1.0, up = t(80, 20), down = t(60, 40)), 1e-9)
        assertEquals(0.9, QueueTuning.step(1.0, up = t(60, 40), down = t(80, 20)), 1e-9)
        // 70 % against 64 %: a 6-point gap is noise at 100 plays each (z ≈ 0.9)
        assertEquals(1.0, QueueTuning.step(1.0, up = t(70, 30), down = t(64, 36)), 1e-9)
        assertEquals(2.0, QueueTuning.step(2.0, up = t(100, 0), down = t(0, 100)), 1e-9)
        assertEquals(0.5, QueueTuning.step(0.5, up = t(0, 100), down = t(100, 0)), 1e-9)
        assertEquals(0.0, QueueTuning.zScore(t(10, 0), t(10, 0)), 0.0)
    }

    @Test
    fun `too few plays in either arm moves nothing`() {
        assertEquals(1.0, QueueTuning.step(1.0, up = t(39, 0), down = t(0, 80)), 0.0)
        assertEquals(1.0, QueueTuning.step(1.0, up = t(80, 0), down = t(0, 39)), 0.0)
    }

    @Test
    fun `with no real difference between the arms it does not move in the common case`() {
        val rnd = java.util.Random(1688)
        var moved = 0
        val trials = 1000
        repeat(trials) {
            fun arm(n: Int): QueueHitStats.Tally {
                var h = 0
                repeat(n) { if (rnd.nextDouble() < 0.7) h++ }
                return t(h, n - h)
            }
            if (QueueTuning.step(1.0, arm(200), arm(200)) != 1.0) moved++
        }
        assertTrue("moved $moved of $trials", moved < trials / 10)
    }

    @Test
    fun `liked songs everywhere do not ratchet the weight up`() {
        // The first placebo: songs with the lift were always heard more than the rest. Under the arms both sides are the same queue.
        val week = QueueHitStats.Week(
            all = t(120, 80),
            lifts = mapOf(QueueHitStats.Lift.HOUR to t(70, 10)),
            arms = mapOf("HOUR.UP" to t(60, 40), "HOUR.DOWN" to t(60, 40)),
        )
        val (m, moved) = QueueTuning.weekly(QueueTuning.FACTORY, mapOf("2026-W50" to week), today, emptyMap())
        assertEquals(QueueTuning.FACTORY, m)
        assertTrue(moved.isEmpty())
    }

    @Test
    fun `a step uses up its evidence, each weight on its own`() {
        val week = QueueHitStats.Week(
            all = t(140, 60),
            arms = mapOf("HOUR.UP" to t(80, 20), "HOUR.DOWN" to t(60, 40), "ROUTE.UP" to t(70, 30), "ROUTE.DOWN" to t(70, 30)),
        )
        val weeks = mapOf("2026-W50" to week)
        val (m, moved) = QueueTuning.weekly(QueueTuning.FACTORY, weeks, today, emptyMap())
        assertEquals(1.1, m.hour, 1e-9)
        assertEquals(1.0, m.route, 0.0)
        assertEquals(mapOf(QueueTuning.Weight.HOUR to "2026-W50"), moved)
        // next week, with nothing new: the hour does not move again on the same evidence
        val (m2, moved2) = QueueTuning.weekly(m, weeks, today.plusWeeks(1), moved)
        assertEquals(1.1, m2.hour, 1e-9)
        assertTrue(moved2.isEmpty())
    }

    @Test
    fun `after a reset only the weeks after it count`() {
        val before = QueueHitStats.Week(t(80, 20), arms = mapOf("HOUR.UP" to t(80, 20), "HOUR.DOWN" to t(40, 60)))
        val weeks = mapOf("2026-W50" to before)
        // reset during W51: every weight's since = W51
        val since = QueueTuning.Weight.entries.associateWith { "2026-W51" }
        val (m, moved) = QueueTuning.weekly(QueueTuning.FACTORY, weeks, today.plusWeeks(1), since)
        assertEquals(QueueTuning.FACTORY, m)
        assertTrue(moved.isEmpty())
        assertEquals(t(0, 0), QueueTuning.window(weeks, today.plusWeeks(1), "2026-W51").all)
    }

    @Test
    fun `the window is the complete weeks before this one, after since`() {
        val weeks = mapOf(
            "2026-W51" to QueueHitStats.Week(t(100, 0)), // this week: not yet
            "2026-W50" to QueueHitStats.Week(t(1, 1), arms = mapOf("HOUR.UP" to t(1, 0))),
            "2026-W47" to QueueHitStats.Week(t(2, 0), arms = mapOf("HOUR.UP" to t(1, 1))),
            "2026-W40" to QueueHitStats.Week(t(50, 0)),
        )
        assertEquals(t(53, 1), QueueTuning.window(weeks, today, null).all)
        val w = QueueTuning.window(weeks, today, "2026-W46")
        assertEquals(t(3, 1), w.all)
        assertEquals(t(2, 1), w.arms["HOUR.UP"])
    }
}
