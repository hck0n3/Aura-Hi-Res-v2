package iad1tya.echo.music.utils

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * Owner 2026-12-03: «en "Aparece en" quiero los resultados de YouTube Music más los de Apple Music; en "A los fans podría gustarle", que se
 * unan los de YouTube Music más Apple Music; y que separe los álbumes en vivo como lo hace Apple Music». The three shelves of the PUBLIC
 * Apple Music artist page (`music.apple.com/{cc}/artist/{slug}/{id}`, no token): Live Albums, Appears On and Similar Artists. The page
 * carries its data in `<script id="serialized-server-data">`; every section id holds a `.marker.<Kind>-` tag.
 *
 * Only names and Apple ids are read here — nothing is playable from Apple, the artist page shows the YouTube Music match of each item
 * ([iad1tya.echo.music.ui.screens.artist.ArtistExtraSources]). Defensive by design: any surprise means "no Apple data" and the page stays
 * exactly as YouTube Music sent it. Nothing here is logged (artist names are user data, AGENTS rule 4).
 */
object AppleMusicArtistPage {

    data class Album(val appleId: String, val title: String, val subtitle: String?, val artwork: String? = null) {
        /** For a live album Apple's subtitle is its year; for an «Aparece en» one it is the primary artist(s). */
        val year: Int? get() = subtitle?.trim()?.takeIf { it.length == 4 }?.toIntOrNull()
    }

    /** One of Apple's editorial playlists of the artist («<Artista>: Esenciales», «Set list»…); [url] is its page in the store. */
    data class Playlist(val appleId: String, val title: String, val curator: String?, val artwork: String?, val url: String?)

    /** One song of an Apple list or release: what the YouTube Music matching needs, nothing else. */
    data class Track(val title: String, val artists: List<String>, val album: String?, val durationMs: Long?)

    /** An Apple release looked up by id: its exact release date (ISO-8601) and its songs, in order. */
    data class Release(val appleId: String, val title: String, val releaseDate: String?, val tracks: List<Track>)

    data class Artist(val appleId: String, val name: String)

    data class Sections(
        val liveAlbums: List<Album>,
        val appearsOn: List<Album>,
        val similarArtists: List<Artist>,
        /** The page's studio «Albums» shelf (a short preview, newest first): what YouTube Music's «Álbumes» may lack. */
        val studioAlbums: List<Album> = emptyList(),
        /** «Singles & EPs» (a short preview, newest first). */
        val singles: List<Album> = emptyList(),
        /** «Compilations». */
        val compilations: List<Album> = emptyList(),
        /** «Artist Playlists»: Apple's editorial playlists of the artist. */
        val playlists: List<Playlist> = emptyList(),
        /** The release Apple pins as the artist's latest («Latest Release» / «Último lanzamiento»). */
        val latestRelease: Album? = null,
        /** «Top Songs», titles in Apple's order. */
        val topSongs: List<String> = emptyList(),
        /** The store the page was read from (`us`, `mx`…): Apple's ids are looked up there. */
        val store: String = "us",
    ) {
        val isEmpty: Boolean
            get() = liveAlbums.isEmpty() && appearsOn.isEmpty() && similarArtists.isEmpty() && singles.isEmpty() &&
                compilations.isEmpty() && playlists.isEmpty() && latestRelease == null && topSongs.isEmpty()

        companion object {
            val EMPTY = Sections(emptyList(), emptyList(), emptyList())
        }
    }

    private val SERVER_DATA =
        Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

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

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * The Apple Music page of [name] from an iTunes `entity=musicArtist` search: the FIRST hit whose name is the same one (accents, case
     * and punctuation ignored) — iTunes lists the best-known artist of a shared name first. Its `artistLinkUrl` already carries the slug
     * and the store, so the page is fetched without a redirect. Null when no hit has exactly that name.
     */
    internal fun pickArtistPageUrl(itunesBody: String, name: String): String? = runCatching {
        val wanted = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(name)
        if (wanted.isEmpty()) return@runCatching null
        json.parseToJsonElement(itunesBody.trim()).obj()?.get("results").arr().orEmpty()
            .mapNotNull { it.obj() }
            .firstOrNull { hit ->
                hit["wrapperType"].str() == "artist" &&
                    iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(hit["artistName"].str().orEmpty()) == wanted
            }
            ?.get("artistLinkUrl").str()
            ?.substringBefore('?')
            ?.takeIf { it.startsWith("https://music.apple.com/") }
    }.getOrNull()

