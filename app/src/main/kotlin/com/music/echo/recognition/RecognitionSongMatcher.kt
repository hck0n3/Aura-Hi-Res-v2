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
 * off: any ()/[] group, the part after « - », and trailing words such as live / en vivo / remastered / version / official
 * video / a year. «Renuévame (En Vivo)» meets «Renuevame», «Bohemian Rhapsody (Remastered 2011)» meets «Bohemian
 * Rhapsody - Remastered 2011».
 */
internal object RecognitionSongMatcher {

    enum class TitleMatch { NONE, LOOSE, EXACT }

    /** [EXACT][TitleMatch.EXACT] when the folded titles are equal decorations included; [LOOSE][TitleMatch.LOOSE] when equal without them. */
    fun titleMatch(candidate: String, recognized: String): TitleMatch {
        val c = fold(candidate)
        val r = fold(recognized)
        val cExact = words(c)
        val rExact = words(r)
        if (cExact.isEmpty() || rExact.isEmpty()) return TitleMatch.NONE
        if (cExact == rExact) return TitleMatch.EXACT
        val cCores = cores(c)
        return if (cores(r).any { it in cCores }) TitleMatch.LOOSE else TitleMatch.NONE
    }

    /**
     * True when the main artist of one side is among the artists of the other («Bad Bunny & J Balvin» vs «J Balvin»),
     * accents ignored. A name inside a longer credit counts on whole words («MTZ Manuel Turizo» vs «Manuel Turizo»), never
     * on a fragment of a word.
     */
    fun artistsAgree(candidateArtists: List<String>, recognizedArtist: String): Boolean {
        val candidate = candidateArtists.flatMap(::splitArtists).distinct()
        val recognized = splitArtists(recognizedArtist)
        if (candidate.isEmpty() || recognized.isEmpty()) return false
        return candidate.any { sameArtist(it, recognized.first()) } ||
            recognized.any { sameArtist(it, candidate.first()) }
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

    /** The title without decorations, in every reading: whole, and each side of « - » («Artist - Title» videos). */
    private fun cores(folded: String): Set<String> {
        val unbracketed = folded.replace(BRACKETED, " ").replace(OPEN_BRACKET_TAIL, " ")
        val parts = unbracketed.split(DASH_SEPARATOR)
        val readings = if (parts.size > 1) listOf(unbracketed) + parts else listOf(unbracketed)
        return readings.mapNotNull { reading ->
            trimTrailingDecorations(words(reading)).takeIf { it.isNotEmpty() }?.joinToString(" ")
        }.toSet()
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

    private fun splitArtists(s: String): List<String> =
        Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase()
            .replace(APOSTROPHES, "")
            .split(ARTIST_SEPARATOR)
            .map { words(it).joinToString(" ") }
            .filter { it.isNotEmpty() }

    private fun sameArtist(a: String, b: String): Boolean =
        a == b || " $a ".contains(" $b ") || " $b ".contains(" $a ")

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
        "visualiser", "hd", "hq", "mv", "remix", "edit", "single", "explicit",
    )

    /** A word that is a decoration only before the one already removed: «en vivo», «ao vivo», «music video». */
    private val DECORATION_LEADS = mapOf(
        "en" to setOf("vivo", "directo"),
        "ao" to setOf("vivo"),
        "music" to setOf("video"),
    )
}
