package iad1tya.echo.music.playlistimport

import iad1tya.echo.music.reco.GenreLane
import iad1tya.echo.music.reco.MusicStyle
import iad1tya.echo.music.reco.TitleLanguage
import java.text.Normalizer

/**
 * Fila 361 — LO QUE SE PIDE, ENTENDIDO: el intérprete de lenguaje natural de "Pedir música".
 *
 * 🔴 Dueño (2026-10-09): *"pedir música no está entendiendo bien el lenguaje natural; aparte te pedí que la
 * mejoraras"* — con sus casos: *"le pedí reggaeton cristiano y puso reggaeton cristiano de artistas que no son
 * conocidos, generados por IA; luego le pedí lo mejor del merengue cristiano 2026 y me sale con canciones de
 * Jesús Adrián Romero"*.
 *
 * Antes, la búsqueda solo reconocía unas cuarenta palabras por SUBCADENA ("trap" activaba también "rap",
 * "popular" era pop, "pasado" era música triste), no sabía qué es "sin reggaeton", leía "las 20 mejores" como
 * los años 20 y no conocía cantidades, años concretos ni "parecido a X". Esto lee la petición entera con el
 * MISMO vocabulario que la cola inteligente ([MusicStyle], 56 estilos, palabra completa) y devuelve qué se
 * pidió de verdad:
 *
 *  · [Intent.styles] — los estilos concretos ("merengue", "reggaeton", "cumbia"…), varios si se nombran varios;
 *  · [Intent.christian] — temática cristiana (cristiano/a, alabanza, adoración, gospel, worship, iglesia…);
 *  · [Intent.secular] — lo contrario: «secular», «no cristiana», «sin música cristiana», «salsa celular» (dictado);
 *  · [Intent.language] — idioma pedido ("en inglés", "en español", "en portugués");
 *  · [Intent.year], [Intent.era] y [Intent.best] — "2026", "viejitas/clásicos", "nuevas/estrenos", "lo mejor";
 *  · [Intent.count] — "pon 50 canciones de salsa";
 *  · [Intent.excludedStyles] / [Intent.excludedTerms] — "sin reggaeton", "nada de trap", "excepto Bad Bunny";
 *  · [Intent.likeArtist] — "parecido a Redimi2", "al estilo de Juan Luis Guerra";
 *  · [Intent.cleanPrompt] — la petición SIN negaciones, cantidades, año ni "parecido a…", que es lo que se le
 *    da al buscador y al resto de la escalera (antes "rock sin reggaeton" se buscaba tal cual y sonaba reggaeton).
 *
 * Puro, sin red. Probado en `MusicRequestIntentTest`.
 */
object MusicRequestIntent {

    enum class Era { OLD, NEW }

    data class Intent(
        val styles: Set<String>,
        val excludedStyles: Set<String>,
        val excludedTerms: List<String>,
        val christian: Boolean,
        val language: String?,
        val year: Int?,
        val era: Era?,
        val best: Boolean,
        val count: Int?,
        val likeArtist: String?,
        val cleanPrompt: String,
        /** Row 435: the years asked for ("del 2004 a 2010", "años 70 y 80", "2026"), enforced on each song. */
        val eraRange: MusicRequestEra.Range? = null,
        /** Owner 2026-12-17: a secular request («salsa secular», «no cristiana»): provably Christian songs are left out. */
        val secular: Boolean = false,
        /** Owner 2026-12-21: the only faith word was «Jesús» in the name of the artist asked for («canciones de Jesús Navarro»). */
        val faithFromName: Boolean = false,
    ) {
        /** Something in the request can be CHECKED on each song (style, faith, language or an exclusion). */
        val checkable: Boolean
            get() = styles.isNotEmpty() || christian || secular || language != null ||
                excludedStyles.isNotEmpty() || excludedTerms.isNotEmpty() || eraRange != null
    }

