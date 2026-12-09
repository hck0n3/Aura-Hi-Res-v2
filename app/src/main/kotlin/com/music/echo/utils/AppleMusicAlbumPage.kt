package iad1tya.echo.music.utils

import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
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
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Owner 2026-12-03 («aprovechar Apple Music»): what the album page learns from Apple Music about a YouTube Music album — the editor notes
 * («Acerca de este álbum» when YouTube has no description), the exact release date and the copyright line (the meta line), and whether
 * Apple offers it in Lossless, Hi-Res Lossless or Dolby Atmos (an informative label about APPLE's catalogue, never about what Aura plays).
 *
 * No token: the album is found with the public iTunes Search API (by artist + normalized title + year, the normalizers of
 * [ArtistExtraSources]) or, when iTunes does not list it, Apple's public search page; the notes and the audio badges come from the public
 * album page (`<script id="serialized-server-data">`), like [AppleMusicArtistPage]. Defensive by design: any surprise is «no Apple data»
 * and the page stays as it is today. Nothing here is logged (titles and artists are user data, AGENTS rule 4).
 */
object AppleMusicAlbumPage {

    data class AudioBadges(val lossless: Boolean, val hiResLossless: Boolean, val dolbyAtmos: Boolean) {
        val any: Boolean get() = lossless || hiResLossless || dolbyAtmos

        /**
         * The owner's label (2026-12-03): only Hi-Res Lossless and Dolby Atmos — plain Lossless is nearly the whole Apple catalogue and
         * would say nothing. Apple's own names, which its Spanish store keeps too. Empty when neither.
         */
        val highlights: List<String>
            get() = listOfNotNull("Hi-Res Lossless".takeIf { hiResLossless }, "Dolby Atmos".takeIf { dolbyAtmos })

        companion object {
            val NONE = AudioBadges(lossless = false, hiResLossless = false, dolbyAtmos = false)
        }
    }

    /** One Apple album: an iTunes hit (or a search-page item completed by an iTunes lookup). */
    data class Hit(
        val appleId: String,
        val title: String,
        val artist: String,
        val url: String,
        val releaseDate: LocalDate?,
        val copyright: String?,
        /** Row 1039: iTunes' `trackCount`; null when the answer has none (Apple's search page). */
        val trackCount: Int? = null,
    )

    /** What the public album page adds to a [Hit]; [language] is the one the page is written in (its `<html lang>`). */
    data class PageData(val notes: String?, val badges: AudioBadges, val language: String? = null)

    /** Everything the album page shows from Apple. [NOT_FOUND] when Apple has no such album. */
    data class Info(
        val appleId: String,
        val releaseDate: LocalDate?,
        val copyright: String?,
        val notes: String?,
        val badges: AudioBadges,
        /** The language [notes] are written in (the album page's `<html lang>`, «es-MX»); null when unknown. */
        val notesLanguage: String? = null,
        /** The album page (without a query): where [notesIn] reads the notes in another language. */
        val url: String? = null,
    ) {
        companion object {
            val NOT_FOUND = Info("", null, null, null, AudioBadges.NONE)
        }
    }

    private val SERVER_DATA =
        Regex("""<script[^>]*id="serialized-server-data"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
    private val HTML_LANG = Regex("""<html\b[^>]*\blang="([^"]+)"""")
    private val TAG = Regex("<[^>]+>")
    private val SPACES = Regex("[ \\t\\u00A0]+")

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

    /** By YouTube album id and language, for the session: a definitive answer (found or [Info.NOT_FOUND]) is not asked again. */
    private val cache = ConcurrentHashMap<String, Info>()

    /** The notes read in another language ([notesIn]), by Apple album id and language; an empty text = Apple has none in it. */
    private val notesCache = ConcurrentHashMap<String, Pair<String, String?>>()

    private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
    private fun JsonElement?.arr(): JsonArray? = this as? JsonArray
    private fun JsonElement?.str(): String? = (this as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
    private fun JsonElement?.bool(): Boolean = (this as? JsonPrimitive)?.booleanOrNull == true

    private fun dateOf(iso: String?): LocalDate? = iso?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    private fun withoutTracking(url: String): String = url.substringBefore('?')

    /** The same title: exactly (accents, case, punctuation and a «- Single»/«- EP» suffix ignored) or, a weaker match, by [ArtistExtraSources.albumKey] and the same liveness. */
    internal fun titleRank(appleTitle: String, ytTitle: String): Int {
        val apple = ExternalCatalog.itunesCollectionTitle(appleTitle)
        if (ArtistDiscography.fold(apple) == ArtistDiscography.fold(ytTitle)) return 2
        val key = ArtistExtraSources.albumKey(ytTitle)
        if (key.isNotEmpty() && ArtistExtraSources.albumKey(apple) == key && ArtistExtraSources.isLive(apple) == ArtistExtraSources.isLive(ytTitle)) return 1
        return 0
    }

    internal fun sameArtist(appleArtist: String, ytArtist: String): Boolean {
        val wanted = ArtistExtraSources.creditNames(ytArtist)
        return ArtistExtraSources.creditNames(appleArtist).any { it in wanted }
    }

    /** Same year, or one apart (Apple and YouTube Music date some re-issues a year apart — the rule of [ArtistExtraSources.sameLiveAlbum]); unknown on either side passes. */
    private fun sameYear(apple: LocalDate?, ytYear: Int?): Boolean =
        apple == null || ytYear == null || abs(apple.year - ytYear) <= 1

    private fun hitOf(o: JsonObject): Hit? {
        if (o["wrapperType"].str() != "collection") return null
        val id = o["collectionId"].str() ?: return null
        val title = o["collectionName"].str() ?: return null
        val url = o["collectionViewUrl"].str()?.let(::withoutTracking)?.takeIf { it.startsWith("https://music.apple.com/") } ?: return null
        return Hit(
            id, title.trim(), o["artistName"].str().orEmpty().trim(), url, dateOf(o["releaseDate"].str()), o["copyright"].str()?.trim(),
            o["trackCount"].str()?.toIntOrNull(),
        )
    }

    /**
     * Row 1039: Apple's album has about as many songs as the YouTube Music one — within 3, or 30 % of the larger — or either count is
     * unknown. Lauren Daigle's 8-clip «Lauren Daigle» bundle (YouTube Music) took the date, ℗ and Dolby Atmos of her 23-song album of
     * the same title and year; a standard edition against its deluxe (PARÉNTESIS 13 / 18) stays within it.
     */
    internal fun similarTrackCount(apple: Int?, youtube: Int?): Boolean {
        if (apple == null || youtube == null || apple <= 0 || youtube <= 0) return true
        return abs(apple - youtube) <= maxOf(3, maxOf(apple, youtube) * 3 / 10)
    }

    /**
     * Row 1039 (review): Apple's [appleTracks] hold [youtubeTitles] — nine in ten at least, the brackets of «(feat. …)» and accents,
     * case and punctuation aside: a deluxe edition of the YouTube album, not another release.
     */
    internal fun containsSongs(appleTracks: List<String>, youtubeTitles: List<String>): Boolean {
        if (youtubeTitles.isEmpty()) return false
        fun key(title: String) = ArtistDiscography.fold(title.replace(BRACKETS, " "))
        val apple = appleTracks.mapTo(HashSet(), ::key)
        return youtubeTitles.count { key(it) in apple } * 10 >= youtubeTitles.size * 9
    }

    private val BRACKETS = Regex("\\(.*?\\)|\\[.*?\\]")

    /** The song titles of an iTunes lookup answer (`entity=song`); null when it is not an iTunes answer. */
    internal fun parseTrackNames(body: String): List<String>? = runCatching {
        val results = json.parseToJsonElement(body.trim()).obj()?.get("results").arr() ?: return@runCatching null
        results.mapNotNull { it.obj() }.filter { it["wrapperType"].str() == "track" }.mapNotNull { it["trackName"].str() }
    }.getOrNull()

    /** Every album of an iTunes search or lookup answer; null when it is not an iTunes answer (an error page, a throttle). */
    internal fun parseItunes(body: String): List<Hit>? = runCatching {
        val results = json.parseToJsonElement(body.trim()).obj()?.get("results").arr() ?: return@runCatching null
        results.mapNotNull { it.obj()?.let(::hitOf) }
    }.getOrNull()

    /**
     * The Apple album of a YouTube Music album among [hits]: credited to [artist], the same title ([titleRank]) and year ([sameYear]).
     * An exact title wins over a normalized one, then the exact year; among equals, Apple's order. Row 1039: with [trackCount] (the
     * YouTube album's songs), only an album of about as many songs ([similarTrackCount]).
     */
    internal fun pickAlbum(hits: List<Hit>, title: String, artist: String, year: Int?, trackCount: Int? = null): Hit? =
        hits.asSequence()
            .filter { sameArtist(it.artist, artist) && sameYear(it.releaseDate, year) && similarTrackCount(it.trackCount, trackCount) }
            .map { it to titleRank(it.title, title) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Hit, Int>> { it.second }.thenByDescending { it.first.releaseDate?.year == year })
            .firstOrNull()?.first

    /** The `sections` of a public Apple Music page's serialized data; null when the page has another shape. */
    internal fun pageSections(html: String): List<JsonObject>? = runCatching {
        val raw = SERVER_DATA.find(html)?.groupValues?.get(1) ?: return@runCatching null
        json.parseToJsonElement(raw).obj()?.get("data").arr()?.firstOrNull().obj()
            ?.get("data").obj()?.get("sections").arr()?.mapNotNull { it.obj() }
    }.getOrNull()

    /** The albums of Apple's public search page ([Hit.releaseDate] and [Hit.copyright] unknown: an iTunes lookup completes them). */
    internal fun parseSearchPage(html: String): List<Hit>? = runCatching {
        val sections = pageSections(html) ?: return@runCatching null
        sections
            .filter { it["id"].str()?.startsWith("square-section - album") == true }
            .flatMap { it["items"].arr().orEmpty().mapNotNull { item -> item.obj() } }
            .mapNotNull { item ->
                val descriptor = item["contentDescriptor"].obj() ?: return@mapNotNull null
                if (descriptor["kind"].str() != "album") return@mapNotNull null
                val id = descriptor["identifiers"].obj()?.get("storeAdamID").str() ?: return@mapNotNull null
                val url = descriptor["url"].str()?.let(::withoutTracking)?.takeIf { it.startsWith("https://music.apple.com/") } ?: return@mapNotNull null
                val title = item["titleLinks"].arr()?.firstOrNull().obj()?.get("title").str() ?: return@mapNotNull null
                val artist = item["subtitleLinks"].arr().orEmpty().mapNotNull { it.obj()?.get("title").str() }.joinToString(", ")
                Hit(id, title.trim(), artist, url, null, null)
            }
    }.getOrNull()

    /** The editor notes (tags dropped, paragraphs kept) and the audio badges of a public album page; null when it has another shape. */
    internal fun parseAlbumPage(html: String): PageData? = runCatching {
        val sections = pageSections(html) ?: return@runCatching null
        val header = sections
            .firstOrNull { it["itemKind"].str() == "containerDetailHeaderLockup" }
            ?.get("items").arr()?.firstOrNull().obj() ?: return@runCatching null
        val notes = header["modalPresentationDescriptor"].obj()?.get("paragraphText").str()?.let(::plainText)
        val badges = header["audioBadges"].obj()?.let { b ->
            AudioBadges(lossless = b["lossless"].bool(), hiResLossless = b["hiResLossless"].bool(), dolbyAtmos = b["dolbyAtmos"].bool())
        } ?: AudioBadges.NONE
        PageData(notes?.takeIf { it.isNotBlank() }, badges, pageLanguage(html))
    }.getOrNull()

    /**
     * The language a public Apple Music page is written in (`<html lang="es-MX">`). Owner 2026-12-03: asked with `?l=<the app's
     * language>` the page comes in it when Apple has it (measured: the us store answers `l=es`, `es-419` and `es-ES` with its es-MX
     * page), else in the store's own; without the text in that language Apple leaves it out, it does not fill it with English.
     */
    internal fun pageLanguage(html: String): String? = HTML_LANG.find(html.take(2_000))?.groupValues?.get(1)?.takeIf { it.isNotBlank() }

    /** Apple's notes carry `<i>`/`<b>` tags and a few entities; the screen shows plain text. */
    internal fun plainText(html: String): String =
        html.replace(TAG, "")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
            .lines().joinToString("\n") { it.replace(SPACES, " ").trim() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()

    /** Whether [description] is [notes] (as the album page stored it), whitespace ignored: the «Fuente: Apple Music» line. */
    fun isSameText(description: String?, notes: String?): Boolean {
        if (description.isNullOrBlank() || notes.isNullOrBlank()) return false
        fun squash(s: String) = s.replace(TAG, "").filterNot { it.isWhitespace() }
        return squash(description) == squash(notes)
    }

    /** One GET; null on any failure or non-2xx answer (shared with [AppleMusicSongCredits]). */
    internal suspend fun getText(url: String, params: Map<String, String> = emptyMap()): String? = runCatching {
        val response = client.get(url) { params.forEach { (k, v) -> parameter(k, v) } }
        if (!response.status.isSuccess()) null else response.bodyAsText()
    }.getOrNull()

    /** [getText] with the HTTP status: (status, body only when it is a 2xx); null when the request itself failed. Never throws. */
    internal suspend fun getWithStatus(url: String, params: Map<String, String> = emptyMap()): Pair<Int, String?>? = runCatching {
        val response = client.get(url) { params.forEach { (k, v) -> parameter(k, v) } }
        response.status.value to (if (response.status.isSuccess()) response.bodyAsText() else null)
    }.getOrNull()

    /**
     * The Apple data of YouTube Music album [albumId] ([title] by [artist], [year]) in the [country] store (`us` when iTunes does not
     * serve it). Null when the network failed (asked again next time); [Info.NOT_FOUND] when Apple has no such album. At most four
     * requests, once per album and session: the iTunes search (~10 KB), Apple's search page and an iTunes lookup only when iTunes did
     * not list it, and the album page (~50 KB compressed). Never throws.
     * Owner 2026-12-04: with [disk], the answer is kept on the phone ([AppleInfoDisk]): one read less than a day ago is given without a
     * request; an older one only paints ([kept]) and is never given here. A page that could not be parsed, or that no longer shows notes
     * or Hi-Res / Atmos, keeps the ones stored for the same Apple album. File I/O: call off the main thread.
     */
    suspend fun fetch(
        albumId: String,
        title: String,
        artist: String?,
        year: Int?,
        country: String,
        language: String? = null,
        disk: CompletedDataStore? = null,
        trackCount: Int? = null,
        songTitles: List<String>? = null,
    ): Info? {
        val cacheKey = if (language == null) albumId else "$albumId|$language"
        cache[cacheKey]?.let { return it }
        if (disk == null) return fetchLive(albumId, title, artist, year, country, language, null, trackCount, songTitles)
        val file = AppleInfoDisk.albumFile(albumId, language)
            ?: return fetchLive(albumId, title, artist, year, country, language, null, trackCount, songTitles)
        val kept = AppleInfoDisk.read(disk, file, AppleInfoDisk.Album.serializer())?.takeIf(::matchedByCount)
        if (kept != null && kept.fresh(System.currentTimeMillis())) return infoOf(kept.value).also { cache[cacheKey] = it }
        val raw = fetchLive(albumId, title, artist, year, country, language, disk, trackCount, songTitles) ?: return null
        val stored = kept?.value?.takeIf { it.appleId.isNotEmpty() && it.appleId == raw.appleId }
        val live = if (stored != null && raw.notes == null && !raw.badges.any) {
            raw.copy(
                notes = stored.notes,
                notesLanguage = stored.notesLanguage,
                badges = AudioBadges(stored.lossless, stored.hiResLossless, stored.dolbyAtmos),
            ).also { cache[cacheKey] = it }
        } else {
            raw
        }
        // Row 1039 (review): marked as matched by song count only when there was a YouTube count to compare with.
        AppleInfoDisk.write(disk, file, AppleInfoDisk.Album.serializer(), keptOf(live, countChecked = trackCount != null), kept) { album ->
            album.appleId.isEmpty()
        }
        return live
    }

    /** The answer kept on the phone for [albumId] in [language] (fresh or not), only to paint at once; null when none. File I/O. */
    fun kept(disk: CompletedDataStore, albumId: String, language: String?): Info? =
        AppleInfoDisk.albumFile(albumId, language)?.let { AppleInfoDisk.read(disk, it, AppleInfoDisk.Album.serializer()) }
            ?.takeIf(::matchedByCount)?.value?.takeIf { it.appleId.isNotEmpty() }?.let(::infoOf)

    /**
     * Row 1039: an Apple album kept on the phone counts only when it was matched with the song-count rule ([similarTrackCount]); one
     * kept before it may be another edition (the bundle showing the album's ℗ and Dolby Atmos) and is asked again. «No such album» stays.
     */
    private fun matchedByCount(kept: AppleInfoDisk.Kept<AppleInfoDisk.Album>): Boolean =
        kept.value.appleId.isEmpty() || kept.value.countChecked

    private fun keptOf(info: Info, countChecked: Boolean) = AppleInfoDisk.Album(
        info.appleId, info.releaseDate?.toString(), info.copyright, info.notes, info.notesLanguage, info.url,
        info.badges.lossless, info.badges.hiResLossless, info.badges.dolbyAtmos, countChecked = countChecked,
    )

    private fun infoOf(album: AppleInfoDisk.Album) =
        if (album.appleId.isEmpty()) {
            Info.NOT_FOUND
        } else {
            Info(
                album.appleId, dateOf(album.releaseDate), album.copyright, album.notes,
                AudioBadges(album.lossless, album.hiResLossless, album.dolbyAtmos), album.notesLanguage, album.url,
            )
        }

    /** [fetch]'s requests; the page's notes in [language] are kept for the player's «Sobre el álbum» too ([AppleInfoDisk.notesFile]). */
    private suspend fun fetchLive(
        albumId: String,
        title: String,
        artist: String?,
        year: Int?,
        country: String,
        language: String?,
        disk: CompletedDataStore?,
        trackCount: Int?,
        songTitles: List<String>?,
    ): Info? {
        val cacheKey = if (language == null) albumId else "$albumId|$language"
        cache[cacheKey]?.let { return it }
        val name = artist?.trim().orEmpty()
        if (title.isBlank() || name.isEmpty()) return Info.NOT_FOUND
        val store = country.lowercase().ifBlank { "us" }
        val term = "$name $title"
        var searchBody = getText(
            "https://itunes.apple.com/search",
            mapOf("term" to term, "entity" to "album", "country" to store, "limit" to "25"),
        )
        var usedStore = store
        if (searchBody == null && store != "us") {
            usedStore = "us"
            searchBody = getText("https://itunes.apple.com/search", mapOf("term" to term, "entity" to "album", "country" to "us", "limit" to "25"))
        }
        val hits = searchBody?.let(::parseItunes) ?: return null
        var hit = pickAlbum(hits, title, name, year, trackCount)
        // Row 1039 (review): a deluxe edition of the YouTube album — more songs, every one of the YouTube album's among them — is it
        // too (one more request, only then); never for an album of clips ([songTitles] is only given for one that passes the check).
        val wider = if (hit == null && songTitles != null && trackCount != null) pickAlbum(hits, title, name, year) else null
        if (wider != null && (wider.trackCount ?: 0) > trackCount!!) {
            // Review 2: in the app's iTunes turn, as an urgent call (the album page is open).
            val tracks = kotlinx.coroutines.withContext(AppleMusicArtistPage.ItunesCaller(urgent = true)) {
                AppleMusicArtistPage.inItunesTurn {
                    getText(
                        "https://itunes.apple.com/lookup",
                        mapOf("id" to wider.appleId, "entity" to "song", "country" to usedStore, "limit" to "200"),
                    )
                }
            }?.let(::parseTrackNames) ?: return null
            if (containsSongs(tracks, songTitles!!)) hit = wider
        }
        if (hit == null) {
            // iTunes Search does not list every album (it missed Bad Bunny's «DeBÍ TiRAR MáS FOToS», 2026-12-03); Apple's own search does.
            val page = getText("https://music.apple.com/$usedStore/search", mapOf("term" to term)) ?: return null
            val candidate = parseSearchPage(page)?.let { pickAlbum(it, title, name, year = null) }
            if (candidate != null) {
                val lookup = getText("https://itunes.apple.com/lookup", mapOf("id" to candidate.appleId, "country" to usedStore)) ?: return null
                hit = parseItunes(lookup)?.firstOrNull { it.appleId == candidate.appleId }
                    ?.takeIf { sameYear(it.releaseDate, year) && similarTrackCount(it.trackCount, trackCount) }
            }
        }
        if (hit == null) return Info.NOT_FOUND.also { cache[cacheKey] = it }
        val page = getText(hit.url, language?.let { mapOf("l" to it) }.orEmpty()) ?: return null
        val parsed = parseAlbumPage(page)
        if (disk != null && language != null && parsed != null) keepNotes(disk, hit.appleId, language, parsed)
        val data = parsed ?: PageData(null, AudioBadges.NONE)
        return Info(hit.appleId, hit.releaseDate, hit.copyright, data.notes, data.badges, data.language, hit.url)
            .also { cache[cacheKey] = it }
    }

    /**
     * The editor notes of the album [info] (from [fetch]) in [language], with the language the page came in: [info]'s own notes when
     * its page already is in that language, else one more request (the album page with `?l=`), once per album and language and session.
     * (null, page language) when Apple has no notes in it; null when the network failed. Never throws.
     */
    suspend fun notesIn(info: Info, language: String, disk: CompletedDataStore? = null): Pair<String?, String?>? {
        if (InfoLanguage.same(info.notesLanguage, language)) return info.notes to info.notesLanguage
        val url = info.url ?: return null to null
        val key = "${info.appleId}|${InfoLanguage.base(language) ?: language}"
        notesCache[key]?.let { (notes, lang) -> return notes.ifEmpty { null } to lang }
        // Owner 2026-12-04: the notes kept on the phone (by this page or the player's «Sobre el álbum») when read less than a day ago.
        val kept = disk?.let { keptNotes(it, info.appleId, language) }
        if (kept != null && kept.fresh(System.currentTimeMillis())) {
            notesCache[key] = kept.value.notes to kept.value.language
            return kept.value.notes.ifEmpty { null } to kept.value.language
        }
        val page = getText(url, mapOf("l" to language)) ?: return null
        val parsed = parseAlbumPage(page)
        if (disk != null && parsed != null) keepNotes(disk, info.appleId, language, parsed)
        val data = parsed ?: PageData(null, AudioBadges.NONE)
        if (data.notes == null) kept?.value?.takeIf { it.notes.isNotEmpty() }?.let { return it.notes to it.language }
        notesCache[key] = data.notes.orEmpty() to data.language
        return data.notes to data.language
    }

    /** Owner 2026-12-04: the notes of Apple album [appleAlbumId] in [language] kept on the phone, with when they were read. File I/O. */
    fun keptNotes(disk: CompletedDataStore, appleAlbumId: String, language: String): AppleInfoDisk.Kept<AppleInfoDisk.Notes>? =
        AppleInfoDisk.notesFile(appleAlbumId, language)?.let { AppleInfoDisk.read(disk, it, AppleInfoDisk.Notes.serializer()) }

    /** Keeps the notes a parsed album page in [language] gave ([data]); «no notes» never replaces notes kept. File I/O. */
    fun keepNotes(disk: CompletedDataStore, appleAlbumId: String, language: String, data: PageData) {
        val file = AppleInfoDisk.notesFile(appleAlbumId, language) ?: return
        val kept = AppleInfoDisk.read(disk, file, AppleInfoDisk.Notes.serializer())
        AppleInfoDisk.write(disk, file, AppleInfoDisk.Notes.serializer(), AppleInfoDisk.Notes(data.notes.orEmpty(), data.language), kept) { it.notes.isEmpty() }
    }
}
