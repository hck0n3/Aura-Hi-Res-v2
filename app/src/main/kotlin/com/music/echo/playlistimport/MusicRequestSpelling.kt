package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.reco.MusicStyle
import java.text.Normalizer

/**
 * Owner 2026-12-23 («que pedir música reconozca los errores ortográficos, como por ejemplo voleros»): a word of the request
 * vocabulary written the way it sounds («voleros», «regeton», «vachata», «baladaz», «tranqilas», «biejitas») is read as that
 * word, so every reader after it (styles, moods, eras, exclusions) understands it. Pure.
 *
 * Only words of the vocabulary are corrected to, never a name: a word with a capital that does not start the request
 * («Juan Luis Guerra», «Los Bukis») is left as written, and so is any word the vocabulary already knows, a short word (a
 * typo of «pop» or «rock» is too close to other words) and a word near two vocabulary words at once.
 */
object MusicRequestSpelling {

    /** Words people type that sound like a vocabulary word but are a word of their own. */
    private val KEEP = setOf(
        "cancion", "canciones", "musica", "musicas", "artista", "artistas", "temas", "tema", "banda", "bandas",
        "cantante", "cantantes", "grupo", "grupos", "parecida", "parecidas", "parecido", "parecidos", "esta", "estas",
        "solo", "sola", "solos", "solas", "lenta", "lento", "bailando", "cantando", "llorando",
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

    /** Each vocabulary word with how it sounds ([key]), worked out once. */
    private val keyed: List<Pair<String, String>> by lazy { vocabulary.map { it to key(it) } }

    private val byKey: Map<String, Set<String>> by lazy { keyed.groupBy({ it.second }, { it.first }).mapValues { it.value.toSet() } }

    private const val MIN_TARGET = 5
    private const val MIN_TYPED = 5
    private const val MIN_FUZZY = 6

    private val WORD = Regex("""[\p{L}]+""")

    /** [prompt] with each misspelt vocabulary word replaced by the word (folded); everything else as written. */
    fun correct(prompt: String): String {
        if (prompt.isBlank()) return prompt
        val words = WORD.findAll(prompt).toList()
        val folded = words.map { fold(it.value) }
        return WORD.replace(prompt) { m ->
            val word = m.value
            val at = words.indexOfFirst { it.range == m.range }
            if (at > 0 && word.any(Char::isUpperCase)) return@replace word
            // «“Voleros”»: what is quoted is a title.
            if (prompt.getOrNull(m.range.first - 1) in QUOTES || prompt.getOrNull(m.range.last + 1) in QUOTES) return@replace word
            // A word one letter away from the vocabulary next to a word nobody knows is a name more often than a typo
            // («jesus adrian romero», «armando manzanero»); a word that sounds the same is read anyway («voleros de luis miguel»).
            val fuzzy = listOf(at - 1, at + 1).none { folded.getOrNull(it)?.let(::nameLike) == true }
            fix(folded[at], fuzzy) ?: word
        }
    }

    /** Words around a request that are not names. */
    private val COMMON = setOf(
        "de", "del", "la", "las", "el", "los", "lo", "y", "e", "o", "con", "sin", "para", "pa", "por", "pon", "ponme", "dame",
        "quiero", "busca", "algo", "mas", "menos", "muy", "en", "un", "una", "unos", "unas", "que", "me", "mi", "mis", "tu",
        "a", "al", "anos", "and", "the", "of", "some", "play", "only", "with", "without", "no", "ni", "pero", "tipo", "estilo",
        "puro", "puros", "pura", "puras", "puro", "otra", "otras", "otro", "otros",
    )

    private fun nameLike(folded: String): Boolean =
        folded.isNotEmpty() && folded !in COMMON && folded !in KEEP && folded !in vocabulary && folded.none(Char::isDigit) &&
            fix(folded, fuzzyAllowed = false) == null

    private val QUOTES = setOf('"', '\'', '«', '»', '“', '”', '‘', '’')

    /** The vocabulary word [folded] is a misspelling of, or null when it is not one (or could be two). */
    internal fun fix(folded: String, fuzzyAllowed: Boolean = true): String? {
        if (folded.length < MIN_TYPED || folded in vocabulary || folded in KEEP) return null
        val k = key(folded)
        byKey[k]?.let { same -> return one(same) }
        if (folded.length < MIN_FUZZY || !fuzzyAllowed) return null
        return one(
            keyed.filter { (word, wk) -> word.length >= MIN_FUZZY && wk.firstOrNull() == k.firstOrNull() && closeByOne(wk, k) }.map { it.first },
        )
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

    /** One letter added, taken out, changed, or two next to each other swapped. */
    private fun closeByOne(a: String, b: String): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > 1) return false
        var i = 0
        while (i < minOf(la, lb) && a[i] == b[i]) i++
        if (la == lb) {
            if (a.substring(i + 1) == b.substring(i + 1)) return true
            return i + 1 < la && a[i] == b[i + 1] && a[i + 1] == b[i] && a.substring(i + 2) == b.substring(i + 2)
        }
        return if (la > lb) a.substring(i + 1) == b.substring(i) else a.substring(i) == b.substring(i + 1)
    }

    private fun fold(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
}