    private fun sectionsOf(html: String): JsonArray? {
        val raw = SERVER_DATA.find(html)?.groupValues?.get(1) ?: return null
        return json.parseToJsonElement(raw).obj()?.get("data").arr()?.firstOrNull().obj()?.get("data").obj()?.get("sections").arr()
    }

    /** The artist page's shelves from its HTML; null when the page does not have the expected shape. */
    internal fun parse(html: String): Sections? = runCatching {
        val sections = sectionsOf(html) ?: return@runCatching null
        val live = ArrayList<Album>()
        val appears = ArrayList<Album>()
        val similar = ArrayList<Artist>()
        val studio = ArrayList<Album>()
        val singles = ArrayList<Album>()
        val compilations = ArrayList<Album>()
        val playlists = ArrayList<Playlist>()
        var latest: Album? = null
        val topSongs = ArrayList<String>()
        for (section in sections) {
            val obj = section.obj() ?: continue
            val marker = obj["id"].str()?.substringAfter(".marker.", "")?.substringBefore('-').orEmpty()
            val items = obj["items"].arr().orEmpty().mapNotNull { it.obj() }
            when (marker) {
                "LiveAlbums" -> items.mapNotNullTo(live, ::albumOf)
                "AppearsOn" -> items.mapNotNullTo(appears, ::albumOf)
                "SimilarArtists" -> items.mapNotNullTo(similar, ::artistOf)
                "Albums" -> items.mapNotNullTo(studio, ::albumOf)
                "ArtistSingles" -> items.mapNotNullTo(singles, ::albumOf)
                "CompilationAlbums" -> items.mapNotNullTo(compilations, ::albumOf)
                "ArtistPlaylists" -> items.mapNotNullTo(playlists, ::playlistOf)
            }
            // «Latest Release» and «Top Songs» share one shelf group (`shelfgroup.FeaturedContent.TopSongs`).
            if (marker.startsWith("shelfgroup.")) {
                for (item in items) {
                    if (latest == null && item["id"].str().orEmpty().contains("LatestRelease")) {
                        latest = item["featuredContent"].obj()?.let(::featuredAlbumOf)
                    }
                    item["tracks"].arr().orEmpty().mapNotNullTo(topSongs) { it.obj()?.get("title").str()?.trim() }
                }
            }
        }
        Sections(
            live.distinctBy { it.appleId },
            appears.distinctBy { it.appleId },
            similar.distinctBy { it.appleId },
            studio.distinctBy { it.appleId },
            singles = singles.distinctBy { it.appleId },
            compilations = compilations.distinctBy { it.appleId },
            playlists = playlists.distinctBy { it.appleId },
            // The card itself carries no year: the one the same release (by id) shows on another shelf, else its date line's.
            latestRelease = latest?.let { card ->
                (studio + singles + live + compilations).firstOrNull { it.appleId == card.appleId && it.year != null }
                    ?.let { card.copy(subtitle = it.subtitle) } ?: card
            },
            topSongs = topSongs.distinct(),
        )
    }.getOrNull()

    /** The songs of an Apple playlist page (its `trackLockup` shelf), in order; null when the page does not have that shape. */
    internal fun parsePlaylistTracks(html: String): List<Track>? = runCatching {
        val sections = sectionsOf(html) ?: return@runCatching null
        val list = sections.mapNotNull { it.obj() }.firstOrNull { it["itemKind"].str() == "trackLockup" } ?: return@runCatching null
        list["items"].arr().orEmpty().mapNotNull { element ->
            val item = element.obj() ?: return@mapNotNull null
            val title = item["title"].str()?.trim() ?: return@mapNotNull null
            Track(
                title = title,
                artists = item["subtitleLinks"].arr().orEmpty().mapNotNull { it.obj()?.get("title").str()?.trim() },
                album = item["tertiaryLinks"].arr()?.firstOrNull().obj()?.get("title").str()?.trim(),
                durationMs = item["duration"].str()?.toLongOrNull()?.takeIf { it > 0 },
            )
        }
    }.getOrNull()

