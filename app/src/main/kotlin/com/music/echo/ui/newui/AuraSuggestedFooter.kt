package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Owner 2026-12-12: «al final de las listas, álbumes, EP, sencillos siempre tiene que haber abajo contenido sugerido, ya sea de
 * listas propias o externas»; chosen «Mezcla de todo». YouTube Music's related lists and albums for the page's first song
 * (only where the page has no suggestion shelf of its own), then the user's own lists, «Seguir escuchando», which need no
 * network. Read once per song and session, only when the foot of the page is reached; never offline or with data saver.
 */
internal object AuraFooterSuggestions {
    private const val MAX_SEEDS = 64
    private const val MAX_ITEMS = 16
    private val mutex = Mutex()
    private val bySeed = object : LinkedHashMap<String, List<YTItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<YTItem>>?) = size > MAX_SEEDS
    }

    /** What [related] already read for [seedVideoId] (null: not read yet), so the foot is drawn at its height at once. */
    fun cached(seedVideoId: String): List<YTItem>? = synchronized(bySeed) { bySeed[seedVideoId] }

    /**
     * Related lists, albums and artists of [seedVideoId], all of them: what the page may show of them is decided by
     * [RelatedRelevance.footerItems] (row 1205). A failed request is not kept, so a later visit can try again; an answer with
     * nothing related is.
     */
    suspend fun related(seedVideoId: String): List<YTItem> = mutex.withLock {
        cached(seedVideoId)?.let { return@withLock it }
        val next = YouTube.next(WatchEndpoint(videoId = seedVideoId)).getOrNull() ?: return@withLock emptyList()
        val items = next.relatedEndpoint?.let { endpoint ->
            val page = YouTube.related(endpoint).getOrNull() ?: return@withLock emptyList()
            (page.playlists + page.albums + page.artists).distinctBy { it.id }
        }.orEmpty()
        synchronized(bySeed) { bySeed[seedVideoId] = items }
        items
    }

    /** Row 1205: what the foot of a page with these [anchors] shows of [related]. */
    fun shown(related: List<YTItem>, anchors: RelatedRelevance.Anchors): List<YTItem> = RelatedRelevance.footerItems(related, anchors, MAX_ITEMS)
}

/** How long the foot waits for the page's own suggestions before asking YouTube Music for its own. */
private const val FOOTER_SETTLE_MS = 2_500L

/** Row 1205: a song of the library as the foot sees it (its id and its credited artists). */
internal fun iad1tya.echo.music.db.entities.Song.asFooterSong() =
    RelatedRelevance.PageSong(id, artists.map { com.music.innertube.models.Artist(name = it.name, id = it.id) })

/** Row 1205: a YouTube Music song as the foot sees it. */
internal fun com.music.innertube.models.SongItem.asFooterSong() = RelatedRelevance.PageSong(id, artists)

/** The user's own list as a card of the shelf (opened as a list of this device). */
private fun Playlist.asFooterItem() = PlaylistItem(
    id = id,
    title = playlist.name,
    author = null,
    songCountText = null,
    thumbnail = thumbnails.firstOrNull(),
    playEndpoint = null,
    shuffleEndpoint = null,
    radioEndpoint = null,
)

/**
 * The foot of an album / list page in the new design. [pageSongs]: the page's songs with their artists (row 1205: the online shelf
 * is about the page's most credited artist and shows only what is tied to the page's artists). [withOnline]: false where the page
 * already shows suggestions of its own. [excludeIds]: the page's own ids.
 */
@Composable
internal fun AuraSuggestedFooter(
    pageSongs: List<RelatedRelevance.PageSong>,
    withOnline: Boolean,
    excludeIds: Set<String>,
    navController: NavController,
    modifier: Modifier = Modifier,
) {
    val database = LocalDatabase.current
    val offline = rememberOfflineState().offline
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    val seedSongId = remember(pageSongs) { RelatedRelevance.seedOf(pageSongs) }
    val anchors = remember(pageSongs) { RelatedRelevance.anchorsOf(pageSongs) }
    var online by remember(seedSongId) {
        mutableStateOf(seedSongId?.let { AuraFooterSuggestions.cached(it) }.orEmpty())
    }
    val fetch = withOnline && seedSongId != null && !offline && !dataSaver
    LaunchedEffect(seedSongId, fetch) {
        if (!fetch || seedSongId == null) return@LaunchedEffect
        // The page's own suggestion shelves are still arriving when its foot first shows: a short wait lets them land, and
        // [withOnline] turning false cancels this before any request (no shelf that appears and then vanishes).
        if (AuraFooterSuggestions.cached(seedSongId) == null) delay(FOOTER_SETTLE_MS)
        online = try {
            withContext(Dispatchers.IO) { AuraFooterSuggestions.related(seedSongId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    val playlists by remember(database) { database.playlistsByNameAsc() }.collectAsState(initial = emptyList())
    val own = remember(playlists, excludeIds) {
        playlists.filter { it.id !in excludeIds && it.playlist.browseId !in excludeIds && it.songCount > 0 }
            .sortedByDescending { it.playlist.lastUpdateTime }
            .take(12)
            .map { it.asFooterItem() }
    }
    val ownIds = remember(own) { own.mapTo(HashSet()) { it.id } }
    Column(modifier) {
        if (withOnline) {
            AuraRelatedShelf(
                items = remember(online, anchors, excludeIds) { AuraFooterSuggestions.shown(online.filterNot { it.id in excludeIds }, anchors) },
                navController = navController,
            )
        }
        AuraRelatedShelf(
            items = own,
            navController = navController,
            title = stringResource(R.string.keep_listening),
            onOpen = { item ->
                if (item.id in ownIds) {
                    navController.navigateOnce("local_playlist/${item.id}")
                    true
                } else false
            },
        )
    }
}
