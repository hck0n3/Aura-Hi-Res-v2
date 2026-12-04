package iad1tya.echo.music.utils

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlin.math.abs

/**
 * Owner 2026-12-03 («Créditos de la canción»): the performers, the composers and lyricists, and the production and engineering credits of
 * a song, from Apple Music's PUBLIC song page (`music.apple.com/{cc}/song/{slug}/{id}`, no token; the role names come in the store's
 * language). The song is found with the iTunes Search API by artist + title (+ the closest duration), or Apple's search page when iTunes
 * does not list it. Asked when the song's «Información» opens or the player's «Créditos» under the lyrics scrolls into view; any failure
 * means «no credits» and the sheet stays as it was.
 * Nothing here is logged (titles and artists are user data, AGENTS rule 4).
 */
object AppleMusicSongCredits {

    @kotlinx.serialization.Serializable
    data class Credit(val name: String, val roles: List<String>)

    /**
     * [albumUrl]: the public page of the Apple album the song is on (`music.apple.com/{cc}/album/{slug}/{id}`), the song page's own
     * link; null when the page has none. The player's «Sobre el álbum» reads that album's notes from it.
     */
    @kotlinx.serialization.Serializable
    data class Credits(
        val performers: List<Credit>,
        val writers: List<Credit>,
        val production: List<Credit>,
        val albumUrl: String? = null,
    ) {
        val isEmpty: Boolean get() = performers.isEmpty() && writers.isEmpty() && production.isEmpty()

        companion object {
            val NONE = Credits(emptyList(), emptyList(), emptyList())
        }
    }

    /** One Apple song: its id, the song page and (iTunes only) its duration. */
    data class SongHit(val appleId: String, val title: String, val artist: String, val pageUrl: String, val durationMs: Long?)

