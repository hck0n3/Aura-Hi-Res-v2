package iad1tya.echo.music.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1218 (owner 2026-12-14: «…la sensibilidad explícita de Apple Music ante tus favoritos y bloqueos para refinar la
 * cola al instante»): a like, a dislike, «Menos de esto» or an artist block re-ranks the smart queue's upcoming songs at once —
 * never what the user queued, never the playing song, never the next one; a block drops, «Menos de esto» only demotes.
 */
class TailRerankTest {

    private fun smart(index: Int, shift: Double = 0.0, drop: Boolean = false, fixed: Boolean = false) =
        TailRerank.Slot(index, smart = true, fixed = fixed, drop = drop, shift = shift)

    private fun user(index: Int, drop: Boolean = false) =
        TailRerank.Slot(index, smart = false, fixed = true, drop = drop, shift = 0.0)

    /** The queue (song names) after the plan. */
    private fun apply(names: List<String>, plan: TailRerank.Plan?): List<String> =
        plan?.target?.map { names[it] } ?: names

    @Test
    fun `nothing changed means nothing moves (rapid taps never reshuffle)`() {
        val slots = listOf(smart(1, fixed = true), smart(2), user(3), smart(4), smart(5))
        assertNull(TailRerank.plan(6, slots, reorder = true))
    }

    @Test
    fun `a liked artist's songs come earlier, only among the smart queue's places`() {
        // 0 = playing, 1 = next (fixed), 3 = queued by the user.
        val names = listOf("cur", "next", "s2", "user", "s4", "liked5", "s6")
        val slots = listOf(smart(1, fixed = true), smart(2), user(3), smart(4), smart(5, shift = -5.5), smart(6))
        val plan = TailRerank.plan(names.size, slots, reorder = true)
        assertNotNull(plan)
        val after = apply(names, plan)
        assertEquals("cur", after[0])
        assertEquals("the next song keeps its place", "next", after[1])
        assertEquals("what the user queued keeps its exact place", "user", after[3])
        assertEquals("liked5", after[2])
        assertEquals(listOf("cur", "next", "liked5", "user", "s2", "s4", "s6"), after)
        assertEquals(0, plan!!.dropped)
    }

    @Test
    fun `a blocked artist leaves the smart tail, the user's own copy stays`() {
        val names = listOf("cur", "next", "blocked2", "blockedByUser3", "s4", "blocked5")
        val slots = listOf(smart(1, fixed = true), smart(2, drop = true), user(3, drop = true), smart(4), smart(5, drop = true))
        val plan = TailRerank.plan(names.size, slots, reorder = true)!!
        assertEquals(2, plan.dropped)
        assertEquals(listOf("cur", "next", "blockedByUser3", "s4"), apply(names, plan))
    }

    @Test
    fun `menos de esto only demotes, never removes`() {
        val names = listOf("cur", "next", "soft2", "s3", "s4", "s5", "s6", "s7", "s8", "s9", "s10")
        val slots = listOf(smart(1, fixed = true), smart(2, shift = TailRerank.SOFT_DEMOTION)) + (3..10).map { smart(it) }
        val plan = TailRerank.plan(names.size, slots, reorder = true)!!
        val after = apply(names, plan)
        assertEquals(names.size, after.size)
        assertEquals(0, plan.dropped)
        // Six ranks later; on a tie with the song already there it keeps its old order (stable), so five songs pass it.
        assertEquals(7, after.indexOf("soft2"))
    }

    @Test
    fun `under shuffle only the drops apply`() {
        val names = listOf("cur", "a", "b", "c")
        val slots = listOf(smart(3, shift = -9.0), smart(1, drop = true), smart(2))
        assertNull(TailRerank.plan(names.size, listOf(smart(3, shift = -9.0), smart(2)), reorder = false))
        assertEquals(listOf("cur", "b", "c"), apply(names, TailRerank.plan(names.size, slots, reorder = false)))
    }

    @Test
    fun `the next song is never moved and never dropped when the caller pins it`() {
        val names = listOf("cur", "next", "s2", "s3")
        val plan = TailRerank.plan(names.size, listOf(smart(1, fixed = true, shift = 50.0), smart(2), smart(3, shift = -9.0)), reorder = true)!!
        assertEquals(listOf("cur", "next", "s3", "s2"), apply(names, plan))
    }

    @Test
    fun `the plan is a few bulk calls around the playing and next song (row 1007)`() {
        val size = 400
        val current = 10
        val slots = ((current + 1) until size).map { i ->
            if (i == current + 1) smart(i, fixed = true)
            else if (i % 7 == 0) user(i)
            else smart(i, shift = if (i % 5 == 0) -6.0 else 0.0, drop = i % 11 == 0)
        }
        val plan = TailRerank.plan(size, slots, reorder = true)!!
        val splices = OfflineQueuePlan.splices(size, plan.target, listOf(current, current + 1))
        assertNotNull(splices)
        assertTrue("one call after the next song at most", splices!!.size <= 1)
        // Played the way media3 does: the result is the planned queue.
        val old = (0 until size).map { "o$it" }
        val list = old.toMutableList()
        for (s in splices) {
            val items = s.items.map { old[it] }
            repeat(s.to - s.from) { list.removeAt(s.from) }
            list.addAll(s.from, items)
        }
        assertEquals(plan.target.map { old[it] }, list)
        for (i in 0..current + 1) assertEquals(old[i], list[i])
    }

    @Test
    fun `the pull is the orderedByTaste pull, and a change is only measured when both tastes are known`() {
        assertEquals(10.0, TailRerank.pull(3.0, 0), 1e-9)
        assertEquals(0.5 * 5.5 + 2 * 2.5, TailRerank.pull(0.5, 2), 1e-9)
        assertEquals(0.0, TailRerank.pullDelta(null, 1.0, 0, 0), 1e-9)
        assertEquals(0.0, TailRerank.pullDelta(1.0, null, 0, 0), 1e-9)
        assertEquals(5.5 * 0.4, TailRerank.pullDelta(0.2, 0.6, 1, 1), 1e-9)
        // co-relation capped at 3, as in orderedByTaste
        assertEquals(0.0, TailRerank.pullDelta(0.0, 0.0, 3, 9), 1e-9)
        // a block by name (AVOID) sinks the song by a bounded amount instead of breaking the order
        val avoid = -1_000_000.0
        assertEquals(-TailRerank.PULL_CAP - 0.5 * 5.5, TailRerank.pullDelta(0.5, avoid, 0, 0), 1e-9)
    }
}
