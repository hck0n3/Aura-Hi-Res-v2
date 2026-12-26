package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.viewmodels.ArtistItemsViewModel
import iad1tya.echo.music.viewmodels.ArtistListResolver
import kotlinx.coroutines.launch
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Artist section "ver todos" with a YouTube moreEndpoint (Singles & EPs, Videos, Live, Playlists…).
 *
 * Classic [iad1tya.echo.music.ui.screens.artist.ArtistItemsScreen] draws a Material TopAppBar over the
 * grid; with New UI AppBarHeight = 0 the first row is clipped and titles under covers vanish. This
 * screen owns its Aura header + poster cells (title ON the art) and keeps the same ViewModel /
 * ListQueue song behaviour.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraArtistItemsScreen(
    navController: NavController,
    viewModel: ArtistItemsViewModel = hiltViewModel(),
) {
    // Owner 2026-12-05: a list brought from another platform wears the playlist page (AuraExternalListScreen.kt).
    if (viewModel.isSongPlaylist) {
        AuraExternalListScreen(navController, viewModel)
        return
    }
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val lazyListState = rememberLazyListState()
    val lazyGridState = rememberLazyGridState()
    val coroutineScope = rememberCoroutineScope()
    val isTvOrCar = rememberIsTvOrCar()

    val title by viewModel.title.collectAsState()
    val itemsPage by viewModel.itemsPage.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val listCanRetry by viewModel.listCanRetry.collectAsState()
    val listUnavailable by viewModel.listUnavailable.collectAsState()
    // Between this destination's ON_START and ON_STOP (not while another screen covers it in the back stack): an artist-page list
    // searches at the front only while it is seen.
    val listVisible = iad1tya.echo.music.ui.utils.rememberIsAppInForeground()
    DisposableEffect(listVisible) {
        viewModel.setListShown(listVisible)
        onDispose { viewModel.setListShown(false) }
    }
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val pageItems = viewModel.shownOf(itemsPage?.items.orEmpty(), notRecommended).distinctBy { it.id }
    val playableCount = pageItems.count { !(it is SongItem && ArtistListResolver.isMissingRow(it)) }
    val asSongList = viewModel.isSongPlaylist || (pageItems.firstOrNull() is SongItem &&
        pageItems.filterIsInstance<SongItem>().none { it.isVideoSong })
    // Owner 2026-12-08 («cuando entre a ver todas las playlist de un artista que también pueda buscar entre ellas, encontré un artista con
    // 120 playlist»): a list of the artist's playlists has a search field; while it holds text every page is loaded, so it finds them all.
    val playlistsOnly = pageItems.isNotEmpty() && pageItems.all { it is PlaylistItem }
    var playlistQuery by rememberSaveable { mutableStateOf("") }
    val playlistSearchFocus = remember { androidx.compose.ui.focus.FocusRequester() }
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val foldedQuery = iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(playlistQuery)
    LaunchedEffect(foldedQuery.isNotEmpty(), itemsPage?.continuation) {
        if (playlistsOnly && foldedQuery.isNotEmpty() && itemsPage?.continuation != null) viewModel.loadMore()
    }

    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    // Only ONE of the two states is attached to a list (asSongList picks), so report the active one.
    ScrollStateBusReporter { if (asSongList) lazyListState.isScrollInProgress else lazyGridState.isScrollInProgress }

    val playSongFromPage: (SongItem) -> Unit = { song ->
        if (song.id == mediaMetadata?.id) {
            playerConnection.togglePlayPause()
        } else {
            auraArtistItemsPlayFrom(playerConnection, title, pageItems, song, viewModel.sourceRoute)
        }
    }

    // Row 1239 (second review): keyed on the list's size and next page too — a short list whose end stays in sight after a page (on TV,
    // an «Aparece en» that fits the screen) asks for the next one, instead of waiting for a scroll that cannot come.
    LaunchedEffect(lazyListState) {
        snapshotFlow {
            Triple(lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }, itemsPage?.items?.size, itemsPage?.continuation)
        }.collect { (shouldLoadMore) ->
            if (shouldLoadMore) viewModel.loadMore()
        }
    }
    LaunchedEffect(lazyGridState) {
        snapshotFlow {
            Triple(lazyGridState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }, itemsPage?.items?.size, itemsPage?.continuation)
        }.collect { (shouldLoadMore) ->
            if (shouldLoadMore) viewModel.loadMore()
        }
    }

    val bottomPad = LocalPlayerAwareWindowInsets.current
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding() + 24.dp
    val topPad = auraStatusBarPadding() + 8.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 0.42f),
    ) {
        when {
            itemsPage == null && !hasFailed -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topPad),
                ) {
                    AuraDetailHeader(
                        title = title.ifBlank { stringResource(R.string.albums) },
                        onBack = navController::navigateUp,
                    )
                    AuraEmpty(
                        text = stringResource(R.string.please_wait),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 48.dp),
                    )
                }
            }

            itemsPage == null && hasFailed -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topPad),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AuraDetailHeader(
                        title = title.ifBlank { stringResource(R.string.albums) },
                        onBack = navController::navigateUp,
                    )
                    SpacerHeader()
                    AuraHeaderButton(
                        icon = AuraIcons.Radio,
                        label = stringResource(R.string.retry),
                        onClick = { ActionLog.tap(ActionId.ARTITEMS_RETRY); viewModel.load() },
                        accent = true,
                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
                    )
                }
            }

            asSongList -> {
                LazyColumn(
                    state = lazyListState,
                    contentPadding = PaddingValues(
                        top = topPad,
                        bottom = bottomPad,
                    ),
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusRestorer(),
                ) {
                    item(key = "aura_artist_items_header", contentType = "aura_artist_items_header") {
                        AuraSectionGridHeader(
                            title = title.ifBlank { stringResource(R.string.songs) },
                            countLabel = "$playableCount",
                            onBack = navController::navigateUp,
                        )
                    }
                    itemsIndexed(
                        items = pageItems,
                        key = { _, it -> it.id },
                    ) { index, item ->
                        val song = item as? SongItem ?: return@itemsIndexed
                        // Owner 2026-12-03: a track of the list that is not on YouTube Music keeps its place, dimmed and inert.
                        if (ArtistListResolver.isMissingRow(song)) {
                            AuraAppleListRowFrame(
                                showDivider = index < pageItems.lastIndex,
                                dividerInset = AuraAppleCoverDividerInset,
                            ) {
                                AuraSongRow(
                                    title = song.title,
                                    subtitle = (song.artists.map { it.name } + stringResource(R.string.external_link_not_found))
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                    seed = song.id,
                                    dimContent = true,
                                    durationLabel = auraAppleDurationLabel(song.duration),
                                    showQualityBadge = false,
                                )
                            }
                            return@itemsIndexed
                        }
                        var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }
                        AddToPlaylistDialog(
                            isVisible = showAddToPlaylistDialog,
                            songIdsForMembership = listOf(song.id),
                            onGetSong = {
                                database.query {
                                    insert(song.toMediaMetadata())
                                }
                                listOf(song.id)
                            },
                            onDismiss = { showAddToPlaylistDialog = false },
                        )

                        // SongItem de innertube, no una fila de Room garantizada — se observa `liked`
                        // por id, reactivo a la misma tabla que el toggle de abajo escribe.
                        val likedSong by remember(song.id) { database.song(song.id) }
                            .collectAsState(initial = null)
                        AuraLibrarySwipeActionsBox(
                            modifier = Modifier.animateItem(),
                            liked = likedSong?.song?.liked == true,
                            onToggleLike = {
                                // SongItem, not a DB Song: no local row guaranteed yet, so insert (IGNORE
                                // on conflict — never clobbers an already-saved song's state) before the
                                // toggle, same pattern as RecognitionScreen.toggleLikeResolved.
                                database.query {
                                    insert(song.toMediaMetadata())
                                    getSongByIdBlocking(song.id)?.song?.let { entity ->
                                        val toggled = entity.toggleLike()
                                        update(toggled)
                                        syncUtils.likeSong(toggled)
                                    }
                                }
                            },
                            onAddToPlaylist = { showAddToPlaylistDialog = true },
                        ) {
                        AuraAppleListRowFrame(
                            showDivider = index < pageItems.lastIndex,
                            dividerInset = AuraAppleCoverDividerInset,
                        ) {
                            AuraSongRow(
                                title = song.title,
                                subtitle = song.artists.joinToString { it.name },
                                thumbnailUrl = song.thumbnail,
                                seed = song.id,
                                isActive = mediaMetadata?.id == song.id,
                                isPlaying = isPlaying,
                                explicit = song.explicit,
                                durationLabel = auraAppleDurationLabel(song.duration),
                                showQualityBadge = false,
                                onClick = { ActionLog.tap(ActionId.ARTITEMS_SONG); playSongFromPage(song) },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ARTITEMS_SONG_MENU)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuState.show {
                                        YouTubeSongMenu(
                                            song = song,
                                            navController = navController,
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                },
                                onMenuClick = {
                                    menuState.show {
                                        YouTubeSongMenu(
                                            song = song,
                                            navController = navController,
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                },
                                modifier = Modifier.tvFocusable(
                                    isTvOrCar,
                                    AuraShapes.Highlight,
                                    scaleFocused = 1f,
                                ),
                            )
                        }
                        }
                    }
                    if (itemsPage?.continuation != null) {
                        item(key = "loading", contentType = "loading") {
                            Box(Modifier.height(72.dp))
                        }
                    }
                    if (listCanRetry && itemsPage?.continuation == null) {
                        item(key = "aura_list_retry", contentType = "aura_list_retry") {
                            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                if (listUnavailable > 0) {
                                    Text(
                                        text = pluralStringResource(R.plurals.n_songs_unavailable, listUnavailable, listUnavailable),
                                        style = AuraType.RowSubtitle,
                                        color = AuraPalette.OnGroundMuted,
                                        modifier = Modifier.padding(start = AuraSpacing.Gutter, end = AuraSpacing.Gutter, bottom = 8.dp),
                                    )
                                }
                                AuraHeaderButton(
                                    icon = AuraIcons.Radio,
                                    label = stringResource(R.string.retry),
                                    onClick = { ActionLog.tap(ActionId.ARTITEMS_RETRY); viewModel.retryList() },
                                    accent = true,
                                    modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
                                )
                            }
                        }
                    }
                }
            }

            else -> {
                    val videoHeavy = pageItems.any { it is SongItem && it.isVideoSong }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    // Two wide columns (Apple/YTM “see all”) — never a dense postage stamp wall.
                    // Row 1133: on a wide pane of the new design, the sizing rule's columns (AuraWideSizing.kt); a phone keeps its two.
                    val columns = auraWideGridColumns(auraWideSizingPaneDp(), if (videoHeavy) AuraWideItem.Video else AuraWideItem.Cover) ?: auraSeeAllColumns(maxWidth)
                    // Owner 2026-12-06 (row 971): a grid of videos draws YouTube's video card in each cell.
                    val videoCellWidth = auraSeeAllCellWidth(maxWidth, columns).takeIf { videoHeavy }
                    // Owner 2026-12-06 (row 973): albums, singles, EPs and lists too, the square cover with the title under it.
                    val coverCellWidth = auraSeeAllCellWidth(maxWidth, columns)
                    val coverShelf = remember(title, pageItems) { auraArtistShelfKind(ArtistSection(title, pageItems, null)) }
                    LazyVerticalGrid(
                        state = lazyGridState,
                        columns = GridCells.Fixed(columns),
                        contentPadding = PaddingValues(
                            start = AuraSpacing.Gutter,
                            end = AuraSpacing.Gutter,
                            top = topPad,
                            bottom = bottomPad,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .tvFocusRestorer(),
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }, key = "aura_artist_items_header") {
                            AuraSectionGridHeader(
                                title = title.ifBlank { stringResource(R.string.albums) },
                                countLabel = "${pageItems.size}",
                                onBack = navController::navigateUp,
                            )
                        }
                        if (playlistsOnly) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "aura_artist_items_search") {
                                AuraInlineSearchField(
                                    value = playlistQuery,
                                    onValueChange = { playlistQuery = it },
                                    placeholder = stringResource(R.string.search),
                                    focusRequester = playlistSearchFocus,
                                    onSearch = { focusManager.clearFocus() },
                                )
                            }
                        }
                        items(
                            // Round 2: an Apple release built from its songs sorts by the year it carries. Owner 2026-12-16: Apple's
                            // releases in Apple's order, the rest among them by year ([ArtistExtraSources.seeAllOrder]).
                            items = pageItems
                                .filter { !playlistsOnly || foldedQuery.isEmpty() ||
                                    iad1tya.echo.music.ui.screens.artist.ArtistDiscography.fold(it.title).contains(foldedQuery) }
                                .let { ArtistExtraSources.seeAllOrder(it, viewModel.appleOrder) },
                            key = { it.id },
                        ) { item ->
                            AuraYtPosterGridItem(
                                item = item,
                                isPlaying = isPlaying,
                                mediaMetadataId = mediaMetadata?.id,
                                mediaAlbumId = mediaMetadata?.album?.id,
                                onClick = {
                                    ActionLog.tap(ActionId.ARTITEMS_ITEM)
                                    // An Apple release built from its songs opens its list, without playing.
                                    if (!auraArtistOpenThisIs(navController, ArtistSectionBuffer.liveAlbumsArtistId ?: "aura", item)) when (item) {
                                        is SongItem -> playSongFromPage(item)
                                        is AlbumItem -> navController.navigateOnce("album/${item.id}")
                                        is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                                        is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
                                    }
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ARTITEMS_ITEM_MENU)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (!ArtistLists.isListTile(item)) menuState.show {
                                        when (item) {
                                            is SongItem -> YouTubeSongMenu(
                                                song = item,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                            )
                                            is AlbumItem -> YouTubeAlbumMenu(
                                                albumItem = item,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                            )
                                            is ArtistItem -> YouTubeArtistMenu(
                                                artist = item,
                                                onDismiss = menuState::dismiss,
                                            )
                                            is PlaylistItem -> YouTubePlaylistMenu(
                                                playlist = item,
                                                coroutineScope = coroutineScope,
                                                onDismiss = menuState::dismiss,
                                            )
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .animateItem()
                                    .tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
                                videoCellWidth = videoCellWidth,
                                coverCellWidth = coverCellWidth,
                                coverShelf = coverShelf,
                            )
                        }
                        if (itemsPage?.continuation != null) {
                            item(key = "loading", contentType = "loading") {
                                Box(Modifier.height(72.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * A song of an artist's «ver todos» list from [song] on: the page's playable songs (a missing row of a list is left out), or the
 * song's own radio when the page holds none. Shared by the Aura page and the TV one (ui/tv).
 */
internal fun auraArtistItemsPlayFrom(playerConnection: PlayerConnection, title: String, pageItems: List<YTItem>, song: SongItem, sourceRoute: String?) {
    val pageSongs = pageItems.filterIsInstance<SongItem>().filterNot { ArtistListResolver.isMissingRow(it) }
    if (pageSongs.isEmpty()) {
        playerConnection.playQueue(
            YouTubeQueue(
                song.endpoint ?: WatchEndpoint(videoId = song.id),
                song.toMediaMetadata(),
            ),
        )
    } else {
        playerConnection.playQueue(
            ListQueue(
                title = title,
                items = pageSongs.map { it.toMediaItem() },
                startIndex = pageSongs.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
                sourceRoute = sourceRoute,
            ),
        )
    }
}

@Composable
internal fun AuraSectionGridHeader(
    title: String,
    onBack: () -> Unit,
    countLabel: String? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AuraDetailHeader(title = title, onBack = onBack)
        if (!countLabel.isNullOrBlank()) {
            Text(
                text = countLabel,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 4.dp),
            )
        }
        Box(Modifier.height(10.dp))
    }
}

@Composable
private fun SpacerHeader() {
    Box(Modifier.height(24.dp))
}

@Composable
internal fun AuraYtPosterGridItem(
    item: YTItem,
    isPlaying: Boolean,
    mediaMetadataId: String?,
    mediaAlbumId: String?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /**
     * A grid of videos (owner 2026-12-06, row 971): the width of one cell. A song or video then takes YouTube's video card —
     * the thumbnail across the cell with rounded corners, then the title (two lines at most) and «artist • N views» UNDER it.
     * Null = the poster (albums, singles…).
     */
    videoCellWidth: Dp? = null,
    /**
     * An artist's «Ver todo» (owner 2026-12-06, row 973): the width of one cell. An album, single, EP or list then takes the
     * square cover across the cell with rounded corners, then the title and «Álbum • 2026» UNDER it; a similar artist, its
     * [AuraSimilarArtistCard] (row 974). Null = the poster.
     */
    coverCellWidth: Dp? = null,
    /**
     * Row 1002 (2.0.70-beta4, owner: «Aparece en» → «Con marco también»): the artist-page shelf the grid shows, which decides a
     * list's cover as on the page and the TV ([auraArtistShelfCover]); an album, EP or single keeps its artwork. Null = none.
     */
    coverShelf: AuraArtistShelfKind? = null,
) {
    val visual = auraTypeVisual(item)
    val subtitle = when (item) {
        is SongItem -> item.artists.joinToString { it.name }
        is AlbumItem -> listOfNotNull(visual.label, item.year?.toString()).joinToString(" · ")
        is PlaylistItem -> item.author?.name ?: visual.label
        is ArtistItem -> visual.label
    }
    val active = when (item) {
        is SongItem -> mediaMetadataId == item.id
        is AlbumItem -> mediaAlbumId == item.id
        else -> false
    }
    if (videoCellWidth != null && item is SongItem) {
        AuraCoverCard(
            title = item.title,
            subtitle = auraVideoGridSubtitle(item),
            thumbnailUrl = item.thumbnail,
            seed = item.id,
            width = videoCellWidth,
            ratio = visual.ratio,
            shape = visual.shape,
            isActive = active,
            isPlaying = isPlaying,
            onClick = onClick,
            onLongClick = onLongClick,
            explicit = item.explicit,
            modifier = modifier,
        )
        return
    }
    if (coverCellWidth != null && (item is AlbumItem || item is PlaylistItem)) {
        AuraCoverCard(
            title = item.title,
            subtitle = auraReleaseGridSubtitle(item, if (item is AlbumItem) novedadesTypeLabel(visual.kind) else visual.label),
            thumbnailUrl = item.thumbnail,
            seed = item.id,
            width = coverCellWidth,
            ratio = visual.ratio,
            shape = visual.shape,
            isActive = active,
            isPlaying = isPlaying,
            onClick = onClick,
            onLongClick = onLongClick,
            explicit = item.explicit,
            modifier = modifier,
            generated = coverShelf?.let { auraArtistShelfCover(item, it) },
        )
        return
    }
    if (coverCellWidth != null && item is ArtistItem) {
        AuraSimilarArtistCard(item = item, width = coverCellWidth, onClick = onClick, onLongClick = onLongClick, modifier = modifier)
        return
    }
    AuraPosterCard(
        title = item.title,
        subtitle = subtitle,
        thumbnailUrl = item.thumbnail,
        seed = item.id,
        ratio = visual.ratio,
        shape = visual.shape,
        isActive = active,
        isPlaying = isPlaying,
        typeIcon = visual.icon,
        typeLabel = visual.label,
        onClick = onClick,
        onLongClick = onLongClick,
        explicit = (item is AlbumItem && item.explicit) || (item is SongItem && item.explicit),
        modifier = modifier,
    )
}

/** «artist • N views» under a video of the grid: the count as YouTube wrote it, or the artist alone when it sent none. */
internal fun auraVideoGridSubtitle(item: SongItem): String =
    listOf(item.artists.joinToString { it.name }, item.viewCountText.orEmpty())
        .filter { it.isNotBlank() }
        .joinToString(" • ")

/**
 * A similar artist of the artist page (owner 2026-12-06, row 974): the photo as a big rounded square, not a circle, then the
 * name and, row 997, its monthly listeners («489 M oyentes mensuales», [rememberArtistMonthlyListeners]; never subscribers);
 * the name alone when there are none. Its carousel on the page and its «Ver todo» grid draw this same card. Row 1069 (owner,
 * beta9): [round] — the carousel of the new design's phone page — draws Apple Music's round photo with the lines centred under it.
 */
@Composable
internal fun AuraSimilarArtistCard(
    item: ArtistItem,
    width: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    round: Boolean = false,
) {
    AuraCoverCard(
        title = item.title,
        subtitle = iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item),
        thumbnailUrl = item.thumbnail,
        seed = item.id,
        width = width,
        shape = if (round) CircleShape else AuraShapes.Artwork,
        // Row 1298 second review: the photo is an origin — it grows into the artist page it opens.
        imageModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Artist, item.id),
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier,
        centerText = round,
    )
}

/**
 * The line under a release or a list of the grid (row 973): [typeLabel] and the year under an album, single or EP
 * («Álbum • 2026»); under a list, its own line (its author, else [typeLabel]) and the year a release built from its songs carries.
 */
internal fun auraReleaseGridSubtitle(item: YTItem, typeLabel: String?): String = when (item) {
    is AlbumItem -> listOfNotNull(typeLabel, item.year?.toString())
    is PlaylistItem -> listOfNotNull(
        item.author?.name?.takeIf { it.isNotBlank() } ?: typeLabel,
        ArtistExtraSources.releaseYear(item)?.toString(),
    )
    else -> emptyList()
}.filter { it.isNotBlank() }.joinToString(" • ")
