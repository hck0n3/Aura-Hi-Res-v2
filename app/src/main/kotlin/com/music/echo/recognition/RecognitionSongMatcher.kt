package iad1tya.echo.music.recognition

import java.text.Normalizer

/**
 * Pure title/artist comparison used to turn a recognised song (Shazam's title + artist, as shown on screen) into the
 * YouTube Music result that is played (owner 2026-12-13: «sí reconoce el título pero cuando yo las busco manualmente sí
 * existen; que sí o sí la busque y la reproduzca»). Comparison only: the text shown to the user is never changed here.
 *
 * Both sides are folded the same way — accents removed (NFD + combining marks), lowercase, typographic quotes and dashes
 * unified, «feat.» credits dropped, punctuation such as ¿¡?!.,;:'" removed — so «Sumérgeme» meets «Sumergeme» and
 * «¿Qué Será?» meets «Que Sera».
 *
 * A wrong song is worse than none (rows 312/434), so the loose level is NOT «one title contains the other»: «Ella Baila
 * Sola» contains «Sola» and is another song. The loose level is word-for-word equality once the decorations are taken
 * off: any ()/[] group, a « - » tail that is itself a decoration, and trailing words such as live / en vivo / remastered /
 * version / official video / a year. «Renuévame (En Vivo)» meets «Renuevame», «Bohemian Rhapsody (Remastered 2011)»
 * meets «Bohemian Rhapsody».
 *
 * Review 2026-12-13: with « - » the LEFT side is the title («Killer Queen - Remastered 2011», «Shallow - From A Star Is
 * Born Soundtrack»), unless the left side is one of the artists («Queen - Bohemian Rhapsody (Official Video)»): then the
 * RIGHT side is. Never both, so «Killer Queen - Remastered 2011» does not meet «Bohemian Rhapsody - Remastered 2011» on
 * «remastered». The first word of a title is never stripped as a decoration: «1999», «Video» and «Live» are titles.
 */
internal object RecognitionSongMatcher {

    enum class TitleMatch { NONE, LOOSE, EXACT }

    /**
     * [EXACT][TitleMatch.EXACT] when the folded titles are equal decorations included; [LOOSE][TitleMatch.LOOSE] when equal
     * without them. [artists] (both sides' credits) is what lets «Queen - Bohemian Rhapsody (Official Video)» read as the
     * title «Bohemian Rhapsody».
     */
    fun titleMatch(candidate: String, recognized: String, artists: List<String> = emptyList()): TitleMatch {
        val c = fold(candidate)
        val r = fold(recognized)
        val cExact = words(c)
        val rExact = words(r)
        if (cExact.isEmpty() || rExact.isEmpty()) return TitleMatch.NONE
        if (cExact == rExact) return TitleMatch.EXACT
        val cCores = cores(c, artists)
        return if (cores(r, artists).any { it in cCores }) TitleMatch.LOOSE else TitleMatch.NONE
    }

    /**
     * True when the artists agree, accents ignored: the whole credits are equal, or the main artist of one side EQUALS
     * one of the other side's artists («Bad Bunny & J Balvin» vs «J Balvin»). A name inside a longer one counts only
     * between the two main artists and only for names of two words or more («Manuel Turizo» in «MTZ Manuel Turizo»):
     * a one-word piece of a group («Jesse» of «Jesse & Joy», «Simon» of «Simon & Garfunkel») never matches inside
     * another name, and neither does a non-main piece («The Machine» of «Florence + The Machine»).
     */
    fun artistsAgree(candidateArtists: List<String>, recognizedArtist: String): Boolean {
        val recognizedWhole = words(foldArtist(recognizedArtist)).joinToString(" ")
        if (recognizedWhole.isEmpty()) return false
        if (candidateArtists.any { words(foldArtist(it)).joinToString(" ") == recognizedWhole }) return true
        val candidate = candidateArtists.flatMap(::splitArtists).distinct()
        val recognized = splitArtists(recognizedArtist)
        if (candidate.isEmpty() || recognized.isEmpty()) return false
        if (candidate.any { it == recognized.first() } || recognized.any { it == candidate.first() }) return true
        return phraseInside(candidate.first(), recognized.first()) || phraseInside(recognized.first(), candidate.first())
    }

