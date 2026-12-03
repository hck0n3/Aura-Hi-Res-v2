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

    data class Album(val appleId: String, val title: String, val subtitle: String?) {
        /** For a live album Apple's subtitle is its year; for an «Aparece en» one it is the primary artist(s). */
        val year: Int? get() = subtitle?.trim()?.takeIf { it.length == 4 }?.toIntOrNull()
    }

    data class Artist(val appleId: String, val name: String)

    data class Sections(
        val liveAlbums: List<Album>,
        val appearsOn: List<Album>,
        val similarArtists: List<Artist>,
        /** The page's studio «Albums» shelf (a short preview): never shown, it only tells a studio album from a bare-titled live one. */
        val studioAlbums: List<Album> = emptyList(),
    ) {
        val isEmpty: Boolean get() = liveAlbums.isEmpty() && appearsOn.isEmpty() && similarArtists.isEmpty()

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

    /** The three shelves from the page's HTML; null when the page does not have the expected shape. */
    internal fun parse(html: String): Sections? = runCatching {
        val raw = SERVER_DATA.find(html)?.groupValues?.get(1) ?: return@runCatching null
        val sections = json.parseToJsonElement(raw).obj()?.get("data").arr()?.firstOrNull().obj()
            ?.get("data").obj()?.get("sections").arr() ?: return@runCatching null
        val live = ArrayList<Album>()
        val appears = ArrayList<Album>()
        val similar = ArrayList<Artist>()
        val studio = ArrayList<Album>()
        for (section in sections) {
            val obj = section.obj() ?: continue
            val marker = obj["id"].str()?.substringAfter(".marker.", "")?.substringBefore('-').orEmpty()
            val items = obj["items"].arr().orEmpty().mapNotNull { it.obj() }
            when (marker) {
                "LiveAlbums" -> items.mapNotNullTo(live, ::albumOf)
                "AppearsOn" -> items.mapNotNullTo(appears, ::albumOf)
                "SimilarArtists" -> items.mapNotNullTo(similar, ::artistOf)
                "Albums" -> items.mapNotNullTo(studio, ::albumOf)
            }
        }
        Sections(
            live.distinctBy { it.appleId },
            appears.distinctBy { it.appleId },
            similar.distinctBy { it.appleId },
            studio.distinctBy { it.appleId },
        )
    }.getOrNull()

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
        return Album(id, title.trim(), subtitle)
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
            return parse(html) ?: Sections.EMPTY
        }
        return Sections.EMPTY
    }
}
