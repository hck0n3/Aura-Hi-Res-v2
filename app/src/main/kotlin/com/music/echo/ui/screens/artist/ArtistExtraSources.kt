package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.ui.newui.appleArtistSectionRank
import iad1tya.echo.music.ui.newui.isArtistGuestSectionTitle
import iad1tya.echo.music.utils.AppleMusicArtistPage
import iad1tya.echo.music.utils.iTunesDiscography
import iad1tya.echo.music.viewmodels.LIVE_MARKER
import iad1tya.echo.music.viewmodels.isEpOrSingle
import iad1tya.echo.music.viewmodels.reconKey
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Owner 2026-12-03: «"Aparece en" = YouTube Music + Apple Music; "A los fans podría gustarle" = YouTube Music + Apple Music, unidos; y
 * separa los álbumes en vivo como lo hace Apple Music, sin ponerlos repetidos». The Apple shelves ([AppleMusicArtistPage]) turned into
 * PLAYABLE YouTube Music items — an Apple album or artist with no YouTube Music match is never shown — and merged into the page's own
 * shelves at draw time (never written into the cached [com.music.innertube.pages.ArtistPage]).
 */
object ArtistExtraSources {

    /** The YouTube Music items the Apple shelves matched, in Apple's order. */
    data class Extras(
        val liveAlbums: List<AlbumItem>,
        val appearsOn: List<AlbumItem>,
        val similarArtists: List<ArtistItem>,
        /** Round 2: Apple's editorial playlists of the artist («Esenciales», «Set list»…) as list tiles ([ArtistLists]). */
        val playlists: List<PlaylistItem> = emptyList(),
        /**
         * Round 2 («toda su discografía sea la de YouTube más la de Apple Music»): Apple's albums the page lacks — the YouTube Music
         * album when there is one, else a list tile built from its songs ([ArtistLists.Kind.APPLE_RELEASE]).
         */
        val albums: List<YTItem> = emptyList(),
        /** The same for Apple's singles and EPs. */
        val singles: List<YTItem> = emptyList(),
        /** Round 2: Apple's «Compilations» («Recopilaciones»): the page's own album when it shows one, else as [albums]. */
        val compilations: List<YTItem> = emptyList(),
        /** Round 2: the release Apple pins as the artist's latest, with Apple's date. */
        val latest: Latest? = null,
        /** Round 2 («Populares en orden real»): Apple's «Top Songs» titles, the ranking when Spotify has none ([ArtistPopularOrder]). */
        val topSongs: List<String> = emptyList(),
    ) {
        val isEmpty: Boolean
            get() = liveAlbums.isEmpty() && appearsOn.isEmpty() && similarArtists.isEmpty() && playlists.isEmpty() &&
                albums.isEmpty() && singles.isEmpty() && compilations.isEmpty() && latest == null

        /** These items, then those of [other] that are not here (by id): a retry never loses what an earlier partial run found. */
        operator fun plus(other: Extras) = Extras(
            (liveAlbums + other.liveAlbums).distinctBy { it.id },
            (appearsOn + other.appearsOn).distinctBy { it.id },
            (similarArtists + other.similarArtists).distinctBy { it.id },
            (playlists + other.playlists).distinctBy { it.id },
            (albums + other.albums).distinctBy { it.id },
            (singles + other.singles).distinctBy { it.id },
            (compilations + other.compilations).distinctBy { it.id },
            latest ?: other.latest,
            topSongs.ifEmpty { other.topSongs },
        )

        companion object {
            val EMPTY = Extras(emptyList(), emptyList(), emptyList())
        }
    }

    /** [extras] plus whether every search answered (a partial result is asked again once in the session). */
    data class Resolved(val extras: Extras, val complete: Boolean)

    /**
     * Apple's (or Spotify's, [resolveLatest]) latest release on the page: [item] is its YouTube Music album or its built list;
     * [releaseDate] is that store's (ISO-8601, or just the year when the store knows no more).
     */
    data class Latest(val item: YTItem, val releaseDate: String?)

    /** What [resolveLatest] gave, and whether every request answered (a partial result is asked again on the next visit). */
    data class LatestResolved(val latest: Latest?, val complete: Boolean)

