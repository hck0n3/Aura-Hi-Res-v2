package iad1tya.echo.music.utils

import iad1tya.echo.music.reco.GenreLane
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import timber.log.Timber

/**
 * One raw iTunes album-search hit already credited to the searched artist NAME, before the homonym
 * filter in [iTunesDiscography.filterHomonyms] — internal so [DiscographyKeysTest]-style pure tests can
 * exercise the filter without a network call.
 */
internal data class ItunesAlbumHit(
    val title: String,
    val trackCount: Int,
    val artistId: String?,
    // ISO-8601 (e.g. "2020-05-15T07:00:00Z"), straight from iTunes' `releaseDate`. Null when iTunes omits
    // it. Used only to ORDER the discography like the iTunes/Apple Music app itself does (newest first) —
    // never to gate acceptance, so a missing date costs at most a worse position, never a dropped release.
    val releaseDate: String? = null,
    // iTunes' `artistName` of the hit, as given: lets the release radar take the artist's Apple id from this search (exact name).
    val artistName: String? = null,
    // Row 1288: iTunes' `collectionId` and cover of the hit — what a release YouTube Music has no album for is built from.
    val collectionId: String? = null,
    val artwork: String? = null,
    // iTunes' `primaryGenreName` of the hit: [iTunesDiscography.majorityGenre] votes with it for the artist's genre.
    val primaryGenre: String? = null,
)

/**
 * Real artist discography from the public iTunes Search API (no key/token needed). Used to find albums
 * that YouTube Music omits from an artist's page so they can be searched on YouTube and added back.
 */
object iTunesDiscography {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Ronda 7 (dueño): "¿se están autocompletando con discos que suben los usuarios?". iTunes'
     * `artistTerm` search matches by NAME TEXT only — [ItunesAlbumHit.artistId] (a real per-artist id
     * iTunes returns but this parser used to ignore) is never compared against anything. A homonym, a
     * tribute act, or an unrelated artist registered under the exact same name on Apple Music would be
     * "credited" just as confidently as the real artist and its releases would get mixed into the
     * discography.
     *
     * Keeps only hits whose [ItunesAlbumHit.artistId] agrees with the MAJORITY artistId among this
     * store's credited hits — the real artist's own catalog dominates a search for their name; a
     * homonym mixed in is the minority. A hit with a missing/null artistId (older or odd iTunes
     * responses) is kept as-is: there is nothing to disprove it with, and dropping on missing data would
     * be worse than the bug this fixes. If there is no clear majority (every hit has a distinct or null
     * artistId, or the list is empty), nothing is dropped — never invent a decision from insufficient
     * evidence (AGENTS.md regla 2/3).
     */
    internal fun filterHomonyms(hits: List<ItunesAlbumHit>): List<ItunesAlbumHit> {
        val counts = hits.mapNotNull { it.artistId }.groupingBy { it }.eachCount()
        if (counts.isEmpty()) return hits
        val topCount = counts.values.max()
        val topIds = counts.filterValues { it == topCount }.keys
        // A TIE between two or more artistIds (e.g. every hit has a distinct id) is not a majority —
        // maxByOrNull would silently pick whichever one happened to be encountered first, which is
        // exactly the "invent a decision from insufficient evidence" this function must not do.
        if (topIds.size != 1) return hits
        val majorityArtistId = topIds.first()
        return hits.filter { it.artistId == null || it.artistId == majorityArtistId }
    }

    private val CO_CREDIT = Regex("""\s*(?:[,&]|\b(?:y|and|x|with|con|feat|ft|featuring)\b\.?)\s*""", RegexOption.IGNORE_CASE)
    private val NAME_BREAK = Regex("[^\\p{L}\\p{Nd}]+")

    private fun nameWords(name: String): List<String> {
        // Accents folded: iTunes credits «Héctor Lavoe» where YouTube writes «Hector Lavoe» (review 2026-12-17).
        val words = iad1tya.echo.music.reco.MusicStyle.fold(name).split(NAME_BREAK).filter { it.isNotEmpty() }
        return words.dropLastWhile { word -> word.all(Char::isDigit) }.ifEmpty { words }
    }

