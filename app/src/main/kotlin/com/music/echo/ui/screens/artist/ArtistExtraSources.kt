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
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs

/**
 * Owner 2026-12-03: «"Aparece en" = YouTube Music + Apple Music; "A los fans podría gustarle" = YouTube Music + Apple Music, unidos; y
 * separa los álbumes en vivo como lo hace Apple Music, sin ponerlos repetidos». The Apple shelves ([AppleMusicArtistPage]) turned into
 * PLAYABLE YouTube Music items — an Apple album or artist with no YouTube Music match is never shown — and merged into the page's own
 * shelves at draw time (never written into the cached [com.music.innertube.pages.ArtistPage]).
 */
object ArtistExtraSources {

    /** The YouTube Music items the Apple shelves matched, in Apple's order. */
    @kotlinx.serialization.Serializable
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
        /**
         * Round 5 («la discografía… complétala por medio de Apple Music»): Apple's live albums YouTube Music has no album for — a user's
         * playlist of it ([acceptPlaylist]) or the list built from its songs — after [liveAlbums] on the live shelf.
         */
        val liveLists: List<PlaylistItem> = emptyList(),
        /** Round 5: Apple's year of each added YouTube playlist (by id), so it takes its place by date on its shelf ([insertByYear]). */
        val years: Map<String, Int> = emptyMap(),
        /** Review fix: the Apple release (its id) each added item stands for, by item id — what [plus] never shows twice. */
        val appleIds: Map<String, String> = emptyMap(),
        /** Row 1069: Apple's «Álbumes imprescindibles» as Apple lists them; the page shows them as its own items ([essentialItems]). */
        val essentials: List<AppleMusicArtistPage.Essential> = emptyList(),
        /**
         * Row 1221 (second review): the store release each «Aparece en» item stands for, by item id (Apple's plain id, Spotify's
         * [SPOTIFY_ID_PREFIX]) — so [withoutSources] takes away one store's guests alone. Empty in a copy kept before it.
         */
        val appearsOnIds: Map<String, String> = emptyMap(),
        /**
         * Owner 2026-12-16 («el orden de su discografía de Apple Music… sí o sí»): each item's place on Apple's albums shelf, by item id —
         * the page's own albums Apple lists and the ones it added ([orderByApple]). Apple's releases only: none of Spotify's or Deezer's.
         */
        val appleAlbumOrder: Map<String, Int> = emptyMap(),
        /** The same for Apple's singles and EPs shelf. */
        val appleSingleOrder: Map<String, Int> = emptyMap(),
    ) {
        val isEmpty: Boolean
            get() = liveAlbums.isEmpty() && appearsOn.isEmpty() && similarArtists.isEmpty() && playlists.isEmpty() &&
                albums.isEmpty() && singles.isEmpty() && compilations.isEmpty() && latest == null && liveLists.isEmpty()

        /**
         * These items, then those of [other] that are not here — by id, nor as the same Apple release ([appleIds]: a later run's
         * playlist and an earlier run's built list of one release are one): a retry never loses what an earlier partial run found.
         */
        operator fun plus(other: Extras): Extras {
            val taken = appleIds.values.toHashSet()
            fun <T : YTItem> join(mine: List<T>, theirs: List<T>): List<T> =
                (mine + theirs.filter { item -> other.appleIds[item.id]?.let { it !in taken } ?: true }).distinctBy { it.id }
            return Extras(
                join(liveAlbums, other.liveAlbums),
                (appearsOn + other.appearsOn).distinctBy { it.id },
                (similarArtists + other.similarArtists).distinctBy { it.id },
                (playlists + other.playlists).distinctBy { it.id },
                join(albums, other.albums),
                join(singles, other.singles),
                join(compilations, other.compilations),
                latest ?: other.latest,
                topSongs.ifEmpty { other.topSongs },
                join(liveLists, other.liveLists),
                other.years + years,
                other.appleIds + appleIds,
                essentials.ifEmpty { other.essentials },
                other.appearsOnIds + appearsOnIds,
                appleAlbumOrder.ifEmpty { other.appleAlbumOrder },
                appleSingleOrder.ifEmpty { other.appleSingleOrder },
            )
        }

        /**
         * Row 1221 (review): these extras without what came from a source that answered with a catalogue that is not the artist's
         * ([apple], [spotify], [deezer]: true = take it away) — each added release by the store id it stands for ([appleIds]: Apple's
         * plain, Spotify's [SPOTIFY_ID_PREFIX], Deezer's [DEEZER_ID_PREFIX]); with Apple's, also its playlists, similar artists,
         * «Imprescindibles» and a latest release no other store's id stands for. «Aparece en» (only Apple and Spotify add to it): each
         * store's guests by [appearsOnIds]; one with no store noted (a copy kept before them) goes when either store is taken away. A copy
         * kept from another day or an older rule never keeps a namesake's releases once his source answers.
         */
        fun withoutSources(apple: Boolean, spotify: Boolean, deezer: Boolean): Extras {
            if (!apple && !spotify && !deezer) return this
            fun gone(id: String): Boolean {
                val source = appleIds[id] ?: return false
                return when {
                    source.startsWith(SPOTIFY_ID_PREFIX) -> spotify
                    source.startsWith(DEEZER_ID_PREFIX) -> deezer
                    else -> apple
                }
            }
            fun <T : YTItem> kept(items: List<T>): List<T> = items.filterNot { gone(it.id) }
            fun guestGone(id: String): Boolean {
                val source = appearsOnIds[id] ?: return apple || spotify
                return if (source.startsWith(SPOTIFY_ID_PREFIX)) spotify else apple
            }
            val latestId = latest?.item?.id
            val latestGone = latestId != null && (gone(latestId) || (apple && appleIds[latestId] == null))
            return copy(
                liveAlbums = kept(liveAlbums),
                appearsOn = appearsOn.filterNot { guestGone(it.id) },
                similarArtists = if (apple) emptyList() else similarArtists,
                playlists = if (apple) emptyList() else playlists,
                albums = kept(albums),
                singles = kept(singles),
                compilations = kept(compilations),
                latest = latest.takeUnless { latestGone },
                liveLists = kept(liveLists),
                essentials = if (apple) emptyList() else essentials,
                appleIds = appleIds.filterKeys { !gone(it) },
                appearsOnIds = appearsOnIds.filterKeys { !guestGone(it) },
                appleAlbumOrder = if (apple) emptyMap() else appleAlbumOrder,
                appleSingleOrder = if (apple) emptyMap() else appleSingleOrder,
            )
        }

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
    @kotlinx.serialization.Serializable
    data class Latest(val item: YTItem, val releaseDate: String?)

    /** What [resolveLatest] gave, and whether every request answered (a partial result is asked again on the next visit). */
    data class LatestResolved(val latest: Latest?, val complete: Boolean)

    /** What building a release from its songs gave: the list tile, or null when none of its songs is on YouTube Music. */
    data class Built(val tile: PlaylistItem?)

    // Owner 2026-12-03, round 4 («Aparece en no lo está completando… quiero todas las playlists de Apple Music… en Recopilaciones hay 22
    // y en Aura solo 2»): no cap on how many of Apple's albums, singles, live albums, compilations and «Aparece en» albums are matched and
    // shown. What keeps it fast and light instead: every search runs under the ONE limit the artist page's background matching shares
    // (searchLimit, see SpotifyImportRepository's MAX_CONCURRENT_MATCHES), the artist's own YouTube Music releases and the session's
    // earlier answers are looked at before any search ([MatchMemo]), each release costs at most one search, and a run stops searching
    // after [MAX_CONSECUTIVE_FAILURES] failed searches in a row (a 429) — the artist page resumes it later.

    /** Songs of a release built from its songs matched before its tile is shown (the rest only when it is opened). */
    const val BUILT_CHECK_TRACKS = 1

    /**
     * Round 5 («si en YouTube un usuario normal lo subió como álbum o como playlist, agrégalo»): an Apple release of at least this many
     * songs with no YouTube Music album is looked for as a playlist ([acceptPlaylist]); a shorter one (a single) is built from its songs.
     */
    const val PLAYLIST_MIN_TRACKS = 4

    /** Playlists of a search whose title fits that are opened to compare their songs ([acceptPlaylist]), per release. */
    const val PLAYLIST_CANDIDATES = 2

    /** Failed searches in a row after which a run stops searching (YouTube Music is refusing: 429 or no network). */
    const val MAX_CONSECUTIVE_FAILURES = 3

    private const val PARALLEL_SEARCHES = 3

    /**
     * The searches of one run under [gate]: [search] answers null when the search failed, and after [MAX_CONSECUTIVE_FAILURES] failures
     * in a row it searches no more (each later one answers null at once); [matchOnce] answers from [memo] first. [complete] is false once
     * any search went unanswered.
     */
    private class SearchRun(private val gate: Semaphore, private val memo: MatchMemo?, private val memoPrefix: String) {
        val complete = AtomicBoolean(true)
        private val failuresInARow = AtomicInteger(0)

        suspend fun <T> search(block: suspend () -> List<T>?): List<T>? {
            val found = if (failuresInARow.get() >= MAX_CONSECUTIVE_FAILURES) {
                null
            } else {
                gate.withPermit {
                    // Checked again: the failures may have come while this one waited for its turn.
                    if (failuresInARow.get() >= MAX_CONSECUTIVE_FAILURES) return@withPermit null
                    runCatching { block() }.getOrNull()
                        .also { if (it == null) failuresInARow.incrementAndGet() else failuresInARow.set(0) }
                }
            }
            if (found == null) complete.set(false)
            return found
        }

        /** [key]'s answer from [memo], else [pick] of one search's hits (remembered): (whether it was answered, its match). */
        suspend fun <T> matchOnce(key: String, query: suspend () -> List<T>?, pick: (List<T>) -> YTItem?): Pair<Boolean, YTItem?> {
            memo?.lookup("$memoPrefix|$key")?.let { return true to it.match }
            val found = search(query) ?: return false to null
            val match = pick(found)
            memo?.put("$memoPrefix|$key", match)
            return true to match
        }
    }

    /**
     * The YouTube Music match of each Apple item answered this session ([resolve]'s `memo`), so a run resumed after a failure, or another
     * artist sharing a release, searches only what was never answered. A null match = searched, not on YouTube Music. Least recently used
     * entries go past [max].
     */
    class MatchMemo(private val max: Int = 2_000) {
        private object None
        private val entries = object : LinkedHashMap<String, Any>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Any>?) = size > max
        }

        /** Null when [key] was never answered; else the answer (its match, or null). */
        @Synchronized
        fun lookup(key: String): Answer? = entries[key]?.let { Answer(it as? YTItem) }

        @Synchronized
        fun put(key: String, match: YTItem?) {
            entries[key] = match ?: None
        }

        /** Owner 2026-12-04: the matches whose item is one of [ids] (what an artist page kept on the phone shows), by key. */
        @Synchronized
        fun foundFor(ids: Set<String>): Map<String, YTItem> =
            entries.entries.mapNotNull { (key, match) -> (match as? YTItem)?.takeIf { it.id in ids }?.let { key to it } }.toMap()

        /** Matches kept on the phone ([foundFor]): an answer this session already has wins. */
        @Synchronized
        fun restore(found: Map<String, YTItem>) {
            for ((key, match) in found) if (key !in entries) entries[key] = match
        }

        /** Row 1239 (review): the answers to [keys] this session has — a match, or null for «none» — by key. */
        @Synchronized
        fun answersFor(keys: Collection<String>): Map<String, YTItem?> =
            keys.mapNotNull { key -> entries[key]?.let { key to (it as? YTItem) } }.toMap()

        /** Row 1239 (review): answers kept on the phone, «none» ones too ([answersFor]): an answer this session already has wins. */
        @Synchronized
        fun restoreAnswers(answers: Map<String, YTItem?>) {
            for ((key, match) in answers) if (key !in entries) entries[key] = match ?: None
        }

        data class Answer(val match: YTItem?)
    }

    private val CREDIT_SPLIT = Regex("""\s*(?:,|&|\by\b|\band\b|\bx\b|\bwith\b|\bcon\b)\s*""", RegexOption.IGNORE_CASE)

    internal fun albumKey(raw: String): String = ArtistDiscography.fold(iTunesDiscography.normalizeTitle(raw))

    internal fun isLive(raw: String): Boolean = reconKey(raw).endsWith(LIVE_MARKER)

    /**
     * Owner 2026-12-21 (Alex Campos): the same release title — by [albumKey], or whole when the stores bracket it differently: Apple's
     * «Acústico (El Sonido del Silencio)» is YouTube Music's «Acústico - El Sonido del Silencio» ([albumKey] drops only the bracket).
     */
    internal fun sameTitle(appleTitle: String, ytTitle: String): Boolean {
        val key = albumKey(appleTitle)
        if (key.isNotEmpty() && key == albumKey(ytTitle)) return true
        val whole = ArtistDiscography.fold(displayTitle(appleTitle))
        return whole.isNotEmpty() && whole == ArtistDiscography.fold(ytTitle)
    }

    /** Every artist named in one credit line ("Miel San Marcos & Daniel Calveti" → both), folded, plus the whole line. */
    internal fun creditNames(credit: String): Set<String> =
        (credit.split(CREDIT_SPLIT) + credit).map(ArtistDiscography::fold).filterTo(HashSet()) { it.isNotEmpty() }

    /** The [albumKey]s of the albums and songs on the page's guest shelves (YouTube Music's own, and the iTunes / «feat.» «Aparece en»). */
    internal fun guestKeysOf(sections: List<ArtistSection>): Set<String> =
        sections.filter { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }
            .filter { it is AlbumItem || it is SongItem }.mapTo(HashSet()) { albumKey(it.title) }

    /**
     * Row 1239 (third review): the stores' «Aparece en» records [resolve] matches — none a guest shelf of the page ([sections]) already
     * shows by title ([guestKeysOf]); the backlog restored from the phone is cut the same way.
     */
    internal fun appearsCandidates(records: List<AppleMusicArtistPage.Album>, sections: List<ArtistSection>): List<AppleMusicArtistPage.Album> {
        val shown = guestKeysOf(sections)
        return records.filter { albumKey(it.title) !in shown }
    }

    private fun creditsOf(item: YTItem): Set<String> = when (item) {
        is AlbumItem -> item.artists.orEmpty().flatMapTo(HashSet()) { creditNames(it.name) }
        is SongItem -> item.artists.flatMapTo(HashSet()) { creditNames(it.name) }
        is PlaylistItem -> creditNames(item.author?.name.orEmpty())
        else -> emptySet()
    }

    private fun leadOf(item: YTItem): String? = when (item) {
        is AlbumItem -> item.artists?.firstOrNull()?.name
        is SongItem -> item.artists.firstOrNull()?.name
        else -> null
    }?.let(ArtistDiscography::fold)?.takeIf { it.isNotEmpty() }

    private fun ownCopiesByTitle(sections: List<ArtistSection>): Map<String, List<YTItem>> =
        sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }
            .filter { it is AlbumItem || (it is PlaylistItem && ArtistLists.isListTile(it)) }
            .groupBy { albumKey(displayTitle(it.title)) }

    private fun isOnOwnShelf(item: YTItem, ownByKey: Map<String, List<YTItem>>): Boolean {
        if (item !is AlbumItem && item !is SongItem) return false
        val lead = leadOf(item) ?: return false
        return ownByKey[albumKey(displayTitle(item.title))].orEmpty().any { lead in creditsOf(it) }
    }

    /**
     * Row 1239: whether a store's guest may join the guest shelves of [sections] — not a collaboration a guest shelf shows by title
     * (an album or a song: studio vs live edition, album vs song), not one of the artist's own shelves' items (row 319: by id, or the
     * same title with its lead among the own copy's credits — a co-lead single Apple files as «Appears On»). [merge]'s rule; fourth
     * review: also for what «Aparece en» «Ver todo» adds outside the page (found as it is scrolled, or brought back), against the page's
     * shelves as drawn. Fifth review: plus [ownReleases], the stores' releases his page added to his own shelves since those were drawn
     * (a pass still running). Pure.
     */
    class GuestShelfRule(sections: List<ArtistSection>, ownReleases: List<YTItem> = emptyList()) {
        private val shownGuests = guestKeysOf(sections)
        private val ownIds = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMapTo(HashSet()) { section -> section.items.map { it.id } }
            .apply { ownReleases.mapTo(this) { it.id } }
        private val ownByKey = ownCopiesByTitle(sections + ArtistSection(OWN_RELEASES, ownReleases, null))

        // Row 1288 (review): a tile built from its songs ([ArtistLists.tile]) carries no credits — one of his own releases' title is his.
        fun admits(item: YTItem): Boolean = albumKey(item.title) !in shownGuests && item.id !in ownIds && !isOnOwnShelf(item, ownByKey) &&
            !(item is PlaylistItem && ArtistLists.isListTile(item) && albumKey(displayTitle(item.title)) in ownByKey)
    }

    // Row 1239 (fifth review): the title [GuestShelfRule] files [GuestShelfRule]'s own releases under — no guest shelf's.
    private const val OWN_RELEASES = "aura_own_releases"

    /**
     * Row 1221 (fifth review, owner 2026-12-14: «cosas que nada que ver»): [artists] (a YouTube Music release's or song's credit) are
     * this artist's — by his channel ([channelIds]) when the credit carries ids (the electronic Mora's «La Culpa» shares the urban Mora's
     * name, never his channel), else by one credited artist whose whole name (as [ArtistDiscography.fold]) is in [names]. Sixth review:
     * a credit YouTube sends as plain text with no link («Mora & Jhayco», innertube `artistCredit`) also by its FIRST artist — never by
     * another part: «Jesse & Joy» is not «Joy», «Jhayco & Mora» is not Mora's. Pure.
     */
    internal fun creditsOwn(artists: List<com.music.innertube.models.Artist>, names: Set<String>, channelIds: Set<String>): Boolean {
        if (channelIds.isNotEmpty() && artists.any { !it.id.isNullOrBlank() }) return artists.any { a -> a.id?.let { it in channelIds } == true }
        return artists.any { artist ->
            ArtistDiscography.fold(artist.name) in names ||
                (artist.id.isNullOrBlank() && ArtistDiscography.fold(artist.name.split(CREDIT_SPLIT).first()) in names)
        }
    }

    /** Row 1221 (fifth review): this artist's whole name, folded, as [creditsOwn] compares it. */
    internal fun ownName(artistName: String): Set<String> = setOf(ArtistDiscography.fold(artistName)).filterTo(HashSet()) { it.isNotEmpty() }

    private fun creditedToAny(album: AlbumItem, names: Set<String>, channelIds: Set<String> = emptySet()): Boolean =
        creditsOwn(album.artists.orEmpty(), names, channelIds)

    /**
     * The same live release: same title once edition words are dropped, and the same year (±1: Apple and YouTube Music date some
     * re-issues a year apart). Without a year on either side only two titles that BOTH say they are live count — Apple files some live
     * albums under a bare title («Poderoso», 1993) while a studio «Poderoso - Single» of 2025 also exists.
     */
    internal fun sameLiveAlbum(apple: AppleMusicArtistPage.Album, yt: AlbumItem): Boolean {
        if (!sameTitle(apple.title, yt.title)) return false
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
        channelIds: Set<String> = emptySet(),
    ): AlbumItem? {
        val names = artistName?.let(::ownName)
        val same = candidates.filter { yt -> sameLiveAlbum(apple, yt) && (names == null || creditedToAny(yt, names, channelIds)) }
        same.firstOrNull { isLive(it.title) }?.let { return it }
        if (isLive(apple.title) || albumKey(apple.title) in appleStudioKeys) return null
        val only = same.distinctBy { ArtistDiscography.fold(it.title) }.singleOrNull() ?: return null
        if (isEpOrSingle(only.title) && !isEpOrSingle(apple.title)) return null
        return only
    }

    /**
     * The YouTube Music release of one Apple «Aparece en» album: same title and liveness, credited to its primary artist (Apple's
     * subtitle; this artist only when Apple names none). Never one credited to this artist alone: it is HIS record of the same title,
     * not the guest one (Kygo's «Say Say Say (feat. Paul McCartney & Michael Jackson)» is not Michael Jackson's own «Say Say Say»).
     */
    internal fun pickAppearsOnMatch(
        apple: AppleMusicArtistPage.Album,
        candidates: List<AlbumItem>,
        artistName: String,
    ): AlbumItem? {
        val key = albumKey(apple.title)
        if (key.isEmpty()) return null
        val live = isLive(apple.title)
        // Apple's subtitle is plain text naming the primary artists (split at its «&», «,»…); YouTube's credit is compared whole.
        // Row 1239 (eleventh review): a Spotify record names its artists each whole («Tyler, The Creator», never «Tyler»); twelfth
        // review: and all of them as one, as the line did (Spotify's ["Wisin", "Yandel"] is YouTube Music's «Wisin & Yandel»).
        val names = (
            apple.leadArtists?.let { artists ->
                (artists + artists.joinToString(" ")).mapTo(HashSet(), ArtistDiscography::fold).apply { remove("") }
            } ?: creditNames(apple.subtitle.orEmpty())
            ).ifEmpty { ownName(artistName) }
        // Row 1239 (review, «nada ajeno al artista»): a «Various Artists» compilation of a generic title («Navidad», «Worship Hits») is
        // also another label's — it is this one only of the same year (±1, as [sameLiveAlbum]); a year unknown on either side: none.
        if (names.any { it in VARIOUS_ARTISTS }) {
            val year = apple.guestYear ?: return null
            return candidates.firstOrNull { yt ->
                albumKey(yt.title) == key && isLive(yt.title) == live && creditedToAny(yt, names + VARIOUS_ARTISTS) &&
                    yt.year?.let { abs(it - year) <= 1 } == true
            }
        }
        return candidates.firstOrNull { yt -> albumKey(yt.title) == key && isLive(yt.title) == live && creditedToAny(yt, names) }
    }

    /** Row 1288: an «Aparece en» record credited to «Various Artists» (its primary artists, as [pickAppearsOnMatch] reads them). */
    internal fun isVariousArtistsRecord(album: AppleMusicArtistPage.Album): Boolean =
        (album.leadArtists?.map(ArtistDiscography::fold) ?: creditNames(album.subtitle.orEmpty())).any { it in VARIOUS_ARTISTS }

    /** The YouTube Music album search for one «Aparece en» record: its primary artist (this artist when it names none) and its title. */
    internal fun appearsQuery(album: AppleMusicArtistPage.Album, artistName: String): String {
        // Row 1239 (eleventh review): Spotify's first artist whole («Tyler, The Creator»), not the first piece of its «, » line.
        val primary = (album.leadArtists?.firstOrNull() ?: album.subtitle?.split(CREDIT_SPLIT)?.firstOrNull())?.trim().orEmpty()
            .ifEmpty { artistName }
        return "$primary ${album.title}"
    }

    /** Row 1239 (review): the [MatchMemo] key of one «Aparece en» record of [store] — the artist page's and its «Ver todo»'s alike. */
    fun appearsMemoKey(store: String, appleId: String): String = "$store|appears|$appleId"

    /**
     * Row 1239 (review, rule 7): one «Aparece en» record matched outside the artist page (its «Ver todo», [ArtistGuestBacklog]) exactly
     * as [resolve] matches it: [memo] first, else one album search ([appearsQuery]) and [pickAppearsOnMatch], the answer remembered.
     * (whether it was answered, its album); a search that failed is no answer.
     */
    suspend fun matchGuest(
        album: AppleMusicArtistPage.Album,
        store: String,
        artistName: String,
        searchAlbums: suspend (String) -> List<AlbumItem>?,
        memo: MatchMemo?,
    ): Pair<Boolean, AlbumItem?> {
        val key = appearsMemoKey(store, album.appleId)
        memo?.lookup(key)?.let { return true to (it.match as? AlbumItem) }
        val found = runCatching { searchAlbums(appearsQuery(album, artistName)) }.getOrNull() ?: return false to null
        val match = pickAppearsOnMatch(album, found, artistName)
        memo?.put(key, match)
        return true to match
    }

    /**
     * Row 1039 (owner 2026-12-09, Funky: «álbumes que no tienen nada que ver con el cantante»): whether a catalogue found by the artist's
     * NAME ([sourceTitles]: an Apple page's or a Spotify profile's releases and top songs, the iTunes search's titles) is the artist's
     * ([ownTitles]: what YouTube Music lists as his): at least two titles in common ([albumKey]), or one when either side has three or
     * fewer. Nothing to compare is no proof: false.
     */
    internal fun sameArtistCatalog(sourceTitles: Collection<String>, ownTitles: Collection<String>): Boolean {
        val source = sourceTitles.mapTo(HashSet()) { albumKey(displayTitle(it)) }.apply { remove("") }
        val own = ownTitles.mapTo(HashSet()) { albumKey(displayTitle(it)) }.apply { remove("") }
        val shared = source.count { it in own }
        return shared >= 2 || (shared == 1 && minOf(source.size, own.size) <= 3)
    }

    /**
     * Row 1221 (owner 2026-12-14, «en las discografías me sigue agregando cosas que nada que ver»): [sameArtistCatalog] for what ADDS
     * releases to his discography, without what measured namesakes of iTunes share by chance — one title («Runaway» of AURORA and of a
     * house act Aurora, «La Culpa» of two Mora), a song named after themselves («Nova» of three Nova, «Angel») or an «Intro»: at least two
     * titles in common, neither the artist's own name ([artistName]) nor an intro, outro, interlude or skit. Review: one title in common
     * is never enough, not even when it is all [sourceTitles] has — such a source does add things beyond its titles (Apple's «Aparece
     * en», «Esenciales», playlists and similar artists, Spotify's «Aparece en»), and one chance title («Runaway») let a namesake's in.
     * The owner prefers a discography that lacks something to one with a stranger's records: a newcomer with one song on YouTube Music
     * gets nothing from the stores until he has two. Nothing to compare is no proof: false.
     */
    internal fun provenSameArtist(sourceTitles: Collection<String>, ownTitles: Collection<String>, artistName: String): Boolean {
        val source = sourceTitles.mapTo(HashSet()) { albumKey(displayTitle(it)) }.apply { remove("") }
        val own = ownTitles.mapTo(HashSet()) { albumKey(displayTitle(it)) }.apply { remove("") }
        val name = albumKey(artistName)
        val shared = source.count { it in own && it != name && !NO_PROOF_TITLE.matches(it) }
        return shared >= 2
    }

    /** Row 1221: a title (as [albumKey]) many artists' records carry, so no proof of whose a catalogue is. */
    private val NO_PROOF_TITLE = Regex("""(?:intro|outro|interlude|interludio|skit)(?: \d+)?""")

    /** Row 1039: the titles of the songs and releases on the page's own shelves (no guest shelf), for [sameArtistCatalog]. */
    internal fun ownTitlesOf(sections: List<ArtistSection>): List<String> = ownItemsOf(sections).map { it.title }

    /** Row 1221 (second review): the songs and releases of [ownTitlesOf], for [iad1tya.echo.music.viewmodels.ArtistHomonyms.noteProof]. */
    internal fun ownItemsOf(sections: List<ArtistSection>): List<YTItem> =
        sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }.filter { it is SongItem || it is AlbumItem }

    /** Row 1039: the titles of an Apple page that tell whose it is: its releases and top songs. */
    internal fun catalogTitles(apple: AppleMusicArtistPage.Sections): List<String> =
        (apple.studioAlbums + apple.singles + apple.liveAlbums + apple.compilations + listOfNotNull(apple.latestRelease)).map { it.title } +
            apple.topSongs

    /** Row 1039: the titles of a Spotify profile that tell whose it is: its releases and top songs. */
    internal fun catalogTitles(spotify: iad1tya.echo.music.spotify.SpotifyArtistInfo.Info): List<String> =
        (spotify.discography + listOfNotNull(spotify.latestRelease)).map { it.name } + spotify.topTracks.map { it.name }

    /**
     * Row 1039: [apple] without anything it would add as the artist's releases — its page could not be confirmed as his. Row 1221
     * (review): nor its playlists and similar artists — a namesake's «Esenciales» and fans are not his. Its top songs stay: they only
     * order the songs his page already shows.
     */
    internal fun withoutReleases(apple: AppleMusicArtistPage.Sections): AppleMusicArtistPage.Sections =
        apple.copy(
            studioAlbums = emptyList(), singles = emptyList(), liveAlbums = emptyList(), compilations = emptyList(),
            appearsOn = emptyList(), latestRelease = null, essentials = emptyList(), playlists = emptyList(), similarArtists = emptyList(),
        )

    private val FIRST_VOLUME = Regex("""^(.*?)[\s,]*\(?\s*vol(?:ume|\.)?\s*(?:1|i|one)\s*\)?$""", RegexOption.IGNORE_CASE)

    /** Row 1039: «La Locura, Vol. 1» / «X Vol. 1» / «X (Vol. 1)» → «La Locura» / «X»; null for any other title. */
    internal fun withoutFirstVolume(title: String): String? =
        FIRST_VOLUME.matchEntire(displayTitle(title).trim())?.groupValues?.get(1)?.trim()?.takeIf { albumKey(it).isNotEmpty() }

    /**
     * Row 1039 (Funky: «La Locura» and «La Locura, Vol. 1», the same cover, both listed): the Apple release «X, Vol. 1» is YouTube Music's
     * album «X» of the same year when most of its songs are there: as many songs (within 3, or 30 %) and 70 % of Apple's [tracks] found
     * among the album's [songs] ([matchedTracks]).
     */
    internal fun sameFirstVolume(
        apple: AppleMusicArtistPage.Album,
        yt: AlbumItem,
        tracks: List<AppleMusicArtistPage.Track>,
        songs: List<SongItem>,
    ): Boolean {
        val bare = withoutFirstVolume(apple.title) ?: return false
        val year = apple.year ?: return false
        if (yt.year != year || albumKey(yt.title) != albumKey(bare) || isLive(yt.title) != isLive(apple.title)) return false
        val n = tracks.size
        if (n == 0 || abs(songs.size - n) > maxOf(3, maxOf(songs.size, n) * 3 / 10)) return false
        val (found, _) = matchedTracks(apple.title, tracks.map { it.title }, tracks.map { it.durationMs }, songs)
        return found * 10 >= n * 7
    }

    /** The YouTube Music channel of one Apple similar artist: exactly the same name, a real channel (UC…). */
    internal fun pickArtistMatch(name: String, candidates: List<ArtistItem>): ArtistItem? {
        val wanted = ArtistDiscography.fold(name)
        if (wanted.isEmpty()) return null
        return candidates.firstOrNull { it.id.startsWith("UC") && ArtistDiscography.fold(it.title) == wanted }
    }

    /**
     * Matches the Apple shelves on YouTube Music — every item of them (round 4: no cap), in the order the page
     * draws its shelves (the latest release, the albums and singles the page lacks, the live albums, the compilations, the similar
     * artists; row 1239's review: «Aparece en» last, only its first [appearsBudget] records) so the shelves on screen fill first.
     * Each Apple item is looked for, before any search, in [memo] and — an own
     * release, never an «Aparece en» album — among the page's own albums and the artist's other YouTube Music releases ([ownCatalog]: its
     * own «Ver todos» lists, the library's albums of this artist); else with ONE search. At most [PARALLEL_SEARCHES] searches run at a time ([searchLimit]: the artist page passes the limit all its
     * background matching shares). [onProgress] gets what is matched so far each time an item is found, so the shelves fill in gradually.
     * A search answers null when it failed — the result then is not [Resolved.complete] — and after [MAX_CONSECUTIVE_FAILURES] such
     * answers in a row nothing more is searched in this run (the artist page resumes it later, [memo] keeping what was answered).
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
        ownCatalog: List<AlbumItem> = emptyList(),
        memo: MatchMemo? = null,
        onProgress: (Extras) -> Unit = {},
        /** A playlist search ([featured]: YouTube Music's featured playlists, else the community ones); null when unanswered. */
        searchPlaylists: suspend (query: String, featured: Boolean) -> List<PlaylistItem>? = { _, _ -> emptyList() },
        /** The release built from its songs, users' uploads of the songs still missing allowed (the last resort, after the playlists). */
        buildFromUploads: suspend (AppleMusicArtistPage.Album) -> Built? = { Built(null) },
        playlistSongs: suspend (String) -> List<SongItem>? = { emptyList() },
        /** The song titles of an Apple release (null: unanswered; empty: none known). Without it, no playlist is looked for: just built. */
        releaseTracks: (suspend (AppleMusicArtistPage.Album) -> List<AppleMusicArtistPage.Track>?)? = null,
        onShelvesMatched: () -> Unit = {},
        onLatestReady: () -> Unit = {},
        /** Row 1039: the songs of a YouTube Music album (null: unanswered), to tell Apple's «X, Vol. 1» is it ([sameFirstVolume]). */
        albumSongs: suspend (String) -> List<SongItem>? = { null },
        /** Row 1221 (fifth review): this artist's channel ids — a search hit carrying ids is his only by one of them. */
        artistChannelIds: Set<String> = setOfNotNull(artistChannelId.takeIf { it.startsWith("UC") }),
        /** Row 1239 (review, rule 7): the first «Aparece en» records searched here ([APPEARS_PAGE_BUDGET]); the rest only from [memo]. */
        appearsBudget: Int = Int.MAX_VALUE,
        /** Row 1239 (review): what the «Aparece en» searches wait for — the page's other matching (similar artists, Populares) first. */
        beforeGuests: suspend () -> Unit = {},
        /** Row 1239 (review): the «Aparece en» records past [appearsBudget] that [memo] has no answer for — its «Ver todo»'s to match. */
        onGuestBacklog: (List<AppleMusicArtistPage.Album>) -> Unit = {},
    ): Resolved = coroutineScope {
        val ownAlbums = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
        val knownArtists = sections.flatMap { it.items }.filterIsInstance<ArtistItem>()
            .mapTo(HashSet()) { ArtistDiscography.fold(it.title) }
            .apply { add(ArtistDiscography.fold(artistName)) }
        val run = SearchRun(searchLimit, memo, apple.store)
        val complete = run.complete
        suspend fun <T> matchOnce(key: String, query: suspend () -> List<T>?, pick: (List<T>) -> YTItem?) = run.matchOnce(key, query, pick)

        // Round 2: Apple's latest release, its albums and singles the page lacks and its compilations; one with no YouTube Music album
        // is a playlist of it or built from its songs ([fallback], round 5: every one). Only the page's OWN shelves count as having a release (row
        // 319): a guest shelf («Aparece en», the iTunes / «feat.» one) holds other artists' records, a search hit must be credited to this
        // artist ([pickReleaseMatch]) and [ownCatalog] only holds the artist's own releases.
        fun onOwnPage(album: AppleMusicArtistPage.Album) = ownAlbums.firstOrNull { sameRelease(album, it) }
        fun inCatalog(album: AppleMusicArtistPage.Album) = onOwnPage(album) ?: ownCatalog.firstOrNull { sameRelease(album, it) }
        val missingAlbums = apple.studioAlbums.filter { onOwnPage(it) == null }
        val missingSingles = apple.singles.filter { onOwnPage(it) == null }
        val compilations = ownCompilations(apple)
        val wanted = (listOfNotNull(apple.latestRelease) + missingSingles + missingAlbums + compilations)
            .filter { onOwnPage(it) == null }
            .distinctBy { it.appleId }
        val studioKeys = apple.studioAlbums.mapTo(HashSet()) { albumKey(it.title) }
        // Round 7: how many of the artist's own Apple releases bear each title (liveness included): one only lets [pickReleaseMatch] look past the year.
        fun titleOf(album: AppleMusicArtistPage.Album) = albumKey(displayTitle(album.title)) + if (isLive(album.title)) "|live" else ""
        val titleCount = (apple.studioAlbums + apple.singles + apple.liveAlbums + apple.compilations).distinctBy { it.appleId }.groupingBy(::titleOf).eachCount()
        val appearsWanted = appearsCandidates(apple.appearsOn, sections)
        // Round 4 («A los fans también les podría interesar» = YouTube Music + Apple Music + Spotify, sin repetir): every one of Apple's
        // similar artists, a name the page already shows never searched.
        val similarWanted = apple.similarArtists
            .filter { ArtistDiscography.fold(it.name).let { name -> name.isNotEmpty() && name !in knownArtists } }
            .distinctBy { ArtistDiscography.fold(it.name) }

        val releases = ConcurrentHashMap<String, YTItem>()
        val liveLists = ConcurrentHashMap<String, PlaylistItem>()
        val years = ConcurrentHashMap<String, Int>()
        val live = ConcurrentHashMap<String, AlbumItem>()
        val appears = ConcurrentHashMap<String, AlbumItem>()
        val similar = ConcurrentHashMap<String, ArtistItem>()
        val latest = AtomicReference<Latest?>(null)

        // Owner 2026-12-16: Apple's own releases of a shelf ([Extras.appleAlbumOrder]), never the ones Spotify or Deezer added to it.
        fun appleOrderOf(albums: List<AppleMusicArtistPage.Album>): Map<String, Int> = HashMap<String, Int>().apply {
            albums.filterNot { it.appleId.startsWith(SPOTIFY_ID_PREFIX) || it.appleId.startsWith(DEEZER_ID_PREFIX) }
                .forEachIndexed { at, album -> (onOwnPage(album) ?: releases[album.appleId])?.let { if (it.id !in this) put(it.id, at) } }
        }

        fun snapshot() = Extras(
            liveAlbums = apple.liveAlbums.mapNotNull { live[it.appleId] }.distinctBy { it.id },
            appearsOn = appearsWanted.mapNotNull { appears[it.appleId] }.distinctBy { it.id },
            similarArtists = similarWanted.mapNotNull { similar[it.appleId] }.filter { it.id != artistChannelId }
                .distinctBy { it.id }.distinctBy { ArtistDiscography.fold(it.title) },
            playlists = playlistTiles(apple),
            albums = missingAlbums.mapNotNull { releases[it.appleId] }.distinctBy { it.id },
            singles = missingSingles.mapNotNull { releases[it.appleId] }.distinctBy { it.id },
            compilations = compilations.mapNotNull { onOwnPage(it) ?: releases[it.appleId] }.distinctBy { it.id },
            latest = latest.get(),
            topSongs = apple.topSongs.take(ArtistPopularOrder.MAX_RANKED),
            liveLists = apple.liveAlbums.mapNotNull { liveLists[it.appleId] }.distinctBy { it.id },
            years = HashMap(years),
            appleIds = HashMap<String, String>().apply {
                for ((appleId, item) in releases) put(item.id, appleId)
                for ((appleId, item) in liveLists) put(item.id, appleId)
                for ((appleId, item) in live) put(item.id, appleId)
                for (album in apple.studioAlbums + apple.singles + apple.liveAlbums + apple.compilations) {
                    onOwnPage(album)?.let { put(it.id, album.appleId) }
                }
            },
            essentials = apple.essentials,
            appearsOnIds = HashMap<String, String>().apply { for ((appleId, item) in appears) put(item.id, appleId) },
            appleAlbumOrder = appleOrderOf(apple.studioAlbums),
            appleSingleOrder = appleOrderOf(apple.singles),
        )
        val publishLock = Any()
        fun publish() = synchronized(publishLock) { onProgress(snapshot()) }

        // The latest release is shown at once; its date ([releaseDate]: an iTunes lookup, slow at times) comes on its own, never holding
        // the shelves or the searches back.
        val dating = java.util.concurrent.ConcurrentLinkedQueue<Deferred<Unit>>()
        fun setLatest(album: AppleMusicArtistPage.Album, item: YTItem) {
            latest.set(Latest(item, null))
            dating += async {
                val date = runCatching { releaseDate(album.appleId) }.getOrNull() ?: return@async
                if (latest.get()?.item === item) {
                    latest.set(Latest(item, date))
                    publish()
                }
            }
        }

        // What the page and the artist's own catalogue already have needs no search: shown at once.
        for (album in wanted) inCatalog(album)?.let { releases[album.appleId] = it }
        // Row 1239 (review, rule 7): past the page's budget, an «Aparece en» record is shown only from an answer already given (this
        // session's, or kept on the phone); the others wait for its «Ver todo».
        val appearsBacklog = appearsWanted.drop(appearsBudget.coerceAtLeast(0))
        val appearsUnanswered = ArrayList<AppleMusicArtistPage.Album>()
        for (album in appearsBacklog) {
            val answer = memo?.lookup(appearsMemoKey(apple.store, album.appleId))
            if (answer == null) appearsUnanswered += album else (answer.match as? AlbumItem)?.let { appears[album.appleId] = it }
        }
        onGuestBacklog(appearsUnanswered)
        for (album in apple.liveAlbums) {
            pickLiveMatch(album, ownAlbums + ownCatalog, artistName = null, studioKeys)?.let { live[album.appleId] = it }
        }
        apple.latestRelease?.let { album -> (onOwnPage(album) ?: releases[album.appleId])?.let { setLatest(album, it) } }
        publish()

        // Review fix: [onLatestReady] once Apple's latest release is final — found on the page, matched, or its fallback done — and
        // dated; at once when Apple pins none.
        val latestSettled = kotlinx.coroutines.CompletableDeferred<Unit>()
        val latestAppleId = apple.latestRelease?.appleId
        if (latestAppleId == null || releases.containsKey(latestAppleId) || apple.latestRelease?.let(::onOwnPage) != null) {
            latestSettled.complete(Unit)
        }
        val latestSignal = async {
            latestSettled.await()
            dating.toList().awaitAll()
            onLatestReady()
        }

        /**
         * Round 5 («la discografía complétala por medio de Apple Music… si en YouTube un usuario normal lo subió como álbum o como
         * playlist, agrégalo»): an Apple release YouTube Music answered it has no album for. (b) A playlist that IS that release — a user's,
         * or YouTube Music's own album playlist — found with one playlist search and checked song by song ([acceptPlaylist]), shown as a
         * tile with Apple's title that opens it; (c) else, as before, the list built from its songs ([buildRelease]). A single video of the
         * whole album is never taken; nor a user's playlist for a compilation ([playlists] false). Null when there is none; remembered in
         * [memo] once every request answered.
         */
        suspend fun fallback(album: AppleMusicArtistPage.Album, playlists: Boolean): PlaylistItem? {
            val memoKey = "${apple.store}|fallback|${album.appleId}"
            memo?.lookup(memoKey)?.let { hit ->
                // A remembered user's playlist takes its place by Apple's year, as when it was found.
                val tile = hit.match as? PlaylistItem
                if (tile != null && !ArtistLists.isListTile(tile)) album.year?.let { years[tile.id] = it }
                return tile
            }
            // Review fix: a request that went unanswered builds nothing — the next pass decides, so one release is never shown twice
            // (built now, its playlist accepted later).
            val trackSource = releaseTracks
            val tracks = if (trackSource == null) {
                null
            } else {
                runCatching { trackSource(album) }.getOrNull() ?: run {
                    complete.set(false)
                    return null
                }
            }
            // iTunes knows no songs of it: nothing to compare a playlist with nor to build from (asked once, rule 7).
            if (tracks != null && tracks.isEmpty()) {
                memo?.put(memoKey, null)
                return null
            }
            // Owner's order (round 7): the official album was searched before this; 2) the release built from OFFICIAL songs; 3) only
            // then a community / featured playlist that is the release by its track list; 4) last, the release built with users'
            // uploads for the songs still missing ([buildFromUploads]).
            val built = runCatching { buildRelease(album) }.getOrNull()
            if (built == null) {
                complete.set(false)
                return null
            }
            built.tile?.let { tile ->
                memo?.put(memoKey, tile)
                return tile
            }
            if (playlists && tracks != null && tracks.size >= PLAYLIST_MIN_TRACKS) {
                val title = displayTitle(album.title)
                val titles = tracks.map { it.title }
                val lengths = tracks.map { it.durationMs }
                val tried = HashSet<String>()
                // The album's title alone first (a user's list often lacks the artist's name), then with the artist, then featured lists —
                // review fix (rule 7): those only when the community searches brought no list worth reading.
                var communityWorth = false
                for ((query, featured) in listOf(title to false, "$title $artistName" to false, "$title $artistName" to true)) {
                    if (featured && communityWorth) break
                    val found = run.search { searchPlaylists(query, featured) } ?: return null
                    val worth = found.filter { tried.add(it.id) && playlistMayBe(album.title, it) }.take(PLAYLIST_CANDIDATES)
                    if (!featured && worth.isNotEmpty()) communityWorth = true
                    for (candidate in worth) {
                        // Null: the network failed (the next pass asks again); empty: a list that cannot be read (deleted, private).
                        val songs = run.search { playlistSongs(candidate.id) } ?: return null
                        if (acceptPlaylist(album.title, titles, artistName, candidate, songs, lengths, channelIds = artistChannelIds)) {
                            val tile = candidate.copy(
                                title = title,
                                author = com.music.innertube.models.Artist(artistName, null),
                                thumbnail = AppleMusicArtistPage.artworkUrl(album.artwork) ?: candidate.thumbnail,
                            )
                            album.year?.let { years[tile.id] = it }
                            memo?.put(memoKey, tile)
                            return tile
                        }
                    }
                }
            }
            val fromUploads = runCatching { buildFromUploads(album) }.getOrNull()
            if (fromUploads == null) {
                complete.set(false)
                return null
            }
            memo?.put(memoKey, fromUploads.tile)
            return fromUploads.tile
        }

        // Row 1039: Apple's «X, Vol. 1» that is the artist's YouTube Music album «X» of the same year ([sameFirstVolume]) — that album,
        // not a second tile of the same record. Only when such an album is there: one album read and the release's songs (asked anyway by
        // [fallback]); remembered in [memo].
        suspend fun firstVolume(album: AppleMusicArtistPage.Album): AlbumItem? {
            val bare = withoutFirstVolume(album.title) ?: return null
            val trackSource = releaseTracks ?: return null
            val candidate = (ownAlbums + ownCatalog).firstOrNull { it.year == album.year && albumKey(it.title) == albumKey(bare) } ?: return null
            val memoKey = "${apple.store}|volume|${album.appleId}"
            memo?.lookup(memoKey)?.let { return it.match as? AlbumItem }
            val tracks = runCatching { trackSource(album) }.getOrNull() ?: return null
            val songs = runCatching { albumSongs(candidate.browseId) }.getOrNull() ?: return null
            val same = candidate.takeIf { sameFirstVolume(album, it, tracks, songs) }
            memo?.put(memoKey, same)
            return same
        }

        // Review fix: a compilation is never a user's playlist — a «Greatest Hits» mix of the same hits is another list, under Apple's
        // title and artwork; it is built from Apple's exact songs. Only what Apple files as a compilation: a studio «Fórmula, Vol. 2» is
        // an album and may be a user's playlist.
        val compilationIds = compilations.mapTo(HashSet()) { it.appleId }
        fun playlistsFor(album: AppleMusicArtistPage.Album) = album.appleId !in compilationIds

        // Every search is queued on the shared limit in this order (each job starts at once and waits its turn there, first come first
        // served), so the shelves higher on the page are matched first; a release's fallback ([fallback]) queues after its album search.
        val releaseWanted = wanted.filterNot { releases.containsKey(it.appleId) }
        val liveWanted = apple.liveAlbums.filterNot { live.containsKey(it.appleId) }
        val appearsLeft = appearsWanted.take(appearsBudget.coerceAtLeast(0)).filterNot { appears.containsKey(it.appleId) }
        // Review fix: [onShelvesMatched] once every item's own search answered (or failed) — the slow part (each release's iTunes
        // lookup, playlists, built lists) goes on after it, so the page's next stages never wait for it. Row 1239 (review): nor for the
        // «Aparece en» searches, the last of the page's matching ([beforeGuests]).
        val mainLeft = AtomicInteger(releaseWanted.size + liveWanted.size + similarWanted.size)
        fun mainDone() {
            if (mainLeft.decrementAndGet() == 0) onShelvesMatched()
        }
        if (mainLeft.get() == 0) onShelvesMatched()
        val jobs = ArrayList<Deferred<Unit>>()
        jobs += releaseWanted.map { album ->
            async(start = CoroutineStart.UNDISPATCHED) {
                val (answered, match) = matchOnce("release|${album.appleId}", { searchAlbums("$artistName ${displayTitle(album.title)}") }) {
                    pickReleaseMatch(
                        album, it, artistName, uniqueTitle = album.appleId != latestAppleId && titleCount[titleOf(album)] == 1,
                        channelIds = artistChannelIds,
                    )
                }
                fun show(item: YTItem) {
                    releases[album.appleId] = item
                    if (album.appleId == apple.latestRelease?.appleId) setLatest(album, item)
                    publish()
                }
                try {
                    match?.let(::show)
                    mainDone()
                    if (match == null && answered) (firstVolume(album) ?: fallback(album, playlistsFor(album)))?.let(::show)
                } finally {
                    if (album.appleId == latestAppleId) latestSettled.complete(Unit)
                }
            }
        }
        jobs += liveWanted.map { album ->
            async(start = CoroutineStart.UNDISPATCHED) {
                val (answered, match) = matchOnce("live|${album.appleId}", { searchAlbums("$artistName ${album.title}") }) {
                    pickLiveMatch(album, it, artistName, studioKeys, channelIds = artistChannelIds)
                }
                if (match is AlbumItem) {
                    live[album.appleId] = match
                    publish()
                }
                mainDone()
                if (match !is AlbumItem && answered) {
                    fallback(album, playlistsFor(album))?.let { list ->
                        liveLists[album.appleId] = list
                        publish()
                    }
                }
            }
        }
        jobs += similarWanted.map { artist ->
            async(start = CoroutineStart.UNDISPATCHED) {
                val (_, match) = matchOnce("artist|${artist.appleId}", { searchArtists(artist.name) }) { pickArtistMatch(artist.name, it) }
                if (match is ArtistItem) {
                    similar[artist.appleId] = match
                    publish()
                }
                mainDone()
            }
        }
        // Row 1239 (review, rule 7): the «Aparece en» records within the budget are searched last — after the similar artists, and
        // after what [beforeGuests] waits for — so they never hold the page's other shelves back.
        // Started by the first of them only (none: never created — a lazy child never started would hold this scope open).
        val guestsTurn = if (appearsLeft.isEmpty()) null else async(start = CoroutineStart.LAZY) { runCatching { beforeGuests() } }
        jobs += appearsLeft.map { album ->
            async(start = CoroutineStart.UNDISPATCHED) {
                guestsTurn?.await()
                val (_, match) = matchOnce("appears|${album.appleId}", { searchAlbums(appearsQuery(album, artistName)) }) {
                    pickAppearsOnMatch(album, it, artistName)
                }
                if (match is AlbumItem) {
                    appears[album.appleId] = match
                    publish()
                }
            }
        }

        jobs.awaitAll()
        latestSettled.complete(Unit)
        latestSignal.await()
        dating.toList().awaitAll()

        Resolved(snapshot(), complete.get())
    }

    /** [artists] matched so far, in the source's order, and whether every search answered. */
    data class SimilarResolved(val artists: List<ArtistItem>, val complete: Boolean)

    /**
     * Owner 2026-12-03, round 4: «"A los fans también les podría interesar": que esos artistas se complementen con los de Apple Music más
     * los de YouTube Music más los de Spotify, sin repetir a ninguno». Another store's similar artists ([candidates]: its id and the
     * name, in its order — Spotify's related artists) matched on YouTube Music as Apple's are ([pickArtistMatch]: exactly that name, a
     * real channel). A name already [known] (the page's own artists, Apple's matched ones) or the artist's own is never searched, and a
     * match that is one of them — by channel id or by name — is left out, as is an artist with no YouTube Music channel. Under
     * [searchLimit] (the page's shared limit), [memo] first, [onProgress] at every match, the same stop after failed searches in a row.
     */
    suspend fun resolveSimilar(
        candidates: List<Pair<String, String>>,
        memoPrefix: String,
        artistName: String,
        artistChannelId: String,
        known: List<ArtistItem>,
        searchArtists: suspend (String) -> List<ArtistItem>?,
        searchLimit: Semaphore = Semaphore(PARALLEL_SEARCHES),
        memo: MatchMemo? = null,
        onProgress: (List<ArtistItem>) -> Unit = {},
    ): SimilarResolved = coroutineScope {
        val knownNames = known.mapTo(HashSet()) { ArtistDiscography.fold(it.title) }.apply { add(ArtistDiscography.fold(artistName)) }
        val knownIds = known.mapTo(HashSet()) { it.id }.apply { add(artistChannelId) }
        val wanted = candidates
            .filter { (_, name) -> ArtistDiscography.fold(name).let { it.isNotEmpty() && it !in knownNames } }
            .distinctBy { (_, name) -> ArtistDiscography.fold(name) }
        val run = SearchRun(searchLimit, memo, memoPrefix)
        val found = ConcurrentHashMap<String, ArtistItem>()
        fun snapshot() = wanted.mapNotNull { (id, _) -> found[id] }.distinctBy { it.id }.distinctBy { ArtistDiscography.fold(it.title) }
        val publishLock = Any()
        wanted.map { (id, name) ->
            async(start = CoroutineStart.UNDISPATCHED) {
                val (_, match) = run.matchOnce("artist|$id", { searchArtists(name) }) { pickArtistMatch(name, it) }
                if (match is ArtistItem && match.id !in knownIds && ArtistDiscography.fold(match.title) !in knownNames) {
                    found[id] = match
                    synchronized(publishLock) { onProgress(snapshot()) }
                }
            }
        }.awaitAll()
        SimilarResolved(snapshot(), run.complete.get())
    }

    /**
     * A later run's similar artists ([now]) with those an earlier one already showed ([earlier]) kept, in the source's order ([names],
     * as [resolveSimilar]'s candidates): a resumed run never makes a shown artist vanish and come back.
     */
    internal fun keepingEarlier(names: List<String>, earlier: List<ArtistItem>, now: List<ArtistItem>): List<ArtistItem> {
        val rank = HashMap<String, Int>()
        names.forEachIndexed { index, name -> rank.putIfAbsent(ArtistDiscography.fold(name), index) }
        return (now + earlier).distinctBy { it.id }.distinctBy { ArtistDiscography.fold(it.title) }
            .sortedBy { rank[ArtistDiscography.fold(it.title)] ?: Int.MAX_VALUE }
    }

    /**
     * The similar artists to add to the page's artists shelf: Apple's ([apple]) and then another store's ([others]), each in its order,
     * without one the shelf ([shown]) or an earlier one of them already has — by channel id or by name (accents and case aside).
     */
    internal fun similarToAdd(shown: List<YTItem>, apple: List<ArtistItem>, others: List<ArtistItem>): List<ArtistItem> {
        val ids = shown.mapTo(HashSet()) { it.id }
        val names = shown.filterIsInstance<ArtistItem>().mapTo(HashSet()) { ArtistDiscography.fold(it.title) }
        return (apple + others).filter { ids.add(it.id) && names.add(ArtistDiscography.fold(it.title)) }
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
        /** Row 1221 (fifth review): this artist's channel ids ([pickReleaseMatch]). */
        channelIds: Set<String> = emptySet(),
    ): LatestResolved {
        val release = AppleMusicArtistPage.Album(appleId = "", title = title, subtitle = year?.toString())
        val ownAlbums = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
        ownAlbums.firstOrNull { sameRelease(release, it) }?.let { return LatestResolved(Latest(it, releaseDate), complete = true) }
        val found = searchLimit.withPermit { runCatching { searchAlbums("$artistName ${displayTitle(title)}") }.getOrNull() }
            ?: return LatestResolved(null, complete = false)
        pickReleaseMatch(release, found, artistName, channelIds = channelIds)?.let { return LatestResolved(Latest(it, releaseDate), complete = true) }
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
        if (!sameTitle(apple.title, yt.title) || isLive(apple.title) != isLive(yt.title)) return false
        val appleYear = apple.year
        val ytYear = yt.year
        if (appleYear != null && ytYear != null && abs(appleYear - ytYear) > 1) return false
        val appleMarkers = versionMarkers(apple.title)
        val ytMarkers = versionMarkers(yt.title)
        return if (appleYear != null && ytYear != null) appleMarkers - "feat" == ytMarkers - "feat" else appleMarkers == ytMarkers
    }

    /** Row 1069 (fourth review): the words that only name an edition of an album (folded), never another record of it. */
    private val EDITION_ONLY_WORDS = setOf(
        "deluxe", "expanded", "edition", "edicion", "remaster", "remastered", "remasterizado", "remasterizada", "remasterised",
        "anniversary", "aniversario", "legacy", "collector", "collectors", "special", "especial", "bonus", "track", "tracks", "reissue",
        "reedicion",
    )

    /** Words that name an edition only beside one of these: «Deluxe Version», «Super Deluxe», «Collector's Edition». */
    private val EDITION_ANCHOR_WORDS = setOf(
        "deluxe", "expanded", "anniversary", "aniversario", "legacy", "collector", "collectors", "special", "especial",
    )
    private val ANCHORED_EDITION_WORDS = setOf("version", "super", "s")

    /** A number, an ordinal or a year: «2009», «50th», «25º». */
    private val EDITION_NUMBER = Regex("""^\d+(?:st|nd|rd|th|º|ª)?$""")

    /** «A dash and what follows», the last one of a title: «Abbey Road - Remastered 2009». */
    private val DASH_SUFFIX = Regex("""\s+[-–—]\s+([^-–—]*)$""")

    /**
     * Whether [part] (a bracket's or a dash suffix's text) names only an edition: edition words and numbers, at least one word —
     * «Deluxe Edition», «Remastered 2009», «50th Anniversary», «Super Deluxe», «Legacy Edition». Anything else («Taylor's Version»,
     * «Live», «Remixed», «Red Album», «Sessions», «2019 Mix», «feat. X») is another record.
     */
    private fun isEditionOnly(part: String): Boolean {
        val words = ArtistDiscography.fold(part).split(' ').filter { it.isNotEmpty() }
        if (words.none { it in EDITION_ONLY_WORDS }) return false
        val anchored = words.any { it in EDITION_ANCHOR_WORDS }
        return words.all { it in EDITION_ONLY_WORDS || EDITION_NUMBER.matches(it) || (anchored && it in ANCHORED_EDITION_WORDS) }
    }

    /**
     * Row 1069 (fourth review): the WHOLE title of a release, folded, without only its edition parts ([isEditionOnly]: brackets, and
     * dash suffixes from the end). The same on both sides: «Red (Taylor's Version)», «Nevermind (Live)», «Weezer (Blue Album)»,
     * «Hybrid Theory (Remixed)», «Abbey Road (2019 Mix)» keep what makes them another record.
     */
    internal fun editionKey(title: String): String {
        var rest = BRACKETED_PART.replace(title) { if (isEditionOnly(it.groupValues[1])) " " else it.value }
        while (true) {
            val dash = DASH_SUFFIX.find(rest) ?: break
            if (!isEditionOnly(dash.groupValues[1])) break
            rest = rest.substring(0, dash.range.first)
        }
        return ArtistDiscography.fold(rest)
    }

    /**
     * Row 1069 (fourth review), the one title rule of the essentials, an allow list on both sides: the album of [albums] whose
     * [editionKey] is the essential's — only if exactly one has it (none or several: no row) and, when both years are known, they are
     * at most one apart («Seal (Deluxe Edition)» 1991 is not «Seal» 1994). Never a different record opened. Pure.
     */
    private fun essentialByTitle(essential: AppleMusicArtistPage.Essential, albums: List<AlbumItem>): AlbumItem? {
        val key = editionKey(essential.title)
        if (key.isEmpty()) return null
        val album = albums.filter { editionKey(it.title) == key }.singleOrNull() ?: return null
        val appleYear = essential.year
        val ytYear = album.year
        return if (appleYear != null && ytYear != null && abs(appleYear - ytYear) > 1) null else album
    }

    /**
     * Row 1069 (owner, beta9): Apple's «Álbumes imprescindibles» as items the page already shows on its own shelves, in Apple's order —
     * the one that stands for the same Apple release ([Extras.appleIds]: Apple's own id, on any of the page's own shelves), else, by
     * title, the album of the page's Albums shelves ([isAlbumsShelf]; none recognised, no title match) that is it ([essentialByTitle]):
     * never a single or an EP, one record listed twice (two browse ids, [ArtistDiscography.keyOf]) counted once. An essential with
     * neither is left out (never a row that opens nothing): nothing is searched for them. Pure.
     */
    internal fun essentialItems(
        essentials: List<AppleMusicArtistPage.Essential>,
        sections: List<ArtistSection>,
        appleIds: Map<String, String>,
    ): List<Pair<YTItem, AppleMusicArtistPage.Essential>> {
        if (essentials.isEmpty()) return emptyList()
        val own = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }
        val ownAlbums = sections.filter { isAlbumsShelf(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
            .filterNot { isEpOrSingle(it.title) }.distinctBy(ArtistDiscography::keyOf)
        return essentials.mapNotNull { essential ->
            val item = own.firstOrNull { appleIds[it.id] == essential.appleId } ?: essentialByTitle(essential, ownAlbums)
            item?.let { it to essential }
        }.distinctBy { it.first.id }
    }

    /**
     * Row 1786 (owner 2026-12-24, «no debe haber nada repetido», his choice «Solo el álbum, una vez»): the name a release is told by —
     * its title without the store's « - Single» / « - EP» tail, accents, case and punctuation aside. «How Can It Be» the EP and the
     * single are the album «How Can It Be»; «Púrpura (con Manuel Voz)» or «X (Acoustic)» is another name, another version: it stays.
     */
    internal fun releaseName(title: String): String = ArtistDiscography.fold(title.replace(RELEASE_TYPE_TAIL, ""))

    // Review: every way a store writes the release type at the end («X - EP», «X – Single», «X (EP)»), as [isEpOrSingle] reads it.
    private val RELEASE_TYPE_TAIL = Regex("""(?i)\s*(?:[-–—]\s*(?:ep|single)|\((?:ep|single)\))\s*$""")

    /**
     * Row 1786: the albums the page's own Albums shelves show (an EP or single filed there is no album), by [releaseName]: each with its
     * years (null: one without a year).
     */
    internal fun albumNames(sections: List<ArtistSection>): Map<String, Set<Int?>> =
        sections.filter { isAlbumsShelf(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
            .filterNot { iad1tya.echo.music.viewmodels.isEpOrSingle(it.title) }
            .groupBy { releaseName(it.title) }.filterKeys { it.isNotEmpty() }
            .mapValues { (_, albums) -> albums.mapTo(HashSet()) { it.year } }

    /**
     * Row 1786: [items] without the releases (EPs, singles) named exactly as one of [albumNames] and of its time — a year apart at most,
     * or a year unknown (review: a new single «X» years after the album «X» is another song, and it stays): the album shows them once.
     */
    internal fun withoutAlbumNamesakes(items: List<YTItem>, albumNames: Map<String, Set<Int?>>): List<YTItem> {
        if (albumNames.isEmpty()) return items
        return items.filterNot { item ->
            item is AlbumItem && albumNames[releaseName(item.title)].orEmpty().any { year ->
                year == null || item.year?.let { abs(it - year) <= 1 } ?: true
            }
        }
    }

    /**
     * Row 1786: the page's Singles & EP shelves without the EPs and singles named as one of its albums ([withoutAlbumNamesakes]); a shelf
     * left with nothing goes, unless its «Ver todos» lists more (then it is left as it was).
     */
    fun withoutSinglesNamedAsAlbums(sections: List<ArtistSection>): List<ArtistSection> {
        val names = albumNames(sections)
        if (names.isEmpty()) return sections
        return sections.mapNotNull { section ->
            if (!isSinglesShelf(section.title)) return@mapNotNull section
            val kept = withoutAlbumNamesakes(section.items, names)
            when {
                kept.size == section.items.size -> section
                // Review: a shelf whose «Ver todos» lists more stays reachable (as [ArtistDiscography.shelves] keeps a shelf left empty).
                kept.isEmpty() -> section.takeIf { it.moreEndpoint != null }
                else -> section.copy(items = kept)
            }
        }
    }

    /**
     * Row 1786 (owner 2026-12-24, second message: «si un álbum está en imprescindibles no tiene que estar en el apartado de álbumes»):
     * Apple Music's order puts «Álbumes imprescindibles» before «Álbumes», so an album shown there leaves the Albums shelf — the same id
     * or the same release ([ArtistDiscography.keyOf]). A shelf left with nothing is not drawn ([shelfReachable] false), unless its «Ver
     * todos» lists more: then it keeps its items, so the rest of the discography stays reachable. Pure.
     */
    internal fun withoutEssentials(
        items: List<YTItem>,
        essentials: List<Pair<YTItem, AppleMusicArtistPage.Essential>>,
        shelfReachable: Boolean,
    ): List<YTItem> {
        if (essentials.isEmpty()) return items
        val ids = essentials.mapTo(HashSet()) { it.first.id }
        val keys = essentials.mapNotNullTo(HashSet()) { (it.first as? AlbumItem)?.let(ArtistDiscography::keyOf) }
        val kept = items.filterNot { it.id in ids || (it is AlbumItem && ArtistDiscography.keyOf(it) in keys) }
        return if (kept.isEmpty() && shelfReachable) items else kept
    }

    private fun hasWords(text: String, words: String): Boolean = words.isNotEmpty() && " $text ".contains(" $words ")

    /** Another version of the songs, not the record (es / en / pt): karaoke, backing tracks, instrumental, cover, tribute, 8D, slowed… */
    private val ALT_VERSION = Regex(
        """\b(?:karaoke|pistas?|playback|instrumental(?:es)?|covers?|tributo|tribute|homenaje|homenagem|8d|slowed|sped up|speed up|""" +
            """reverb|nightcore|acapella|a cappella|minus one|sin voz|sem voz)\b""",
    )

    internal fun isAltVersion(title: String): Boolean = ALT_VERSION.containsMatchIn(ArtistDiscography.fold(title))

    /**
     * Round 7 (owner: «búscalo como yo, por el título del álbum, en las listas de la comunidad»): a playlist worth opening for the
     * release [appleTitle] — its title holds the release's title (the artist need not be in it: «lenguaje de amor» by a user), never
     * another version ([isAltVersion]), live only for a live release. Whether it IS the release is [acceptPlaylist]'s call.
     */
    internal fun playlistMayBe(appleTitle: String, candidate: PlaylistItem): Boolean =
        hasWords(ArtistDiscography.fold(candidate.title), albumKey(displayTitle(appleTitle))) &&
            isLive(candidate.title) == isLive(appleTitle) &&
            (isAltVersion(appleTitle) || !isAltVersion(candidate.title))

    /**
     * Round 7: how many of the release's songs ([appleTracks], their lengths [appleDurationsMs] by index when known) the playlist's
     * [songs] hold, one song for one track at most, the closest length first: a song whose title names the track (within
     * [UploadLengths.NAMED_MS] when both lengths are known), or one titled as the release itself whose length is within
     * [UploadLengths.RELEASE_MS] of the track's (an artist who uploads each track under the album's name: Alex Campos' «Lenguaje de
     * Amor»). Returns (matched, matched with both lengths known).
     */
    internal fun matchedTracks(
        appleTitle: String,
        appleTracks: List<String>,
        appleDurationsMs: List<Long?>,
        songs: List<SongItem>,
    ): Pair<Int, Int> {
        val release = ArtistDiscography.fold(displayTitle(appleTitle))
        data class Pair3(val track: Int, val song: Int, val diff: Long, val timed: Boolean)
        val pairs = ArrayList<Pair3>()
        appleTracks.forEachIndexed { t, track ->
            val key = albumKey(track)
            val length = appleDurationsMs.getOrNull(t)?.takeIf { it > 0 }
            songs.forEachIndexed { s, song ->
                val songTitle = ArtistDiscography.fold(song.title)
                val seconds = song.duration?.toLong()
                val diff = if (length != null && seconds != null) kotlin.math.abs(seconds * 1_000 - length) else null
                when {
                    key.isNotEmpty() && hasWords(songTitle, key) && (diff == null || diff <= maxOf(UploadLengths.NAMED_MS, length!! / 25)) ->
                        pairs += Pair3(t, s, diff ?: Long.MAX_VALUE / 2, diff != null)
                    release.isNotEmpty() && songTitle == release && diff != null && diff <= UploadLengths.RELEASE_MS ->
                        pairs += Pair3(t, s, diff, true)
                }
            }
        }
        val usedTracks = HashSet<Int>()
        val usedSongs = HashSet<Int>()
        var timed = 0
        for (pair in pairs.sortedBy { it.diff }) {
            if (pair.track in usedTracks || pair.song in usedSongs) continue
            usedTracks += pair.track
            usedSongs += pair.song
            if (pair.timed) timed++
        }
        return usedTracks.size to timed
    }

    /** How close an upload's length must be to the track's: [NAMED_MS] (or 4 %) when its title names it, [RELEASE_MS] when titled as the release. */
    internal object UploadLengths {
        const val NAMED_MS = 8_000L
        const val RELEASE_MS = 3_000L
    }

    /**
     * Round 5 («si en YouTube un usuario normal lo subió como álbum o como playlist, agrégalo»): the playlist [candidate] with its
     * [songs] IS the Apple release [appleTitle] whose songs are [appleTracks] — strict, so a mix or another record never passes: its
     * title holds the release's title; it is neither another version of them ([isAltVersion]) nor live when the release is not (or the
     * reverse); it holds between 70 % and 150 % as many songs as the release has (at least [PLAYLIST_MIN_TRACKS]); at least 70 % of the
     * release's songs are in it ([matchedTracks]); and — round 7, a user's list of uploads is credited to the uploaders, not the
     * artist — either most of its songs are credited to the artist, or 70 % of the release's songs are in it with their lengths
     * ([appleDurationsMs]) confirmed (a cover album has other lengths).
     */
    internal fun acceptPlaylist(
        appleTitle: String,
        appleTracks: List<String>,
        artistName: String,
        candidate: PlaylistItem,
        songs: List<SongItem>,
        appleDurationsMs: List<Long?> = emptyList(),
        channelIds: Set<String> = emptySet(),
    ): Boolean {
        val n = appleTracks.size
        if (n < PLAYLIST_MIN_TRACKS) return false
        // Review fixes: the live record is never the studio one, nor the other way round (titles and tracks alike lose «(En Vivo)» in
        // the comparison below) — rejected only when the playlist contradicts Apple: a studio release against a playlist whose title
        // or most of whose songs say live; a live one against a playlist that says live neither in its title nor in its songs. A playlist
        // titled live like Apple whose songs just omit «(En Vivo)» is taken (Alex Campos' «Tiempo De La Cruz(En Vivo)»).
        fun mostlyLive(titles: List<String>) = titles.count { isLive(it) } * 2 > titles.size
        val appleLive = isLive(appleTitle) || mostlyLive(appleTracks)
        val titleLive = isLive(candidate.title)
        val songsLive = mostlyLive(songs.map { it.title })
        if (!appleLive && (titleLive || songsLive)) return false
        if (appleLive && !titleLive && !songsLive) return false
        // Review fix: never a karaoke, backing-track («pistas»), instrumental, cover, tribute or 8D / slowed / nightcore list — by its
        // title or most of its songs (unless Apple's own release says so) — and always mostly the artist's own songs.
        if (!isAltVersion(appleTitle) && (isAltVersion(candidate.title) || songs.count { isAltVersion(it.title) } * 2 > songs.size)) return false
        if (!hasWords(ArtistDiscography.fold(candidate.title), albumKey(displayTitle(appleTitle)))) return false
        if (songs.size * 10 < n * 7 || songs.size * 10 > n * 15) return false
        val (found, timed) = matchedTracks(appleTitle, appleTracks, appleDurationsMs, songs)
        if (found * 10 < n * 7) return false
        val byArtist = songs.count { song -> creditsOwn(song.artists, ownName(artistName), channelIds) }
        return byArtist * 2 > songs.size || timed * 10 >= n * 7
    }

    /**
     * Owner 2026-12-08 («me aparece una playlist que nada que ver»): a list standing in for one of [artistName]'s releases holds mostly
     * the artist's own songs — at least 70 % credited to the artist or, a user's uploads being credited to the uploader, naming the
     * artist in their title — and is not mostly karaoke, covers or other alternative versions ([isAltVersion]) unless
     * [allowAltVersions]: the release itself is an instrumental or backing-track one.
     */
    internal fun mostlyArtistSongs(
        artistName: String,
        songs: List<SongItem>,
        allowAltVersions: Boolean = false,
        channelIds: Set<String> = emptySet(),
    ): Boolean {
        if (songs.isEmpty()) return false
        val names = ownName(artistName)
        val wanted = ArtistDiscography.fold(artistName)
        // Row 1221 (fifth review): credited to him by his channel, or by his whole name ([creditsOwn]) — the electronic Mora's songs
        // («Mora», another channel) do not make a list the urban Mora's.
        val own = songs.count { song ->
            creditsOwn(song.artists, names, channelIds) ||
                hasWords(ArtistDiscography.fold(song.title), wanted)
        }
        val alternative = songs.count { isAltVersion(it.title) }
        return own * 10 >= songs.size * 7 && (allowAltVersions || alternative * 2 <= songs.size)
    }

    /** The id prefix of a Spotify release among the Apple ones ([withSpotifyReleases]): `sp:<Spotify album id>`. */
    const val SPOTIFY_ID_PREFIX = "sp:"

    /**
     * At most this many Spotify «Aparece en» records join Apple's, in Spotify's order. Row 1239 (owner, beta 19: «autocompleta de
     * verdad»): the 200 that bound Apple's own lookup of them ([AppleMusicArtistPage.LOOKUP_CAP]), no longer 15. Review (rule 7): what
     * bounds the searches is [APPEARS_PAGE_BUDGET] on the artist page, the rest only in its «Ver todo» ([ArtistGuestBacklog]).
     */
    const val MAX_SPOTIFY_APPEARS_ON = AppleMusicArtistPage.LOOKUP_CAP

    /**
     * Row 1239 (review, rule 7): the stores' «Aparece en» records the artist page itself searches on YouTube Music — the first ones, in
     * the stores' order (Apple's shelf, its lookup newest first, then Spotify's), what the shelf's preview needs; the others are matched
     * only when its «Ver todo» is scrolled ([ArtistGuestBacklog]) or from answers already kept. Reviewer's value, not measured.
     */
    const val APPEARS_PAGE_BUDGET = 12

    /** Row 1239: a compilation's credit in place of its artists («Various Artists», Apple's «Varios artistas»). */
    private val VARIOUS_ARTISTS = setOf("various artists", "varios artistas", "varios interpretes")
    private const val VARIOUS = "various artists"

    /**
     * Row 319: whether [title]'s «(feat. …)» part names [artistName] — a guest spot of his. Row 1239 (twelfth review): his name
     * [ArtistDiscography.fold]ed as the part is, so a Devanagari, Bengali or Thai name («शंकर महादेवन») is found as a Latin one is;
     * thirteenth review: or as [albumKey] has it, without its brackets («Lisa (BLACKPINK)» is the «LISA» of «(feat. LISA)», as before).
     */
    private fun namesGuest(title: String, artistName: String): Boolean {
        val names = listOf(ArtistDiscography.fold(artistName), albumKey(artistName)).filter { it.isNotEmpty() }.distinct()
        if (names.isEmpty()) return false
        return GUEST_PART.findAll(title).any { part ->
            val guests = " ${ArtistDiscography.fold(part.groupValues[1])} "
            names.any { guests.contains(" $it ") }
        }
    }

    /** The guests a title credits in brackets: «(feat. A & B)», «[ft. A]» — never a «with» / «con» of the title itself. */
    private val GUEST_PART = Regex("""[(\[]\s*(?:feat\.?|ft\.?|featuring)\s+([^)\]]+)[)\]]""", RegexOption.IGNORE_CASE)

    /** Where an edition's own words start after the shared title: «X: The Anthology», «X + Acoustic Collection», «X - Evolution». */
    private val EDITION_SEPARATOR = Regex("""\s*(?::|\+|\s[-–—]\s)\s*""")

    /** A plural of a version word written as its singular («Def Mixes» and «Def Mix» are one mix). */
    private val VERSION_PLURAL = Regex("""\b(re)?(mix|edit|version)(?:e?s)\b""", RegexOption.IGNORE_CASE)

    /**
     * Owner 2026-12-03, round 7 («la combinación de los resultados de Spotify, Apple Music y YouTube Music… su discografía completa»):
     * [apple] with the artist's Spotify releases ([spotify]) that none of its shelves has — not the same title (edition words and the
     * artist's own name as a prefix or suffix aside: «Michael Jackson: The Complete Remix Suite» is Apple's «The Complete Remix Suite»)
     * liveness and named version, within a year — or, for an edition, reissue or compilation, the only one Apple has by that title
     * (Apple dates a reissue by the original: «Bad 25th Anniversary» 1987 there, 2012 on Spotify) — added as Apple-like entries (id [SPOTIFY_ID_PREFIX] + Spotify's), after Apple's in
     * Spotify's order, on the shelf their type says: a single or an EP to the singles, a compilation to the compilations, a live album
     * to the live albums, any other to the albums. [resolve] then gives them the same chain (YouTube Music album, built from songs, a
     * playlist, uploads); one release in two or three stores shows once (YouTube Music's album, else Apple's, else Spotify's).
     */
    fun withSpotifyReleases(
        apple: AppleMusicArtistPage.Sections,
        spotify: List<iad1tya.echo.music.spotify.SpotifyArtistInfo.Release>,
        artistName: String,
    ): AppleMusicArtistPage.Sections = withStoreReleases(apple, spotify, artistName, SPOTIFY_ID_PREFIX)

    /**
     * The id prefix of a Deezer release among the Apple ones ([withDeezerReleases]): `dz:<Deezer album id>`. A Deezer-only release YouTube
     * Music has no album for is built from Deezer's songs of it, as a Spotify-only one ([ArtistLists.deezerReleaseKey]).
     */
    const val DEEZER_ID_PREFIX = "dz:"

    /**
     * Owner 2026-12-08 («completa las discografías comparando todas las fuentes… y ahora Deezer, sin repetir ningún lanzamiento»): [apple]
     * (Spotify's releases already in it) with the Deezer releases ([deezer], [iad1tya.echo.music.utils.DeezerDiscography]) none of its
     * shelves has — the same comparison, shelves and order as [withSpotifyReleases] — as Apple-like entries (id [DEEZER_ID_PREFIX] +
     * Deezer's), so [resolve] looks each one up on YouTube Music the same way.
     */
    fun withDeezerReleases(
        apple: AppleMusicArtistPage.Sections,
        deezer: List<iad1tya.echo.music.spotify.SpotifyArtistInfo.Release>,
        artistName: String,
    ): AppleMusicArtistPage.Sections = withStoreReleases(apple, deezer, artistName, DEEZER_ID_PREFIX, anyYear = true)

    private fun withStoreReleases(
        apple: AppleMusicArtistPage.Sections,
        spotify: List<iad1tya.echo.music.spotify.SpotifyArtistInfo.Release>,
        artistName: String,
        idPrefix: String,
        // Review fix (Deezer only): a title already listed is that release whatever the year — Deezer may date the digital reissue,
        // and a second entry of the same title costs Apple's own release its one-title match (a disc twice in Álbumes).
        anyYear: Boolean = false,
    ): AppleMusicArtistPage.Sections {
        if (spotify.isEmpty()) return apple
        val known = apple.studioAlbums + apple.singles + apple.liveAlbums + apple.compilations
        val artist = albumKey(artistName)
        fun key(title: String): String {
            val full = albumKey(displayTitle(title))
            if (artist.isEmpty()) return full
            val bare = full.removePrefix("$artist s ").removePrefix("$artist ").removeSuffix(" $artist").trim()
            return bare.ifEmpty { full } + if (isLive(title)) "|live" else ""
        }
        // Review fix: the version a title names counts, as in [sameRelease] — «X (Versión Cumbia)» or «X (Remix)» is not «X».
        fun markers(title: String) = storeVersion(title)
        val byKey = known.groupBy { key(it.title) }
        fun near(album: AppleMusicArtistPage.Album, year: Int?) = year == null || album.year.let { it == null || abs(it - year) <= 1 }
        fun edition(title: String) = ArtistDiscography.fold(title).split(' ').any { it in EDITION_WORDS }
        // The whole title, brackets and all: «Acústico - El Sonido del Silencio» is Apple's «Acústico (El Sonido del Silencio)», «L.A. Is
        // My Lady (Deluxe Edition / 2024 Mix)» (2024) Apple's «… (Deluxe Edition) [2024 Mix]» (dated 1984).
        // A plain title («Vida») is left to the year below: the artist may have several releases of that name.
        fun plain(title: String) = ArtistDiscography.fold(displayTitle(title)) == albumKey(displayTitle(title))
        val fullTitles = known.groupBy { ArtistDiscography.fold(displayTitle(it.title)) }
        fun known(release: iad1tya.echo.music.spotify.SpotifyArtistInfo.Release): Boolean {
            val full = fullTitles[ArtistDiscography.fold(displayTitle(release.name))]
            if (full != null && (!plain(release.name) || full.any { !plain(it.title) })) return true
            val wanted = key(release.name)
            val same = byKey[wanted].orEmpty().filter { markers(it.title) == markers(release.name) }
            if (same.any { near(it, release.year) }) return true
            if (anyYear && same.isNotEmpty()) return true
            // Apple dates a reissue or a re-delivered compilation by the original («Bad 25th Anniversary» 1987 there, 2012 on Spotify;
            // «The Complete Remix Suite» 2013 there, 2009 on Spotify): the only one of that title is it then — never a plain release of
            // another year («Vida», a 2024 single, is not the 1995 album «Vida»).
            val reissue = edition(release.name) || release.kind == "COMPILATION" || AppleMusicArtistPage.looksLikeCompilation(release.name)
            if (same.size == 1 && (reissue || edition(same.single().title)) && same.single() !in apple.singles) return true
            // An edition Apple's shelf shows in its place, the same year: «THE TORTURED POETS DEPARTMENT» is in «…: THE ANTHOLOGY», «For
            // All The Dogs» in «For All The Dogs Scary Hours Edition» (Apple's own lookup files the same way: another edition) — its
            // own words after a separator or edition words, never a longer title («Amor» is not «Amor Eterno»).
            val (bare, live) = wanted.substringBefore('|') to wanted.endsWith("|live")
            return bare.isNotEmpty() && known.any { album ->
                val other = key(album.title)
                if (other.endsWith("|live") != live || !near(album, release.year)) return@any false
                val otherBare = other.substringBefore('|')
                if (!otherBare.startsWith("$bare ")) return@any false
                val head = displayTitle(album.title).split(EDITION_SEPARATOR, limit = 2).first()
                key(head).substringBefore('|') == bare || otherBare.removePrefix("$bare ").split(' ').any { it in EDITION_WORDS }
            }
        }
        // Row 319: a record of another artist the artist is a guest on («Ya Hit (feat. Drake, Travis Scott…)» in Drake's singles).
        fun guestOn(release: iad1tya.echo.music.spotify.SpotifyArtistInfo.Release): Boolean = namesGuest(release.name, artistName)
        // Row 1039: nor its instrumental / backing-track editions («UNO (Pistas Originales)»), as the «Ver todos» completion leaves out;
        // a release instrumental by itself («Instrumental Worship, Vol. 3») is added, as there.
        val added = spotify.filter { release ->
            albumKey(release.name).isNotEmpty() && !guestOn(release) && !known(release) &&
                !iad1tya.echo.music.viewmodels.isInstrumentalEdition(release.name)
        }
            .distinctBy { key(it.name) + "|" + markers(it.name) + "|" + it.year }
            .map { release ->
                release to AppleMusicArtistPage.Album(idPrefix + release.id, release.name, release.year?.toString(), release.artwork)
            }
        if (added.isEmpty()) return apple
        fun of(predicate: (iad1tya.echo.music.spotify.SpotifyArtistInfo.Release) -> Boolean) = added.filter { predicate(it.first) }.map { it.second }
        val singles = of { it.kind == "SINGLE" || it.kind == "EP" }
        val compilations = of { it.kind == "COMPILATION" }
        val live = of { it.kind != "SINGLE" && it.kind != "EP" && it.kind != "COMPILATION" && isLive(it.name) }
        val albums = of { it.kind != "SINGLE" && it.kind != "EP" && it.kind != "COMPILATION" && !isLive(it.name) }
        return apple.copy(
            studioAlbums = apple.studioAlbums + albums,
            singles = apple.singles + singles,
            liveAlbums = apple.liveAlbums + live,
            compilations = apple.compilations + compilations,
        )
    }

    /**
     * Owner 2026-12-08 («que se combine el "Se incluye en" de Spotify con el "Aparece en" de Apple, sin repetir»): [apple] with Spotify's
     * «Aparece en» records ([spotify]) its own «Aparece en» lacks, after Apple's, as Apple-like entries (id [SPOTIFY_ID_PREFIX] + Spotify's,
     * the primary artists as the subtitle, Spotify's year as [AppleMusicArtistPage.Album.guestYear]) — so [resolve] matches them on
     * YouTube Music the same way and the page's own guest shelf, its own releases and Apple's copy of a record each keep it from showing
     * twice. Never one of the artist's own records (he is its first artist), nor one without a title.
     * Row 1239 (review): one record is the same title ([albumKey]) credited to at least one same artist, in any order and the artist
     * himself aside (Apple's «A & B» is Spotify's ["B", "A"]); with no one else credited on either side, the title alone. A «Various
     * Artists» compilation of Spotify's is Apple's of the same title (Apple's lacking a year takes Spotify's); a concrete artist's record
     * is never dropped for sharing a generic title with Apple's compilation.
     */
    fun withSpotifyAppearsOn(
        apple: AppleMusicArtistPage.Sections,
        spotify: List<iad1tya.echo.music.spotify.SpotifyArtistInfo.AppearsOn>,
        artistName: String,
    ): AppleMusicArtistPage.Sections {
        if (spotify.isEmpty()) return apple
        val artist = ArtistDiscography.fold(artistName)
        val appleRecords = apple.appearsOn.mapTo(ArrayList()) {
            GuestRecord(albumKey(it.title), guestCredits(listOfNotNull(it.subtitle), artist), it.guestYear)
        }
        val lentYears = HashMap<Int, Int>()
        val accepted = ArrayList<GuestRecord>()
        val added = ArrayList<AppleMusicArtistPage.Album>()
        for (entry in spotify) {
            val record = GuestRecord(albumKey(entry.release.name), guestCredits(entry.artists, artist), entry.release.year)
            if (record.key.isEmpty()) continue
            if (artist.isNotEmpty() && ArtistDiscography.fold(entry.artists.firstOrNull().orEmpty()) == artist) continue
            val sameTitle = appleRecords.indices.filter { appleRecords[it].key == record.key }
            // Second review (M-b): Apple's undated «Various Artists» compilation of that title is this one (and takes its year, once);
            // a dated one is only of the same year (±1, [GuestRecord.sameAs]); a record of a concrete artist is never it.
            if (VARIOUS in record.names) {
                val undated = sameTitle.firstOrNull { VARIOUS in appleRecords[it].names && appleRecords[it].year == null }
                if (undated != null) {
                    record.year?.let { year ->
                        lentYears[undated] = year
                        appleRecords[undated] = appleRecords[undated].copy(year = year)
                    }
                    continue
                }
            }
            if (sameTitle.any { appleRecords[it].sameAs(record) } || accepted.any { it.sameAs(record) }) continue
            if (added.size >= MAX_SPOTIFY_APPEARS_ON) break
            accepted += record
            val credit = entry.artists.joinToString(", ")
            added += AppleMusicArtistPage.Album(
                SPOTIFY_ID_PREFIX + entry.release.id, entry.release.name, credit.ifEmpty { null }, entry.release.artwork, entry.release.year,
                leadArtists = entry.artists,
            )
        }
        if (added.isEmpty() && lentYears.isEmpty()) return apple
        val appleShelf = apple.appearsOn.mapIndexed { index, album -> lentYears[index]?.let { album.copy(guestYear = it) } ?: album }
        return apple.copy(appearsOn = appleShelf + added)
    }

    /** The version a store's title names ([versionMarkers], plural «Remixes» as «Remix»), a «(feat. X)» aside — [withStoreReleases]'s. */
    private fun storeVersion(title: String): Set<String> = versionMarkers(VERSION_PLURAL.replace(title, "$1$2")) - "feat"

    /** A name's words as [ArtistDiscography.fold] keeps them, with its «,» and «&»: «Crosby, Stills & Nash» is not «Crosby, Stills, Nash». */
    private fun nameKey(name: String): String = name.replace(NAME_MARK, " $1 ").split(' ').filter { it.isNotBlank() }
        .map { if (it == "," || it == "&") it else ArtistDiscography.fold(it) }.filter { it.isNotEmpty() }.joinToString(" ")

    private val NAME_MARK = Regex("""\s*([,&])\s*""")

    /**
     * Row 1239 (seventh review): whether [artistName] LEADS a store's «Aparece en» [record] — never as a guest: its line is cut where
     * the guests start ([AppleMusicArtistPage.GUEST_CREDIT]: iTunes' «… feat. 21 Savage & Rvssian» is no record of Rvssian's). Tenth
     * review, his WHOLE name, «,» and «&» included ([nameKey]): Spotify's record by its artists, each whole ([AppleMusicArtistPage.Album.
     * leadArtists]: «Earth, Wind & Fire» is neither Earth's nor Fire's, «Jesse & Joy» not Joy's, «Crosby, Stills, Nash & Young» not
     * Crosby, Stills & Nash's). Apple's one line («A & B», «A, B & C») by a piece that starts the line or follows a «,» or «&», and ends
     * the line or comes before a separator — what follows it in a joint credit («Mau y Ricky & Camilo» is Mau y Ricky's, Mau's and
     * Camilo's, as [creditsOwn] takes its first artist; «Tyler, The Creator & Kali Uchis» is Tyler, The Creator's). Apple's line cannot
     * tell a name holding «,» or «&» from a list: «Popcaan & Drake» is Drake's, so «Jesse & Joy» counts for Joy and «Earth, Wind & Fire»
     * for Wind or Fire — only ever against that artist's own copy, from another store, of the very same release ([withoutOwnStoreGuests]).
     * Pure.
     */
    private fun leadsCredit(record: AppleMusicArtistPage.Album, artistName: String): Boolean {
        val me = nameKey(artistName).takeIf { it.isNotEmpty() } ?: return false
        record.leadArtists?.let { artists -> return artists.any { nameKey(it) == me } }
        val head = record.subtitle.orEmpty().split(AppleMusicArtistPage.GUEST_CREDIT, limit = 2).first()
        val separators = CREDIT_SPLIT.findAll(head).toList()
        // A Spotify line kept without its artists: only its «, » separates them.
        val joiners = if (storeOf(record.appleId) == SPOTIFY_ID_PREFIX) setOf(",") else setOf(",", "&")
        val starts = listOf(0) + separators.filter { it.value.trim() in joiners }.map { it.range.last + 1 }
        val ends = separators.map { it.range.first } + head.length
        return starts.any { from -> ends.any { to -> to > from && nameKey(head.substring(from, to)) == me } }
    }

    /** The store an [AppleMusicArtistPage.Album] id stands for: Spotify's, Deezer's or Apple's (plain). */
    private fun storeOf(id: String): String = when {
        id.startsWith(SPOTIFY_ID_PREFIX) -> SPOTIFY_ID_PREFIX
        id.startsWith(DEEZER_ID_PREFIX) -> DEEZER_ID_PREFIX
        else -> ""
    }

    /**
     * Row 1239 (sixth review, row 319): [stores] without the «Aparece en» records that are his own releases in those very stores — a
     * co-lead single Apple files under «Appears On» too («Te Boté (Remix)»; Drake's «act ii: date @ 8 (remix)», «4batz & Drake»).
     * Eighth review: first by id — the store's own record on both shelves (Apple's, Spotify's) is his, whoever its credit names.
     * Ninth review: otherwise only a copy of ANOTHER store on his shelves ties a record by its title — a store that holds its own copy
     * of that very release gives it the same id, so another id there is another record (Apple's own 2010 «Frente a Frente» is not
     * Apple's 1992 one). Apple shows only its first 20 singles and the iTunes lookup skips what «Appears On» already lists, so a co-lead
     * single can reach his shelves only from Spotify or Deezer (their id, their year) while Apple's «Appears On» keeps it with its own
     * id and no year. Then only the very release: the same title ([albumKey] of [displayTitle]), version ([storeVersion]: «Krippy Kush
     * (Remix)» is not «Krippy Kush»), liveness ([isLive]) and year (±1, when both sides say it — Apple's shelf never does), with him
     * among its leads ([leadsCredit]: Spotify's artists each whole; Apple's one line, «Popcaan & Drake» too), never as a guest. (A record of
     * iTunes' lookup he co-leads never gets here: [AppleMusicArtistPage.completeFromLookup] files it on his own shelves.) Known before
     * any YouTube Music match, so neither the page nor its «Ver todo» (its queue, its answers kept on the phone) ever searches or shows
     * it as a guest. Pure.
     */
    fun withoutOwnStoreGuests(stores: AppleMusicArtistPage.Sections, artistName: String): AppleMusicArtistPage.Sections {
        val releases = stores.studioAlbums + stores.singles + stores.compilations + stores.liveAlbums + listOfNotNull(stores.latestRelease)
        if (releases.isEmpty() || stores.appearsOn.isEmpty()) return stores
        val ownIds = releases.mapTo(HashSet()) { it.appleId }.apply { remove("") }
        val own = releases.groupBy { albumKey(displayTitle(it.title)) }.filterKeys { it.isNotEmpty() }
        fun isHis(record: AppleMusicArtistPage.Album): Boolean {
            if (record.appleId in ownIds) return true
            val cuts = own[albumKey(displayTitle(record.title))].orEmpty()
                .filter { isLive(it.title) == isLive(record.title) && storeVersion(it.title) == storeVersion(record.title) }
            val store = storeOf(record.appleId)
            if (cuts.isEmpty() || cuts.any { storeOf(it.appleId) == store }) return false
            // Eleventh review: Apple names a record's guests in its title («Ojalá (feat. Joy)», credited «Jesse & Joy»): one that names
            // him there is a guest spot of his, whatever its line — as [withStoreReleases] leaves out of his shelves.
            if (namesGuest(record.title, artistName) || !leadsCredit(record, artistName)) return false
            val year = record.guestYear // its subtitle is its credit, never its year
            return cuts.any { copy -> copy.year.let { it == null || year == null || abs(year - it) <= 1 } }
        }
        val kept = stores.appearsOn.filterNot(::isHis)
        return if (kept.size == stores.appearsOn.size) stores else stores.copy(appearsOn = kept)
    }

    /**
     * Row 1239 (review): one «Aparece en» record as [withSpotifyAppearsOn] compares them: its title key, who else it credits and its year.
     * Second review (M-b): two «Various Artists» compilations of one title are one record only of the same year (±1) or when one is undated.
     */
    private data class GuestRecord(val key: String, val names: Set<String>, val year: Int? = null) {
        fun sameAs(other: GuestRecord): Boolean {
            if (key != other.key) return false
            if (VARIOUS in names && VARIOUS in other.names && year != null && other.year != null && abs(year - other.year) > 1) return false
            return names.isEmpty() || other.names.isEmpty() || names.any { it in other.names }
        }
    }

    /** The artists [credits] name, folded, every «Various Artists» spelling as one, without the artist himself ([artist], folded). */
    private fun guestCredits(credits: Collection<String>, artist: String): Set<String> =
        credits.flatMap { creditNames(it) }.mapTo(HashSet()) { if (it in VARIOUS_ARTISTS) VARIOUS else it }.apply { remove(artist) }

    /** The YouTube Music album of one of the artist's own Apple releases: the same release, credited to this artist. */
    internal fun pickReleaseMatch(
        apple: AppleMusicArtistPage.Album,
        candidates: List<AlbumItem>,
        artistName: String,
        uniqueTitle: Boolean = false,
        channelIds: Set<String> = emptySet(),
    ): AlbumItem? {
        val names = ownName(artistName)
        candidates.firstOrNull { yt -> sameRelease(apple, yt) && creditedToAny(yt, names, channelIds) }?.let { return it }
        // Round 7: YouTube Music often dates a re-delivered album by its upload, not its release («Lenguaje de Amor», 2010 on Apple).
        // When the artist has no other release of that title ([uniqueTitle], liveness included), the one album of that title and
        // version credited to the artist is it, whatever its year. Never for the latest release (row 319). Row 1221 (fifth review):
        // credited as [creditsOwn] says — by this page's channels ([channelIds]) when the hit carries ids, so one his other profile
        // (another channel) carries is not taken (row 1221, limitations (m) and (p)); by his name only when it carries none.
        // Review fix: only one dated AFTER Apple's (a re-delivery) — YouTube Music's album search also brings singles and EPs, and the
        // single «X» that came before the album «X» would take its place (a one-song tile, and no fallback run for the album).
        if (!uniqueTitle) return null
        val appleYear = apple.year ?: return null
        val key = albumKey(apple.title)
        val markers = versionMarkers(apple.title) - "feat"
        return candidates.filter { yt ->
            key.isNotEmpty() && albumKey(yt.title) == key && isLive(yt.title) == isLive(apple.title) && (yt.year ?: 0) > appleYear &&
                versionMarkers(yt.title) - "feat" == markers && creditedToAny(yt, names, channelIds)
        }.distinctBy { it.id }.singleOrNull()
    }

    /**
     * Round 2 («Esenciales de Apple»): Apple's editorial playlists of the artist as list tiles, in Apple's order (no search at all) — round
     * 4 («quiero todas las playlists de Apple Music»): every one of them; their songs are only read and matched when one is opened.
     */
    internal fun playlistTiles(apple: AppleMusicArtistPage.Sections): List<PlaylistItem> =
        apple.playlists.mapNotNull { playlist ->
            val key = ArtistLists.appleKey(ArtistLists.Kind.APPLE_PLAYLIST, apple.store, playlist.appleId) ?: return@mapNotNull null
            ArtistLists.tile(key, playlist.title, playlist.curator, AppleMusicArtistPage.artworkUrl(playlist.artwork))
        }

    /**
     * The page's shelves with [extras] merged in, before the screen ranks them:
     * - the live albums leave every own shelf (Álbumes, Sencillos…; a shelf left empty goes) and get their own [liveTitle] shelf;
     * - round 2: the compilations do the same into the compilations shelf, and Apple's albums and singles the page lacks join the
     *   albums and singles shelves at their year;
     * - the «Aparece en» matches join the page's guest shelf after its own items (a new [appearsOnTitle] shelf when it has none);
     *   Spotify's «Se incluye en» playlists are NOT merged here — [auraArtistOnlineSections] gathers every playlist into the
     *   one Listas shelf ([includedIn] is ignored, kept so older call sites still compile);
     * - the similar artists join the page's artists shelf, YouTube Music's first, then Apple's and then Spotify's ([spotifySimilar]),
     *   none twice by channel id or by name (a new [similarTitle] shelf when none).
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
        spotifySimilar: List<ArtistItem> = emptyList(),
    ): List<ArtistSection> {
        // [includedIn] is intentionally unused: playlists belong in Listas, not «Aparece en».
        val ordered = extras != null && (extras.appleAlbumOrder.isNotEmpty() || extras.appleSingleOrder.isNotEmpty())
        if ((extras == null || extras.isEmpty) && spotifySimilar.isEmpty() && !ordered) return sections
        val extras = extras ?: Extras.EMPTY
        var out = sections
        if (extras.liveAlbums.isNotEmpty() || extras.liveLists.isNotEmpty()) {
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
            } + ArtistSection(title = liveTitle, items = (extras.liveAlbums + extras.liveLists).distinctBy { it.id }, moreEndpoint = null)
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
        // Owner 2026-12-16 («el orden de su discografía de Apple Music… sí o sí»): both shelves then follow Apple's order ([orderByApple]).
        out = intoReleaseShelf(out, extras.albums.filter { shown.add(it.id) }, albumsTitle, ALBUMS_RANK, extras.years, extras.appleAlbumOrder)
        out = intoReleaseShelf(out, extras.singles.filter { shown.add(it.id) }, singlesTitle, SINGLES_RANK, extras.years, extras.appleSingleOrder)
        // Review fix: a release the artist's own shelves show (a co-primary single Apple files as his: «Te Boté (Remix)») leaves the
        // guest shelves — YouTube Music's «Aparece en» and its «feat.» songs — and Apple's «Aparece en»: the own copy stays.
        // The same release: the same title and its lead artist among the own copy's (Kygo's «Say Say Say» is not Michael Jackson's own).
        val ownByKey = ownCopiesByTitle(out)
        fun onOwnShelf(item: YTItem): Boolean = isOnOwnShelf(item, ownByKey)
        if (out.any { section -> isArtistGuestSectionTitle(section.title) && section.items.any(::onOwnShelf) }) {
            out = out.mapNotNull { section ->
                if (!isArtistGuestSectionTitle(section.title)) return@mapNotNull section
                section.items.filterNot(::onOwnShelf).takeIf { it.isNotEmpty() }?.let { section.copy(items = it) }
            }
        }
        // A collaboration the page's guest shelf already shows (under another id: studio vs live edition, album vs song) is not added
        // again, nor one of the artist's OWN releases (row 319, the other way round): [GuestShelfRule], also what «Ver todo» adds.
        // «Aparece en» = album/song collaborations only (Spotify / Apple Music). Playlists go to Listas elsewhere.
        val appearsOn = extras.appearsOn.filter(GuestShelfRule(out)::admits)
        if (appearsOn.isNotEmpty()) {
            // Prefer a guest shelf that is not playlist-only (YTM «Featured on»). When every guest shelf is
            // playlist-only, [unionInto] creates [appearsOnTitle] so collaborations still land in Aparece en.
            out = unionInto(out, appearsOn, appearsOnTitle, ::isRecordsGuestShelf)
        }
        // Round 4: YouTube Music's own similar artists, then Apple's, then Spotify's ([spotifySimilar]), none twice (id or name).
        if (extras.similarArtists.isNotEmpty() || spotifySimilar.isNotEmpty()) {
            fun isArtistsShelf(section: ArtistSection) = section.items.isNotEmpty() && section.items.all { it is ArtistItem }
            val shown = out.firstOrNull(::isArtistsShelf)?.items.orEmpty()
            val added = similarToAdd(shown, extras.similarArtists, spotifySimilar)
            if (added.isNotEmpty()) out = unionInto(out, added, similarTitle, ::isArtistsShelf)
        }
        return out
    }

    /**
     * Row 2361 (owner 2026-12-31: «ver todo excluye lo que está a la vista y solo muestra lo demás»): [items] (a «Ver todos» list) and
     * what its shelf shows ([shelf]) that the list lacks, neither by id nor by its whole title: «X (Deluxe)» is not «X», nor a dated album
     * the one of that title of another year (row 612; a live one, dated a year apart by the stores, is).
     */
    fun withShelf(items: List<YTItem>, shelf: List<YTItem>): List<YTItem> {
        if (shelf.isEmpty()) return items
        val ids = items.mapTo(HashSet()) { it.id }
        fun titleOf(item: YTItem): String =
            if (item is SongItem) ArtistMusicVideos.titleKey(item.title, item.artists.firstOrNull()?.name.orEmpty()) else ArtistDiscography.fold(item.title)
        val byTitle = items.groupBy(::titleOf)
        val missing = shelf.filter { shown ->
            shown.id !in ids && byTitle[titleOf(shown)].orEmpty().none { listed ->
                val years = listOfNotNull((listed as? AlbumItem)?.year, (shown as? AlbumItem)?.year)
                years.size < 2 || abs(years[0] - years[1]) <= (if (isLive(shown.title)) 1 else 0)
            }
        }
        return if (missing.isEmpty()) items else items + missing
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

    /**
     * A guest shelf of records — not YouTube Music's playlist-only «Featured on»: the one the stores' «Aparece en» records join ([merge]),
     * whose «Ver todo» goes on with those its page left unmatched (row 1239's review, [ArtistGuestBacklog]).
     */
    fun isRecordsGuestShelf(section: ArtistSection): Boolean =
        isArtistGuestSectionTitle(section.title) && section.items.none { it is PlaylistItem && !ArtistLists.isListTile(it) }

    /** [appleArtistSectionRank] of the artist's own albums, singles & EPs and compilations shelves. */
    private const val ALBUMS_RANK = 3
    private const val SINGLES_RANK = 4
    private const val COMPILATIONS_RANK = 8

    /** The year of a release on a shelf: an album's, or the one a built Apple release carries ([ArtistLists.tile] subtitle). */
    internal fun releaseYear(item: YTItem): Int? = when (item) {
        is AlbumItem -> item.year
        is PlaylistItem -> item.songCountText?.trim()?.takeIf { ArtistLists.isListTile(item) && it.length == 4 }?.toIntOrNull()
        else -> null
    }

    /** [items] with [added] (not already there by id) each placed before the first item of an older year; one without a year goes last. */
    internal fun insertByYear(items: List<YTItem>, added: List<YTItem>, years: Map<String, Int> = emptyMap()): List<YTItem> {
        fun yearOf(item: YTItem) = releaseYear(item) ?: years[item.id]
        val out = items.toMutableList()
        for (item in added) {
            if (out.any { it.id == item.id }) continue
            val year = yearOf(item)
            val at = if (year == null) -1 else out.indexOfFirst { other -> yearOf(other)?.let { it < year } == true }
            if (at < 0) out.add(item) else out.add(at, item)
        }
        return out
    }

    /**
     * Owner 2026-12-16 («cuando me meto a algunos artistas no tiene el orden de su discografía de Apple Music… que se cumpla sí o sí, y que
     * lo demás se autocomplete de las otras plataformas»): [items] with those Apple lists ([order]: item id → place on Apple's shelf) in
     * Apple's sequence, and every other one (YouTube Music's alone, Spotify's, Deezer's) placed among them by its year ([insertByYear]'s
     * rule); one without a year right after the last of the items it followed. Fewer than two of Apple's on the shelf: [items] as they are.
     */
    internal fun orderByApple(items: List<YTItem>, order: Map<String, Int>, years: Map<String, Int> = emptyMap()): List<YTItem> {
        if (order.isEmpty() || items.count { it.id in order } < 2) return items
        fun yearOf(item: YTItem) = releaseYear(item) ?: years[item.id]
        val out = items.filter { it.id in order }.sortedBy { order.getValue(it.id) }.toMutableList()
        val before = HashSet<String>()
        for (item in items) {
            if (item.id !in order) {
                val year = yearOf(item)
                val at = if (year != null) {
                    out.indexOfFirst { other -> yearOf(other)?.let { it < year } == true }
                } else {
                    out.indexOfLast { it.id in before } + 1
                }
                if (at < 0) out.add(item) else out.add(at, item)
            }
            before.add(item.id)
        }
        return out
    }

    /** [items] of an own «Ver todo» list by year, newest first, then in Apple's order ([orderByApple], [appleOrderFor]). */
    fun seeAllOrder(items: List<YTItem>, order: Map<String, Int>): List<YTItem> =
        orderByApple(items.sortedByDescending { releaseYear(it) ?: 0 }, order)

    /** The [appleArtistSectionRank] of an own release shelf; «Sencillos» alone, which has none, is read as singles (as its «Ver todos» is). */
    private fun releaseShelfRank(title: String): Int {
        if (isArtistGuestSectionTitle(title)) return -1
        val rank = appleArtistSectionRank(title)
        return if (rank != ALBUMS_RANK && title.contains("sencillo", ignoreCase = true)) SINGLES_RANK else rank
    }

    /** Whether [title] is the artist's own Albums shelf ([releaseShelfRank]). */
    fun isAlbumsShelf(title: String): Boolean = releaseShelfRank(title) == ALBUMS_RANK

    /** Whether [title] is the artist's own Singles & EP shelf ([releaseShelfRank]). */
    fun isSinglesShelf(title: String): Boolean = releaseShelfRank(title) == SINGLES_RANK

    /** The Apple releases [extras] added to the own shelf titled [title] (its «Ver todos» shows them too); empty for any other shelf. */
    fun additionsFor(title: String, extras: Extras?): List<YTItem> = when (releaseShelfRank(title)) {
        ALBUMS_RANK -> extras?.albums.orEmpty()
        SINGLES_RANK -> extras?.singles.orEmpty()
        else -> emptyList()
    }

    /** Owner 2026-12-16: Apple's order of the own shelf titled [title] ([Extras.appleAlbumOrder]), for its «Ver todo»; empty for any other. */
    fun appleOrderFor(title: String, extras: Extras?): Map<String, Int> = when (releaseShelfRank(title)) {
        ALBUMS_RANK -> extras?.appleAlbumOrder.orEmpty()
        SINGLES_RANK -> extras?.appleSingleOrder.orEmpty()
        else -> emptyMap()
    }

    private fun intoReleaseShelf(
        sections: List<ArtistSection>,
        added: List<YTItem>,
        title: String,
        rank: Int,
        years: Map<String, Int> = emptyMap(),
        order: Map<String, Int> = emptyMap(),
    ): List<ArtistSection> {
        if (added.isEmpty() && order.isEmpty()) return sections
        val at = sections.indexOfFirst { section -> releaseShelfRank(section.title) == rank && section.items.none { it is SongItem } }
        if (at < 0) {
            return if (title.isBlank() || added.isEmpty()) {
                sections
            } else {
                sections + ArtistSection(title = title, items = orderByApple(insertByYear(emptyList(), added, years), order, years), moreEndpoint = null)
            }
        }
        val target = sections[at]
        val items = orderByApple(insertByYear(target.items, added, years), order, years)
        if (items == target.items) return sections
        return sections.toMutableList().apply { this[at] = target.copy(items = items) }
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
