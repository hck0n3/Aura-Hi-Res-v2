package iad1tya.echo.music.utils

import iad1tya.echo.music.spotify.SpotifyArtistInfo
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import timber.log.Timber

/**
 * Owner 2026-12-08 («completa las discografías comparando todas las fuentes — YouTube Music, Apple Music, Spotify y Deezer — sin repetir
 * ningún lanzamiento»): the artist's releases from Deezer's public, keyless API, in the shape the artist page already merges Spotify's
 * ([SpotifyArtistInfo.Release], [iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withDeezerReleases]). One artist search and
 * at most [MAX_PAGES] pages of its albums. Only the artist's name is sent. Nothing is logged but that a read went unanswered (rule 4).
 * No Deezer artist of that exact name, or two of them, means no releases: never another artist's.
 */
object DeezerDiscography {

    /** Artist search hits compared by name. */
    const val SEARCH_LIMIT = 5

    /** Releases asked per page of `/artist/<id>/albums`. */
    const val PAGE_SIZE = 100

    /** Pages read at most per artist (rule 7): [PAGE_SIZE] × this, iTunes' own 200 ([AppleMusicArtistPage.LOOKUP_CAP]). */
    const val MAX_PAGES = 2

    private const val API = "https://api.deezer.com/"

    /** [releases] when Deezer answered (none: no such artist, or an ambiguous name); [failed] when a request went unanswered. */
    data class Outcome(val releases: List<SpotifyArtistInfo.Release>, val failed: Boolean)

    internal fun searchUrl(artistName: String): String =
        API + "search/artist?q=" + java.net.URLEncoder.encode(artistName, "UTF-8") + "&limit=$SEARCH_LIMIT"

    internal fun albumsUrl(artistId: String): String = API + "artist/$artistId/albums?limit=$PAGE_SIZE"

