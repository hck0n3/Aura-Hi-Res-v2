package iad1tya.echo.music.api

import iad1tya.echo.music.playlistimport.SongResolver
import java.text.Normalizer

/**
 * Lightweight intent helpers for Lista IA. Pure / Android-free so unit tests can lock
 * "solo este artista" without mocking network.
 */
object AiPlaylistConstraints {

    /**
     * When the user clearly asks for ONE artist, return that name; otherwise null (genre/mood mixes).
     * Patterns cover Spanish/English phrasing owners actually type into the dialog.
     * Extended 2026-09-04 (owner: "la IA no se basa en lo que pido"): "puro X", "únicamente X",
     * "solo de X" and friends previously MISSED the solo lock → neither the prompt's solo-artist
     * emphasis nor the hard post-filter applied → adjacent artists crept in. Every pattern here
     * feeds BOTH the prompt lock and [AiPlaylistGenerator.soloPrimaryMatch] (row 198).
     */
    fun extractSoloArtist(prompt: String): String? {
        val raw = prompt.trim()
        if (raw.isBlank()) return null
        val patterns = listOf(
            // Order matters: specific patterns MUST precede the generic ones they specialize. E.g.
            // "solo de Bad Bunny" against the generic `solo (.+?)` captures "de Bad Bunny" as the
            // artist name → the hard filter then matches nothing → empty playlist.
            Regex("""(?iu)^\s*solo\s+de\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*solo\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*only\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*puro\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*pura\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*[uú]nicamente\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*canciones\s+de\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*temas\s+de\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*m[uú]sica\s+de\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*playlist\s+de\s+(.+?)\s*$"""),
            Regex("""(?iu)^\s*(.+?)\s+solamente\s*$"""),
            Regex("""(?iu)^\s*(.+?)\s+nada\s+m[aá]s\s*$"""),
            Regex("""(?iu)^\s*(.+?)\s+[uú]nicamente\s*$"""),
            Regex("""(?iu)\bsolo\s+([^,.]+?)(?:\s+canciones|\s+temas)?\s*$"""),
            Regex("""(?iu)\bcanciones\s+(?:solo\s+)?de\s+([^,.]+?)\s*$"""),
        )
        for (p in patterns) {
            val m = p.find(raw) ?: continue
            // Auditoría del algoritmo (ronda 9, dueño: "vela que nada sea placebo"): los dos últimos
            // patrones de arriba NO están anclados al inicio de la frase (a propósito, para pescar el
            // disparador en cualquier posición), así que "rock pero no solo Bad Bunny" o "no quiero
            // canciones de Bad Bunny" también matcheaban — bloqueando al artista que el usuario
            // justamente pidió NO limitar o quería EXCLUIR. Una negación ("no", "sin", "excepto"…)
            // antes del disparador invierte el sentido de la frase; en ese caso no se bloquea nada
            // (mejor sin candado que uno al revés — el resto de la petición sigue su curso normal).
            if (hasNegationBefore(raw, m.range.first)) continue
            val name = cleanArtistCandidate(m.groupValues.getOrNull(1).orEmpty())
            if (name != null) return name
        }
        return null
    }

    private val NEGATION_TRIGGERS = listOf("no", "nunca", "sin", "excepto", "tampoco", "menos")

    /** True if a negation word appears anywhere before [matchStart] in [raw] (word-boundary match). */
    private fun hasNegationBefore(raw: String, matchStart: Int): Boolean {
        if (matchStart <= 0) return false
        val prefix = raw.substring(0, matchStart)
        return NEGATION_TRIGGERS.any { Regex("""(?iu)(?<![\p{L}\p{N}])${Regex.escape(it)}(?![\p{L}\p{N}])""").containsMatchIn(prefix) }
    }

    fun artistAllowed(trackArtist: String, soloArtist: String?): Boolean {
        if (soloArtist.isNullOrBlank()) return true
        return SongResolver.artistMatches(trackArtist, soloArtist)
    }

