package iad1tya.echo.music.utils.discovery

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate

/**
 * Owner 2026-12-03 («usa lo que Aura ya puede leer de Spotify, Apple Music y YouTube Music para mejorar la app»): the PURE readers of
 * the public pages the discovery shelves use. No network, no Android, no logging — every function takes the body a request returned
 * and answers an empty list (or null) when the page does not have the expected shape, so a change on Apple's or Spotify's side only
 * hides a shelf. Each format was read from a real answer on 2026-12-03 (trimmed copies in `app/src/test/resources/discovery`):
 *  · Apple Music web pages (`music.apple.com/{cc}/new/top-charts`, `/{cc}/new`) carry their data in
 *    `<script id="serialized-server-data">`: `data[0].data.sections[].items[]`, each item with a `contentDescriptor`.
 *  · iTunes `lookup?id=…` answers `results[]` with `releaseDate`, `primaryGenreName`, names and artwork.
 *  · Spotify's public pages (`open.spotify.com/search`, `/genre/{id}`) carry a base64 JSON in `<script id="initialState">`:
 *    the browse grid (`browse.grid.sections[].items[]`) and a category's shelves (`browse.pages.*.sections[].items[]`).
 *  · Spotify's embed page (`open.spotify.com/embed/playlist/{id}`) carries `__NEXT_DATA__` with the playlist's `trackList`.
 *  · `queryArtistOverview` (the artist page) carries `relatedContent.relatedArtists.items[]` and `stats.monthlyListeners`.
 */
object DiscoveryParsers {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.contentOrNull?.toLongOrNull()

    // ── Apple Music web pages ──────────────────────────────────────────────────────────────────────────────────────

    enum class AppleKind { SONG, ALBUM, PLAYLIST }

    /** One card of an Apple Music page: a song (with its length), an album or a playlist. */
    data class AppleItem(
        val kind: AppleKind,
        val appleId: String,
        val title: String,
        /** The credited artist(s) for a song or album; the curator for a playlist. */
        val subtitle: String,
        val artworkUrl: String?,
        val durationMs: Int = 0,
    )

    private val SERVER_DATA =
        Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    /** Apple's artwork template (`…/{w}x{h}{c}.{f}`) at [size] px. */
    fun appleArtwork(template: String?, size: Int = 600): String? =
        template?.takeIf { it.startsWith("https://") }
            ?.replace("{w}", size.toString())
            ?.replace("{h}", size.toString())
            ?.replace("{c}", "bb")
            ?.replace("{f}", "jpg")

    private fun appleSections(html: String): List<JsonObject> = runCatching {
        val raw = SERVER_DATA.find(html)?.groupValues?.get(1) ?: return@runCatching emptyList()
        json.parseToJsonElement(raw).obj()?.get("data").arr()?.firstOrNull().obj()
            ?.get("data").obj()?.get("sections").arr().orEmpty().mapNotNull { it.obj() }
    }.getOrDefault(emptyList())

    private fun appleItemOf(item: JsonObject): AppleItem? {
        val descriptor = item["contentDescriptor"].obj() ?: return null
        val kind = when (descriptor["kind"].str()) {
            "song" -> AppleKind.SONG
            "album" -> AppleKind.ALBUM
            "playlist" -> AppleKind.PLAYLIST
            else -> return null
        }
        val id = descriptor["identifiers"].obj()?.get("storeAdamID").str() ?: return null
        val title = (item["title"].str() ?: item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str())?.trim() ?: return null
        val subtitle = item["subtitleLinks"].arr().orEmpty().mapNotNull { it.obj()?.get("title").str()?.trim() }.joinToString(", ")
        return AppleItem(
            kind = kind,
            appleId = id,
            title = title,
            subtitle = subtitle,
            artworkUrl = appleArtwork(item["artwork"].obj()?.get("dictionary").obj()?.get("url").str()),
            durationMs = item["duration"].long()?.toInt()?.takeIf { it > 0 } ?: 0,
        )
    }

    /** Every song, album and playlist card of an Apple Music page, in page order, each Apple id once. */
    fun appleItems(html: String): List<AppleItem> = runCatching {
        appleSections(html)
            .flatMap { section -> section["items"].arr().orEmpty().mapNotNull { it.obj()?.let(::appleItemOf) } }
            .distinctBy { it.kind to it.appleId }
    }.getOrDefault(emptyList())