    private val NEGATIONS = setOf("sin", "excepto", "menos", "without", "except", "salvo")
    private val FRAMING = setOf("musica", "canciones", "cancion", "temas", "tema", "songs", "music")
    private val NEGATIONS_EXTRA = setOf(
        "evita", "evitar", "quita", "quitando", "ignora",
        // Owner 2026-12-18: «que entienda de todas las maneras que uno dice que no».
        "quitale", "quitales", "quitame", "sacale", "sacame", "excluye", "excluyendo", "excluir", "omite", "omitiendo", "descarta",
        "descartando", "elimina", "eliminando", "exclude", "excluding", "avoid", "exceto",
    )
    private val NEGATION_PAIRS = setOf(
        "nada de", "no quiero", "que no sea", "que no sean", "no me pongas",
        // Dueño (2026-10-19): el lenguaje natural dice lo mismo de muchas maneras.
        "que no tenga", "que no tengan", "que no lleve", "que no lleven", "no incluyas", "no pongas", "no metas",
        "sin nada de", "no quiero nada de", "nada que sea",
        "no soporto", "ya no quiero", "no quiero mas", "basta de", "harto de", "harta de", "cansado de", "cansada de",
        "que no suene", "que no suenen", "que no salga", "que no salgan", "que no aparezca", "que no aparezcan", "sin ningun",
        "sin ninguna", "nao quero",
    )
    // These also open titles («Don't Stop Believin'», «No More Tears», «Olvídate de Mí», «Nunca Es Suficiente», «Skip to My Lou»):
    // they rule something out only right before a style («odio el reggaeton», «jamás trap», «no me gusta el dembow»).
    private val STYLE_ONLY_NEGATIONS = setOf("nunca", "jamas", "cero", "odio", "detesto", "never", "nao", "sem", "dont", "don t", "skip", "minus")
    private val STYLE_ONLY_NEGATION_PAIRS = setOf(
        "no me gusta", "no me gustan", "do not", "no more", "detesto el", "detesto la", "detesto los", "detesto las", "odio el",
        "odio la", "odio los", "odio las", "olvidate de", "olvidate del",
    )
    // Owner audit 2026-12-17: these also open names and titles («Sin Bandera», «Un Verano Sin Ti», «Menos Mal», «No Me Doy Por
    // Vencido»): they rule something out only before a style, or after something the request asks for ([negatesAt]).
    private val GUARDED_NEGATIONS = setOf("sin", "menos", "no", "not", "without")
    private val GUARDED_NEGATION_PAIRS = setOf("pero no", "but not", "but no", "no de")
    // «canciones de Sin Bandera», «la canción Sin Ti»: the word right before makes it a name.
    private val NAME_GLUE = setOf("de", "del", "el", "la", "los", "las", "un", "una", "cancion", "tema", "song")
    private val STOP = setOf(
        "y", "pero", "con", "para", "en", "o", "que", "porque", "mas", "solo", "and", "but", "with", "for",
    )
    private val LIKE_TRIGGERS = listOf(
        "que suene como", "que suenen como", "parecido a", "parecida a", "parecidos a", "parecidas a",
        "similar a", "similares a", "al estilo de", "estilo de", "como las de", "como los de", "tipo",
        "sounds like", "similar to", "like",
        // Dueño (2026-10-19): «en la onda de X», «para fans de X», «inspirado en X».
        "en la onda de", "de la onda de", "inspirado en", "inspirada en", "para fans de", "fans de", "algo como",
        "igual que", "como si fuera", "estilo",
        // Owner audit 2026-12-17: «play something like Coldplay» searched «something».
        "something like", "something similar to", "some songs like", "songs like",
    )
    // «parecido a Marc Anthony de los 90»: the name ends where the years, a purpose or a contrast begin («Los del Río» stays whole).
    private val LIKE_NAME_END = setOf("para", "pero", "anos", "ano", "from", "in")
    private val COUNT_NOUNS = setOf(
        "canciones", "cancion", "temas", "tema", "songs", "song", "tracks", "exitos", "rolas", "cantos",
        "alabanzas", "coros", "himnos", "videos",
    )
    private val MINUTE_NOUNS = setOf("minutos", "minuto", "min", "mins", "minutes", "minute")
    private val HOUR_NOUNS = setOf("hora", "horas", "hour", "hours")

