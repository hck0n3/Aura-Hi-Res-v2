package iad1tya.echo.music.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistSection
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.YouTubeSelectionSongMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.AuraArtistSectionGridLoadMore
import iad1tya.echo.music.ui.newui.AuraArtistSectionGridState
import iad1tya.echo.music.ui.newui.AuraCollectionCover
import iad1tya.echo.music.ui.newui.AuraDownloadSheet
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.auraArtistItemsPlayFrom
import iad1tya.echo.music.ui.newui.auraArtistOpenThisIs
import iad1tya.echo.music.ui.newui.auraArtistSectionPlaySong
import iad1tya.echo.music.ui.newui.auraExternalFooterOpen
import iad1tya.echo.music.ui.newui.auraArtistShelfCover
import iad1tya.echo.music.ui.newui.auraArtistShelfKind
import iad1tya.echo.music.ui.newui.auraExternalListRows
import iad1tya.echo.music.ui.newui.auraExternalListShuffle
import iad1tya.echo.music.ui.newui.auraExternalListVideosFirst
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.newui.rememberAuraSongItemsDownloadState
import iad1tya.echo.music.ui.newui.toAuraDownloadItem
import iad1tya.echo.music.ui.screens.artist.ArtistExtraSources
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.SavedExternalList
import iad1tya.echo.music.utils.SavedExternalLists
import iad1tya.echo.music.utils.SavedExternalListsStore
import iad1tya.echo.music.utils.rememberSavedExternalLists
import iad1tya.echo.music.viewmodels.ArtistItemsViewModel
import iad1tya.echo.music.viewmodels.ExternalListFooter
import iad1tya.echo.music.viewmodels.ArtistListResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An artist section's «Ver todo» on the TV (Canciones populares, Sencillos y EP, Vídeos, a «This Is» list…), owner 2026-12-05:
 * the Aura page's data ([ArtistItemsViewModel], the same rules) on the TV's pages. A list of songs is the TV album page (the left
 * column, the tracks on the right); anything else, a grid of cards. Playing, opening and the menus are the Aura page's own calls.
 */
