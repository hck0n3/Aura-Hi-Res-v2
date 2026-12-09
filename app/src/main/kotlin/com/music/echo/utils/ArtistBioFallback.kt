package iad1tya.echo.music.utils

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.ArtistPage
import iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.text.Normalizer
import java.util.Locale

/**
 * Owner 2026-12-03: «La información del artista, su biografía, no siempre aparece; me gustaría que eso lo jalara de la web cuando no
 * la encuentre». The artist page's «Acerca de» text when YouTube Music sends none: Wikipedia in the user's language, then English
 * Wikipedia. The parsing and the page choice are pure (JVM-tested); [fetch] makes at most three Wikipedia requests per language, and
 * the artist's name only travels in those requests, never to a log.
 */
object ArtistBioFallback {
    private const val USER_AGENT = "AuraHiRes (https://github.com/hck0n3)"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                requestTimeoutMillis = 15_000
                socketTimeoutMillis = 15_000
            }
            expectSuccess = false
        }
    }

    data class WikiSummary(val type: String?, val title: String?, val description: String?, val extract: String?)

    data class WikiHit(val key: String, val title: String, val description: String?)

    /** Words that say a Wikipedia page is about a music act (English, Spanish, Portuguese, French, German, Italian), accent-free. */
    private val MUSIC_WORDS = Regex(
        "\\b(singer|songwriter|band|musician|rapper|composer|duo|trio|dj|vocalist|guitarist|pianist|orchestra|choir|" +
            "music group|musical group|record producer|worship|gospel|" +
            "cantante|cantautor|cantautora|banda|grupo musical|agrupacion musical|musico|musica cristiana|rapero|rapera|compositor|compositora|" +
            "orquesta|coro|dueto|interprete|alabanza|adoracion|" +
            "cantor|cantora|grupo|" +
            "chanteur|chanteuse|groupe|musicien|musicienne|" +
            "sanger|sangerin|musiker|" +
            "cantautrice|musicista|gruppo)\\b",
    )

    private fun fold(text: String): String =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")

    /** True when [text] (a Wikipedia short description or intro) is about a singer, band or other music act. */
    fun isMusicText(text: String?): Boolean = !text.isNullOrBlank() && MUSIC_WORDS.containsMatchIn(fold(text))

    /** A short description that names a music genre, not an act (measured 2026-12-09: en «Funky» redirects to «Funk», «Music genre»). */
    private val GENRE_WORDS = Regex(
        "\\b(genero musical|genero de musica|music genre|genre of music|genre musical|estilo musical|subgenero|musikgenre|genere musicale)\\b",
    )

    /** What a disambiguation page says of itself, in its intro (measured: «puede referirse a:») or its short description. */
    private val REFERS_TO = Regex("\\b(may|can|might) (also )?refer to\\b|\\bpuede(n)? (referirse|hacer referencia) a\\b")
    private val DISAMBIGUATION_DESCRIPTION = Regex("desambiguacion|disambiguation")

    /** Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): a page that lists other pages is never a bio, whatever its type. */
    fun isDisambiguation(summary: WikiSummary): Boolean =
        summary.type == "disambiguation" ||
            REFERS_TO.containsMatchIn(fold(summary.extract.orEmpty())) ||
            DISAMBIGUATION_DESCRIPTION.containsMatchIn(fold(summary.description.orEmpty()))

    /** YouTube Music sent the artist a bio with something to read (an empty or blank one is none: the web one is looked for). */
    fun hasOwnBio(page: ArtistPage): Boolean =
        page.descriptionRuns?.any { it.text.isNotBlank() } == true || !page.description.isNullOrBlank()

    /**
     * What the artist page itself names besides the artist: its songs' and records' titles and the other artists on it (guests, «Fans
     * también escuchan»). A Wikipedia page found under a music title («Lead (banda)») is taken only when it names one of them — measured
     * 2026-12-09: es.wikipedia's «Lead (banda)» is a Japanese hip-hop group, YouTube Music's «Lead» the worship group with Marcos Brunet.
     */
    fun evidenceOf(page: ArtistPage): List<String> {
        val own = fold(page.artist.title.trim())
        val out = LinkedHashSet<String>()
        for (item in page.sections.flatMap { it.items }) {
            when (item) {
                is SongItem -> {
                    out += item.title
                    item.artists.forEach { out += it.name }
                }
                is AlbumItem -> {
                    out += item.title
                    item.artists.orEmpty().forEach { out += it.name }
                }
                is ArtistItem -> out += item.title
                else -> Unit
            }
        }
        return out.map { fold(it.trim()) }.filter { it.length >= EVIDENCE_MIN_CHARS && it != own }.distinct()
    }

    /** Shorter names and titles («Yo», «Él») are too common in any text to tell one artist from another. */
    private const val EVIDENCE_MIN_CHARS = 4

    /** True when [text] names one of [evidence] ([evidenceOf]) as whole words. */
    fun namesAny(text: String?, evidence: List<String>): Boolean {
        val folded = fold(text ?: return false)
        return evidence.any { Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(it) + "(?![\\p{L}\\p{N}])").containsMatchIn(folded) }
    }

    /** A text worth showing as [artistName]'s bio: it has letters and is more than the name itself. */
    fun isReadableBio(text: String?, artistName: String): Boolean {
        val trimmed = text?.trim().orEmpty()
        if (trimmed.none(Char::isLetter)) return false
        return SpotifyExactImportPolicy.matchKey(trimmed) != SpotifyExactImportPolicy.matchKey(artistName)
    }

    /** The Wikipedia language edition for an app language tag («es-419» → «es»); the old ISO codes Java still returns are mapped. */
    fun wikiLanguage(languageTag: String?): String {
        val language = runCatching { Locale.forLanguageTag(languageTag.orEmpty()).language }.getOrNull().orEmpty().lowercase(Locale.ROOT)
        val mapped = when (language) {
            "iw" -> "he"
            "in" -> "id"
            "ji" -> "yi"
            else -> language
        }
        return mapped.takeIf { it.matches(Regex("[a-z]{2,3}")) } ?: "en"
    }

    /** A REST `page/summary` answer; null when it does not parse. */
    fun parseSummary(body: String): WikiSummary? = runCatching {
        val o = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
        WikiSummary(o.str("type"), o.str("title"), o.str("description"), o.str("extract"))
    }.getOrNull()

    /** The pages of a REST `search/page` answer; empty when it does not parse. */
    fun parseSearch(body: String): List<WikiHit> = runCatching {
        val pages = (json.parseToJsonElement(body) as? JsonObject)?.get("pages") as? JsonArray ?: return@runCatching emptyList()
        pages.mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val key = o.str("key")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            WikiHit(key = key, title = o.str("title").orEmpty(), description = o.str("description") ?: o.str("excerpt")?.let(::stripTags))
        }
    }.getOrDefault(emptyList())

    /**
     * The intro of [summary] when it is an article (never a disambiguation page) about a music act; null otherwise. The music check is
     * what keeps a same-named politician, place or film out of the artist page.
     */
    fun acceptSummary(summary: WikiSummary?, artistName: String = ""): String? {
        if (summary == null || isDisambiguation(summary)) return null
        val extract = summary.extract?.trim().orEmpty()
        if (extract.isEmpty() || !isReadableBio(extract, artistName)) return null
        if (GENRE_WORDS.containsMatchIn(fold(summary.description.orEmpty()))) return null
        if (!isMusicText(summary.description) && !isMusicText(extract)) return null
        return extract
    }

    /**
     * The pages of an action-API `query` answer (`formatversion=2`, `prop=extracts|description|pageprops`) for [titles], in that order:
     * each title followed through Wikipedia's normalisation and redirects; a missing page is left out. Empty when it does not parse.
     */
    fun parseQueryPages(body: String, titles: List<String>): List<WikiSummary> = runCatching {
        val query = (json.parseToJsonElement(body) as? JsonObject)?.get("query") as? JsonObject ?: return@runCatching emptyList()
        fun moves(key: String): Map<String, String> = (query[key] as? JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            val from = o.str("from") ?: return@mapNotNull null
            val to = o.str("to") ?: return@mapNotNull null
            from to to
        }.toMap()
        val normalized = moves("normalized")
        val redirects = moves("redirects")
        val pages = (query["pages"] as? JsonArray).orEmpty().mapNotNull { element ->
            val o = element as? JsonObject ?: return@mapNotNull null
            if (o["missing"] != null || o["invalid"] != null) return@mapNotNull null
            val title = o.str("title") ?: return@mapNotNull null
            val disambiguation = (o["pageprops"] as? JsonObject)?.containsKey("disambiguation") == true
            title to WikiSummary(if (disambiguation) "disambiguation" else "standard", title, o.str("description"), o.str("extract"))
        }.toMap()
        titles.mapNotNull { requested ->
            val title = normalized[requested] ?: requested
            pages[redirects[title] ?: title]
        }
    }.getOrDefault(emptyList())

    /** The first search hit whose title (without a «(cantante)»-style qualifier) is the artist's name and whose description is music. */
    fun pickSearchHit(hits: List<WikiHit>, artistName: String): String? {
        val wanted = SpotifyExactImportPolicy.matchKey(artistName)
        if (wanted.isEmpty()) return null
        return hits.firstOrNull { hit ->
            SpotifyExactImportPolicy.matchKey(hit.title.replace(QUALIFIER, "")) == wanted && isMusicText(hit.description)
        }?.key
    }

    private val QUALIFIER = Regex("\\s*\\([^)]*\\)\\s*$")

    private fun stripTags(text: String): String =
        text.replace(Regex("<[^>]+>"), "")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")

    /**
     * Owner 2026-12-03, round 2: «agrega la información de Spotify del artista cuando no encuentres resultados». Spotify's biography
     * without its HTML: its `<a>` links keep their text (artist and label names), tags and entities go, paragraphs stay. Null when
     * nothing readable is left.
     */
    fun cleanSpotifyBio(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = stripTags(raw.replace("\r", ""))
            .lines()
            .joinToString("\n") { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return text.takeIf { it.any(Char::isLetter) }
    }

    /** Where a fallback bio comes from: the «Acerca de» block names it under the text (attribution, CC BY-SA). */
    enum class Source { WIKIPEDIA, SPOTIFY, APPLE_MUSIC }

    /** [language]: the one [text] is written in (Wikipedia's edition, Apple's page); null when the source does not say (Spotify). */
    @kotlinx.serialization.Serializable
    data class Bio(val text: String, val source: Source, val language: String? = null)

    /**
     * What [fetch] found: [bio] when a source had one. Without one, [failed] tells a request that went unanswered (no network, a 429, a
     * 5xx: ask again on a later visit) from every source answering that it has none (worth remembering for the session).
     */
    data class Outcome(val bio: Bio?, val failed: Boolean)

    /** Apple Music bios the artist pages read this session, by artist name ([SpotifyExactImportPolicy.matchKey]); bounded. */
    private val knownAppleBios = BoundedLru<String, Bio>(64)

    /** Review fix: an artist page's Apple bio, for the other places that show the same artist's bio ([fetch] without its own). */
    fun rememberAppleBio(artistName: String, bio: Bio) {
        val key = SpotifyExactImportPolicy.matchKey(artistName)
        if (key.isNotEmpty()) knownAppleBios[key] = bio
    }

    /** A request that got no answer; [fetch] asks Wikipedia nothing more after the first one. */
    private class Unanswered : Exception()

    /**
     * The bio for [artistName]: Wikipedia in [languageTag]'s language, then Apple Music's bio in it ([appleBio], only when Apple's page
     * has it in that language), then English Wikipedia ([InfoSourceOrder.artist]). An unanswered Wikipedia request ends Wikipedia's steps
     * ([Outcome.failed]); an unanswered Apple page only skips its step. Cancellation is passed on; nothing else is thrown.
     */
    suspend fun fetch(
        artistName: String,
        languageTag: String?,
        appleBio: (suspend () -> Bio?)? = null,
        evidence: List<String> = emptyList(),
    ): Outcome {
        val name = artistName.trim()
        if (name.isEmpty()) return Outcome(null, failed = false)
        val language = wikiLanguage(languageTag)
        // Review fix: without its own Apple source (the TV panel, the player's card), the Apple bio an artist page read this session.
        val apple = appleBio ?: { knownAppleBios[SpotifyExactImportPolicy.matchKey(name)] }
        // Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): an unanswered Wikipedia request skips Wikipedia's other
        // steps only — the next sources are still asked. A bio found after one is shown but [Outcome.failed] (asked again next visit).
        var unanswered = false
        for (step in InfoSourceOrder.artist(language)) {
            when (step) {
                is InfoSourceOrder.Step.Wikipedia -> {
                    if (unanswered) continue
                    try {
                        fromWikipedia(name, step.edition, evidence)?.let { return Outcome(Bio(it, Source.WIKIPEDIA, step.edition), failed = false) }
                    } catch (e: Unanswered) {
                        unanswered = true
                    }
                }
                is InfoSourceOrder.Step.Apple ->
                    apple()?.takeIf { InfoLanguage.same(it.language, step.language) && isReadableBio(it.text, name) }
                        ?.let { return Outcome(it, failed = unanswered) }
            }
        }
        return Outcome(null, failed = unanswered)
    }

    /**
     * The plain title, then (owner 2026-12-09) the edition's music titles in one request — «Funky» is a jazz style on es.wikipedia and
     * redirects to «Funk» on en.wikipedia; «Funky (rapero)» / «Funky (rapper)» is the artist (measured 2026-12-09) — then the search.
     * A music title is tried only with the page's [evidence], and its page is taken only when it names some of it ([namesAny]).
     */
    private suspend fun fromWikipedia(name: String, edition: String, evidence: List<String>): String? {
        val base = "https://$edition.wikipedia.org"
        acceptSummary(summary(base, name), name)?.let { return it }
        val titles = if (evidence.isEmpty()) emptyList() else InfoSourceOrder.wikipediaArtistTitles(name, edition)
        if (titles.isNotEmpty()) {
            val body = get(
                "$base/w/api.php",
                mapOf(
                    "action" to "query",
                    "format" to "json",
                    "formatversion" to "2",
                    "redirects" to "1",
                    "prop" to "extracts|description|pageprops",
                    "ppprop" to "disambiguation",
                    "exintro" to "1",
                    "explaintext" to "1",
                    "exlimit" to "max",
                    "titles" to titles.joinToString("|"),
                ),
            )
            body?.let { parseQueryPages(it, titles) }.orEmpty()
                .firstNotNullOfOrNull { page -> acceptSummary(page, name)?.takeIf { namesAny("${page.description.orEmpty()} $it", evidence) } }
                ?.let { return it }
        }
        val hits = get("$base/w/rest.php/v1/search/page", mapOf("q" to name, "limit" to "5"))?.let(::parseSearch).orEmpty()
        val key = pickSearchHit(hits, name) ?: return null
        if (key == name.replace(' ', '_')) return null
        return acceptSummary(summary(base, key), name)
    }

    private suspend fun summary(base: String, title: String): WikiSummary? =
        get("$base/api/rest_v1/page/summary/${title.replace(' ', '_').encodeURLQueryComponent()}")?.let(::parseSummary)

    /** The body of a 2xx answer; null for any other answer (404: no such page). Throws [Unanswered] on no answer, a 429 or a 5xx. */
    private suspend fun get(url: String, query: Map<String, String> = emptyMap()): String? = try {
        val response = client.get(url) {
            header("User-Agent", USER_AGENT)
            query.forEach { (key, value) -> parameter(key, value) }
        }
        when {
            response.status.value == 429 || response.status.value >= 500 -> throw Unanswered()
            response.status.isSuccess() -> response.bodyAsText()
            else -> null
        }
    } catch (e: Unanswered) {
        throw e
    } catch (e: CancellationException) {
        currentCoroutineContext().ensureActive()
        throw Unanswered()
    } catch (e: Exception) {
        throw Unanswered()
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