    /**
     * The song and album cards of the ONE section of an Apple Music page whose header title is [title] (case ignored), in page order,
     * each Apple id once; empty when the page has no such section. Owner 2026-12-03 («Lanzamientos por género»): a genre's page
     * (`/{cc}/curator/{id}?l=en-US`) titles its shelves in English, «New Releases» and «Best New Songs» among them.
     */
    fun appleShelf(html: String, title: String): List<AppleItem> = runCatching {
        appleSections(html)
            .firstOrNull { section ->
                section["header"].obj()?.get("item").obj()?.get("titleLink").obj()?.get("title").str()?.trim()
                    .equals(title, ignoreCase = true)
            }
            ?.get("items").arr().orEmpty()
            .mapNotNull { it.obj()?.let(::appleItemOf) }
            .filter { it.kind != AppleKind.PLAYLIST }
            .distinctBy { it.kind to it.appleId }
    }.getOrDefault(emptyList())

    /**
     * One genre of Apple Music's «Browse by Genre» room: the genre's page (an Apple curator), its English name ([title], what the
     * user's iTunes genres are compared with) and the name shown ([label], in the app's language when Apple has it).
     */
    data class AppleGenre(val curatorId: String, val title: String, val label: String = title)

    /** [english] with each genre's [label] taken from [local] (the same room read in the app's language), by page id; else English. */
    fun labelled(english: List<AppleGenre>, local: List<AppleGenre>): List<AppleGenre> {
        val byId = local.associate { it.curatorId to it.title }
        return english.map { genre -> genre.copy(label = byId[genre.curatorId]?.takeIf { it.isNotBlank() } ?: genre.title) }
    }

    /** The genres of Apple Music's «Browse by Genre» room (`/{cc}/room/6456176470`), in Apple's order, each once. */
    fun appleGenres(html: String): List<AppleGenre> = runCatching {
        appleSections(html)
            .flatMap { section -> section["items"].arr().orEmpty() }
            .mapNotNull { element ->
                val item = element.obj() ?: return@mapNotNull null
                val descriptor = item["contentDescriptor"].obj() ?: return@mapNotNull null
                if (descriptor["kind"].str() != "appleCurator") return@mapNotNull null
                val id = descriptor["identifiers"].obj()?.get("storeAdamID").str()?.takeIf { it.all(Char::isDigit) } ?: return@mapNotNull null
                val title = (item["title"].str() ?: item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str())
                    ?.trim()?.trimStart('⁦', '⁧', '⁨', '⁩', '‎', '‏')?.trim() ?: return@mapNotNull null
                AppleGenre(id, title)
            }
            .distinctBy { it.curatorId }
    }.getOrDefault(emptyList())

    /**
     * Owner 2026-12-04 («Como Apple Music»): each tile of an Apple Music room of genre / mood / decade pages (read with `l=en-US`) as
     * its name and its own artwork at [size] px, in page order; a tile without artwork is left out.
     */
    fun appleCuratorArt(html: String, size: Int = 256): List<Pair<String, String>> = runCatching {
        appleSections(html)
            .flatMap { section -> section["items"].arr().orEmpty() }
            .mapNotNull { element ->
                val item = element.obj() ?: return@mapNotNull null
                if (item["contentDescriptor"].obj()?.get("kind").str() != "appleCurator") return@mapNotNull null
                val title = (item["title"].str() ?: item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str())
                    ?.trim()?.trimStart('⁦', '⁧', '⁨', '⁩', '‎', '‏')?.trim() ?: return@mapNotNull null
                val art = appleArtwork(item["artwork"].obj()?.get("dictionary").obj()?.get("url").str(), size) ?: return@mapNotNull null
                title to art
            }
    }.getOrDefault(emptyList())

    // ── iTunes lookup ──────────────────────────────────────────────────────────────────────────────────────────────

    /** One iTunes catalogue entry (`wrapperType` collection = an album / EP / single, track = a song). */
    data class ItunesEntry(
        val appleId: String,
        val isAlbum: Boolean,
        val title: String,
        val artist: String,
        val genre: String?,
        val releaseDate: LocalDate?,
        val artworkUrl: String?,
        val durationMs: Int,
    )

