package iad1tya.echo.music.playback

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner (2.0.69-beta2): «el modo sin conexión no reemplaza la cola por la cola que está disponible sin conexión». The queue
 * decisions of the switch, the top-up at the end and the way back (rows 705, 717).
 */
class OfflineQueuePlanTest {
    private fun c(id: String, album: String? = null, vararg artists: String) =
        OfflineQueuePlan.Candidate(id, album, artists.toSet())

    private fun fill(
        ordered: List<OfflineQueuePlan.Candidate>,
        count: Int = OfflineQueuePlan.BATCH,
        ahead: Set<String> = emptySet(),
        inQueue: Map<String, Int> = emptyMap(),
        heard: Set<String> = emptySet(),
        playable: (String) -> Boolean = { true },
        lastResort: Boolean = false,
    ) = OfflineQueuePlan.fill(ordered, count, ahead, inQueue, { it in heard }, playable, lastResort)

    @Test
    fun `same album first, then same artist, then the rest, each song once`() {
        val candidates = listOf(
            c("r1"), c("a1", "ALB", "X"), c("s1", null, "ART"), c("r2"), c("a2", "ALB"), c("s2", "OTHER", "ART"), c("a1", "ALB"),
        )
        repeat(20) { seed ->
            val ordered = OfflineQueuePlan.contextOrder(candidates, "ALB", setOf("ART"), Random(seed)).map { it.id }
            assertEquals(6, ordered.size)
            assertEquals(setOf("a1", "a2"), ordered.take(2).toSet())
            assertEquals(setOf("s1", "s2"), ordered.subList(2, 4).toSet())
            assertEquals(setOf("r1", "r2"), ordered.drop(4).toSet())
        }
    }

    @Test
    fun `no context is just the whole library shuffled`() {
        val ordered = OfflineQueuePlan.contextOrder(listOf(c("a"), c("b"), c("c")), null, emptySet(), Random(1))
        assertEquals(setOf("a", "b", "c"), ordered.map { it.id }.toSet())
    }

    @Test
    fun `never a song that needs the network`() {
        val picked = fill(listOf(c("net1"), c("off1"), c("net2"), c("off2")), playable = { it.startsWith("off") })
        assertEquals(listOf("off1", "off2"), picked)
    }

    @Test
    fun `fresh songs first, in order, never what is already ahead`() {
        val picked = fill(
            listOf(c("cur"), c("next"), c("heard"), c("queued"), c("f1"), c("f2")),
            ahead = setOf("cur", "next"),
            inQueue = mapOf("queued" to 0, "cur" to 3, "next" to 4),
            heard = setOf("heard"),
            count = 2,
        )
        assertEquals(listOf("f1", "f2"), picked)
    }

    @Test
    fun `with nothing new the library loops, what played longest ago first`() {
        val picked = fill(
            listOf(c("b"), c("a"), c("c"), c("cur")),
            ahead = setOf("cur"),
            inQueue = mapOf("a" to 1, "b" to 5, "c" to 3, "cur" to 6),
            heard = setOf("a", "b", "c", "cur"),
        )
        assertEquals(listOf("a", "c", "b"), picked)
    }

    @Test
    fun `fresh songs come before the loop`() {
        val picked = fill(listOf(c("old"), c("new")), inQueue = mapOf("old" to 0), heard = setOf("old"))
        assertEquals(listOf("new", "old"), picked)
    }

    @Test
    fun `only at the end of the queue the one song left repeats rather than the music stopping`() {
        val library = listOf(c("only"))
        assertEquals(emptyList<String>(), fill(library, ahead = setOf("only")))
        assertEquals(listOf("only"), fill(library, ahead = setOf("only"), lastResort = true))
        assertEquals(emptyList<String>(), fill(library, ahead = setOf("only"), lastResort = true, playable = { false }))
    }

    @Test
    fun `the count is respected and the playability check is lazy`() {
        val asked = mutableListOf<String>()
        val library = (1..50).map { c("s$it") }
        val picked = fill(library, count = 3, playable = { asked += it; true })
        assertEquals(listOf("s1", "s2", "s3"), picked)
        assertEquals(listOf("s1", "s2", "s3"), asked)
        assertEquals(emptyList<String>(), fill(library, count = 0))
    }