    /** The recognised title without ()/[] groups and «feat.» credits, accents and case kept: a second, plainer search query. */
    fun cleanTitleForSearch(title: String): String =
        title.replace(BRACKETED, " ")
            .replace(FEAT_TAIL, " ")
            .replace(SPACES, " ")
            .trim()
            .ifEmpty { title.trim() }

    private fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase()
            .replace('‘', '\'')
            .replace('’', '\'')
            .replace('“', '"')
            .replace('”', '"')
            .replace('–', '-')
            .replace('—', '-')
            .replace(FEAT_BRACKETED, " ")
            .replace(FEAT_TAIL, " ")
            .replace(APOSTROPHES, "")

    /** Letters and digits only, as a list of words. */
    private fun words(folded: String): List<String> =
        folded.replace(NOT_WORD, " ").trim().split(SPACES).filter { it.isNotEmpty() }

    /** The title without its ()/[] groups, its « - » tail (or its «Artist - » head) and its trailing decorations. */
    private fun cores(folded: String, artists: List<String>): Set<String> =
        titleCore(folded.replace(BRACKETED, " ").replace(OPEN_BRACKET_TAIL, " "), artists)?.let { setOf(it) }.orEmpty()

    private fun titleCore(text: String, artists: List<String>): String? {
        val dash = DASH_SEPARATOR.find(text)
        if (dash != null) {
            val left = text.substring(0, dash.range.first)
            // «Artist - Title (Official Video)»: the left side is one of the artists, the right side the title.
            return if (artists.any { artistsAgree(listOf(left), it) }) {
                titleCore(text.substring(dash.range.last + 1), artists)
            } else {
                titleCore(left, artists)
            }
        }
        val tokens = words(text)
        return if (tokens.isEmpty()) null else trimTrailingDecorations(tokens).joinToString(" ")
    }

    private fun trimTrailingDecorations(tokens: List<String>): List<String> {
        val out = tokens.toMutableList()
        var removed: String? = null
        while (out.size > 1) {
            val last = out.last()
            val strip = last in DECORATION_WORDS || YEAR.matches(last) ||
                (removed != null && DECORATION_LEADS[last]?.contains(removed) == true)
            if (!strip) break
            removed = out.removeAt(out.lastIndex)
        }
        return out
    }

    private fun foldArtist(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase()
            .replace(APOSTROPHES, "")

    private fun splitArtists(s: String): List<String> =
        foldArtist(s)
            .split(ARTIST_SEPARATOR)
            .map { words(it).joinToString(" ") }
            .filter { it.isNotEmpty() }

    /** [inner] of two words or more, on whole words, inside [outer]. */
    private fun phraseInside(inner: String, outer: String): Boolean =
        inner != outer && inner.contains(' ') && " $outer ".contains(" $inner ")

    private val MARKS = Regex("\\p{Mn}+")
    private val APOSTROPHES = Regex("['`´]")
    private val NOT_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val SPACES = Regex("\\s+")
    private val BRACKETED = Regex("""\([^)]*\)|\[[^\]]*]""")
    private val OPEN_BRACKET_TAIL = Regex("""[(\[][^)\]]*$""")
    private val DASH_SEPARATOR = Regex("""\s+-\s+""")
    private val FEAT_BRACKETED = Regex("""\s*[(\[](?:feat|ft|featuring)\.?\s[^)\]]*[)\]]""")
    private val FEAT_TAIL = Regex("""\s+(?:feat|ft|featuring)\.?\s.*$""", RegexOption.IGNORE_CASE)
    private val YEAR = Regex("(?:19|20)\\d{2}")
    private val ARTIST_SEPARATOR =
        Regex("""\s*[,&+/]\s*|\s+(?:x|y|and|con|with|feat\.?|ft\.?|featuring)\s+""")

    private val DECORATION_WORDS = setOf(
        "live", "vivo", "directo", "remastered", "remaster", "remasterizado", "remasterizada", "remasterizacion",
        "version", "official", "oficial", "video", "videoclip", "audio", "lyric", "lyrics", "letra", "visualizer",
        "visualiser", "hd", "hq", "mv", "remix", "edit", "single", "explicit", "acustico", "acoustic", "unplugged",
    )

    /** A word that is a decoration only before the one already removed: «en vivo», «ao vivo», «music video». */
    private val DECORATION_LEADS = mapOf(
        "en" to setOf("vivo", "directo"),
        "ao" to setOf("vivo"),
        "music" to setOf("video"),
        "radio" to setOf("edit", "version", "mix"),
    )
}