    /** «30 minutos de salsa»: how many minutes of music one song stands for (rounded up, so the list never ends early). */
    private const val MINUTES_PER_SONG = 3
    private val CHRISTIAN_WORDS = setOf(
        "cristiano", "cristiana", "cristianos", "cristianas", "christian", "gospel", "alabanza", "alabanzas",
        "adoracion", "worship", "evangelico", "evangelica", "iglesia", "congregacional", "louvor", "adoracao",
        "catolico", "catolica", "coros", "coritos",
    )
    // Owner 2026-12-21 («que entienda más contexto»): what a REQUEST says when it asks for the faith with prayer, hymns or God («música
    // para orar», «himnos antiguos», «canciones para Dios»). Read only on the request, never on a list title (where «Himnos del Rock»
    // is secular), and only these phrases: «himnos» alone are anthems too, a title can say «La Oración» or «La Mano de Dios».
    // «jesus navarro»: «Jesús» opening a name, followed by its surname (group 1).
    private val JESUS_FIRST_NAME = Regex("^jesus\\s+(\\p{L}+)")
    // What follows «Jesús» when the faith is meant («Jesús es mi rey», «Jesús de Nazaret»), never a surname.
    private val JESUS_FAITH_NEXT = setOf(
        "es", "eres", "mi", "mis", "tu", "te", "me", "nos", "el", "la", "los", "las", "de", "del", "y", "e", "en", "rey", "senor",
        "salvador", "amigo", "nazareno", "nazaret", "vive", "viene", "esta", "is", "my", "christ", "cristo", "music", "musica",
        "canciones", "songs", "worship", "alabanza", "alabanzas", "adoracion", "amado", "misericordioso", "bendito", "nuestro",
        "mio", "resucitado", "sacramentado", "hijo", "santo", "divino", "bueno", "querido", "eucaristico", "sagrado", "glorioso",
        "lord", "savior", "saviour", "loves", "te", "tus", "su", "sus",
    )
    // «Jesús» as typed, with the word after it as typed (group 1).
    private val JESUS_TYPED = Regex("(?i)(?<![\\p{L}])jes[uú]s\\s+(\\p{L}+)")
    private val REQUEST_FAITH_PHRASES = setOf(
        "orar", "de oracion", "para la oracion", "devocional", "devocionales", "himnario", "himnos antiguos", "himnos de la iglesia",
        "alabar a dios", "adorar a dios", "guerra espiritual", "presencia de dios", "musica de dios", "canciones de dios",
        "musica para dios", "canciones para dios", "intimidad con dios", "musica de jubilo",
    )
    // Owner 2026-12-17 («que no mezcle lo cristiano con lo secular»): the words that ask for the opposite of «cristiana».
    private val SECULAR_WORDS = setOf("secular", "seculares")
    private val FAITH_ADJECTIVES = setOf("cristiano", "cristiana", "cristianos", "cristianas", "christian")
    // What speech-to-text writes for «secular» («salsa celular»); only right after a style, where a phone makes no sense.
    private val SECULAR_MISHEARD = setOf("celular", "celulares")
    private val LANGUAGE_WORDS = listOf(
        "en espanol" to TitleLanguage.ES, "en castellano" to TitleLanguage.ES, "in spanish" to TitleLanguage.ES,
        "en ingles" to TitleLanguage.EN, "in english" to TitleLanguage.EN, "anglo" to TitleLanguage.EN,
        "en portugues" to TitleLanguage.PT, "em portugues" to TitleLanguage.PT, "brasilena" to TitleLanguage.PT,
        "brasileno" to TitleLanguage.PT, "brasileira" to TitleLanguage.PT,
    )
    private val OLD_WORDS = listOf(
        "viejitas", "viejitos", "antiguas", "antiguos", "clasicas", "clasicos", "de antes", "old school",
        "retro", "vieja escuela", "de siempre", "del recuerdo", "oldies", "golden oldies", "de colecciones",
    )
    // Owner 2026-12-21: «merengue viejito», «rock clásico», «salsa clásica» are old too (alone, «Clásico» or «El Viejito» is a name).
    private val OLD_AFTER_STYLE = setOf(
        "viejo", "vieja", "viejos", "viejas", "old", "viejito", "viejita", "viejitos", "viejitas", "clasico", "clasica", "classic",
    )
    private val DANGLING = setOf("pero", "y", "e", "o", "ni", "de", "del", "con", "and", "but", "or", "with", "of")
    private val LEADING_DANGLING = setOf("pero", "y", "e", "o", "ni", "and", "but", "or")
    private val NEW_WORDS = listOf(
        "nuevas", "nuevos", "recientes", "estrenos", "lo ultimo", "lo mas nuevo", "actuales", "de ahora",
        "latest", "novedades", "nuevos lanzamientos", "new releases", "new music", "new songs", "new hits",
        "del momento", "lo recien salido", "lo nuevo", "lo mas reciente",
    )
    private val REQUEST_VERBS = setOf(
        "pon", "ponme", "dame", "quiero", "play", "genera", "generame", "crea", "creame", "hazme", "armame", "arma", "pasame",
        "necesito", "busca", "buscame", "give", "show",
    )
    private val NUMBER_WORDS = mapOf(
        "diez" to 10, "quince" to 15, "veinte" to 20, "veinticinco" to 25, "treinta" to 30, "cuarenta" to 40,
        "cincuenta" to 50, "cien" to 100, "ten" to 10, "twenty" to 20, "thirty" to 30, "fifty" to 50,
    )
    private val BEST_WORDS = listOf(
        "lo mejor", "las mejores", "los mejores", "mejores", "exitos", "top", "hits", "mas escuchadas",
        "mas populares", "populares", "best", "de todos los tiempos", "of all time", "de la historia",
        // Owner 2026-12-21: «lo más escuchado de Bad Bunny», «las más sonadas», «las más famosas de Romeo Santos».
        "mas escuchado", "mas escuchados", "mas escuchada", "mas sonado", "mas sonados", "mas sonada", "mas sonadas", "mas famosas",
        "mas famosos", "mas conocidas", "mas conocidos", "imprescindibles", "esenciales", "most popular", "greatest hits",
    )
    private val ALBUM_DETERMINERS = setOf("el", "un", "su", "ultimo", "nuevo", "mi", "este", "ese", "the", "new", "latest")
    private val DECADE_CUES = setOf("los", "las", "anos", "ano")
    private val YEAR = Regex("^(19[5-9]\\d|20[0-4]\\d)$")
    private val NUMBER = Regex("^\\d{1,3}$")