    /** What building a release from its songs gave: the list tile, or null when none of its songs is on YouTube Music. */
    data class Built(val tile: PlaylistItem?)

    // The caps below keep everything the artist page matches in the background on its own (these Apple shelves, the popular songs'
    // order, the «This Is» preload) at ~80 requests per new artist at worst: each YouTube Music search there also counts against the
    // limiter that slows the resolution of the song playing (see SpotifyImportRepository's MAX_CONCURRENT_MATCHES).

    /** Apple's newest albums and singles the page lacks, per shelf: at most this many YouTube Music searches each (rule 7). */
    const val MAX_MISSING_PER_SHELF = 3

    /** Apple's compilations looked at (Apple shows up to 12). */
    const val MAX_COMPILATIONS = 3

    /** Releases with no YouTube Music album built from their songs per artist (each one: an iTunes lookup and a few song searches). */
    const val MAX_BUILT = 1

    /** Songs of such a release matched before its tile is shown (the rest only when it is opened). */
    const val BUILT_CHECK_TRACKS = 1

    /** Apple shows 12 items a shelf at most: the live albums, appears-on and similar artists looked at per shelf. */
    const val MAX_PER_SECTION = 12

    /** Of those, the ones searched on YouTube Music per shelf (a live album the page already shows needs no search). */
    const val MAX_SEARCHES_PER_SECTION = 5

    private const val PARALLEL_SEARCHES = 3

    private val CREDIT_SPLIT = Regex("""\s*(?:,|&|\by\b|\band\b|\bx\b|\bwith\b|\bcon\b)\s*""", RegexOption.IGNORE_CASE)

    internal fun albumKey(raw: String): String = ArtistDiscography.fold(iTunesDiscography.normalizeTitle(raw))

    internal fun isLive(raw: String): Boolean = reconKey(raw).endsWith(LIVE_MARKER)

    /** Every artist named in one credit line ("Miel San Marcos & Daniel Calveti" → both), folded, plus the whole line. */
    internal fun creditNames(credit: String): Set<String> =
        (credit.split(CREDIT_SPLIT) + credit).map(ArtistDiscography::fold).filterTo(HashSet()) { it.isNotEmpty() }

    /** The [albumKey]s of the albums and songs on the page's guest shelves (YouTube Music's own, and the iTunes / «feat.» «Aparece en»). */
    internal fun guestKeysOf(sections: List<ArtistSection>): Set<String> =
        sections.filter { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }
            .filter { it is AlbumItem || it is SongItem }.mapTo(HashSet()) { albumKey(it.title) }

    private fun creditedToAny(album: AlbumItem, names: Set<String>): Boolean =
        album.artists.orEmpty().any { artist -> creditNames(artist.name).any { it in names } }

    /**
     * The same live release: same title once edition words are dropped, and the same year (±1: Apple and YouTube Music date some
     * re-issues a year apart). Without a year on either side only two titles that BOTH say they are live count — Apple files some live
     * albums under a bare title («Poderoso», 1993) while a studio «Poderoso - Single» of 2025 also exists.
     */
    internal fun sameLiveAlbum(apple: AppleMusicArtistPage.Album, yt: AlbumItem): Boolean {
        if (albumKey(apple.title) != albumKey(yt.title)) return false
        val appleYear = apple.year
        val ytYear = yt.year
        if (appleYear != null && ytYear != null) return abs(appleYear - ytYear) <= 1
        return isLive(apple.title) && isLive(yt.title)
    }

    /**
     * The YouTube Music album of one Apple live album; a search hit must also be credited to this artist. A candidate whose own title says
     * it is live wins (the studio album of the same title and year stays where it is). One whose title does not say so is taken only for an
     * Apple title that does not either («Poderoso», 1993), when it is the only release of that title and year among [candidates], is not a
     * single or an EP, and Apple does not list that title among the artist's studio albums ([appleStudioKeys], [albumKey]s).
     */
    internal fun pickLiveMatch(
        apple: AppleMusicArtistPage.Album,
        candidates: List<AlbumItem>,
        artistName: String?,
        appleStudioKeys: Set<String> = emptySet(),
    ): AlbumItem? {
        val names = artistName?.let(::creditNames)
        val same = candidates.filter { yt -> sameLiveAlbum(apple, yt) && (names == null || creditedToAny(yt, names)) }
        same.firstOrNull { isLive(it.title) }?.let { return it }
        if (isLive(apple.title) || albumKey(apple.title) in appleStudioKeys) return null
        val only = same.distinctBy { ArtistDiscography.fold(it.title) }.singleOrNull() ?: return null
        if (isEpOrSingle(only.title) && !isEpOrSingle(apple.title)) return null
        return only
    }