    fun itunesEntries(body: String): List<ItunesEntry> = runCatching {
        json.parseToJsonElement(body.trim()).obj()?.get("results").arr().orEmpty().mapNotNull { element ->
            val r = element.obj() ?: return@mapNotNull null
            val isAlbum = when (r["wrapperType"].str()) {
                "collection" -> true
                "track" -> if (r["kind"].str() == "song") false else return@mapNotNull null
                else -> return@mapNotNull null
            }
            val id = (if (isAlbum) r["collectionId"] else r["trackId"]).str() ?: return@mapNotNull null
            val title = (if (isAlbum) r["collectionName"] else r["trackName"]).str()?.trim() ?: return@mapNotNull null
            ItunesEntry(
                appleId = id,
                isAlbum = isAlbum,
                title = title,
                artist = r["artistName"].str()?.trim().orEmpty(),
                genre = r["primaryGenreName"].str()?.trim(),
                releaseDate = r["releaseDate"].str()?.take(10)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                artworkUrl = r["artworkUrl100"].str()?.replace("100x100bb", "600x600bb"),
                durationMs = if (isAlbum) 0 else r["trackTimeMillis"].long()?.toInt() ?: 0,
            )
        }
    }.getOrDefault(emptyList())

    // ── Spotify public pages ───────────────────────────────────────────────────────────────────────────────────────

    /** A browse category (genre, mood, decade, activity…) of Spotify's «Explorar todo». */
    data class SpotifyCategory(val id: String, val title: String, val imageUrl: String?, val color: String?)

    /** A Spotify playlist card of a category page. */
    data class SpotifyPlaylistCard(val id: String, val title: String, val description: String?, val imageUrl: String?)

    /** One section of a Spotify category page: its title and its playlists (albums and other links left out). */
    data class SpotifyShelf(val title: String, val playlists: List<SpotifyPlaylistCard>)

    private val INITIAL_STATE = Regex("""<script[^>]*id="initialState"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val GENRE_HREF = Regex("""^/genre/([A-Za-z0-9]+)$""")
    private val PLAYLIST_HREF = Regex("""^/playlist/([A-Za-z0-9]{22})$""")

    private fun spotifyState(html: String): JsonObject? = runCatching {
        val raw = INITIAL_STATE.find(html)?.groupValues?.get(1)?.trim() ?: return@runCatching null
        val decoded = String(java.util.Base64.getDecoder().decode(raw), Charsets.UTF_8)
        json.parseToJsonElement(decoded).obj()
    }.getOrNull()

    /** The categories of the search page's grid, each id once, in Spotify's order (links that are not categories left out). */
    fun spotifyCategories(html: String): List<SpotifyCategory> = runCatching {
        spotifyState(html)?.get("browse").obj()?.get("grid").obj()?.get("sections").arr().orEmpty()
            .flatMap { it.obj()?.get("items").arr().orEmpty() }
            .mapNotNull { element ->
                val o = element.obj() ?: return@mapNotNull null
                val id = GENRE_HREF.find(o["href"].str().orEmpty())?.groupValues?.get(1) ?: return@mapNotNull null
                val title = o["title"].str()?.trim() ?: return@mapNotNull null
                SpotifyCategory(id, title, o["imageUrl"].str()?.takeIf { it.startsWith("https://") }, o["color"].str())
            }
            .distinctBy { it.id }
    }.getOrDefault(emptyList())

    /** The shelves of a category page that hold playlists, in page order; a shelf keeps only its playlists. */
    fun spotifyCategoryShelves(html: String): List<SpotifyShelf> = runCatching {
        val pages = spotifyState(html)?.get("browse").obj()?.get("pages").obj() ?: return@runCatching emptyList()
        pages.values.flatMap { page -> page.obj()?.get("sections").arr().orEmpty() }.mapNotNull { element ->
            val section = element.obj() ?: return@mapNotNull null
            val playlists = section["items"].arr().orEmpty().mapNotNull { item ->
                val o = item.obj() ?: return@mapNotNull null
                val id = PLAYLIST_HREF.find(o["href"].str().orEmpty())?.groupValues?.get(1) ?: return@mapNotNull null
                val title = o["title"].str()?.trim() ?: return@mapNotNull null
                SpotifyPlaylistCard(id, title, o["description"].str()?.trim(), o["imageUrl"].str()?.takeIf { it.startsWith("https://") })
            }
            if (playlists.isEmpty()) null else SpotifyShelf(section["title"].str()?.trim().orEmpty(), playlists)
        }
    }.getOrDefault(emptyList())

    /** A playlist read from its embed page: its name, cover and songs (title, credited artists, length). */
    data class SpotifyEmbedPlaylist(val name: String, val imageUrl: String?, val tracks: List<EmbedTrack>)

    data class EmbedTrack(val title: String, val artists: List<String>, val durationMs: Int, val id: String = "")

    private val EMBED_ARTIST_SEPARATOR = Regex(""",[\s ]*""")

    private val NEXT_DATA =Regex("""<script[^>]*id="__NEXT_DATA__"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)

