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
 * the key is free again, so what is kept between requests is the source's own session cache. An answer the caller calls
 * [failed] (no network) is handed back for [FAILURE_PAUSE_MS] instead of asking again each time the card comes back into
 * view. Pure (JVM-tested).
 */
internal class AuraPlayerInfoRequests(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val inFlight = ConcurrentHashMap<String, Deferred<Any?>>()
    private val failures = ConcurrentHashMap<String, Pair<Long, Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> once(key: String, failed: (T) -> Boolean = { false }, request: suspend () -> T): T {
        failures[key]?.let { (at, answer) ->
            if (now() - at < FAILURE_PAUSE_MS) return answer as T
            failures.remove(key)
        }
        // LAZY: the completion hook is in place before the request can run, so it never removes a key it was not put under.
        val job = inFlight.computeIfAbsent(key) { k ->
            scope.async(start = CoroutineStart.LAZY) {
                request().also { answer -> if (failed(answer)) remember(k, answer) }
            }.also { d -> d.invokeOnCompletion { inFlight.remove(k, d) } }
        }
        return job.await() as T
    }

    private fun remember(key: String, answer: Any?) {
        val at = now()
        if (failures.size >= MAX_FAILURES) failures.entries.removeIf { at - it.value.first >= FAILURE_PAUSE_MS }
        failures[key] = at to answer
    }

    companion object {
        /** How long an unanswered request is not repeated (chosen, not measured: «unos minutos»). */
        const val FAILURE_PAUSE_MS = 5 * 60_000L

        /** Past this many remembered failures, the expired ones are dropped. */
        private const val MAX_FAILURES = 100

        val shared = AuraPlayerInfoRequests()
    }
}
