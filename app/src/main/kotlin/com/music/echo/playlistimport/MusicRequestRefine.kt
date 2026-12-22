package iad1tya.echo.music.playlistimport

/**
 * Owner 2026-12-22 («ajustar la lista sin empezar de cero», as Apple Music and Spotify do): a short follow-up typed or tapped under a
 * result — «más movida», «quita las lentas», «sin reggaetón», «más conocidas», «en español», «más de este artista», «otra tanda» —
 * is read together with the request on screen and becomes ONE request the readers already understand («salsa» + «más movida» =
 * «salsa movida»). Anything else is a new request (null). Pure.
 */
object MusicRequestRefine {

    /** A follow-up read with the request on screen: [prompt] is the request to send; it adjusts the list (the song playing goes on). */
    data class Refined(val prompt: String)

    // The moods the readers know (MusicRequestMoods): «movida» is the dance family, «tranquila» the calm one.
    private const val UP_WORD = "movida"
    private const val DOWN_WORD = "tranquila"
    private const val OLD_WORD = "viejitas"
    private const val NEW_WORD = "nuevas"
    private const val BEST_WORD = "mas conocidas"

    private val UP = setOf(
        "movida", "movidas", "movido", "movidos", "rapida", "rapidas", "rapido", "rapidos", "alegre", "alegres", "animada",
        "animadas", "animado", "animados", "bailable", "bailables", "energica", "energicas", "energetica", "energeticas",
        "prendida", "prendidas", "upbeat", "fiesta", "energetic", "faster", "lively",
    )
    private val DOWN = setOf(
        "tranquila", "tranquilas", "tranquilo", "tranquilos", "lenta", "lentas", "lento", "lentos", "suave", "suaves", "relajada",
        "relajadas", "relajado", "relajados", "relajante", "relajantes", "calmada", "calmadas", "chill", "calm", "mellow", "slower", "relaxed",
    )
    private val OLD = setOf("viejitas", "viejitos", "viejas", "viejos", "antiguas", "antiguos", "clasicas", "clasicos", "retro", "older", "classics", "oldies")
    private val NEW = setOf("nuevas", "nuevos", "recientes", "actuales", "modernas", "modernos", "recent", "newer")
    private val BEST = setOf("conocidas", "conocidos", "famosas", "famosos", "populares", "sonadas", "sonados", "escuchadas", "exitos", "popular", "hits", "famous")
    private val LANGUAGES = mapOf(
        "espanol" to "en español", "castellano" to "en español", "ingles" to "en inglés", "english" to "en inglés",
        "portugues" to "en portugués",
    )
    private val LEADS = setOf("pero", "ahora", "y", "mejor", "ok", "vale", "que", "sean", "sea", "algo", "un", "poco", "pon", "ponme", "ponla", "ponlas", "now", "but", "make", "it")
    // «no» alone is not one: «No te vayas» is a song. «nada» only as «nada de …».
    private val NEGATION = setOf("sin", "quita", "quitale", "quitales", "quitame", "saca", "sacale", "excepto", "without")
    private val AGAIN = setOf("otra tanda", "otras", "otra", "otra vez", "lo mismo", "mas de lo mismo", "mas", "more", "another")
    private val THIS_ARTIST = setOf(
        "este artista", "esta artista", "ese artista", "esa artista", "el", "ella", "ellos", "este", "esta", "este cantante",
        "esta cantante", "este grupo", "esta banda", "this artist",
    )
    private val LIKE_THIS = Regex("^(?:mas )?(?:parecidas?|parecidos?|similares|como) (?:a )?(?:esta|este|la que suena|lo que suena|esta cancion)$")
    private val YEARS = Regex("^(?:solo )?(?:de los|de la decada de|del|de los anos|anos) \\d")

