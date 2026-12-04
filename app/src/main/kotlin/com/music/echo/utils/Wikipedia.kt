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
            expectSuccess = true
        }
    }

    @Serializable
    private data class WikiSummary(val extract: String? = null, val type: String? = null)

    // Owner 2026-12-03: the album is looked for in the app's Wikipedia edition first. English keeps its relative request exactly as
    // before; another edition is asked at its own host. A disambiguation page is never an album's text, in any language.
    private suspend fun fetchPageSummary(title: String, edition: String = "en"): String? = runCatching {
        val path = "page/summary/${title.replace(" ", "_").encodeURLQueryComponent()}"
        val summary = client.get(if (edition == "en") path else "https://$edition.wikipedia.org/api/rest_v1/$path").body<WikiSummary>()
        summary.extract?.takeUnless { summary.type == "disambiguation" }
    }.onFailure {
        if (it is ResponseException && it.response.status == HttpStatusCode.NotFound) {
            Timber.d("No Wikipedia summary found for: $title")
        } else if (it !is kotlin.coroutines.cancellation.CancellationException) {
            // No title and no message: the request URL (in a ResponseException's message) is built
            // from the album/artist name, and app.log is the file the user shares (AGENTS.md rule 4).
            Timber.w("Failed to fetch Wikipedia summary: %s", privacySafeSummary(it))
        }
    }.getOrNull()

    
    suspend fun fetchAlbumInfo(albumTitle: String, artistName: String?, edition: String = "en"): String? {
        val queries = InfoSourceOrder.wikipediaAlbumTitles(albumTitle, artistName, edition)
        if (artistName != null) {
            for (query in queries.precise) {
                val summary = fetchPageSummary(query, edition)
                if (summary != null && !summary.contains("may refer to", ignoreCase = true)) {
                    return summary
                }
            }
        }

        for (query in queries.generic) {
            val summary = fetchPageSummary(query, edition)
            if (summary != null && !summary.contains("may refer to", ignoreCase = true)) {
                
                
                if (artistName != null) {
                    if (summary.contains(artistName, ignoreCase = true)) {
                        return summary
                    }
                } else {
                    return summary
                }
            }
        }

        return null
    }

    suspend fun fetchPlaylistInfo(playlistTitle: String): String? = fetchPageSummary(playlistTitle)
}
