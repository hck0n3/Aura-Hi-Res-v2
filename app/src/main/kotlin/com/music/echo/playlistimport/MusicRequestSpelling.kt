package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.reco.MusicStyle
import java.text.Normalizer

/**
 * Owner 2026-12-23 («que pedir música reconozca los errores ortográficos, como por ejemplo voleros»): a word of the request
 * vocabulary written the way it sounds («voleros», «regeton», «vachata», «baladaz», «tranqilas», «biejitas») is read as that
 * word, so every reader after it (styles, moods, eras, exclusions) understands it. Pure.
 *
 * Only a word that sounds like a vocabulary word is corrected, never a name: a word with a capital inside the request («Juan Luis
 * Guerra», «Los Bukis»), a quoted one, any word the vocabulary already knows, a short word and a word that sounds like two
 * vocabulary words at once are left as written.
 */
object MusicRequestSpelling {

    /** Words people type that sound like a vocabulary word but are a word of their own. */
    private val KEEP = setOf(
        "cancion", "canciones", "musica", "musicas", "artista", "artistas", "temas", "tema", "banda", "bandas",
        "cantante", "cantantes", "grupo", "grupos", "parecida", "parecidas", "parecido", "parecidos", "esta", "estas",
        "solo", "sola", "solos", "solas", "lenta", "lento", "bailando", "cantando", "llorando",
        // A spelling artists name themselves with («Kumbia Kings», «Kumbia All Starz»).
        "kumbia",
    )

    /** Request words the other readers know that are not styles nor moments: eras, hits, kinds of song. */
    private val REQUEST_WORDS = listOf(
        "viejitas", "viejitos", "viejita", "viejito", "antiguas", "antiguos", "clasicas", "clasicos", "clasica", "clasico",
        "nuevas", "nuevos", "recientes", "estrenos", "actuales", "novedades", "exitos", "conocidas", "conocidos", "famosas",
        "famosos", "populares", "romanticas", "romanticos", "romantica", "romantico", "alegres", "tristes", "movidas",
        "movidos", "tranquilas", "tranquilos", "relajantes", "cristiana", "cristianas", "cristiano", "cristianos",
        "alabanzas", "alabanza", "adoracion", "instrumental", "instrumentales", "acustico", "acustica", "acusticas",
        "acusticos", "karaoke", "enganchados", "mezcla", "remix", "remixes", "decada", "decadas",
    )

    private val vocabulary: Set<String> by lazy {
        (
            MusicStyle.ALL.flatMap { it.words + it.requestWords } +
                MusicRequestMoods.vocabularyWords + REQUEST_WORDS
            )
            .map { fold(it) }
            .filter { it.length >= MIN_TARGET && ' ' !in it && it.all(Char::isLetter) }
            .toSet()
    }

    private val byKey: Map<String, Set<String>> by lazy { vocabulary.groupBy { key(it) }.mapValues { it.value.toSet() } }

    private const val MIN_TARGET = 5
    private const val MIN_TYPED = 5

    private val WORD = Regex("""[\p{L}]+""")

    /** [prompt] with each misspelt vocabulary word replaced by the word (folded); everything else as written. */
    fun correct(prompt: String): String {
        if (prompt.isBlank()) return prompt
        val words = WORD.findAll(prompt).toList()
        return WORD.replace(prompt) { m ->
            val word = m.value
            val at = words.indexOfFirst { it.range == m.range }
            // A capital inside the request is a name; at its start too when the next word has one («Kumbia Kings»).
            if (word.any(Char::isUpperCase) && (at > 0 || words.getOrNull(1)?.value?.any(Char::isUpperCase) == true)) {
                return@replace word
            }
            // «“Voleros”»: what is quoted is a title.
            if (prompt.getOrNull(m.range.first - 1) in QUOTES || prompt.getOrNull(m.range.last + 1) in QUOTES) return@replace word
            fix(fold(word)) ?: word
        }
    }

    private val QUOTES = setOf('"', '\'', '«', '»', '“', '”', '‘', '’')

    /**
     * The vocabulary word [folded] is a misspelling of, or null. Only a word that SOUNDS the same ([key]): a word one letter
     * away is too often a word of its own («cambia» / cumbia, «concierto» / concerto, «sonando» / cenando, «Cristina»).
     */
    internal fun fix(folded: String): String? {
        if (folded.length < MIN_TYPED || folded in vocabulary || folded in KEEP) return null
        return byKey[key(folded)]?.let(::one)
    }

    /** The one word [words] mean, or null: «regueton» and «reguetton» are two spellings of one style, one answer. */
    private fun one(words: Collection<String>): String? =
        words.takeIf { w -> w.isNotEmpty() && w.distinctBy { MusicStyle.stylesIn(it).ifEmpty { setOf(it) } }.size == 1 }?.minOrNull()

    /**
     * How the word sounds in Spanish: b/v, ll/y, c/s/z before e and i, c/qu/k, silent h, gu/g before e and i, doubled
     * letters. «voleros» and «boleros», «regeton» and «regueton», «vachata» and «bachata» sound the same.
     */
    internal fun key(folded: String): String {
        var s = folded
        s = s.replace("ch", "\u0001")
        s = s.replace("ph", "f").replace("h", "")
        s = s.replace("ll", "y").replace("v", "b").replace("w", "b")
        s = s.replace(Regex("gu(?=[ei])"), "g")
        s = s.replace(Regex("qu(?=[ei])"), "k").replace(Regex("c(?=[ei])"), "s").replace("c", "k").replace("q", "k")
        s = s.replace("z", "s").replace("x", "ks")
        s = s.replace(Regex("y$"), "i")
        s = s.replace(Regex("(.)\\1+"), "$1")
        return s
    }

    private fun fold(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}
