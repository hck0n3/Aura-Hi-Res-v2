package iad1tya.echo.music.playback

/**
 * Owner 2026-12-18 («que guarde fechas»): the smart queue's saved no-repeat memory (`persistent_no_repeat.data`) keeps WHEN
 * each entry was heard, so only the last [NoRepeatKey.HISTORY_WINDOW_DAYS] days block a song, as the play history already
 * does (row 1617). An entry saved before dates existed is dated at the first load that reads it, so it frees itself one
 * window later and nothing is lost.
 *
 * Pure functions, no Android types: unit-testable on the JVM.
 */
object NoRepeatMemory {

    const val WINDOW_MILLIS: Long = NoRepeatKey.HISTORY_WINDOW_DAYS * 24L * 60L * 60L * 1000L

    /**
     * One saved list ([entries]) and its parallel dates ([dates], epoch millis), as read from the file. Dates missing, of
     * another size or not a number count as [now]; a date in the future (clock moved back) also counts as [now]. Entries
     * heard more than [WINDOW_MILLIS] ago are dropped. Keeps the saved order.
     */
    fun load(entries: Any?, dates: Any?, now: Long): LinkedHashMap<String, Long> {
        val out = LinkedHashMap<String, Long>()
        val list = entries as? List<*> ?: return out
        val times = (dates as? List<*>)?.takeIf { it.size == list.size }
        list.forEachIndexed { i, e ->
            if (e !is String) return@forEachIndexed
            val at = ((times?.get(i) as? Long) ?: now).coerceAtMost(now)
            if (at > now - WINDOW_MILLIS) out[e] = at
        }
        return out
    }

    /**
     * What is written back: [stored] in its order, then the session's [session] entries not in it, then [heard] moved to the
     * end (so the cut to the newest [limit] keeps them). A session entry is dated [seenAt] (when this process first saved
     * it), or its saved date if that is newer. Returns the entries and their parallel dates.
     */
    fun snapshot(
        stored: Map<String, Long>,
        session: List<String>,
        heard: List<String>,
        seenAt: (String) -> Long,
        limit: Int,
    ): Pair<ArrayList<String>, ArrayList<Long>> {
        val merged = LinkedHashMap<String, Long>(stored)
        session.forEach { merged[it] = maxOf(stored[it] ?: Long.MIN_VALUE, seenAt(it)) }
        heard.forEach { val at = maxOf(stored[it] ?: Long.MIN_VALUE, seenAt(it)); merged.remove(it); merged[it] = at }
        val keys = ArrayList(merged.keys)
        val from = (keys.size - limit).coerceAtLeast(0)
        val kept = ArrayList(keys.subList(from, keys.size))
        return kept to kept.mapTo(ArrayList(kept.size)) { merged.getValue(it) }
    }
}
