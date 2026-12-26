package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudStreamingLink
import iad1tya.echo.music.cloud.cloudAlbumsOfArtist
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.reco.FootStyleFit
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.RelatedPageCache
import iad1tya.echo.music.utils.RelatedRelevance
import iad1tya.echo.music.utils.RelatedShownMemo
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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
    const val MAX_ITEMS = 16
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
        // Review 1: the same session cache (and the same cap on parallel reads) as Inicio's related shelves.
        val answer = RelatedPageCache.related(seedVideoId) ?: return@withLock emptyList()
        val items = answer.page?.let { page -> (page.playlists + page.albums + page.artists).distinctBy { it.id } }.orEmpty()
        synchronized(bySeed) { bySeed[seedVideoId] = items }
        items
    }

    /** Row 1717: the merged answer of these [seeds] ([relatedOf]), kept by the seeds so the shelf comes back as the same list. */
    private val bySeeds = object : LinkedHashMap<List<String>, List<YTItem>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String>, List<YTItem>>?) = size > MAX_SEEDS
    }

    fun cachedOf(seeds: List<String>): List<YTItem>? = synchronized(bySeeds) { bySeeds[seeds] }

    /**
     * Row 1717 (owner chose «Canciones parecidas»): the related items of the page's [seeds] (its [RelatedRelevance.SEEDS] most credited
     * artists), merged in turn ([RelatedRelevance.mergeAnswers]). The seeds are read together (the session cache shares and caps the
     * reads, each kept [RelatedPageCache.TTL_MS]), then each through [related]. Kept only when every seed was answered.
     */
    suspend fun relatedOf(seeds: List<String>): List<YTItem> {
        cachedOf(seeds)?.let { return it }
        // Review: each seed is asked once per visit — its answer is kept here, a failure is simply not (no second request now).
        coroutineScope {
            seeds.filter { cached(it) == null }.map { seed ->
                async {
                    val answer = RelatedPageCache.related(seed) ?: return@async
                    val items = answer.page?.let { page -> (page.playlists + page.albums + page.artists).distinctBy { it.id } }.orEmpty()
                    synchronized(bySeed) { bySeed[seed] = items }
                }
            }.awaitAll()
        }
        val answers = seeds.map { cached(it).orEmpty() }
        val merged = RelatedRelevance.mergeAnswers(answers)
        if (seeds.all { cached(it) != null }) synchronized(bySeeds) { bySeeds[seeds] = merged }
        return merged
    }
}

/** What the foot of the cloud's last pages read, so it is drawn at once when it scrolls back in (it is read again behind it). */
private object CloudFootMemo {
    private const val MAX = 16
    private val kept = object : LinkedHashMap<List<String>, Pair<Map<String, Boolean>, List<Album>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String>, Pair<Map<String, Boolean>, List<Album>>>?) = size > MAX
    }

    fun get(names: List<String>): Pair<Map<String, Boolean>, List<Album>>? = synchronized(kept) { kept[names] }

    fun put(names: List<String>, value: Pair<Map<String, Boolean>, List<Album>>) {
        synchronized(kept) { kept[names] = value }
    }
}

/** How long the foot waits for the page's own suggestions before asking YouTube Music for its own. */
private const val FOOTER_SETTLE_MS = 2_500L

/** Row 1205: a song of the library as the foot sees it (its id and its credited artists). */
internal fun iad1tya.echo.music.db.entities.Song.asFooterSong() =
    RelatedRelevance.PageSong(id, artists.map { com.music.innertube.models.Artist(name = it.name, id = it.id) }, title, song.duration)

/** Row 1205: a YouTube Music song as the foot sees it. */
internal fun com.music.innertube.models.SongItem.asFooterSong() = RelatedRelevance.PageSong(id, artists, title)

/**
 * Row 1205 (review 1): the page's seed song and artists ([RelatedRelevance.footerPage]), worked out off the main thread and only again
 * when the list changes its length or its ends (a long «Me gusta» re-emitted while music plays is not walked again). Null meanwhile.
 * Review 3: after the first pass a change waits [FOOTER_PAGE_SETTLE_MS], so a list that grows a row at a time is walked once when it
 * settles, not once per row (each new change cancels the wait). Review 4: only once a pass was made over real songs
 * ([footerPageSettles]): every page first passes an empty list while it loads, and its first real songs are walked at once.
 */
