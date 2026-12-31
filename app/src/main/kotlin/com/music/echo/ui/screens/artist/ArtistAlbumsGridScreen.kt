package iad1tya.echo.music.ui.screens.artist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.YouTubeGridItem
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Holds the already-loaded items of an artist section so they can be shown in a vertical grid even
 * when YouTube provides no "more" browse endpoint (so the "see all" arrow always works).
 *
 * For synthetic "Videos oficiales" (search-backed, no browse moreEndpoint), [continuation] +
 * [searchQuery] / [artistNameFilter] let the grid paginate via [com.music.innertube.YouTube.searchContinuation].
 */
object ArtistSectionBuffer {
    var title: String = ""
    var items: List<YTItem> = emptyList()
    var continuation: String? = null
    var searchQuery: String? = null
    var artistNameFilter: String? = null

    /** Row 1221 (third review): the channel ids of the artist [artistNameFilter] names — a namesake's video is never his. */
    var artistIdsFilter: Set<String> = emptySet()

    /** Stashed by [iad1tya.echo.music.viewmodels.ArtistViewModel] when synthesizing Videos oficiales. */
    var videoSearchContinuation: String? = null
    var videoSearchQuery: String? = null
    var videoSearchArtistFilter: String? = null
    var videoSearchArtistIds: Set<String> = emptySet()

    /**
     * Owner 2026-12-03 («álbumes en vivo… sin ponerlos repetidos»): the «Álbumes en vivo» of the artist page [liveAlbumsArtistId] that
     * last opened a «Ver todos» of its own discography. Row 2361: that list shows them too; they only prove no iTunes catalogue there.
     */
    var liveAlbumsArtistId: String? = null
    var liveAlbums: List<AlbumItem> = emptyList()

    /**
     * Owner 2026-12-03, round 2 («toda su discografía sea la de YouTube más la de Apple Music»): Apple's albums or singles the artist
     * page [liveAlbumsArtistId] added to the own shelf whose «Ver todos» was opened last; that list shows them too.
     */
    var appleAdditions: List<YTItem> = emptyList()

    /** Row 2361 (owner: «ver todo excluye lo que está a la vista»): what the shelf whose «Ver todos» was opened last shows. */
    var shelfShown: List<YTItem> = emptyList()

    /** Owner 2026-12-16: Apple's order of that shelf ([ArtistExtraSources.appleOrderFor]), which its «Ver todos» follows too. */
    var appleOrder: Map<String, Int> = emptyMap()

    /**
     * Row 1286: whether [appleAdditions] were known when the artist page opened its list ([isShelfList]); false when that list was opened
     * without them (the album page's «Más de…»). Any other list reads them itself.
     */
    var additionsKnown: Boolean = false

    /**
     * Row 1286 (review): the «Ver todos» the artist page [liveAlbumsArtistId] opened last, by browse id AND params — his Albums and his
     * Singles & EP share a browse id and differ by params (row 1239 M3). [liveAlbums], [appleAdditions], [shelfShown], [singlesShelf]
     * and [shelfViewCounts] go with that list only.
     */
    var shelfBrowseId: String? = null
    var shelfParams: String? = null

    /** Row 1286 (review): whether the list opened with [browseId] and [params] is [shelfBrowseId]'s, compared as [GuestList.isList]. */
    fun isShelfList(browseId: String, params: String?): Boolean =
        shelfBrowseId?.let { percentDecoded(it) == percentDecoded(browseId) } == true && sameParams(params, shelfParams)

