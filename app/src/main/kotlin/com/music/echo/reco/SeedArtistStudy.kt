package iad1tya.echo.music.reco

import android.content.Context

/**
 * Row 999 (owner 2026-12-06: «la cola inteligente infinita se desvía siempre; quiero que actúe como si tuviera IA activada.
 * Estaba escuchando dembow dominicano cristiano y se desvió a salsa secular»). iTunes files most Christian artists only as
 * «Christian & Gospel» ([MusicStyle.fromGenre] = no style, no family) and only some artists are looked up at all, so the song a
 * smart queue started from often had no style, no family and no faith: the queue then followed whatever YouTube's first batch
 * said. Once per queue the SEED artist's own YouTube Music page is read (its own songs and albums teach [ArtistStyleMemory] /
 * [ArtistLanguageMemory] as any title does) and this remembers when its page was read and whether the page says the artist is
 * Christian. One page per artist per [TTL_MS]; the Christian mark lasts [CHRISTIAN_TTL_MS]; nothing is sent anywhere, nothing
 * goes to the log.
 */
object SeedArtistStudy {
    private const val PREFS = "seed_artist_study"
    private const val READ_AT = "t:"
    private const val CHRISTIAN = "c:"
    private const val SECULAR = "s:"

    /** Row 2191: the artists listed next to the seed are known and none is Christian. */
    private const val SECULAR_CIRCLE = "n:"

    /** A seed artist's page is read again after this long (owner's brief: about a week). */
    const val TTL_MS = 7L * 24 * 60 * 60 * 1000

    /** A Christian mark is forgotten after this long unless a newer reading of the page renews it (review: never «forever»). */
    const val CHRISTIAN_TTL_MS = 30L * 24 * 60 * 60 * 1000

