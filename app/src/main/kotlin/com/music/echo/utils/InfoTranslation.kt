package iad1tya.echo.music.utils

import java.security.MessageDigest
import java.util.Locale

/**
 * Owner 2026-12-03: «la información de artistas, álbumes, EPs… en otro idioma, que me la ofrezca en español». The pure parts of it
 * (JVM-tested): the languages of a text, the order of the sources (texts written by people in the app's language first, machine
 * translation only for what does not exist in it), the split of a text into Google-sized pieces, and the bounded caches.
 */
object InfoLanguage {
    /** The base language of a tag («es-419» → «es»; the old Java codes «iw»/«in»/«ji» mapped); null for a blank or invalid tag. */
    fun base(tag: String?): String? {
        if (tag.isNullOrBlank()) return null
        val language = runCatching { Locale.forLanguageTag(tag.trim().replace('_', '-')).language }.getOrNull().orEmpty().lowercase(Locale.ROOT)
        val mapped = when (language) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            else -> language
        }
        return mapped.takeIf { it.matches(Regex("[a-z]{2,3}")) }
    }

    /** Both tags name the same language (regions aside); false when either is unknown. */
    fun same(a: String?, b: String?): Boolean {
        val x = base(a) ?: return false
        return x == base(b)
    }

    /**
     * The language the information is translated into: the lyrics' target language ([iad1tya.echo.music.constants.TranslateLanguageKey])
     * when it is the app's language (its regional variant, «es-419»), else the app's own language — the information is always offered
     * in the language the app is shown in.
     */
    fun translationTarget(appLanguageTag: String, preferredTag: String?): String =
        preferredTag?.takeIf { same(it, appLanguageTag) } ?: appLanguageTag

    /** Whether a text in [sourceLanguage] (null: unknown, the translator detects it) is offered translated to the app's language. */
    fun needsTranslation(sourceLanguage: String?, appLanguageTag: String): Boolean =
        sourceLanguage == null || !same(sourceLanguage, appLanguageTag)
}

/** Where the «Acerca de» texts are looked for, in order: texts in the app's language first, English after. */
object InfoSourceOrder {
    sealed interface Step {
        /** Wikipedia's [edition] (`es`, `en`…). */
        data class Wikipedia(val edition: String) : Step

        /** Apple Music's text in [language] (its editor notes, or the artist's bio). */
        data class Apple(val language: String) : Step
    }

    /** Albums: Wikipedia and Apple in the app's language, then Wikipedia and Apple in English. */
    fun album(appLanguageTag: String?): List<Step> {
        val language = InfoLanguage.base(appLanguageTag) ?: "en"
        return listOf(Step.Wikipedia(language), Step.Apple(language), Step.Wikipedia("en"), Step.Apple("en")).distinct()
    }

    /**
     * Artists, when YouTube Music sends no bio: Wikipedia and Apple's bio in the app's language, then English Wikipedia (Spotify comes
     * after, as before). Apple's bio is never taken in another language: its page shows the app's language or the store's.
     */
    fun artist(appLanguageTag: String?): List<Step> {
        val language = InfoLanguage.base(appLanguageTag) ?: "en"
        return listOf(Step.Wikipedia(language), Step.Apple(language), Step.Wikipedia("en")).distinct()
    }

    /**
     * Owner 2026-12-09: the titles an edition gives a music act whose plain name is taken (en «Funky (rapper)», es «Funky (rapero)»,
     * es «Maná (banda)»), in the order tried; none for a name that already has a qualifier or for other editions.
     */
    fun wikipediaArtistTitles(artistName: String, edition: String): List<String> {
        val name = artistName.trim()
        if (name.isEmpty() || name.contains('(')) return emptyList()
        val qualifiers = when (edition) {
            "en" -> listOf("singer", "rapper", "musician", "band", "group")
            "es" -> listOf("cantante", "rapero", "músico", "banda", "grupo", "grupo musical")
            else -> emptyList()
        }
        return qualifiers.map { "$name ($it)" }
    }

    /** The Wikipedia page titles tried for an album: with the artist ([precise]), then without ([generic]: checked to name the artist). */
    class AlbumTitles(val precise: List<String>, val generic: List<String>)

    /**
     * The titles each edition names an album page with: English «Title (Artist album)» / «Title (album)» (as always); Spanish «Title
     * (álbum de Artist)» / «Title (álbum)» (measured 2026-12-03: es.wikipedia has «Thriller (álbum)», «Midnights», «Un verano sin ti»);
     * any other edition «Title (Artist)» and the bare title only.
     */
    fun wikipediaAlbumTitles(albumTitle: String, artistName: String?, edition: String): AlbumTitles = when (edition) {
        "en" -> AlbumTitles(
            listOfNotNull(artistName?.let { "$albumTitle ($it album)" }, artistName?.let { "$albumTitle ($it)" }),
            listOf("$albumTitle (album)", albumTitle),
        )
        "es" -> AlbumTitles(
            listOfNotNull(artistName?.let { "$albumTitle (álbum de $it)" }, artistName?.let { "$albumTitle ($it)" }),
            listOf("$albumTitle (álbum)", albumTitle),
        )
        else -> AlbumTitles(listOfNotNull(artistName?.let { "$albumTitle ($it)" }), listOf(albumTitle))
    }
}