@Composable
internal fun TvArtistItemsScreen(
    navController: NavController,
    viewModel: ArtistItemsViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val menuState = LocalMenuState.current
    val actions = rememberTvItemActions(navController)
    val memory = rememberTvFocusMemory()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    val title by viewModel.title.collectAsState()
    val itemsPage by viewModel.itemsPage.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val listCanRetry by viewModel.listCanRetry.collectAsState()
    val listUnavailable by viewModel.listUnavailable.collectAsState()
    // A list brought from another platform (its Aura page, AuraExternalListScreen.kt): while its tracks are being matched, every
    // action that takes the whole list waits, as there.
    val listFilling by viewModel.listFilling.collectAsState()
    // Its «Buscar» (the Aura page's): the field under the buttons, the rows whose title or artist hold the text; Back closes it.
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val searchField = remember { FocusRequester() }
    val searchButton = remember { FocusRequester() }
    if (searching) {
        BackHandler {
            tvRequestFocus(searchButton)
            searching = false
            query = TextFieldValue()
        }
    }
    var downloadSongs by remember { mutableStateOf<List<SongItem>?>(null) }
    // The Aura page's rule: an artist-page list searches at the front only while it is seen.
    val listVisible = rememberIsAppInForeground()
    DisposableEffect(listVisible) {
        viewModel.setListShown(listVisible)
        onDispose { viewModel.setListShown(false) }
    }
    val notRecommended by iad1tya.echo.music.dislike.NotRecommended.live.collectAsState()
    val pageItems = viewModel.shownOf(itemsPage?.items.orEmpty(), notRecommended).distinctBy { it.id }
        // Row 972: a playlist of another platform lists (and plays) its videos first, as its Aura page.
        .let { if (viewModel.isSongPlaylist) auraExternalListVideosFirst(viewModel.listKind, it) else it }
    val playableCount = pageItems.count { !(it is SongItem && ArtistListResolver.isMissingRow(it)) }
    val asSongList = viewModel.isSongPlaylist || (pageItems.firstOrNull() is SongItem &&
        pageItems.filterIsInstance<SongItem>().none { it.isVideoSong })
    val playSongFromPage: (SongItem) -> Unit = { song ->
        if (tvPicksVideo(song.isVideoSong, song.id)) {
            tvPlayVideo(scope, playerConnection, song.id) {
                auraArtistItemsPlayFrom(playerConnection, title, pageItems, song, viewModel.sourceRoute)
            }
        } else if (song.id == mediaMetadata?.id) {
            playerConnection.togglePlayPause()
        } else {
            auraArtistItemsPlayFrom(playerConnection, title, pageItems, song, viewModel.sourceRoute)
        }
    }
    val gridState = rememberLazyGridState()
    // Row 1239 (second review): also keyed on the list's size and next page — a list that fits the screen goes on after each page.
    LaunchedEffect(gridState) {
        snapshotFlow {
            Triple(gridState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }, itemsPage?.items?.size, itemsPage?.continuation)
        }.collect { (shouldLoadMore) -> if (shouldLoadMore) viewModel.loadMore() }
    }

    memory.RestoreFocus(ready = itemsPage != null || hasFailed)
    if (itemsPage == null) {
        Box(Modifier.fillMaxSize().tvGround(), contentAlignment = Alignment.Center) {
            if (hasFailed) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TvMessage(stringResource(R.string.couldnt_load_artist))
                    TvPillButton(
                        text = stringResource(R.string.retry),
                        onClick = { ActionLog.tap(ActionId.TV_COL_RETRY); viewModel.load() },
                        modifier = Modifier.focusRequester(memory.fallback),
                    )
                }
            } else {
                TvMessage(stringResource(R.string.tv_loading))
            }
        }
        return
    }

    if (asSongList) {
        val pageSongs = pageItems.filterIsInstance<SongItem>().filterNot { ArtistListResolver.isMissingRow(it) }
        val listTitle = title.ifBlank { stringResource(R.string.songs) }
        val external = viewModel.isSongPlaylist
        val ready = pageSongs.isNotEmpty() && !listFilling
        val downloadState = rememberAuraSongItemsDownloadState(if (external) pageSongs else emptyList())
        val rows = remember(pageItems, searching, query.text) {
            if (searching) auraExternalListRows(pageItems.filterIsInstance<SongItem>(), query.text) else pageItems
        }
        // The image a list of another platform was opened from (its Aura page's cover); else the first song's cover. Row 1236 (owner
        // 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada»): one cover, never a 2×2 mosaic.
        val covers = remember(pageSongs) {
            viewModel.listCover?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: pageSongs.mapNotNull { it.thumbnail }.take(1)
        }
        // X1: the foot of its Aura page (AuraExternalListScreen.kt) with the TV's cards.
        val footer = viewModel.footer
        val footerState = footer?.state?.collectAsState()?.value ?: ExternalListFooter.State()
        val footerListsTitle = stringResource(R.string.album_you_might_also_like)
        val footerArtistsTitle = stringResource(R.string.featured_artists)
        val kinds = rememberTvKinds()
        // Row 1006: a Spotify or Apple playlist can be saved to Biblioteca as a shortcut, as on the phone (AuraExternalListScreen.kt).
        val savedKey = viewModel.listKey?.takeIf { SavedExternalLists.canSave(it) }
        val savedLists by rememberSavedExternalLists()
        val savedEntry = savedKey?.let { key -> savedLists.firstOrNull { it.key == key.value } }
        val context = androidx.compose.ui.platform.LocalContext.current
        val releaseArtist = remember(pageItems, viewModel.listKind) {
            when (viewModel.listKind) {
                ArtistLists.Kind.APPLE_RELEASE, ArtistLists.Kind.SPOTIFY_RELEASE, ArtistLists.Kind.DEEZER_RELEASE -> ExternalListFooter.featuredOf(
                    pageItems.filterIsInstance<SongItem>().filterNot { ArtistListResolver.isMissingRow(it) },
                    1,
                ).firstOrNull()
                else -> null
            }
        }
        TvCollectionLayout(
            coverUrl = covers.firstOrNull(),
            seed = listTitle,
            title = listTitle,
            artistName = releaseArtist?.title,
            artistAvatar = null,
            onArtistClick = releaseArtist?.let { artist -> { ActionLog.tap(ActionId.TV_COL_ARTIST); navController.navigateOnce("artist/${artist.id}") } },
            meta = pluralStringResource(R.plurals.n_song, playableCount, playableCount),
            // Where a list of another platform comes from, as its Aura page says it.
            metaNote = when (viewModel.listKind) {
                ArtistLists.Kind.SPOTIFY_PLAYLIST, ArtistLists.Kind.SPOTIFY_RELEASE -> stringResource(R.string.artist_bio_source_spotify)
                ArtistLists.Kind.APPLE_PLAYLIST, ArtistLists.Kind.APPLE_RELEASE -> stringResource(R.string.album_description_source_apple)
                ArtistLists.Kind.DEEZER_RELEASE -> stringResource(R.string.artist_bio_source_deezer)
                else -> null
            },
            backdropUrl = covers.firstOrNull(),
            memory = memory,
            onNearEnd = { if (viewModel.itemsPage.value?.continuation != null) viewModel.loadMore() },
            cover = { size ->
                Box(Modifier.size(size).clip(TvShapes.Card)) { AuraCollectionCover(covers, size, listTitle) }
            },
            actions = {
                TvPlayButton(
                    playing = false,
                    contentDescription = stringResource(R.string.play),
                    playIcon = AuraIcons.Play,
                    pauseIcon = AuraIcons.Pause,
                    enabled = ready,
                    modifier = Modifier.focusRequester(memory.fallback),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_PLAY)
                        pageSongs.firstOrNull()?.let { auraArtistItemsPlayFrom(playerConnection, title, pageItems, it, viewModel.sourceRoute) }
                    },
                )
                TvCircleButton(
                    icon = AuraIcons.Queue,
                    contentDescription = stringResource(R.string.add_to_queue),
                    enabled = ready,
                    onClick = { ActionLog.tap(ActionId.TV_COL_QUEUE); playerConnection.addToQueue(pageSongs.map { it.toMediaItem() }) },
                )
                if (external) {
                    // Only the list's own name and cover: never «Canciones» nor a song's cover (no name yet: no «Guardar»).
                    if (savedEntry != null || (savedKey != null && title.isNotBlank())) {
                        TvCircleButton(
                            icon = if (savedEntry != null) AuraIcons.HeartFilled else AuraIcons.Heart,
                            contentDescription = stringResource(if (savedEntry != null) R.string.saved else R.string.save),
                            onClick = {
                                ActionLog.tap(ActionId.ARTITEMS_LIST_SAVE)
                                savedKey?.let { key ->
                                    SavedExternalListsStore.toggle(
                                        context,
                                        savedEntry ?: SavedExternalList(key.value, title, viewModel.listCover, System.currentTimeMillis()),
                                    )
                                }
                            },
                        )
                    }
                    TvCircleButton(
                        icon = AuraIcons.Shuffle,
                        contentDescription = stringResource(R.string.shuffle),
                        enabled = ready,
                        onClick = { ActionLog.tap(ActionId.TV_COL_SHUFFLE); auraExternalListShuffle(playerConnection, title, pageSongs, viewModel.sourceRoute) },
                    )
                    TvCircleButton(
                        icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                        contentDescription = stringResource(R.string.download_or_export_title),
                        enabled = ready,
                        onClick = { ActionLog.tap(ActionId.TV_COL_DOWNLOAD); downloadSongs = pageSongs },
                    )
                    TvCircleButton(
                        icon = AuraIcons.Search,
                        contentDescription = stringResource(R.string.search),
                        active = searching,
                        modifier = Modifier.focusRequester(searchButton),
                        onClick = {
                            ActionLog.tap(ActionId.TV_COL_SEARCH)
                            searching = true
                            scope.launch {
                                repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
                                    if (tvRequestFocus(searchField)) return@launch
                                    delay(50)
                                }
                            }
                        },
                    )
                    TvCircleButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.more_options),
                        enabled = ready,
                        onClick = {
                            ActionLog.tap(ActionId.TV_COL_MENU)
                            menuState.show {
                                YouTubeSelectionSongMenu(songSelection = pageSongs, onDismiss = menuState::dismiss, clearAction = {})
                            }
                        },
                    )
                    if (searching) {
                        TvSearchField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = stringResource(R.string.search),
                            onSubmit = { keyboard?.hide() },
                            modifier = Modifier.fillMaxWidth().focusRequester(searchField),
                        )
                    }
                }
            },
            content = {
                if (searching && query.text.isNotEmpty() && rows.isEmpty()) {
                    item(key = "tv_list_no_results") { TvMessage(stringResource(R.string.no_results_found)) }
                }
                itemsIndexed(rows, key = { _, item -> item.id }) { _, item ->
                    val song = item as? SongItem ?: return@itemsIndexed
                    // Owner 2026-12-03: a track of the list that is not on YouTube Music keeps its place, dimmed and inert.
                    val missing = ArtistListResolver.isMissingRow(song)
                    TvTrackRow(
                        title = song.title,
                        subtitle = if (missing) {
                            (song.artists.map { it.name } + stringResource(R.string.external_link_not_found))
                                .filter { it.isNotBlank() }
                                .joinToString(" · ")
                        } else {
                            song.artists.joinToString { it.name }
                        },
                        thumbnailUrl = if (missing) null else song.thumbnail,
                        seed = song.id,
                        saved = false,
                        active = song.id == mediaMetadata?.id,
                        enabled = !missing,
                        video = song.isVideoSong,
                        explicit = song.explicit,
                        modifier = Modifier.tvRemembered(memory, song.id),
                        onClick = {
                            ActionLog.tap(ActionId.TV_COL_SONG)
                            memory.key = song.id
                            playSongFromPage(song)
                        },
                        onLongClick = {
                            ActionLog.tap(ActionId.TV_COL_SONG_MENU)
                            memory.key = song.id
                            menuState.show { YouTubeSongMenu(song = song, navController = navController, onDismiss = menuState::dismiss) }
                        },
                    )
                }
                if (listCanRetry && itemsPage?.continuation == null) {
                    item(key = "tv_list_retry") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth().padding(top = TvSpacing.ShelfGap),
                        ) {
                            if (listUnavailable > 0) {
                                TvMessage(pluralStringResource(R.plurals.n_songs_unavailable, listUnavailable, listUnavailable))
                            }
                            TvPillButton(
                                text = stringResource(R.string.retry),
                                onClick = { ActionLog.tap(ActionId.TV_COL_RETRY); viewModel.retryList() },
                            )
                        }
                    }
                }
                if (footer != null && !searching && itemsPage?.continuation == null) {
                    item(key = "tv_list_footer") { LaunchedEffect(pageSongs) { footer.load(pageSongs) } }
                    tvExternalFooterShelf("tv_list_footer_lists", footerListsTitle, footerState.ownLists + footerState.otherLists, kinds, memory) {
                        ActionLog.tap(ActionId.TV_COL_RELATED)
                        auraExternalFooterOpen(navController, footer, it)
                    }
                    tvExternalFooterShelf(
                        "tv_list_footer_artists",
                        footerArtistsTitle,
                        footerState.artists,
                        kinds,
                        memory,
                        onLongClick = { ActionLog.tap(ActionId.TV_COL_RELATED_MENU); actions.menuYt(it) },
                    ) {
                        ActionLog.tap(ActionId.TV_COL_RELATED)
                        actions.openYt(it)
                    }
                }
            },
        )
        // «Descargar o exportar»: the Aura page's sheet, with its found songs.
        downloadSongs?.let { chosen ->
            val downloadItems = remember(chosen) { chosen.map { it.toAuraDownloadItem() } }
            AuraDownloadSheet(songs = downloadItems, title = listTitle, offlineState = downloadState, onDismiss = { downloadSongs = null })
        }
        return
    }

    TvArtistGrid(
        title = title.ifBlank { stringResource(R.string.albums) },
        countLabel = "${pageItems.size}",
        // Round 2: an Apple release built from its songs sorts by the year it carries (the Aura grid's order, Apple's first: owner 2026-12-16).
        cards = ArtistExtraSources.seeAllOrder(pageItems, viewModel.appleOrder),
        hasMore = itemsPage?.continuation != null,
        emptyText = null,
        gridState = gridState,
        memory = memory,
        mediaId = mediaMetadata?.id,
        mediaAlbumId = mediaMetadata?.album?.id,
        onClick = { item ->
            ActionLog.tap(ActionId.TV_ART_ALL_ITEM)
            // An Apple release built from its songs opens its list, without playing.
            if (!auraArtistOpenThisIs(navController, ArtistSectionBuffer.liveAlbumsArtistId ?: "aura", item)) when (item) {
                is SongItem -> playSongFromPage(item)
                is AlbumItem -> navController.navigateOnce("album/${item.id}")
                is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
            }
        },
        onLongClick = { item ->
            ActionLog.tap(ActionId.TV_ART_ALL_ITEM_MENU)
            if (!ArtistLists.isListTile(item)) actions.menuYt(item)
        },
    )
}

