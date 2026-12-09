package iad1tya.echo.music.utils

import java.util.Locale

/**
 * Row 1040 (owner 2026-12-09): «Lo que dijo la crítica» on an album / EP / single page — what Wikipedia's article quotes of the
 * critics: the aggregate score (Metacritic, Album of the Year) or else the best-rated review of its ratings box, and the first
 * critic's sentence it quotes with the critic and the publication. Only what the article says: nothing found, no card.
 */
data class AlbumCriticReview(
    /** The Wikipedia edition (`es`, `en`…) the article is in: the quote's language. */
    val edition: String,
    val article: String,
    /** Who gave [score] («Metacritic», «Jesus Freak Hideout»); null when the ratings box gave no number. */
    val scoreSource: String? = null,
    /** As the article writes it: «90/100», «4/5». */
    val score: String? = null,
    val quote: String? = null,
    val critic: String? = null,
    val publication: String? = null,
) {
    val url: String get() = wikipediaArticleUrl(edition, article)
}

/** The pure part (JVM-tested): which section holds the critics, and what its wikitext says. */
object WikipediaCriticReception {
    /** A quote longer than this is cut at a word and ends in «…». */
    const val MAX_QUOTE_CHARS = 280

    /** One heading of the article, as `action=parse&prop=sections` lists it. */
    class Section(val index: String, val level: Int, val line: String)

    /** What one reception section gave: a score, a quote (with its critic and publication), or both. */
    data class Parsed(
        val scoreSource: String? = null,
        val score: String? = null,
        val quote: String? = null,
        val critic: String? = null,
        val publication: String? = null,
    )

    private val RECEPTION_STARTS = listOf(
        "critical reception", "critical response", "reception", "recepción", "recepcion", "crítica", "critica", "comentarios de la crítica",
        "recibimiento", "respuesta crítica", "respuesta de la crítica",
    )

    /**
     * The section index (`N` of `section=N`) of the critical reception: the highest heading named like one in English or Spanish
     * («Reception» holds «Critical reception» and the ratings box above it), the first of them on a tie; null when there is none.
     */
    fun receptionSection(sections: List<Section>): String? =
        sections.filter { section ->
            val name = section.line.replace(Regex("<[^>]+>"), "").trim().lowercase(Locale.ROOT)
            section.index.toIntOrNull() != null && RECEPTION_STARTS.any { name.startsWith(it) }
        }.minByOrNull { it.level }?.index

    private val RATINGS_TEMPLATES = setOf("music ratings", "album ratings", "album reviews", "professional ratings", "calificaciones profesionales")
    private val AGGREGATES = listOf("mc" to "Metacritic", "aoty" to "Album of the Year")

    fun parse(wikitext: String): Parsed? {
        val text = wikitext.replace(COMMENT, "")
        val named = HashMap<String, String>()
        REF.findAll(text).forEach { match ->
            val name = refName(match.groupValues[1])
            val content = match.groupValues[2]
            if (name != null && content.isNotBlank()) named.putIfAbsent(name, content)
        }
        val box = templates(text).firstOrNull { (name, _) -> name in RATINGS_TEMPLATES }
        val score = box?.let { bestScore(params(text.substring(it.second))) }
        val prose = if (box != null) text.removeRange(box.second) else text
        val quote = firstCriticQuote(prose, named)
        if (score == null && quote == null) return null
        return Parsed(score?.first, score?.second, quote?.text, quote?.critic, quote?.publication)
    }

    // ── Ratings box ─────────────────────────────────────────────────────────────────────────────────────────────────