@Composable
internal fun <T> rememberFooterPage(songs: List<T>, asFooterSong: (T) -> RelatedRelevance.PageSong): RelatedRelevance.FooterPage? {
    var page by remember { mutableStateOf<RelatedRelevance.FooterPage?>(null) }
    val context = LocalContext.current.applicationContext
    // How many songs the current [page] was worked out from (not state: only the effect reads it).
    val walked = remember { intArrayOf(0) }
    val latest by rememberUpdatedState(songs)
    val first = songs.firstOrNull()?.let(asFooterSong)?.id
    val last = songs.lastOrNull()?.let(asFooterSong)?.id
    LaunchedEffect(songs.size, first, last) {
        if (footerPageSettles(walked[0])) delay(FOOTER_PAGE_SETTLE_MS)
        val current = latest
        page = withContext(Dispatchers.Default) {
            val pageSongs = current.map(asFooterSong)
            // Row 1717 (owner 2026-12-20, «Filtro de estilo en todos»): the page's style, language and faith, read once per page
            // (the artists' stored knowledge is on disk), judge everything its foot shows.
            val profile = withContext(Dispatchers.IO) { FootStyleFit.profileOf(context, pageSongs.map { FootStyleFit.entryOf(it) }) }
            RelatedRelevance.footerPage(pageSongs) { item -> FootStyleFit.fits(profile, item) }
        }
        walked[0] = current.size
    }
    return page
}

/** Review 3: how long a change of a page's songs waits before [rememberFooterPage] walks them again. */
private const val FOOTER_PAGE_SETTLE_MS = 500L

/** Review 4: a change of a page's songs waits only once the current page was worked out from real songs ([walkedSongs] of them). */
internal fun footerPageSettles(walkedSongs: Int): Boolean = walkedSongs > 0

/**
 * Row 1205 (review 1): what a page whose songs make [page] may show of YouTube Music's [related] items ([RelatedRelevance.footerItems]:
 * only what is tied to the page's artists, less [excludeIds]), always worked out off the main thread. Empty while [page] is not known,
 * or when nothing is tied. Review 4: the result is kept ([RelatedShownMemo], by the identity of the answer and of the page), so the
 * foot item, which leaves composition when scrolled away and comes back with the session cache's same answer and the screen's same
 * page, reads its shelf on its first frame instead of popping it in above «Seguir escuchando», and nothing is filtered again. The
 * answer itself stays in the item: it is only asked for once the foot is reached (row 1082), so moving it to the screen would ask on
 * every page open.
 */
@Composable
internal fun rememberRelatedForPage(
    related: List<YTItem>,
    page: RelatedRelevance.FooterPage?,
    max: Int = Int.MAX_VALUE,
    excludeIds: Set<String> = emptySet(),
): List<YTItem> {
    var shown by remember { mutableStateOf(page?.let { RelatedShownMemo.get(related, it, excludeIds, max) }.orEmpty()) }
    LaunchedEffect(related, page, excludeIds) {
        shown = if (page == null || related.isEmpty()) emptyList()
        else RelatedShownMemo.get(related, page, excludeIds, max)
            ?: withContext(Dispatchers.Default) { RelatedShownMemo.filter(related, page, excludeIds, max) }
    }
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    return notRecommended.without(shown) { hides(it) }
}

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
 * The foot of an album / list page in the new design. [footerPage]: the page's seed song and artists ([rememberFooterPage]; row 1205:
 * the online shelf is about the page's most credited artist and shows only what is tied to the page's artists; null while it is worked
 * out). [withOnline]: false where the page already shows suggestions of its own. [excludeIds]: the page's own ids.
 */