    /** The YouTube Music release of one Apple «Aparece en» album: same title and liveness, credited to its primary artist or to this one. */
    internal fun pickAppearsOnMatch(
        apple: AppleMusicArtistPage.Album,
        candidates: List<AlbumItem>,
        artistName: String,
    ): AlbumItem? {
        val key = albumKey(apple.title)
        if (key.isEmpty()) return null
        val live = isLive(apple.title)
        val names = creditNames(apple.subtitle.orEmpty()) + creditNames(artistName)
        return candidates.firstOrNull { yt -> albumKey(yt.title) == key && isLive(yt.title) == live && creditedToAny(yt, names) }
    }

    /** The YouTube Music channel of one Apple similar artist: exactly the same name, a real channel (UC…). */
    internal fun pickArtistMatch(name: String, candidates: List<ArtistItem>): ArtistItem? {
        val wanted = ArtistDiscography.fold(name)
        if (wanted.isEmpty()) return null
        return candidates.firstOrNull { it.id.startsWith("UC") && ArtistDiscography.fold(it.title) == wanted }
    }

    /**
     * Matches the Apple shelves on YouTube Music. Live albums are looked for first among the page's own albums (no search at all), then
     * searched; every shelf is capped at [MAX_PER_SECTION] items and [MAX_SEARCHES_PER_SECTION] searches, and at most [PARALLEL_SEARCHES]
     * searches run at a time ([searchLimit]: the artist page passes the limit all its background matching shares). A search answers null
     * when it failed — the result then is not [Resolved.complete].
     */
    suspend fun resolve(
        apple: AppleMusicArtistPage.Sections,
        artistName: String,
        artistChannelId: String,
        sections: List<ArtistSection>,
        searchAlbums: suspend (String) -> List<AlbumItem>?,
        searchArtists: suspend (String) -> List<ArtistItem>?,
        buildRelease: suspend (AppleMusicArtistPage.Album) -> Built? = { Built(null) },
        releaseDate: suspend (String) -> String? = { null },
        searchLimit: Semaphore = Semaphore(PARALLEL_SEARCHES),
    ): Resolved = coroutineScope {
        val ownAlbums = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
        val guestKeys = guestKeysOf(sections)
        val knownArtists = sections.flatMap { it.items }.filterIsInstance<ArtistItem>()
            .mapTo(HashSet()) { ArtistDiscography.fold(it.title) }
            .apply { add(ArtistDiscography.fold(artistName)) }
        val gate = searchLimit
        val complete = AtomicBoolean(true)
        suspend fun <T> search(block: suspend () -> List<T>?): List<T> {
            val found = gate.withPermit { runCatching { block() }.getOrNull() }
            if (found == null) complete.set(false)
            return found.orEmpty()
        }

        val studioKeys = apple.studioAlbums.mapTo(HashSet()) { albumKey(it.title) }
        val liveOnPage = apple.liveAlbums.take(MAX_PER_SECTION).map { album -> album to pickLiveMatch(album, ownAlbums, artistName = null, studioKeys) }
        val liveSearched = liveOnPage.filter { it.second == null }.take(MAX_SEARCHES_PER_SECTION).mapTo(HashSet()) { it.first.appleId }
        val live = liveOnPage.map { (album, own) ->
            async {
                own ?: if (album.appleId in liveSearched) {
                    pickLiveMatch(album, search { searchAlbums("$artistName ${album.title}") }, artistName, studioKeys)
                } else {
                    null
                }
            }
        }
        val appears = apple.appearsOn.take(MAX_PER_SECTION)
            .filter { albumKey(it.title) !in guestKeys }
            .take(MAX_SEARCHES_PER_SECTION)
            .map { album ->
                async {
                    val primary = album.subtitle?.split(CREDIT_SPLIT)?.firstOrNull()?.trim().orEmpty().ifEmpty { artistName }
                    pickAppearsOnMatch(album, search { searchAlbums("$primary ${album.title}") }, artistName)
                }
            }
        val similar = apple.similarArtists.take(MAX_PER_SECTION)
            .filter { ArtistDiscography.fold(it.name) !in knownArtists }
            .take(MAX_SEARCHES_PER_SECTION)
            .map { artist -> async { pickArtistMatch(artist.name, search { searchArtists(artist.name) }) } }

        // Round 2: Apple's latest release, its newest albums and singles the page lacks and its compilations — each searched once as an
        // album; one with no YouTube Music album is built from its songs ([buildRelease], at most [MAX_BUILT]). Only the page's OWN shelves
        // count as having a release (row 319): a guest shelf («Aparece en», the iTunes / «feat.» one) holds other artists' records, and a
        // search hit must be credited to this artist ([pickReleaseMatch]).
        fun onOwnPage(album: AppleMusicArtistPage.Album) = ownAlbums.firstOrNull { sameRelease(album, it) }
        val missingAlbums = apple.studioAlbums.filter { onOwnPage(it) == null }.take(MAX_MISSING_PER_SHELF)
        val missingSingles = apple.singles.filter { onOwnPage(it) == null }.take(MAX_MISSING_PER_SHELF)
        val compilations = ownCompilations(apple).take(MAX_COMPILATIONS)
        val wanted = (listOfNotNull(apple.latestRelease) + missingSingles + missingAlbums + compilations)
            .filter { onOwnPage(it) == null }
            .distinctBy { it.appleId }
        // (the release, whether its search answered, its match)
        val answers = wanted.map { album ->
            async {
                val found = gate.withPermit { runCatching { searchAlbums("$artistName ${displayTitle(album.title)}") }.getOrNull() }
                if (found == null) complete.set(false)
                Triple(album, found != null, found?.let { pickReleaseMatch(album, it, artistName) })
            }
        }.awaitAll()
        val matches = answers.mapNotNull { (album, _, match) -> match?.let { album.appleId to it } }.toMap()
        val built = HashMap<String, PlaylistItem>()
        for ((album, _, _) in answers.filter { (_, answered, match) -> answered && match == null }.take(MAX_BUILT)) {
            val result = runCatching { buildRelease(album) }.getOrNull()
            if (result == null) complete.set(false) else result.tile?.let { built[album.appleId] = it }
        }
        fun itemOf(album: AppleMusicArtistPage.Album): YTItem? = onOwnPage(album) ?: matches[album.appleId] ?: built[album.appleId]
        val latest = apple.latestRelease?.let { album ->
            itemOf(album)?.let { item -> Latest(item, runCatching { releaseDate(album.appleId) }.getOrNull()) }
        }

        Resolved(
            Extras(
                liveAlbums = live.awaitAll().filterNotNull().distinctBy { it.id },
                appearsOn = appears.awaitAll().filterNotNull().distinctBy { it.id },
                similarArtists = similar.awaitAll().filterNotNull()
                    .filter { it.id != artistChannelId }
                    .distinctBy { it.id },
                playlists = playlistTiles(apple),
                albums = missingAlbums.mapNotNull(::itemOf).distinctBy { it.id },
                singles = missingSingles.mapNotNull(::itemOf).distinctBy { it.id },
                compilations = compilations.mapNotNull { onOwnPage(it) ?: matches[it.appleId] ?: built[it.appleId] }.distinctBy { it.id },
                latest = latest,
                topSongs = apple.topSongs.take(ArtistPopularOrder.MAX_RANKED),
            ),
            complete.get(),
        )
    }

