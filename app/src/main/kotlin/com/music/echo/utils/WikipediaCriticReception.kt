package iad1tya.echo.music.utils

import java.text.Normalizer
import java.util.Locale

/**
 * Row 1040 (owner 2026-12-09): «Lo que dijo la crítica» on an album / EP / single page — what Wikipedia's article quotes of the
 * critics: the first critic's sentence it quotes with the critic and the publication, and the score that publication gave (else the
 * aggregate: Metacritic, Album of the Year). Only what the article says: nothing found, no card.
 */
data class AlbumCriticReview(
    /** The Wikipedia edition (`es`, `en`…) the article is in: the quote's language. */
    val edition: String,
    val article: String,
    /** Who gave [score] («Metacritic», «Jesus Freak Hideout»); null when the ratings box gave no number to show. */
    val scoreSource: String? = null,
    /** As the article writes it: «90/100», «4/5». */
    val score: String? = null,
    val quote: String? = null,
    val critic: String? = null,
    val publication: String? = null,
) {
    val url: String get() = wikipediaArticleUrl(edition, article)
}

/** The pure part (JVM-tested): which sections hold the critics, and what their wikitext says. */
object WikipediaCriticReception {
    /** A quote longer than this is cut at a word and ends in «…». */
    const val MAX_QUOTE_CHARS = 280

    /**
     * Raised whenever what the parser picks changes, so a card stored by an older parser is looked up again (row 1040 review).
     * 1: the first card. 2: critics' sentences only (no titles, no interviews), the quoted outlet's own score, critical sections only.
     * 3: each quote tied to its own clause and reference, stray inch marks, outlets matched exactly.
     */
    const val PARSER_VERSION = 3

    /** What the reception said: a score, a quote (with its critic and publication), or both. */
    data class Parsed(
        val scoreSource: String? = null,
        val score: String? = null,
        val quote: String? = null,
        val critic: String? = null,
        val publication: String? = null,
    )

    /** What the rest of the page says: the album's artist (whose own words are never a critic's) and titles (never a quote). */
    class Context(val artist: String? = null, titles: Collection<String> = emptyList()) {
        val titleKeys: Set<String> = titles.flatMap { titleKeys(it) }.toSet()
    }

    /** One whole article: its critical reception ([receptionText]) read with the page's artist, album and track titles. */
    fun parsePage(page: String, albumTitle: String?, artist: String?): Parsed? {
        val reception = receptionText(page) ?: return null
        return parse(reception, Context(artist, listOfNotNull(albumTitle) + pageTitles(page)), page)
    }

    // ── Sections ────────────────────────────────────────────────────────────────────────────────────────────────────

    enum class SectionKind { CRITICAL, GENERAL, EXCLUDED, OTHER }

    private val CRITICAL_STARTS = listOf(
        "critical", "reviews", "recepcion critica", "recepcion de la critica", "recepcion por parte de la critica", "respuesta critica",
        "respuesta de la critica", "comentarios de la critica", "critica", "resenas", "recibimiento critico", "acogida critica",
    )
    private val GENERAL_STARTS = listOf("reception", "recepcion", "recibimiento", "acogida", "respuesta")
    private val NEVER_CRITICS = listOf("controvers", "polemica", "escandalo")
    private val NOT_CRITICS = listOf(
        "commercial", "comercial", "chart", "listas", "ventas", "sales", "accolade", "reconocimiento", "premio", "award", "year-end",
        "fin de ano", "ranking", "posicionamiento",
    )

    /**
     * What a heading holds: the critics («Critical reception», «Recepción crítica», «Comentarios de la crítica», «Crítica»…), a
     * general reception («Reception», «Recepción»), something to leave out (commercial, charts, awards, controversies — «Recepción
     * comercial», «Críticas y controversias»), or anything else.
     */
    fun sectionKind(heading: String): SectionKind {
        val name = fold(plain(heading))
        val critical = CRITICAL_STARTS.any { name.startsWith(it) }
        return when {
            NEVER_CRITICS.any { it in name } -> SectionKind.EXCLUDED
            critical -> SectionKind.CRITICAL
            NOT_CRITICS.any { it in name } -> SectionKind.EXCLUDED
            GENERAL_STARTS.any { name.startsWith(it) } -> SectionKind.GENERAL
            else -> SectionKind.OTHER
        }
    }