/** Row 1040: the page of a Wikipedia [article] in its [edition] («https://en.wikipedia.org/wiki/Lauren_Daigle_%28album%29»). */
fun wikipediaArticleUrl(edition: String, article: String): String =
    "https://$edition.wikipedia.org/wiki/" + java.net.URLEncoder.encode(article.replace(' ', '_'), "UTF-8").replace("+", "%20")

/**
 * What the album page remembers of the «Acerca de» text it saved in the database (no new column: a small side record per album id):
 * the [language] it is written in (null: unknown), the app language it was looked up for ([checkedFor]) and whether it is Apple
 * Music's ([fromApple], for the «Fuente: Apple Music» line on a later visit).
 */
data class AlbumDescriptionMemo(
    val language: String?,
    val checkedFor: String,
    val fromApple: Boolean,
    /** Review fix: the day (epoch days) of the lookup; 0 for a record written before it was kept. */
    val checkedDay: Long = 0,
    /**
     * Row 1040: the Wikipedia article (in the [language] edition) the text was taken from, for «Fuente: Wikipedia (CC BY-SA)»;
     * empty when it is not Wikipedia's, null for a record written before it was kept.
     */
    val wikiArticle: String? = null,
) {
    fun encode(): String =
        "${language.orEmpty()}|$checkedFor|${if (fromApple) "a" else ""}|$checkedDay" + (wikiArticle?.let { "|$it" } ?: "")

    /** A Wikipedia text saved before its article was kept (only Wikipedia gives a language without being Apple's). */
    val wikiArticleUnknown: Boolean get() = wikiArticle == null && language != null && !fromApple

    companion object {
        /**
         * Review fix (rule 7): an album no source has a text for (most singles and EPs) is looked up again only after this many
         * days, not on every visit.
         */
        const val NOTHING_FOUND_RECHECK_DAYS = 30L

        fun decode(raw: String?): AlbumDescriptionMemo? {
            val parts = raw?.split('|') ?: return null
            if (parts.size !in 3..5 || parts[1].isEmpty()) return null
            return AlbumDescriptionMemo(
                parts[0].ifEmpty { null }, parts[1], parts[2] == "a", parts.getOrNull(3)?.toLongOrNull() ?: 0L, parts.getOrNull(4),
            )
        }

        /**
         * Whether a description the database already has is looked up again (when YouTube Music sends none): one saved before this
         * record existed, or one not in the app's language that was not yet looked up for it — once per album and app language.
         */
        fun needsLookup(memo: AlbumDescriptionMemo?, appLanguageTag: String): Boolean {
            if (memo == null) return true
            if (InfoLanguage.same(memo.language, appLanguageTag)) return false
            return memo.checkedFor != (InfoLanguage.base(appLanguageTag) ?: appLanguageTag)
        }

        /**
         * Review fix: whether an album with NO saved description is looked up (YouTube Music sends none): always, unless every
         * source answered «nothing» for the app's language less than [NOTHING_FOUND_RECHECK_DAYS] ago ([language] null, [today]
         * in epoch days). A lookup that went unanswered records nothing, so it is asked again on the next visit.
         */
        fun lookUpMissing(memo: AlbumDescriptionMemo?, appLanguageTag: String, today: Long): Boolean {
            if (memo == null || memo.language != null) return true
            if (memo.checkedFor != (InfoLanguage.base(appLanguageTag) ?: appLanguageTag)) return true
            return today - memo.checkedDay !in 0 until NOTHING_FOUND_RECHECK_DAYS
        }
    }
}

/** A text cut into pieces Google translates one line each, and put back together with its paragraphs. */
object TranslationText {
    /**
     * The pieces of [text]: each non-blank line, or — a line longer than [maxChars] — its sentences (a sentence still longer is cut).
     * [lines] says which pieces make each line of the text (an empty list: a blank line).
     */
    class Plan(val pieces: List<String>, val lines: List<List<Int>>)

    private val SENTENCE_END = Regex("(?<=[.!?…])\\s+")

    fun plan(text: String, maxChars: Int): Plan {
        val pieces = ArrayList<String>()
        val lines = text.replace("\r", "").split('\n').map { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@map emptyList()
            val parts = if (line.length <= maxChars) listOf(line) else split(line, maxChars)
            parts.map { part -> pieces.add(part); pieces.size - 1 }
        }
        return Plan(pieces, lines)
    }