    /**
     * Owner 2026-12-03, round 3 («el último lanzamiento… lo compare de YouTube Music, Apple Music y Spotify»): another store's latest
     * release ([title], [year], [releaseDate]) on YouTube Music, matched as Apple's is in [resolve]: the page's OWN shelves first (row 319:
     * never a guest shelf), else one album search whose hit must be the same release ([sameRelease], version markers included) credited
     * to this artist ([pickReleaseMatch]), else — that search answered with no such album — the release built from its songs
     * ([buildRelease]). The release is read in the shape the matching reads (a title and its year).
     */
    suspend fun resolveLatest(
        title: String,
        year: Int?,
        releaseDate: String?,
        artistName: String,
        sections: List<ArtistSection>,
        searchAlbums: suspend (String) -> List<AlbumItem>?,
        buildRelease: suspend () -> Built?,
        searchLimit: Semaphore = Semaphore(PARALLEL_SEARCHES),
    ): LatestResolved {
        val release = AppleMusicArtistPage.Album(appleId = "", title = title, subtitle = year?.toString())
        val ownAlbums = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
        ownAlbums.firstOrNull { sameRelease(release, it) }?.let { return LatestResolved(Latest(it, releaseDate), complete = true) }
        val found = searchLimit.withPermit { runCatching { searchAlbums("$artistName ${displayTitle(title)}") }.getOrNull() }
            ?: return LatestResolved(null, complete = false)
        pickReleaseMatch(release, found, artistName)?.let { return LatestResolved(Latest(it, releaseDate), complete = true) }
        val built = runCatching { buildRelease() }.getOrNull() ?: return LatestResolved(null, complete = false)
        return LatestResolved(built.tile?.let { Latest(it, releaseDate) }, complete = true)
    }

