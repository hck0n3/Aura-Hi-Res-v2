package iad1tya.echo.music.reco

/**
 * Row 1672 (owner 2026-12-18, «Saltos que enseñan más rápido»: «si saltas 2 canciones seguidas del mismo estilo en una cola, la cola
 * deja de poner ese estilo el resto de la sesión»). Pure: the run of early skips, the style it puts out, and what that style keeps out.
 */
object SkipRunStyle {
    /** Songs skipped early one right after another that put their shared style out. */
    const val RUN = 2

    /**
     * The run after one more song changed: an early skip joins it (only the last [RUN] are kept); anything else — a song heard to its
     * end, a song skipped late — ends it.
     */
    fun <T> next(run: List<T>, song: T, earlySkip: Boolean): List<T> =
        if (earlySkip) (run + song).takeLast(RUN) else emptyList()

    /**
     * The style the run puts out: the last [RUN] skipped songs' styles are all KNOWN and the same, and it is none of [kept] (the seed's
     * own styles and whatever the user asked for). An unknown style never counts. Null when nothing is put out.
     */
    fun excluded(styles: List<String?>, kept: Set<String>): String? {
        if (styles.size < RUN) return null
        val last = styles.takeLast(RUN)
        val style = last.first() ?: return null
        if (last.any { it != style } || style in kept) return null
        return style
    }

    /** Whether a song of [style] stays out: its style is KNOWN, put out in this queue, and not one the user asked for ([asked]). */
    fun keepsOut(style: String?, out: Set<String>, asked: Set<String>): Boolean =
        style != null && style in out && style !in asked

    /** The queued songs ([SessionStyle.Queued]) of a style put out ([out]); the context's own artists and unknown styles stay. */
    fun queuedOut(queued: List<SessionStyle.Queued>, out: Set<String>): Set<String> =
        queued.filter { !it.ownArtist && keepsOut(it.style, out, emptySet()) }.mapTo(HashSet()) { it.id }
}