    /** Songs remembered for the session, the most recently asked kept (the sheet is opened by hand, a song at a time). */
    private const val CACHE_SIZE = 50
    private val cache = object : LinkedHashMap<String, Credits>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Credits>?): Boolean = size > CACHE_SIZE
    }

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val ALBUM_TRACK_URL = Regex("""^https://music\.apple\.com/([a-z]{2})/album/([^/?]+)/\d+\?(?:.*&)?i=(\d+)""")

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

    /**
     * The song page of a track that iTunes and the search page link inside its album
     * (`music.apple.com/mx/album/kloufrens/1787022393?i=1787023297` → `music.apple.com/mx/song/kloufrens/1787023297`).
     */
    internal fun songPageUrl(albumTrackUrl: String): String? {
        val m = ALBUM_TRACK_URL.find(albumTrackUrl) ?: return null
        val (store, slug, id) = m.destructured
        return "https://music.apple.com/$store/song/$slug/$id"
    }

    /** The songs of an iTunes search answer; null when it is not an iTunes answer. */
    internal fun parseItunesSongs(body: String): List<SongHit>? = runCatching {
        val results = json.parseToJsonElement(body.trim()).obj()?.get("results").arr() ?: return@runCatching null
        results.mapNotNull { it.obj() }.mapNotNull { o ->
            if (o["wrapperType"].str() != "track" || o["kind"].str() != "song") return@mapNotNull null
            val id = o["trackId"].str() ?: return@mapNotNull null
            val title = o["trackName"].str() ?: return@mapNotNull null
            val page = o["trackViewUrl"].str()?.let(::songPageUrl) ?: return@mapNotNull null
            SongHit(id, title.trim(), o["artistName"].str().orEmpty().trim(), page, (o["trackTimeMillis"] as? JsonPrimitive)?.longOrNull)
        }
    }.getOrNull()

    /** The songs of Apple's public search page (no duration there). */
    internal fun parseSearchPageSongs(html: String): List<SongHit>? = runCatching {
        val sections = AppleMusicAlbumPage.pageSections(html) ?: return@runCatching null
        sections.filter { it["id"].str()?.startsWith("track-section - song") == true }
            .flatMap { it["items"].arr().orEmpty().mapNotNull { item -> item.obj() } }
            .mapNotNull { item ->
                val descriptor = item["contentDescriptor"].obj() ?: return@mapNotNull null
                if (descriptor["kind"].str() != "song") return@mapNotNull null
                val id = descriptor["identifiers"].obj()?.get("storeAdamID").str() ?: return@mapNotNull null
                val page = descriptor["url"].str()?.let(::songPageUrl) ?: return@mapNotNull null
                val title = item["title"].str() ?: return@mapNotNull null
                val artist = item["subtitleLinks"].arr().orEmpty().mapNotNull { it.obj()?.get("title").str() }.joinToString(", ")
                SongHit(id, title.trim(), artist, page, null)
            }
    }.getOrNull()

    /**
     * The Apple song of a YouTube Music song: credited to [artist] and the same title ([AppleMusicAlbumPage.titleRank]: an exact title
     * beats a normalized one, and a live or acoustic version never stands for the studio one). Among equals the duration closest to
     * [durationSec] wins (unknown on either side: Apple's order).
     */
    internal fun pickSong(hits: List<SongHit>, title: String, artist: String, durationSec: Int?): SongHit? {
        val wantedMs = durationSec?.takeIf { it > 0 }?.times(1000L)
        return hits.asSequence()
            .filter { AppleMusicAlbumPage.sameArtist(it.artist, artist) }
            .map { it to AppleMusicAlbumPage.titleRank(it.title, title) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<SongHit, Int>> { it.second }
                    .thenBy { (hit, _) -> if (wantedMs == null || hit.durationMs == null) 0L else abs(hit.durationMs - wantedMs) },
            )
            .firstOrNull()?.first
    }

    /**
     * The three credit groups of a public song page (a group Apple does not list is empty) and its album's page; null when the page
     * has another shape.
     */
    internal fun parseCredits(html: String): Credits? {
        val sections = AppleMusicAlbumPage.pageSections(html) ?: return null
        val header = sections.firstOrNull { it["itemKind"].str() == "songDetailHeader" } ?: return null
        fun group(id: String): List<Credit> =
            sections.firstOrNull { it["id"].str() == id }?.get("items").arr().orEmpty()
                .mapNotNull { it.obj() }
                .mapNotNull { item ->
                    val name = item["name"].str()?.trim() ?: return@mapNotNull null
                    Credit(name, item["roleNames"].arr().orEmpty().mapNotNull { it.str()?.trim() })
                }
                .distinctBy { it.name }
        // `…/album/{slug}/{albumId}?i={songId}`: the album, without the track.
        val albumUrl = header["items"].arr()?.firstOrNull().obj()?.get("contentDescriptor").obj()?.get("url").str()
            ?.substringBefore('?')
            ?.takeIf { it.startsWith("https://music.apple.com/") && "/album/" in it }
        return Credits(group("performer"), group("composer-and-lyrics"), group("production-and-engineering"), albumUrl)
    }

    /** The credits this session already has for YouTube song [videoId] ([Credits.NONE] included); null when not asked yet. */
    fun cached(videoId: String): Credits? = synchronized(cache) { cache[videoId] }

    /**
     * The credits of YouTube song [videoId] ([title] by [artist], [durationSec]) in the [country] store (`us` when iTunes does not
     * serve it). Null when the network failed (asked again next time the sheet opens); [Credits.NONE] when Apple has no such song or no
     * credits. Two requests (the iTunes search, ~10 KB, and the song page, ~25 KB compressed), three when iTunes does not list the
     * song (Apple's search page, ~40 KB). Never throws. Owner 2026-12-03: with [language] (the app's) the song page is asked in it
     * (`?l=`), so the role names come in the app's language when Apple has it, not only in the store's.
     */
    suspend fun fetch(
        videoId: String,
        title: String,
        artist: String,
        durationSec: Int?,
        country: String,
        language: String? = null,
        disk: CompletedDataStore? = null,
    ): Credits? {
        cached(videoId)?.let { return it }
        // Owner 2026-12-04: with [disk], the credits are kept on the phone ([AppleInfoDisk]): read less than a day ago, no request; older
        // ones only paint ([kept]), never given here. File I/O: call off the main thread.
        if (disk == null) return fetchLive(videoId, title, artist, durationSec, country, language)
        val file = AppleInfoDisk.creditsFile(videoId, language) ?: return fetchLive(videoId, title, artist, durationSec, country, language)
        val kept = AppleInfoDisk.read(disk, file, Credits.serializer())
        if (kept != null && kept.fresh(System.currentTimeMillis())) return kept.value.also { synchronized(cache) { cache[videoId] = it } }
        val live = fetchLive(videoId, title, artist, durationSec, country, language)
        live?.let { AppleInfoDisk.write(disk, file, Credits.serializer(), it, kept) { credits -> credits.isEmpty } }
        // Review fix: an answer with no credits never replaces the ones kept — for the session too (the cards stay on a reopening).
        if (live != null && live.isEmpty && kept != null && !kept.value.isEmpty) {
            return kept.value.also { synchronized(cache) { cache[videoId] = it } }
        }
        return live
    }

    /** The credits kept on the phone for [videoId] in [language] (fresh or not), to show at once; null when none. File I/O. */
    fun kept(disk: CompletedDataStore, videoId: String, language: String?): Credits? =
        AppleInfoDisk.creditsFile(videoId, language)?.let { AppleInfoDisk.read(disk, it, Credits.serializer()) }?.value?.takeIf { !it.isEmpty }

    /** [fetch]'s requests. */
    private suspend fun fetchLive(videoId: String, title: String, artist: String, durationSec: Int?, country: String, language: String?): Credits? {
        if (title.isBlank() || artist.isBlank()) return Credits.NONE
        val store = country.lowercase().ifBlank { "us" }
        val term = "$artist $title"
        fun searchParams(cc: String) = mapOf("term" to term, "entity" to "song", "country" to cc, "limit" to "10")
        var usedStore = store
        var body = AppleMusicAlbumPage.getText("https://itunes.apple.com/search", searchParams(store))
        if (body == null && store != "us") {
            usedStore = "us"
            body = AppleMusicAlbumPage.getText("https://itunes.apple.com/search", searchParams("us"))
        }
        val hits = body?.let(::parseItunesSongs) ?: return null
        var hit = pickSong(hits, title, artist, durationSec)
        if (hit == null) {
            val page = AppleMusicAlbumPage.getText("https://music.apple.com/$usedStore/search", mapOf("term" to term)) ?: return null
            hit = parseSearchPageSongs(page)?.let { pickSong(it, title, artist, null) }
        }
        val credits = if (hit == null) {
            Credits.NONE
        } else {
            val html = AppleMusicAlbumPage.getText(hit.pageUrl, language?.let { mapOf("l" to it) }.orEmpty()) ?: return null
            parseCredits(html) ?: Credits.NONE
        }
        synchronized(cache) { cache[videoId] = credits }
        return credits
    }
}
