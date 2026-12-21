package iad1tya.echo.music.playback

/**
 * Row 1722 (owner 2026-12-20: «Has que el registro registre toda la parte inteligente para medirlo todo como se debe para que aquí
 * no estemos adivinando»; chose: each song that plays, each whole batch, repeats, a summary every 10 songs). What the smart queue
 * did, in the shared log: counts and song ids only (AGENTS.md rule 4: the video id is allowed), never a title, artist or list name.
 * Written only when something happens (a batch, a song change): nothing per frame. Memory only; every access under its lock.
 */
internal object QueueTrace {
    /** Songs looked back at for a repeat. */
    const val WINDOW = 30

    /** A summary line every this many songs. */
    const val SUMMARY_EVERY = 10

    /** An appended song whose artist sounded within this many songs counts as «artist again soon». */
    const val ARTIST_SOON = 5

    /** Where a song came from: Aura proposed it, YouTube's radio brought it, or the user chose it. */
    enum class Source(val key: String) { AURA("aura"), YOUTUBE("yt"), LIBRARY("lib"), USER("user") }

    /** How a song ended: to its end, skipped early, skipped later, or moved by something else (a new queue, an error). */
    enum class End { FULL, SKIP, NEXT, MOVED }

    /** One batch's way through the filters: each step's name and the songs left after it, in order. */
    class Funnel {
        private val steps = ArrayList<Pair<String, Int>>()

        @Synchronized
        fun step(name: String, left: Int) {
            steps += name to left
        }

        @Synchronized
        override fun toString(): String = steps.joinToString(" ") { "${it.first}=${it.second}" }
    }

    /** Pure: how many songs ago [key] last sounded in [recent] (most recent last; 1 = the song just before), null if not there. */
    fun gapOf(recent: List<String>, key: String?): Int? {
        if (key.isNullOrEmpty()) return null
        val i = recent.lastIndexOf(key)
        return if (i < 0) null else recent.size - i
    }

    /** Pure: the end of a song from its transition: natural end, a skip before [earlyMs], a later skip, or anything else. */
    fun endOf(natural: Boolean, userSkip: Boolean, heardMs: Long, earlyMs: Long): End = when {
        natural -> End.FULL
        userSkip && heardMs in 0 until earlyMs -> End.SKIP
        userSkip -> End.NEXT
        else -> End.MOVED
    }

    private val recentIds = ArrayList<String>()

    /** Primary artist keys (lowercased names or ids) — memory only, never logged. */
    private val recentArtists = ArrayList<String>()

    private val tally = HashMap<String, Int>()
    private var played = 0

    /** The repeat of the song that ended, as the log writes it: «song@3», «artist@2» or «-». */
    @Synchronized
    fun repeatOf(id: String, artistKey: String?): String {
        val song = gapOf(recentIds, id)
        val artist = gapOf(recentArtists, artistKey)
        return when {
            song != null -> "song@$song"
            artist != null -> "artist@$artist"
            else -> "-"
        }
    }

    /** How many of [artistKeys] (appended songs' primary artists) sounded within the last [ARTIST_SOON] songs. */
    @Synchronized
    fun artistsSoon(artistKeys: List<String?>, playingNow: String? = null): Int {
        val last = recentArtists.takeLast(ARTIST_SOON).toHashSet()
        if (playingNow != null) last += playingNow
        return artistKeys.count { it != null && it in last }
    }

    /**
     * Notes the song that ended; returns the summary line when it is the [SUMMARY_EVERY]-th since the last one (then the tally starts
     * again), else null.
     */
    @Synchronized
    fun noteEnded(id: String, artistKey: String?, source: Source, end: End, repeat: String): String? {
        recentIds += id
        if (artistKey != null) recentArtists += artistKey
        while (recentIds.size > WINDOW) recentIds.removeAt(0)
        while (recentArtists.size > WINDOW) recentArtists.removeAt(0)
        val heard = end == End.FULL
        val skipped = end == End.SKIP || end == End.NEXT
        if (heard) tally.merge("${source.key}Heard", 1, Int::plus)
        if (skipped) tally.merge("${source.key}Skip", 1, Int::plus)
        if (repeat.startsWith("song")) tally.merge("songRepeat", 1, Int::plus)
        // Review: a list or album the user chose repeats its artist by design; only the queue's own songs count.
        if (repeat.startsWith("artist") && source != Source.USER) tally.merge("artistRepeat", 1, Int::plus)
        played++
        if (played < SUMMARY_EVERY) return null
        val line = summary()
        played = 0
        tally.clear()
        return line
    }

    /** Row 1905: notes a try while browsing ([iad1tya.echo.music.reco.BrowseBurst]) for the summary. */
    @Synchronized
    fun noteBrowse() {
        tally.merge("browse", 1, Int::plus)
    }

    /** Notes a style change of the queue (the gate's lane or faith moved) for the summary. */
    @Synchronized
    fun noteStyleChange() {
        tally.merge("styleChange", 1, Int::plus)
    }

    @Synchronized
    internal fun resetForTest() {
        recentIds.clear()
        recentArtists.clear()
        tally.clear()
        played = 0
    }

    private fun n(key: String) = tally[key] ?: 0

    private fun summary(): String =
        "songs=$played aura=${n("auraHeard")}/${n("auraSkip")} yt=${n("ytHeard")}/${n("ytSkip")} " +
            "lib=${n("libHeard")}/${n("libSkip")} user=${n("userHeard")}/${n("userSkip")} songRepeat=${n("songRepeat")} artistRepeat=${n("artistRepeat")} " +
            "styleChange=${n("styleChange")} browse=${n("browse")}"
}