    /**
     * An iTunes `lookup?id=<collection>&entity=song` answer: the release (its exact date) and its songs AND music videos in track order —
     * a song YouTube Music only has as a video is still looked for. One entry per title. Null when it has no such collection.
     */
    internal fun parseReleaseLookup(body: String): Release? = runCatching {
        val results = json.parseToJsonElement(body.trim()).obj()?.get("results").arr().orEmpty().mapNotNull { it.obj() }
        val collection = results.firstOrNull { it["wrapperType"].str() == "collection" } ?: return@runCatching null
        val albumTitle = collection["collectionName"].str()?.trim()
        val tracks = results.filter { it["wrapperType"].str() == "track" }
            .sortedWith(compareBy({ it["discNumber"].str()?.toIntOrNull() ?: 1 }, { it["trackNumber"].str()?.toIntOrNull() ?: 0 }))
            .mapNotNull { track ->
                val title = track["trackName"].str()?.trim() ?: return@mapNotNull null
                Track(
                    title = title,
                    artists = listOfNotNull(track["artistName"].str()?.trim()),
                    album = albumTitle,
                    durationMs = track["trackTimeMillis"].str()?.toLongOrNull()?.takeIf { it > 0 },
                )
            }
            .distinctBy { iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(it.title) }
        Release(
            appleId = collection["collectionId"].str() ?: return@runCatching null,
            title = albumTitle.orEmpty(),
            releaseDate = collection["releaseDate"].str(),
            tracks = tracks,
        )
    }.getOrNull()

    /** A store artwork URL template (`…/{w}x{h}{c}.{f}`) at [size] px; null for anything that is not one. */
    fun artworkUrl(template: String?, size: Int = 600): String? {
        if (template.isNullOrBlank() || !template.startsWith("https://") || "{w}" !in template) return null
        return template.replace("{w}", size.toString()).replace("{h}", size.toString()).replace("{c}", "bb").replace("{f}", "jpg")
    }

    /** `us` in `https://music.apple.com/us/artist/…`; `us` when the URL names no store. */
    internal fun storeOf(url: String): String =
        url.removePrefix("https://music.apple.com/").substringBefore('/').takeIf { it.matches(Regex("[a-z]{2}")) } ?: "us"

    private fun descriptor(item: JsonObject): Pair<String, String>? {
        val d = item["contentDescriptor"].obj() ?: return null
        val kind = d["kind"].str() ?: return null
        val id = d["identifiers"].obj()?.get("storeAdamID").str() ?: item["id"].str() ?: return null
        return kind to id
    }

    private fun albumOf(item: JsonObject): Album? {
        val (kind, id) = descriptor(item) ?: return null
        if (kind != "album") return null
        val title = item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str() ?: item["title"].str() ?: return null
        val subtitle = item["subtitleLinks"].arr().orEmpty()
            .mapNotNull { it.obj()?.get("title").str() }
            .joinToString(", ")
            .ifBlank { null }
        return Album(id, title.trim(), subtitle, artworkOf(item))
    }

    private fun artworkOf(item: JsonObject): String? = item["artwork"].obj()?.get("dictionary").obj()?.get("url").str()

    private fun playlistOf(item: JsonObject): Playlist? {
        val (kind, id) = descriptor(item) ?: return null
        if (kind != "playlist") return null
        val title = item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str() ?: item["title"].str() ?: return null
        return Playlist(
            appleId = id,
            title = title.trim(),
            curator = item["subtitleLinks"].arr()?.firstOrNull().obj()?.get("title").str()?.trim(),
            artwork = artworkOf(item),
            url = item["contentDescriptor"].obj()?.get("url").str()?.takeIf { it.startsWith("https://music.apple.com/") },
        )
    }