    private val HEADING = Regex("(?m)^(={2,6})[ \\t]*(.+?)[ \\t]*\\1[ \\t]*$")

    /**
     * The article's text about the critics: every critical section (with its sub-sections, but never a commercial, chart, award or
     * controversy one) first, then the opening text of a general «Reception» (where the ratings box usually sits); null without any.
     */
    fun receptionText(page: String): String? {
        val text = page.replace(COMMENT, "")
        val headings = HEADING.findAll(text).toList()
        val critical = StringBuilder()
        val general = StringBuilder()
        val open = ArrayList<Pair<Int, SectionKind>>()
        headings.forEachIndexed { i, heading ->
            val level = heading.groupValues[1].length
            while (open.isNotEmpty() && open.last().first >= level) open.removeAt(open.size - 1)
            val kind = sectionKind(heading.groupValues[2])
            val body = text.substring(heading.range.last + 1, headings.getOrNull(i + 1)?.range?.first ?: text.length)
            when {
                kind == SectionKind.EXCLUDED || open.any { it.second == SectionKind.EXCLUDED } -> Unit
                kind == SectionKind.CRITICAL || open.any { it.second == SectionKind.CRITICAL } -> critical.append(body).append('\n')
                kind == SectionKind.GENERAL -> general.append(body).append('\n')
            }
            open.add(level to kind)
        }
        return (critical.toString() + general.toString()).trim().ifEmpty { null }
    }

    private val TRACK_LISTS = listOf("track listing", "tracklist", "lista de canciones", "listado de canciones")
    private val TRACK_TITLE = Regex("(?:title|t[ií]tulo)\\d+")
    private val INFOBOX_TITLE = setOf("name", "nombre", "title", "título", "titulo")

    /** The album's and its tracks' titles the page itself lists (infobox, track listings). */
    private fun pageTitles(page: String): List<String> {
        val text = page.replace(COMMENT, "")
        return templates(text).filter { (name, _) ->
            TRACK_LISTS.any { name.startsWith(it) } || name.startsWith("infobox") || name.startsWith("ficha de")
        }.flatMap { (name, range) ->
            val p = params(text.substring(range))
            when {
                TRACK_LISTS.any { name.startsWith(it) } -> p.filterKeys { TRACK_TITLE.matches(it) }.values.toList()
                name.startsWith("infobox") || name.startsWith("ficha de") -> p.filterKeys { it in INFOBOX_TITLE }.values.toList()
                else -> emptyList()
            }
        }.map { plain(it) }.filter { it.isNotBlank() }
    }

    // ── Parsing ─────────────────────────────────────────────────────────────────────────────────────────────────────

    private val RATINGS_TEMPLATES = setOf("music ratings", "album ratings", "album reviews", "professional ratings", "calificaciones profesionales")
    private val AGGREGATES = listOf("mc" to "Metacritic", "aoty" to "Album of the Year")

    /**
     * The quote and the score of a reception's wikitext ([page]: the whole article, for references named elsewhere and a ratings box
     * outside the section). The score is the quoted publication's own when the ratings box lists it, else the aggregate; never another
     * outlet's number next to the quote.
     */
    fun parse(reception: String, context: Context = Context(), page: String = reception): Parsed? {
        val text = reception.replace(COMMENT, "")
        val whole = page.replace(COMMENT, "")
        val named = HashMap<String, String>()
        REF.findAll(whole + "\n" + text).forEach { match ->
            val name = refName(match.groupValues[1])
            val content = match.groupValues[2]
            if (name != null && content.isNotBlank()) named.putIfAbsent(name, content)
        }
        val box = ratingsBox(text)
        val ratings = (box?.let { params(text.substring(it)) } ?: ratingsBox(whole)?.let { params(whole.substring(it)) }).orEmpty()
        val prose = if (box != null) text.removeRange(box) else text
        val quote = firstCriticQuote(prose, named, context)
        val score = quote?.let { outletScore(ratings, it.publication) } ?: aggregateScore(ratings)
        if (score == null && quote == null) return null
        return Parsed(score?.first, score?.second, quote?.text, quote?.critic, quote?.publication)
    }