/**
 * A section's «Ver todo» without a YouTube list (the shelf's loaded items, or the artist's music videos) on the TV: the Aura grid's
 * data ([AuraArtistSectionGridState], kept per back-stack entry) in a grid of cards; its next pages and the songs' playback are the
 * Aura grid's own calls.
 */
@Composable
internal fun TvArtistSectionGridScreen(navController: NavController) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val scope = rememberCoroutineScope()
    val actions = rememberTvItemActions(navController)
    val memory = rememberTvFocusMemory()
    val section = viewModel { AuraArtistSectionGridState() }
    val items by section.items
    val continuation by section.continuation
    val gridState = rememberLazyGridState()
    AuraArtistSectionGridLoadMore(gridState, section)
    memory.RestoreFocus(ready = true)

    TvArtistGrid(
        title = section.title.ifBlank { stringResource(R.string.albums) },
        countLabel = items.size.takeIf { it > 0 }?.toString(),
        cards = items.distinctBy { it.id },
        hasMore = continuation != null,
        emptyText = stringResource(R.string.library_album_empty),
        gridState = gridState,
        memory = memory,
        mediaId = mediaMetadata?.id,
        mediaAlbumId = mediaMetadata?.album?.id,
        onClick = { item ->
            ActionLog.tap(ActionId.TV_ART_ALL_ITEM)
            // Owner 2026-12-26: a videos section goes on with its other videos. A list of the artist page (Spotify's or Apple's) opens its
            // list, without playing.
            if (item is SongItem && ArtistMusicVideos.isVideosShelf(section.title, items)) {
                tvPlayArtistVideo(scope, playerConnection, section.title, items, null, section.musicVideos, item)
            } else if (!auraArtistOpenThisIs(navController, ArtistSectionBuffer.liveAlbumsArtistId ?: "aura", item)) when (item) {
                is SongItem -> auraArtistSectionPlaySong(scope, playerConnection, section.musicVideos, item, TvPlayerOpen::request)
                is AlbumItem -> navController.navigateOnce("album/${item.id}")
                is ArtistItem -> navController.navigateOnce("artist/${item.id}")
                is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
            }
        },
        onLongClick = { item ->
            ActionLog.tap(ActionId.TV_ART_ALL_ITEM_MENU)
            if (!ArtistLists.isListTile(item)) actions.menuYt(item)
        },
    )
}