    /** true when the words at [from] (skipping an article) open a style: «el reguetón», «trap latino». */
    private fun startsStyleAt(folded: List<String>, from: Int): Boolean {
        var i = from
        if (folded.getOrNull(i) in setOf("el", "la", "los", "las", "un", "una")) i++
        val one = folded.getOrNull(i) ?: return false
        val two = folded.getOrNull(i + 1)?.let { "$one $it" }
        return MusicStyle.stylesIn(one).isNotEmpty() || (two != null && MusicStyle.stylesIn(two).isNotEmpty())
    }

    fun parse(prompt: String, currentYear: Int = java.time.Year.now().value): Intent {
        // "2004-2010" and "70's" would otherwise be swallowed whole by the whitespace split (row 435).
        val tokens = MusicRequestEra.normalize(prompt).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val folded = tokens.map { fold(it) }
        val drop = BooleanArray(tokens.size)
        val excludedStyles = LinkedHashSet<String>()
        val excludedTerms = ArrayList<String>()
        // Owner audit 2026-12-17: «el último disco de Bad Bunny» is an album, not disco music («disco de los 70» still is).
        val albumWord = BooleanArray(tokens.size) { k ->
            folded[k] == "disco" && (
                folded.getOrNull(k - 1) in ALBUM_DETERMINERS ||
                    (folded.getOrNull(k + 1) in setOf("de", "del") &&
                        folded.getOrNull(k + 2).let { it != null && it !in DECADE_CUES && !it.all { c -> c.isDigit() } })
                )
        }

        fun phraseAt(i: Int, phrase: String): Boolean {
            val words = phrase.split(' ')
            if (i + words.size > folded.size) return false
            return words.indices.all { folded[i + it] == words[it] }
        }

        // ── Secular: «salsa secular», «salsa no cristiana», «salsa celular» (dictated) — never read as «cristiana» ──
        var secular = false
        for (k in folded.indices) {
            val afterStyle = k > 0 && (MusicStyle.stylesIn(folded[k - 1]).isNotEmpty() ||
                (k > 1 && MusicStyle.stylesIn("${folded[k - 2]} ${folded[k - 1]}").isNotEmpty()))
            if (folded[k] in SECULAR_WORDS || (folded[k] in SECULAR_MISHEARD && afterStyle)) {
                secular = true
                drop[k] = true
            } else if ((folded[k] == "no" || folded[k] == "non") && folded.getOrNull(k + 1) in FAITH_ADJECTIVES) {
                secular = true
                drop[k] = true
                drop[k + 1] = true
            }
        }

        // The request asks for something before [at]: a style, its family, the faith or a framing word («música», «canciones»).
        fun requestableBefore(at: Int): Boolean = (0 until at).any { k ->
            !albumWord[k] && (
                folded[k] in FRAMING || folded[k] in CHRISTIAN_WORDS || MusicStyle.stylesIn(folded[k]).isNotEmpty() ||
                    (k + 1 < at && !albumWord[k + 1] && MusicStyle.stylesIn("${folded[k]} ${folded[k + 1]}").isNotEmpty()) ||
                    MusicStyle.umbrellaStylesIn(folded[k]).isNotEmpty()
                )
        }

        // A guarded negation at [at] whose object starts at [objectAt]: «rock sin reggaeton», «salsa pero no de Marc Anthony»,
        // «worship music not in spanish» rule out; «pon Sin Bandera», «Vivir Sin Aire», «algo menos movido» are left as said.
        fun negatesAt(at: Int, objectAt: Int): Boolean {
            val o = if (folded.getOrNull(objectAt) == "de") objectAt + 1 else objectAt
            if (o >= folded.size) return false
            if (startsStyleAt(folded, o)) return true
            if (folded.getOrNull(o) in FRAMING || folded.getOrNull(o) in CHRISTIAN_WORDS) return true
            if (folded.getOrNull(at - 1) in NAME_GLUE) return false
            return requestableBefore(at)
        }

        // ── Negations: "sin reggaeton", "nada de trap ni dembow", "excepto Bad Bunny" ──
        var i = 0
        while (i < folded.size) {
            var pairLen = NEGATION_PAIRS.filter { phraseAt(i, it) }.maxOfOrNull { it.split(' ').size }
            var isNeg = pairLen != null || folded[i] in NEGATIONS_EXTRA ||
                (folded[i] in NEGATIONS && folded[i] !in GUARDED_NEGATIONS)
            if (!isNeg && !drop[i]) {
                val strictLen = STYLE_ONLY_NEGATION_PAIRS.filter { phraseAt(i, it) }.maxOfOrNull { it.split(' ').size }
                    ?: if (folded[i] in STYLE_ONLY_NEGATIONS) 1 else null
                if (strictLen != null && startsStyleAt(folded, i + strictLen)) {
                    pairLen = strictLen
                    isNeg = true
                }
            }
            if (!isNeg && !drop[i]) {
                val guardedLen = GUARDED_NEGATION_PAIRS.firstOrNull { phraseAt(i, it) }?.split(' ')?.size
                    ?: if (folded[i] in GUARDED_NEGATIONS) 1 else null
                if (guardedLen != null && negatesAt(i, i + guardedLen)) {
                    pairLen = guardedLen
                    isNeg = true
                }
            }
            if (!isNeg) {
                i++
                continue
            }
            val start = i
            var j = i + (pairLen ?: 1)
            val item = ArrayList<String>()
            fun flush() {
                if (item.isEmpty()) return
                val text = item.joinToString(" ")
                val styles = MusicStyle.stylesIn(text)
                // «cumbia que no sea villera»: a sub-style rules out that sub-style, not the whole style it belongs to.
                val subStyleOnly = MusicStyle.withoutStyles(text) == text && text.split(' ').all { MusicStyle.isSubStyleWord(it) }
                if (styles.isNotEmpty() && !subStyleOnly) excludedStyles += styles else excludedTerms += text
                item.clear()
            }
            while (j < folded.size && item.size < 4) {
                val w = folded[j]
                if (w.isEmpty()) break
                if (w == "ni" || w == "nor" || w == "or") {
                    flush()
                    j++
                    continue
                }
                // «evita el trap y el reguetón»: una «y» entre dos estilos sigue la lista de lo que NO se quiere.
                if ((w == "y" || w == "e" || w == "and") && item.isNotEmpty() && folded.getOrNull(j + 1) !in REQUEST_VERBS && // «y pon salsa»
                    startsStyleAt(folded, j + 1)
                ) {
                    flush()
                    j++
                    continue
                }
                // Another negation starts its own item ("sin reggaeton excepto Bad Bunny").
                if (w in NEGATIONS || w in NEGATIONS_EXTRA || NEGATION_PAIRS.any { phraseAt(j, it) } ||
                    ((w in STYLE_ONLY_NEGATIONS || STYLE_ONLY_NEGATION_PAIRS.any { phraseAt(j, it) }) && startsStyleAt(folded, j + 1)) ||
                    (w in GUARDED_NEGATIONS && negatesAt(j, j + 1))
                ) {
                    break
                }
                if (w in STOP && item.isNotEmpty()) break
                // «evita el trap música urbana»: la palabra que enmarca la petición cierra lo que NO se quiere.
                if (w in FRAMING && item.isNotEmpty()) break
                if (w == "de" || w == "el" || w == "la" || w == "los" || w == "las" || w == "nada" || w == "del" || w == "a") {
                    if (item.isEmpty()) {
                        j++
                        continue
                    }
                }
                item += w
                j++
                // «salsa sin reggaetón, trap», «sin reggaetón, trap», «sin reggaetón, trap ni dembow»: after a comma, another style
                // is still in the list of what is not wanted when a style was asked before it, or when only styles (and «ni») end
                // the request. Otherwise («para bailar sin reggaetón, salsa y merengue», «sin reggaetón, cumbias viejitas») it is
                // what is asked.
                if (tokens[j - 1].endsWith(",") && MusicStyle.stylesIn(item.joinToString(" ")).isNotEmpty() &&
                    folded.getOrNull(j) !in REQUEST_VERBS && startsStyleAt(folded, j) &&
                    (
                        MusicStyle.stylesIn(folded.subList(0, start).joinToString(" ")).isNotEmpty() ||
                            MusicStyle.withoutStyles(folded.subList(j, folded.size).joinToString(" "))
                                // «y» stays a request («…, salsa y merengue»); a «por favor» at the end changes nothing.
                                .split(' ').all { it.isEmpty() || it in setOf("ni", "nor", "por", "favor", "please", "gracias", "porfa") }
                        )
                ) {
                    flush()
                    continue
                }
                if (tokens[j - 1].endsWith(",") || tokens[j - 1].endsWith(".")) break
            }
            flush()
            for (k in start until j) drop[k] = true
            i = j
        }

        // «sin música cristiana», «que no sea cristiano»: ruling the faith out asks for a secular list too.
        if (excludedTerms.any { term ->
                val words = term.split(' ')
                words.any { it in FAITH_ADJECTIVES } && words.all { it in FAITH_ADJECTIVES || it in FRAMING }
            }
        ) {
            secular = true
        }

        // ── "parecido a X", "al estilo de X" ──
        var likeArtist: String? = null
        i = 0
        while (i < folded.size && likeArtist == null) {
            val trigger = LIKE_TRIGGERS.firstOrNull { !drop[i] && phraseAt(i, it) }
            if (trigger == null) {
                i++
                continue
            }
            val tLen = trigger.split(' ').size
            var j = i + tLen
            val words = ArrayList<String>()
            while (j < tokens.size && words.size < 4 && !drop[j]) {
                if (folded[j] in STOP && words.isNotEmpty()) break
                val yearsStart = (folded[j] == "de" || folded[j] == "del") && folded.subList(j, minOf(j + 3, folded.size)).let { w ->
                    MusicRequestEra.find(w, BooleanArray(w.size), currentYear) != null
                }
                if (words.isNotEmpty() && (folded[j] in LIKE_NAME_END || yearsStart)) {
                    break
                }
                words += tokens[j].trim(',', '.', ';', '!', '?')
                j++
                if (tokens[j - 1].endsWith(",")) break
            }
            // "tipo"/"like" before a style word is not an artist ("tipo cumbia" = cumbia).
            if (words.isNotEmpty() && MusicStyle.stylesIn(words.joinToString(" ")).isEmpty()) {
                likeArtist = words.joinToString(" ")
                for (k in i until j) drop[k] = true
            }
            i = j
        }

        // ── Count and year ──
        var count: Int? = null
        var year: Int? = null
        // Row 435: the years asked for, as a RANGE (the loop below only ever understood one year).
        val eraHit = MusicRequestEra.find(folded, drop, currentYear)
        if (eraHit != null) {
            for (k in eraHit.dropIndexes) drop[k] = true
            if (eraHit.range.singleYear) year = eraHit.range.from
        }
        for (k in folded.indices) {
            if (drop[k]) continue
            val w = folded[k]
            if (YEAR.matches(w)) {
                // "los 2000" / "2000s" stay decades (MusicRequestQuery); any other 4-digit year is a year.
                val prev = folded.getOrNull(k - 1)
                val decadeLike = w.endsWith("0") && (prev in setOf("los", "las", "the", "anos", "ano") ||
                    tokens[k].lowercase().endsWith("s"))
                if (!decadeLike) {
                    year = w.toInt()
                    drop[k] = true
                }
                continue
            }
            val number = if (NUMBER.matches(w)) w.toInt() else NUMBER_WORDS[w]
            if (number != null && count == null) {
                val n = number
                val next = folded.getOrNull(k + 1)
                val next2 = folded.getOrNull(k + 2)
                val prev = folded.getOrNull(k - 1)
                // «pon 30», «dame 20 de salsa», «30 de cumbia»: un número tras un verbo de petición, o seguido de «de»
                // (salvo «los 80 de…», que es una década), también es una cantidad. Dueño (2026-10-19): «rock en español
                // 2000-2010 pon 30» dejaba «pon 30» pegado a la búsqueda.
                val afterVerb = prev in REQUEST_VERBS
                // Owner audit 2026-12-17: «canciones para el 24 de diciembre» is a date, not 24 songs.
                if (prev == "el" || next in MusicRequestEra.MONTHS || (next == "de" && next2 in MusicRequestEra.MONTHS)) continue
                // «pon 30 minutos de salsa», «2 horas de rock»: a length of time is a number of songs, not «30 canciones» plus
                // the word «minutos» left in the search. Under ten minutes it stays as written («5 Minutos» is a song), and so
                // it does beside a name («20 Min» of Lil Uzi Vert): a length only after a request verb, when «de» / «of»
                // follows it, or when the request names nothing else but styles, moments and places («rock argentino 1 hora»).
                val minutes = if (next in MINUTE_NOUNS) n else if (next in HOUR_NOUNS) n * 60 else null
                // «pon 31 minutos» names nothing but the length: it is the name of a band («31 Minutos»), not a list.
                val namesMore = folded.filterIndexed { j, _ -> !drop[j] && j != k && j != k + 1 && !(afterVerb && j == k - 1) }
                    .isNotEmpty()
                if (minutes != null && minutes in 10..600 && (
                        next2 == "de" || next2 == "of" || (namesMore && (afterVerb ||
                            folded.filterIndexed { j, _ -> !drop[j] && j != k && j != k + 1 }.joinToString(" ").let { rest ->
                                MusicRequestQuery.isThemeOnly(rest) ||
                                    !MusicRequestQuery.hasSubstance(MusicRequestQuery.residualBeyondCategory(rest))
                            }))
                    )
                ) {
                    count = (minutes + MINUTES_PER_SONG - 1) / MINUTES_PER_SONG
                    drop[k] = true
                    drop[k + 1] = true
                    if (afterVerb) drop[k - 1] = true
                    continue
                }
                val beforeDe = next == "de" && prev !in setOf("los", "las", "anos", "ano", "the", "de") && n >= 5
                val countLike = n in 1..200 && next !in MINUTE_NOUNS && next !in HOUR_NOUNS && (
                    next in COUNT_NOUNS || next2 in COUNT_NOUNS || prev == "top" ||
                        (next == "mejores" || next == "mejor") || afterVerb || beforeDe
                    )
                if (countLike) {
                    count = n
                    drop[k] = true
                    if (afterVerb) drop[k - 1] = true
                }
            }
        }

        // Owner 2026-12-18: what is left once the refused part is out never starts or ends on a loose «pero», «y», «que», «de».
        // Only a joining word right next to what was taken out («quítale el reggaeton y pon salsa», «corridos pero nada de X»):
        // «Con Calma», «With or Without You», «De Música Ligera» are titles and nothing was taken out of them.
        val keptIdx = tokens.indices.filter { !drop[it] }.toMutableList().apply {
            while (isNotEmpty() && first() > 0 && drop[first() - 1] && fold(tokens[first()]) in LEADING_DANGLING) removeAt(0)
            while (isNotEmpty() && last() < tokens.lastIndex && drop[last() + 1] && fold(tokens[last()]) in DANGLING) removeAt(lastIndex)
        }
        val keptTokens = keptIdx.map { tokens[it] }
        val clean = keptTokens.joinToString(" ").trim().trimEnd(',', ';', ':').trim()
        val cleanFolded = " ${fold(clean)} "
        val fullFolded = " ${fold(prompt)} "

        val concrete = MusicStyle.stylesIn(tokens.filterIndexed { k, _ -> !drop[k] && !albumWord[k] }.joinToString(" "))
        // «música urbana sin reguetón ni trap» pide la familia entera menos lo excluido; «salsa tropical» sigue siendo salsa.
        val styles = (concrete.ifEmpty { MusicStyle.umbrellaStylesIn(clean) }) - excludedStyles
        // «rancheras de Christian Nodal», «Cristian Castro»: a first name is not the faith.
        val namedFolded = " ${MusicRequestMoods.withoutFaithNames(fold(clean))} "
        // Owner 2026-12-21: «canciones de Jesús Navarro», «lo mejor de Jesús Navarro» name the ARTIST the request is for, not the faith.
        // The name is the one the request names (an artist, else what is left beyond the style), «Jesús» must open it before a surname
        // TYPED with a capital letter, and only «Jesús <surname>» is left out: «canciones de Jesús», «Jesús es mi rey», «Jesús amado»,
        // «canciones de Jesús Adrián Romero cristianas» stay as they were.
        val nameText = iad1tya.echo.music.api.AiPlaylistConstraints.extractSoloArtist(clean)?.let { fold(it) }
            ?: MusicRequestQuery.residualBeyondCategory(clean)
        val surname = JESUS_FIRST_NAME.find(nameText)?.groupValues?.get(1)?.takeIf { it !in JESUS_FAITH_NEXT }
        val jesusName = surname != null &&
            JESUS_TYPED.findAll(clean).any { m -> fold(m.groupValues[1]) == surname && m.groupValues[1].first().isUpperCase() }
        val faithFolded = if (jesusName) namedFolded.replace(" jesus $surname ", " ") else namedFolded
        fun faithIn(text: String): Boolean = CHRISTIAN_WORDS.any { text.contains(" $it ") } ||
            REQUEST_FAITH_PHRASES.any { text.contains(" $it ") } ||
            GenreLane.laneOf(text) == GenreLane.CHRISTIAN
        val christian = !secular && faithIn(faithFolded)
        val faithFromName = !secular && !christian && jesusName && faithIn(namedFolded)
        val language = LANGUAGE_WORDS.firstOrNull { (w, _) -> cleanFolded.contains(" $w ") }?.second
            ?: when {
                cleanFolded.contains(" ingles ") || cleanFolded.contains(" english ") -> TitleLanguage.EN
                cleanFolded.contains(" espanol ") || cleanFolded.contains(" spanish ") -> TitleLanguage.ES
                cleanFolded.contains(" portugues ") -> TitleLanguage.PT
                else -> null
            }
        // The era words are read AFTER the style names are taken out: «new jack swing» and «new wave» are styles, not «new».
        val eraFolded = " ${MusicStyle.withoutStyles(clean)} "
        val era = when {
            OLD_WORDS.any { eraFolded.contains(" $it ") } -> Era.OLD
            // «bachata vieja», «reggaeton viejo»: right after a style (alone, «El Viejo» is a name).
            folded.indices.any { k ->
                // «merengue cristiano viejito»: the faith word between the style and the age still counts.
                val styleAt = if (folded.getOrNull(k - 1) in FAITH_ADJECTIVES) k - 2 else k - 1
                styleAt >= 0 && !drop[k] && !drop[styleAt] && folded[k] in OLD_AFTER_STYLE && MusicStyle.stylesIn(folded[styleAt]).isNotEmpty()
            } -> Era.OLD
            NEW_WORDS.any { eraFolded.contains(" $it ") } -> Era.NEW
            else -> null
        }
        val best = BEST_WORDS.any { fullFolded.contains(" $it ") }

        return Intent(
            styles = styles,
            excludedStyles = excludedStyles,
            excludedTerms = excludedTerms,
            christian = christian,
            language = language,
            year = year,
            era = era,
            best = best,
            count = count,
            likeArtist = likeArtist,
            // «algo como X» alone: nothing else to search, X's radio answers it (never X's own songs, row 509).
            cleanPrompt = if (clean.isBlank() && likeArtist != null) "" else clean.ifBlank { prompt.trim() },
            eraRange = eraHit?.range,
            secular = secular,
            faithFromName = faithFromName,
        )
    }

