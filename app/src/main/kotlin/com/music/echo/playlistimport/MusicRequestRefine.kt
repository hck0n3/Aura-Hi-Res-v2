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
    // «no» alone is not one: «No te vayas» is a song. «nada» only as «nada de …». «sin» / «without» open song and artist names
    // («Sin Bandera», «Un Verano Sin Ti», «Without Me»): with them only a style is taken out ([STYLE_ONLY_NEGATION]).
    private val NEGATION = setOf("sin", "quita", "quitale", "quitales", "quitame", "saca", "sacale", "excepto", "without")
    private val STYLE_ONLY_NEGATION = setOf("sin", "without")
    // Not «otra» / «otra vez»: «Otra Vez» is a song.
    private val AGAIN = setOf("otra tanda", "lo mismo", "mas de lo mismo", "mas", "more", "another batch", "more of the same")
    private val THIS_ARTIST = setOf(
        "este artista", "esta artista", "ese artista", "esa artista", "el", "ella", "ellos", "este", "esta", "este cantante",
        "esta cantante", "este grupo", "esta banda", "this artist",
    )
    private val LIKE_THIS = Regex("^(?:mas )?(?:parecidas?|parecidos?|similares|como) (?:a )?(?:esta|este|la que suena|lo que suena|esta cancion)$")
    private val YEARS = Regex("^(?:solo )?(?:de los|de la decada de|del|de los anos|anos) \\d")

    /**
     * [previous] the request on screen (as it was sent), [said] the follow-up, [playingArtist] the artist of the song playing (for
     * «más de este artista»). Null: [said] is not a follow-up, or it needs what is not known (no artist playing).
     */
    fun combine(previous: String?, said: String, playingArtist: String?, oneArtist: Boolean = false): Refined? {
        val base = previous?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        // «sin regeton», «más voleros»: read as the words they are meant to be (row 2141).
        val typed = MusicRequestSpelling.correct(said)
        val words = MusicRequestIntent.fold(typed).split(' ').filter { it.isNotEmpty() }.toMutableList()
        var led = false
        while (words.size > 1 && words.first() in LEADS) { words.removeAt(0); led = true }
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
                return mood(base, UP_WORD, oneArtist)
            (more && one in DOWN) || (less && one in UP) || (negated && one in UP) ->
                return mood(base, DOWN_WORD, oneArtist)
            more && one in OLD -> return Refined(with(without(base, OLD + NEW), OLD_WORD))
            more && one in NEW -> return Refined(with(without(base, OLD + NEW), NEW_WORD))
            more && one in BEST || r == "solo exitos" -> return Refined(with(base, BEST_WORD))
            LIKE_THIS.matches(r) -> return playingArtist?.takeIf { it.isNotBlank() }?.let { Refined("parecida a $it") }
            more && words.getOrNull(1) in setOf("de", "by") -> {
                val target = words.drop(2).joinToString(" ")
                // «más de los 80»: the years, on the request on screen.
                if (YEARS.containsMatchIn("de $target")) return Refined(with(base, "de $target"))
                if (target in THIS_ARTIST) return playingArtist?.takeIf { it.isNotBlank() }?.let { Refined(it) }
                // «más de Marc Anthony», «Más de Jesse & Joy»: that artist (or style) instead, the song playing going on. The name as
                // written, after the words that lead to it.
                val original = afterLead(typed, setOf("mas", "more"), setOf("de", "by"))
                return original.takeIf { target.isNotEmpty() && target !in setOf("lo mismo") && it.isNotBlank() }?.let { Refined(it) }
            }
            // «de los 80», «solo del 2000», «que sean de los 90»; bare «años 80» or «del 2000» is a request of its own.
            (led || r.startsWith("solo ") || r.startsWith("de los ") || r.startsWith("de la decada")) && YEARS.containsMatchIn(r) -> return Refined(with(base, r.removePrefix("solo ")))
        }
        // «solo en español», «en inglés», «que sean en portugués».
        val language = words.filter { it != "solo" && it != "en" && it != "in" && it != "only" }.singleOrNull()?.let { LANGUAGES[it] }
        if (language != null && words.size <= 3) return Refined(with(base, language))
        // «sin reggaetón», «quita a Bad Bunny», «nada de banda»: the readers' own exclusion, on the request on screen.
        if (negated && rest.isNotEmpty()) {
            val original = afterLead(typed, NEGATION + "nada", setOf("de", "a", "las", "los", "la", "el"))
            val styleOnly = first in STYLE_ONLY_NEGATION
            if (original.isNotBlank() && (!styleOnly || iad1tya.echo.music.reco.MusicStyle.stylesIn(MusicRequestIntent.fold(original)).isNotEmpty())) {
                return Refined("$base, sin $original")
            }
        }
        return null
    }

    /** Whether «Más movida» / «Más tranquila» would change the request [previous] (what [mood] needs), for the buttons under it. */
    fun offersMood(previous: String, oneArtist: Boolean): Boolean = mood(previous, UP_WORD, oneArtist) != null

    /**
     * [base] with the mood [word] instead of its own moments. Only where a mood really decides what is searched: with a style, nothing
     * else beside it that the lists must prove (a country, a sub-style: those lead instead) and not one artist (whose own catalogue
     * plays). Elsewhere null: the follow-up is a request of its own, never a word that changes nothing.
     */
    private fun mood(base: String, word: String, oneArtist: Boolean): Refined? {
        if (oneArtist) return null
        val prompt = with(withoutMoments(base), word)
        val intent = MusicRequestIntent.parse(prompt)
        if (intent.styles.isEmpty()) return null
        if (MusicRequestQuery.residualWords(MusicRequestQuery.residualBeyondCategory(intent.cleanPrompt)).isNotEmpty()) return null
        return Refined(prompt)
    }

    /** The words of [typed] as written after its lead words ([LEADS]), then one of [verbs] and the [joiners] after it. */
    private fun afterLead(typed: String, verbs: Set<String>, joiners: Set<String>): String {
        val parts = typed.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.toMutableList()
        while (parts.size > 1 && MusicRequestIntent.fold(parts.first()) in LEADS) parts.removeAt(0)
        if (parts.isNotEmpty() && MusicRequestIntent.fold(parts.first()) in verbs) parts.removeAt(0)
        // One joiner only: «Más de De La Ghetto», «nada de Los Bukis» keep their names.
        if (parts.size > 1 && MusicRequestIntent.fold(parts.first()) in joiners) parts.removeAt(0)
        return parts.joinToString(" ").trim(' ', ',', '.')
    }

    /** [base] without its moments («para bailar», «romántica», «tranquila»): the new mood replaces them, never sits beside them. */
    private fun withoutMoments(base: String): String {
        val parts = base.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val kept = ArrayList<String>()
        for (p in parts) {
            val f = MusicRequestIntent.fold(p)
            if (f.isNotEmpty() && (f in UP || f in DOWN || MusicRequestMoods.isMomentWord(f))) {
                while (kept.isNotEmpty() && MusicRequestIntent.fold(kept.last()) in setOf("mas", "menos", "muy", "para", "pa", "de", "algo")) {
                    kept.removeAt(kept.size - 1)
                }
                continue
            }
            kept += p
        }
        return kept.joinToString(" ").trim(' ', ',').ifEmpty { base }
    }

    /** [base] without the words of [drop] (and a «más» / «menos» before them): the years asked replace the years before. */
    private fun without(base: String, drop: Set<String>): String {
        val kept = ArrayList<String>()
        for (p in base.split(Regex("\\s+")).filter { it.isNotEmpty() }) {
            if (MusicRequestIntent.fold(p) in drop) {
                if (kept.isNotEmpty() && MusicRequestIntent.fold(kept.last()) in setOf("mas", "menos", "muy")) kept.removeAt(kept.size - 1)
                continue
            }
            kept += p
        }
        return kept.joinToString(" ").trim(' ', ',').ifEmpty { base }
    }

    /**
     * [base] with [addition]. After an exclusion the reader takes the next words as part of what is excluded («merengue, sin Juan
     * Luis Guerra nuevas» excludes «juan luis guerra nuevas» and loses the era), and a comma ends it: «…, sin Juan Luis Guerra, nuevas».
     */
    private fun with(base: String, addition: String): String {
        if (" ${MusicRequestIntent.fold(base)} ".contains(" ${MusicRequestIntent.fold(addition)} ")) return base
        val intent = MusicRequestIntent.parse(base)
        val excludes = intent.excludedStyles.isNotEmpty() || intent.excludedTerms.isNotEmpty()
        return if (excludes) "$base, $addition" else "$base $addition"
    }
}