    /** The aggregate (Metacritic, then Album of the Year) or else the best-rated review (the first on a tie): source and score. */
    private fun bestScore(params: Map<String, String>): Pair<String, String>? {
        for ((key, label) in AGGREGATES) {
            params[key]?.let { score(it) }?.let { return label to it.first }
        }
        var best: Triple<String, String, Double>? = null
        params.keys.mapNotNull { REV_KEY.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.sorted().forEach { n ->
            val source = params["rev$n"]?.let { plain(it) }?.takeIf { it.isNotBlank() } ?: return@forEach
            val (shown, ratio) = params["rev${n}score"]?.let { score(it) } ?: return@forEach
            if (best == null || ratio > best!!.third) best = Triple(source, shown, ratio)
        }
        return best?.let { it.first to it.second }
    }

    /** «{{Rating|4|5}}» or «4.25/5» (refs and comments aside) as «4/5» and its ratio; null for a letter grade or anything else. */
    private fun score(raw: String): Pair<String, Double>? {
        val value = raw.replace(REF, "").replace(COMMENT, "").trim()
        val match = RATING_TEMPLATE.find(value)?.takeIf { value.startsWith("{{") } ?: PLAIN_SCORE.find(value) ?: return null
        val (x, y) = match.destructured
        val got = x.replace(',', '.').toDoubleOrNull() ?: return null
        val of = y.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        if (got > of) return null
        return "$x/$y" to got / of
    }

    // ── The quote ───────────────────────────────────────────────────────────────────────────────────────────────────

    private class Quote(val text: String, val critic: String, val publication: String)

    /**
     * The first sentence the prose quotes («"…"», “…”, «…») whose reference (the next one after it, in the same paragraph) names
     * an author whose surname appears just before the quote and a publication: the quote, the critic and the publication.
     */
    private fun firstCriticQuote(prose: String, named: Map<String, String>): Quote? {
        val refs = ArrayList<String?>()
        val marked = REF.replace(prose) { match ->
            refs.add(match.groupValues[2].ifBlank { null } ?: refName(match.groupValues[1])?.let { named[it] })
            "\u0001${refs.size - 1}\u0002"
        }
        val clean = plain(marked.replace(FILE_LINK, ""), keepMarkers = true)
        for (line in clean.split('\n')) {
            val paragraph = line.trim()
            if (paragraph.isEmpty() || paragraph[0] in "|!=*#:;{") continue
            var previousEnd = 0
            for (match in QUOTE.findAll(paragraph)) {
                val start = match.range.first
                val end = match.range.last + 1
                val body = match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value ?: continue
                val marker = MARKER.find(paragraph, end)
                val cite = marker?.groupValues?.get(1)?.toIntOrNull()?.let { refs.getOrNull(it) }?.let { cite(it) }
                val from = maxOf(
                    previousEnd,
                    SENTENCE_END.findAll(paragraph.substring(0, start)).lastOrNull()?.range?.last?.plus(1) ?: 0,
                    MARKER.findAll(paragraph.substring(0, start)).lastOrNull()?.range?.last?.plus(1) ?: 0,
                )
                previousEnd = end
                if (cite == null || !paragraph.substring(from, start).contains(cite.surname)) continue
                val text = body.replace(MARKER, "").replace(Regex("\\s+"), " ").trim()
                if (text.length < MIN_QUOTE_CHARS) continue
                return Quote(shorten(text), cite.name, cite.publication)
            }
        }
        return null
    }

    private const val MIN_QUOTE_CHARS = 20

    private fun shorten(text: String): String {
        if (text.length <= MAX_QUOTE_CHARS) return text
        val cut = text.substring(0, MAX_QUOTE_CHARS - 1)
        val space = cut.lastIndexOf(' ')
        return (if (space > MAX_QUOTE_CHARS / 2) cut.substring(0, space) else cut).trimEnd(',', ';', ':', ' ') + "…"
    }

    private class Cite(val name: String, val surname: String, val publication: String)

    /** The author and the publication of a reference's citation template (English or Spanish parameters); null without both. */
    private fun cite(ref: String): Cite? {
        val template = templates(ref).firstOrNull() ?: return null
        val p = params(ref.substring(template.second))
        fun first(vararg keys: String) = keys.firstNotNullOfOrNull { key -> p[key]?.let { plain(it) }?.takeIf { it.isNotBlank() } }
        val last = first("last", "last1", "surname", "surname1", "apellido", "apellidos", "apellido1", "apellidos1")
        val given = first("first", "first1", "given", "given1", "nombre", "nombres", "nombre1")
        val author = first("author", "author1", "autor", "autor1", "autores")
        val (name, surname) = when {
            last != null -> listOfNotNull(given, last).joinToString(" ") to last
            author != null && author.count { it == ',' } == 1 -> {
                val (surname, given2) = author.split(',').map { it.trim() }
                "$given2 $surname".trim() to surname
            }
            author != null -> author to author.substringAfterLast(' ')
            else -> return null
        }
        if (surname.length < 2) return null
        val publication = first(
            "work", "website", "magazine", "newspaper", "journal", "periodical", "obra", "sitioweb", "sitio web", "periódico", "revista",
            "publicación", "publisher", "editorial",
        ) ?: return null
        return Cite(name, surname, publication)
    }

    // ── Wikitext helpers ────────────────────────────────────────────────────────────────────────────────────────────

    private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)
    private val REF = Regex("<ref\\b([^>]*?)(?:/>|>(.*?)</ref\\s*>)", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
    private val REF_NAME = Regex("name\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s/>]+))", RegexOption.IGNORE_CASE)
    private val REV_KEY = Regex("rev(\\d+)")
    private val RATING_TEMPLATE = Regex("^\\{\\{\\s*rating\\s*\\|\\s*([0-9]+(?:[.,][0-9]+)?)\\s*\\|\\s*([0-9]+(?:[.,][0-9]+)?)", RegexOption.IGNORE_CASE)
    private val PLAIN_SCORE = Regex("^([0-9]+(?:[.,][0-9]+)?)\\s*/\\s*([0-9]+(?:[.,][0-9]+)?)")
    private val QUOTE = Regex("\"([^\"\\n]+)\"|“([^”\\n]+)”|«([^»\\n]+)»")
    private val MARKER = Regex("\u0001(\\d+)\u0002")
    private val SENTENCE_END = Regex("[.!?]\\s")
    private val FILE_LINK = Regex("\\[\\[\\s*(?:File|Image|Archivo|Imagen)\\s*:[^\\[\\]]*(?:\\[\\[[^\\]]*\\]\\][^\\[\\]]*)*\\]\\]", RegexOption.IGNORE_CASE)

    private fun refName(attributes: String): String? =
        REF_NAME.find(attributes)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.trim()

    /** The top-level templates of [text]: their name (lower case, «_» as a space) and the range from «{{» to «}}». */
    private fun templates(text: String): List<Pair<String, IntRange>> {
        val out = ArrayList<Pair<String, IntRange>>()
        var i = 0
        while (true) {
            val start = text.indexOf("{{", i)
            if (start < 0) break
            var depth = 0
            var j = start
            var end = -1
            while (j < text.length - 1) {
                if (text[j] == '{' && text[j + 1] == '{') { depth++; j += 2; continue }
                if (text[j] == '}' && text[j + 1] == '}') {
                    depth--
                    j += 2
                    if (depth == 0) { end = j; break }
                    continue
                }
                j++
            }
            if (end < 0) break
            val name = text.substring(start + 2, end - 2).substringBefore('|').substringBefore('\n').trim()
                .replace('_', ' ').lowercase(Locale.ROOT).removePrefix("template:").removePrefix("plantilla:").trim()
            out.add(name to (start until end))
            i = end
        }
        return out
    }

    /** The named parameters of one template («{{Name|key = value|…}}»), keys in lower case; nested templates, links and refs kept whole. */
    private fun params(template: String): Map<String, String> {
        val inner = template.removePrefix("{{").removeSuffix("}}")
        val parts = ArrayList<String>()
        val current = StringBuilder()
        var braces = 0
        var brackets = 0
        var i = 0
        while (i < inner.length) {
            val c = inner[i]
            val two = if (i + 1 < inner.length) inner.substring(i, i + 2) else ""
            when {
                two == "{{" -> { braces++; current.append(two); i += 2; continue }
                two == "}}" && braces > 0 -> { braces--; current.append(two); i += 2; continue }
                two == "[[" -> { brackets++; current.append(two); i += 2; continue }
                two == "]]" && brackets > 0 -> { brackets--; current.append(two); i += 2; continue }
                inner.startsWith("<ref", i, ignoreCase = true) -> {
                    val match = REF.find(inner, i)
                    if (match != null && match.range.first == i) {
                        current.append(match.value)
                        i = match.range.last + 1
                        continue
                    }
                }
                c == '|' && braces == 0 && brackets == 0 -> { parts.add(current.toString()); current.clear(); i++; continue }
            }
            current.append(c)
            i++
        }
        parts.add(current.toString())
        return parts.drop(1).mapNotNull { part ->
            val key = part.substringBefore('=', "").trim()
            if (key.isEmpty() || key.any { it in "{[<" }) return@mapNotNull null
            key.lowercase(Locale.ROOT) to part.substringAfter('=').trim()
        }.toMap()
    }

    private val INLINE_TEMPLATE = Regex("\\{\\{([^{}]*)\\}\\}")

    /** Readable text of a piece of wikitext: links as their words, templates out (a few spacing ones kept), no markup. */
    fun plain(wikitext: String, keepMarkers: Boolean = false): String {
        var s = wikitext.replace(COMMENT, "")
        if (!keepMarkers) s = s.replace(REF, "")
        while (true) {
            val next = INLINE_TEMPLATE.replace(s) { match ->
                val parts = match.groupValues[1].split('|')
                when (parts[0].trim().lowercase(Locale.ROOT)) {
                    "'s" -> "'s"
                    "'" -> "'"
                    "!" -> "|"
                    "esd", "nbsp", "sp" -> " "
                    "snd", "spaced ndash" -> " – "
                    "ndash" -> "–"
                    "lang", "lang-xx" -> parts.getOrNull(2).orEmpty()
                    "nowrap", "small", "nobold", "noitalic" -> parts.getOrNull(1).orEmpty()
                    else -> ""
                }
            }
            if (next == s) break
            s = next
        }
        s = s.replace(Regex("\\[\\[[^\\]|]*\\|([^\\]]*)\\]\\]"), "$1")
            .replace(Regex("\\[\\[([^\\]]*)\\]\\]"), "$1")
            .replace(Regex("\\[https?://[^\\s\\]]+\\s+([^\\]]*)\\]"), "$1")
            .replace(Regex("\\[https?://[^\\]]*\\]"), "")
            .replace("'''", "")
            .replace("''", "")
            .replace(Regex("<[^>]+>"), "")
            .replace("&nbsp;", " ")
            .replace("&#124;", "|")
            .replace("&ndash;", "–")
            .replace("&mdash;", "—")
            .replace("&amp;", "&")
            .replace(Regex("[ \\t]+"), " ")
        return s.trim()
    }
}

/**
 * What the album page remembers of its «Lo que dijo la crítica» lookup (a small side record per album id): the app language it was
 * looked up for ([checkedFor]), the day ([checkedDay], epoch days) and what it found ([review], null: nothing).
 */
data class AlbumCriticMemo(val checkedFor: String, val checkedDay: Long, val review: AlbumCriticReview?) {
    fun encode(): String = listOf(
        checkedFor, checkedDay.toString(), review?.edition, review?.article, review?.scoreSource, review?.score, review?.quote,
        review?.critic, review?.publication,
    ).joinToString("\t") { escape(it.orEmpty()) }

