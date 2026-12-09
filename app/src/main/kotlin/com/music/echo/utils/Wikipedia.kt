package iad1tya.echo.music.utils

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.json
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

    suspend fun albumInfo(albumTitle: String, artistName: String?, edition: String = "en"): AlbumLookup {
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

    suspend fun fetchPlaylistInfo(playlistTitle: String): String? = fetchPageSummary(playlistTitle)
}