@Composable
internal fun AuraSuggestedFooter(
    footerPage: RelatedRelevance.FooterPage?,
    withOnline: Boolean,
    excludeIds: Set<String>,
    navController: NavController,
    modifier: Modifier = Modifier,
    /** The screen already knows it is the cloud's, so no unrelated list shows while [footerPage] is worked out. */
    ofCloud: Boolean = false,
) {
    val database = LocalDatabase.current
    val offline = rememberOfflineState().offline
    val dataSaver by rememberPreference(DataSaverEnabledKey, false)
    // Row 1717: the songs of the page's most credited artists, not one song.
    // Owner 2026-12-22: a page of the person's own files, about the same songs on YouTube Music (once they are found, below).
    val ownFiles = footerPage?.ownFiles.orEmpty()
    var ownSeeds by remember(ownFiles) { mutableStateOf(CloudStreamingLink.cachedSeedsOf(ownFiles).orEmpty()) }
    val seeds = footerPage?.seeds.orEmpty().ifEmpty { ownSeeds }
    LaunchedEffect(ownFiles, withOnline, offline, dataSaver) {
        if (ownFiles.isEmpty() || !withOnline || offline || dataSaver) return@LaunchedEffect
        if (CloudStreamingLink.cachedSeedsOf(ownFiles) != null) return@LaunchedEffect
        delay(FOOTER_SETTLE_MS)
        ownSeeds = CloudStreamingLink.seedsOf(ownFiles)
    }
    var online by remember(seeds) {
        mutableStateOf(AuraFooterSuggestions.cachedOf(seeds).orEmpty())
    }
    val fetch = withOnline && seeds.isNotEmpty() && !offline && !dataSaver
    LaunchedEffect(seeds, fetch) {
        if (!fetch) return@LaunchedEffect
        // The page's own suggestion shelves are still arriving when its foot first shows: a short wait lets them land, and
        // [withOnline] turning false cancels this before any request (no shelf that appears and then vanishes).
        if (ownSeeds.isEmpty() && AuraFooterSuggestions.cachedOf(seeds) == null) delay(FOOTER_SETTLE_MS)
        online = try {
            withContext(Dispatchers.IO) { AuraFooterSuggestions.relatedOf(seeds) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    val playlists by remember(database) { database.playlistsByNameAsc() }.collectAsState(initial = emptyList())
    // Owner 2026-12-22 («no coinciden las sugerencias con lo que estoy escuchando»): at the foot of the cloud, only his lists with a song
    // of the page's artists (null: not a page of the cloud, or not read yet), and what else the cloud has of those artists.
    val cloudPage = ofCloud || footerPage?.cloud == true
    val names = footerPage?.artistNames.orEmpty()
    var related by remember(names) { mutableStateOf(CloudFootMemo.get(names)?.first.orEmpty()) }
    var cloudAlbums by remember(names) { mutableStateOf(CloudFootMemo.get(names)?.second.orEmpty()) }
    LaunchedEffect(database, names) {
        if (names.isEmpty()) return@LaunchedEffect
        related = withContext(Dispatchers.IO) { database.playlistsWithArtists(names) }.associate { it.playlistId to it.onlyCloud }
        cloudAlbums = names.take(RelatedRelevance.SEEDS).flatMap { database.cloudAlbumsOfArtist(it).first() }.distinctBy { it.id }
        CloudFootMemo.put(names, related to cloudAlbums)
    }
    val own = remember(playlists, excludeIds, cloudPage, related) {
        playlists.filter { it.id !in excludeIds && it.playlist.browseId !in excludeIds && it.songCount > 0 }
            .filter { !cloudPage || it.id in related }
            .sortedByDescending { it.playlist.lastUpdateTime }
            .take(12)
            .map { it.asFooterItem() }
    }
    val ownIds = remember(own) { own.mapTo(HashSet()) { it.id } }
    val moreCloud = remember(cloudAlbums, excludeIds) { cloudAlbums.filter { it.id !in excludeIds }.take(AuraFooterSuggestions.MAX_ITEMS) }
    CompositionLocalProvider(LocalAuraSourceBadges provides cloudPage) {
        Column(modifier) {
            if (moreCloud.isNotEmpty()) {
                val scale = LocalAuraBitChordRelease.current
                AuraBitChordSectionHeading(title = stringResource(R.string.cloud_more_in_cloud), onShowAll = null, modifier = Modifier.padding(top = 22.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = if (scale) AuraReleaseRowGutter else AuraSpacing.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(if (scale) 14.dp else 12.dp),
                    modifier = Modifier.fillMaxWidth().tvFocusRestorer(),
                ) {
                    items(moreCloud, key = { it.id }) { album ->
                        AuraCoverCard(
                            title = album.album.title,
                            subtitle = album.artists.joinToString { it.name }.takeIf { it.isNotBlank() },
                            thumbnailUrl = album.album.thumbnailUrl,
                            seed = album.id,
                            width = 150.dp,
                            badge = { AuraSourceBadge(cloud = true) },
                            onClick = {
                                ActionLog.tap(ActionId.RELATED_ITEM)
                                navController.navigateOnce("album/${album.id}")
                            },
                        )
                    }
                }
            }
            if (withOnline) {
                AuraRelatedShelf(
                    // Review 4: the session cache's own list (the same one when the item comes back), the page's ids left out inside.
                    items = rememberRelatedForPage(online, footerPage, AuraFooterSuggestions.MAX_ITEMS, excludeIds),
                    navController = navController,
                )
            }
            AuraRelatedShelf(
                items = own,
                navController = navController,
                title = stringResource(R.string.keep_listening),
                fromCloud = { item -> related[item.id] == true },
                onOpen = { item ->
                    if (item.id in ownIds) {
                        navController.navigateOnce("local_playlist/${item.id}")
                        true
                    } else false
                },
            )
        }
    }
}
