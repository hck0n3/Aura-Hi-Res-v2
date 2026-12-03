package iad1tya.echo.music.utils

import iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy
import iad1tya.echo.music.utils.lastfm.LastFM
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.encodeURLQueryComponent
import io.ktor.http.isSuccess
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
 * Wikipedia, then the Last.fm `artist.getInfo` bio. The parsing and the page choice are pure (JVM-tested); [fetch] makes at most three
 * Wikipedia requests per language and one Last.fm request, and the artist's name only travels in those requests, never to a log.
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
    fun acceptSummary(summary: WikiSummary?): String? {
        if (summary == null || summary.type == "disambiguation") return null
        val extract = summary.extract?.trim().orEmpty()
        if (extract.isEmpty()) return null
        if (!isMusicText(summary.description) && !isMusicText(extract)) return null
        return extract
    }

    /** The first search hit whose title (without a «(cantante)»-style qualifier) is the artist's name and whose description is music. */
    fun pickSearchHit(hits: List<WikiHit>, artistName: String): String? {
        val wanted = SpotifyExactImportPolicy.matchKey(artistName)
        if (wanted.isEmpty()) return null
        return hits.firstOrNull { hit ->
            SpotifyExactImportPolicy.matchKey(hit.title.replace(QUALIFIER, "")) == wanted && isMusicText(hit.description)
        }?.key
    }

    private val QUALIFIER = Regex("\\s*\\([^)]*\\)\\s*$")

    /** The `artist.bio` text of a Last.fm `artist.getInfo` answer (the full text, else the summary); null on an error or no bio. */
    fun parseLastFmBio(body: String): String? = runCatching {
        val root = json.parseToJsonElement(body) as? JsonObject ?: return@runCatching null
        if (root["error"] != null) return@runCatching null
        val bio = (root["artist"] as? JsonObject)?.get("bio") as? JsonObject ?: return@runCatching null
        cleanLastFmBio(bio.str("content")) ?: cleanLastFmBio(bio.str("summary"))
    }.getOrNull()

    /**
     * Last.fm's bio without its HTML: the «Read more on Last.fm» link, the closing licence line, tags and entities go; paragraphs stay.
     * Null when nothing readable is left (Last.fm sends only the link for an artist it has no bio for).
     */
    fun cleanLastFmBio(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val text = raw
            .replace(Regex("(?is)<a\\b[^>]*>.*?</a>\\.?"), " ")
            .replace(Regex("(?i)User-contributed text is available under the Creative Commons By-SA License;?\\s*additional terms may apply\\.?"), " ")
            .let(::stripTags)
            .lines()
            .joinToString("\n") { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
        return text.takeIf { it.any(Char::isLetter) }
    }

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
     * The bio for [artistName]: Wikipedia in [languageTag]'s language, then English Wikipedia, then Last.fm (in the same language).
     * Null when no source has one or the network failed. Never throws.
     */
    suspend fun fetch(artistName: String, languageTag: String?): String? {
        val name = artistName.trim()
        if (name.isEmpty()) return null
        val language = wikiLanguage(languageTag)
        for (edition in listOf(language, "en").distinct()) {
            fromWikipedia(name, edition)?.let { return it }
        }
        return LastFM.getArtistInfoBody(name, language)?.let(::parseLastFmBio)
    }

    private suspend fun fromWikipedia(name: String, edition: String): String? {
        val base = "https://$edition.wikipedia.org"
        acceptSummary(summary(base, name))?.let { return it }
        val hits = get("$base/w/rest.php/v1/search/page", mapOf("q" to name, "limit" to "5"))?.let(::parseSearch).orEmpty()
        val key = pickSearchHit(hits, name) ?: return null
        if (key == name.replace(' ', '_')) return null
        return acceptSummary(summary(base, key))
    }

    private suspend fun summary(base: String, title: String): WikiSummary? =
        get("$base/api/rest_v1/page/summary/${title.replace(' ', '_').encodeURLQueryComponent()}")?.let(::parseSummary)

    private suspend fun get(url: String, query: Map<String, String> = emptyMap()): String? = runCatching {
        val response = client.get(url) {
            header("User-Agent", USER_AGENT)
            query.forEach { (key, value) -> parameter(key, value) }
        }
        if (response.status.isSuccess()) response.bodyAsText() else null
    }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
