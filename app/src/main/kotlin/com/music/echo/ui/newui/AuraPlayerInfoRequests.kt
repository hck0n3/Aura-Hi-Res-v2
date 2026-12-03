package iad1tya.echo.music.ui.newui

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * One request per key at a time for the player's information cards under the lyrics: the inline lyrics, the queue's LETRA tab
 * and the full-screen lyrics can show the same card at once, and a card scrolled out and back in mid-request must not start a
 * second one. The request runs in its own scope (leaving the screen does not cancel it into a second one later); once it ends
 * the key is free again, so what is kept between requests is the source's own session cache. Pure (JVM-tested).
 */
internal class AuraPlayerInfoRequests(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val inFlight = ConcurrentHashMap<String, Deferred<Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> once(key: String, request: suspend () -> T): T {
        // LAZY: the completion hook is in place before the request can run, so it never removes a key it was not put under.
        val job = inFlight.computeIfAbsent(key) { k ->
            scope.async(start = CoroutineStart.LAZY) { request() }.also { d -> d.invokeOnCompletion { inFlight.remove(k, d) } }
        }
        return job.await() as T
    }

    companion object {
        val shared = AuraPlayerInfoRequests()
    }
}
