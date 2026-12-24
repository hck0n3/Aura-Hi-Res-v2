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

    /** Longest text read whole as a name («Los Tigres del Nor», «Rage Against the Mac»). */
    private const val MAX_WHOLE_WORDS = 5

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
            while (from < words.size && fold(words[from].value).let { it in REQUEST_WORDS || it in JOINS }) from++
            if (from >= words.size) return
            val named = words.subList(from, words.size).map { fold(it.value) }
            // «de los 90», «la»: nothing that names anything.
            if (named.none { w -> w !in ARTICLES && w !in REQUEST_WORDS && w !in JOINS && w.any(Char::isLetter) }) return
            val start = words[from].range.first
            val name = text.substring(start).trim()
            if (name.length >= MIN_CHARS && out.none { it.start == start }) out.add(Fragment(start, name))
        }
        // After a pick, only a word right after it adds a name («Marc Anthony y Romeo»); an «y» inside the context
        // («para bailar y cantar») does not.
        if (base > 0) {
            if (words.size > 1 && fold(words.first().value) in ADD_NAME) add(1)
            return out
        }
        val join = words.indexOfFirst { fold(it.value) in JOINS }
        if (words.count { fold(it.value) !in REQUEST_WORDS } <= MAX_WHOLE_WORDS) add(0)
        if (join >= 0) add(join + 1)
        return out
    }

    /**
     * Owner 2026-12-24 («si hago el espacio para escribir montes ya no sugiere»): while the text ends in a space or a lone letter
     * after a name being typed («Manny », «Manny m»), the names typed up to there, so the rows already shown stay until the next
     * letter is looked up. Empty when [candidates] has its own, or nothing was being typed.
     */
    fun held(text: String, pickedEnd: Int): List<Fragment> {
        if (candidates(text, pickedEnd).isNotEmpty()) return emptyList()
        val trimmed = text.trimEnd()
        val cut = if (trimmed.length < text.length) {
            trimmed
        } else {
            val lastWord = WORD.findAll(trimmed).lastOrNull() ?: return emptyList()
            if (lastWord.value.length != 1 || lastWord.range.first == 0) return emptyList()
            trimmed.substring(0, lastWord.range.first).trimEnd()
        }
        if (cut.isEmpty()) return emptyList()
        return candidates(cut, pickedEnd.coerceAtMost(cut.length))
    }

    /**
     * Owner 2026-12-24 (after an artist, «el nombre de la canción»): the words typed after the picked [artist], which may start
     * one of its songs. Null when no artist was the last pick, or nothing (or too much to be a title) follows it.
     */
    fun songTyped(text: String, pickedEnd: Int, artist: String?): String? {
        if (artist.isNullOrBlank() || pickedEnd <= 0 || pickedEnd > text.length) return null
        if (text.isEmpty() || text.last().isWhitespace() || text.last() in ",;.!?") return null
        // Only after a lone artist: after a second one («Manny Montes y Alex Zurdo») a song would replace half the names.
        val tail = artist.trim() + " "
        val picked = text.substring(0, pickedEnd)
        if (!picked.endsWith(tail)) return null
        val before = WORD.findAll(picked.dropLast(tail.length)).lastOrNull()?.value?.let(::fold)
        if (before != null && before in ADD_NAME) return null
        val typed = text.substring(pickedEnd).trim()
        if (fold(typed).length < MIN_CHARS || WORD.findAll(typed).count() > MAX_WHOLE_WORDS) return null
        return typed
    }

    /** A song is offered after [artist] only if it is that artist's and its title starts with what was typed. */
    fun songFits(title: String, artists: List<String>, artist: String, typed: String): Boolean {
        val words = fold(typed).split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val titleWords = fold(title).split(Regex("""[\s(),\-]+""")).filter { it.isNotEmpty() }
        return artists.any { fold(it).trim() == fold(artist).trim() } && words.isNotEmpty() && words.size <= titleWords.size &&
            words.indices.all { i -> if (i == words.lastIndex) titleWords[i].startsWith(words[i]) else titleWords[i] == words[i] }
    }

    /** [text] with the picked [artist] and what follows it replaced by its [song] («Título de Artista»), and a space after. */
    fun insertSong(text: String, pickedEnd: Int, artist: String, song: String): String {
        val picked = text.substring(0, pickedEnd.coerceIn(0, text.length))
        val tail = artist.trim() + " "
        val prefix = if (picked.endsWith(tail)) picked.dropLast(tail.length) else picked
        return prefix + song.trim() + " "
    }

    /**
     * Owner 2026-12-24 («para describir la canción o momento»): the end of [text] that starts one of [ideas] («para dor» →
     * «para dormir»), longest first, with up to [IDEA_ROWS] ideas it may become. Only whole words count, from three letters on.
     */
    fun ideaMatches(text: String, ideas: List<String>, pickedEnd: Int = 0): Pair<Fragment, List<String>>? {
        if (text.isEmpty() || text.last().isWhitespace() || text.last() in ",;.!?") return null
        val words = WORD.findAll(text).toList()
        if (words.isEmpty()) return null
        val folded = ideas.map { it to fold(it).trim() }
        for (k in maxOf(0, words.size - MAX_WHOLE_WORDS) until words.size) {
            val start = words[k].range.first
            // Never inside a picked name.
            if (start < pickedEnd) continue
            val typed = fold(text.substring(start)).split(Regex("""\s+""")).filter { it.isNotEmpty() }.joinToString(" ")
            if (typed.length < 3) continue
            val hits = folded.filter { (_, f) -> f.startsWith(typed) && f != typed }.map { it.first }.distinct().take(IDEA_ROWS)
            if (hits.isNotEmpty()) return Fragment(start, text.substring(start)) to hits
        }
        return null
    }

    /** [text] with the typed start of an idea replaced by [idea], and a space for what follows. */
    fun insertIdea(text: String, fragment: Fragment, idea: String): String {
        val start = fragment.start.coerceIn(0, text.length)
        // At the start of the text the idea keeps its capital, as on its card.
        val put = if (text.substring(0, start).isBlank()) idea.trim().replaceFirstChar { it.uppercase() } else idea.trim()
        return text.substring(0, start) + put + " "
    }

    const val IDEA_ROWS = 3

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
