package iad1tya.echo.music.cloud

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Request
import okhttp3.Response
import java.io.IOException

/**
 * Row 2334, as Aura PC does (`cloud/flow.rs`): now and then a cloud takes many seconds to answer one request while it answers the next
 * at once. A song's open still unanswered after [slowMs] is asked a second time beside the first; the first good answer is used and
 * the other request is cancelled. Only `enqueue`, which is what media3's OkHttp source calls.
 */
internal class CloudHedgedCalls(private val calls: Call.Factory, private val slowMs: Long = SLOW_MS) : Call.Factory {
    override fun newCall(request: Request): Call = Hedged(calls.newCall(request)) { calls.newCall(request) }

    private inner class Hedged(private val first: Call, private val again: () -> Call) : Call by first {
        private val asked = ArrayList<Call>(2)
        private var pending = 0
        private var over = false
        private var cancelled = false
        private var timer: Job? = null

        override fun enqueue(responseCallback: Callback) {
            ask(first, responseCallback)
            val waiting = scope.launch {
                delay(slowMs)
                ask(null, responseCallback)
            }
            synchronized(this) {
                timer = waiting
                if (over || cancelled) waiting.cancel()
            }
        }

        override fun cancel() {
            val all = synchronized(this) {
                cancelled = true
                timer?.cancel()
                asked.toList()
            }
            first.cancel()
            all.forEach { it.cancel() }
        }

        override fun isCanceled(): Boolean = synchronized(this) { cancelled }

        private fun ask(given: Call?, callback: Callback) {
            val call = synchronized(this) {
                if (over || (cancelled && given == null)) return
                (given ?: again()).also {
                    asked += it
                    pending++
                }
            }
            call.enqueue(object : Callback {
                override fun onResponse(call: Call, response: Response) {
                    if (settle(call, good = response.isSuccessful)) callback.onResponse(this@Hedged, response) else response.close()
                }

                override fun onFailure(call: Call, e: IOException) {
                    if (settle(call, good = false)) callback.onFailure(this@Hedged, e)
                }
            })
        }

        /** Whether this answer is the one given: the first good one, or a bad one when no other is on its way. */
        private fun settle(call: Call, good: Boolean): Boolean {
            val others = synchronized(this) {
                pending--
                if (over || (!good && pending > 0)) return false
                over = true
                timer?.cancel()
                asked.filter { it !== call }
            }
            others.forEach { it.cancel() }
            return true
        }
    }

    companion object {
        /** Aura PC's `SLOW`. */
        const val SLOW_MS = 4_000L
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
