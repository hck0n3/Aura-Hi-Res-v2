package iad1tya.echo.music.reco

import java.text.Normalizer

/**
 * Owner 2026-12-18 (a user's complaint: he wanted studio songs, the queue mixed in only live ones, and asking «Pedir música» for
 * nothing live brought more live): which recordings are LIVE, and what a listening session is following. Pure, no network.
 *
 *  · [isLive] — «(En Vivo)», «[Live]», «- Live at Wembley», «Ao Vivo», «En Directo», «En Concierto», «Unplugged», or an album
 *    such as «Live at …» / «MTV Unplugged». An English «live» counts only in a bracket, after a dash or as an album's opening
 *    word, so «Live Your Life» or «Live and Let Die» are not live recordings.
 *  · [modeOf] — the session's style from the songs just played: [Mode.LIVE] when most of them were live, else [Mode.STUDIO].
 *  · [keep] — the infinite queue's candidates for that mode: in STUDIO no live recording ever; in LIVE only live recordings when
 *    there are at least [LIVE_MIN] of them (so the queue never dead-ends), else the batch as it came.
 */
object LiveVersion {

    enum class Mode { STUDIO, LIVE }

    /** Songs just played that decide the mode (the playing one included). Chosen, not measured. */
    const val RECENT = 3

    /** Live candidates a LIVE batch needs before it keeps only them. Chosen, not measured. */
    const val LIVE_MIN = 2

    private val combiningMarks = Regex("""\p{M}+""")
    private val anywhere = Regex("""(?<![\p{L}\p{N}])(en vivo|ao vivo|en directo|en concierto|unplugged|live session|live sessions)(?![\p{L}\p{N}])""")
    private val liveWord = Regex("""(?<![\p{L}\p{N}])live(?![\p{L}\p{N}])""")
    private val brackets = Regex("""[(\[]([^)\]]*)[)\]]""")
    private val dashTail = Regex("""\s[-–—|]\s(.*)$""")
    private val albumLive = Regex("""^live(?![\p{L}\p{N}])|(?<![\p{L}\p{N}])live (at|in|from|on|en|desde)(?![\p{L}\p{N}])""")

    private fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(combiningMarks, "")

    /** The parts of [folded] that name a version: what is in brackets and what follows a spaced dash. */
    private fun tails(folded: String): List<String> =
        brackets.findAll(folded).map { it.groupValues[1] }.toList() + listOfNotNull(dashTail.find(folded)?.groupValues?.get(1))

    fun isLiveText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val f = fold(text)
        return anywhere.containsMatchIn(f) || tails(f).any { liveWord.containsMatchIn(it) }
    }

    fun isLive(title: String?, album: String?): Boolean =
        isLiveText(title) || isLiveText(album) || (!album.isNullOrBlank() && albumLive.containsMatchIn(fold(album).trim()))

    /** [recentLive]: whether each of the last songs played was live, newest last. Null when nothing was played yet. */
    fun modeOf(recentLive: List<Boolean>): Mode? {
        val last = recentLive.takeLast(RECENT)
        if (last.isEmpty()) return null
        return if (last.count { it } * 2 > last.size) Mode.LIVE else Mode.STUDIO
    }

    /** [items] for [mode] ([isLiveOf] reads one item); null mode keeps them all. Order kept. */
    fun <T> keep(mode: Mode?, items: List<T>, isLiveOf: (T) -> Boolean): List<T> = when (mode) {
        null -> items
        Mode.STUDIO -> items.filterNot(isLiveOf)
        Mode.LIVE -> items.filter(isLiveOf).takeIf { it.size >= LIVE_MIN } ?: items
    }
}
