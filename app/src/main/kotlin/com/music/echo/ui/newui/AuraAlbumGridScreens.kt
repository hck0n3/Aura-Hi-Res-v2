package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistGuestBacklog
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.ui.screens.artist.loadArtistVideoSearchContinuation
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.ArtistReleaseBuilds
import iad1tya.echo.music.viewmodels.FavoriteAlbumsViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.CoroutineScope

/**
 * Favorite / saved albums — Aura poster grid (title on art, no Material TopAppBar clip).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraFavoriteAlbumsScreen(
    navController: NavController,
    viewModel: FavoriteAlbumsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val gridState = rememberLazyGridState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { gridState.isScrollInProgress }
    val isTvOrCar = rememberIsTvOrCar()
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
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Row 1133: on a wide pane of the new design, the sizing rule's columns (AuraWideSizing.kt); a phone keeps its two.
            val columns = auraWideGridColumns(auraWideSizingPaneDp(), AuraWideItem.Cover) ?: auraSeeAllColumns(maxWidth)
            LazyVerticalGrid(
                state = gridState,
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
                item(span = { GridItemSpan(maxLineSpan) }, key = "aura_fav_albums_header") {
                    AuraSectionGridHeader(
                        title = stringResource(R.string.favorite_albums),
                        countLabel = pluralStringResource(R.plurals.n_album, albums.size, albums.size),
                        onBack = navController::navigateUp,
                    )
                }

                if (albums.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "aura_fav_albums_empty") {
                        AuraEmpty(
                            text = stringResource(R.string.library_album_empty),
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                items(
                    items = albums.distinctBy { it.id },
                    key = { it.id },
                ) { album ->
                    AuraPosterCard(
                        title = album.album.title,
                        subtitle = album.artists.joinToString { it.name }
                            .takeIf { it.isNotBlank() },
                        thumbnailUrl = album.album.thumbnailUrl,
                        seed = album.id,
                        shape = AuraShapes.Artwork,
                        isActive = album.id == mediaMetadata?.album?.id,
                        isPlaying = isPlaying,
                        typeIcon = AuraIcons.Album,
                        explicit = album.album.explicit,
                        onClick = { ActionLog.tap(ActionId.ALBGRID_ALBUM); navController.navigateOnce("album/${album.id}") },
                        onLongClick = {
                            ActionLog.tap(ActionId.ALBGRID_ALBUM_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                AlbumMenu(
                                    originalAlbum = album,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                        modifier = Modifier
                            .animateItem()
                            .tvFocusable(isTvOrCar, AuraShapes.Highlight, scaleFocused = 1f),
                    )
                }
            }
        }
    }
}

/** What [AuraArtistSectionGridScreen] shows, taken from [ArtistSectionBuffer] once per back-stack entry. */
internal class AuraArtistSectionGridState : ViewModel() {
    val title: String = ArtistSectionBuffer.title
    val items = mutableStateOf(ArtistSectionBuffer.items)
    val continuation = mutableStateOf(ArtistSectionBuffer.continuation)
    val artistNameFilter: String? = ArtistSectionBuffer.artistNameFilter

    // Row 1221 (fifth review): the channel ids that go with [artistNameFilter], kept with it — the buffer's are the last list opened's.
    val artistIdsFilter: Set<String> = ArtistSectionBuffer.artistIdsFilter
    val musicVideos: Boolean = ArtistSectionBuffer.musicVideos

    // Row 1239 (review): an artist page's «Aparece en» grid that goes on with the records the page left unmatched ([ArtistGuestBacklog]).
    // Row 1288: also one that goes on with the records it builds from their songs ([iad1tya.echo.music.viewmodels.ArtistReleaseBuilds]).
    val guestArtistId: String? = ArtistSectionBuffer.liveAlbumsArtistId.takeIf {
        ArtistSectionBuffer.continuation == ArtistGuestBacklog.MORE || ArtistSectionBuffer.continuation == ArtistReleaseBuilds.MORE
    }

    // Row 1239 (fourth review): what that grid adds is only what the page's guest-shelf rule admits. Fifth review: the page's shelves as
    // drawn, the rule read when a page is loaded ([iad1tya.echo.music.viewmodels.ArtistViewModel.guestRuleOf]: with its latest releases).
    val guestSections: List<ArtistSection>? = ArtistSectionBuffer.guestSections
}

