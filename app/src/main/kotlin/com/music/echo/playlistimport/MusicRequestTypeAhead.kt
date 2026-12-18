package iad1tya.echo.music.playlistimport

import java.text.Normalizer

/**
 * Owner 2026-12-18 («cuando yo esté escribiendo los nombres de un artista me aparezca una lista predictiva … y luego que me permita
 * seguir escribiendo el contexto», and the same for songs): which words at the end of «Pedir música»'s text may be a name being
 * typed, and the text once a suggestion replaces them.
 *
 * [candidates], most specific first: the whole short text («la bam», «Wisin y Yan», «salsa de marc an»), then what follows the
 * FIRST joining word («música en vivo de Paco de Lu» → «Paco de Lu»: a name may hold «de» / «y» itself). YouTube decides which
 * one names something. Once a name was picked, only a word that adds another name («y», «ft», «feat», «vs») opens suggestions
 * again, so the context typed after it («en vivo», «para bailar con mi novia») is left alone.
 */
object MusicRequestTypeAhead {
    data class Fragment(val start: Int, val text: String)

    /** Shortest name worth a search. */
    const val MIN_CHARS = 2

    /** Longest text read whole as a name: short, or a bit longer when a joining word may be part of it («Los Tigres del Nor»). */
    private const val MAX_WHOLE_WORDS = 3
    private const val MAX_WHOLE_WORDS_WITH_JOIN = 5

    private val JOINS = setOf(
        "de", "del", "a", "al", "como", "tipo", "estilo", "parecido", "parecida", "parecidos", "parecidas", "con", "y", "e",
        "ft", "feat", "featuring", "vs", "by", "like", "from", "and", "with", "of", "&",
    )

    /** After a picked name, only these add another one. */
    private val ADD_NAME = setOf("y", "e", "and", "ft", "feat", "featuring", "vs", "&")

    /** Request words in front of a name; they are skipped, never part of it. */
    private val REQUEST_WORDS = setOf(
        "pon", "ponme", "pone", "quiero", "escuchar", "oir", "dame", "musica", "canciones", "cancion", "temas", "tema", "algo",
        "solo", "puro", "pura", "play", "songs", "song", "music", "only",
    )

    /** Articles: kept in the name («La Bamba», «Los Bukis»), but not a name on their own. */
    private val ARTICLES = setOf("la", "el", "los", "las", "lo", "the", "un", "una")

    private val WORD = Regex("""[^\s,;.!?]+""")

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")

    /** The names that may be typed at the end of [text], most specific first. [pickedEnd]: where the last picked name ended. */
    fun candidates(text: String, pickedEnd: Int): List<Fragment> {
        if (text.isEmpty() || text.last().isWhitespace() || text.last() in ",;.!?") return emptyList()
        val base = pickedEnd.coerceIn(0, text.length)
        val words = WORD.findAll(text, base).toList()
        if (words.isEmpty()) return emptyList()
        val last = fold(words.last().value)
        if (last.length < MIN_CHARS || last in JOINS) return emptyList()
        val out = ArrayList<Fragment>(2)
        fun add(fromWord: Int) {
            var from = fromWord
            while (from < words.size && fold(words[from].value) in REQUEST_WORDS) from++
            if (from >= words.size) return
            val named = words.subList(from, words.size).map { fold(it.value) }
            // «de los 90», «la»: nothing that names anything.
            if (named.none { w -> w !in ARTICLES && w !in REQUEST_WORDS && w !in JOINS && w.any(Char::isLetter) }) return
            val start = words[from].range.first
            val name = text.substring(start).trim()
            if (name.length >= MIN_CHARS && out.none { it.start == start }) out.add(Fragment(start, name))
        }
        if (base > 0) {
            val join = words.indexOfFirst { fold(it.value) in ADD_NAME }
            if (join >= 0) add(join + 1)
            return out
        }
        val join = words.indexOfFirst { fold(it.value) in JOINS }
        val named = words.count { fold(it.value) !in REQUEST_WORDS }
        if (named <= (if (join >= 0) MAX_WHOLE_WORDS_WITH_JOIN else MAX_WHOLE_WORDS)) add(0)
        if (join >= 0) add(join + 1)
        return out
    }

    /**
     * [text] with the typed start of [name] replaced by it, and a space for the context that follows. The replaced part begins at
     * the first word, from [fragment]'s start on, whose rest is how [name] begins («la bam» + «La Bamba» → «La Bamba», never
     * «la La Bamba»); else at [fragment]'s start.
     */
    fun insert(text: String, fragment: Fragment, name: String): String {
        val from = fragment.start.coerceIn(0, text.length)
        val wanted = fold(name).split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val start = WORD.findAll(text, from).map { it.range.first }.firstOrNull { k ->
            val typed = fold(text.substring(k)).split(Regex("""[\s,;.!?]+""")).filter { it.isNotEmpty() }
            typed.isNotEmpty() && typed.size <= wanted.size &&
                typed.indices.all { i -> if (i == typed.lastIndex) wanted[i].startsWith(typed[i]) else wanted[i] == typed[i] }
        } ?: from
        return text.substring(0, start) + name.trim() + " "
    }
}