    companion object {
        /** An album the article had nothing for is asked again after this many days, like «Acerca de» (row 1040). */
        const val NOTHING_FOUND_RECHECK_DAYS = AlbumDescriptionMemo.NOTHING_FOUND_RECHECK_DAYS

        private fun escape(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")

        private fun unescape(s: String): String {
            val out = StringBuilder(s.length)
            var i = 0
            while (i < s.length) {
                if (s[i] == '\\' && i + 1 < s.length) {
                    out.append(
                        when (s[i + 1]) {
                            't' -> '\t'
                            'n' -> '\n'
                            else -> s[i + 1]
                        },
                    )
                    i += 2
                } else {
                    out.append(s[i])
                    i++
                }
            }
            return out.toString()
        }

        fun decode(raw: String?): AlbumCriticMemo? {
            val parts = raw?.split('\t')?.map { unescape(it) } ?: return null
            if (parts.size != 9 || parts[0].isEmpty()) return null
            val day = parts[1].toLongOrNull() ?: return null
            fun at(i: Int) = parts[i].ifEmpty { null }
            val review = if (parts[2].isNotEmpty() && parts[3].isNotEmpty()) {
                AlbumCriticReview(parts[2], parts[3], at(4), at(5), at(6), at(7), at(8))
            } else {
                null
            }
            return AlbumCriticMemo(parts[0], day, review)
        }

        /** Whether to read the article again: never read for this app language, or nothing found a month ago or more. */
        fun needsLookup(memo: AlbumCriticMemo?, appLanguage: String, today: Long): Boolean {
            if (memo == null || memo.checkedFor != appLanguage) return true
            if (memo.review != null) return false
            return today - memo.checkedDay !in 0 until NOTHING_FOUND_RECHECK_DAYS
        }
    }
}