    /**
     * Apple's «Compilations» that are not one of the artist's studio albums or singles: Apple lists some of those on both shelves (Juanes,
     * mx: «Loco de Amor (Deluxe Edition)» 2014 and «Mi Sangre» 2004 under the same id, and «Mi Sangre» 2005 under another), and taking
     * them for compilations moved the studio album out of «Álbumes» and its «Ver todos» into «Recopilaciones». Dropped: the same id, or
     * the same title (edition words aside) and liveness as a studio album, within a year of it.
     */
    internal fun ownCompilations(apple: AppleMusicArtistPage.Sections): List<AppleMusicArtistPage.Album> {
        val ownIds = (apple.studioAlbums + apple.singles).mapTo(HashSet()) { it.appleId }
        return apple.compilations.filter { compilation ->
            compilation.appleId !in ownIds && apple.studioAlbums.none { studio ->
                val key = albumKey(compilation.title)
                val a = compilation.year
                val b = studio.year
                key.isNotEmpty() && key == albumKey(studio.title) && isLive(compilation.title) == isLive(studio.title) &&
                    (a == null || b == null || abs(a - b) <= 1)
            }
        }
    }

    private val SINGLE_OR_EP_SUFFIX = Regex("""\s+-\s+(?:Single|EP)\s*$""", RegexOption.IGNORE_CASE)

    /** An Apple title as YouTube Music writes it: without the store's « - Single» / « - EP» tail. */
    internal fun displayTitle(appleTitle: String): String = appleTitle.replace(SINGLE_OR_EP_SUFFIX, "").trim()

    private val BRACKETED_PART = Regex("""[(\[]([^)\]]*)[)\]]""")
    private val VERSION_WORD = Regex("""\b(?:version|remix|mix|edit|instrumental|acapella|karaoke|demo|sped|slowed)\b""")
    private val CREDIT_WORD = Regex("""^(?:feat|ft|featuring|with|con)\b""")
    private val EDITION_WORDS = setOf(
        "deluxe", "edition", "edicion", "version", "remaster", "remastered", "remasterizado", "remasterizada", "expanded", "bonus",
        "track", "tracks", "anniversary", "aniversario", "special", "especial",
    )
    private val NUMBER = Regex("""^\d+(?:st|nd|rd|th)?$""")

