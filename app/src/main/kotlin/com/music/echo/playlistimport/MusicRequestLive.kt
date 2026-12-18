package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.reco.LiveVersion
import java.text.Normalizer

/**
 * Owner 2026-12-18 (a user asked «Pedir música» for nothing live and got more live): whether a request wants LIVE recordings
 * («salsa en vivo», «conciertos en directo») or refuses them («no quiero nada en vivo», «sin canciones en vivo», «que no sean en
 * vivo», «versiones de estudio»). The general negation reader ([MusicRequestIntent]) read «nada» as the thing refused and left
 * «en vivo» in what was searched. Here the refused live words leave the search ([searchPrompt]) and every live recording leaves the
 * list ([apply]); a request for live keeps its words and gets live recordings first, only them when there are enough. Pure.
 */
object MusicRequestLive {

    enum class Pref { LIVE, NO_LIVE }

    private val LIVE_PHRASES = listOf(
        "en vivo", "ao vivo", "en directo", "en concierto", "live", "unplugged", "conciertos", "concierto", "vivo",
    )
    private val STUDIO_PHRASES = listOf(
        // Never a bare «de estudio»: «música de estudio» is music to study with.
        "versiones de estudio", "version de estudio", "grabaciones de estudio", "grabacion de estudio", "studio versions",
        "studio version", "studio recordings",
    )
    private val NEGATIONS = setOf(
        "sin", "no", "nada", "ni", "excepto", "evita", "evitar", "quita", "quitando", "without", "except", "not", "menos", "salvo",
        "nunca", "cero", "never", "nothing",
    )
    /** Words that close the look-back: what comes before them is another part of the request. */
    private val BREAKS = setOf("pero", "but", "y", "and", "pon", "ponme", "dame", "solo", "only", "play")
    private const val LOOK_BACK = 4
    /** An English «live» is a wish only next to one of these or at the end («salsa live», «live versions»): «Live and Let Die» is a title. */
    private val LIVE_FRAMING = setOf(
        "music", "songs", "song", "version", "versions", "album", "albums", "concert", "concerts", "set", "session", "sessions",
    )
    /** Left dangling at the end of the search once the refused words are gone («salsa pero»). */
    private val DANGLING = setOf("pero", "but", "y", "and", "e")

    private val combiningMarks = Regex("""\p{M}+""")

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(combiningMarks, "").replace(Regex("""[^\p{L}\p{N}]+"""), "")

    /** Words [from] until [to] (a negation included); [refused]: the request does not want live recordings ([studio]: it said «de estudio»). */
    private class Hit(val from: Int, val to: Int, val refused: Boolean, val studio: Boolean)

    private fun hits(tokens: List<String>): List<Hit> {
        val f = tokens.map(::fold)
        fun phraseAt(i: Int, p: String): Int? {
            val w = p.split(' ')
            if (i + w.size > f.size) return null
            return if (w.indices.all { f[i + it] == w[it] }) w.size else null
        }
        val out = ArrayList<Hit>()
        var i = 0
        while (i < f.size) {
            val studio = STUDIO_PHRASES.firstNotNullOfOrNull { phraseAt(i, it) }
            // «vivo» alone is also a title («Vivo» by Luis Fonsi): it counts only when refused («nada de vivo»).
            val live = if (studio == null) LIVE_PHRASES.firstNotNullOfOrNull { p -> phraseAt(i, p)?.let { p to it } } else null
            if (studio == null && live == null) {
                i++
                continue
            }
            val len = studio ?: live!!.second
            var from = i
            var refused = false
            var k = i - 1
            while (k >= 0 && i - k <= LOOK_BACK) {
                if (f[k] in BREAKS || tokens[k].trimEnd().endsWith(",") || tokens[k].trimEnd().endsWith(".")) break
                if (f[k] in NEGATIONS) {
                    refused = true
                    from = k
                }
                k--
            }
            if (studio != null) {
                out += Hit(from, i + len, refused = !refused, studio = true)
            } else if (refused || when (live!!.first) {
                    "vivo" -> false
                    "live" -> i + 1 == f.size || f[i + 1] in LIVE_FRAMING || f.getOrNull(i - 1) in LIVE_FRAMING
                    else -> true
                }
            ) {
                out += Hit(from, i + len, refused, studio = false)
            }
            i += len
        }
        return out
    }

    /** What [prompt] says about live recordings: a refusal anywhere wins over a wish. Null when it says nothing. */
    fun preference(prompt: String): Pref? {
        val h = hits(prompt.trim().split(Regex("""\s+""")).filter { it.isNotBlank() })
        return when {
            h.any { it.refused } -> Pref.NO_LIVE
            h.isNotEmpty() -> Pref.LIVE
            else -> null
        }
    }

    /** [prompt] without the refused live words and their negation («pon salsa, nada en vivo» → «pon salsa»); else as given. */
    fun searchPrompt(prompt: String): String {
        val tokens = prompt.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }
        val drop = BooleanArray(tokens.size)
        for (h in hits(tokens)) if (h.refused || h.studio) for (k in h.from until h.to) drop[k] = true
        val words = tokens.filterIndexed { k, _ -> !drop[k] }.toMutableList()
        while (words.isNotEmpty() && fold(words.last()) in DANGLING) words.removeAt(words.lastIndex)
        val kept = words.joinToString(" ").trim().trim(',', '.').trim()
        return kept.ifBlank { if (drop.any { it }) "música" else prompt }
    }

    fun isLive(mm: MediaMetadata): Boolean = LiveVersion.isLive(mm.title, mm.album?.title)

    /** [songs] for [pref]: NO_LIVE drops every live recording; LIVE keeps only live ones when there are enough, else puts them first. */
    fun apply(pref: Pref?, songs: List<MediaMetadata>): List<MediaMetadata> = when (pref) {
        null -> songs
        Pref.NO_LIVE -> songs.filterNot(::isLive)
        Pref.LIVE -> {
            val live = songs.filter(::isLive)
            if (live.size >= LiveVersion.LIVE_MIN) live else live + songs.filterNot(::isLive)
        }
    }
}
