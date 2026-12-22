package iad1tya.echo.music.reco

import android.content.Context
import java.io.File

/**
 * Registry row 2070 — what each playlist's suggestions («Mejorar», «Canciones sugeridas», «Mezcla inteligente») already did,
 * kept between sessions: the songs the user turned down for that list («✕», «Quitar sugerencia») and the ones the
 * user saw on earlier days, so reopening the list another day brings different ones.
 *
 * One small private file per profile, bounded, read and written off the main thread. A turned-down song stays out of
 * THAT list only until it is undone; it is not a «No me gusta». A shown song may come back after [SHOWN_DAYS]. Nothing here is logged.
 */
object SuggestionMemory {
    const val FILE_NAME = "suggestion_memory.tsv"
    const val SHOWN_DAYS = 30L
    const val REJECTED_CAP = 300
    const val SHOWN_CAP = 300
    /** Across every list; the oldest go first. */
    const val TOTAL_CAP = 6000

    enum class Kind { REJECTED, SHOWN }

    data class Entry(val playlistId: String, val kind: Kind, val songId: String, val day: Long)

    /** Pure: [entries] plus [songIds] for the list, each once (its first day is kept), within the caps. */
    fun added(entries: List<Entry>, playlistId: String, kind: Kind, songIds: Collection<String>, today: Long): List<Entry> {
        val live = entries.filterNot { it.kind == Kind.SHOWN && !isRecent(it.day, today) }
        val known = live.filter { it.playlistId == playlistId && it.kind == kind }
        val knownIds = known.mapTo(HashSet()) { it.songId }
        val fresh = songIds.distinct().filter { it.isNotBlank() && it !in knownIds }.map { Entry(playlistId, kind, it, today) }
        val cap = if (kind == Kind.REJECTED) REJECTED_CAP else SHOWN_CAP
        val drop = (known + fresh).dropLast(cap).toHashSet()
        val all = (live + fresh).filterNot { it in drop }
        val over = all.size - TOTAL_CAP
        if (over <= 0) return all
        // What was only shown goes before anything the user decided.
        val shownToDrop = all.filter { it.kind == Kind.SHOWN }.take(over).toHashSet()
        return all.filterNot { it in shownToDrop }.takeLast(TOTAL_CAP)
    }

    fun rejected(entries: List<Entry>, playlistId: String): Set<String> =
        entries.filter { it.playlistId == playlistId && it.kind == Kind.REJECTED }.mapTo(HashSet()) { it.songId }

    /** Shown on an earlier day: today's own stay, so reopening the list the same day does not change it. */
    fun shownBefore(entries: List<Entry>, playlistId: String, today: Long): Set<String> =
        entries.filter { it.playlistId == playlistId && it.kind == Kind.SHOWN && it.day != today && isRecent(it.day, today) }
            .mapTo(LinkedHashSet()) { it.songId }

    /** A day in the future (the clock went back) is not recent. */
    private fun isRecent(day: Long, today: Long) = today - day in 0 until SHOWN_DAYS

    /**
     * Pure: [ids] with the ones in [seenBefore] behind their equals — same [group], same [surelyFits] — and everything else in its
     * order. [kept] songs (the batch on screen) are never moved among themselves.
     */
    fun seenLast(
        ids: List<String>,
        group: (String) -> Int,
        surelyFits: (String) -> Boolean,
        seenBefore: Set<String>,
        kept: Set<String> = emptySet(),
    ): List<String> {
        val (batch, rest) = ids.partition { it in kept }
        return batch + rest.sortedWith(
            compareBy<String>({ group(it) }, { if (surelyFits(it)) 0 else 1 }, { if (it in seenBefore) 1 else 0 }),
        )
    }

    fun encode(e: Entry): String = listOf(e.playlistId, e.kind.name, e.songId, e.day).joinToString("\t")

    fun decode(line: String): Entry? {
        val p = line.split('\t')
        if (p.size != 4 || p[0].isBlank() || p[2].isBlank()) return null
        return Entry(p[0], Kind.entries.firstOrNull { it.name == p[1] } ?: return null, p[2], p[3].toLongOrNull() ?: return null)
    }

    private val lock = Any()

    fun read(file: File): List<Entry> = synchronized(lock) { readUnlocked(file) }

    private fun update(file: File, change: (List<Entry>) -> List<Entry>) {
        synchronized(lock) {
            val before = readUnlocked(file)
            val after = change(before)
            if (after == before) return
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(after.joinToString("\n", transform = ::encode))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        }
    }

    fun reject(file: File, playlistId: String, songId: String, today: Long) =
        update(file) { added(it, playlistId, Kind.REJECTED, listOf(songId), today) }

    fun forgive(file: File, playlistId: String, songId: String) =
        update(file) { all -> all.filterNot { it.playlistId == playlistId && it.kind == Kind.REJECTED && it.songId == songId } }

    fun shown(file: File, playlistId: String, songIds: Collection<String>, today: Long) =
        update(file) { added(it, playlistId, Kind.SHOWN, songIds, today) }

    fun today(): Long = java.time.LocalDate.now().toEpochDay()

    fun read(context: Context): List<Entry> = read(file(context))

    fun reject(context: Context, playlistId: String, songId: String) = reject(file(context), playlistId, songId, today())

    fun forgive(context: Context, playlistId: String, songId: String) = forgive(file(context), playlistId, songId)

    fun shown(context: Context, playlistId: String, songIds: Collection<String>) = shown(file(context), playlistId, songIds, today())

    private fun file(context: Context) = File(iad1tya.echo.music.utils.GuestProfile.dir(context.applicationContext.filesDir), FILE_NAME)

    private fun readUnlocked(file: File): List<Entry> =
        if (!file.isFile) emptyList() else file.readLines().mapNotNull(::decode)
}