    /**
     * What a title's (…) and […] parts say about WHICH recording it is — what [albumKey] drops with them: «(Versión Cumbia)» →
     * «version cumbia», «[Remix]» → «remix», a «(feat. X)» → «feat». Edition words («Deluxe Version», «20th Anniversary Remastered») and
     * liveness ([isLive], compared on its own) are no version.
     */
    internal fun versionMarkers(raw: String): Set<String> = BRACKETED_PART.findAll(raw).mapNotNull { part ->
        val words = ArtistDiscography.fold(part.groupValues[1])
        when {
            words.isEmpty() || isLive(part.groupValues[1]) -> null
            CREDIT_WORD.containsMatchIn(words) -> "feat"
            !VERSION_WORD.containsMatchIn(words) -> null
            else -> words.split(' ').filterNot { it in EDITION_WORDS || NUMBER.matches(it) }.ifEmpty { null }?.let { words }
        }
    }.toSet()

    /**
     * The same release: same title (edition words aside) and liveness, the same year (±1) when both sides have one, and the same
     * [versionMarkers] — «Una Noche Contigo (Versión Cumbia)» is not «Una Noche Contigo». A «(feat. X)» that only one side writes counts
     * only when a year is missing (the stores write guests differently; with both years the year tells an old release apart).
     */
    internal fun sameRelease(apple: AppleMusicArtistPage.Album, yt: AlbumItem): Boolean {
        val key = albumKey(apple.title)
        if (key.isEmpty() || key != albumKey(yt.title) || isLive(apple.title) != isLive(yt.title)) return false
        val appleYear = apple.year
        val ytYear = yt.year
        if (appleYear != null && ytYear != null && abs(appleYear - ytYear) > 1) return false
        val appleMarkers = versionMarkers(apple.title)
        val ytMarkers = versionMarkers(yt.title)
        return if (appleYear != null && ytYear != null) appleMarkers - "feat" == ytMarkers - "feat" else appleMarkers == ytMarkers
    }

    /** The YouTube Music album of one of the artist's own Apple releases: the same release, credited to this artist. */
    internal fun pickReleaseMatch(apple: AppleMusicArtistPage.Album, candidates: List<AlbumItem>, artistName: String): AlbumItem? {
        val names = creditNames(artistName)
        return candidates.firstOrNull { yt -> sameRelease(apple, yt) && creditedToAny(yt, names) }
    }

    /** Apple shows a handful of editorial playlists per artist; their songs are only read and matched when one is opened. */
    const val MAX_PLAYLISTS = 6

    /** Round 2 («Esenciales de Apple»): Apple's editorial playlists of the artist as list tiles, in Apple's order (no search at all). */
    internal fun playlistTiles(apple: AppleMusicArtistPage.Sections): List<PlaylistItem> =
        apple.playlists.take(MAX_PLAYLISTS).mapNotNull { playlist ->
            val key = ArtistLists.appleKey(ArtistLists.Kind.APPLE_PLAYLIST, apple.store, playlist.appleId) ?: return@mapNotNull null
            ArtistLists.tile(key, playlist.title, playlist.curator, AppleMusicArtistPage.artworkUrl(playlist.artwork))
        }