    private val YEAR = Regex("""\b(?:19|20)\d{2}\b""")

    /**
     * The album of the «Latest Release» card: its id, the title the card shows (`detailText.title`), its artwork and, as [Album.year],
     * the year of its date line (`detailText.headline`, «1 dic 2026») when that line holds exactly one.
     */
    private fun featuredAlbumOf(featured: JsonObject): Album? {
        val (kind, id) = descriptor(featured) ?: return null
        if (kind != "album") return null
        val detail = featured["detailText"].obj()
        val title = detail?.get("title").str() ?: return null
        val year = detail?.get("headline").str()?.let { line -> YEAR.findAll(line).map { it.value }.toList().singleOrNull() }
        return Album(id, title.trim(), year, artworkOf(featured))
    }

    private fun artistOf(item: JsonObject): Artist? {
        val (kind, id) = descriptor(item) ?: return null
        if (kind != "artist") return null
        val name = item["title"].str() ?: item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str() ?: return null
        return Artist(id, name.trim())
    }

    /**
     * The Apple shelves of [artistName] in the [country] store (the device's region, `us` when that store does not answer). Null when
     * the network failed (try again next time); [Sections.EMPTY] when Apple has no artist of that name or the page changed shape (a
     * definitive answer for this session). Two requests: the iTunes search and the page (~55 KB compressed). Never throws.
     */
    suspend fun fetch(artistName: String, country: String): Sections? {
        val name = artistName.trim()
        if (name.isEmpty()) return Sections.EMPTY
        val stores = listOf(country.lowercase().ifBlank { "us" }, "us").distinct()
        for (store in stores) {
            val search = runCatching {
                client.get("https://itunes.apple.com/search") {
                    parameter("term", name)
                    parameter("entity", "musicArtist")
                    parameter("country", store)
                    parameter("limit", "5")
                }
            }.getOrNull() ?: return null
            // A store iTunes does not serve answers 400: try the US one. Any other failure is the network's.
            if (!search.status.isSuccess()) {
                if (search.status.value == 400 && store != "us") continue
                return null
            }
            val body = runCatching { search.bodyAsText() }.getOrNull() ?: return null
            val url = pickArtistPageUrl(body, name) ?: return Sections.EMPTY
            val page = runCatching { client.get(url) }.getOrNull() ?: return null
            if (!page.status.isSuccess()) return if (page.status.value == 404) Sections.EMPTY else null
            val html = runCatching { page.bodyAsText() }.getOrNull() ?: return null
            return parse(html)?.copy(store = storeOf(url)) ?: Sections.EMPTY
        }
        return Sections.EMPTY
    }

    /** The songs of the Apple playlist at [url] (one request, the public page). Null when the network failed; empty when it has none. */
    suspend fun fetchPlaylistTracks(url: String): List<Track>? {
        val page = runCatching { client.get(url) }.getOrNull() ?: return null
        if (!page.status.isSuccess()) return if (page.status.value == 404) emptyList() else null
        val html = runCatching { page.bodyAsText() }.getOrNull() ?: return null
        return parsePlaylistTracks(html).orEmpty()
    }

    /**
     * The Apple release [appleId] in the [store] store, with its date and songs (one iTunes `lookup` request). Null when the network
     * failed; a release with no songs when iTunes does not know it.
     */
    suspend fun lookupRelease(appleId: String, store: String): Release? {
        val response = runCatching {
            client.get("https://itunes.apple.com/lookup") {
                parameter("id", appleId)
                parameter("entity", "song")
                parameter("country", store)
            }
        }.getOrNull() ?: return null
        if (!response.status.isSuccess()) return null
        val body = runCatching { response.bodyAsText() }.getOrNull() ?: return null
        return parseReleaseLookup(body) ?: Release(appleId, "", null, emptyList())
    }
}