    /**
     * [previous] the request on screen (as it was sent), [typed] the follow-up, [playingArtist] the artist of the song playing (for
     * «más de este artista»). Null: [typed] is not a follow-up, or it needs what is not known (no artist playing).
     */
    fun combine(previous: String?, typed: String, playingArtist: String?): Refined? {
        val base = previous?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val words = MusicRequestIntent.fold(typed).split(' ').filter { it.isNotEmpty() }.toMutableList()
        while (words.size > 1 && words.first() in LEADS) words.removeAt(0)
        val r = words.joinToString(" ")
        if (r.isEmpty() || MusicRequestIntent.fold(typed) == MusicRequestIntent.fold(base)) return null
        if (r in AGAIN) return Refined(base)
        val first = words.first()
        val rest = words.drop(1).dropWhile { it in setOf("las", "los", "la", "lo", "el", "de", "tan", "tanta", "tantas", "tanto", "tantos") }
        val more = first == "mas" || first == "more"
        val less = first == "menos" || first == "less"
        val negated = first in NEGATION || (first == "nada" && words.getOrNull(1) == "de")
        val one = rest.singleOrNull()
        when {
            (more && one in UP) || (less && one in DOWN) || (negated && one in DOWN) || r == "con mas energia" || r == "con mas ritmo" ->
                return Refined(with(without(base, UP + DOWN), UP_WORD))
            (more && one in DOWN) || (less && one in UP) || (negated && one in UP) ->
                return Refined(with(without(base, UP + DOWN), DOWN_WORD))
            more && one in OLD -> return Refined(with(without(base, OLD + NEW), OLD_WORD))
            more && one in NEW -> return Refined(with(without(base, OLD + NEW), NEW_WORD))
            more && one in BEST || r == "solo exitos" || r == "exitos" -> return Refined(with(base, BEST_WORD))
            LIKE_THIS.matches(r) -> return playingArtist?.takeIf { it.isNotBlank() }?.let { Refined("parecida a $it") }
            more && words.getOrNull(1) in setOf("de", "by") -> {
                val target = words.drop(2).joinToString(" ")
                // «más de los 80»: the years, on the request on screen.
                if (YEARS.containsMatchIn("de $target")) return Refined(with(base, "de $target"))
                if (target in THIS_ARTIST) return playingArtist?.takeIf { it.isNotBlank() }?.let { Refined(it) }
                // «más de Marc Anthony»: that artist (or style) instead, the song playing going on.
                val original = typed.trim().split(Regex("\\s+")).let { it.drop(it.size - target.split(' ').size) }.joinToString(" ")
                return original.takeIf { target.isNotEmpty() && target !in setOf("lo mismo") }?.let { Refined(it) }
            }
            YEARS.containsMatchIn(r) -> return Refined(with(base, r.removePrefix("solo ")))
        }
        // «solo en español», «en inglés», «que sean en portugués».
        val language = words.filter { it != "solo" && it != "en" && it != "in" && it != "only" }.singleOrNull()?.let { LANGUAGES[it] }
        if (language != null && words.size <= 3) return Refined(with(base, language))
        // «sin reggaetón», «quita a Bad Bunny», «nada de banda»: the readers' own exclusion, on the request on screen.
        if (negated && rest.isNotEmpty()) {
            val original = typed.trim().split(Regex("\\s+")).let { parts ->
                val skip = parts.indexOfFirst { MusicRequestIntent.fold(it) == first } + 1
                parts.drop(skip).dropWhile { MusicRequestIntent.fold(it) in setOf("de", "a", "las", "los", "la", "el") }
            }.joinToString(" ")
            if (original.isNotBlank()) return Refined("$base, sin $original")
        }
        return null
    }

    private fun with(base: String, addition: String): String =
        if (MusicRequestIntent.fold(" $base ").contains(" ${MusicRequestIntent.fold(addition)} ")) base else "$base $addition"

    /** [base] without the words of [drop] (and a dangling «más» / «menos» before them). */
    private fun without(base: String, drop: Set<String>): String {
        val parts = base.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val kept = ArrayList<String>()
        for ((i, p) in parts.withIndex()) {
            val f = MusicRequestIntent.fold(p)
            if (f in drop) {
                if (kept.isNotEmpty() && MusicRequestIntent.fold(kept.last()) in setOf("mas", "menos", "muy")) kept.removeAt(kept.size - 1)
                continue
            }
            if (f in setOf("mas", "menos") && parts.getOrNull(i + 1)?.let { MusicRequestIntent.fold(it) in drop } == true) continue
            kept += p
        }
        return kept.joinToString(" ").trim(' ', ',').ifEmpty { base }
    }
}