    private fun prefs(context: Context) = context.getSharedPreferences(iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS), Context.MODE_PRIVATE)

    /**
     * Review 2026-12-17 (row 1616): a Christian mark written before the whole-word and four-title rules lasted [CHRISTIAN_TTL_MS], and a
     * later reading that says nothing never removes one ([record]). Once per profile those marks and the reading times are dropped, so
     * each seed artist's page is read again under the current rules. A Boolean: every other value here is a Long.
     */
    private const val RULES_HEALED = "#christian_rules_v1"
    private const val LYRICS_RULE = "#lyrics_rule_v1"
    private const val CIRCLE_RULE = "#circle_rule_v1"

    @Synchronized
    private fun healed(context: Context): android.content.SharedPreferences {
        val p = prefs(context)
        if (!p.getBoolean(RULES_HEALED, false)) {
            p.edit().also { e -> p.all.keys.filter { it.startsWith(CHRISTIAN) || it.startsWith(READ_AT) }.forEach { e.remove(it) } }
                .putBoolean(RULES_HEALED, true).apply()
        }
        // Row 1720: once, every seed artist is studied again (its lyrics now count too); the marks it holds stay.
        if (!p.getBoolean(LYRICS_RULE, false)) {
            p.edit().also { e -> p.all.keys.filter { it.startsWith(READ_AT) }.forEach { e.remove(it) } }.putBoolean(LYRICS_RULE, true).apply()
        }
        // Row 2191: once more, for what the description, the labels and the neighbours now say; the marks it holds stay.
        if (!p.getBoolean(CIRCLE_RULE, false)) {
            p.edit().also { e -> p.all.keys.filter { it.startsWith(READ_AT) }.forEach { e.remove(it) } }.putBoolean(CIRCLE_RULE, true).apply()
        }
        return p
    }

    /** Pure: whether something stored at [at] is still younger than [ttl] at [now]. */
    fun fresh(at: Long?, now: Long, ttl: Long = TTL_MS): Boolean = at != null && now - at in 0 until ttl

    /** Whether [browseId]'s page was read less than [TTL_MS] ago. Off the main thread. */
    fun isFresh(context: Context, browseId: String, now: Long = System.currentTimeMillis()): Boolean =
        fresh(healed(context).getLong(READ_AT + browseId, -1L).takeIf { it >= 0 && it >= ArtistStyleMemory.relearnSince(context) }, now)

    /** artist key → true for the seed artists whose page said, less than [CHRISTIAN_TTL_MS] ago, that they are Christian. */
    fun christianSnapshot(context: Context, now: Long = System.currentTimeMillis()): Map<String, Boolean> =
        healed(context).all.mapNotNull { (k, v) ->
            if (k.startsWith(CHRISTIAN) && fresh(v as? Long, now, CHRISTIAN_TTL_MS)) k.removePrefix(CHRISTIAN) to true else null
        }.toMap()

    /**
     * artist key → true for the seed artists whose page was read less than [CHRISTIAN_TTL_MS] ago and said NOTHING Christian
     * (owner 2026-12-16, Elvis Crespo → música cristiana): a secular seed known from its own page, not only from iTunes.
     */
    fun secularSnapshot(context: Context, now: Long = System.currentTimeMillis()): Map<String, Boolean> =
        healed(context).all.mapNotNull { (k, v) ->
            if (k.startsWith(SECULAR) && fresh(v as? Long, now, CHRISTIAN_TTL_MS)) k.removePrefix(SECULAR) to true else null
        }.toMap()

    /** Row 2191: artist key → true for the seed artists whose neighbours were known and none Christian ([ArtistFaith.ofCircle]). */
    fun secularCircleSnapshot(context: Context, now: Long = System.currentTimeMillis()): Map<String, Boolean> =
        healed(context).all.mapNotNull { (k, v) ->
            if (k.startsWith(SECULAR_CIRCLE) && fresh(v as? Long, now, CHRISTIAN_TTL_MS)) k.removePrefix(SECULAR_CIRCLE) to true else null
        }.toMap()

    /**
     * Remembers that [browseId]'s page was read now and what it said of [artist]'s faith: true Christian, false secular (only on
     * positive evidence, [secularBio]), null nothing said — no mark is written or removed (row 999: unknown is never secular).
     * Expired entries are dropped.
     */
    @Synchronized
    fun record(context: Context, browseId: String, artist: String, christian: Boolean?, now: Long = System.currentTimeMillis(), circleSecular: Boolean = false) {
        val p = healed(context)
        val edit = p.edit()
        p.all.forEach { (k, v) ->
            val ttl = if (k.startsWith(CHRISTIAN) || k.startsWith(SECULAR) || k.startsWith(SECULAR_CIRCLE)) CHRISTIAN_TTL_MS else TTL_MS
            if (k != RULES_HEALED && k != LYRICS_RULE && k != CIRCLE_RULE && !fresh(v as? Long, now, ttl)) edit.remove(k)
        }
        edit.putLong(READ_AT + browseId, now)
        if (christian != null) ArtistStyleMemory.key(artist)?.let { key ->
            if (christian) edit.putLong(CHRISTIAN + key, now).remove(SECULAR + key) else edit.remove(CHRISTIAN + key).putLong(SECULAR + key, now)
        }
        ArtistStyleMemory.key(artist)?.let { key ->
            if (circleSecular) edit.putLong(SECULAR_CIRCLE + key, now) else edit.remove(SECULAR_CIRCLE + key)
        }
        edit.apply()
    }

    private const val MUSIC_WORDS = "(musica|music|urbana|urbano|rap|rapero|rapera|rapper|hip hop|reggaeton|regueton|reguetonero|" +
        "trap|dembow|salsa|merengue|bachata|cumbia|rock|pop|cantante|singer|cantautor|cantautora|songwriter|artista|artist|" +
        "banda|band|grupo|group|musico|musician|ministerio|ministry)"

    // Spanish puts the faith after the music word («música urbana cristiana», «rapero cristiano», «música gospel»), English before it
    // («christian hip hop artist», «gospel singers») — so «the singer Christian …» or «el cantante Cristian …» (names) never match.
    private val CHRISTIAN_BIO = Regex("\\b${MUSIC_WORDS}s?\\s+(cristian[oa]s?|gospel)\\b|\\b(christian|gospel)\\s+${MUSIC_WORDS}s?\\b")

    private val OTHER_THAN_GOSPEL = Regex("(?<!\\p{L})(soul|blues|r b|rnb|jazz|country|rock|pop|funk|disco)(?!\\p{L})")

    // Folded phrases that name Christian music by themselves.
    private val CHRISTIAN_PHRASES = listOf(
        "musica de adoracion", "alabanza y adoracion", "tematica cristiana", "salmista", "de corte cristiano", "contemporary christian",
    )

    // «es un rapero…», «es uno de los…», «is an American singer…», «is one of the…»: the sentence that says what the artist IS.
    private val DEFINING =
        Regex("\\b(es|fue|son|fueron|is|was|are|were)\\s+(un|una|uno|unos|unas|a|an|the|el|la|los|las|one\\s+of)\\b")
    private val SENTENCE_END = Regex("(?<=[.!?])\\s+|\\n+")

    // A piece that ends in a short abbreviation («(n.», «Jr.», «EE. UU.», «b.») is not the end of a sentence (second review M-c).
    private val ABBREVIATION_END = Regex("(?:^|[\\s(])\\p{L}{1,3}\\.$")

    /** Pure: [text]'s sentences, an abbreviation never ending one. */
    internal fun sentences(text: String): List<String> {
        val out = ArrayList<String>()
        var current = ""
        for (piece in text.trim().split(SENTENCE_END)) {
            current = if (current.isEmpty()) piece else "$current $piece"
            if (!ABBREVIATION_END.containsMatchIn(current)) {
                out += current
                current = ""
            }
        }
        if (current.isNotBlank()) out += current
        return out
    }

    /**
     * Pure: the artist's page description (usually its encyclopaedia summary) DEFINES it as a Christian / gospel act. Only the
     * first sentence that says what the artist is counts (review: «Al Green … recorded gospel music during the 1980s», «Sam Cooke …
     * the gospel group the Soul Stirrers» are a soul singer's later lines), and in it a faith word next to a music word or a phrase
     * that names Christian music. A name («Christian Nodal», «Cristian Castro») or a place («San Cristóbal») never does (row 41).
     */
    fun christianBio(description: String?): Boolean {
        if (description.isNullOrBlank()) return false
        val defining = sentences(description).take(3).map { MusicStyle.fold(it) }.firstOrNull { DEFINING.containsMatchIn(it) }
        // Row 2191 (José «Papo» Rivera: «…y glorifica a Jesucristo»): what the music is made for. When the page defines a secular act, only
        // in that sentence: a singer who turned to God later sang the rest of the songs before.
        val secularAct = defining != null && SECULAR_MUSIC.containsMatchIn(defining)
        if (DEVOTION.containsMatchIn(if (secularAct) defining.orEmpty() else MusicStyle.fold(description))) return true
        // Marcos Witt's page never says «es un…»: «se forjó como músico cristiano… impulsó la música cristiana». One mention is not enough.
        if (defining == null) {
            return CHRISTIAN_BIO.findAll(MusicStyle.fold(sentences(description).take(3).joinToString(" "))).count { "gospel" !in it.value } >= 2
        }
        val padded = " $defining "
        // Sam Cooke: «cantante de música góspel, rhythm and blues, soul y pop»: gospel among other music is not a Christian act.
        val said = CHRISTIAN_BIO.findAll(defining).any { "gospel" !in it.value || !OTHER_THAN_GOSPEL.containsMatchIn(defining) }
        return said || CHRISTIAN_PHRASES.any { padded.contains(" $it ") }
    }

    // «glorifica a Jesucristo», «exaltan a Dios», «glorifying God»: a deed done to God, never «gracias a Dios» nor «adora a su madre».
    private val DEVOTION = Regex(
        "\\b(glorifi|exalt|alab|ador)\\p{L}*\\s+(a\\s+|al\\s+)(nuestro\\s+)?(senor\\s+)?((jesucristo|jesus|cristo|dios|deus)\\b|senor(?=\\s*(?:[.,;:)]|$|y\\b)))|" +
            "\\bglorif(y|ies|ying)\\s+(god|jesus|christ|the\\s+lord)\\b",
    )

    // «Salsa cristiana», «#MusicaCristiana»: a kind of Christian music named by the artist's own title.
    private val CHRISTIAN_LABEL = Regex(
        "(?<!\\p{L})(musica|salsa|merengue|bachata|cumbia|vallenato|balada|ranchera|corridos?|nortena|banda|mariachi|reggaeton|regueton|rap|trap|" +
            "dembow|urbano|rock|pop|adoracion|alabanza)s?\\s?cristian[oa]s?(?!\\p{L})|(?<!\\p{L})christian\\s?(music|rap|hip\\s?hop|rock|pop|worship)(?!\\p{L})",
    )

    /**
     * Pure (row 2191): [MIN_LABELS] different titles or albums of the artist's own ([catalogue]: title to album) call their music Christian.
     * One title proves nothing (row 1615), nor do the songs of one album or the versions of one title.
     */
    fun christianLabels(catalogue: List<Pair<String, String?>>): Boolean = catalogue.mapNotNull { (title, album) ->
        listOfNotNull(album, title).firstOrNull { CHRISTIAN_LABEL.containsMatchIn(MusicStyle.fold(it)) }
            ?.let { MusicStyle.fold(it.replace(VERSION_NOTE, " ")).trim() }
    }.distinct().size >= MIN_LABELS

    private val VERSION_NOTE = Regex("[(\\[][^)\\]]*[)\\]]")

    const val MIN_LABELS = 2

    /**
     * Pure — positive evidence of a SECULAR artist (review 2026-12-16, rows 999/554): the page's defining sentence says it makes
     * music (a music word) and nothing in it is Christian, and none of its own titles reads as Christian. A missing description, one
     * that does not define the artist as a musician, or titles alone prove nothing: unknown, never secular.
     */
    fun secularBio(description: String?, texts: List<String>): Boolean {
        if (description.isNullOrBlank() || christianBio(description)) return false
        // Row 2191: a page that speaks of singing to God further down is unknown, never secular.
        if (DEVOTION.containsMatchIn(MusicStyle.fold(description))) return false
        val defining = sentences(description).take(3).map { MusicStyle.fold(it) }
            .firstOrNull { DEFINING.containsMatchIn(it) } ?: return false
        if (!SECULAR_MUSIC.containsMatchIn(defining)) return false
        if (GenreLane.laneOf(" " + defining.replace(NAMES, " ") + " ") == GenreLane.CHRISTIAN) return false
        return texts.none { ownWordsChristian(it) }
    }

    // MUSIC_WORDS without «ministerio» / «ministry», which name a church's music group.
    private val SECULAR_MUSIC = Regex("\\b${MUSIC_WORDS.replace("|ministerio|ministry", "")}s?\\b")

    // A credit «(feat. X)», «(con X)», «(with X)» — whole words only (second review M-b: «(Contigo Señor)» is not one).
    private val CREDITS = Regex("[(\\[](?:feat|ft|with|con)\\b[^)\\]]*[)\\]]")

    // Whole-word names that carry a marker inside them: «Christian Nodal», «Cristian Castro», «San Cristóbal» — never the word
    // before a music word («Christian Rap», «christian worship»), which says the faith (second review M-b).
    private val NAMES = Regex(
        "\\b(christian|cristian|cristobal|cristóbal)\\b(?!\\s+(rap|hip hop|music|musica|música|rock|pop|worship|trap|reggaeton|songs?)\\b)",
    )

    // A credit stays when it is itself a faith line («(Con Jesús)»), with any name in it removed first.
    private fun withoutCredits(text: String): String = text.replace(CREDITS) { m ->
        if (GenreLane.laneOf(" " + m.value.replace(NAMES, " ")) == GenreLane.CHRISTIAN) m.value else " "
    }

    /**
     * Pure: the artist's own titles prove the faith with the share a collection needs (half of them say so, row 554), and only
     * from [MIN_CATALOGUE_TITLES] titles on (row 1615, owner 2026-12-17: one title of two made a secular salsero Christian).
     */
    fun christianCatalogue(texts: List<String>): Boolean =
        texts.size >= MIN_CATALOGUE_TITLES && texts.count { ownWordsChristian(it) } * 2 >= texts.size

    const val MIN_CATALOGUE_TITLES = 4

    // Row 1720: words that only a song of faith says. «Dios» or «te adoro» never count (secular love songs say them); «aleluya»,
    // «hallelujah», «Jesús» (a first name), «el señor», «mi señor» and «salvador» only count next to these (rows 1616, 1654, 1661).
    // Letter lookarounds, not \b: whole words with accented letters on every Java version.
    private const val NOT_LETTER_BEFORE = "(?<!\\p{L})"
    private const val NOT_LETTER_AFTER = "(?!\\p{L})"
    private val FAITH_LYRIC_WORDS = Regex(
        NOT_LETTER_BEFORE + "(jesucristo|cristo|esp[ií]ritu santo|rey de reyes|jehov[aá]|yahweh|yahv[eé]|evangelio|calvario|" +
            "gloria a dios|alabanza|alabar[eé]?|holy spirit|jesus christ|praise the lord|lord of lords|my savior|my saviour)" +
            NOT_LETTER_AFTER,
    )
    private val AMBIGUOUS_LYRIC_WORDS = Regex(
        NOT_LETTER_BEFORE + "(jes[uú]s|aleluya|hallelujah|el se[nñ]or|mi se[nñ]or|salvador)" + NOT_LETTER_AFTER,
    )

    /**
     * A song's lyrics say the faith: [MIN_DISTINCT_FAITH_WORDS] different faith words, and [MIN_FAITH_WORDS] faith words in all
     * counting the ambiguous ones (a chorus repeating one word never does). Pure.
     */
    fun christianLyric(lyrics: String): Boolean {
        val text = lyrics.lowercase()
        val faith = FAITH_LYRIC_WORDS.findAll(text).map { it.value }.toList()
        if (faith.distinct().size < MIN_DISTINCT_FAITH_WORDS) return false
        return faith.size + AMBIGUOUS_LYRIC_WORDS.findAll(text).count() >= MIN_FAITH_WORDS
    }

    const val MIN_FAITH_WORDS = 4
    const val MIN_DISTINCT_FAITH_WORDS = 2

    /**
     * Row 1720 (owner 2026-12-20: «Aura estudia la letra y los títulos del artista con el que empiezas antes de decidir»): the
     * artist's lyrics already on the phone prove the faith when at least [MIN_FAITH_LYRICS] of them, and half of those read, say
     * it. Pure; never secular (nothing Christian read proves nothing).
     */
    fun christianLyrics(lyrics: List<String>): Boolean {
        val read = lyrics.filter { it.isNotBlank() }
        val faith = read.count(::christianLyric)
        return faith >= MIN_FAITH_LYRICS && faith * 2 >= read.size
    }

    const val MIN_FAITH_LYRICS = 2

    /** Row 2192: [text] says what only a song of faith says («Jesucristo», «Espíritu Santo»); «Personal Jesus» does not. Pure. */
    fun plainlyFaith(text: String): Boolean = FAITH_LYRIC_WORDS.containsMatchIn(withoutCredits(text.lowercase()))

    /** Pure: [text] (a title and its album) says the faith in its own words; a name or a credit that names one never does (row 41). */
    fun ownWordsChristian(text: String): Boolean =
        // Leading space: the markers « jesus» / « jesús» are written for a word that starts after one.
        GenreLane.laneOf(" " + withoutCredits(text.lowercase()).replace(NAMES, " ")) == GenreLane.CHRISTIAN
}