    fun spotifyEmbedPlaylist(html: String): SpotifyEmbedPlaylist? = runCatching {
        val raw = NEXT_DATA.find(html)?.groupValues?.get(1) ?: return@runCatching null
        val entity = json.parseToJsonElement(raw).obj()?.get("props").obj()?.get("pageProps").obj()?.get("state").obj()
            ?.get("data").obj()?.get("entity").obj() ?: return@runCatching null
        if (entity["type"].str() != "playlist") return@runCatching null
        val tracks = entity["trackList"].arr().orEmpty().mapNotNull { element ->
            val t = element.obj() ?: return@mapNotNull null
            if (t["entityType"].str()?.let { it != "track" } == true) return@mapNotNull null
            val title = t["title"].str()?.trim() ?: return@mapNotNull null
            // The embed credits every artist in one line, «A, B, C» (a no-break space after each comma in the real answer).
            val artists = t["subtitle"].str().orEmpty().split(EMBED_ARTIST_SEPARATOR).map { it.trim() }.filter { it.isNotEmpty() }
            EmbedTrack(title, artists, t["duration"].long()?.toInt()?.takeIf { it > 0 } ?: 0, t["uri"].str()?.substringAfter("spotify:track:", "").orEmpty())
        }
        SpotifyEmbedPlaylist(
            name = (entity["name"].str() ?: entity["title"].str()).orEmpty().trim(),
            imageUrl = entity["coverArt"].obj()?.get("sources").arr()?.firstOrNull().obj()?.get("url").str(),
            tracks = tracks,
        )
    }.getOrNull()

    /** An artist Spotify relates to another one («Fans también escuchan»). */
    @kotlinx.serialization.Serializable
    data class RelatedArtist(val spotifyId: String, val name: String, val imageUrl: String?)

    /** `relatedContent.relatedArtists` of a `queryArtistOverview` artist, in Spotify's order. */
    fun spotifyRelatedArtists(artistUnion: JsonObject): List<RelatedArtist> = runCatching {
        artistUnion["relatedContent"].obj()?.get("relatedArtists").obj()?.get("items").arr().orEmpty().mapNotNull { element ->
            val o = element.obj() ?: return@mapNotNull null
            val id = o["uri"].str()?.substringAfterLast(':')?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val name = o["profile"].obj()?.get("name").str()?.trim() ?: return@mapNotNull null
            val image = o["visuals"].obj()?.get("avatarImage").obj()?.get("sources").arr().orEmpty()
                .mapNotNull { it.obj() }
                .maxByOrNull { it["width"].long() ?: 0L }
                ?.get("url").str()
            RelatedArtist(id, name, image)
        }.distinctBy { it.spotifyId }
    }.getOrDefault(emptyList())

    /** `stats.monthlyListeners` of a `queryArtistOverview` artist; null when Spotify gave none. */
    fun spotifyMonthlyListeners(artistUnion: JsonObject): Long? =
        artistUnion["stats"].obj()?.get("monthlyListeners").long()?.takeIf { it > 0 }

    /** For tests: a `queryArtistOverview` artist from its JSON text. */
    internal fun parseObject(text: String): JsonObject? = runCatching { json.parseToJsonElement(text.trim()).obj() }.getOrNull()
}
