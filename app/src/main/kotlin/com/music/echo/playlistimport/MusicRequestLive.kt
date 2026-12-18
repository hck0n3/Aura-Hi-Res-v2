package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.reco.LiveVersion
import java.text.Normalizer

/**
 * Owner 2026-12-18 (a user asked «Pedir música» for nothing live and got more live; then «que entienda de todas las maneras que uno
 * dice que no»): whether a request wants LIVE recordings («salsa en vivo», «rock live») or refuses them, however it is said —
 * «no quiero nada en vivo», «sin canciones en vivo», «ninguna en vivo», «que no haya nada en vivo», «evita las en vivo», «odio las
 * versiones en vivo», «en vivo no», «en vivo tampoco», «en vivo para nada», «versiones de estudio», «rock but no live songs», «don't
 * play live songs». A refusal is a negation word before the live words with only filler between them («canciones», «que», «me
 * gusta»…), or a «no» / «tampoco» / «para nada» right after them; another thing named between them («sin reggaeton salsa en vivo»)
 * ends the look-back. The refused words leave the search ([searchPrompt]) and every live recording leaves the list ([apply]); a
 * request for live keeps its words and gets only live recordings when they are at least half of the list, else them first. Pure.
 */
object MusicRequestLive {

    enum class Pref { LIVE, NO_LIVE }

    private val LIVE_PHRASES = listOf(
        "en vivo", "ao vivo", "en directo", "en concierto", "live", "unplugged", "vivo", "vivos",
    )
    private val STUDIO_PHRASES = listOf(
        // Never a bare «de estudio»: «música de estudio» is music to study with.
        "versiones de estudio", "version de estudio", "grabaciones de estudio", "grabacion de estudio", "studio versions",
        "studio version", "studio recordings",
    )
    /** Every way found to say no, in Spanish, English and Portuguese (folded: no accents, «don't» → «dont»). */
    private val NEGATIONS = setOf(
        "no", "sin", "nada", "ni", "ninguna", "ninguno", "ningun", "ningunas", "ningunos", "nunca", "jamas", "cero", "tampoco",
        "excepto", "menos", "salvo", "evita", "evitar", "evitando", "evites", "quita", "quitale", "quitales", "quitame", "quitando",
        "quitar", "saca", "sacale", "sacame", "sacar", "excluye", "excluyendo", "excluir", "excluyas", "omite", "omitiendo", "omitir",
        "descarta", "descartando", "elimina", "eliminando", "odio", "detesto", "aborrezco", "basta", "harto", "harta", "cansado",
        "cansada", "olvidate", "fuera", "prohibido", "without", "except", "not", "never", "nothing", "none", "avoid", "skip",
        "exclude", "excluding", "dont", "minus", "sem", "nao", "exceto", "nenhuma", "nenhum",
    )
    /** Words that may stand between a negation and the live words: «no quiero que me pongas canciones en vivo». */
    private val FILLER = setOf(
        "me", "te", "le", "les", "nos", "gusta", "gustan", "soporto", "quiero", "quieras", "pongas", "pongan", "pon", "metas", "incluyas",
        "haya", "hayan", "sea", "sean", "este", "esten", "suene", "suenen", "salga", "salgan", "tenga", "tengan", "lleve", "lleven",
        "aparezca", "aparezcan", "que", "de", "del", "la", "las", "el", "los", "una", "un", "unas", "unos", "canciones", "cancion",
        "musica", "temas", "tema", "versiones", "version", "grabaciones", "grabacion", "mas", "ya", "para", "por", "favor",
        "porfa", "porfavor", "tipo", "cosas", "play", "want", "songs", "song", "music",
        "tracks", "track", "any", "versions", "please", "the", "of", "to", "i", "do", "quero", "musicas",
    )
    /** A «no» right after the live words refuses them: «salsa en vivo no», «en vivo tampoco», «en vivo para nada». */
    private val AFTER_NO = setOf("no", "tampoco", "nunca", "jamas", "not", "never", "nope", "nel", "nao")
    /** What may follow such a closing «no» and still close the clause. */
    private val CLAUSE_OPENERS = setOf("pero", "but", "y", "and", "pon", "ponme")
    private const val LOOK_BACK = 7
    /** Also one-word titles («Jamás», «Fuera»): right after a request verb («pon Jamás en vivo») they are what is asked for. */
    private val TITLE_PRONE = setOf("jamas", "nunca", "tampoco", "fuera", "prohibido", "odio", "basta", "cero")
    private val REQUEST_VERBS = setOf("pon", "ponme", "ponle", "dame", "toca", "tocame", "busca", "buscame", "play", "put")

    private val LIVE_FRAMING = setOf(
        "music", "songs", "song", "version", "versions", "album", "albums", "concert", "concerts", "set", "session", "sessions",
    )
    /** Left dangling at the end of the search once the refused words are gone («salsa pero»). */
    private val DANGLING = setOf("pero", "but", "y", "and", "e", "que", "con", "with")

