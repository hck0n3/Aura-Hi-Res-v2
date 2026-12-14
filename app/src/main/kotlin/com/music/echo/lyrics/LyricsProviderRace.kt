package iad1tya.echo.music.lyrics

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.cancellation.CancellationException

/**
 * Which provider's lyrics LyricsHelper shows (row 1210, owner 2026-12-14: «QUIERO QUE LA PRIORIDAD SEA [lrc.red] Y LOS DEMÁS
 * DE RESPALDO, PERO LOS DE RESPALDO QUE SEAN PRIMERO LOS DE LETRA POR LETRA Y DE ALLÍ LOS DEMÁS»).
 *
 *  · The [Entry.priority] provider (lrc.red) wins at once with any timed lyrics, word- or line-timed.
 *  · Only when it has nothing (or before it answers, for at most [pick]'s hunt) do the backups compete: word-timed beats
 *    line-timed, which beats plain text; the order breaks ties.
 *  · Answers are read as they COME, not in order, so a finished result is never lost behind a slow provider.
 *  · Once something displayable is in hand, the wait is bounded: one deadline, set at the first displayable answer and never
 *    extended; at the deadline the best answer already in is shown. Before it, the search only waits for a provider that could
 *    still beat what is held: lrc.red; with a line-timed result, a provider that can give word timings ([Entry.wordCapable]);
 *    with a word-timed one, a word-capable provider ahead of it in the order; with plain text, any.
 *  · The lazy last-resort tail ([Entry.lazy]) starts only when everything ahead answered with nothing (rule 7), and then all
 *    of it at once; once started, its providers are waited for by the same rules, never dropped.
 */
internal object LyricsProviderRace {
    enum class Kind { PLAIN, LINE, WORD }

    class Entry(
        val priority: Boolean,
        val wordCapable: Boolean,
        val lazy: Boolean,
        /** The provider's answer: null for a timeout, a failure for «no lyrics». */
        val fetch: suspend () -> Result<String>?,
    )

    data class Pick(val index: Int, val lyrics: String)

    /** Timed lyrics open with a real LRC timestamp; word-timed ones also carry word timings the player can read. */
    suspend fun kindOf(lyrics: String): Kind = when {
        !LyricsHelper.SYNCED_LINE.containsMatchIn(lyrics.trimStart().take(24)) -> Kind.PLAIN
        // Parsed off the main thread (MusicService asks from Dispatchers.Main).
        withContext(Dispatchers.Default) { LyricsHelper.isWordSynced(lyrics) } -> Kind.WORD
        else -> Kind.LINE
    }

    /**
     * The chosen answer, or null when no provider had lyrics. [onAnswer] sees every answer read (for the circuit breaker and
     * the log). Every provider still running when this returns is cancelled.
     */
    suspend fun pick(
        entries: List<Entry>,
        huntMs: Long,
        onAnswer: (index: Int, answer: Result<String>?) -> Unit = { _, _ -> },
    ): Pick? = coroutineScope {
        val answers = Channel<Pair<Int, Result<String>?>>(Channel.UNLIMITED)
        val jobs = entries.mapIndexed { index, entry ->
            launch(start = if (entry.lazy) CoroutineStart.LAZY else CoroutineStart.DEFAULT) {
                val answer = try {
                    entry.fetch()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                answers.send(index to answer)
            }
        }
        val started = BooleanArray(entries.size) { !entries[it].lazy }
        val answered = BooleanArray(entries.size)
        val kinds = arrayOfNulls<Kind>(entries.size)
        val texts = arrayOfNulls<String>(entries.size)
        var deadlineMs = Long.MAX_VALUE

        fun rank(index: Int): Int {
            val kind = kinds[index] ?: return -1
            return if (entries[index].priority && kind != Kind.PLAIN) 3 else kind.ordinal
        }

        fun best(): Int? = entries.indices.filter { kinds[it] != null }
            .maxWithOrNull(compareBy<Int> { rank(it) }.thenByDescending { it })

        fun couldStillBeat(best: Int): Boolean {
            if (rank(best) == 3) return false
            val held = kinds[best]
            return entries.indices.any { index ->
                started[index] && !answered[index] && (
                    entries[index].priority || when (held) {
                        Kind.WORD -> entries[index].wordCapable && index < best
                        Kind.LINE -> entries[index].wordCapable
                        else -> true
                    }
                    )
            }
        }

        suspend fun read(answer: Pair<Int, Result<String>?>) {
            val (index, result) = answer
            answered[index] = true
            onAnswer(index, result)
            val lyrics = result?.getOrNull()
            if (!lyrics.isNullOrBlank()) {
                kinds[index] = kindOf(lyrics)
                texts[index] = lyrics
                if (deadlineMs == Long.MAX_VALUE) deadlineMs = nowMs() + huntMs
            }
        }

        var chosen: Int? = null
        try {
            search@ while (true) {
                val best = best()
                if (best != null && !couldStillBeat(best)) {
                    chosen = best
                    break@search
                }
                if (entries.indices.none { started[it] && !answered[it] }) {
                    val tail = entries.indices.filter { !started[it] }
                    if (best == null && tail.isNotEmpty()) {
                        tail.forEach {
                            started[it] = true
                            jobs[it].start()
                        }
                        continue@search
                    }
                    chosen = best
                    break@search
                }
                val next = if (deadlineMs == Long.MAX_VALUE) {
                    answers.receive()
                } else {
                    val remaining = deadlineMs - nowMs()
                    if (remaining > 0) withTimeoutOrNull(remaining) { answers.receive() } else null
                }
                if (next == null) {
                    // The deadline: whatever already finished still counts, then the best answer in is shown.
                    while (true) read(answers.tryReceive().getOrNull() ?: break)
                    chosen = best()
                    break@search
                }
                read(next)
            }
        } finally {
            // Also completes the lazy jobs never started, so this scope does not wait on them.
            jobs.forEach { it.cancel() }
        }
        chosen?.let { Pick(it, texts[it]!!) }
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000
}