    private fun ratingsBox(text: String): IntRange? = templates(text).firstOrNull { (name, _) -> name in RATINGS_TEMPLATES }?.second

    // ── Ratings box ─────────────────────────────────────────────────────────────────────────────────────────────────

    private fun aggregateScore(params: Map<String, String>): Pair<String, String>? {
        for ((key, label) in AGGREGATES) {
            params[key]?.let { score(it) }?.let { return label to it }
        }
        return null
    }

    /** The score the ratings box gives [publication] (its name as the box writes it, and the score); null when it is not listed. */
    private fun outletScore(params: Map<String, String>, publication: String): Pair<String, String>? {
        params.keys.mapNotNull { REV_KEY.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }.sorted().forEach { n ->
            val source = params["rev$n"]?.let { plain(it) }?.takeIf { it.isNotBlank() } ?: return@forEach
            if (!sameOutlet(source, publication)) return@forEach
            params["rev${n}score"]?.let { score(it) }?.let { return source to it }
        }
        return null
    }

    /** The words a publication's name may end in and still be the same one («Pitchfork Media», «Paste Magazine», «X.com»). */
    private val OUTLET_SUFFIXES = listOf("magazine", "media", "online", "website", "com")

    private fun outletKey(name: String): String {
        val key = fold(plain(name).replace(Regex("\\([^)]*\\)"), "")).removePrefix("the ").filter { it.isLetterOrDigit() }
        val suffix = OUTLET_SUFFIXES.firstOrNull { key.endsWith(it) && key.length > it.length + 1 } ?: return key
        return key.removeSuffix(suffix)
    }

    /** The same publication: equal names once «The», accents, spaces and a known suffix are set aside (Spin is not Spinner). */
    private fun sameOutlet(a: String, b: String): Boolean {
        val x = outletKey(a)
        return x.isNotEmpty() && x == outletKey(b)
    }

    /** «{{Rating|4|5}}» or «4.25/5» (refs and comments aside) as «4/5»; null for a letter grade or anything else. */
    private fun score(raw: String): String? {
        val value = raw.replace(REF, "").replace(COMMENT, "").trim()
        val match = RATING_TEMPLATE.find(value)?.takeIf { value.startsWith("{{") } ?: PLAIN_SCORE.find(value) ?: return null
        val (x, y) = match.destructured
        val got = x.replace(',', '.').toDoubleOrNull() ?: return null
        val of = y.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        if (got > of) return null
        return "$x/$y"
    }

    // ── The quote ───────────────────────────────────────────────────────────────────────────────────────────────────

    private class Quote(val text: String, val critic: String, val publication: String)