    private val combiningMarks = Regex("""\p{M}+""")

    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(combiningMarks, "").replace(Regex("""[^\p{L}\p{N}]+"""), "")

    /** Words [from] until [to] (the negation included); [refused]: the request does not want live recordings ([studio]: «de estudio»). */
    private class Hit(val from: Int, val to: Int, val refused: Boolean, val studio: Boolean)

    private fun endsClause(token: String): Boolean = token.trimEnd().let { it.endsWith(",") || it.endsWith(".") || it.endsWith(";") }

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
            val live = if (studio == null) LIVE_PHRASES.firstNotNullOfOrNull { p -> phraseAt(i, p)?.let { p to it } } else null
            if (studio == null && live == null) {
                i++
                continue
            }
            val len = studio ?: live!!.second
            // Look back: negations, with only filler between them and the live words.
            var from = i
            var refused = false
            var k = i - 1
            while (k >= 0 && i - k <= LOOK_BACK && !endsClause(tokens[k])) {
                val w = f[k]
                if (w in NEGATIONS && !(w in TITLE_PRONE && f.getOrNull(k - 1) in REQUEST_VERBS)) {
                    refused = true
                    from = k
                } else if (w !in FILLER) {
                    break
                }
                k--
            }
            // Look ahead: «en vivo no», «en vivo tampoco», «en vivo para nada» (closing the clause).
            var to = i + len
            if (!endsClause(tokens[to - 1])) {
                val next = f.getOrNull(to)
                val pairNada = next == "para" && f.getOrNull(to + 1) == "nada"
                val after = if (pairNada) to + 2 else to + 1
                if ((next in AFTER_NO || pairNada) &&
                    (after >= f.size || endsClause(tokens[after - 1]) || f[after] in CLAUSE_OPENERS)
                ) {
                    refused = true
                    to = after
                }
            }
            when {
                studio != null -> out += Hit(from, to, refused = !refused, studio = true)
                // «vivo» alone is also a title («Vivo», «Ya No Vivo Por Vivir»): only «nada de vivo», «sin lo de vivo».
                // «sin vivos», «nada de vivo», «ni vivos» count; a bare «vivo» is a title.
                live!!.first == "vivo" || live.first == "vivos" ->
                    if (refused && f.getOrNull(i - 1) in setOf("de", "sin", "ni", "cero")) out += Hit(from, to, true, studio = false)
                // An English «live» is a wish only next to «songs», «music», «version»… or at the end («salsa live»).
                live.first == "live" && !refused -> {
                    val framed = to == f.size || endsClause(tokens[to - 1]) || f[to] in LIVE_FRAMING || f.getOrNull(i - 1) in LIVE_FRAMING
                    if (framed) out += Hit(from, to, false, studio = false)
                }
                else -> out += Hit(from, to, refused, studio = false)
            }
            i = to
        }
        return out
    }

    private fun tokensOf(prompt: String): List<String> = prompt.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }

    /** What [prompt] says about live recordings: a refusal anywhere wins over a wish. Null when it says nothing. */
    fun preference(prompt: String): Pref? {
        val h = hits(tokensOf(prompt))
        return when {
            h.any { it.refused } -> Pref.NO_LIVE
            h.isNotEmpty() -> Pref.LIVE
            else -> null
        }
    }

    /** [prompt] without the refused live words and their negation («pon salsa, nada en vivo» → «pon salsa»); else as given. */
    fun searchPrompt(prompt: String): String = dropping(prompt) { it.refused || it.studio }

    /**
     * Owner 2026-12-18 («música en vivo de David Meece» must be David Meece, live): [prompt] without ANY live word, so the
     * artist the request names is read alone («vivo david meece» is no artist); else as given.
     */
    fun withoutLiveWords(prompt: String): String = dropping(prompt) { true }

    private fun dropping(prompt: String, which: (Hit) -> Boolean): String {
        val tokens = tokensOf(prompt)
        val drop = BooleanArray(tokens.size)
        for (h in hits(tokens)) if (which(h)) for (k in h.from until h.to) drop[k] = true
        if (drop.none { it }) return prompt
        val words = tokens.filterIndexed { k, _ -> !drop[k] }.toMutableList()
        while (words.isNotEmpty() && fold(words.last()) in DANGLING) words.removeAt(words.lastIndex)
        val kept = words.joinToString(" ").trim().trim(',', '.', ';').trim()
        return kept.ifBlank { "música" }
    }

    fun isLive(mm: MediaMetadata): Boolean = LiveVersion.isLive(mm.title, mm.album?.title)

    /** [songs] for [pref]: NO_LIVE drops every live recording; LIVE keeps only live ones (owner 2026-12-18: what was asked, no filler). */
    fun apply(pref: Pref?, songs: List<MediaMetadata>): List<MediaMetadata> = when (pref) {
        null -> songs
        Pref.NO_LIVE -> songs.filterNot(::isLive)
        Pref.LIVE -> songs.filter(::isLive)
    }
}
