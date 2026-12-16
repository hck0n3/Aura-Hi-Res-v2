package iad1tya.echo.music.playback

import java.io.File

/**
 * Row 1470 («Transición DJ» profesional): what the DJ transition has measured about each song, kept on disk so every
 * song is measured once, never on each play (AGENTS.md rule 7). One line per song, `<id>` then `key=value` fields
 * separated by tabs (unknown keys are ignored, so a later field never breaks an older file), at most [CAP] lines,
 * rewritten through a temporary file only when something changed. Nothing here is logged.
 */
object DjTrackFactsStore {
    const val FILE_NAME = "dj_track_facts.tsv"

    /** The same bound as the tail-silence memory (row 1260). */
    const val CAP = 401

    /**
     * [durationMs]: the duration the song was measured on (0 = unknown). [leadMs]: leading digital silence (-1 = not
     * measured). [relTailMs]: music end measured from the end of the stream ([iad1tya.echo.music.playback.audio.DjEdgeAnalysis],
     * -1 = not measured). [hard] (row 1473): the song ends abruptly, 1/0, -1 = not measured.
     */
    data class Facts(
        val durationMs: Long = 0L,
        val leadMs: Long = -1L,
        val relTailMs: Long = -1L,
        val hard: Int = -1,
    )

    private val lock = Any()

    fun encode(facts: Map<String, Facts>): String =
        facts.entries
            .filter { it.key.isNotBlank() && '\t' !in it.key && '\n' !in it.key && '=' !in it.key }
            .take(CAP)
            .joinToString("\n") { (id, f) ->
                "$id\tdur=${f.durationMs}\tlead=${f.leadMs}\trel=${f.relTailMs}\thard=${f.hard}"
            }

    fun decode(text: String): Map<String, Facts> {
        val out = LinkedHashMap<String, Facts>()
        for (line in text.lineSequence()) {
            if (out.size >= CAP) break
            val parts = line.split('\t')
            val id = parts[0]
            if (parts.size < 2 || id.isBlank() || '=' in id) continue
            var f = Facts()
            for (field in parts.drop(1)) {
                val key = field.substringBefore('=', "")
                val value = field.substringAfter('=', "").trim()
                when (key) {
                    "dur" -> value.toLongOrNull()?.let { f = f.copy(durationMs = it.coerceAtLeast(0L)) }
                    "lead" -> value.toLongOrNull()?.let { f = f.copy(leadMs = it.coerceAtLeast(-1L)) }
                    "rel" -> value.toLongOrNull()?.let { f = f.copy(relTailMs = it.coerceAtLeast(-1L)) }
                    "hard" -> value.toIntOrNull()?.let { f = f.copy(hard = it.coerceIn(-1, 1)) }
                }
            }
            out[id] = f
        }
        return out
    }

    fun read(file: File): Map<String, Facts> = synchronized(lock) {
        if (!file.isFile) emptyMap() else decode(file.readText())
    }

    /** Rewrites [file] through a temporary one, so a kill mid-write leaves the previous complete file. */
    fun write(file: File, facts: Map<String, Facts>) {
        synchronized(lock) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(encode(facts))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }
}
