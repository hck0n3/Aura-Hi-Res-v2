package iad1tya.echo.music.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rows 2070 / 2071: what the user queues by hand keeps its place, and the smart queue asks for its next batch in time. */
class HandQueueTest {
    @Test
    fun `play next puts a block first and keeps its order`() {
        val q = HandQueue()
        q.playNext(listOf("a", "b", "c"), 1)
        assertEquals(listOf("a", "b", "c"), q.ahead(1))
        q.playNext(listOf("x"), 1)
        assertEquals(listOf("x", "a", "b", "c"), q.ahead(1))
        q.playNext(listOf("c"), 1)
        assertEquals("asked again: once, first", listOf("c", "x", "a", "b"), q.ahead(1))
    }

    @Test
    fun `row 2210 - a song under another link keeps its place and stays his`() {
        val q = HandQueue()
        q.addToQueue(listOf("a"), 1)
        q.addToQueue(listOf("dead"), 1)
        q.addToQueue(listOf("c"), 1)
        q.sameSong("dead", "twin")
        assertEquals(listOf("a", "twin", "c"), q.ahead(1))
        assertEquals(listOf("a", "twin", "c"), q.queued(1).toList())
        q.addToQueue(listOf("again"), 1)
        q.sameSong("again", "twin")
        assertEquals("once, never twice", listOf("a", "twin", "c"), q.ahead(1))
        q.sameSong("other", "x")
        assertEquals(listOf("a", "twin", "c"), q.ahead(1))
    }

    @Test
    fun `songs added one by one wait in the order he added them`() {
        val q = HandQueue()
        q.playNext(listOf("next"), 1)
        q.addToQueue(listOf("a"), 1)
        q.addToQueue(listOf("b"), 1)
        assertEquals(listOf("next", "a", "b"), q.ahead(1))
    }

    @Test
    fun `a whole list added under shuffle is still mixed, but it is his`() {
        val q = HandQueue()
        q.addToQueue(listOf("a", "b", "c"), 1)
        assertTrue(q.ahead(1).isEmpty())
        assertEquals(setOf("a", "b", "c"), q.queued(1))
    }

    @Test
    fun `a song that started stops waiting and another queue starts clean`() {
        val q = HandQueue()
        q.playNext(listOf("a", "b"), 1)
        q.started("a")
        q.started(null)
        assertEquals(listOf("b"), q.ahead(1))
        assertTrue(q.ahead(2).isEmpty())
        assertTrue(q.queued(2).isEmpty())
        q.addToQueue(listOf("z"), 2)
        assertEquals(listOf("z"), q.ahead(2))
        assertEquals(setOf("z"), q.queued(2))
    }

    @Test
    fun `a drag under shuffle keeps what he sees up to it, and what already had a place`() {
        val q = HandQueue()
        q.dragged(listOf("a", "x", "b", "c"), 2, 1)
        assertEquals(listOf("a", "x"), q.ahead(1))
        q.dragged(listOf("y", "a", "x", "b"), 1, 1)
        assertEquals(listOf("y", "a", "x"), q.ahead(1))
    }

    @Test
    fun `shuffling again draws a new order except for what he placed himself`() {
        val q = HandQueue()
        q.playNext(listOf("next"), 1)
        q.dragged(listOf("next", "x", "y", "mine", "z"), 4, 1)
        assertEquals(listOf("next", "x", "y", "mine"), q.ahead(1))
        q.reshuffled()
        assertEquals(listOf("next", "mine"), q.ahead(1))
        q.own("moved", 1)
        assertTrue("moved" in q.queued(1))
    }

    @Test
    fun `it comes back after the app was closed`() {
        val q = HandQueue()
        q.restore(null, null, 3)
        assertTrue(q.queued(3).isEmpty())
        q.restore(arrayListOf("a", "b"), arrayListOf("b"), 3)
        assertEquals(setOf("a", "b"), q.queued(3))
        assertEquals(listOf("b"), q.ahead(3))
    }

    @Test
    fun `the pinned songs go right after the playing one and nothing is lost`() {
        assertArrayEquals(intArrayOf(4, 2, 0, 1, 3), HandQueue.pinAfterCurrent(intArrayOf(4, 1, 0, 3, 2), listOf(2, 0)))
        assertArrayEquals("never the playing song, never one that is not there", intArrayOf(4, 1, 0), HandQueue.pinAfterCurrent(intArrayOf(4, 1, 0), listOf(4, 9)))
        assertArrayEquals(intArrayOf(1, 0), HandQueue.pinAfterCurrent(intArrayOf(1, 0), emptyList()))
        val big = IntArray(500) { 499 - it }
        val out = HandQueue.pinAfterCurrent(big.copyOf(), listOf(7, 300, 7))
        assertEquals(listOf(499, 7, 300), out.take(3))
        assertEquals(big.toSet(), out.toSet())
        assertEquals(500, out.size)
    }

    @Test
    fun `add to queue goes before the smart queue's songs and after his list`() {
        val smart = setOf(5, 6, 7)
        assertEquals(5, HandQueue.insertPosition(2, 8) { it in smart })
        assertEquals("a smart song is playing", 7, HandQueue.insertPosition(6, 8) { it in smart })
        assertNull("nothing of the smart queue ahead", HandQueue.insertPosition(7, 8) { it in smart })
        assertNull(HandQueue.insertPosition(-1, 8) { it in smart })
    }

    @Test
    fun `a smart batch replaces the rest and leaves his songs`() {
        val hand = setOf(3, 6)
        assertEquals(listOf(7..8, 4..5, 2..2), HandQueue.rangesToClear(2, 9) { it in hand })
        assertEquals(listOf(2..8), HandQueue.rangesToClear(2, 9) { false })
        assertTrue(HandQueue.rangesToClear(2, 9) { true }.isEmpty())
        assertTrue(HandQueue.rangesToClear(9, 9) { false }.isEmpty())
    }

    @Test
    fun `the switch to offline songs keeps what he queued`() {
        val q = HandQueue()
        q.playNext(listOf("a"), 4)
        q.sameQueue(4, 5)
        assertEquals(listOf("a"), q.ahead(5))
        q.sameQueue(9, 10)
        assertEquals("another queue's switch", listOf("a"), q.ahead(5))
    }

    @Test
    fun `the reserve is asked for only when the smart queue owns what is left`() {
        fun may(repeatOff: Boolean = true, page: Boolean = false, left: Int = 2, smart: Boolean = true, asked: Boolean = false) =
            RadioQueueShaping.mayKeepReserve(repeatOff, page, left, smart, asked)
        assertTrue(may())
        assertTrue(may(left = RadioQueueShaping.SMART_RESERVE))
        assertFalse("enough ahead", may(left = RadioQueueShaping.SMART_RESERVE + 1))
        assertFalse("the last song has its own nets", may(left = 0))
        assertFalse("his list is still playing (row 272)", may(smart = false))
        assertFalse(may(repeatOff = false))
        assertFalse("the pages come first", may(page = true))
        assertFalse("nothing found: not asked again until the queue grows", may(asked = true))
    }
}
