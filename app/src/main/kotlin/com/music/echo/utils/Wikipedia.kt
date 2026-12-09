package iad1tya.echo.music.utils

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import timber.log.Timber
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.UserAgent



object Wikipedia {
    private val client by lazy {
        HttpClient(OkHttp) {
            install(ContentNegotiation) {
                json(
                    Json {
                        isLenient = true
                        ignoreUnknownKeys = true
                    }
                )
            }
            defaultRequest { url("https://en.wikipedia.org/api/rest_v1/") }
            // Row 1040: Wikimedia's policy asks every client to name itself; the app's name only, nothing about the user.
            install(UserAgent) { agent = "AuraHiRes/2 (Android music player)" }
            expectSuccess = true
        }
    }

    @Serializable
    private data class WikiSummary(val extract: String? = null, val type: String? = null, val title: String? = null)

    // Owner 2026-12-03: the album is looked for in the app's Wikipedia edition first. English keeps its relative request exactly as
    // before; another edition is asked at its own host. A disambiguation page is never an album's text, in any language.
    private suspend fun fetchPageSummary(title: String, edition: String = "en"): String? = pageSummary(title, edition).text

    /**
     * One page summary: its text when the page is an article ([PageLookup.text]), and whether Wikipedia answered at all
     * ([PageLookup.answered]): a 404 or another 4xx is an answer («no such page»); no network, a 429 or a 5xx is not.
     * [article]: the title of the page that answered (after a redirect), for the credit line's link.
     */
    private class PageLookup(val text: String?, val answered: Boolean, val article: String? = null)

    private suspend fun pageSummary(title: String, edition: String): PageLookup {
        var answered = true
        var article: String? = null
        val text = runCatching {
            val path = "page/summary/${title.replace(" ", "_").encodeURLQueryComponent()}"
            val summary = client.get(if (edition == "en") path else "https://$edition.wikipedia.org/api/rest_v1/$path").body<WikiSummary>()
            summary.extract?.takeUnless { summary.type == "disambiguation" }?.also { article = summary.title }
        }.onFailure {
            if (it is ResponseException && it.response.status == HttpStatusCode.NotFound) {
                Timber.d("No Wikipedia summary found for: $title")
            } else if (it !is kotlin.coroutines.cancellation.CancellationException) {
                // No title and no message: the request URL (in a ResponseException's message) is built
                // from the album/artist name, and app.log is the file the user shares (AGENTS.md rule 4).
                Timber.w("Failed to fetch Wikipedia summary: %s", privacySafeSummary(it))
            }
            answered = it is ResponseException && it.response.status.value in 400..499 && it.response.status.value != 429
        }.getOrNull()
        return PageLookup(text, answered, article)
    }

    
    suspend fun fetchAlbumInfo(albumTitle: String, artistName: String?, edition: String = "en"): String? =
        albumInfo(albumTitle, artistName, edition).text

    /**
     * An album's text in one edition, and whether every page asked was answered (review fix: «nothing» vs «no answer»);
     * [article] is the title of the page the text came from (row 1040: «Fuente: Wikipedia (CC BY-SA)» opens it).
     */
    class AlbumLookup(val text: String?, val answered: Boolean, val article: String? = null)

    /** Row 1040: this session's answered album lookups, so «Lo que dijo la crítica» finds the article «Acerca de» already found. */
    private val albumLookups = BoundedLru<String, AlbumLookup>(64)

    /** One album lookup at a time: the card asking while «Acerca de» still looks waits for its answer instead of repeating it. */
    private val albumLookupLock = kotlinx.coroutines.sync.Mutex()

    suspend fun albumInfo(albumTitle: String, artistName: String?, edition: String = "en"): AlbumLookup {
        val key = "$edition\u0000$albumTitle\u0000${artistName.orEmpty()}"
        return albumLookupLock.withLock {
            albumLookups[key] ?: lookUpAlbum(albumTitle, artistName, edition).also { if (it.answered) albumLookups[key] = it }
        }
    }

    private suspend fun lookUpAlbum(albumTitle: String, artistName: String?, edition: String): AlbumLookup {
        val queries = InfoSourceOrder.wikipediaAlbumTitles(albumTitle, artistName, edition)
        var answered = true
        if (artistName != null) {
            for (query in queries.precise) {
                val lookup = pageSummary(query, edition)
                answered = answered && lookup.answered
                val summary = lookup.text
                if (summary != null && !summary.contains("may refer to", ignoreCase = true)) {
                    return AlbumLookup(summary, true, lookup.article)
                }
            }
        }

        for (query in queries.generic) {
            val lookup = pageSummary(query, edition)
            answered = answered && lookup.answered
            val summary = lookup.text
            if (summary != null && !summary.contains("may refer to", ignoreCase = true)) {
                
                
                if (artistName != null) {
                    if (summary.contains(artistName, ignoreCase = true)) {
                        return AlbumLookup(summary, true, lookup.article)
                    }
                } else {
                    return AlbumLookup(summary, true, lookup.article)
                }
            }
        }

        return AlbumLookup(null, answered)
    }

    @Serializable
    private data class ParseAnswer(val parse: ParsedPage? = null)

    @Serializable
    private data class ParsedPage(val sections: List<ParsedSection> = emptyList(), val wikitext: String? = null)

    @Serializable
    private data class ParsedSection(val level: String = "", val line: String = "", val index: String = "")

    /** What the critics said about an album ([AlbumCriticReview], null: nothing), and whether every request was answered. */
    class CriticLookup(val review: AlbumCriticReview?, val answered: Boolean)

    /**
     * Row 1040 (owner 2026-12-09): «Lo que dijo la crítica» — the album's article found as «Acerca de» finds it ([albumInfo]), in
     * the first of [editions] whose critical reception section ([WikipediaCriticReception.receptionSection]) says something.
     * Two requests per edition once the article is known: its sections, then that section's wikitext.
     */
    suspend fun albumCriticReview(albumTitle: String, artistName: String?, editions: List<String>): CriticLookup {
        var answered = true
        for (edition in editions) {
            val album = albumInfo(albumTitle, artistName, edition)
            if (!album.answered) answered = false
            val article = album.article ?: continue
            val sections = parseApi(edition, article, "sections")
            if (sections == null) {
                answered = false
                continue
            }
            val index = WikipediaCriticReception.receptionSection(
                sections.parse?.sections.orEmpty().map { WikipediaCriticReception.Section(it.index, it.level.toIntOrNull() ?: 9, it.line) },
            ) ?: continue
            val section = parseApi(edition, article, "wikitext", index)
            if (section == null) {
                answered = false
                continue
            }
            val parsed = section.parse?.wikitext?.let { WikipediaCriticReception.parse(it) } ?: continue
            return CriticLookup(
                AlbumCriticReview(edition, article, parsed.scoreSource, parsed.score, parsed.quote, parsed.critic, parsed.publication),
                true,
            )
        }
        return CriticLookup(null, answered)
    }

    /** `action=parse` of one [article] ([prop] `sections`, or `wikitext` of [section]); null when Wikipedia did not answer. */
    private suspend fun parseApi(edition: String, article: String, prop: String, section: String? = null): ParseAnswer? =
        runCatching {
            client.get("https://$edition.wikipedia.org/w/api.php") {
                parameter("action", "parse")
                parameter("format", "json")
                parameter("formatversion", "2")
                parameter("redirects", "1")
                parameter("page", article)
                parameter("prop", prop)
                if (section != null) parameter("section", section)
            }.body<ParseAnswer>()
        }.getOrNull()

    suspend fun fetchPlaylistInfo(playlistTitle: String): String? = fetchPageSummary(playlistTitle)
}