/**
 * Artist section "ver todos" without moreEndpoint — same premium posters as [AuraArtistItemsScreen].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AuraArtistSectionGridScreen(
    navController: NavController,
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val coroutineScope = rememberCoroutineScope()
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val isTvOrCar = rememberIsTvOrCar()
    // The buffer is one for the whole app: a later «ver todo» overwrites it. This entry keeps its own copy, so Back to it shows
    // the section (and the pages loaded) it had, not the last one opened.
    val section = viewModel { AuraArtistSectionGridState() }
    val title = section.title
    val items by section.items
    val continuation by section.continuation
    val gridState = rememberLazyGridState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { gridState.isScrollInProgress }
    val bottomPad = LocalPlayerAwareWindowInsets.current
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding() + 24.dp
    val topPad = auraStatusBarPadding() + 8.dp
    val videoHeavy = items.any { it is SongItem && it.isVideoSong }

    AuraArtistSectionGridLoadMore(gridState, section)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 0.42f),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // Row 1133: on a wide pane of the new design, the sizing rule's columns (AuraWideSizing.kt); a phone keeps its two.
            val columns = auraWideGridColumns(auraWideSizingPaneDp(), if (videoHeavy) AuraWideItem.Video else AuraWideItem.Cover) ?: auraSeeAllColumns(maxWidth)
            // Owner 2026-12-06 (row 971): a grid of videos draws YouTube's video card in each cell.
            val videoCellWidth = auraSeeAllCellWidth(maxWidth, columns).takeIf { videoHeavy }
            // Owner 2026-12-06 (row 973): albums, singles, EPs and lists too, the square cover with the title under it.
            val coverCellWidth = auraSeeAllCellWidth(maxWidth, columns)
            val coverShelf = remember(title, items) { auraArtistShelfKind(ArtistSection(title, items, null)) }
            LazyVerticalGrid(
                state = gridState,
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
                item(span = { GridItemSpan(maxLineSpan) }, key = "aura_artist_section_header") {
                    AuraSectionGridHeader(
                        title = title.ifBlank { stringResource(R.string.albums) },
                        countLabel = items.size.takeIf { it > 0 }?.toString(),
                        onBack = navController::navigateUp,
                    )
                }

                if (items.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "aura_artist_section_empty") {
                        AuraEmpty(
                            text = stringResource(R.string.library_album_empty),
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                items(
                    items = items.distinctBy { it.id },
                    key = { it.id },
                ) { item ->
                    when (item) {
                        is AlbumItem, is SongItem, is ArtistItem, is PlaylistItem -> {
                            AuraYtPosterGridItem(
                                item = item,
                                isPlaying = isPlaying,
                                mediaMetadataId = mediaMetadata?.id,
                                mediaAlbumId = mediaMetadata?.album?.id,
                                onClick = {
                                    ActionLog.tap(ActionId.ALBGRID_SECTION_ITEM)
                                    // A list of the artist page (Spotify's or Apple's) opens its list, without playing.
                                    if (!auraArtistOpenThisIs(navController, ArtistSectionBuffer.liveAlbumsArtistId ?: "aura", item)) when (item) {
                                        is SongItem -> auraArtistSectionPlaySong(coroutineScope, playerConnection, section.musicVideos, item)
                                        is AlbumItem -> navController.navigateOnce("album/${item.id}")
                                        is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                                        is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
                                    }
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ALBGRID_SECTION_ITEM_MENU)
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
                    }
                }
                if (continuation != null) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                        Box(Modifier.height(72.dp))
                    }
                }
            }
        }
    }
}

/**
 * The section grid's next pages: once its "loading" cell is on screen, the artist's video search goes on, kept in this back-stack
 * entry ([section]) and in the buffer. Shared by the Aura grid and the TV one (ui/tv).
 */