    /**
     * The words to search for one requested [style] in this intent: the style as the queue searches it
     * ([iad1tya.echo.music.reco.StyleContinuity.searchQuery] — "merengue cristiano", "rock en español") plus the
     * year, or "éxitos"/"clásicos"/"nuevo" when that is what was asked.
     */
    fun styleQuery(intent: Intent, style: String, qualifiers: List<String> = emptyList()): String? {
        // Row 493: «cumbia villera cristiana argentina» used to ask for plain «cumbia cristiana», the same as «cumbia
        // colombiana cristiana» — the sub-style and the country go into the query too (one search word per country).
        val words = qualifiers.map { MusicRequestRegion.searchWord(it) }.distinct()
        val base = iad1tya.echo.music.reco.StyleContinuity.searchQuery(style, intent.language, intent.christian, words)
            ?: return null
        val suffix = when {
            intent.eraRange != null -> intent.eraRange.searchWord()
            intent.year != null -> intent.year.toString()
            intent.era == Era.OLD -> "clasicos"
            intent.era == Era.NEW -> "nuevo"
            intent.best -> "exitos"
            else -> null
        }
        return listOfNotNull(base, suffix).joinToString(" ")
    }

    /** True when a playlist [title] proves it is [style] (and Christian, when that was asked). Pure. */
    fun playlistMatches(
        title: String,
        style: String,
        christian: Boolean,
        /** Row 493: the sub-style / country the request named; the title must prove EVERY group (any word of a group). */
        qualifierGroups: List<List<String>> = emptyList(),
    ): Boolean {
        if (style !in MusicStyle.stylesIn(title)) return false
        val t = " ${fold(title)} "
        if (qualifierGroups.any { group -> group.none { word -> t.contains(" $word ") } }) return false
        return !christian || namesFaith(title)
    }

    /** True when [text] (a list's title, a search) says it is Christian music. Pure. */
    fun namesFaith(text: String): Boolean {
        val t = " ${fold(text)} "
        return CHRISTIAN_WORDS.any { t.contains(" $it ") } || GenreLane.laneOf(text) == GenreLane.CHRISTIAN
    }

    /** True when [text] (a song's title/album/artists) contains one of the excluded words. Pure. */
    fun mentionsExcluded(intent: Intent, text: String): Boolean {
        if (intent.excludedTerms.isEmpty()) return false
        val t = " ${fold(text)} "
        return intent.excludedTerms.any { term -> t.contains(" $term ") }
    }

    internal fun fold(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
}
