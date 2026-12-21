package iad1tya.echo.music.lyrics

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Which provider's lyrics LyricsHelper shows (row 1210, owner 2026-12-14: «QUIERO QUE LA PRIORIDAD SEA [lrc.red] Y LOS DEMÁS
 * DE RESPALDO, PERO LOS DE RESPALDO QUE SEAN PRIMERO LOS DE LETRA POR LETRA Y DE ALLÍ LOS DEMÁS»; row 1790, owner 2026-12-21:
 * «de primero a SimpMusic y luego los demás de mejor a inferior»).
 *
 *  · The [Entry.priority] providers (SimpMusic, then lrc.red, only while they head the order:
 *    [LyricsProviderRegistry.leadsWithPriority]) are ALWAYS awaited, up to their own per-provider timeout, whatever the
 *    backups hold; a priority provider wins at once with any timed lyrics, word- or line-timed, once every priority provider
 *    ahead of it has answered (SimpMusic's timed lyrics beat lrc.red's). lrc.red's search + TTML requests can take ~5 s on
 *    mobile; a quicker backup must not beat it on timing, because the shown lyrics are saved for good.
 *  · Only when it has nothing do the backups compete: word-timed beats line-timed, which beats plain text; the order breaks
 *    ties.
 *  · Answers are read as they COME, not in order, so a finished result is never lost behind a slow provider.
 *  · Among the backups the wait is bounded: one deadline, set at the first displayable answer and never extended; at the
 *    deadline the best answer already in counts; if a priority provider is still pending it is still awaited, and backups
 *    that answer meanwhile still count, so the result is out by the priority providers' own timeout at most. Before it, the search only
 *    waits for a backup that could still beat what is held: with a word-timed result, a word-capable provider
 *    ([Entry.wordCapable]) ahead of it in the order; with a line-timed one, a word-capable provider or one ahead of it in the
 *    order; with plain text, any.
 *  · The lazy last-resort tail ([Entry.lazy]) starts only when everything ahead answered with nothing (rule 7), and then all
 *    of it at once; once started, its providers are waited for by the same rules, never dropped.
 */
@OptIn(ExperimentalCoroutinesApi::class) // SelectBuilder.onTimeout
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
                    // A provider's own withTimeout escaping it is a CancellationException too: while the race is still
                    // running that is «no answer» (it must still be counted, or the search would wait for it forever);
                    // a real cancellation (song skipped, race over) propagates.
                    ensureActive()
                    null
                } catch (e: Exception) {
                    Result.failure(e)
                }
                answers.trySend(index to answer) // unlimited channel: never suspends, never fails while open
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

        // A backup still running that could beat [best] (the priority providers are handled apart: they are always awaited).
        fun couldBeat(index: Int, best: Int): Boolean = when (kinds[best]) {
            Kind.WORD -> entries[index].wordCapable && index < best
            Kind.LINE -> entries[index].wordCapable || index < best
            else -> true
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
                // Row 1790: a priority answer wins only once every priority provider ahead of it has answered.
                if (best != null && rank(best) == 3 && (0 until best).none { entries[it].priority && !answered[it] }) {
                    chosen = best
                    break@search
                }
                val pending = entries.indices.filter { started[it] && !answered[it] }
                if (best == null) {
                    if (pending.isEmpty()) {
                        val tail = entries.indices.filter { !started[it] }
                        if (tail.isEmpty()) break@search
                        tail.forEach {
                            started[it] = true
                            jobs[it].start()
                        }
                        continue@search
                    }
                    read(answers.receive())
                    continue@search
                }
                // The priority providers are awaited whatever the backups hold, bounded only by their own per-provider timeout.
                if (pending.any { entries[it].priority }) {
                    read(answers.receive())
                    continue@search
                }
                val remaining = deadlineMs - nowMs()
                if (remaining <= 0) {
                    // The deadline: whatever already finished still counts, then the best answer in is shown.
                    while (true) read(answers.tryReceive().getOrNull() ?: break)
                    chosen = best()
                    break@search
                }
                if (pending.none { couldBeat(it, best) }) {
                    chosen = best
                    break@search
                }
                // Atomic: an answer is either taken or left in the channel, never lost to the timeout.
                select<Unit> {
                    answers.onReceive { read(it) }
                    onTimeout(remaining) {}
                }
            }
        } finally {
            // Also completes the lazy jobs never started, so this scope does not wait on them.
            jobs.forEach { it.cancel() }
        }
        chosen?.let { Pick(it, texts[it]!!) }
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000
}