    private fun split(line: String, maxChars: Int): List<String> {
        val out = ArrayList<String>()
        var current = StringBuilder()
        for (sentence in line.split(SENTENCE_END)) {
            var rest = sentence
            while (rest.length > maxChars) {
                if (current.isNotEmpty()) { out.add(current.toString()); current = StringBuilder() }
                out.add(rest.substring(0, maxChars))
                rest = rest.substring(maxChars)
            }
            if (current.isNotEmpty() && current.length + 1 + rest.length > maxChars) { out.add(current.toString()); current = StringBuilder() }
            if (current.isNotEmpty()) current.append(' ')
            current.append(rest)
        }
        if (current.isNotEmpty()) out.add(current.toString())
        return out.filter { it.isNotBlank() }
    }

    /** The batches of [pieces], one piece a line, each at most [maxChars] (a piece is never split across two). */
    fun batches(pieces: List<String>, maxChars: Int): List<List<String>> {
        val out = ArrayList<List<String>>()
        var current = ArrayList<String>()
        var length = 0
        for (piece in pieces) {
            if (current.isNotEmpty() && length + 1 + piece.length > maxChars) {
                out.add(current)
                current = ArrayList()
                length = 0
            }
            if (current.isNotEmpty()) length++
            current.add(piece)
            length += piece.length
        }
        if (current.isNotEmpty()) out.add(current)
        return out
    }

    /** The text again, its pieces replaced by [translated] (one per piece, in order); null when the count does not match. */
    fun rebuild(plan: Plan, translated: List<String>): String? {
        if (translated.size != plan.pieces.size) return null
        return plan.lines.joinToString("\n") { indices -> indices.joinToString(" ") { translated[it].trim() } }
    }

    /** The same text, spaces and case aside: Google answered it unchanged (names, or already in the target language). */
    fun unchanged(original: String, translated: String): Boolean {
        fun squash(s: String) = s.filterNot { it.isWhitespace() }.lowercase(Locale.ROOT)
        return squash(original) == squash(translated)
    }
}

/** What a translation gave: [translated] null when the text needed none (it already is in the target language). */
data class TranslationEntry(val translated: String?, val sourceLanguage: String?)

object TranslationDecision {
    /**
     * The outcome of one translation of [original] into [target]: [hint] is the language its source says it is in (trusted over Google's
     * detection, which only decides when the source does not say), [detected] the one Google reported.
     */
    fun decide(original: String, translated: String, detected: String?, hint: String?, target: String): TranslationEntry {
        val source = hint ?: detected
        if (hint != null && InfoLanguage.same(hint, target)) return TranslationEntry(null, hint)
        if (hint == null && detected != null && InfoLanguage.same(detected, target)) return TranslationEntry(null, detected)
        if (TranslationText.unchanged(original, translated)) return TranslationEntry(null, source)
        return TranslationEntry(translated, source?.let { InfoLanguage.base(it) })
    }
}

/** The key of a text and a target language: a SHA-256 of the text (never the text itself) and the target's base language. */
fun translationCacheKey(text: String, targetLanguage: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.trim().toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) } + "|" + (InfoLanguage.base(targetLanguage) ?: targetLanguage)
}

/** A bounded least-recently-used map, safe to share between threads. */
class BoundedLru<K, V>(private val maxEntries: Int) {
    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > maxEntries
    }

    @Synchronized operator fun get(key: K): V? = map[key]

    @Synchronized operator fun set(key: K, value: V) {
        map[key] = value
    }

    /** Oldest first. */
    @Synchronized fun entries(): List<Pair<K, V>> = map.entries.map { it.key to it.value }

    @Synchronized fun size(): Int = map.size
}

/**
 * Review fix (rule 7): the keys whose translation got no answer in the last [windowMs] — asked again only after it, so a text
 * scrolled in and out (the player's cards, a lazy list) while Google blocks the IP (rows 192/193) does not relaunch its requests.
 */
class RecentFailures(private val windowMs: Long, maxEntries: Int = 64) {
    private val failedAt = BoundedLru<String, Long>(maxEntries)

    fun blocked(key: String, nowMs: Long): Boolean = failedAt[key]?.let { nowMs - it in 0 until windowMs } == true

    fun record(key: String, nowMs: Long) {
        failedAt[key] = nowMs
    }
}

/** The disk form of the translation cache: one entry a line, `key \t source \t text` (escaped); a blank text = no translation needed. */
object TranslationCacheCodec {
    private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "")

    private fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    else -> out.append(s[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }

    /** Review fix: every line ends with this field, so a line cut short by a torn write is never read as a (shorter) translation. */
    private const val END = "."

    fun encode(entries: List<Pair<String, TranslationEntry>>): String =
        entries.joinToString("\n") { (key, entry) ->
            "${escape(key)}\t${entry.sourceLanguage.orEmpty()}\t${escape(entry.translated.orEmpty())}\t$END"
        }

    /** Every well-formed, complete line, in order; a damaged or cut line is skipped. */
    fun decode(text: String): List<Pair<String, TranslationEntry>> = text.split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size != 4 || parts[3] != END || parts[0].isEmpty()) return@mapNotNull null
        unescape(parts[0]) to TranslationEntry(unescape(parts[2]).ifEmpty { null }, parts[1].ifEmpty { null })
    }
}