    /**
     * Row 1239: the YouTube Music list behind an artist page's «Aparece en» «Ver todo» ([browseId], [params]): other artists' records —
     * never completed with, nor counted as, his discography — and the stores' guests that page added to the shelf ([additions], shown
     * in that list only; review D1: never in his own lists). [records]: the shelf of records the stores' guests join, not YouTube Music's
     * playlist-only «Featured on» ([ArtistExtraSources.isRecordsGuestShelf]) — only that list goes on with them ([ArtistGuestBacklog]).
     * Fourth review: [sections], the page's shelves as drawn, whose guest-shelf rule ([ArtistExtraSources.GuestShelfRule]) what the list
     * adds beyond that shelf follows — fifth review: read when used, with the page's latest releases.
     */
    class GuestList(
        val browseId: String,
        val params: String?,
        val additions: List<YTItem>,
        val records: Boolean = true,
        val sections: List<com.music.innertube.pages.ArtistSection>? = null,
    ) {
        /**
         * Whether the list opened with [browseId] and [params] is this one (a missing params may come back as the text "null"). Second
         * review (B1): compared percent-decoded — YouTube Music sends «ggMCCAI%3D», the route hands back «ggMCCAI=».
         */
        fun isList(browseId: String, params: String?): Boolean =
            percentDecoded(browseId) == percentDecoded(this.browseId) && sameParams(params, this.params)
    }

    /** Second review (B1): two `params` of one list, whatever their percent-encoding; a missing one may read "null". */
    fun sameParams(a: String?, b: String?): Boolean =
        a.takeUnless { it == "null" }?.let(::percentDecoded) == b.takeUnless { it == "null" }?.let(::percentDecoded)

    /** [text] with its %XX escapes decoded (UTF-8), as Navigation hands a route argument back; a «+» stays a «+». Pure, for tests. */
    fun percentDecoded(text: String): String {
        if ('%' !in text) return text
        val out = java.io.ByteArrayOutputStream()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val hex = if (c == '%' && i + 2 < text.length) {
                text.substring(i + 1, i + 3).takeIf { it.all { ch -> ch in '0'..'9' || ch.lowercaseChar() in 'a'..'f' } }?.toInt(16)
            } else {
                null
            }
            if (hex != null) {
                out.write(hex)
                i += 3
            } else {
                out.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
        }
        return out.toString(Charsets.UTF_8.name())
    }

