package iad1tya.echo.music.playback

import java.io.File

/**
 * Row 1260 — the per-song tail-silence memory ([MusicService.tailSilenceHintMs]) on disk.
 *
 * The map was session-only, learnt after a song's first crossfade, so with the endless radio nearly every song was a
 * first play and its silent tail was heard as a gap before the next one. It is now kept in one small private file
 * (`<id>\t<ms>` per line, at most [CAP] lines), read once when the service starts and rewritten through a temporary
 * file only when the map changes (a song with a tail of 2 s or more, or a stale entry cleared). Nothing here is logged.
 */
object TailSilenceHintStore {
    const val FILE_NAME = "tail_silence_hints.tsv"

    /** The same bound the in-memory map already had (cleared beyond 400 entries in [storeTailHint]). */
    const val CAP = 401

    private val lock = Any()

    fun encode(hints: Map<String, Long>): String =
        hints.entries
            .filter { it.key.isNotBlank() && '\t' !in it.key && '\n' !in it.key && it.value > 0L }
            .take(CAP)
            .joinToString("\n") { "${it.key}\t${it.value}" }

    fun decode(text: String): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (line in text.lineSequence()) {
            if (out.size >= CAP) break
            val parts = line.split('\t')
            if (parts.size != 2 || parts[0].isBlank()) continue
            val ms = parts[1].trim().toLongOrNull() ?: continue
            if (ms > 0L) out[parts[0]] = ms
        }
        return out
    }

    fun read(file: File): Map<String, Long> = synchronized(lock) {
        if (!file.isFile) emptyMap() else decode(file.readText())
    }

    /** Rewrites [file] through a temporary one, so a kill mid-write leaves the previous complete file. */
    fun write(file: File, hints: Map<String, Long>) {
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
