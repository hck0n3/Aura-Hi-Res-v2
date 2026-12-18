package iad1tya.echo.music.playlistimport

import java.text.Normalizer

/**
 * Owner 2026-12-18 («cuando yo esté escribiendo los nombres de un artista me aparezca una lista predictiva … y luego que me permita
 * seguir escribiendo el contexto», and the same for songs): which words at the end of «Pedir música»'s text are a name being
 * typed, and the text once a suggestion replaces them.
 *
 * The name is what follows the last joining word («salsa de marc an», «algo como rome», «Romeo y Prince Ro»), or the whole short
 * text when there is none («marc an»). Request words in front of it («pon», «canciones») are not part of it. Once a name was
 * picked, nothing is suggested until a new joining word is typed, so the context typed after it («en vivo», «para bailar»)
 * is left alone.
 */
object MusicRequestTypeAhead {
    data class Fragment(val start: Int, val text: String)

    /** Shortest name worth a search. */
    const val MIN_CHARS = 2

    /** Longest run of words read as a name when no joining word marks where it starts. */
    private const val MAX_WORDS_WITHOUT_JOIN = 3

    private val JOINS = setOf(
        "de", "del", "a", "al", "como", "tipo", "estilo", "parecido", "parecida", "parecidos", "parecidas", "con", "y", "e",
        "ft", "feat", "featuring", "vs", "by", "like", "from", "and", "with", "of",
    )

    private val LEAD_WORDS = setOf(
        "pon", "ponme", "pone", "quiero", "escuchar", "oir", "dame", "musica", "canciones", "cancion", "temas", "tema", "algo",
        "solo", "puro", "pura", "lo", "la", "el", "los", "las", "mejor", "play", "songs", "song", "music", "only",
    )

    private val WORD = Regex("""[^\s,;.!?]+""")

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(Regex("""\p{M}+"""), "")

    /** The name being typed at the end of [text], or null. [pickedEnd]: where the last picked name ended (0 = none). */
    fun fragment(text: String, pickedEnd: Int): Fragment? {
        if (text.isEmpty() || text.last().isWhitespace() || text.last() in ",;.!?") return null
        val base = pickedEnd.coerceIn(0, text.length)
        val words = WORD.findAll(text, base).toList()
        if (words.isEmpty()) return null
        val lastJoin = words.indexOfLast { fold(it.value) in JOINS }
        var from = when {
            lastJoin >= 0 -> lastJoin + 1
            base > 0 -> return null
            words.size > MAX_WORDS_WITHOUT_JOIN -> return null
            else -> 0
        }
        while (from < words.size && fold(words[from].value) in LEAD_WORDS) from++
        if (from >= words.size) return null
        val start = words[from].range.first
        val name = text.substring(start).trim()
        return if (name.length >= MIN_CHARS) Fragment(start, name) else null
    }

    /** [text] with [fragment] replaced by [name] and a space, ready for the context that follows. */
    fun insert(text: String, fragment: Fragment, name: String): String = text.substring(0, fragment.start) + name.trim() + " "
}
