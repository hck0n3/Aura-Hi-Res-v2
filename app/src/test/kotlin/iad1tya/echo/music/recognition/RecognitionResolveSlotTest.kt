package iad1tya.echo.music.recognition

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Review 2 (2026-12-13) of row 1125: the slot the pre-resolve and the Play tap share. A tap during the pre-resolve
 * joins it, «not found» is latched for that recognition, a network failure is searched again, and a new recognition
 * cancels the search of the old one.
 */
class RecognitionResolveSlotTest {

    @Test
    fun `a second resolve while the first is in flight joins it`() = runBlocking {
        val slot = RecognitionResolveSlot<String?>()
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val search: suspend () -> Result<String?> = { calls++; gate.await(); Result.success("song") }
        val first = async(start = CoroutineStart.UNDISPATCHED) { slot.resolve("t1", this@runBlocking, search) }
        val second = async(start = CoroutineStart.UNDISPATCHED) { slot.resolve("t1", this@runBlocking, search) }
        yield()
        gate.complete(Unit)
        assertEquals("song", first.await().getOrNull())
        assertEquals("song", second.await().getOrNull())
        assertEquals(1, calls)
    }

    @Test
    fun `not found is latched for the same recognition`() = runBlocking {
        val slot = RecognitionResolveSlot<String?>()
        var calls = 0
        val search: suspend () -> Result<String?> = { calls++; Result.success(null) }
        assertNull(slot.resolve("t1", this, search).getOrThrow())
        assertNull(slot.resolve("t1", this, search).getOrThrow())
        assertEquals(1, calls)
    }

    @Test
    fun `a network failure is not latched and is searched again`() = runBlocking {
        val slot = RecognitionResolveSlot<String?>()
        var calls = 0
        val search: suspend () -> Result<String?> = {
            calls++
            if (calls == 1) Result.failure(IOException("offline")) else Result.success("song")
        }
        assertTrue(slot.resolve("t1", this, search).isFailure)
        assertEquals("song", slot.resolve("t1", this, search).getOrNull())
        assertEquals(2, calls)
    }

    @Test
    fun `a new recognition cancels the search of the old one`() = runBlocking {
        val slot = RecognitionResolveSlot<String?>()
        var oldCancelled = false
        val old = async(start = CoroutineStart.UNDISPATCHED) {
            runCatching {
                slot.resolve("t1", this@runBlocking) {
                    try {
                        awaitCancellation()
                    } finally {
                        oldCancelled = true
                    }
                }
            }
        }
        yield()
        assertEquals("other", slot.resolve("t2", this) { Result.success("other") }.getOrNull())
        assertTrue(old.await().isFailure)
        assertTrue(oldCancelled)
    }
}
