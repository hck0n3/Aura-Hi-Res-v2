package iad1tya.echo.music.reco

import java.time.LocalDate
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1689 — «Que esos números se ajusten solos a ti»: each batch tries each weight a little UP or DOWN at random; a batch's
 * rate is how many of its first songs played were heard; once a week a weight whose arms both hold enough batches is looked at once
 * (Welch's t on the batch rates), moves one small step only on a clear difference, and its evidence is used up either way.
 */
class QueueTuningTest {
    private val all = QueueTuning.Weight.entries.toSet()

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
        val mask = QueueTuning.upMask(setOf(QueueTuning.Weight.HOUR, QueueTuning.Weight.OUTCOME))
        assertTrue(QueueTuning.isUp(mask, QueueTuning.Weight.HOUR))
        assertFalse(QueueTuning.isUp(mask, QueueTuning.Weight.CHAIN))
        assertTrue(QueueTuning.isUp(mask, QueueTuning.Weight.OUTCOME))
    }

    @Test
    fun `a batch gives one rate from its first songs, from two plays up`() {
        assertEquals(5, QueueTuning.FIRST_K)
        assertNull(QueueTuning.finish(QueueTuning.Open(0, plays = 1, hits = 1, lastMs = 0)))
        assertEquals(0.5, QueueTuning.finish(QueueTuning.Open(0, plays = 2, hits = 1, lastMs = 0))!!, 1e-9)
        val o = QueueTuning.Open(5, 3, 2, 123L)
        assertEquals(o, QueueTuning.Open.decode(o.encode()))
        val s = QueueTuning.addBatch(emptyMap(), QueueTuning.upMask(setOf(QueueTuning.Weight.HOUR)), 0.75)
        assertEquals(QueueTuning.Agg(1, 0.75, 0.5625), s["HOUR.UP"])
        assertEquals(QueueTuning.Agg(1, 0.75, 0.5625), s["CHAIN.DOWN"])
        // Row 1691: five weights now (SOUND added), still one arm per weight.
        assertEquals("one arm per weight", QueueTuning.Weight.entries.size, s.size)
        assertEquals(5, QueueTuning.Weight.entries.size)
        assertEquals(s["HOUR.UP"], QueueTuning.Agg.decode(s["HOUR.UP"]!!.encode()))
    }

    @Test
    fun `the sound weight is a fifth arm, and a batch saved before it never counts for it`() {
        val m = QueueTuning.Multipliers(sound = 1.5)
        assertEquals(1.5, m.of(QueueTuning.Weight.SOUND), 0.0)
        assertFalse(m.isFactory)
        assertEquals(0.5, m.with(QueueTuning.Weight.SOUND, 0.5).sound, 0.0)
        assertEquals(1.8, QueueTuning.probed(m, setOf(QueueTuning.Weight.SOUND)).sound, 1e-9)
        assertEquals(1.2, QueueTuning.probed(m, emptySet()).sound, 1e-9)
        assertEquals(QueueHitStats.Lift.SOUND, QueueTuning.Weight.SOUND.lift)
        // A record of four fields (saved before SOUND existed) reads, and its rate never reaches the SOUND arms.
        val old = QueueTuning.Open.decode("16,3,2,123")!!
        assertEquals(QueueTuning.BEFORE_SOUND, old.drawn)
        val s = QueueTuning.addBatch(emptyMap(), old.mask, QueueTuning.finish(old)!!, old.drawn)
        assertEquals(4, s.size)
        assertNull(s["SOUND.UP"])
        assertNull(s["SOUND.DOWN"])
        // A new record draws all five.
        val new = QueueTuning.Open(16, 3, 2, 123L)
        assertEquals(new, QueueTuning.Open.decode(new.encode()))
        assertTrue(QueueTuning.addBatch(emptyMap(), new.mask, 0.5, new.drawn).containsKey("SOUND.UP"))
        assertNull(QueueTuning.Open.decode("1,2,3"))
        // Its arms decide it like any other weight.
        val sound = stats(QueueTuning.Weight.SOUND, QueueTuning.MIN_BATCHES, { if (it % 2 == 0) 1.0 else 0.8 }, { if (it % 2 == 0) 0.2 else 0.0 })
        assertEquals(1.1, QueueTuning.weeklyCheck(QueueTuning.FACTORY, sound).first.sound, 1e-9)
    }

    @Test
    fun `open batches close when a newer one plays, when idle a day, and beyond eight`() {
        val now = 10L * QueueTuning.OPEN_MAX_AGE_MS
        val open = (1L..10L).associateWith { QueueTuning.Open(0, 1, 1, now - 1000) }
        assertEquals("the oldest beyond eight", setOf(1L, 2L), QueueTuning.toClose(open, null, now))
        assertEquals("every older batch", (1L..4L).toSet(), QueueTuning.toClose(open, 5L, now))
        val idle = mapOf(7L to QueueTuning.Open(0, 1, 1, now - QueueTuning.OPEN_MAX_AGE_MS))
        assertEquals(setOf(7L), QueueTuning.toClose(idle, null, now))
        assertTrue(QueueTuning.toClose(mapOf(7L to QueueTuning.Open(0, 1, 1, now)), 7L, now).isEmpty())
    }

    @Test
    fun `a closed batch is never reopened, even after the clock went back`() {
        var closed: Long? = null
        assertTrue(QueueTuning.accepts(100L, closed, null))
        val open = mapOf(100L to QueueTuning.Open(0, 2, 1, 0L), 200L to QueueTuning.Open(0, 1, 1, 0L))
        val ids = QueueTuning.toClose(open, 200L, 1L)
        assertEquals(setOf(100L), ids)
        closed = QueueTuning.closedUpTo(closed, ids)
        assertEquals(100L, closed)
        assertFalse("a late play of the closed batch is ignored, not a new open record", QueueTuning.accepts(100L, closed, null))
        assertTrue(QueueTuning.accepts(200L, closed, null))
        assertFalse("a batch made after the clock went back", QueueTuning.accepts(90L, closed, null))
        assertEquals("the watermark never goes down", 100L, QueueTuning.closedUpTo(100L, setOf(50L)))
        assertEquals(100L, QueueTuning.closedUpTo(100L, emptySet()))
        assertNull(QueueTuning.closedUpTo(null, emptySet()))
    }

    @Test
    fun `batches drawn before a reset never count after it`() {
        val resetAt = 5_000L
        assertFalse(QueueTuning.accepts(4_999L, null, resetAt))
        assertTrue(QueueTuning.accepts(5_000L, null, resetAt))
        assertTrue(QueueTuning.accepts(6_000L, null, resetAt))
        assertFalse(QueueTuning.accepts(6_000L, 6_000L, resetAt))
    }

    @Test
    fun `Welch's t, and nothing when it cannot be computed`() {
        fun agg(vararg r: Double) = r.fold(QueueTuning.Agg()) { a, x -> a.plus(x) }
        assertEquals(0.0, QueueTuning.welchT(agg(0.5), agg(0.1, 0.2)), 0.0)
        assertEquals(0.0, QueueTuning.welchT(agg(0.5, 0.5), agg(0.5, 0.5)), 0.0)
        val up = agg(0.8, 0.9, 1.0)
        val down = agg(0.4, 0.5, 0.6)
        // means 0.9 and 0.5, variances 0.01 each: t = 0.4 / sqrt(0.01/3 + 0.01/3)
        assertEquals(0.4 / Math.sqrt(0.02 / 3), QueueTuning.welchT(up, down), 1e-9)
        assertTrue(QueueTuning.welchT(down, up) < 0)
    }

    private fun stats(w: QueueTuning.Weight, n: Int, upRate: (Int) -> Double, downRate: (Int) -> Double): Map<String, QueueTuning.Agg> {
        var up = QueueTuning.Agg()
        var down = QueueTuning.Agg()
        repeat(n) { up = up.plus(upRate(it)); down = down.plus(downRate(it)) }
        return mapOf(QueueTuning.aggKey(w, true) to up, QueueTuning.aggKey(w, false) to down)
    }

    @Test
    fun `a look needs enough batches in both arms, and uses the evidence up either way`() {
        val h = QueueTuning.Weight.HOUR
        val few = stats(h, QueueTuning.MIN_BATCHES - 1, { if (it % 2 == 0) 1.0 else 0.8 }, { if (it % 2 == 0) 0.2 else 0.0 })
        val (m0, left0, looked0) = QueueTuning.weeklyCheck(QueueTuning.FACTORY, few)
        assertEquals(QueueTuning.FACTORY, m0)
        assertEquals("kept for later", few, left0)
        assertTrue(looked0.isEmpty())

        val clear = stats(h, QueueTuning.MIN_BATCHES, { if (it % 2 == 0) 1.0 else 0.8 }, { if (it % 2 == 0) 0.2 else 0.0 })
        val (m1, left1, looked1) = QueueTuning.weeklyCheck(QueueTuning.FACTORY, clear)
        assertEquals(1.1, m1.hour, 1e-9)
        assertEquals(1.0, m1.chain, 0.0)
        assertTrue("used up", left1.isEmpty())
        assertEquals(setOf(h), looked1)

        val same = stats(h, QueueTuning.MIN_BATCHES, { if (it % 2 == 0) 0.8 else 0.6 }, { if (it % 2 == 1) 0.8 else 0.6 })
        val (m2, left2, looked2) = QueueTuning.weeklyCheck(QueueTuning.FACTORY, same)
        assertEquals("no clear difference: no move", QueueTuning.FACTORY, m2)
        assertTrue("but used up all the same: the same batches are never looked at twice", left2.isEmpty())
        assertEquals(setOf(h), looked2)

        val down = stats(h, QueueTuning.MIN_BATCHES, { if (it % 2 == 0) 0.2 else 0.0 }, { if (it % 2 == 0) 1.0 else 0.8 })
        assertEquals(0.5, QueueTuning.weeklyCheck(QueueTuning.FACTORY.copy(hour = 0.5), down).first.hour, 1e-9)
    }

    /** One simulated user: [weeks] weeks of [perWeek] batches, [plays] first-K plays each, a shared ±15-point batch effect. */
    private fun simulate(seed: Int, weeks: Int, perWeek: Int, plays: Int, upBonus: Double): Pair<QueueTuning.Multipliers, Int> {
        val rnd = Random(seed)
        var m = QueueTuning.FACTORY
        var stats = emptyMap<String, QueueTuning.Agg>()
        var moves = 0
        repeat(weeks) {
            repeat(perWeek) {
                val up = all.filterTo(HashSet()) { rnd.nextBoolean() }
                val batch = (rnd.nextDouble() * 2 - 1) * 0.15
                val p = (0.7 + batch + if (QueueTuning.Weight.HOUR in up) upBonus / 2 else -upBonus / 2).coerceIn(0.0, 1.0)
                val hits = (0 until plays).count { rnd.nextDouble() < p }
                QueueTuning.finish(QueueTuning.Open(QueueTuning.upMask(up), plays, hits, 0))?.let {
                    stats = QueueTuning.addBatch(stats, QueueTuning.upMask(up), it)
                }
            }
            val before = m
            val (next, left, _) = QueueTuning.weeklyCheck(m, stats)
            m = next
            stats = left
            moves += all.count { before.of(it) != m.of(it) }
        }
        return m to moves
    }

    @Test
    fun `with the same true rate in both arms, half a year rarely moves anything`() {
        val runs = 400
        val moved = (0 until runs).count { simulate(it, weeks = 26, perWeek = 5, plays = 5, upBonus = 0.0).second > 0 }
        assertTrue("false moves $moved / $runs", moved < runs / 10)
    }

    @Test
    fun `a large real difference does move the weight, the right way`() {
        val runs = 200
        val results = (0 until runs).map { simulate(1000 + it, weeks = 26, perWeek = 5, plays = 5, upBonus = 0.2).first }
        assertTrue("moved up ${results.count { it.hour > 1.0 }} / $runs", results.count { it.hour > 1.0 } >= runs * 3 / 4)
        assertTrue("never down", results.none { it.hour < 1.0 })
    }

    @Test
    fun `once per ISO week, across the year change`() {
        assertEquals("2026-W53", QueueHitStats.weekKey(LocalDate.of(2027, 1, 1)))
        assertEquals("2027-W01", QueueHitStats.weekKey(LocalDate.of(2027, 1, 4)))
        assertTrue(QueueTuning.due(null, LocalDate.of(2026, 12, 18)))
        assertFalse(QueueTuning.due("2026-W53", LocalDate.of(2027, 1, 1)))
        assertFalse(QueueTuning.due("2026-W53", LocalDate.of(2027, 1, 3)))
        assertTrue(QueueTuning.due("2026-W53", LocalDate.of(2027, 1, 4)))
        assertFalse(QueueTuning.due("2027-W01", LocalDate.of(2027, 1, 10)))
    }

    /** Row 1708 («Usarlo para probar el modelo»): a batch's coin is the model ON or OFF; both arms are kept, never used up. */
    @Test
    fun `the model test keeps both arms and the weekly look never empties them`() {
        var s = QueueTuning.addBatch(emptyMap(), QueueTuning.MODEL_BIT, 0.8, QueueTuning.MODEL_BIT)
        s = QueueTuning.addBatch(s, 0, 0.4, QueueTuning.MODEL_BIT)
        assertEquals(setOf(QueueTuning.MODEL_ON, QueueTuning.MODEL_OFF), s.keys)
        assertEquals(0.8, s.getValue(QueueTuning.MODEL_ON).mean, 1e-9)
        assertEquals(0.4, s.getValue(QueueTuning.MODEL_OFF).mean, 1e-9)
        val (m, left, looked) = QueueTuning.weeklyCheck(QueueTuning.FACTORY, s)
        assertEquals(QueueTuning.FACTORY, m)
        assertTrue(looked.isEmpty())
        assertEquals(s, left)
        // an Open record of the new kind keeps its drawn bits through the store
        val o = QueueTuning.Open(QueueTuning.MODEL_BIT, 2, 1, 5L, QueueTuning.MODEL_BIT)
        assertEquals(o, QueueTuning.Open.decode(o.encode()))
    }
}
