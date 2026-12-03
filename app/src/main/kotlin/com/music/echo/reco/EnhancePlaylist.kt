package iad1tya.echo.music.reco

/**
 * «Mejorar lista» (owner 2026-12-03): the enhanced VIEW of an own playlist shows one suggestion after every [EVERY] songs,
 * like Spotify's Enhance. Pure: the screen asks where the suggestions go; nothing here is saved.
 */
object EnhancePlaylist {
    const val EVERY = 5

    /** Songs `[start, end)` of the list, then the suggestion at [suggestion] (an index into the visible ones), or none. */
    data class Segment(val start: Int, val end: Int, val suggestion: Int?)

    /**
     * One suggestion after each full block of [every] songs, while there are suggestions left; a list shorter than one
     * block still gets one, after its last song. Without suggestions it is the plain list: one segment, nothing in between.
     */
    fun segments(rowCount: Int, suggestionCount: Int, every: Int = EVERY): List<Segment> {
        val rows = rowCount.coerceAtLeast(0)
        if (suggestionCount <= 0 || rows == 0 || every <= 0) return listOf(Segment(0, rows, null))
        val out = ArrayList<Segment>()
        var start = 0
        var next = 0
        while (start < rows) {
            val end = minOf(start + every, rows)
            val afterThis = (end - start == every || rows < every) && next < suggestionCount
            out += Segment(start, end, if (afterThis) next++ else null)
            start = end
        }
        return out
    }

    /** The suggestions the view shows, in their ranked order: not hidden or just added, not already in the list, no repeats. */
    fun <T> visible(suggestions: List<T>, idOf: (T) -> String, gone: Set<String>, inPlaylist: Set<String>): List<T> =
        suggestions.filter { idOf(it) !in gone && idOf(it) !in inPlaylist }.distinctBy(idOf)
}
