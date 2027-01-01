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
     * Row 1474 (beat matching), from the song's start (A) and from its end (Z): [bpmA]/[bpmZ] the tempo (-1 = not
     * analysed, 0 = analysed, no steady beat); [beatA] a beat in media ms from the start, [beatZ] one in ms before the
     * end; [barA]/[barZ] 1 when that beat is a downbeat. [hiResA] (row 1479): 1 when the song plays through a float
     * route or above 48 kHz (never stretched: that would move it to the 16-bit chain), 0 when not, -1 = not measured.
     * [loudA] (row 2363): where a long soft start gives way to the full song, 0 = it has none, -1 = not measured.
     * Row 2370 («DJ Pro»), from 90 s of each end, -1 = not measured, -2 = there is none: [takeA] where a strong part begins, with
     * [takeBpmA] its tempo (0 = no steady beat); [solidZ] and [exitZ] where the music stops being whole and where its last phrase
     * ends, in ms before the end, with [exitBpmZ] the tempo there. Row 2391: [keptA]/[keptZ] 1 = that end has no clear
     * beat of its own but keeps the tempo of the other one.
     * [fallsZ]: row 2392, how long before the end the music was last whole when it only goes down from there ([iad1tya.echo.music.playback.audio.DjEdgeAnalysis.fallsHop]);
     * -1 = not measured, 0 = it does not. Row 2393: [bentA], [bentZ] and [takeBent] 1 = that beat speeds up and slows down, and is only
     * known around where it was measured. Row 2401: [earA]/[earZ] 1 = the beat of that end is the one
     * [iad1tya.echo.music.playback.audio.DjTrainedEar] heard: no other replaces it, and it replaces any other.
     * Row 2366, heard before the song's turn ([MatchOrder]): the key of its start and of its end ([iad1tya.echo.music.playback.audio.DjKey];
     * -1 = not measured, 0 = no notes) and their tempos (0 = no steady beat), which only order the queue.
     * Row 2416, with what «DJ Pro» measures: [takesA] and [leavesZ], the figure of its drums where it comes in and where it is left
     * ([iad1tya.echo.music.playback.audio.DjRhythm], "" = unknown), and [latinA] and [latinZ], how much each end is tropical music (0 to 1, -1 = unknown).
     * Row 2422, with them: [volA] and [volZ], how loud it is heard where it comes in and where it is left (LUFS, 0 = unknown).
     */
    data class Facts(
        val durationMs: Long = 0L,
        val leadMs: Long = -1L,
        val relTailMs: Long = -1L,
        val hard: Int = -1,
        val fallsZ: Long = -1L,
        val bpmA: Double = -1.0,
        val beatA: Long = -1L,
        val barA: Int = 0,
        val bentA: Int = 0,
        val bpmZ: Double = -1.0,
        val beatZ: Long = -1L,
        val barZ: Int = 0,
        val bentZ: Int = 0,
        val hiResA: Int = -1,
        val loudA: Long = -1L,
        val takeA: Long = -1L,
        val takeBpmA: Double = 0.0,
        val takeBent: Int = 0,
        val solidZ: Long = -1L,
        val exitZ: Long = 0L,
        val exitBpmZ: Double = 0.0,
        val keptA: Int = 0,
        val keptZ: Int = 0,
        val keyA: Int = -1,
        val keyZ: Int = -1,
        val paceA: Double = 0.0,
        val paceZ: Double = 0.0,
        val earA: Int = 0,
        val earZ: Int = 0,
        val takesA: String = "",
        val leavesZ: String = "",
        val latinA: Double = -1.0,
        val latinZ: Double = -1.0,
        val volA: Double = 0.0,
        val volZ: Double = 0.0,
    )

    /**
     * Row 2101: the beat analysis a file's tempos come from ([iad1tya.echo.music.playback.audio.DjBeatAnalysis]), written as `bv=`.
     * A line from an older analysis keeps its tempos, but a «no steady beat» (0) there, or two readings that clash
     * ([oldReadingsClash]), is measured again once by the new one.
     */
    const val BEAT_VERSION = 4 // row 2393: a beat that moves

    /** Row 2391: the same for what «DJ Pro» measures (`pv=`): an older reading is measured again once. */
    const val PRO_VERSION = 7 // row 2422: how loud each end is

    /**
     * Row 2101 review: two tempos of the older analysis that are neither the same (within 4 %) nor one double the other — the
     * 3/4 and 2/3 misreads it made of a syncopated bass (86 against 129) — so both are measured again.
     */
    internal fun oldReadingsClash(a: Double, z: Double): Boolean {
        if (a <= 0.0 || z <= 0.0) return false
        val r = maxOf(a, z) / minOf(a, z)
        return r > 1.04 && kotlin.math.abs(r - 2.0) > 0.08
    }

    private val lock = Any()

    /** A tempo with four decimals, locale-free (a comma decimal separator would break the file). */
    private fun bpm(v: Double): String = if (v < 0.0) "-1" else java.math.BigDecimal(v).setScale(4, java.math.RoundingMode.HALF_UP).toPlainString()

    fun encode(facts: Map<String, Facts>): String =
        facts.entries
            .filter { it.key.isNotBlank() && '\t' !in it.key && '\n' !in it.key && '=' !in it.key }
            .take(CAP)
            .joinToString("\n") { (id, f) ->
                "$id\tdur=${f.durationMs}\tlead=${f.leadMs}\trel=${f.relTailMs}\thard=${f.hard}\tfallsZ=${f.fallsZ}" +
                    "\tbpmA=${bpm(f.bpmA)}\tbeatA=${f.beatA}\tbarA=${f.barA}\tbpmZ=${bpm(f.bpmZ)}\tbeatZ=${f.beatZ}\tbarZ=${f.barZ}\thiRes=${f.hiResA}\tloudA=${f.loudA}\ttakeA=${f.takeA}\ttakeBpmA=${bpm(f.takeBpmA)}\tsolidZ=${f.solidZ}\texitZ=${f.exitZ}\texitBpmZ=${bpm(f.exitBpmZ)}\tkeptA=${f.keptA}\tkeptZ=${f.keptZ}\tpv=$PRO_VERSION\tbentA=${f.bentA}\tbentZ=${f.bentZ}\ttakeBent=${f.takeBent}\tkeyA=${f.keyA}\tkeyZ=${f.keyZ}\tpaceA=${bpm(f.paceA)}\tpaceZ=${bpm(f.paceZ)}\tearA=${f.earA}\tearZ=${f.earZ}\ttakesA=${f.takesA}\tleavesZ=${f.leavesZ}\tlatinA=${bpm(f.latinA)}\tlatinZ=${bpm(f.latinZ)}\tvolA=${bpm(f.volA)}\tvolZ=${bpm(f.volZ)}\tbv=$BEAT_VERSION"
            }

    fun decode(text: String): Map<String, Facts> {
        val out = LinkedHashMap<String, Facts>()
        for (line in text.lineSequence()) {
            if (out.size >= CAP) break
            val parts = line.split('\t')
            val id = parts[0]
            if (parts.size < 2 || id.isBlank() || '=' in id) continue
            var f = Facts()
            var beatVersion = 1
            var proVersion = 1
            for (field in parts.drop(1)) {
                val key = field.substringBefore('=', "")
                val value = field.substringAfter('=', "").trim()
                when (key) {
                    "dur" -> value.toLongOrNull()?.let { f = f.copy(durationMs = it.coerceAtLeast(0L)) }
                    "lead" -> value.toLongOrNull()?.let { f = f.copy(leadMs = it.coerceAtLeast(-1L)) }
                    "rel" -> value.toLongOrNull()?.let { f = f.copy(relTailMs = it.coerceAtLeast(-1L)) }
                    "hard" -> value.toIntOrNull()?.let { f = f.copy(hard = it.coerceIn(-1, 1)) }
                    "fallsZ" -> value.toLongOrNull()?.let { f = f.copy(fallsZ = it.coerceAtLeast(-1L)) }
                    "bpmA" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(bpmA = it.coerceIn(-1.0, 400.0)) }
                    "beatA" -> value.toLongOrNull()?.let { f = f.copy(beatA = it.coerceAtLeast(-1L)) }
                    "barA" -> value.toIntOrNull()?.let { f = f.copy(barA = it.coerceIn(0, 1)) }
                    "bentA" -> f = f.copy(bentA = if (value == "1") 1 else 0)
                    "bentZ" -> f = f.copy(bentZ = if (value == "1") 1 else 0)
                    "takeBent" -> f = f.copy(takeBent = if (value == "1") 1 else 0)
                    "bpmZ" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(bpmZ = it.coerceIn(-1.0, 400.0)) }
                    "beatZ" -> value.toLongOrNull()?.let { f = f.copy(beatZ = it.coerceAtLeast(-1L)) }
                    "barZ" -> value.toIntOrNull()?.let { f = f.copy(barZ = it.coerceIn(0, 1)) }
                    "hiRes" -> value.toIntOrNull()?.let { f = f.copy(hiResA = it.coerceIn(-1, 1)) }
                    "hiResA" -> if (value == "0") f = f.copy(hiResA = 0) // row 2406: its 1 was also said of any song heard with «Procesado en 32 bits»
                    "loudA" -> value.toLongOrNull()?.let { f = f.copy(loudA = it.coerceAtLeast(-1L)) }
                    "takeA" -> value.toLongOrNull()?.let { f = f.copy(takeA = it.coerceAtLeast(-2L)) }
                    "takeBpmA" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(takeBpmA = it.coerceIn(0.0, 400.0)) }
                    "solidZ" -> value.toLongOrNull()?.let { f = f.copy(solidZ = it.coerceAtLeast(-2L)) }
                    "exitZ" -> value.toLongOrNull()?.let { f = f.copy(exitZ = it.coerceAtLeast(0L)) }
                    "exitBpmZ" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(exitBpmZ = it.coerceIn(0.0, 400.0)) }
                    "keptA" -> value.toIntOrNull()?.let { f = f.copy(keptA = it.coerceIn(0, 1)) }
                    "keptZ" -> value.toIntOrNull()?.let { f = f.copy(keptZ = it.coerceIn(0, 1)) }
                    "pv" -> value.toIntOrNull()?.let { proVersion = it }
                    "keyA" -> value.toIntOrNull()?.let { f = f.copy(keyA = it.coerceIn(-1, 24)) }
                    "keyZ" -> value.toIntOrNull()?.let { f = f.copy(keyZ = it.coerceIn(-1, 24)) }
                    "paceA" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(paceA = it.coerceIn(0.0, 400.0)) }
                    "paceZ" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(paceZ = it.coerceIn(0.0, 400.0)) }
                    "earA" -> f = f.copy(earA = if (value == "1") 1 else 0)
                    "earZ" -> f = f.copy(earZ = if (value == "1") 1 else 0)
                    "takesA" -> f = f.copy(takesA = value)
                    "leavesZ" -> f = f.copy(leavesZ = value)
                    "latinA" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(latinA = it.coerceIn(-1.0, 1.0)) }
                    "latinZ" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(latinZ = it.coerceIn(-1.0, 1.0)) }
                    "volA" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(volA = it.coerceIn(-70.0, 0.0)) }
                    "volZ" -> value.toDoubleOrNull()?.takeIf { it.isFinite() }?.let { f = f.copy(volZ = it.coerceIn(-70.0, 0.0)) }
                    "bv" -> value.toIntOrNull()?.let { beatVersion = it }
                }
            }
            if (beatVersion < BEAT_VERSION) { // row 2101
                if (oldReadingsClash(f.bpmA, f.bpmZ)) f = f.copy(bpmA = -1.0, beatA = -1L, barA = 0, bpmZ = -1.0, beatZ = -1L, barZ = 0)
                if (f.bpmA == 0.0) f = f.copy(bpmA = -1.0)
                if (f.bpmZ == 0.0) f = f.copy(bpmZ = -1.0)
            }
            if (proVersion < PRO_VERSION) { // row 2391
                f = f.copy(takeA = -1L, takeBpmA = 0.0, solidZ = -1L, exitZ = 0L, exitBpmZ = 0.0, keptA = 0, keptZ = 0, takesA = "", leavesZ = "", latinA = -1.0, latinZ = -1.0, volA = 0.0, volZ = 0.0)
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
