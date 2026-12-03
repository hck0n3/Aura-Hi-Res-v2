package iad1tya.echo.music.ui.screens.artist

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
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
    ) {
        val isEmpty: Boolean get() = liveAlbums.isEmpty() && appearsOn.isEmpty() && similarArtists.isEmpty() && playlists.isEmpty()

        /** These items, then those of [other] that are not here (by id): a retry never loses what an earlier partial run found. */
        operator fun plus(other: Extras) = Extras(
            (liveAlbums + other.liveAlbums).distinctBy { it.id },
            (appearsOn + other.appearsOn).distinctBy { it.id },
            (similarArtists + other.similarArtists).distinctBy { it.id },
            (playlists + other.playlists).distinctBy { it.id },
        )

        companion object {
            val EMPTY = Extras(emptyList(), emptyList(), emptyList())
        }
    }

    /** [extras] plus whether every search answered (a partial result is asked again once in the session). */
    data class Resolved(val extras: Extras, val complete: Boolean)

    /** Apple shows 12 items a shelf at most; never more YouTube Music searches than that per shelf (battery, AGENTS rule 7). */
    const val MAX_PER_SECTION = 12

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
     * searched; every shelf is capped at [MAX_PER_SECTION] and at most [PARALLEL_SEARCHES] searches run at a time. A search answers
     * null when it failed — the result then is not [Resolved.complete].
     */
    suspend fun resolve(
        apple: AppleMusicArtistPage.Sections,
        artistName: String,
        artistChannelId: String,
        sections: List<ArtistSection>,
        searchAlbums: suspend (String) -> List<AlbumItem>?,
        searchArtists: suspend (String) -> List<ArtistItem>?,
    ): Resolved = coroutineScope {
        val ownAlbums = sections.filterNot { isArtistGuestSectionTitle(it.title) }.flatMap { it.items }.filterIsInstance<AlbumItem>()
        val guestKeys = guestKeysOf(sections)
        val knownArtists = sections.flatMap { it.items }.filterIsInstance<ArtistItem>()
            .mapTo(HashSet()) { ArtistDiscography.fold(it.title) }
            .apply { add(ArtistDiscography.fold(artistName)) }
        val gate = Semaphore(PARALLEL_SEARCHES)
        val complete = AtomicBoolean(true)
        suspend fun <T> search(block: suspend () -> List<T>?): List<T> {
            val found = gate.withPermit { runCatching { block() }.getOrNull() }
            if (found == null) complete.set(false)
            return found.orEmpty()
        }

        val studioKeys = apple.studioAlbums.mapTo(HashSet()) { albumKey(it.title) }
        val live = apple.liveAlbums.take(MAX_PER_SECTION).map { album ->
            async {
                pickLiveMatch(album, ownAlbums, artistName = null, studioKeys)
                    ?: pickLiveMatch(album, search { searchAlbums("$artistName ${album.title}") }, artistName, studioKeys)
            }
        }
        val appears = apple.appearsOn.take(MAX_PER_SECTION)
            .filter { albumKey(it.title) !in guestKeys }
            .map { album ->
                async {
                    val primary = album.subtitle?.split(CREDIT_SPLIT)?.firstOrNull()?.trim().orEmpty().ifEmpty { artistName }
                    pickAppearsOnMatch(album, search { searchAlbums("$primary ${album.title}") }, artistName)
                }
            }
        val similar = apple.similarArtists.take(MAX_PER_SECTION)
            .filter { ArtistDiscography.fold(it.name) !in knownArtists }
            .map { artist -> async { pickArtistMatch(artist.name, search { searchArtists(artist.name) }) } }

        Resolved(
            Extras(
                liveAlbums = live.awaitAll().filterNotNull().distinctBy { it.id },
                appearsOn = appears.awaitAll().filterNotNull().distinctBy { it.id },
                similarArtists = similar.awaitAll().filterNotNull()
                    .filter { it.id != artistChannelId }
                    .distinctBy { it.id },
                playlists = playlistTiles(apple),
            ),
            complete.get(),
        )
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