    // Review M3: by artist id, so the list is still known when another shelf's «Ver todo» was opened since (or the player's «Reproduciendo
    // desde» reopens it); bounded. Lost with the process: [iad1tya.echo.music.viewmodels.ArtistItemsViewModel] then asks the page kept on disk.
    private val guestLists = object : LinkedHashMap<String, GuestList>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, GuestList>?) = size > MAX_GUEST_LISTS
    }

    private const val MAX_GUEST_LISTS = 32

    fun noteGuestList(artistId: String, list: GuestList) {
        synchronized(guestLists) { guestLists[artistId] = list }
    }

    fun guestListOf(artistId: String): GuestList? = synchronized(guestLists) { guestLists[artistId] }

    /**
     * Owner 2026-12-08 («hay EP repetidos que están donde están todos los álbumes»): what the Singles & EP shelf of the artist page
     * [liveAlbumsArtistId] shows (its items and Apple's additions to it), set when that page's Albums «Ver todos» opens; empty for any
     * other list, and when the page has no such shelf (then the Albums list keeps completing EPs and singles, row 16).
     */
    var singlesShelf: List<YTItem> = emptyList()

    /** Row 1786: the names of the albums of the page [liveAlbumsArtistId], set when its Singles & EP «Ver todos» opens; empty otherwise. */
    var albumNames: Map<String, Set<Int?>> = emptyMap()

    /**
     * Row 971: the view counts (video id → YouTube's text) of the shelf of the artist page [liveAlbumsArtistId] whose «Ver todos» was
     * opened last. YouTube's list behind «Ver todos» sends no count on its rows; its videos the shelf showed take the shelf's count.
     */
    var shelfViewCounts: Map<String, String> = emptyMap()

    /** Each song or video of [items] without a count takes the one [counts] holds for its id; anything else is kept as it is. */
    fun withViewCounts(items: List<YTItem>, counts: Map<String, String>): List<YTItem> =
        if (counts.isEmpty()) {
            items
        } else {
            items.map { item ->
                if (item is SongItem && item.viewCountText.isNullOrBlank()) counts[item.id]?.let { item.copy(viewCountText = it) } ?: item else item
            }
        }

    /** Owner-approved «Videos musicales»: the grid shows the artist page's music videos shelf — a tap plays in video mode. */
    var musicVideos: Boolean = false

    /** Row 1239 (fourth review): the page's shelves as drawn, for what an «Aparece en» grid adds beyond its shelf; null for any other. */
    var guestSections: List<com.music.innertube.pages.ArtistSection>? = null

    fun open(
        title: String,
        items: List<YTItem>,
        musicVideos: Boolean = false,
        guestSections: List<com.music.innertube.pages.ArtistSection>? = null,
    ) {
        this.title = title
        this.items = items
        this.musicVideos = musicVideos
        this.guestSections = guestSections
        val officialVideos = title.equals("Videos oficiales", ignoreCase = true)
        if (officialVideos) {
            continuation = videoSearchContinuation
            searchQuery = videoSearchQuery
            artistNameFilter = videoSearchArtistFilter
            artistIdsFilter = videoSearchArtistIds
        } else {
            continuation = null
            searchQuery = null
            artistNameFilter = null
            artistIdsFilter = emptySet()
        }
    }

    const val MAX_SEARCH_ITEMS = 200

    /**
     * Sentinel `browseId` for [iad1tya.echo.music.viewmodels.ArtistItemsViewModel]: when YouTube gave no
     * `moreEndpoint` for an Albums/Singles section (ronda 2, punto 9 del dueño — discografía incompleta),
     * the "ver todos" route reads straight from this buffer instead of calling `YouTube.artistItems`, and
     * still runs the SAME iTunes-driven `buildCompleteDiscography` reconciliation the moreEndpoint path
     * already has — the gap was that path never running for these artists, not the reconciliation itself.
     */
    const val DISCOGRAPHY_BUFFER_BROWSE_ID = "artist_section_buffer_discography"

    /**
     * Sentinel `browseId` for a list of the artist page (owner 2026-12-03: «This Is»; round 2: «Se incluye en», Apple's playlists, an
     * Apple release): `params` names the list ([ArtistLists.Key]), whose songs [iad1tya.echo.music.viewmodels.ArtistListResolver]
     * matches on YouTube Music — no discography or song completion (a playlist, not the artist's own list).
     */
    const val PLAYLIST_BUFFER_BROWSE_ID = "artist_section_buffer_playlist"
}

/**
 * Next page of a search-backed artist video shelf. Filters video songs by artist; caps at [ArtistSectionBuffer.MAX_SEARCH_ITEMS].
 */
suspend fun loadArtistVideoSearchContinuation(
    currentItems: List<YTItem>,
    continuation: String,
    artistNameFilter: String?,
    hideExplicit: Boolean,
    artistIds: Set<String>,
): Pair<List<YTItem>, String?> = withContext(Dispatchers.IO) {
    val page = YouTube.searchContinuation(continuation).getOrNull()
        ?: return@withContext currentItems to null
    val artist = artistNameFilter
    val added = page.items
        .filterIsInstance<SongItem>()
        .filter { v ->
            v.isVideoSong && ArtistMusicVideos.isOfficialVideo(v) &&
                // Row 1221 (third review): his by channel id, or by a whole name — not «Morat» on Mora's page.
                (artist.isNullOrBlank() || ArtistDiscography.creditsArtist(v.artists, artistIds, artist)) &&
                (!hideExplicit || !v.explicit)
        }
    val merged = (currentItems + added).distinctBy { it.id }.take(ArtistSectionBuffer.MAX_SEARCH_ITEMS)
    // Row 1221 (fourth review, rule 7): a page that adds none of his videos ends the list — the grid asks for the next one while its
    // «loading» cell shows, so with his-only credit a search that has moved on to other artists would chain requests until YouTube stops.
    val next = when {
        merged.size >= ArtistSectionBuffer.MAX_SEARCH_ITEMS -> null
        merged.size <= currentItems.size -> null
        else -> page.continuation
    }
    merged to next
}