/**
 * The TV's «Ver todo» grid: the section's title and its count (as the Aura page shows them) over the cards of «Tu biblioteca»'s
 * grid. A "loading" cell at the end while there is a next page: when it shows, the screen loads it (the Aura grids' trigger).
 */
@Composable
private fun TvArtistGrid(
    title: String,
    countLabel: String?,
    cards: List<YTItem>,
    hasMore: Boolean,
    emptyText: String?,
    gridState: LazyGridState,
    memory: TvFocusMemory,
    mediaId: String?,
    mediaAlbumId: String?,
    onClick: (YTItem) -> Unit,
    onLongClick: (YTItem) -> Unit,
) {
    val kinds = rememberTvKinds()
    // Registry 979: a shelf's «Ver todo» draws its lists as the shelf does (TvArtistScreen).
    val coverShelf = remember(title, cards) { auraArtistShelfKind(ArtistSection(title, cards, null)) }
    TvGridPage(title = title, countLabel = countLabel, gridState = gridState, memory = memory) {
        items(cards, key = { it.id }) { yt ->
            TvCard(
                tile = yt.toTvTile(kinds).copy(generated = auraArtistShelfCover(yt, coverShelf)),
                memory = memory,
                active = yt.id == mediaId || yt.id == mediaAlbumId,
                onClick = { onClick(yt) },
                onLongClick = { onLongClick(yt) },
            )
        }
        if (cards.isEmpty() && emptyText != null) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { TvMessage(emptyText) }
        }
        if (hasMore) {
            item(key = "loading", span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.height(72.dp)) }
        }
    }
}