    // ---- the way back (row 717) ------------------------------------------------------------------------------

    private val P = OfflineQueuePlan.Role.PREFIX
    private val K = OfflineQueuePlan.Role.KEPT
    private val F = OfflineQueuePlan.Role.FILL

    private fun q(vararg items: Pair<String, OfflineQueuePlan.Role>) = items.map { OfflineQueuePlan.Entry(it.first, it.second) }

    /** Plays the ops on the ids the way media3 does (moveMediaItem's index is the one after the move). */
    private fun replay(entries: List<OfflineQueuePlan.Entry>, ops: List<OfflineQueuePlan.Op>, original: List<String>): List<String> {
        val list = entries.map { it.id }.toMutableList()
        for (op in ops) when (op) {
            is OfflineQueuePlan.Op.Remove -> list.removeAt(op.index)
            is OfflineQueuePlan.Op.Move -> list.add(op.to, list.removeAt(op.from))
            is OfflineQueuePlan.Op.Insert -> list.add(op.index, original[op.originalIndex])
        }
        return list
    }

    private fun restore(
        entries: List<OfflineQueuePlan.Entry>,
        current: Int,
        heard: Set<String>,
        original: List<String>,
        shuffle: Boolean = false,
        repeatAll: Boolean = false,
        playOrder: List<Int>? = null,
    ): Pair<List<String>, OfflineQueuePlan.Restore> {
        val plan = OfflineQueuePlan.restorePlan(entries, current, heard, original, shuffle, repeatAll, playOrder)
        val after = replay(entries, plan.ops, original)
        assertEquals("the plan's own picture matches what the player ends with", after, plan.entries.map { it.id })
        return after to plan
    }

    /** C1: song A streamed with enough buffer, the network went, A finished — it never plays again. */
    @Test
    fun `a song that finished from its buffer does not come back`() {
        val (after, plan) = restore(
            q("h0" to P, "A" to P, "f1" to F, "f2" to F),
            current = 2,
            heard = setOf("A"),
            original = listOf("A", "n1", "n2"),
        )
        assertEquals(listOf("h0", "A", "f1", "n1", "n2"), after)
        assertEquals(2, plan.restored)
    }

    /** P3: the song the error path skipped (it could not play) comes back once — moved, not copied. */
    @Test
    fun `a skipped song is moved after the current one, never duplicated`() {
        val (after, _) = restore(
            q("h0" to P, "B" to P, "f1" to F, "f2" to F),
            current = 2,
            heard = emptySet(),
            original = listOf("B", "n1"),
        )
        assertEquals(listOf("h0", "f1", "B", "n1"), after)
    }

    /** C2: nothing left to restore — the unheard fill goes all the same. */
    @Test
    fun `the unheard fill always goes`() {
        val (after, plan) = restore(
            q("h0" to P, "A" to P, "f1" to F, "f2" to F, "f3" to F),
            current = 3,
            heard = setOf("A", "f1"),
            original = listOf("A"),
        )
        assertEquals(listOf("h0", "A", "f1", "f2"), after)
        assertEquals(0, plan.restored)
        assertEquals(1, plan.removed)
    }

    /** P3: what plays offline stays where it is (its preload too); only the network songs are inserted around it. */
    @Test
    fun `kept songs stay in place and the original order comes back`() {
        val (after, plan) = restore(
            q("h0" to P, "A" to P, "k1" to K, "k2" to K, "f1" to F),
            current = 1,
            heard = emptySet(),
            original = listOf("n1", "k1", "n2", "k2", "n3"),
        )
        assertEquals(listOf("h0", "A", "n1", "k1", "n2", "k2", "n3"), after)
        assertTrue("never a kept song moved", plan.ops.none { it is OfflineQueuePlan.Op.Move })
        assertEquals(listOf(OfflineQueuePlan.Op.Remove(4)), plan.ops.filterIsInstance<OfflineQueuePlan.Op.Remove>())
    }