    /**
     * Whether a release credited to [credit] is [artistName]'s own: the same name (a trailing number aside: «Juan Luis Guerra 4.40»),
     * or the name leading a joint credit on either side («Bob Marley & The Wailers» is Bob Marley's; «X & Juan Luis Guerra» is a
     * guest spot, not his). A longer name that only starts the same is another artist («Selena Gomez» is not «Selena»): credited by
     * prefix, the other artist's releases could outnumber the real one's and [filterHomonyms] then kept THEM. A credit naming nobody
     * counts, as before.
     */
    internal fun creditedTo(credit: String, artistName: String): Boolean {
        val credited = nameWords(credit)
        if (credited.isEmpty()) return true
        val wanted = nameWords(artistName)
        fun lead(name: String) = nameWords(name.split(CO_CREDIT, limit = 2).first())
        return credited == wanted || lead(credit) == wanted || credited == lead(artistName)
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

    /** Album titles released by [artistName] according to iTunes (credited to that artist). */
    suspend fun fetchAlbumTitles(artistName: String, country: String = "us"): List<String> =
        runCatching {
            val text = client.get("https://itunes.apple.com/search") {
                parameter("term", artistName)
                parameter("entity", "album")
                parameter("attribute", "artistTerm")
                parameter("limit", "200")
                parameter("country", country)
            }.bodyAsText()

            json.parseToJsonElement(text).jsonObject["results"]?.jsonArray
                ?.mapNotNull { el ->
                    val o = el.jsonObject
                    val resultArtist = o["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
                    val title = o["collectionName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    // Keep the artist's OWN releases (primary credit) — including "...4.40" variants — but
                    // drop singles where they are only a guest ("X & Juan Luis Guerra") and tributes /
                    // "Various Artists" compilations.
                    if (creditedTo(resultArtist, artistName)) title else null
                }
                ?.distinct()
                .orEmpty()
        }.onFailure {
            Timber.w("iTunes discography fetch failed: ${it.javaClass.simpleName}")
        }.getOrDefault(emptyList())

    /**
     * Album hits (title, trackCount, releaseDate) released by [artistName] per iTunes (same credit rule as
     * [fetchAlbumTitles], no extra network — everything is already in the search response). trackCount is 0
     * when iTunes omits it; releaseDate is null likewise. Lets the caller detect a TRUNCATED YouTube upload
     * (fewer tracks than iTunes says the release has) AND order the discography the way iTunes/Apple Music
     * itself does (see [ArtistItemsViewModel.buildReleaseDates]).
     */
    // internal, not public: it returns ItunesAlbumHit, itself internal (see the class doc), and Kotlin
    // refuses to let a public function expose an internal type. Its only caller (ArtistItemsViewModel) is
    // in this same Gradle module, so internal is not a narrowing here.
    internal suspend fun fetchAlbumMeta(artistName: String, country: String = "us"): List<ItunesAlbumHit> =
        fetchAlbumMetaOrNull(artistName, country).orEmpty()

    /**
     * Row 1039 (review): [fetchAlbumMeta]'s request, telling an answer apart from none: null when iTunes did not answer it (a failure,
     * a non-2xx status — its 403 to a burst —, an answer without `results`), so a caller never keeps «no albums» from a throttle.
     */
    internal suspend fun fetchAlbumMetaOrNull(artistName: String, country: String = "us"): List<ItunesAlbumHit>? =
        fetchAlbumMetaWithGuestsOrNull(artistName, country)?.first

    /**
     * Owner 2026-12-21 («colaboraciones de tus artistas»): [fetchAlbumMetaOrNull]'s own albums (first, unchanged) and, from the SAME
     * answer, the releases where [artistName] is a guest in a joint credit («X & Juan Luis Guerra», [coCredited] but not [creditedTo]).
     */
    internal suspend fun fetchAlbumMetaWithGuestsOrNull(
        artistName: String,
        country: String = "us",
    ): Pair<List<ItunesAlbumHit>, List<ItunesAlbumHit>>? =
        runCatching {
            val response = client.get("https://itunes.apple.com/search") {
                parameter("term", artistName)
                parameter("entity", "album")
                parameter("attribute", "artistTerm")
                parameter("limit", "200")
                parameter("country", country)
            }
            if (!response.status.isSuccess()) return@runCatching null
            val results = json.parseToJsonElement(response.bodyAsText()).jsonObject["results"]?.jsonArray
                ?: return@runCatching null

            val hits = results
                .mapNotNull { el ->
                    val o = el.jsonObject
                    val resultArtist = o["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
                    val title = o["collectionName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                    ItunesAlbumHit(
                        title = title,
                        trackCount = o["trackCount"]?.jsonPrimitive?.intOrNull ?: 0,
                        artistId = o["artistId"]?.jsonPrimitive?.contentOrNull,
                        releaseDate = o["releaseDate"]?.jsonPrimitive?.contentOrNull,
                        artistName = resultArtist,
                        collectionId = o["collectionId"]?.jsonPrimitive?.contentOrNull,
                        artwork = o["artworkUrl100"]?.jsonPrimitive?.contentOrNull,
                        primaryGenre = o["primaryGenreName"]?.jsonPrimitive?.contentOrNull,
                    )
                }
            val own = hits.filter { creditedTo(it.artistName.orEmpty(), artistName) }
            filterHomonyms(own) to hits.filter { hit ->
                val credit = hit.artistName.orEmpty()
                !creditedTo(credit, artistName) && coCredited(credit, artistName)
            }
        }.onFailure {
            Timber.w("iTunes discography meta fetch failed (%s): %s", country, privacySafeSummary(it))
        }.getOrNull()

    /**
     * Owner 2026-12-21 («las colaboraciones con «feat.» en el título»): the releases of OTHER artists whose title credits [artistName] as
     * a guest («Song (feat. Juan Luis Guerra) - Single»): iTunes' album search by title text ([featuredIn] decides, not the search), never
     * one credited to him ([creditedTo]). Null when iTunes did not answer, as [fetchAlbumMetaOrNull].
     */
    internal suspend fun fetchFeaturedInOrNull(artistName: String, country: String = "us"): List<ItunesAlbumHit>? =
        runCatching {
            val response = client.get("https://itunes.apple.com/search") {
                parameter("term", artistName)
                parameter("entity", "album")
                parameter("attribute", "albumTerm")
                parameter("limit", "200")
                parameter("country", country)
            }
            if (!response.status.isSuccess()) return@runCatching null
            val results = json.parseToJsonElement(response.bodyAsText()).jsonObject["results"]?.jsonArray
                ?: return@runCatching null
            results.mapNotNull { el ->
                val o = el.jsonObject
                val title = o["collectionName"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val credit = o["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
                if (creditedTo(credit, artistName) || !featuredIn(title, artistName)) return@mapNotNull null
                ItunesAlbumHit(
                    title = title,
                    trackCount = o["trackCount"]?.jsonPrimitive?.intOrNull ?: 0,
                    artistId = o["artistId"]?.jsonPrimitive?.contentOrNull,
                    releaseDate = o["releaseDate"]?.jsonPrimitive?.contentOrNull,
                    artistName = credit,
                    collectionId = o["collectionId"]?.jsonPrimitive?.contentOrNull,
                    artwork = o["artworkUrl100"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }.onFailure {
            if (it is kotlin.coroutines.cancellation.CancellationException) throw it
            Timber.w("iTunes featured-in fetch failed (%s): %s", country, privacySafeSummary(it))
        }.getOrNull()

    private val FEAT_CREDIT = Regex("""[(\[]\s*(?:feat|ft|featuring|with|con)\b\.?([^)\]]*)[)\]]|\s(?:feat|ft|featuring)\b\.?((?:(?!\s-\s)[^(\[])*)""", RegexOption.IGNORE_CASE)

    /**
     * Owner 2026-12-21: whether [title] credits [artistName] as a guest — «(feat. X)», «[ft. X & Y]», «(with X)», «Song feat. X», «Song feat. X - Remix» —, one
     * of the guests named exactly ([coCredited], accents folded; «Selena Gomez» is not «Selena»). The store's « - Single» aside. Pure.
     */
    internal fun featuredIn(title: String, artistName: String): Boolean =
        FEAT_CREDIT.findAll(ExternalCatalog.itunesCollectionTitle(title)).any { match ->
            val guests = match.groups[1]?.value ?: match.groups[2]?.value
            guests != null && coCredited(guests, artistName)
        }

    /**
     * Primary genre for [artistName] per iTunes (e.g. "Christian & Gospel", "Latin", "Rock", "Hip-Hop/Rap"),
     * the one MOST of the artist's own albums carry ([majorityGenre]). Used to give the taste engine a real genre signal beyond the
     * built-in keyword lanes.
     *
     * Owner 2026-12-17 («puse salsa secular y me detectó salsa cristiana»): it used to take the genre of the FIRST hit of the search,
     * whoever's it was — one Christian album of a salsero, or a homonym's, marked him "Christian & Gospel" for good. Now it reads up
     * to 10 hits, keeps the ones credited to this artist ([creditedTo], then [filterHomonyms]) and votes.
     *
     * FAILURE vs MISS contract (GenreCache depends on it — do not blur it again):
     *  - non-blank string  -> the genre.
     *  - ""                -> DEFINITIVE MISS: iTunes answered 2xx with a parsed `results` array that is
     *                         empty, has no album of this artist, or carries no usable `primaryGenreName`.
     *                         Safe to cache as "unknown" — never a guess from another artist's album.
     *  - null              -> FAILURE: exception, non-2xx status, unparseable body (captive portal), or a
     *                         2xx without a `results` array (throttle/error page). Callers must NOT cache
     *                         null — a transient outage must never be persisted as "this artist has no
     *                         genre".
     */
    suspend fun fetchArtistGenre(artistName: String, country: String = "us"): String? =
        fetchArtistGenreAndId(artistName, country)?.genre

    /**
     * Owner 2026-12-17 («investigar de todas las fuentes posibles»): [fetchArtistGenre]'s answer ([genre], same contract) and the iTunes
     * id of the artist those albums belong to ([artistId]: the one [majorityArtistId] finds; null when none), from the same request,
     * so the artist's own record can be read later ([fetchArtistRecordGenre]). Null = FAILURE, as [fetchArtistGenre].
     */
    data class ArtistGenreAnswer(val genre: String, val artistId: String?)

    suspend fun fetchArtistGenreAndId(artistName: String, country: String = "us"): ArtistGenreAnswer? =
        runCatching {
            val response = client.get("https://itunes.apple.com/search") {
                parameter("term", artistName)
                parameter("entity", "album")
                parameter("attribute", "artistTerm")
                parameter("limit", "10")
                parameter("country", country)
            }
            if (!response.status.isSuccess()) return@runCatching null

            val results = json.parseToJsonElement(response.bodyAsText())
                .jsonObject["results"]?.jsonArray
                ?: return@runCatching null // 2xx but no results array = error/throttle page, not a miss

            val hits = results.mapNotNull { el ->
                val o = el.jsonObject
                val resultArtist = o["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
                if (!creditedTo(resultArtist, artistName)) return@mapNotNull null
                ItunesAlbumHit(
                    title = o["collectionName"]?.jsonPrimitive?.contentOrNull ?: "",
                    trackCount = 0,
                    artistId = o["artistId"]?.jsonPrimitive?.contentOrNull,
                    primaryGenre = o["primaryGenreName"]?.jsonPrimitive?.contentOrNull,
                )
            }
            val own = filterHomonyms(hits)
            // Row 1668: the albums where the artist is a co-credit but not the lead («Alex Zurdo & Jay Kalyl»), for the Christian count only.
            val featuredGenres = results.mapNotNull { el ->
                val o = el.jsonObject
                val resultArtist = o["artistName"]?.jsonPrimitive?.contentOrNull ?: ""
                if (creditedTo(resultArtist, artistName) || !coCredited(resultArtist, artistName)) return@mapNotNull null
                o["primaryGenreName"]?.jsonPrimitive?.contentOrNull
            }
            ArtistGenreAnswer(
                artistGenre(own, featuredGenres)
                    ?: "", // iTunes genuinely answered and knows no genre of THIS artist -> definitive miss
                majorityArtistId(own),
            )
        }.getOrNull()

    /** The iTunes artist id most of [hits] carry; null when none carries one or two share the most (never a guess). Pure. */
    internal fun majorityArtistId(hits: List<ItunesAlbumHit>): String? {
        val counts = hits.mapNotNull { it.artistId?.takeIf(String::isNotBlank) }.groupingBy { it }.eachCount()
        val top = counts.values.maxOrNull() ?: return null
        return counts.filterValues { it == top }.keys.singleOrNull()
    }

    /**
     * Owner 2026-12-17: the primary genre of the artist's OWN iTunes record (`lookup?id=`), a second iTunes opinion next to the
     * albums' majority — measured 2026-12-17: Elvis Crespo's record says «Latin». Same contract as [fetchArtistGenre]: a genre;
     * "" when iTunes answered and has no such artist or no genre for it; null on a FAILURE (never cache null).
     */
    suspend fun fetchArtistRecordGenre(artistId: String, country: String = "us"): String? =
        runCatching {
            val response = client.get("https://itunes.apple.com/lookup") {
                parameter("id", artistId)
                parameter("country", country)
            }
            if (!response.status.isSuccess()) return@runCatching null
            parseArtistRecordGenre(response.bodyAsText(), artistId)
        }.getOrNull()

    /** Pure: the artist record's genre in a lookup body ("" when none); null when the body has no `results` array. */
    internal fun parseArtistRecordGenre(body: String, artistId: String): String? {
        val results = runCatching { json.parseToJsonElement(body).jsonObject["results"]?.jsonArray }.getOrNull() ?: return null
        val record = results.firstOrNull { el ->
            val o = runCatching { el.jsonObject }.getOrNull()
            o?.get("wrapperType")?.jsonPrimitive?.contentOrNull == "artist" && o["artistId"]?.jsonPrimitive?.contentOrNull == artistId
        } ?: return ""
        return record.jsonObject["primaryGenreName"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
    }

    /**
     * The genre most of [hits] carry, null when none carries one. On a tie a non-Christian genre wins ([GenreLane.isChristianGenre]),
     * so as many Christian albums as secular ones never make a secular artist Christian; otherwise the tie goes to the first in
     * iTunes' order. An artist whose albums are mostly Christian stays Christian.
     */
    /**
     * Row 1668 (owner 2026-12-18: Marc Anthony's «Viviendo» was followed by Jay Kalyl, a Christian singer most of whose iTunes albums
     * say «Latin»; option «2 o más discos cristianos»): an artist with at least [MIN_CHRISTIAN_ALBUMS] Christian albums — its own,
     * plus those it is co-credited on ([featuredGenres]) — is Christian whatever the majority says; else [majorityGenre] of [own].
     * Measured 2026-12-18: Marc Anthony, Tito Nieves, Rey Ruiz, Elvis Crespo, Jerry Rivera, Tony Vega, Eddie Santiago, Víctor Manuelle,
     * Gilberto Santa Rosa, Daddy Yankee and Juan Luis Guerra have none; Jay Kalyl, Redimi2 and Indiomar have 2 or more. Pure.
     */
    internal fun artistGenre(own: List<ItunesAlbumHit>, featuredGenres: List<String?>): String? {
        val christian = (own.map { it.primaryGenre } + featuredGenres)
            .mapNotNull { it?.trim()?.takeIf { g -> g.isNotEmpty() && GenreLane.isChristianGenre(g) } }
        if (christian.size >= MIN_CHRISTIAN_ALBUMS) {
            val counts = christian.groupingBy { it }.eachCount()
            val top = counts.values.max()
            return christian.first { counts[it] == top }
        }
        return majorityGenre(own)
    }

    internal const val MIN_CHRISTIAN_ALBUMS = 2

    /** Row 1668: [artistName] is one of the names of a co-credit («Alex Zurdo & Jay Kalyl»), accents folded. Pure. */
    internal fun coCredited(credit: String, artistName: String): Boolean {
        val wanted = nameWords(artistName)
        if (wanted.isEmpty()) return false
        return credit.split(CO_CREDIT).any { part -> nameWords(part) == wanted }
    }

    internal fun majorityGenre(hits: List<ItunesAlbumHit>): String? {
        val genres = hits.mapNotNull { hit -> hit.primaryGenre?.takeIf { it.isNotBlank() } }
        if (genres.isEmpty()) return null
        val counts = genres.groupingBy { it }.eachCount()
        val top = counts.values.max()
        val tied = genres.distinct().filter { counts[it] == top }
        return tied.firstOrNull { !GenreLane.isChristianGenre(it) } ?: tied.first()
    }

    private val PARENTHETICAL = Regex("\\(.*?\\)")
    private val BRACKETED = Regex("\\[.*?\\]")
    private val EDITION_SUFFIX =
        Regex("(?i)\\s*[-–—]\\s*(ep|single|deluxe|remaster(ed)?|edition|expanded|bonus|version)\\b.*$")
    private val NON_WORD = Regex("[^\\p{L}\\p{Nd} ]")
    private val WHITESPACE = Regex("\\s+")

    /**
     * Live / acoustic edition marker to strip so that the studio and the live edition of a record each key
     * consistently no matter which store wrote the title.
     *
     * DELIBERATELY CONSERVATIVE. The two mistakes are not symmetric: a missed strip only costs ONE wasted
     * lookup (the release is searched again and, at worst, listed twice), while a WRONG strip turns a real
     * title into a shorter one that COLLIDES with another release — and Phase D keeps a single winner per
     * key, so the album that loses the collision disappears from the discography. Only two shapes qualify:
     *
     *  1. a marker introduced by a REAL separator (" - ", " – ", ":", ","), optionally followed by a
     *     venue/date clause: "X - Live at the Apollo", "X: En Vivo 2019", "X, Unplugged". The separator is
     *     what proves the tail is an edition label rather than part of the title.
     *  2. NO separator: ONLY the unambiguous multi-word Spanish forms ("en vivo", "en directo",
     *     "en concierto"), and only when they END the title. This is the shape the owner's catalog needs —
     *     iTunes writes "X (En Vivo)" (the parenthetical is already dropped above) while YouTube Music
     *     writes the bare "X En Vivo"; two keys for one record made it be reported missing, re-searched and
     *     then emitted twice by the assembly dedupe.
     *
     * What is deliberately NOT stripped without a separator, because it mutilated real albums:
     *  • a bare single word — "live", "unplugged", "acústico", "acoustic", "directo". Legitimate titles end
     *    in them: "Long Live", "MTV Unplugged", "Radio Live", "One Live".
     *  • anything that FOLLOWS the marker. The old venue clause was applied to the separator-less form too
     *    and ate the rest of the title: "We Live in Time" → "we", "Sessions Live at the Apollo" →
     *    "sessions", "Nada Es Igual Live 2019" → "nada es igual", and — worst — "MTV Unplugged in New York"
     *    → "mtv", the SAME key as "MTV Unplugged", so an artist holding both lost one. The clause survives
     *    only inside shape 1.
     *
     * The lookbehind additionally requires real title text in front, so a release whose title IS the marker
     * ("En Vivo", "Live", "Directo al Corazón") is never emptied; [normalizeTitle] double-checks that.
     *
     * Callers that must keep the two recordings apart re-add a marker themselves — see reconKey /
     * LIVE_ACOUSTIC in ArtistItemsViewModel.
     */
    private val LIVE_EDITION_SUFFIX =
        Regex(
            "(?i)(?<=[\\p{L}\\p{Nd}])" +
                "(?:" +
                // 1) after a real separator: any marker, plus an optional venue/date tail
                "(?:\\s+[-–—]\\s*|\\s*[:,]\\s*)" +
                "(?:en\\s*vivo|en\\s*directo|en\\s*concierto|unplugged|ac[uú]stico|acoustic|live|directo)\\b" +
                "(?:\\s+(?:(?:desde|en|at|from|in|@)\\b|\\d).*)?" +
                "|" +
                // 2) separator-less: only the multi-word Spanish forms, and only at the very end
                "\\s+(?:en\\s*vivo|en\\s*directo|en\\s*concierto)\\b" +
                ")\\s*$",
        )

    /**
     * Normalize an album title so "Privé - EP", "Privé (Deluxe)" and "Privé" all compare equal. Strips
     * a trailing release-type suffix ("- EP", "- Single", "- Deluxe"...) but NOT a leading word (so
     * "Single Ladies" stays intact), and drops parentheticals/punctuation/accents-insensitive symbols.
     * Live/acoustic markers are stripped by [LIVE_EDITION_SUFFIX] — see there for exactly which shapes.
     */
    fun normalizeTitle(raw: String): String {
        val base = raw.lowercase()
            .replace(PARENTHETICAL, " ")
            .replace(BRACKETED, " ")
            .replace(EDITION_SUFFIX, " ")
        val stripped = squeeze(base.replace(LIVE_EDITION_SUFFIX, " "))
        // The strip must never leave fewer than one meaningful word: if it consumed everything (a title that
        // is nothing but a marker), keep the unstripped title — a wasted lookup beats an empty key, which
        // would merge every such release into one.
        return if (stripped.isNotBlank()) stripped else squeeze(base)
    }

    private fun squeeze(s: String): String =
        s.replace(NON_WORD, " ").replace(WHITESPACE, " ").trim()
}
