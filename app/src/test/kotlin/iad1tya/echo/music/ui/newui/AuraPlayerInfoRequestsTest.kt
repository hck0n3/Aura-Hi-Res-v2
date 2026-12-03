package iad1tya.echo.music.ui.newui

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

/** The player's information cards ask each source once at a time (AGENTS rule 7), and a finished key can be asked again. */
class AuraPlayerInfoRequestsTest {

    private fun requests() = AuraPlayerInfoRequests(CoroutineScope(SupervisorJob() + Dispatchers.Default))

    @Test
    fun `two cards asking the same key at once share one request`() = runBlocking {
        val requests = requests()
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val answers = (1..2).map {
            async {
                requests.once("credits:abc") {
                    calls.incrementAndGet()
                    gate.await()
                    "answer"
                }
            }
        }
        repeat(20) { yield() }
        gate.complete(Unit)
        assertEquals(listOf("answer", "answer"), withTimeout(5_000) { answers.awaitAll() })
        assertEquals(1, calls.get())
    }

    @Test
    fun `different keys run their own request`() = runBlocking {
        val requests = requests()
        val calls = AtomicInteger()
        assertEquals("a", requests.once("a") { calls.incrementAndGet(); "a" })
        assertEquals("b", requests.once("b") { calls.incrementAndGet(); "b" })
        assertEquals(2, calls.get())
    }

    @Test
    fun `a finished request frees its key, so an unanswered one is asked again`() = runBlocking {
        val requests = requests()
        val calls = AtomicInteger()
        assertEquals(null, requests.once<String?>("spotify:UC1") { calls.incrementAndGet(); null })
        // The completion hook runs right after the answer; give it a moment.
        withTimeout(5_000) {
            while (true) {
                if (requests.once<String?>("spotify:UC1") { calls.incrementAndGet(); "found" } == "found") break
                yield()
            }
        }
        assertEquals(2, calls.get())
    }

    @Test
    fun `a caller that gives up does not cancel the shared request`() = runBlocking {
        val requests = requests()
        val calls = AtomicInteger()
        val gate = CompletableDeferred<Unit>()
        val first = async {
            requests.once("artist:UC2") { calls.incrementAndGet(); gate.await(); "page" }
        }
        repeat(20) { yield() }
        first.cancel()
        val second = async {
            requests.once("artist:UC2") { calls.incrementAndGet(); "again" }
        }
        repeat(20) { yield() }
        gate.complete(Unit)
        assertEquals("page", withTimeout(5_000) { second.await() })
        assertEquals(1, calls.get())
    }
}