    @Test
    fun `a kept song out of place is moved back into the original order`() {
        val (after, plan) = restore(q("A" to P, "k2" to K, "k1" to K), current = 0, heard = emptySet(), original = listOf("k1", "k2"))
        assertEquals(listOf("A", "k1", "k2"), after)
        assertEquals(1, plan.ops.size)
    }

    /** In linear play what the user jumped over counts as passed. */
    @Test
    fun `songs jumped over in linear play do not come back`() {
        val (after, _) = restore(
            q("A" to P, "k1" to K, "k2" to K, "k3" to K, "f1" to F),
            current = 3,
            heard = setOf("A", "k1"),
            original = listOf("k1", "k2", "k3", "n1"),
        )
        assertEquals(listOf("A", "k1", "k2", "k3", "n1"), after)
    }

    /** P5: a repeat-all queue that wrapped gets its own structure back, and the loop no longer carries the fill. */
    @Test
    fun `repeat-all wrapped back to the start`() {
        val (after, _) = restore(
            q("h0" to P, "h1" to P, "A" to P, "f1" to F, "f2" to F),
            current = 0,
            heard = setOf("A", "f1", "f2"),
            original = listOf("n1", "n2"),
            repeatAll = true,
        )
        assertEquals(listOf("h0", "h1", "A", "n1", "n2"), after)
    }

    @Test
    fun `back in the history, a song that will play again is left alone`() {
        val (after, _) = restore(
            q("h0" to P, "B" to P, "X" to P, "f1" to F),
            current = 0,
            heard = setOf("X", "f1"),
            original = listOf("B", "n1"),
            repeatAll = true,
        )
        assertEquals(listOf("h0", "B", "X", "n1"), after)
    }

    @Test
    fun `the user went back - what was heard ahead stays and the originals follow it`() {
        val (after, _) = restore(
            q("h0" to P, "h1" to P, "A" to P, "f1" to F, "f2" to F),
            current = 0,
            heard = setOf("A", "f1", "f2"),
            original = listOf("n1", "n2"),
        )
        assertEquals(listOf("h0", "h1", "A", "f1", "f2", "n1", "n2"), after)
    }

    @Test
    fun `shuffle leaves the order to the shuffle and still never duplicates`() {
        val (after, plan) = restore(
            q("A" to P, "k1" to K, "f1" to F, "f2" to F),
            current = 0,
            heard = setOf("f1"),
            original = listOf("k1", "n1", "n2"),
            shuffle = true,
        )
        assertEquals(listOf("A", "k1", "f1", "n1", "n2"), after)
        assertEquals(3, plan.restored)
    }

    // ---- owner 2026-12-06: «que cuando venga el internet vuelva a la anterior como estaba» ------------------------------

    private val U = OfflineQueuePlan.Role.USER

    /** His edits while offline: matched by song id, in order; what he queued is his, what he took out does not come back. */
    @Test
    fun `the live queue is read against the switch by song id`() {
        val entries = q("h0" to P, "A" to P, "k1" to K, "f1" to F, "k2" to K, "f2" to F)
        // «Reproducir a continuación» X, «Añadir a la cola» Y, k2 and f2 taken out, k1 dragged after f1.
        val matched = OfflineQueuePlan.reconcile(entries, listOf("h0", "A", "X", "f1", "k1", "Y"))
        assertEquals(listOf("h0", "A", "X", "f1", "k1", "Y"), matched.entries.map { it.id })
        assertEquals(listOf(P, P, U, F, K, U), matched.entries.map { it.role })
        assertEquals("a fill song taken out is just gone", listOf("k2"), matched.removed)
        // The same song twice: each entry is used once, in order.
        val twice = OfflineQueuePlan.reconcile(q("A" to P, "s" to K, "s" to F), listOf("A", "s", "s", "s"))
        assertEquals(listOf(P, K, F, U), twice.entries.map { it.role })
    }

    @Test
    fun `what he put next stays next and the originals follow it`() {
        val (after, _) = restore(
            q("h0" to P, "A" to P, "X" to U, "k1" to K, "f1" to F),
            current = 1,
            heard = emptySet(),
            original = listOf("n1", "k1", "n2"),
        )
        assertEquals(listOf("h0", "A", "X", "n1", "k1", "n2"), after)
    }