/**
 * A TV page that is a grid of cards (an artist's «Ver todo», «Álbumes favoritos»): [title] and its [countLabel] over the grid, on
 * the ground washed with the colour of what is playing (a page without a cover of its own, as «Tu biblioteca» of the 2.0.70-beta1).
 */
@Composable
internal fun TvGridPage(
    title: String,
    countLabel: String?,
    gridState: LazyGridState,
    memory: TvFocusMemory,
    content: LazyGridScope.() -> Unit,
) {
    val wash = rememberTvPlayingTint()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .tvCoverWash(wash),
    ) {
        Text(
            text = title,
            style = TvType.Title,
            color = TvColors.OnGround,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp),
        )
        if (!countLabel.isNullOrBlank()) {
            Text(
                text = countLabel,
                style = TvType.Body,
                color = TvColors.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = TvSpacing.Edge),
            )
        }
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(TvCardWidth + TvSpacing.CardGap),
            contentPadding = PaddingValues(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 16.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.ShelfGap),
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(memory.fallback)
                .focusRestorer(),
            content = content,
        )
    }
}

/** X1: one shelf of the foot of a list of another platform — the TV's related shelf (TvCollectionScreens.kt), with its own taps. */
private fun LazyListScope.tvExternalFooterShelf(
    key: String,
    title: String,
    list: List<YTItem>,
    kinds: TvKinds,
    memory: TvFocusMemory,
    onLongClick: ((YTItem) -> Unit)? = null,
    onClick: (YTItem) -> Unit,
) {
    if (list.isEmpty()) return
    item(key = key) {
        Column(Modifier.padding(top = TvSpacing.ShelfGap)) {
            Text(title, style = TvType.Shelf, color = TvColors.OnGround, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 10.dp, bottom = 8.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                itemsIndexed(list.distinctBy { it.id }, key = { _, yt -> yt.id }) { _, yt ->
                    TvCard(
                        tile = yt.toTvTile(kinds),
                        memory = memory,
                        onClick = { onClick(yt) },
                        onLongClick = onLongClick?.let { longClick -> { longClick(yt) } },
                    )
                }
            }
        }
    }
}
