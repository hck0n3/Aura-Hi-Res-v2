package iad1tya.echo.music.playback

import java.io.File
import kotlin.math.abs

/**
 * Row 1260 — the per-song tail-silence memory ([MusicService.tailSilenceHintMs]) on disk.
 *
 * The map was session-only, learnt after a song's first crossfade, so with the endless radio nearly every song was a
 * first play and its silent tail was heard as a gap before the next one. It is now kept in one small private file
 * (`<id>\t<tailMs>\t<durationMs>` per line, at most [CAP] lines), read once when the service starts and rewritten
 * through a temporary file only when the map changes (a song with a tail of 2 s or more, or a stale entry cleared).
 * The song's duration is kept with its tail and a hint is only used while the playing duration matches it
 * ([durationMatches]): the same id can be another version (local file vs stream, another source), and a tail learnt
 * on one would cut real music on the other. Lines without a duration (the format of
 * this row's first commit, which never reached a beta) are dropped.
 * Nothing here is logged.
 */
object TailSilenceHintStore {
    const val FILE_NAME = "tail_silence_hints.tsv"

    /** The same bound the in-memory map already had (cleared beyond 400 entries in [storeTailHint]). */
    const val CAP = 401

    /** How far the playing duration may drift from the learnt one (container/decoder rounding) and keep the hint. */
    const val DURATION_TOLERANCE_MS = 1_000L

    data class Hint(val tailMs: Long, val durationMs: Long)

    private val lock = Any()

    /** A learnt tail applies only to the duration it was learnt on; unknown (null) never matches. */
    fun durationMatches(learntDurationMs: Long?, currentDurationMs: Long): Boolean =
        learntDurationMs != null && learntDurationMs > 0L && currentDurationMs > 0L &&
            abs(learntDurationMs - currentDurationMs) <= DURATION_TOLERANCE_MS

    fun encode(hints: Map<String, Hint>): String =
        hints.entries
            .filter { it.key.isNotBlank() && '\t' !in it.key && '\n' !in it.key && it.value.tailMs > 0L && it.value.durationMs > 0L }
            .take(CAP)
            .joinToString("\n") { "${it.key}\t${it.value.tailMs}\t${it.value.durationMs}" }

    fun decode(text: String): Map<String, Hint> {
        val out = LinkedHashMap<String, Hint>()
        for (line in text.lineSequence()) {
            if (out.size >= CAP) break
            val parts = line.split('\t')
            if (parts.size != 3 || parts[0].isBlank()) continue
            val tail = parts[1].trim().toLongOrNull() ?: continue
            val duration = parts[2].trim().toLongOrNull() ?: continue
            if (tail > 0L && duration > 0L) out[parts[0]] = Hint(tail, duration)
        }
        return out
    }

    fun read(file: File): Map<String, Hint> = synchronized(lock) {
        if (!file.isFile) emptyMap() else decode(file.readText())
    }

    /** Rewrites [file] through a temporary one, so a kill mid-write leaves the previous complete file. */
    fun write(file: File, hints: Map<String, Hint>) {
        synchronized(lock) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(encode(hints))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