    /**
     * The page's shelves with [extras] merged in, before the screen ranks them:
     * - the live albums leave every own shelf (Álbumes, Sencillos…; a shelf left empty goes) and get their own [liveTitle] shelf;
     * - round 2: the compilations do the same into the compilations shelf, and Apple's albums and singles the page lacks join the
     *   albums and singles shelves at their year;
     * - the «Aparece en» matches join the page's guest shelf after its own items (a new [appearsOnTitle] shelf when it has none), and
     *   after them Spotify's «Se incluye en» playlists ([includedIn], round 2);
     * - the similar artists join the page's artists shelf, YouTube Music's first and then Apple's (a new [similarTitle] shelf when none).
     * A repeated id is never added twice.
     */
    fun merge(
        sections: List<ArtistSection>,
        extras: Extras?,
        liveTitle: String,
        appearsOnTitle: String,
        similarTitle: String,
        includedIn: List<PlaylistItem> = emptyList(),
        albumsTitle: String = "",
        singlesTitle: String = "",
        compilationsTitle: String = "",
    ): List<ArtistSection> {
        if ((extras == null || extras.isEmpty) && includedIn.isEmpty()) return sections
        val extras = extras ?: Extras.EMPTY
        var out = sections
        if (extras.liveAlbums.isNotEmpty()) {
            val liveIds = extras.liveAlbums.mapTo(HashSet()) { it.id }
            val liveReleases = extras.liveAlbums.mapTo(HashSet()) { ArtistDiscography.keyOf(it) }
            out = out.mapNotNull { section ->
                if (isArtistGuestSectionTitle(section.title)) return@mapNotNull section
                val kept = section.items.filterNot { it is AlbumItem && (it.id in liveIds || ArtistDiscography.keyOf(it) in liveReleases) }
                when {
                    kept.size == section.items.size -> section
                    kept.isEmpty() -> null
                    else -> section.copy(items = kept)
                }
            } + ArtistSection(title = liveTitle, items = extras.liveAlbums, moreEndpoint = null)
        }
        // Round 2 («el apartado de Recopilaciones que se alimente de Apple Music», never repeated): the compilations leave every other own
        // shelf and join the page's compilations shelf (a new [compilationsTitle] one when it has none).
        if (extras.compilations.isNotEmpty() && compilationsTitle.isNotBlank()) {
            val compilationAlbums = extras.compilations.filterIsInstance<AlbumItem>()
            val ids = compilationAlbums.mapTo(HashSet()) { it.id }
            val releases = compilationAlbums.mapTo(HashSet()) { ArtistDiscography.keyOf(it) }
            fun isCompilationsShelf(section: ArtistSection) =
                !isArtistGuestSectionTitle(section.title) && appleArtistSectionRank(section.title) == COMPILATIONS_RANK
            out = out.mapNotNull { section ->
                if (isArtistGuestSectionTitle(section.title) || isCompilationsShelf(section)) return@mapNotNull section
                val kept = section.items.filterNot { it is AlbumItem && (it.id in ids || ArtistDiscography.keyOf(it) in releases) }
                when {
                    kept.size == section.items.size -> section
                    kept.isEmpty() -> null
                    else -> section.copy(items = kept)
                }
            }
            out = unionInto(out, extras.compilations, compilationsTitle, ::isCompilationsShelf)
        }
        // Round 2 («toda su discografía sea la de YouTube más la de Apple Music»): Apple's albums and singles the page lacks join its own
        // albums and singles shelves at their year (new [albumsTitle] / [singlesTitle] shelves when the page has none).
        val shown = out.flatMapTo(HashSet()) { section -> section.items.map { it.id } }
        out = intoReleaseShelf(out, extras.albums.filter { it.id !in shown }, albumsTitle, ALBUMS_RANK)
        out = intoReleaseShelf(out, extras.singles.filter { it.id !in shown }, singlesTitle, SINGLES_RANK)
        // A collaboration the page's guest shelf already shows (under another id: studio vs live edition, album vs song) is not added again.
        val shownGuests = guestKeysOf(out)
        val appearsOn = extras.appearsOn.filter { albumKey(it.title) !in shownGuests } + includedIn
        if (appearsOn.isNotEmpty()) {
            out = unionInto(out, appearsOn, appearsOnTitle) { section ->
                isArtistGuestSectionTitle(section.title) && section.items.none { it is PlaylistItem && !ArtistLists.isListTile(it) }
            }
        }
        if (extras.similarArtists.isNotEmpty()) {
            out = unionInto(out, extras.similarArtists, similarTitle) { section ->
                section.items.isNotEmpty() && section.items.all { it is ArtistItem }
            }
        }
        return out
    }

    /**
     * [items] (an own discography «Ver todos» list) without the albums the artist page shows under «Álbumes en vivo» ([live]): the same
     * id, the same release ([ArtistDiscography.keyOf]) or, for a title that says live, an album or playlist with that live title — what the
     * iTunes completion of the list files a live edition under ([reconKey]).
     */
    fun withoutLiveAlbums(items: List<YTItem>, live: List<AlbumItem>): List<YTItem> {
        if (live.isEmpty()) return items
        val ids = live.mapTo(HashSet()) { it.id }
        val releases = live.mapTo(HashSet()) { ArtistDiscography.keyOf(it) }
        val liveTitles = live.filter { isLive(it.title) }.mapTo(HashSet()) { reconKey(it.title) }
        return items.filterNot { item ->
            (item is AlbumItem && (item.id in ids || ArtistDiscography.keyOf(item) in releases)) ||
                ((item is AlbumItem || item is PlaylistItem) && reconKey(item.title) in liveTitles)
        }
    }