    @Test
    fun `what he added at the end stays at the end`() {
        val (after, _) = restore(
            q("A" to P, "k1" to K, "f1" to F, "f2" to F, "Y" to U),
            current = 0,
            heard = emptySet(),
            original = listOf("n1", "k1"),
        )
        assertEquals(listOf("A", "n1", "k1", "Y"), after)
    }

    @Test
    fun `an original he queued again is his and never comes twice`() {
        val (after, plan) = restore(
            q("A" to P, "n1" to U, "k1" to K, "f1" to F),
            current = 0,
            heard = emptySet(),
            original = listOf("n1", "k1", "n2"),
        )
        assertEquals(listOf("A", "n1", "k1", "n2"), after)
        assertTrue("his song is never moved", plan.ops.none { it is OfflineQueuePlan.Op.Move })
    }

    /** The caller passes what he took out with what was heard: it does not come back. */
    @Test
    fun `an original he took out does not come back`() {
        val (after, _) = restore(q("A" to P, "f1" to F), current = 0, heard = setOf("k1"), original = listOf("n1", "k1", "n2"))
        assertEquals(listOf("A", "n1", "n2"), after)
    }

    /** Rows 705 (b) / 717 (b): with shuffle the order it had comes back, never a new draw. */
    @Test
    fun `with shuffle the order it had comes back`() {
        // Index order: A(current) k1 f1 f2 X(his, right after A in play order). Play order: f1 (heard), A, X, f2, k1.
        val entries = q("A" to P, "k1" to K, "f1" to F, "f2" to F, "X" to U)
        val (after, plan) = restore(
            entries,
            current = 0,
            heard = setOf("f1"),
            original = listOf("n1", "k1", "n2", "old"),
            shuffle = true,
            playOrder = listOf(2, 0, 4, 3, 1),
        )
        assertEquals(listOf("A", "k1", "f1", "X", "n1", "n2", "old"), after)
        val order = plan.order!!.map { after[it] }
        assertEquals(listOf("f1", "A", "X", "n1", "k1", "n2", "old"), order)
        // Without the live play order (or with a broken one) the order is left to the shuffle, as before.
        assertNull(OfflineQueuePlan.restorePlan(entries, 0, setOf("f1"), listOf("n1"), true, false).order)
        assertNull(OfflineQueuePlan.restorePlan(entries, 0, setOf("f1"), listOf("n1"), true, false, listOf(0, 0, 1, 2, 3)).order)
        assertNull("linear play needs no order", OfflineQueuePlan.restorePlan(entries, 0, emptySet(), listOf("n1"), false, false, listOf(0, 1, 2, 3, 4)).order)
    }

    @Test
    fun `the saved roles read back exactly, and a damaged file restores nothing`() {
        val entries = q("a" to P, "b" to K, "c" to F, "d" to U)
        val roles = OfflineQueuePlan.encodeRoles(entries)
        assertEquals("PKFU", roles)
        val back = OfflineQueuePlan.decodeEntries(entries.map { it.id }, roles)!!
        assertEquals(entries.map { it.id to it.role }, back.map { it.id to it.role })
        assertNull(OfflineQueuePlan.decodeEntries(listOf("a"), "PK"))
        assertNull(OfflineQueuePlan.decodeEntries(listOf("a"), "Z"))
    }

    /** Review of row 953: a switch saved with another queue (a new list, saves out of order) is never taken back onto it. */
    @Test
    fun `the saved switch knows the queue it belongs to`() {
        val queue = listOf("a", "b", "c")
        assertEquals(OfflineQueuePlan.queueFingerprint(queue), OfflineQueuePlan.queueFingerprint(ArrayList(queue)))
        assertEquals("the same in every process: size and the Java List hash", (3L shl 32) or (queue.hashCode().toLong() and 0xFFFFFFFFL), OfflineQueuePlan.queueFingerprint(queue))
        for (other in listOf(listOf("a", "c", "b"), listOf("a", "b"), listOf("a", "b", "c", "d"), listOf("x", "y", "z"), emptyList())) {
            assertTrue("$other", OfflineQueuePlan.queueFingerprint(other) != OfflineQueuePlan.queueFingerprint(queue))
        }
    }

