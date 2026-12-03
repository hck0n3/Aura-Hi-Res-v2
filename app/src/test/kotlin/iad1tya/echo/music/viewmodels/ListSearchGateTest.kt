package iad1tya.echo.music.viewmodels

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-03 («lo más rápido posible»): a list on screen goes before the artist page's background searches, 3 at a time. */
class ListSearchGateTest {

    @Test
    fun `a waiting foreground search goes before every waiting background one`() = runBlocking {
        val gate = ListSearchGate(1)
        val order = mutableListOf<String>()
        gate.background.acquire()
        val jobs = listOf("bg1" to gate.background, "fg1" to gate.foreground, "bg2" to gate.background, "fg2" to gate.foreground)
            .map { (name, line) ->
                launch(start = CoroutineStart.UNDISPATCHED) { line.withPermit { order += name; yield() } }
            }
        gate.background.release()
        jobs.forEach { it.join() }
        assertEquals(listOf("fg1", "fg2", "bg1", "bg2"), order)
    }

    @Test
    fun `a background search never takes a free permit while a foreground one waits`() = runBlocking {
        val gate = ListSearchGate(2)
        assertTrue(gate.foreground.tryAcquire())
        assertTrue(gate.foreground.tryAcquire())
        val waiting = launch(start = CoroutineStart.UNDISPATCHED) { gate.foreground.withPermit { } }
        assertFalse(gate.background.tryAcquire())
        assertEquals(0, gate.background.availablePermits)
        gate.foreground.release()
        waiting.join()
        gate.foreground.release()
        assertEquals(2, gate.background.availablePermits)
    }

    @Test
    fun `a cancelled waiter gives no permit away and loses none`() = runBlocking {
        val gate = ListSearchGate(1)
        gate.foreground.acquire()
        val cancelled = launch(start = CoroutineStart.UNDISPATCHED) { gate.background.acquire() }
        cancelled.cancelAndJoin()
        gate.foreground.release()
        assertEquals(1, gate.foreground.availablePermits)
        assertTrue(gate.background.tryAcquire())
        assertFalse(gate.foreground.tryAcquire())
        gate.background.release()
        assertEquals(1, gate.background.availablePermits)
    }
}