    private fun cleanArtistCandidate(value: String): String? {
        var s = value.trim()
            .trim('"', '\'', '«', '»')
            .replace(Regex("""(?iu)\s+(canciones|temas|m[uú]sica|playlist)\s*$"""), "")
            .trim()
        if (s.length < 2 || s.length > 80) return null
        // Reject candidates that are clearly genres/moods, not people. NOTE: compare FOLDED
        // (accent-less) forms only — the old list mixed accented entries ("electrónica",
        // "romántica") that could NEVER match the folded value, i.e. they were dead entries.
        // Extended 2026-09-04 with the Latin genres the owner actually types ("pura bachata",
        // "puro perreo", "puro corridos"…): without them the new solo patterns captured the GENRE
        // as a pseudo-artist and the hard filter emptied the playlist — a total dead-end where
        // a genre mix used to be generated (adversarial audit finding #2).
        val folded = fold(s)
        val genreLike = listOf(
            "rock", "pop", "salsa", "reggaeton", "cumbia", "jazz", "blues", "metal", "punk",
            "hip hop", "rap", "trap", "electronica", "lofi", "lo-fi", "clasica", "romantica",
            "triste", "fiesta", "gym", "correr", "dormir", "estudio", "workout",
            "bachata", "merengue", "vallenato", "corridos", "corrido", "banda", "mariachi",
            "tango", "flamenco", "ranchera", "bolero", "balada", "baladas", "disco", "funk",
            "soul", "reggae", "ska", "house", "techno", "indie", "perreo", "dembow",
            "urbana", "urbano", "cristiana", "cristiano", "worship", "alabanza",
        )
        // Phrasing prefixes mean the capture grabbed "de rock de los 80"-style junk, not an
        // artist. Only rejected when what follows the prefix is itself genre/mood-like, so
        // "De La Ghetto" (a real artist) survives while "de rock de los 80" and
        // "música de los 90" do not (adversarial audit finding #2, second half).
        val phrasing = listOf("de ", "musica ", "canciones ", "temas ")
        val isGenreLike = genreLike.any { g -> folded == g || folded.startsWith("$g ") } ||
            phrasing.any { p ->
                genreLike.any { g -> folded.startsWith("$p$g") } ||
                    folded.startsWith("${p}musica ") || folded.startsWith("${p}canciones ") ||
                    folded.startsWith("${p}temas ")
            } ||
            folded == "musica" || folded.startsWith("musica ")
        if (isGenreLike) return null
        // Dueño (2026-10-19): «música de bossa nova», «música de reguetón», «música de gospel», «canciones de k-pop»…
        // La lista de arriba es de ~40 palabras; cualquier género que no estuviera (bossa nova, la ortografía «reguetón»,
        // gospel, country, ópera, r&b, sertanejo, hyperpop, champeta…) se tomaba por el NOMBRE DE UN ARTISTA, el filtro
        // de «solo este artista» no dejaba pasar nada y la petición terminaba en «no encontré nada». Ahora una frase
        // hecha solo de géneros, ánimos, épocas o idiomas (el vocabulario completo de la app) nunca es un artista.
        if (iad1tya.echo.music.playlistimport.MusicRequestQuery.isThemeOnly(s)) return null
        // Owner 2026-12-21 («que entienda más contexto»): «canciones de cuna», «música de fondo», «música de piano», «canciones de fe»,
        // «música de adoración profunda» locked the request to an artist called «cuna», «fondo», «piano»… and the artist filter left
        // nothing. A name made only of these themes, instruments and occasions is a theme, never a person («Café Tacvba» keeps «tacvba»).
        val themeWords = iad1tya.echo.music.playlistimport.MusicRequestQuery.residualBeyondCategory(s)
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
        if (themeWords.isNotEmpty() && themeWords.all { it in THEME_NOUNS || iad1tya.echo.music.playlistimport.MusicRequestQuery.isThemeOnly(it) }) {
            return null
        }
        // 🔴 UNA DÉCADA NO ES UN ARTISTA (dueño, 2026-09-17: *"le pedí música de los 80s y nunca
        // funcionó, luego le pedí música de los 80s en inglés y no funcionó"*).
        //
        // ESTE era el fallo, y era total: el patrón `^música de (.+)$` capturaba **"los 80s"** como
        // nombre de artista, y a partir de ahí el filtro duro de artista único (`soloPrimaryMatch`)
        // descartaba TODOS los resultados de la búsqueda — cero canciones, estado "no encontré nada".
        // No es que buscara mal: es que se buscaba bien y luego se tiraba todo.
        //
        // El guardián de arriba decía tener cubierto este caso ("música de los 90 no sobrevive"), pero
        // solo miraba capturas que EMPIEZAN por "de "/"musica ", y aquí el patrón ya se había comido
        // ese trozo: lo que llegaba era "los 90" pelado, que no empieza por nada de eso.
        //
        // La regla: si al quitar palabras de época, idioma y relleno no queda NADA, no era un nombre.
        // "los 80s en inglés" → nada → no es artista. "50 Cent" → queda "cent" → sí lo es.
        // Límite asumido a conciencia: "The 1975" (grupo real) se queda sin la restricción de artista
        // único y pasa a ser una búsqueda normal — que sigue encontrándolos. Perder la restricción es
        // infinitamente más barato que vaciar el resultado, que es lo que pasaba hasta ahora.
        val eraOnly = folded
            .replace(Regex("""(?iu)\b(los|las|the|de|del|en|y|and|a[nñ]os?|anos?)\b"""), " ")
            .replace(
                Regex("""(?iu)\b(ingles|english|espanol|spanish|castellano|anglo|latino|latina)\b"""),
                " ",
            )
            .replace(Regex("""(?iu)\b(sesentas?|setentas?|ochentas?|noventas?|sixties|seventies|eighties|nineties)\b"""), " ")
            .replace(Regex("""\b\d{2,4}'?s?\b"""), " ")
            .trim()
        if (eraOnly.isBlank()) return null
        return s
    }

    /** Themes, instruments and occasions that follow «música de» / «canciones de» (folded): never an artist on their own. */
    private val THEME_NOUNS = setOf(
        "fondo", "cuna", "piano", "guitarra", "violin", "saxofon", "sax", "flauta", "arpa", "acordeon", "cello", "chelo", "orquesta",
        "trompeta", "marimba", "instrumental", "instrumentales", "relajacion", "reflexion", "reflexiones", "iglesia", "misa", "templo",
        "pelicula", "peliculas", "cine", "series", "videojuegos", "juegos", "anime", "disney", "cantina", "cafe", "spa", "boda",
        "bodas", "cumpleanos", "amistad", "esperanza", "fe", "victoria", "gratitud", "sanidad", "consuelo", "paz", "perdon",
        "superacion", "despedida", "nostalgia", "avivamiento", "jubilo", "adoracion", "alabanzas", "guerra", "espiritual",
        "profunda", "profundo", "intima", "intimo", "intimidad", "oracion", "himnos", "coros", "cuaresma", "pascua", "ninos",
        "dios", "cristo", "jesus", "jesucristo", "senor",
    )

    private fun fold(value: String): String =
        Normalizer.normalize(value.trim().lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
}