    /** C4: the probe is the next original song that needs the network and was not heard. */
    @Test
    fun `the probe is the next network song not heard`() {
        val original = listOf("A", "n1", "k1", "n2")
        val network = setOf(0, 1, 3)
        assertEquals(1, OfflineQueuePlan.probeTarget(original, network, setOf("A"), "x"))
        assertEquals(3, OfflineQueuePlan.probeTarget(original, network, setOf("A", "n1"), "x"))
        assertNull(OfflineQueuePlan.probeTarget(original, network, setOf("A", "n1"), "n2"))
    }

    // ---- few player calls (owner 2026-12-08: a 6000-song queue froze the phone) ---------------------------------

    /** Plays the splices the way media3 does, highest first, on items read before the first call; checks the anchors. */
    private fun play(size: Int, target: IntArray, anchors: List<Int>, newItems: List<String> = emptyList()): Pair<List<String>, Int> {
        val splices = OfflineQueuePlan.splices(size, target, anchors)!!
        val old = (0 until size).map { "o$it" }
        val list = old.toMutableList()
        assertTrue("highest first", splices.zipWithNext().all { (a, b) -> a.from >= b.to })
        for (s in splices) {
            val items = s.items.map { if (it >= 0) old[it] else newItems[-1 - it] }
            repeat(s.to - s.from) { list.removeAt(s.from) }
            list.addAll(s.from, items)
        }
        val expected = target.map { if (it >= 0) old[it] else newItems[-1 - it] }
        assertEquals(expected, list)
        return list to splices.size
    }

    @Test
    fun `the switch of a long queue is at most one call per side of the current song`() {
        val size = 6000
        val current = 1000
        // Every third song plays offline; the rest goes.
        val target = (0 until size).filter { it <= current || it % 3 == 0 }.toIntArray()
        val splices = OfflineQueuePlan.splices(size, target, listOf(current, 1002))!!
        assertTrue("one call after the current song, the next one untouched", splices.size <= 2)
        play(size, target, listOf(current, 1002))
    }

    @Test
    fun `the current song and the next one in play order are never touched`() {
        val target = intArrayOf(0, 2, 3, 5, 7, 9)
        val splices = OfflineQueuePlan.splices(10, target, listOf(3, 7))!!
        for (s in splices) {
            assertTrue("current untouched", 3 !in s.from until s.to)
            assertTrue("next untouched", 7 !in s.from until s.to)
        }
        play(10, target, listOf(3, 7))
    }

    @Test
    fun `nothing changes, no call`() {
        assertEquals(0, OfflineQueuePlan.splices(5, intArrayOf(0, 1, 2, 3, 4), listOf(2))!!.size)
    }

    @Test
    fun `a next song moved before the current one is no longer kept still, the current one always is`() {
        val target = intArrayOf(0, 4, 1, 2, 3)
        play(5, target, listOf(2, 4))
        assertNull(OfflineQueuePlan.splices(5, intArrayOf(0, 1, 3, 4), listOf(2)))
    }

    @Test
    fun `the way back gives the same queue as its ops, in a few calls`() {
        val entries = q("p1" to P, "x" to K, "f1" to F, "k1" to K, "f2" to F, "f3" to F)
        val original = listOf("n1", "k1", "n2", "n3")
        val plan = OfflineQueuePlan.restorePlan(
            entries = entries,
            currentIndex = 1,
            heard = emptySet(),
            original = original,
            shuffle = false,
            repeatAll = false,
            playOrder = null,
        )
        val expected = replay(entries, plan.ops, original)
        val target = OfflineQueuePlan.targetOf(entries.size, plan.ops)!!
        val viaSplices = target.map { if (it >= 0) entries[it].id else original[-1 - it] }
        assertEquals(expected, viaSplices)
        val splices = OfflineQueuePlan.splices(entries.size, target, listOf(1))!!
        assertTrue(splices.size <= 2)
        play(entries.size, target, listOf(1), original)
    }

    @Test
    fun `ops that do not fit the queue give no target`() {
        assertNull(OfflineQueuePlan.targetOf(2, listOf(OfflineQueuePlan.Op.Remove(5))))
    }
}