@Composable
internal fun AuraArtistSectionGridLoadMore(gridState: LazyGridState, section: AuraArtistSectionGridState) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val hideExplicit by rememberPreference(HideExplicitKey, false)
    var items by section.items
    var continuation by section.continuation
    val artistNameFilter = section.artistNameFilter
    var loadingMore by remember { mutableStateOf(false) }

    LaunchedEffect(gridState) {
        snapshotFlow {
            val nearEnd = gridState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
            // Row 1239 (fifth review): an «Aparece en» grid keyed on its size too — one whose end stays in sight after a page that added
            // something (TV, a grid that fits the screen) asks for the next one.
            Triple(nearEnd, continuation, loadingMore) to (if (section.guestArtistId != null) items.size else 0)
        }.collect { (key, _) ->
            val (shouldLoadMore, token, busy) = key
            if (!shouldLoadMore || token == null || busy) return@collect
            // Row 1239 (review): the «Aparece en» grid's next records, a page at a time (not bound by the video search's cap).
            if (token == ArtistGuestBacklog.MORE) {
                loadingMore = true
                try {
                    val page = section.guestArtistId?.let { ArtistGuestBacklog.next(it) }
                    // Fifth review: a page whose finds the rule turns away (or the grid has) adds nothing — the next one, with the
                    // batches left ([ArtistGuestBacklog.goOn]); after them with nothing new, the grid stops (its next opening goes on).
                    val id = section.guestArtistId
                    val rule = id?.let { section.guestSections?.let { drawn -> iad1tya.echo.music.viewmodels.ArtistViewModel.guestRuleOf(id, drawn) } }
                    val (merged, more) = if (id != null && page != null) {
                        ArtistGuestBacklog.goOn(
                            id, page, items,
                            admits = { !(hideExplicit && it.explicit) && rule?.admits(it) != false },
                            add = ArtistExtraSources::withAdditions,
                        )
                    } else {
                        items to false
                    }
                    // Row 1288: once its records' backlog is over, the records answered «none», built from their songs.
                    val next = if (more) ArtistGuestBacklog.MORE else id?.takeUnless(ArtistGuestBacklog::hasMore)?.let { artist ->
                        iad1tya.echo.music.viewmodels.ArtistViewModel.offerGuestBuilds(artist)
                        ArtistReleaseBuilds.MORE.takeIf { ArtistReleaseBuilds.hasMore(ArtistReleaseBuilds.guestList(artist)) }
                    }
                    items = merged
                    continuation = next
                    if (ArtistSectionBuffer.continuation == ArtistGuestBacklog.MORE) {
                        ArtistSectionBuffer.items = merged
                        ArtistSectionBuffer.continuation = next
                    }
                } finally {
                    loadingMore = false
                }
                return@collect
            }
            // Row 1288: the records answered «none», built from their songs a page at a time, as the records above.
            if (token == ArtistReleaseBuilds.MORE) {
                loadingMore = true
                try {
                    val id = section.guestArtistId
                    val rule = id?.let { section.guestSections?.let { drawn -> iad1tya.echo.music.viewmodels.ArtistViewModel.guestRuleOf(id, drawn) } }
                    var merged = items
                    var more = false
                    if (id != null) {
                        var batches = 0
                        while (batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES) {
                            val page = iad1tya.echo.music.viewmodels.ArtistViewModel.nextBuilds(
                                context, id, ArtistReleaseBuilds.guestList(id), ArtistGuestBacklog.MAX_EMPTY_BATCHES - batches,
                            )
                            batches += page.batches
                            val before = merged.size
                            merged = ArtistExtraSources.withAdditions(merged, page.found.filter { rule?.admits(it) != false })
                            more = page.more && (merged.size > before || batches < ArtistGuestBacklog.MAX_EMPTY_BATCHES)
                            if (merged.size > before || !page.more) break
                        }
                    }
                    val next = ArtistReleaseBuilds.MORE.takeIf { more }
                    items = merged
                    continuation = next
                    if (ArtistSectionBuffer.continuation == ArtistReleaseBuilds.MORE) {
                        ArtistSectionBuffer.items = merged
                        ArtistSectionBuffer.continuation = next
                    }
                } finally {
                    loadingMore = false
                }
                return@collect
            }
            if (items.size >= ArtistSectionBuffer.MAX_SEARCH_ITEMS) return@collect
            loadingMore = true
            try {
                val (merged, next) = loadArtistVideoSearchContinuation(
                    currentItems = items,
                    continuation = token,
                    artistNameFilter = artistNameFilter,
                    artistIds = section.artistIdsFilter,
                    hideExplicit = hideExplicit,
                )
                items = merged
                ArtistSectionBuffer.items = merged
                continuation = next
                ArtistSectionBuffer.continuation = next
            } finally {
                loadingMore = false
            }
        }
    }
}

/** A song of the section grid plays its radio. Shared by the Aura grid and the TV one (ui/tv). */
internal fun auraArtistSectionPlaySong(
    scope: CoroutineScope,
    playerConnection: PlayerConnection,
    musicVideos: Boolean,
    item: SongItem,
    openPlayer: (() -> Unit)? = null,
) {
    val play = {
        playerConnection.playQueue(
            YouTubeQueue(
                item.endpoint ?: WatchEndpoint(videoId = item.id),
                item.toMediaMetadata(),
            ),
        )
    }
    // Owner-approved «Videos musicales»: a music video plays in video mode.
    if (musicVideos) playArtistMusicVideo(scope, playerConnection, item.id, openPlayer, play) else play()
}
