package iad1tya.echo.music.utils

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.flow.first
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

    data class Album(
        val appleId: String,
        val title: String,
        val subtitle: String?,
        val artwork: String? = null,
        /**
         * Row 1239 (review): an «Aparece en» record's year when its store says it (iTunes' lookup date, Spotify's release year); null
         * otherwise — Apple's own shelf does not. A «Various Artists» compilation is matched only with it.
         */
        val guestYear: Int? = null,
        /**
         * Row 1239 (tenth review): a Spotify «Aparece en» record's artists, each whole as Spotify names them («Earth, Wind & Fire» is
         * one) — [subtitle] joins them with «, »; null for a record of Apple's, which only writes one line.
         */
        val leadArtists: List<String>? = null,
    ) {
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

    /**
     * Row 1069 (owner, beta9): one of Apple's «Essential Albums» («Álbumes imprescindibles») — the album's id and title, Apple's one-line
     * note on it ([description], in the page's language) and its year when another shelf of the page shows the same id.
     */
    @kotlinx.serialization.Serializable
    data class Essential(val appleId: String, val title: String, val description: String? = null, val year: Int? = null)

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
        /** The page these shelves were read from (`https://music.apple.com/{cc}/artist/{slug}/{id}`); its «See All» pages hang from it. */
        val pageUrl: String? = null,
        /** The shelves whose header links to a «See All» page: the artist page carries only their first items ([complete] reads the rest). */
        val seeAll: Set<Shelf> = emptySet(),
        /** The artist's name as asked ([fetch]): what Apple's search page is asked for ([complete]'s extra playlists). */
        val artistName: String? = null,
        /**
         * Review fix: iTunes knows the artist but its Apple page could not be read (gone, another shape): no shelves, only the iTunes
         * lookup of its id ([complete]), for the records the artist is a guest on — what the retired iTunes «artistTerm» searches gave.
         */
        val lookupOnly: Boolean = false,
        /** Owner-approved «Videos musicales»: the page's «Music Videos» shelf ([iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos]). */
        val musicVideos: List<iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.AppleVideo> = emptyList(),
        /** Owner 2026-12-03: the artist's bio on the page (plain text), in [bioLanguage] (the page's `<html lang>`); null when none. */
        val bio: String? = null,
        val bioLanguage: String? = null,
        /** Row 1069: «Essential Albums» («Álbumes imprescindibles»), in Apple's order. */
        val essentials: List<Essential> = emptyList(),
        /** Row 1332: the other iTunes hits with exactly the artist's name, from the same search ([fetch]), in iTunes' order. */
        val namesakeUrls: List<String> = emptyList(),
    ) {
        val isEmpty: Boolean
            get() = liveAlbums.isEmpty() && appearsOn.isEmpty() && similarArtists.isEmpty() && singles.isEmpty() &&
                compilations.isEmpty() && playlists.isEmpty() && latestRelease == null && topSongs.isEmpty()

        companion object {
            val EMPTY = Sections(emptyList(), emptyList(), emptyList())
        }
    }

    /**
     * Owner 2026-12-03, round 4 («en Recopilaciones hay 22 álbumes y en Aura solo hay 2; en las listas de Apple Music hay 9, en Aura solo
     * 6»): the shelves read in full from their «See All» page — [marker] is the shelf's id tag on the artist page, [view] the path of its
     * page under the artist's (`…/artist/{slug}/{id}/compilation-albums`), as music.apple.com's own web app names them.
     */
    enum class Shelf(val marker: String, val view: String) {
        ALBUMS("Albums", "full-albums"),
        SINGLES("ArtistSingles", "singles"),
        LIVE("LiveAlbums", "live-albums"),
        COMPILATIONS("CompilationAlbums", "compilation-albums"),
        APPEARS_ON("AppearsOn", "appears-on-albums"),
        PLAYLISTS("ArtistPlaylists", "playlists"),
    }

    /** One «See All» page: its albums or playlists in Apple's order, and whether Apple has more past them ([hasMore]). */
    data class SeeAllPage(val albums: List<Album>, val playlists: List<Playlist>, val hasMore: Boolean)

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

    /**
     * Review fix (rule 7): iTunes answers 403 to a burst (~20 calls a minute; /search after 2 in ~10 s, measured 2026-12-03), and then
     * to everyone in the app that asks it. Every iTunes call made here — the artist search, the discography lookup, each release's
     * lookup — takes its turn: one at a time, at least [ITUNES_SPACING_MS] apart.
     *
     * Review fix: the turn has two lines. An urgent call (the artist search, the page's discography lookup, what [ItunesCaller]
     * marks urgent: the latest release's date) always goes before a waiting release lookup; and a caller whose page is covered
     * ([ItunesCaller.visible] false) waits for it to be shown before queueing, and gives back a turn reached meanwhile.
     */
    internal const val ITUNES_SPACING_MS = 3_000L

    /** Who asks iTunes ([itunesTurn]): whether it is urgent, and whether its page is on screen (null: always). */
    class ItunesCaller(
        val urgent: Boolean,
        val visible: kotlinx.coroutines.flow.StateFlow<Boolean>? = null,
    ) : kotlin.coroutines.AbstractCoroutineContextElement(ItunesCaller) {
        companion object Key : kotlin.coroutines.CoroutineContext.Key<ItunesCaller>
    }

    private val turnLock = Any()
    private var turnBusy = false
    private val urgentLine = ArrayDeque<kotlinx.coroutines.CompletableDeferred<Unit>>()
    private val laterLine = ArrayDeque<kotlinx.coroutines.CompletableDeferred<Unit>>()
    private var lastItunesCallMs: Long? = null

    private suspend fun takeTurn(urgent: Boolean) {
        val waiter = synchronized(turnLock) {
            if (!turnBusy) {
                turnBusy = true
                return
            }
            kotlinx.coroutines.CompletableDeferred<Unit>().also { (if (urgent) urgentLine else laterLine).addLast(it) }
        }
        try {
            waiter.await()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            // Still queued: just leave. Already handed the turn (the release won the race): pass it on.
            val granted = synchronized(turnLock) { !urgentLine.remove(waiter) && !laterLine.remove(waiter) }
            if (granted) giveTurn()
            throw cancelled
        }
    }

    private fun giveTurn() {
        val next = synchronized(turnLock) {
            (urgentLine.removeFirstOrNull() ?: laterLine.removeFirstOrNull()).also { if (it == null) turnBusy = false }
        }
        next?.complete(Unit)
    }

    /** [block] in its iTunes turn; [urgent] by default from the caller's [ItunesCaller] (a release lookup is not). */
    private suspend fun <T> itunesTurn(urgent: Boolean? = null, block: suspend () -> T): T {
        val caller = kotlin.coroutines.coroutineContext[ItunesCaller]
        val first = urgent ?: caller?.urgent ?: false
        while (true) {
            caller?.visible?.first { it }
            takeTurn(first)
            if (caller?.visible?.value == false) {
                giveTurn()
                continue
            }
            try {
                val now = System.nanoTime() / 1_000_000
                lastItunesCallMs?.let { last -> (last + ITUNES_SPACING_MS - now).takeIf { it > 0 }?.let { kotlinx.coroutines.delay(it) } }
                return block()
            } finally {
                lastItunesCallMs = System.nanoTime() / 1_000_000
                giveTurn()
            }
        }
    }

    /** Row 1039 (review): an iTunes request made elsewhere (the namesake catalogue, the album page's deluxe lookup), in the same turn. */
    internal suspend fun <T> inItunesTurn(block: suspend () -> T): T = itunesTurn(block = block)

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * The Apple Music page of [name] from an iTunes `entity=musicArtist` search: the FIRST hit whose name is the same one (accents, case
     * and punctuation ignored) — iTunes lists the best-known artist of a shared name first. Its `artistLinkUrl` already carries the slug
     * and the store, so the page is fetched without a redirect. Null when no hit has exactly that name.
     * Owner 2026-12-16: the hits whose Apple artist id ([artistIdOf]) is in [excluding] are passed over — a namesake already tried.
     */
    internal fun pickArtistPageUrl(itunesBody: String, name: String, excluding: Set<String> = emptySet()): String? = runCatching {
        val wanted = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(name)
        if (wanted.isEmpty()) return@runCatching null
        json.parseToJsonElement(itunesBody.trim()).obj()?.get("results").arr().orEmpty()
            .mapNotNull { it.obj() }
            .filter { hit ->
                hit["wrapperType"].str() == "artist" &&
                    iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(hit["artistName"].str().orEmpty()) == wanted
            }
            .map { hit -> hit["artistLinkUrl"].str()?.substringBefore('?') }
            .firstOrNull { url -> url == null || artistIdOf(url) !in excluding }
            ?.takeIf { it.startsWith("https://music.apple.com/") }
    }.getOrNull()

    /** Row 1332: every hit of [itunesBody] with exactly [name] ([pickArtistPageUrl]'s rule), in iTunes' order. */
    internal fun pickArtistPageUrls(itunesBody: String, name: String): List<String> = runCatching {
        val wanted = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(name)
        if (wanted.isEmpty()) return@runCatching emptyList<String>()
        json.parseToJsonElement(itunesBody.trim()).obj()?.get("results").arr().orEmpty()
            .mapNotNull { it.obj() }
            .filter { hit ->
                hit["wrapperType"].str() == "artist" &&
                    iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(hit["artistName"].str().orEmpty()) == wanted
            }
            .mapNotNull { hit -> hit["artistLinkUrl"].str()?.substringBefore('?')?.takeIf { it.startsWith("https://music.apple.com/") } }
            .distinct()
    }.getOrDefault(emptyList())

    /** Owner 2026-12-16: the Apple artist id an artist page URL ends with (`…/artist/marcos-witt/6557918` → `6557918`). */
    internal fun artistIdOf(url: String): String = url.substringBefore('?').trimEnd('/').substringAfterLast('/')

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
        val seeAll = HashSet<Shelf>()
        val musicVideos = ArrayList<iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos.AppleVideo>()
        var bio: String? = null
        val essentials = ArrayList<Pair<Album, String?>>()
        for (section in sections) {
            val obj = section.obj() ?: continue
            val marker = obj["id"].str()?.substringAfter(".marker.", "")?.substringBefore('-').orEmpty()
            val items = obj["items"].arr().orEmpty().mapNotNull { it.obj() }
            if (marker == "ArtistDetailHeader" && bio == null) {
                bio = items.firstOrNull()?.get("bio").str()?.let(AppleMusicAlbumPage::plainText)?.takeIf { it.isNotBlank() }
            }
            val shelf = Shelf.entries.firstOrNull { it.marker == marker }
            if (shelf != null && obj["header"].obj()?.get("item").obj()?.get("titleLink").obj()?.get("url").str() != null) seeAll.add(shelf)
            when (marker) {
                "LiveAlbums" -> items.mapNotNullTo(live, ::albumOf)
                "AppearsOn" -> items.mapNotNullTo(appears, ::albumOf)
                "SimilarArtists" -> items.mapNotNullTo(similar, ::artistOf)
                "Albums" -> items.mapNotNullTo(studio, ::albumOf)
                "ArtistSingles" -> items.mapNotNullTo(singles, ::albumOf)
                "CompilationAlbums" -> items.mapNotNullTo(compilations, ::albumOf)
                "ArtistPlaylists" -> items.mapNotNullTo(playlists, ::playlistOf)
                "MusicVideos" -> items.mapNotNullTo(musicVideos, iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos::videoOf)
                // Row 1069: each item holds its album as a `horizontalLockup` (title, Apple's note as `subtitle`, the album's id).
                "Essentials" -> items.mapNotNullTo(essentials) { item ->
                    val lockup = item["horizontalLockup"].obj() ?: return@mapNotNullTo null
                    albumOf(lockup)?.let { it to lockup["subtitle"].str()?.trim() }
                }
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
            seeAll = seeAll,
            musicVideos = musicVideos.distinctBy { it.appleId },
            bio = bio,
            bioLanguage = bio?.let { AppleMusicAlbumPage.pageLanguage(html) },
            // As the latest release: the card carries no year, the same id on another shelf may.
            essentials = essentials.distinctBy { it.first.appleId }.map { (album, description) ->
                Essential(
                    appleId = album.appleId,
                    title = album.title,
                    description = description,
                    year = (studio + singles + live + compilations).firstOrNull { it.appleId == album.appleId && it.year != null }?.year,
                )
            },
        )
    }.getOrNull()

    /**
     * A shelf's «See All» page (`…/artist/{slug}/{id}/{view}`): its items in order, and whether Apple has more than this first page
     * (`nextIntent`: the rest is only served to Apple's own app, with its token — [completeFromLookup] fills in the releases). A
     * playlist's subtitle there is its description, not its curator: [Playlist.curator] is left out. Null when the page has another shape.
     */
    internal fun parseSeeAll(html: String): SeeAllPage? = runCatching {
        val raw = SERVER_DATA.find(html)?.groupValues?.get(1) ?: return@runCatching null
        val data = json.parseToJsonElement(raw).obj()?.get("data").arr()?.firstOrNull().obj()?.get("data").obj()
            ?: return@runCatching null
        val sections = data["sections"].arr() ?: return@runCatching null
        val items = sections.mapNotNull { it.obj() }.flatMap { section -> section["items"].arr().orEmpty().mapNotNull { it.obj() } }
        SeeAllPage(
            albums = items.mapNotNull(::albumOf).distinctBy { it.appleId },
            playlists = items.mapNotNull(::playlistOf).map { it.copy(curator = null) }.distinctBy { it.appleId },
            hasMore = data["nextIntent"].obj() != null,
        )
    }.getOrNull()

    /**
     * Owner 2026-12-03 («añade las playlists extra»): the playlists of Apple Music's public search page for [artistName]
     * (`music.apple.com/{cc}/search?term=…`, at most 21) that are the artist's own editorial ones — curated by Apple Music («Apple Music
     * Urbano Latino», «Apple Music Pop»…) and named after the artist (accents and case aside: «Bad Bunny: Deep Cuts», not «Sad Bunny»).
     * Null when the page does not have that shape.
     */
    internal fun parseSearchPlaylists(html: String, artistName: String): List<Playlist>? = runCatching {
        val sections = sectionsOf(html) ?: return@runCatching null
        val fold = iad1tya.echo.music.ui.screens.artist.ArtistDiscography::fold
        val artist = fold(artistName)
        if (artist.isEmpty()) return@runCatching emptyList()
        val shelves = sections.mapNotNull { it.obj() }
        // Review fix: «Prince» is not «Prince Royce» — a longer artist name of the same page holding this one rules its playlists out.
        val longer = shelves.filter { it["id"].str().orEmpty().contains("artist") }
            .flatMap { section -> section["items"].arr().orEmpty().mapNotNull { it.obj()?.let(::artistOf)?.name?.let(fold) } }
            .filter { it != artist && " $it ".contains(" $artist ") }
            .distinct()
        shelves.filter { it["id"].str().orEmpty().contains("playlist") }
            .flatMap { section -> section["items"].arr().orEmpty().mapNotNull { it.obj()?.let(::playlistOf) } }
            .filter { playlist ->
                val title = fold(playlist.title)
                playlist.curator?.startsWith("Apple Music") == true && leadsWithArtist(playlist.title, artistName) &&
                    longer.none { " $title ".contains(" $it ") }
            }
            .distinctBy { it.appleId }
    }.getOrNull()

    /** What may follow the artist's name at the head of an Apple playlist title («Bad Bunny Essentials», «Juanes Esenciales»…). */
    private val AFTER_ARTIST_WORDS = setOf(
        "essentials", "essential", "esenciales", "esencial", "imprescindibles", "video", "videos", "radio", "live", "hits", "exitos",
        "love", "deep", "set", "setlist", "playlist", "mix", "en",
    )

    /**
     * Review fix: [title] starts with the WHOLE artist name — followed by nothing, «:», a possessive («Bad Bunny’s …») or a word of
     * [AFTER_ARTIST_WORDS] — so «Selena» never takes «Selena Gomez Essentials».
     */
    internal fun leadsWithArtist(title: String, artistName: String): Boolean {
        fun plain(text: String) = java.text.Normalizer.normalize(text.trim().lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        val head = plain(title)
        val name = plain(artistName)
        if (name.isEmpty() || !head.startsWith(name)) return false
        val rest = head.substring(name.length)
        if (rest.isEmpty() || rest.startsWith(":") || rest.startsWith("’s") || rest.startsWith("'s")) return true
        if (!rest.startsWith(" ")) return false
        val next = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(rest).substringBefore(' ')
        return next in AFTER_ARTIST_WORDS
    }

    /** [preview] (the artist page's first items) completed by its [seeAll] page: that page's order, then any preview item it lacks. */
    internal fun <T> withSeeAll(preview: List<T>, seeAll: List<T>, id: (T) -> String): List<T> {
        if (seeAll.isEmpty()) return preview
        val ids = seeAll.mapTo(HashSet(), id)
        return seeAll + preview.filter { id(it) !in ids }
    }

    private val SINGLE_OR_EP = Regex("""\s+-\s+(?:Single|EP)\s*$""", RegexOption.IGNORE_CASE)
    private val ITUNES_ARTWORK_SIZE = Regex("""/\d+x\d+bb\.(?:jpg|png)$""")

    /** The same release title for [completeFromLookup]: edition words, brackets and the « - Single» tail aside. */
    private fun titleKey(title: String): String =
        iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.albumKey(SINGLE_OR_EP.replace(title, "")) +
            if (iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.isLive(title)) "|live" else ""

    /**
     * The title of a compilation, in any of the artist page's stores' languages: «Greatest Hits», «The Essential…», «…Collection»,
     * «Vol. 6», «The Columbia Years», «Grandes Éxitos», «Lo Mejor de…». Measured on Frank Sinatra's and Michael Jackson's real us
     * shelves (2026-12-03): 25 of Sinatra's 71 collections past Apple's 20 (every «The Columbia Years», «The Essential…», «Best of
     * Duets»; no studio album) and the one of Michael Jackson's two that says so; among their 36 «Albums» only three collections Apple
     * files there say it too.
     */
    private val COMPILATION_TITLE = Regex(
        """\b(?:best|greatest|hits|essential|essentials|collection|anthology|gold|complete|vol|volume|definitive|ultimate|""" +
            """number ones|retrospective|classic|exitos|lo mejor|coleccion|antologia|grandes)\b|\bthe \w+ years\b""",
    )

    internal fun looksLikeCompilation(title: String): Boolean =
        COMPILATION_TITLE.containsMatchIn(iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(title))

    /**
     * Review fix: the titles that can only be a compilation — essential(s) / esenciales, best of, «lo mejor de <someone>» (not a
     * first-person «Lo Mejor de Mí»), greatest hits, grandes éxitos, «N éxitos», serie platino / oro / gold / diamante, collection /
     * colección, anthology / antología, «the … years». «Vol. 2» or «Classic …» are no proof: [looksLikeCompilation] only.
     */
    private val SURE_COMPILATION_TITLE = Regex(
        """\b(?:essentials?|esenciales|best of|greatest hits|grandes exitos|\d+ exitos|collection|coleccion|anthology|antologia)\b|""" +
            """\bserie (?:platino|oro|gold|diamante)\b|\bthe \w+ years\b""",
    )

    /** Review fix: «lo mejor de» is sure only followed by the artist's own name («Lo Mejor de Los Bukis»), never «… de Tu Vida». */
    internal fun isCompilationTitle(title: String, artistName: String? = null): Boolean {
        val folded = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(title)
        if (SURE_COMPILATION_TITLE.containsMatchIn(folded)) return true
        val artist = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(artistName.orEmpty())
        return artist.isNotEmpty() && " $folded ".contains(" lo mejor de $artist ")
    }

    /**
     * Apple's «See All» pages give a shelf's first 20 releases only; the artist's own collections from an iTunes
     * `lookup?id=<artist>&entity=album` answer ([lookupBody]) fill in the rest of the release shelves that have more ([overflowing]). A
     * collection credited to this artist ([artistId]) that no shelf has — not by id, nor as the same title — goes to its shelf: a
     * « - Single» / « - EP» to the singles, a live title to the live albums; any other to whichever of the albums and the compilations has
     * more — when both do, to the compilations if its title says it is one ([looksLikeCompilation]), else to the albums (Michael
     * Jackson's «Farewell My Summer Love»: only the compilations have more). One that would go to a shelf that is already complete is left
     * out as doubtful: Apple does not show it there (a catalogue duplicate, another edition).
     *
     * Round 6 («Aparece en» past 20): the same answer also lists other artists' collections the artist is on. One whose artist line
     * names this artist (a co-primary credit, «J Balvin & Bad Bunny») is filed on the artist's own shelves as above, as Apple does; any
     * other (a guest credit) goes to «Aparece en» when that shelf has more ([Shelf.APPEARS_ON] in [overflowing]), its artist line as
     * Apple's subtitle (the primary artist), newest first. Row 319: a guest record never lands on an own shelf. [lookupBodies]: one
     * answer, or two (the default order and `sort=recent`) when the first one hit iTunes' 200; their collections are joined. [sections]
     * unchanged when nothing overflows or no body is a lookup answer.
     */
    internal fun completeFromLookup(sections: Sections, overflowing: Set<Shelf>, artistId: String, lookupBody: String): Sections =
        completeFromLookup(sections, overflowing, artistId, listOf(lookupBody))

    internal fun completeFromLookup(sections: Sections, overflowing: Set<Shelf>, artistId: String, lookupBodies: List<String>): Sections =
        runCatching {
            if (overflowing.none { it != Shelf.PLAYLISTS }) return@runCatching sections
            val results = lookupBodies.flatMap { body ->
                runCatching { json.parseToJsonElement(body.trim()).obj()?.get("results").arr() }.getOrNull().orEmpty().mapNotNull { it.obj() }
            }
            if (results.isEmpty()) return@runCatching sections
            val artistName = results.firstOrNull { it["wrapperType"].str() == "artist" && it["artistId"].str() == artistId }
                ?.get("artistName").str() ?: sections.artistName
            val artistWords = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(artistName.orEmpty())
            val known = sections.studioAlbums + sections.singles + sections.liveAlbums + sections.compilations + sections.appearsOn
            val knownIds = known.mapTo(HashSet()) { it.appleId }
            val knownTitles = known.mapTo(HashSet()) { titleKey(it.title) }
            val added = HashMap<Shelf, MutableList<Pair<Album, String>>>()
            for (result in results) {
                if (result["wrapperType"].str() != "collection") continue
                val id = result["collectionId"].str() ?: continue
                val title = result["collectionName"].str()?.trim() ?: continue
                if (id in knownIds) continue
                val credit = result["artistName"].str()?.trim().orEmpty()
                val own = result["artistId"].str() == artistId
                // Review fix: one of the primary names, whole — never a guest after «feat.» in the same line («Farruko, Nicki Minaj &
                // Bad Bunny feat. 21 Savage & Rvssian» is no record of 21 Savage's own).
                // Review fix: an artist whose name holds a separator («Wisin & Yandel», «Mau y Ricky») is found whole in the head too.
                val head = credit.split(GUEST_CREDIT, limit = 2).first()
                val coPrimary = !own && artistWords.isNotEmpty() && (
                    artistWords in iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.creditNames(head) ||
                        " ${iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(head)} ".contains(" $artistWords ")
                    )
                val key = titleKey(title)
                if (key.isEmpty() || key.startsWith("|")) continue
                val shelf = when {
                    !own && !coPrimary -> Shelf.APPEARS_ON
                    SINGLE_OR_EP.containsMatchIn(title) -> Shelf.SINGLES
                    iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.isLive(title) -> Shelf.LIVE
                    // Review fix: a title that can only be a compilation («Grandes Éxitos», «20 Éxitos», «Serie Platino», «The
                    // Essential…») is one, even when Apple's compilations shelf is complete (after Apple's own, never in «Álbumes»).
                    isCompilationTitle(title, artistName) -> Shelf.COMPILATIONS
                    // Otherwise only the shelf that has more can take it; the looser pattern decides only when both have more (a studio
                    // «… Vol. 2» or «Lo Mejor de Mí» stays an album when only the albums have more).
                    Shelf.ALBUMS in overflowing && Shelf.COMPILATIONS in overflowing ->
                        if (looksLikeCompilation(title)) Shelf.COMPILATIONS else Shelf.ALBUMS
                    Shelf.ALBUMS in overflowing -> Shelf.ALBUMS
                    else -> Shelf.COMPILATIONS
                }
                val sure = shelf == Shelf.COMPILATIONS && isCompilationTitle(title, artistName)
                if ((shelf !in overflowing && !sure) || !knownTitles.add(key)) continue
                knownIds.add(id)
                val artwork = result["artworkUrl100"].str()?.takeIf { ITUNES_ARTWORK_SIZE.containsMatchIn(it) }
                    ?.replace(ITUNES_ARTWORK_SIZE, "/{w}x{h}{c}.{f}")
                val date = result["releaseDate"].str().orEmpty()
                val year = date.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
                // An «Aparece en» album's subtitle is its primary artist (as on Apple's shelf); an own one's, its year.
                val subtitle = if (shelf == Shelf.APPEARS_ON) credit.ifEmpty { null } else year
                val guestYear = year?.toIntOrNull()?.takeIf { shelf == Shelf.APPEARS_ON }
                added.getOrPut(shelf) { ArrayList() }.add(Album(id, title, subtitle, artwork, guestYear) to date)
            }
            fun newestFirst(shelf: Shelf) = added[shelf].orEmpty().sortedByDescending { it.second }.map { it.first }
            sections.copy(
                studioAlbums = sections.studioAlbums + newestFirst(Shelf.ALBUMS),
                singles = sections.singles + newestFirst(Shelf.SINGLES),
                liveAlbums = sections.liveAlbums + newestFirst(Shelf.LIVE),
                compilations = sections.compilations + newestFirst(Shelf.COMPILATIONS),
                appearsOn = sections.appearsOn + newestFirst(Shelf.APPEARS_ON),
            )
        }.getOrDefault(sections)

    /** Where an artist line's guests start: «feat.», «ft.», «featuring», «with», «con». Row 1239 (seventh review): also cuts a store's
     *  «Aparece en» credit to its leads ([iad1tya.echo.music.ui.screens.artist.ArtistExtraSources.withoutOwnStoreGuests]). */
    internal val GUEST_CREDIT = Regex("""(?:\s+|\s*[(\[]\s*)(?:feat\.?|ft\.?|featuring|with|con)(?=[\s.])\s*""", RegexOption.IGNORE_CASE)

    /** How many collections an iTunes lookup answer lists (200 = iTunes' cap: there may be more). */
    internal fun lookupCollections(body: String): Int = runCatching {
        json.parseToJsonElement(body.trim()).obj()?.get("results").arr().orEmpty().count { it.obj()?.get("wrapperType").str() == "collection" }
    }.getOrDefault(0)

    /** iTunes' cap on a lookup's related collections: an answer with this many is asked again newest first (`sort=recent`). */
    internal const val LOOKUP_CAP = 200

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
        // Round 7: a Spotify release among Apple's carries Spotify's own (fixed-size) cover.
        if (template != null && template.startsWith("https://i.scdn.co/")) return template
        // Owner 2026-12-08: a Deezer release among Apple's carries Deezer's own (fixed-size) cover too.
        if (template != null && template.startsWith("https://") && runCatching { java.net.URI(template).host }.getOrNull()?.endsWith(".dzcdn.net") == true) {
            return template
        }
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
     * Owner 2026-12-03: with [language] (the app's), the page is asked in it (`?l=`, Apple answers in the store's own language when it
     * does not have that one): its [Sections.bio] comes in it, the shelves' ids, years and markers do not change (measured on Coldplay's
     * us page, es-MX against en-US), only Apple's playlist titles and the item links' `?l=` do. [Sections.pageUrl] stays without it.
     */
    suspend fun fetch(artistName: String, country: String, language: String? = null, excluding: Set<String> = emptySet()): Sections? {
        val name = artistName.trim()
        if (name.isEmpty()) return Sections.EMPTY
        val found = findArtistPage(name, country, excluding) { store ->
            runCatching {
                itunesTurn(urgent = true) { client.get("https://itunes.apple.com/search") {
                    parameter("term", name)
                    parameter("entity", "musicArtist")
                    parameter("country", store)
                    parameter("limit", "5")
                } }
            }.getOrNull()?.let { search ->
                SearchAnswer(search.status.value, if (search.status.isSuccess()) runCatching { search.bodyAsText() }.getOrNull() else null)
            }
        } ?: return null
        val url = found.url ?: return Sections.EMPTY
        return fetchPage(url, name, language)?.copy(namesakeUrls = found.others)
    }

    /**
     * Row 1332: the Apple artist page at [url] (one of [fetch]'s), with no iTunes search. Null when the network failed; a page gone (404) or
     * of another shape is its lookup only ([lookupOnly]).
     */
    suspend fun fetchPage(url: String, artistName: String, language: String? = null): Sections? {
        val name = artistName.trim()
        val page = runCatching { client.get(url) { if (language != null) parameter("l", language) } }.getOrNull() ?: return null
        if (!page.status.isSuccess()) return if (page.status.value == 404) lookupOnly(url, name) else null
        val html = runCatching { page.bodyAsText() }.getOrNull() ?: return null
        return parse(html)?.copy(store = storeOf(url), pageUrl = url, artistName = name) ?: lookupOnly(url, name)
    }

    /** An iTunes search's HTTP status and body (null: its body could not be read, or the status is no success). */
    internal data class SearchAnswer(val status: Int, val body: String?)

    /**
     * What [findArtistPage] gave: the artist page URL, or null when no store has an artist of exactly that name. Row 1332: [others], the
     * other hits with that exact name in the same answer (none of [findArtistPage]'s `excluding`).
     */
    internal data class PageFound(val url: String?, val others: List<String> = emptyList())

    /**
     * The page [fetch] reads: [pickArtistPageUrl] (the hits in [excluding] passed over) in the [country] store, else the `us` one — a
     * store iTunes does not serve (400) or, owner 2026-12-16, one with no artist of that exact name there. Null when the network failed
     * ([search] null, an unreadable body or any other status).
     */
    internal suspend fun findArtistPage(
        name: String,
        country: String,
        excluding: Set<String>,
        search: suspend (store: String) -> SearchAnswer?,
    ): PageFound? {
        val stores = listOf(country.lowercase().ifBlank { "us" }, "us").distinct()
        for (store in stores) {
            val answer = search(store) ?: return null
            // A store iTunes does not serve answers 400: try the US one. Any other failure is the network's.
            if (answer.status !in 200..299) {
                if (answer.status == 400 && store != "us") continue
                return null
            }
            val body = answer.body ?: return null
            pickArtistPageUrl(body, name, excluding)?.let { url ->
                val others = pickArtistPageUrls(body, name).filter { it != url && artistIdOf(it) !in excluding }
                return PageFound(url, others)
            }
        }
        return PageFound(null)
    }

    /** No Apple page for the artist iTunes knows at [url]: only its lookup, for «Aparece en» ([Sections.lookupOnly]). */
    internal fun lookupOnly(url: String, name: String): Sections =
        Sections.EMPTY.copy(store = storeOf(url), pageUrl = url, artistName = name, lookupOnly = true)

    /**
     * [sections] after [complete], and whether every request answered. A partial result keeps what it read and what is still owed: the
     * «See All» pages that went unanswered ([pending]), the shelves known to have more than 20 ([overflowing]) and whether the iTunes
     * lookup is still to be read ([lookupDone]) — handed back to [complete], only those are asked again.
     */
    data class Completed(
        val sections: Sections,
        val complete: Boolean,
        val pending: Set<Shelf> = emptySet(),
        val overflowing: Set<Shelf> = emptySet(),
        val lookupDone: Boolean = true,
        /** Whether the search page's extra playlists were read (or are not needed). */
        val searchDone: Boolean = true,
    )

    /** Artist pages read in full this session, by page URL (each a few hundred titles and ids at most); cleared when it reaches [MAX_COMPLETED]. */
    private val completedCache = java.util.concurrent.ConcurrentHashMap<String, Sections>()
    private const val MAX_COMPLETED = 32

    /**
     * Round 4 («quiero todas»): [sections] with every shelf that has a «See All» page ([Sections.seeAll]) read in full from it — one
     * request per such shelf, at most six, none for an artist whose shelves all fit on the page — and, when a release shelf has more than
     * its first 20 there, one iTunes lookup of the artist's collections ([completeFromLookup]). A request that failed leaves its shelf as
     * the artist page had it and the result not [Completed.complete]; given back as [previous], only what it still owes is asked again
     * (the lookup once every «See All» page answered: it files what they lack). A complete result is kept for the session. Never throws.
     * Round 6: the lookup also when only «Aparece en» has more (it lists the records the artist is a guest on), asked again newest
     * first when it hits iTunes' [LOOKUP_CAP]. Round 6 («añade las playlists extra»): when the playlists' «See All» page has more than it
     * shows, one request to Apple Music's public search page adds the artist's other editorial playlists ([parseSearchPlaylists]).
     */
    suspend fun complete(sections: Sections, previous: Completed? = null): Completed =
        complete(
            sections, previous, { fetchSeeAll(it) }, { store, term -> fetchSearchPage(store, term) },
            { path -> iad1tya.echo.music.canvas.AppleMusicCatalog.get(path) },
        ) { artistId, store, recent ->
            runCatching {
                itunesTurn(urgent = true) { client.get("https://itunes.apple.com/lookup") {
                    parameter("id", artistId)
                    parameter("entity", "album")
                    parameter("limit", LOOKUP_CAP.toString())
                    parameter("country", store)
                    if (recent) parameter("sort", "recent")
                } }
            }.getOrNull()?.takeIf { it.status.isSuccess() }?.let { runCatching { it.bodyAsText() }.getOrNull() }
        }

    /**
     * [complete] with its requests given: a «See All» page by URL, the search page's HTML for a term in a store (null: unanswered) and an
     * iTunes lookup body ([recent]: newest first; null: unanswered).
     */
    internal suspend fun complete(
        sections: Sections,
        previous: Completed?,
        fetchPage: suspend (String) -> SeeAllPage?,
        fetchSearch: suspend (store: String, term: String) -> String? = { _, _ -> "" },
        fetchView: suspend (path: String) -> String? = { null },
        fetchLookup: suspend (artistId: String, store: String, recent: Boolean) -> String?,
    ): Completed {
        val page = sections.pageUrl ?: return Completed(sections, complete = true)
        if (previous == null) completedCache[page]?.let { return Completed(it, complete = true) }
        var out = previous?.sections ?: sections
        val pending = HashSet(previous?.pending ?: sections.seeAll)
        val overflowing = HashSet(previous?.overflowing ?: if (sections.lookupOnly) setOf(Shelf.APPEARS_ON) else emptySet())
        for (shelf in Shelf.entries) {
            if (shelf !in pending) continue
            val seeAll = fetchPage("$page/${shelf.view}") ?: continue
            pending.remove(shelf)
            if (seeAll.hasMore) overflowing.add(shelf)
            out = when (shelf) {
                Shelf.ALBUMS -> out.copy(studioAlbums = withSeeAll(out.studioAlbums, seeAll.albums) { it.appleId })
                Shelf.SINGLES -> out.copy(singles = withSeeAll(out.singles, seeAll.albums) { it.appleId })
                Shelf.LIVE -> out.copy(liveAlbums = withSeeAll(out.liveAlbums, seeAll.albums) { it.appleId })
                Shelf.COMPILATIONS -> out.copy(compilations = withSeeAll(out.compilations, seeAll.albums) { it.appleId })
                Shelf.APPEARS_ON -> out.copy(appearsOn = withSeeAll(out.appearsOn, seeAll.albums) { it.appleId })
                Shelf.PLAYLISTS -> {
                    // The artist page's entry keeps its curator (the see-all page only has the description there).
                    val onPage = out.playlists.associateBy { it.appleId }
                    out.copy(playlists = withSeeAll(out.playlists, seeAll.playlists.map { onPage[it.appleId] ?: it }) { it.appleId })
                }
            }
        }
        var lookupDone = previous?.lookupDone ?: false
        if (pending.isEmpty() && !lookupDone) {
            // Owner 2026-12-21: a shelf past its «See All» page's 20 is read whole, in Apple's order, from Apple's catalog; only a shelf
            // Apple's catalog did not answer is still filled from the iTunes lookup.
            for (shelf in Shelf.entries) {
                if (sections.lookupOnly || shelf == Shelf.PLAYLISTS || shelf !in overflowing) continue
                val artistId = page.substringAfterLast('/')
                val (whole, ended) = readView("/v1/catalog/${sections.store}/artists/$artistId/view/${shelf.view}", shelf, fetchView) ?: continue
                val shown = when (shelf) {
                    Shelf.ALBUMS -> out.studioAlbums
                    Shelf.SINGLES -> out.singles
                    Shelf.LIVE -> out.liveAlbums
                    Shelf.COMPILATIONS -> out.compilations
                    else -> out.appearsOn
                }
                // Review fix: an answer with no more than the «See All» page already gave is no whole shelf (the lookup still fills it).
                if (whole.size <= shown.size) continue
                // Review fix: a shelf Apple still had more of after the last page read keeps what was read and still takes the lookup.
                if (ended) overflowing.remove(shelf)
                out = when (shelf) {
                    Shelf.ALBUMS -> out.copy(studioAlbums = withSeeAll(out.studioAlbums, whole) { it.appleId })
                    Shelf.SINGLES -> out.copy(singles = withSeeAll(out.singles, whole) { it.appleId })
                    Shelf.LIVE -> out.copy(liveAlbums = withSeeAll(out.liveAlbums, whole) { it.appleId })
                    Shelf.COMPILATIONS -> out.copy(compilations = withSeeAll(out.compilations, whole) { it.appleId })
                    Shelf.APPEARS_ON -> out.copy(appearsOn = withSeeAll(out.appearsOn, whole) { it.appleId })
                    Shelf.PLAYLISTS -> out
                }
            }
            if (overflowing.none { it != Shelf.PLAYLISTS }) {
                lookupDone = true
            } else {
                val artistId = page.substringAfterLast('/')
                val body = fetchLookup(artistId, sections.store, false)
                // At iTunes' cap, the newest ones are asked too: Drake (us) lists 225 collections, 200 a call.
                val bodies = when {
                    body == null -> null
                    lookupCollections(body) < LOOKUP_CAP -> listOf(body)
                    else -> fetchLookup(artistId, sections.store, true)?.let { listOf(body, it) }
                }
                if (bodies != null) {
                    out = completeFromLookup(out, overflowing, artistId, bodies)
                    lookupDone = true
                }
            }
        }
        var searchDone = previous?.searchDone ?: false
        if (Shelf.PLAYLISTS !in pending && !searchDone) {
            val name = sections.artistName?.trim().orEmpty()
            if (Shelf.PLAYLISTS !in overflowing || name.isEmpty()) {
                searchDone = true
            } else {
                val html = fetchSearch(sections.store, name)
                if (html != null) {
                    val shown = out.playlists.mapTo(HashSet()) { it.appleId }
                    val extra = parseSearchPlaylists(html, name).orEmpty().filter { it.appleId !in shown }
                    if (extra.isNotEmpty()) out = out.copy(playlists = out.playlists + extra)
                    searchDone = true
                }
            }
        }
        val answered = pending.isEmpty() && lookupDone && searchDone
        if (answered) {
            if (completedCache.size >= MAX_COMPLETED) completedCache.clear()
            completedCache[page] = out
        }
        return Completed(out, answered, pending, overflowing, lookupDone, searchDone)
    }

    /** Pages of one artist view read at most ([readView]): far past any discography Apple's «See All» pages were seen to cut. */
    private const val MAX_VIEW_PAGES = 50

    /**
     * Owner 2026-12-21: one artist view of Apple's catalog ([first]: its path), page after page by Apple's own `next`, in Apple's order,
     * and whether it was read to its end (false: Apple still had more after [MAX_VIEW_PAGES]); null when a page went unanswered or was
     * not a catalog answer.
     */
    internal suspend fun readView(first: String, shelf: Shelf, fetch: suspend (String) -> String?): Pair<List<Album>, Boolean>? {
        val albums = ArrayList<Album>()
        var path: String? = first
        repeat(MAX_VIEW_PAGES) {
            val current = path ?: return albums.distinctBy { it.appleId } to true
            val (items, next) = parseView(fetch(current) ?: return null, shelf) ?: return null
            albums += items
            path = next
        }
        return albums.distinctBy { it.appleId } to (path == null)
    }

    /**
     * One page of an artist view of Apple's catalog (`{"data":[{"id","type":"albums","attributes":{"name","artistName","releaseDate",
     * "artwork":{"url"}}}],"next":"/v1/…?offset=…"}`, Apple Music API «Get a Catalog Artist's Relationship View Directly by Name»): its
     * albums and the path of the next page; null for anything else. An «Aparece en» album's subtitle is its artist line (as on Apple's
     * shelf, with its year as [Album.guestYear]); another's, its year.
     */
    internal fun parseView(body: String, shelf: Shelf): Pair<List<Album>, String?>? = runCatching {
        val root = json.parseToJsonElement(body.trim()).obj() ?: return@runCatching null
        val data = root["data"].arr() ?: return@runCatching null
        val albums = data.mapNotNull { item ->
            val o = item.obj() ?: return@mapNotNull null
            if (o["type"].str() != "albums") return@mapNotNull null
            val id = o["id"].str() ?: return@mapNotNull null
            val attributes = o["attributes"].obj() ?: return@mapNotNull null
            val title = attributes["name"].str()?.trim() ?: return@mapNotNull null
            val year = attributes["releaseDate"].str()?.take(4)?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            val artwork = attributes["artwork"].obj()?.get("url").str()
            if (shelf == Shelf.APPEARS_ON) {
                Album(id, title, attributes["artistName"].str()?.trim(), artwork, year?.toIntOrNull())
            } else {
                Album(id, title, year, artwork)
            }
        }
        albums to root["next"].str()?.takeIf { it.startsWith("/v1/catalog/") }
    }.getOrNull()

    /** One «See All» page; null when the network failed, an empty page when Apple has none at that address. */
    private suspend fun fetchSeeAll(url: String): SeeAllPage? {
        val page = runCatching { client.get(url) }.getOrNull() ?: return null
        if (!page.status.isSuccess()) return if (page.status.value == 404) SeeAllPage(emptyList(), emptyList(), false) else null
        val html = runCatching { page.bodyAsText() }.getOrNull() ?: return null
        return parseSeeAll(html) ?: SeeAllPage(emptyList(), emptyList(), false)
    }

    /**
     * Owner 2026-12-09 («el Acerca de de algunos artistas sale vacío»): the bio of the artist page at [pageUrl] read in [language]
     * (one request) and the page's language — measured 2026-12-09: Lauren Daigle's es-MX page has no bio, her en-US one has. Null when
     * the network failed; no bio when Apple has none.
     */
    suspend fun bioIn(pageUrl: String, language: String): Pair<String?, String?>? {
        val page = runCatching { client.get(pageUrl) { parameter("l", language) } }.getOrNull() ?: return null
        if (!page.status.isSuccess()) return if (page.status.value == 404) null to null else null
        val html = runCatching { page.bodyAsText() }.getOrNull() ?: return null
        val sections = parse(html) ?: return null to null
        return sections.bio to sections.bioLanguage
    }

    /** Apple Music's public search page for [term] in [store] (one request, ~75 KB compressed); null when the network failed. */
    private suspend fun fetchSearchPage(store: String, term: String): String? {
        val page = runCatching { client.get("https://music.apple.com/$store/search") { parameter("term", term) } }.getOrNull() ?: return null
        if (!page.status.isSuccess()) return if (page.status.value == 404) "" else null
        return runCatching { page.bodyAsText() }.getOrNull()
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
            itunesTurn { client.get("https://itunes.apple.com/lookup") {
                parameter("id", appleId)
                parameter("entity", "song")
                parameter("limit", "200")
                parameter("country", store)
            } }
        }.getOrNull() ?: return null
        if (!response.status.isSuccess()) return null
        val body = runCatching { response.bodyAsText() }.getOrNull() ?: return null
        return parseReleaseLookup(body) ?: Release(appleId, "", null, emptyList())
    }
}