    /**
     * Round 2: [items] (an own discography «Ver todos» list) and then the Apple releases the artist page added to that shelf ([added])
     * that the list does not have — not by id, nor as the same title ([reconKey]: what the iTunes completion files a release under).
     */
    fun withAdditions(items: List<YTItem>, added: List<YTItem>): List<YTItem> {
        if (added.isEmpty()) return items
        val ids = items.mapTo(HashSet()) { it.id }
        val titles = items.filter { it is AlbumItem || it is PlaylistItem }.mapTo(HashSet()) { reconKey(it.title) }
        val missing = added.filter { it.id !in ids && reconKey(it.title) !in titles }
        return if (missing.isEmpty()) items else items + missing
    }

    /** [appleArtistSectionRank] of the artist's own albums, singles & EPs and compilations shelves. */
    private const val ALBUMS_RANK = 4
    private const val SINGLES_RANK = 7
    private const val COMPILATIONS_RANK = 9

    /** The year of a release on a shelf: an album's, or the one a built Apple release carries ([ArtistLists.tile] subtitle). */
    internal fun releaseYear(item: YTItem): Int? = when (item) {
        is AlbumItem -> item.year
        is PlaylistItem -> item.songCountText?.trim()?.takeIf { ArtistLists.isListTile(item) && it.length == 4 }?.toIntOrNull()
        else -> null
    }

    /** [items] with [added] (not already there by id) each placed before the first item of an older year; one without a year goes last. */
    internal fun insertByYear(items: List<YTItem>, added: List<YTItem>): List<YTItem> {
        val out = items.toMutableList()
        for (item in added) {
            if (out.any { it.id == item.id }) continue
            val year = releaseYear(item)
            val at = if (year == null) -1 else out.indexOfFirst { other -> releaseYear(other)?.let { it < year } == true }
            if (at < 0) out.add(item) else out.add(at, item)
        }
        return out
    }

    /** The [appleArtistSectionRank] of an own release shelf; «Sencillos» alone, which has none, is read as singles (as its «Ver todos» is). */
    private fun releaseShelfRank(title: String): Int {
        if (isArtistGuestSectionTitle(title)) return -1
        val rank = appleArtistSectionRank(title)
        return if (rank != ALBUMS_RANK && title.contains("sencillo", ignoreCase = true)) SINGLES_RANK else rank
    }

    /** The Apple releases [extras] added to the own shelf titled [title] (its «Ver todos» shows them too); empty for any other shelf. */
    fun additionsFor(title: String, extras: Extras?): List<YTItem> = when (releaseShelfRank(title)) {
        ALBUMS_RANK -> extras?.albums.orEmpty()
        SINGLES_RANK -> extras?.singles.orEmpty()
        else -> emptyList()
    }

    private fun intoReleaseShelf(sections: List<ArtistSection>, added: List<YTItem>, title: String, rank: Int): List<ArtistSection> {
        if (added.isEmpty()) return sections
        val at = sections.indexOfFirst { section -> releaseShelfRank(section.title) == rank && section.items.none { it is SongItem } }
        if (at < 0) {
            return if (title.isBlank()) sections else sections + ArtistSection(title = title, items = insertByYear(emptyList(), added), moreEndpoint = null)
        }
        val target = sections[at]
        return sections.toMutableList().apply { this[at] = target.copy(items = insertByYear(target.items, added)) }
    }

    private fun unionInto(
        sections: List<ArtistSection>,
        added: List<YTItem>,
        newTitle: String,
        isTarget: (ArtistSection) -> Boolean,
    ): List<ArtistSection> {
        val at = sections.indexOfFirst(isTarget)
        if (at < 0) return sections + ArtistSection(title = newTitle, items = added, moreEndpoint = null)
        val target = sections[at]
        val union = (target.items + added).distinctBy { it.id }
        if (union.size == target.items.size) return sections
        return sections.toMutableList().apply { this[at] = target.copy(items = union) }
    }
}