    /**
     * The first quoted critic's sentence («"…"», “…”, «…») of the prose, every quote tried in order. Its reference is its own: the
     * first after it, or with references stacked after several quotes the k-th for the k-th quote (a different count: skipped). That
     * reference names an author whose surname is in the clause that introduces the quote (since the sentence, the last reference or
     * the previous quote that is not a title began) and a publication. It is not a title (of the page's tracks or album, after «the
     * song», «praised»…, or a quoted link), not the artist speaking or an interview, and a sentence (four words or more, no markup).
     * A paragraph with an unpaired straight quote («12" vinyl») has its straight quotes ignored.
     */
    private fun firstCriticQuote(prose: String, named: Map<String, String>, context: Context): Quote? {
        val refs = ArrayList<String?>()
        val marked = REF.replace(prose) { match ->
            refs.add(match.groupValues[2].ifBlank { null } ?: refName(match.groupValues[1])?.let { named[it] })
            "\u0001${refs.size - 1}\u0002"
        }
        val unlinkedTitles = QUOTED_LINK.replace(marked.replace(FILE_LINK, "")) { (it.groups[1] ?: it.groups[2])!!.value }
        val clean = plain(INCH_MARK.replace(unlinkedTitles, "$1\u2033$2"), keepMarkers = true)
        for (line in clean.split('\n')) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed[0] in "|!=*#:;{") continue
            val paragraph = if (trimmed.count { it == '"' } % 2 == 0) trimmed else trimmed.replace('"', '\u2033')
            val quotes = QUOTE.findAll(paragraph).toList()
            var clauseStart = 0
            quotes.forEachIndexed { k, match ->
                val start = match.range.first
                val end = match.range.last + 1
                val body = match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value ?: return@forEachIndexed
                val from = maxOf(
                    clauseStart,
                    SENTENCE_END.findAll(paragraph.substring(0, start)).lastOrNull()?.range?.last?.plus(1) ?: 0,
                    MARKER.findAll(paragraph.substring(0, start)).lastOrNull()?.range?.last?.plus(1) ?: 0,
                )
                val lead = paragraph.substring(from, start)
                val text = body.replace(MARKER, "").replace(Regex("\\s+"), " ").trim().trimEnd(',', ';', ':')
                val title = isTitle(text, lead, context)
                if (!title) clauseStart = end
                if (title || !looksQuoted(body)) return@forEachIndexed
                val cite = ownReference(paragraph, quotes, k)?.let { refs.getOrNull(it) }?.let { cite(it) } ?: return@forEachIndexed
                if (!lead.contains(cite.surname)) return@forEachIndexed
                if (text.length < MIN_QUOTE_CHARS || text.split(' ').size < MIN_QUOTE_WORDS) return@forEachIndexed
                if (LEFTOVER_MARKUP.containsMatchIn(text)) return@forEachIndexed
                if (notTheCritic(lead, cite, context)) return@forEachIndexed
                return Quote(shorten(text), cite.name, cite.publication)
            }
        }
        return null
    }

    /**
     * A quote's own words, not narration caught between two unrelated quote marks («", writing that the album is "»); a quote may
     * open on an ellipsis («"... para Rosalía…"»).
     */
    private fun looksQuoted(body: String): Boolean =
        body.isNotEmpty() && !body.first().isWhitespace() && body.first() !in ",;:!?)]" &&
            (body.first() != '.' || body.startsWith("...")) && !body.last().isWhitespace() && body.last() !in "(["

    /**
     * The index (in the prose's references) of quote [k]'s own reference: the references right after it, one of them for every
     * quote since the previous reference, or a single one for all of them; null when they cannot be paired.
     */
    private fun ownReference(paragraph: String, quotes: List<MatchResult>, k: Int): Int? {
        val first = MARKER.find(paragraph, quotes[k].range.last + 1) ?: return null
        val stack = arrayListOf(first)
        while (true) {
            val next = MARKER.find(paragraph, stack.last().range.last + 1) ?: break
            if (paragraph.substring(stack.last().range.last + 1, next.range.first).isNotBlank()) break
            stack.add(next)
        }
        if (stack.size == 1) return first.groupValues[1].toIntOrNull()
        val since = MARKER.findAll(paragraph.substring(0, first.range.first)).lastOrNull()?.range?.last?.plus(1) ?: 0
        val served = quotes.filter { it.range.first >= since && it.range.last < first.range.first }
        if (served.size != stack.size) return null
        // A reference inside quote k leaves it out of the quotes served (row 1040 re-review: this crashed the page).
        val at = served.indexOf(quotes[k]).takeIf { it >= 0 } ?: return null
        return stack[at].groupValues[1].toIntOrNull()
    }

    private const val MIN_QUOTE_CHARS = 20
    private const val MIN_QUOTE_WORDS = 4

    private val TITLE_CUES = setOf(
        "praised", "praising", "single", "singles", "song", "songs", "track", "tracks", "titled", "entitled", "named", "called", "highlighted",
        "highlighting", "opener", "closer", "ballad", "cut", "interlude", "on", "sencillo", "sencillos", "cancion", "canciones", "tema", "temas",
        "titulado", "titulada", "titulados", "tituladas", "llamado", "llamada", "elogio", "destaco", "balada", "en",
    )
    private val SMALL_WORDS = setOf("a", "an", "and", "as", "at", "by", "for", "from", "in", "of", "on", "or", "the", "to", "with")

    /** A song or album title, not a critic's words: one the page lists, one introduced as a title, or a Title Case phrase. */
    private fun isTitle(quote: String, lead: String, context: Context): Boolean {
        if (titleKeys(quote).any { it in context.titleKeys }) return true
        val cue = fold(lead).trimEnd().split(Regex("[^\\p{L}]+")).lastOrNull { it.isNotEmpty() }
        if (cue != null && cue in TITLE_CUES && lead.trimEnd().lastOrNull()?.isLetter() == true) return true
        val words = quote.split(' ').filter { word -> word.any { it.isLetter() } }
        val significant = words.filter { it.lowercase(Locale.ROOT).trim('(', ')', ',', '.') !in SMALL_WORDS }
        return significant.isNotEmpty() && significant.all { word -> word.first { it.isLetter() }.isUpperCase() }
    }

    private val INTERVIEW = Regex("interview|entrevista", RegexOption.IGNORE_CASE)
    private const val SPEECH_VERBS =
        "said|says|told|tells|stated|states|explained|explains|added|recalled|commented|remarked|dijo|declaró|declaro|afirmó|afirmo|" +
            "explicó|explico|comentó|comento|contó|conto|señaló|senalo|aseguró|aseguro"

    /** The words are the artist's (in an interview, «Swift said», «according to Swift») or the reference is the artist's own. */
    private fun notTheCritic(lead: String, cite: Cite, context: Context): Boolean {
        if (INTERVIEW.containsMatchIn(lead)) return true
        val artist = context.artist?.trim()?.takeIf { it.length >= 2 } ?: return false
        val names = listOfNotNull(artist, artist.split(' ').lastOrNull()?.takeIf { it.length >= 3 && it != artist }).map { Regex.escape(it) }
        if (names.any { Regex("(?<!\\p{L})$it(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(cite.name) }) return true
        return names.any { name ->
            Regex("(?<!\\p{L})$name(?!\\p{L})(?:\\s+\\S+){0,2}?\\s+(?:$SPEECH_VERBS)(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(lead) ||
                Regex("(?:according to|según|segun)\\s+$name(?!\\p{L})", RegexOption.IGNORE_CASE).containsMatchIn(lead)
        }
    }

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
    /** «12" vinyl», «7" single»: an inch mark, not a quote. */
    private val INCH_MARK = Regex(
        "(\\d)\"(\\s*-?\\s*(?:inch|vinyl|single|singles|record|records|lp|ep|disc|discs|picture|box|acetate|flexi))",
        RegexOption.IGNORE_CASE,
    )
    private val QUOTE = Regex("\"([^\"\\n]+)\"|“([^”\\n]+)”|«([^»\\n]+)»")
    /** A quote that opens on a link («"[[Style (Taylor Swift song)|Style]] (Taylor's Version)"») is a title: its quotes go. */
    private val QUOTED_LINK = Regex("\"(\\[\\[[^\"\\n]*)\"|“(\\[\\[[^”\\n]*)”")
    private val MARKER = Regex("\u0001(\\d+)\u0002")
    private val SENTENCE_END = Regex("[.!?]\\s")
    private val LEFTOVER_MARKUP = Regex("\\{\\{|\\}\\}|\\[\\[|\\]\\]|[<>]")
    private val FILE_LINK = Regex("\\[\\[\\s*(?:File|Image|Archivo|Imagen)\\s*:[^\\[\\]]*(?:\\[\\[[^\\]]*\\]\\][^\\[\\]]*)*\\]\\]", RegexOption.IGNORE_CASE)

    private fun refName(attributes: String): String? =
        REF_NAME.find(attributes)?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.trim()

    /** Lower case without accents («Recepción crítica» → «recepcion critica»). */
    private fun fold(s: String): String =
        Normalizer.normalize(s.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").trim()

    /** A title as compared: folded, letters and digits; also without its parentheses («Style (Taylor's Version)» → «style»). */
    private fun titleKeys(title: String): List<String> {
        fun key(s: String) = fold(s).replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        return listOf(key(title), key(title.replace(Regex("\\([^)]*\\)|\\[[^\\]]*\\]"), ""))).filter { it.isNotEmpty() }.distinct()
    }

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
    private val NAMED_ARGUMENT = Regex("^\\s*[\\p{L}\\p{N} _-]+\\s*=")

    /** Inline templates whose words are written as they stand (one argument, or a word split in parts): kept, joined. */
    private val JOINED_TEMPLATES = setOf("sic", "not a typo", "notatypo", "proper name", "as written", "typo")
    /** Inline templates that show their first argument. */
    private val FIRST_ARGUMENT_TEMPLATES = setOf(
        "nowrap", "nobr", "small", "big", "nobold", "noitalic", "em", "strong", "smallcaps", "abbr", "linktext", "tooltip", "ill",
        "interlanguage link", "citation needed span",
    )
    /** Footnotes, citations and maintenance tags: never words of the sentence. */
    private val DROPPED_TEMPLATES = setOf(
        "efn", "efn-ua", "efn-lr", "efn-lg", "refn", "sfn", "sfnp", "sfnm", "harv", "harvp", "harvnb", "r", "rp", "ref label", "note label",
        "cn", "citation needed", "fact", "clarify", "dubious", "when", "who", "which", "by whom", "according to whom", "page needed", "vague",
        "better source needed", "failed verification", "verify source", "update needed", "anchor", "nota", "cita requerida", "cr", "rating",
    )

    private val ENTITIES = mapOf(
        "quot" to "\"", "apos" to "'", "amp" to "&", "nbsp" to " ", "lt" to "<", "gt" to ">", "ndash" to "–", "mdash" to "—",
        "hellip" to "…", "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "laquo" to "«", "raquo" to "»", "minus" to "−",
    )
    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z]+);")

    private fun decodeEntities(s: String): String = ENTITY.replace(s) { match ->
        val code = match.groupValues[1]
        when {
            code.startsWith("#x") || code.startsWith("#X") -> code.substring(2).toIntOrNull(16)?.let { String(Character.toChars(it)) }
            code.startsWith("#") -> code.substring(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) }?.let { String(Character.toChars(it)) }
            else -> ENTITIES[code.lowercase(Locale.ROOT)]
        } ?: match.value
    }

    /**
     * Readable text of a piece of wikitext: links as their words, inline templates as the words they show (an unknown one as its
     * last positional argument, a footnote or tag as nothing), HTML entities decoded, no markup.
     */
    fun plain(wikitext: String, keepMarkers: Boolean = false): String {
        var s = wikitext.replace(COMMENT, "")
        if (!keepMarkers) s = s.replace(REF, "")
        s = s.replace(Regex("\\[\\[[^\\]|]*\\|([^\\]]*)\\]\\]"), "$1")
            .replace(Regex("\\[\\[([^\\]]*)\\]\\]"), "$1")
        while (true) {
            val next = INLINE_TEMPLATE.replace(s) { match ->
                val parts = match.groupValues[1].split('|')
                val name = parts[0].trim().replace('_', ' ').lowercase(Locale.ROOT)
                val positional = parts.drop(1).filterNot { NAMED_ARGUMENT.containsMatchIn(it) }.map { it.trim() }
                when {
                    name == "'s" -> "'s"
                    name == "'" -> "'"
                    name == "!" -> "|"
                    name in setOf("esd", "nbsp", "sp") -> " "
                    name in setOf("snd", "spaced ndash") -> " – "
                    name == "ndash" -> "–"
                    name == "mdash" -> "—"
                    name in DROPPED_TEMPLATES || name.startsWith("efn") || name.startsWith("sfn") -> ""
                    name in JOINED_TEMPLATES -> positional.joinToString("")
                    name in FIRST_ARGUMENT_TEMPLATES -> positional.firstOrNull().orEmpty()
                    else -> positional.lastOrNull().orEmpty()
                }
            }
            if (next == s) break
            s = next
        }
        s = s.replace(Regex("\\[https?://[^\\s\\]]+\\s+([^\\]]*)\\]"), "$1")
            .replace(Regex("\\[https?://[^\\]]*\\]"), "")
            .replace("'''", "")
            .replace("''", "")
            .replace(Regex("<[^>]+>"), "")
        s = decodeEntities(s).replace('\u00A0', ' ').replace(Regex("[ \\t]+"), " ")
        return s.trim()
    }
}

/**
 * What the album page remembers of its «Lo que dijo la crítica» lookup (a small side record per album id): the app language it was
 * looked up for ([checkedFor]), the day ([checkedDay], epoch days), what it found ([review], null: nothing) and which parser read it
 * ([parserVersion]; a record from before the version was kept reads as 1).
 */
data class AlbumCriticMemo(
    val checkedFor: String,
    val checkedDay: Long,
    val review: AlbumCriticReview?,
    val parserVersion: Int = WikipediaCriticReception.PARSER_VERSION,
) {
    fun encode(): String = listOf(
        checkedFor, checkedDay.toString(), review?.edition, review?.article, review?.scoreSource, review?.score, review?.quote,
        review?.critic, review?.publication, parserVersion.toString(),
    ).joinToString("\t") { escape(it.orEmpty()) }

    companion object {
        /** An album the article had nothing for is asked again after this many days, like «Acerca de» (row 1040). */
        const val NOTHING_FOUND_RECHECK_DAYS = AlbumDescriptionMemo.NOTHING_FOUND_RECHECK_DAYS

        /** A card found is read again after this many days: articles gain and lose reviews (row 1040 review). */
        const val FOUND_RECHECK_DAYS = 90L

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
            if (parts.size !in 9..10 || parts[0].isEmpty()) return null
            val day = parts[1].toLongOrNull() ?: return null
            val version = if (parts.size == 10) parts[9].toIntOrNull() ?: return null else 1
            fun at(i: Int) = parts[i].ifEmpty { null }
            val review = if (parts[2].isNotEmpty() && parts[3].isNotEmpty()) {
                AlbumCriticReview(parts[2], parts[3], at(4), at(5), at(6), at(7), at(8))
            } else {
                null
            }
            return AlbumCriticMemo(parts[0], day, review, version)
        }

        /** The card to show from a record: only one the current parser read (an older one may quote a title). */
        fun shown(memo: AlbumCriticMemo?): AlbumCriticReview? =
            memo?.takeIf { it.parserVersion == WikipediaCriticReception.PARSER_VERSION }?.review

        /**
         * Whether to read the article again: never read for this app language or by this parser, a card found three months ago or
         * more, or nothing found a month ago or more.
         */
        fun needsLookup(memo: AlbumCriticMemo?, appLanguage: String, today: Long): Boolean {
            if (memo == null || memo.checkedFor != appLanguage || memo.parserVersion != WikipediaCriticReception.PARSER_VERSION) return true
            val days = if (memo.review != null) FOUND_RECHECK_DAYS else NOTHING_FOUND_RECHECK_DAYS
            return today - memo.checkedDay !in 0 until days
        }
    }
}