    /** The answer's object; null when it is no JSON object or Deezer answered with its `error` object (quota, unknown id). */
    internal fun answerOf(body: String): JsonObject? = runCatching { ExternalCatalog.deezerObject(body) }.getOrNull()

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.rows(): List<JsonObject> = (this["data"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }

    /**
     * The id of the ONE artist of the search named exactly [artistName] (accents, case and punctuation aside, as Spotify's
     * [SpotifyArtistInfo.pickArtistId]); null when none is, or when two artists bear that name (which one is meant is unknown).
     */
    internal fun pickArtistId(search: JsonObject, artistName: String): String? {
        val wanted = ArtistDiscography.fold(artistName)
        if (wanted.isEmpty()) return null
        return search.rows()
            .filter { ArtistDiscography.fold(it.str("name").orEmpty()) == wanted }
            .mapNotNull { row -> row.str("id")?.takeIf { id -> id.all(Char::isDigit) } }
            .distinct()
            .singleOrNull()
    }

    /** Deezer's `record_type` as the kinds Spotify's releases carry ([SpotifyArtistInfo.Release.kind]); null for any other. */
    internal fun kindOf(recordType: String?): String? = when (recordType?.trim()?.lowercase(java.util.Locale.ROOT)) {
        "album" -> "ALBUM"
        "ep" -> "EP"
        "single" -> "SINGLE"
        "compile", "compilation" -> "COMPILATION"
        else -> null
    }

    private val DATE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

    /**
     * The releases of one `/artist/<id>/albums` page: `id`, `title`, `release_date` (`yyyy-MM-dd`; Deezer writes `0000-00-00` when it
     * does not know it), `cover_xl` and `record_type`. A compilation (`compile`) is left out; no row is left out for its `explicit_lyrics` or for any
     * availability field.
     */
    internal fun releasesOf(page: JsonObject): List<SpotifyArtistInfo.Release> = page.rows().mapNotNull { row ->
        val id = row.str("id")?.takeIf { it.all(Char::isDigit) } ?: return@mapNotNull null
        val title = row.str("title")?.trim() ?: return@mapNotNull null
        val date = row.str("release_date")?.let { DATE.matchEntire(it.trim()) }
        val year = date?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
        val day = date?.takeIf { year != null && it.groupValues[2] != "00" && it.groupValues[3] != "00" }?.value
        val kind = kindOf(row.str("record_type"))
        // Review fix: Deezer lists the various-artists compilations the artist only appears on as `compile`; each would cost a YouTube
        // Music search that almost never matches the artist.
        if (kind == "COMPILATION") return@mapNotNull null
        SpotifyArtistInfo.Release(id, title, day, year, row.str("cover_xl"), kind)
    }

    /** The page after [page] (`next`), only when it is Deezer's API. */
    internal fun nextOf(page: JsonObject): String? = page.str("next")?.takeIf { it.startsWith(API) }

    /**
     * [artistName]'s releases, each once, in Deezer's order: [get] answers a URL's body, null when it went unanswered (network, HTTP
     * error). Any unanswered or error page makes the whole read [Outcome.failed] (no part of it is used).
     */
    internal suspend fun fetchWith(artistName: String, get: suspend (String) -> String?): Outcome {
        val name = artistName.trim()
        if (name.isEmpty()) return Outcome(emptyList(), failed = false)
        val search = get(searchUrl(name))?.let(::answerOf) ?: return Outcome(emptyList(), failed = true)
        val id = pickArtistId(search, name) ?: return Outcome(emptyList(), failed = false)
        val out = ArrayList<SpotifyArtistInfo.Release>()
        var url: String? = albumsUrl(id)
        var pages = 0
        while (url != null && pages < MAX_PAGES) {
            val page = get(url)?.let(::answerOf) ?: return Outcome(emptyList(), failed = true)
            out += releasesOf(page)
            url = nextOf(page)
            pages++
        }
        return Outcome(out.distinctBy { it.id }, failed = false)
    }

    /**
     * The songs of Deezer's album [albumId], each on [albumName]: its `/album/<id>/tracks` pages, read the way a shared Deezer album's are
     * ([ExternalCatalog.deezerAllTracks], [ExternalCatalog.deezerTrack]); null when a page went unanswered or was an error.
     */
    internal suspend fun albumTracksWith(albumId: String, albumName: String?, get: suspend (String) -> String?): List<AppleMusicArtistPage.Track>? {
        val name = albumName ?: get(API + "album/$albumId")?.let(::answerOf)?.str("title")
        val out = ArrayList<AppleMusicArtistPage.Track>()
        var index = 0
        while (index < ExternalCatalog.MAX_TRACKS) {
            val page = get(ExternalCatalog.deezerTracksUrl("album", albumId, index))?.let(::answerOf) ?: return null
            val rows = page.rows()
            if (rows.isEmpty()) break
            rows.mapNotNullTo(out) { row ->
                ExternalCatalog.deezerTrack(row, name)?.let { track ->
                    AppleMusicArtistPage.Track(
                        track.title,
                        listOf(track.artist).filter { it.isNotBlank() },
                        track.album,
                        track.durationMs.toLong().takeIf { it > 0 },
                    )
                }
            }
            index += rows.size
            val total = page.str("total")?.toIntOrNull()
            if (total != null && index >= total) break
        }
        return out.take(ExternalCatalog.MAX_TRACKS)
    }

    private val client by lazy {
        HttpClient(OkHttp) {
            install(HttpTimeout) {
                connectTimeoutMillis = 12_000
                requestTimeoutMillis = 20_000
                socketTimeoutMillis = 20_000
            }
            expectSuccess = false
        }
    }

    /** [fetchWith] over the network. Cancellation is passed on; nothing else is thrown. */
    suspend fun fetch(artistName: String): Outcome {
        val outcome = fetchWith(artistName, ::bodyOf)
        if (outcome.failed) Timber.w("Deezer discography read unanswered")
        return outcome
    }

    /** [albumTracksWith] over the network. Cancellation is passed on; nothing else is thrown. */
    suspend fun albumTracks(albumId: String, albumName: String?): List<AppleMusicArtistPage.Track>? =
        albumTracksWith(albumId, albumName, ::bodyOf)

    private suspend fun bodyOf(url: String): String? {
        val response = runCatching { client.get(url) }.getOrNull()
        currentCoroutineContext().ensureActive()
        return response?.takeIf { it.status.isSuccess() }?.let { runCatching { it.bodyAsText() }.getOrNull() }
    }
}
