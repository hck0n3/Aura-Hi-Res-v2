package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.menu.YouTubeSelectionSongMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.ui.screens.playlist.FeaturedArtistsSection
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.SavedExternalList
import iad1tya.echo.music.utils.SavedExternalLists
import iad1tya.echo.music.utils.SavedExternalListsStore
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberSavedExternalLists
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.viewmodels.ArtistItemsViewModel
import iad1tya.echo.music.viewmodels.ArtistListResolver
import iad1tya.echo.music.viewmodels.ExternalListFooter
import iad1tya.echo.music.ui.component.rememberHeardSongIds

/**
 * Owner 2026-12-05: a list Aura brings from another platform (an artist-page list, [ArtistLists.Key]) opens on the playlist
 * page — cover, title, buttons and track rows — instead of a plain list. Presentation only: the rows, their order, the
 * filling in and the retries are [ArtistItemsViewModel]'s. Opening never plays, and a track that was not found is never
 * played, shuffled, downloaded or counted.
 */
@Composable
internal fun AuraExternalListScreen(
    navController: NavController,
    viewModel: ArtistItemsViewModel,
) {
    // Row 1080 (owner 2026-12-12, «las portadas de las playlist… tienen que salir con el mismo estilo de las portadas de los
    // álbumes», «Todas las listas»), reversing row 1044 here: the new design draws this page as the album's release page
    // (row 1030, LocalAuraBitChordRelease) — the framed, centred sleeve, never the full-screen cover.
    if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAuraBitChordRelease provides true) {
            AuraExternalListScreen(navController, viewModel)
        }
        return
    }
    val bitChordRelease = LocalAuraBitChordRelease.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val isTvOrCar = rememberIsTvOrCar()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val title by viewModel.title.collectAsState()
    val itemsPage by viewModel.itemsPage.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    val listCanRetry by viewModel.listCanRetry.collectAsState()
    val listUnavailable by viewModel.listUnavailable.collectAsState()
    val listFilling by viewModel.listFilling.collectAsState()
    val footer = viewModel.footer
    val footerState = footer?.state?.collectAsState()?.value ?: ExternalListFooter.State()
    // Between this destination's ON_START and ON_STOP: the list searches at the front only while it is seen.
    val listVisible = rememberIsAppInForeground()
    DisposableEffect(listVisible) {
        viewModel.setListShown(listVisible)
        onDispose { viewModel.setListShown(false) }
    }

    // Row 1095: the header (the name and cover its opener gave) shows at once, before the first track is matched; the rows fill in under it.
    val page = itemsPage ?: iad1tya.echo.music.models.ItemsPage(items = emptyList(), continuation = "")
        .takeIf { viewModel.listKey != null && !hasFailed }
    val rows = remember(page) {
        page?.items.orEmpty().filterIsInstance<SongItem>().distinctBy { it.id }
            .let { auraExternalListVideosFirst(viewModel.listKind, it) }
    }
    // What every action works on: a track still looked for ([ArtistListResolver.isMissingRow]) is not a song.
    val songs = remember(rows) { rows.filterNot { ArtistListResolver.isMissingRow(it) } }
    val heardIds = rememberHeardSongIds(songs.map { it.id })
    // Row 1205 (review 2): at screen level, not in the foot's list item: the item leaves composition when scrolled away and would
    // come back with no page, its shelf popping in above «Seguir escuchando» again.
    // Review 3: only once the list is whole (its foot shows only then): while a Spotify or Apple list fills, its rows arrive one at a
    // time and each would walk the whole list again.
    val footerPage = rememberFooterPage<SongItem>(if (bitChordRelease && page != null && page.continuation == null) songs else emptyList()) {
        it.asFooterSong()
    }

    val lazyListState = rememberLazyListState()
    // Row 876: in two columns the header has a list of its own.
    val headerListState = rememberLazyListState()
    // Opens on the cover, never scrolled past it (see AuraOpenAtTop).
    AuraOpenAtTop(lazyListState)
    // Registry row 196: freeze the shell chrome's haze sampling while the list is mid-gesture/fling.
    ScrollStateBusReporter { lazyListState.isScrollInProgress }
    LaunchedEffect(lazyListState) {
        snapshotFlow {
            lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "loading" }
        }.collect { shouldLoadMore ->
            if (shouldLoadMore) viewModel.loadMore()
        }
    }

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    // Row 1030: on the release page the field is a list item and focuses itself once attached (searchFocusPending).
    var searchFocusPending by remember { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        if (isSearching && !bitChordRelease) focusRequester.requestFocus()
        searchFocusPending = isSearching && bitChordRelease
    }
    if (isSearching) {
        BackHandler {
            isSearching = false
            query = ""
        }
    }
    val shownRows = remember(rows, query) { auraExternalListRows(rows, query) }

    val downloadState = rememberAuraSongItemsDownloadState(songs)

    // Wide pane only: genre column. The genre is the ARTIST's (on-device GenreCache), never guessed.
    val trackGenres = rememberAuraTrackGenres(
        remember(songs) { songs.mapNotNull { it.artists.firstOrNull()?.name } },
    )
    val showGenreColumn = remember(trackGenres, shownRows) {
        trackGenres.anyKnown(shownRows) { song -> song.artists.map { it.name } }
    }
    val artworkSlot = rememberAuraAppleArtworkSlot(remember(shownRows) { shownRows.any { it.isVideoSong } })

    // Fila 360: this screen wears ITS cover's colours (the one its opener gave, else its first song's) while it is shown.
    val screenCover = viewModel.listCover ?: songs.firstOrNull()?.thumbnail?.takeIf { it.isNotBlank() }
    AuraCoverFocusEffect(screenCover)
    val bloom = rememberAuraBloomForCover(screenCover, mediaMetadata?.id)
    val headerWidth = rememberAuraDetailHeaderWidth()?.takeIf { page != null && !isSearching }
    val heroListState = if (headerWidth != null) headerListState else lazyListState
    // Row 1064: BitChord's top blur stays over the list while it scrolls; not while the inline search field holds the top.
    val topFadeOn = !bitChordRelease && auraDetailTopFadeOn() && page != null && !isSearching
    val fadeHaze = if (bitChordRelease || topFadeOn) rememberAuraTopFadeHazeState(phoneDetail = topFadeOn || bitChordRelease && auraDetailTopFadeOn()) else null
    // The release page's download button is in the top bar, so its sheet lives here (the header may be scrolled away).
    var releaseSheetSongs by remember { mutableStateOf<List<SongItem>?>(null) }
    if (bitChordRelease) {
        // BitChord brings the opened field up under the top bar (its SEARCH_ITEM_INDEX, offset by topBarContentPadding).
        val topPadPx = with(androidx.compose.ui.platform.LocalDensity.current) { auraTopBarContentPadding().roundToPx() }
        LaunchedEffect(isSearching) {
            if (isSearching && page != null) lazyListState.animateScrollToItem(if (headerWidth == null) 1 else 0, -topPadPx)
        }
    }

    val shownTitle = title.ifBlank { stringResource(R.string.songs) }
    // Row 1006 (owner 2026-12-07): a Spotify or Apple playlist can be saved to Biblioteca ▸ Listas as a shortcut that reads it again.
    val savedKey = viewModel.listKey?.takeIf { SavedExternalLists.canSave(it) }
    val savedLists by rememberSavedExternalLists()
    val savedEntry = savedKey?.let { key -> savedLists.firstOrNull { it.key == key.value } }
    val origin = when (viewModel.listKind) {
        ArtistLists.Kind.SPOTIFY_PLAYLIST, ArtistLists.Kind.SPOTIFY_RELEASE -> stringResource(R.string.artist_bio_source_spotify)
        ArtistLists.Kind.APPLE_PLAYLIST, ArtistLists.Kind.APPLE_RELEASE -> stringResource(R.string.album_description_source_apple)
        ArtistLists.Kind.DEEZER_RELEASE -> stringResource(R.string.artist_bio_source_deezer)
        else -> null
    }
    val releaseArtist = remember(songs, viewModel.listKind) {
        when (viewModel.listKind) {
            ArtistLists.Kind.APPLE_RELEASE, ArtistLists.Kind.SPOTIFY_RELEASE, ArtistLists.Kind.DEEZER_RELEASE ->
                ExternalListFooter.featuredOf(songs, 1).firstOrNull()
            else -> null
        }
    }

    val playFrom: (SongItem) -> Unit = { song ->
        if (song.id == mediaMetadata?.id) {
            playerConnection.togglePlayPause()
        } else {
            playerConnection.playQueue(
                ListQueue(
                    title = title,
                    items = songs.map { it.toMediaItem() },
                    startIndex = songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0),
                    sourceRoute = viewModel.sourceRoute,
                ),
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize().auraScreenBackground(bloom, intensity = 0.40f)) {
        Column(Modifier.fillMaxSize()) {
            if (isSearching && !bitChordRelease) {
                AuraInlineSearchField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = stringResource(R.string.search),
                    focusRequester = focusRequester,
                    onSearch = { focusManager.clearFocus() },
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))
                        .padding(start = 44.dp),
                )
            }
            AuraDetailColumns(
                headerWidth = headerWidth,
                listState = lazyListState,
                headerListState = headerListState,
                contentPadding = if (isSearching || page != null) {
                    // Top = 0: the hero is full-bleed and scrolls under the status bar, like a library playlist's.
                    LocalPlayerAwareWindowInsets.current
                        .union(WindowInsets.ime)
                        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                        .asPaddingValues()
                } else {
                    LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues()
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .auraTopFadeSource(fadeHaze)
                    .tvFocusRestorer(),
                header = {
                    if (page == null) {
                        if (!hasFailed) {
                            item(key = "aura_xl_loading", contentType = "aura_xl_loading") {
                                AuraEmpty(
                                    text = stringResource(R.string.please_wait),
                                    modifier = Modifier.padding(top = 72.dp),
                                )
                            }
                        } else {
                            item(key = "aura_xl_error", contentType = "aura_xl_error") {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 120.dp, start = AuraSpacing.Gutter, end = AuraSpacing.Gutter),
                                ) {
                                    AuraHeaderButton(
                                        icon = AuraIcons.Radio,
                                        label = stringResource(R.string.retry),
                                        onClick = { ActionLog.tap(ActionId.ARTITEMS_RETRY); viewModel.load() },
                                        accent = true,
                                        modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                                    )
                                }
                            }
                        }
                    } else {
                        if (!isSearching || bitChordRelease) {
                            item(key = "aura_xl_header", contentType = "aura_xl_header") {
                                AuraExternalListHeader(
                                    title = shownTitle,
                                    origin = origin,
                                    artistName = releaseArtist?.title,
                                    onOpenArtist = { releaseArtist?.let { navController.navigateOnce("artist/${it.id}") } },
                                    coverUrl = viewModel.listCover,
                                    songs = songs,
                                    filling = listFilling,
                                    downloadState = downloadState,
                                    listState = heroListState,
                                    onPlay = {
                                        playerConnection.playQueue(
                                            ListQueue(title = title, items = songs.map { it.toMediaItem() }, sourceRoute = viewModel.sourceRoute),
                                        )
                                    },
                                    onShuffle = { auraExternalListShuffle(playerConnection, title, songs, viewModel.sourceRoute) },
                                    onSearch = { isSearching = true },
                                    saved = when {
                                        savedEntry != null -> true
                                        savedKey != null && title.isNotBlank() -> false
                                        else -> null
                                    },
                                    onToggleSave = {
                                        savedKey?.let { key ->
                                            // Only the list's own name and cover: never «Canciones» nor a song's cover (no name: no «Guardar»).
                                            SavedExternalListsStore.toggle(
                                                context,
                                                savedEntry ?: SavedExternalList(key.value, title, viewModel.listCover, System.currentTimeMillis()),
                                            )
                                        }
                                    },
                                    onMenu = {
                                        menuState.show {
                                            YouTubeSelectionSongMenu(
                                                songSelection = songs,
                                                onDismiss = menuState::dismiss,
                                                clearAction = {},
                                            )
                                        }
                                    },
                                    modifier = Modifier.animateItem(),
                                )
                            }
                        }
                    }
                },
            ) {
                if (page != null) {
                    if (bitChordRelease && isSearching) {
                        // Row 1030: BitChord's search field, right under the header.
                        item(key = "aura_xl_search", contentType = "aura_xl_search") {
                            AuraBitChordSearchField(
                                value = query,
                                onValueChange = { query = it },
                                placeholder = stringResource(R.string.search),
                                focusRequester = focusRequester,
                                onClose = {
                                    isSearching = false
                                    query = ""
                                    focusManager.clearFocus()
                                },
                                focusPending = searchFocusPending,
                                onFocusHandled = { searchFocusPending = false },
                            )
                        }
                    }
                    if (itemsPage == null) {
                        item(key = "aura_xl_opening", contentType = "aura_xl_opening") {
                            AuraEmpty(text = stringResource(R.string.please_wait))
                        }
                    }
                    if (query.isNotEmpty() && shownRows.isEmpty()) {
                        item(key = "aura_xl_no_results", contentType = "aura_xl_no_results") {
                            AuraEmpty(
                                text = stringResource(R.string.no_results_found),
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    itemsIndexed(
                        items = shownRows,
                        key = { _, it -> it.id },
                    ) { index, song ->
                        // Owner 2026-12-03: a track that is not found yet keeps its place, dimmed and inert.
                        if (ArtistListResolver.isMissingRow(song)) {
                            AuraAppleListRowFrame(
                                showDivider = index < shownRows.lastIndex,
                                dividerInset = auraAppleDividerInset(false, artworkSlot),
                            ) {
                                AuraSongRow(
                                    title = song.title,
                                    subtitle = (song.artists.map { it.name } + stringResource(R.string.external_link_not_found))
                                        .filter { it.isNotBlank() }
                                        .joinToString(" · "),
                                    seed = song.id,
                                    artworkSlotWidth = artworkSlot,
                                    dimContent = true,
                                    durationLabel = auraAppleDurationLabel(song.duration),
                                    showQualityBadge = false,
                                    appleLayout = true,
                                    genre = trackGenres.of(song.artists.map { it.name }),
                                    showGenreColumn = showGenreColumn,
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

                        // A SongItem has no library row guaranteed: `liked` is observed by id, on the table the toggle writes.
                        val likedSong by remember(song.id) { database.song(song.id) }
                            .collectAsState(initial = null)
                        AuraLibrarySwipeActionsBox(
                            modifier = Modifier.animateItem(),
                            liked = likedSong?.song?.liked == true,
                            onToggleLike = {
                                // Inserted first (IGNORE on conflict), then toggled through likeSong (row 622).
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
                                showDivider = index < shownRows.lastIndex,
                                dividerInset = auraAppleDividerInset(song.isVideoSong, artworkSlot),
                            ) {
                                AuraSongRow(
                                    title = song.title,
                                    subtitle = song.artists.joinToString { it.name },
                                    thumbnailUrl = song.thumbnail,
                                    seed = song.id,
                                    artworkSize = auraAppleArtworkWidth(song.isVideoSong),
                                    artworkRatio = auraAppleArtworkRatio(song.isVideoSong),
                                    artworkSlotWidth = artworkSlot,
                                    isActive = mediaMetadata?.id == song.id,
                                    isPlaying = isPlaying,
                                    liked = likedSong?.song?.liked == true,
                                    explicit = song.explicit,
                                    downloadId = song.id,
                                    playedInShuffle = song.id in heardIds && mediaMetadata?.id != song.id,
                                    durationLabel = auraAppleDurationLabel(song.duration),
                                    showQualityBadge = false,
                                    appleLayout = true,
                                    genre = trackGenres.of(song.artists.map { it.name }),
                                    showGenreColumn = showGenreColumn,
                                    onClick = { ActionLog.tap(ActionId.ARTITEMS_SONG); playFrom(song) },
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
                    // The end of a list that is still filling: seeing it asks a paused one to go on (loadMore).
                    if (page.continuation != null) {
                        item(key = "loading", contentType = "loading") {
                            Box(Modifier.height(72.dp))
                        }
                    }
                    if (listCanRetry && page.continuation == null) {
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
                                    modifier = Modifier
                                        .padding(horizontal = AuraSpacing.Gutter)
                                        .tvFocusable(isTvOrCar, scaleFocused = 1f),
                                )
                            }
                        }
                    }
                    // Owner 2026-12-06 (X1): the foot the other list pages have, from the list's own platform — once it is filled, not
                    // while searching; read when it is reached ([ExternalListFooter.load]).
                    if (footer != null && !isSearching && page.continuation == null) {
                        item(key = "aura_xl_footer", contentType = "aura_xl_footer") {
                            LaunchedEffect(songs) { footer.load(songs) }
                            AuraRelatedShelf(
                                items = footerState.ownLists + footerState.otherLists,
                                navController = navController,
                                modifier = Modifier.animateItem(),
                                onOpen = { auraExternalFooterOpen(navController, footer, it) },
                            )
                        }
                        item(key = "aura_xl_featured", contentType = "aura_xl_featured") {
                            FeaturedArtistsSection(
                                artists = remember(footerState.artists) {
                                    footerState.artists.map { ArtistEntity(id = it.id, name = it.title, thumbnailUrl = it.thumbnail) }
                                },
                                navController = navController,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    // Owner 2026-12-12 («siempre tiene que haber abajo contenido sugerido»): the foot always ends with suggestions.
                    if (bitChordRelease && !isSearching && page.continuation == null && songs.isNotEmpty()) {
                        item(key = "aura_xl_suggested", contentType = "aura_xl_suggested") {
                            AuraSuggestedFooter(
                                footerPage = footerPage,
                                withOnline = footer == null || footerState.ownLists.isEmpty() && footerState.otherLists.isEmpty(),
                                excludeIds = emptySet(),
                                navController = navController,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    item(key = "aura_xl_tail", contentType = "aura_xl_tail") { Spacer(Modifier.height(50.dp)) }
                }
            }
        }

        if (topFadeOn) {
            AuraListTopFade(hazeState = fadeHaze, listState = lazyListState, modifier = Modifier.align(Alignment.TopCenter))
        }

        AuraDetailTopBar(
            listState = lazyListState,
            title = shownTitle,
            onBack = {
                if (isSearching) {
                    isSearching = false
                    query = ""
                    focusManager.clearFocus()
                } else {
                    navController.navigateUp()
                }
            },
            // With no header yet (loading, failed) the bar is what shows the list's name.
            forceOpaque = page == null,
            pinTitleOnScroll = false,
            topFadeHaze = fadeHaze,
            // Row 1030: the header's Search, Download and ⋯ ride in the top bar's pill on the release page.
            actions = if (bitChordRelease && page != null) {
                {
                    AuraIconButton(
                        icon = if (isSearching) AuraReleaseCloseIcon else AuraIcons.Search,
                        contentDescription = stringResource(if (isSearching) R.string.close else R.string.search),
                        onClick = {
                            ActionLog.tap(ActionId.ARTITEMS_LIST_SEARCH)
                            if (isSearching) {
                                isSearching = false
                                query = ""
                                focusManager.clearFocus()
                            } else {
                                isSearching = true
                            }
                        },
                        size = 20.dp,
                    )
                    AuraIconButton(
                        icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                        contentDescription = stringResource(R.string.download_or_export_title),
                        tint = if (downloadState == Download.STATE_COMPLETED) AuraPalette.Teal else AuraPalette.OnGround,
                        enabled = songs.isNotEmpty() && !listFilling,
                        onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_DOWNLOAD); releaseSheetSongs = songs },
                        size = 20.dp,
                    )
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.more_options),
                        enabled = songs.isNotEmpty() && !listFilling,
                        onClick = {
                            ActionLog.tap(ActionId.ARTITEMS_LIST_MENU)
                            menuState.show {
                                YouTubeSelectionSongMenu(
                                    songSelection = songs,
                                    onDismiss = menuState::dismiss,
                                    clearAction = {},
                                )
                            }
                        },
                        size = 20.dp,
                    )
                }
            } else null,
        )
    }

    val sheetSongs = releaseSheetSongs
    if (sheetSongs != null) {
        val downloadItems = remember(sheetSongs) { sheetSongs.map { it.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = shownTitle,
            offlineState = downloadState,
            onDismiss = { releaseSheetSongs = null },
        )
    }
}

/**
 * Row 972 (owner 2026-12-06): a playlist of another platform that mixes videos and songs lists — and plays — its videos
 * first. An album ([ArtistLists.Kind.APPLE_RELEASE], [ArtistLists.Kind.SPOTIFY_RELEASE], [ArtistLists.Kind.DEEZER_RELEASE]) keeps
 * its track order. Shared by the Aura page and the TV one.
 */
internal fun <T> auraExternalListVideosFirst(kind: ArtistLists.Kind?, items: List<T>): List<T> =
    if (kind == ArtistLists.Kind.APPLE_RELEASE || kind == ArtistLists.Kind.SPOTIFY_RELEASE || kind == ArtistLists.Kind.DEEZER_RELEASE) items
    else iad1tya.echo.music.utils.VideosFirst.order(items) { it is SongItem && it.isVideoSong }

/**
 * X1: a list of the foot opens its song list without playing — the artist's own in his context (its foot offers his lists again), another
 * artist's like any other list of another platform. False for anything else. Shared with ui/tv.
 */
internal fun auraExternalFooterOpen(navController: NavController, footer: ExternalListFooter, item: YTItem): Boolean {
    if (item in footer.state.value.ownLists) return auraArtistOpenThisIs(navController, footer.ownerId, item)
    val key = ArtistLists.keyOf(item) ?: return false
    auraOpenDiscoveryList(navController, key, item.title, item.thumbnail)
    return true
}

/** The rows «Buscar» leaves of a list of another platform: title or artist matching [query] (all rows with none). Shared with ui/tv. */
internal fun auraExternalListRows(rows: List<SongItem>, query: String): List<SongItem> =
    if (query.isEmpty()) rows
    else rows.filter { it.title.contains(query, true) || it.artists.any { a -> a.name.contains(query, true) } }

/** «Aleatorio» of a list of another platform: its found songs, shuffled, in shuffle mode. Shared by the Aura page and the TV one. */
internal fun auraExternalListShuffle(playerConnection: PlayerConnection, title: String, songs: List<SongItem>, sourceRoute: String?) {
    playerConnection.playQueue(
        ListQueue(
            title = title,
            items = songs.shuffled().map { it.toMediaItem() },
            startShuffled = true,
            sourceRoute = sourceRoute,
        ),
    )
}

/** `Download.STATE_*` of the whole set of [songs], for the download button and its sheet. Shared with the TV list page. */
@Composable
internal fun rememberAuraSongItemsDownloadState(songs: List<SongItem>): Int {
    val downloadUtil = LocalDownloadUtil.current
    var downloadState by remember { mutableIntStateOf(Download.STATE_STOPPED) }
    LaunchedEffect(songs) {
        if (songs.isEmpty()) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = when {
                songs.all { downloads[it.id]?.state == Download.STATE_COMPLETED } ->
                    Download.STATE_COMPLETED

                songs.all {
                    downloads[it.id]?.state == Download.STATE_QUEUED ||
                        downloads[it.id]?.state == Download.STATE_DOWNLOADING ||
                        downloads[it.id]?.state == Download.STATE_COMPLETED
                } -> Download.STATE_DOWNLOADING

                else -> Download.STATE_STOPPED
            }
        }
    }
    return downloadState
}

@Composable
private fun AuraExternalListHeader(
    title: String,
    origin: String?,
    artistName: String?,
    onOpenArtist: () -> Unit,
    coverUrl: String?,
    songs: List<SongItem>,
    filling: Boolean,
    downloadState: Int,
    listState: LazyListState,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onSearch: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1006: whether the list is saved in Biblioteca; null = it cannot be (an album of another platform): no «Guardar». */
    saved: Boolean? = null,
    onToggleSave: () -> Unit = {},
) {
    val isTvOrCar = rememberIsTvOrCar()
    var showDownloadSheet by remember { mutableStateOf(false) }
    var sheetSongs by remember { mutableStateOf<List<SongItem>>(emptyList()) }
    val totalDuration = remember(songs) { songs.sumOf { it.duration ?: 0 } }
    val hasExplicitContent = remember(songs) { songs.any { it.explicit } }

    // The image the list was opened from, or — with none — the first covers of its songs as the library lists' 2×2 mosaic.
    val covers = remember(coverUrl, songs) {
        if (!coverUrl.isNullOrBlank()) listOf(coverUrl)
        else songs.map { it.thumbnail }.filter { it.isNotBlank() }.distinct().take(4)
    }

    val cover: @Composable BoxScope.(Dp) -> Unit = { coverSize ->
        // Row 1080: inside the album's sleeve, the sleeve's square corners (it clips at 12 dp) and its sharpness.
        val sleeve = LocalAuraBitChordRelease.current
        val decode = if (sleeve) auraReleaseSleeveDecode() else 512
        when (covers.size) {
            0 -> AuraCover(thumbnailUrl = null, size = coverSize, seed = title, shape = if (sleeve) RectangleShape else AuraShapes.Artwork)
            1 -> AuraCover(
                thumbnailUrl = covers[0],
                size = coverSize,
                seed = title,
                shape = if (sleeve) RectangleShape else AuraShapes.Artwork,
                decodeTo = decode,
            )
            else -> Column(Modifier.fillMaxSize()) {
                repeat(2) { rowIndex ->
                    Row(Modifier.weight(1f)) {
                        repeat(2) { columnIndex ->
                            val index = rowIndex * 2 + columnIndex
                            AuraCover(
                                thumbnailUrl = covers.getOrNull(index) ?: covers[index % covers.size],
                                size = coverSize / 2,
                                seed = "$title#$index",
                                shape = RectangleShape,
                                decodeTo = decode / 2,
                            )
                        }
                    }
                }
            }
        }
    }

    if (LocalAuraBitChordRelease.current) {
        // Row 1030: BitChord's release header — the found artist as the credit, the platform under the meta, Shuffle · Play ·
        // Save (dimmed, never dropped, where the list cannot be saved: an album of another platform). Search, Download and ⋯
        // are in the top bar's pill.
        val meta = listOfNotNull(
            pluralStringResource(R.plurals.n_song, songs.size, songs.size),
            totalDuration.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) },
        ).joinToString(" · ")
        AuraBitChordReleaseHeader(
            title = title,
            credit = artistName?.let { androidx.compose.ui.text.AnnotatedString(it) },
            onCredit = if (artistName != null) {
                { onOpenArtist() }
            } else null,
            meta = meta,
            topPadding = auraReleaseHeaderTop(),
            modifier = modifier,
            sleeve = { side -> cover(side) },
            extras = if (origin != null || hasExplicitContent) {
                {
                    if (origin != null) {
                        Text(
                            text = origin,
                            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                            color = AuraPalette.Teal,
                            maxLines = 1,
                            overflow = AuraDefaultOverflow,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    if (hasExplicitContent) AuraExplicitBadge(modifier = Modifier.padding(top = 6.dp))
                }
            } else null,
            actions = {
                AuraReleaseCircle(
                    icon = AuraIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle_label),
                    onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_SHUFFLE); onShuffle() },
                    enabled = songs.isNotEmpty() && !filling,
                    busy = filling,
                )
                AuraReleasePill(
                    icon = AuraIcons.Play,
                    label = stringResource(R.string.play),
                    filled = true,
                    onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_PLAY); onPlay() },
                    enabled = songs.isNotEmpty() && !filling,
                    modifier = Modifier.weight(1f),
                )
                AuraReleaseCircle(
                    icon = if (saved == true) AuraIcons.Check else AuraIcons.Plus,
                    contentDescription = stringResource(if (saved == true) R.string.remove_from_library else R.string.add_to_library),
                    onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_SAVE); onToggleSave() },
                    enabled = saved != null,
                )
            },
        )
        return
    }

    val info: @Composable ColumnScope.(Boolean) -> Unit = { wide ->
        val sidePad = if (wide) 0.dp else AuraSpacing.Gutter
        val textPad = if (wide) 0.dp else 32.dp
        val rowArrangement = Arrangement.spacedBy(12.dp, if (wide) Alignment.Start else Alignment.CenterHorizontally)
        // Row 1064 (owner, beta9): under the phone hero the name and its lines centred, in BitChord's release-header type.
        val bitChordTitle = !wide && auraBitChordChrome()
        val bitChordPad = if (bitChordTitle) AURA_BITCHORD_HEADER_GUTTER else textPad

        Text(
            text = title,
            style = if (bitChordTitle) AuraBitChordHeaderType.Title else AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(horizontal = bitChordPad),
        )

        if (artistName != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = artistName,
                style = if (bitChordTitle) AuraBitChordHeaderType.Credit else AuraType.RowTitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .padding(horizontal = bitChordPad)
                    .auraClickableInternal(onClick = onOpenArtist, contentDescription = artistName)
                    .tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
        }

        if (origin != null) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = origin,
                style = if (bitChordTitle) AuraBitChordHeaderType.Meta else AuraType.RowSubtitle,
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.padding(horizontal = bitChordPad),
            )
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = buildString {
                append(pluralStringResource(R.plurals.n_song, songs.size, songs.size))
                if (totalDuration > 0) {
                    append(" • ")
                    append(makeTimeString(totalDuration * 1000L))
                }
                if (hasExplicitContent) {
                    append(" • ")
                    append(stringResource(R.string.explicit))
                }
            },
            style = if (bitChordTitle) AuraBitChordHeaderType.Meta else AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = if (bitChordTitle) Modifier.padding(horizontal = AURA_BITCHORD_HEADER_GUTTER) else Modifier,
        )

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            horizontalArrangement = rowArrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuraHeaderButton(
                icon = AuraIcons.Shuffle,
                label = stringResource(R.string.shuffle_label),
                onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_SHUFFLE); onShuffle() },
                accent = false,
                enabled = songs.isNotEmpty() && !filling,
                modifier = Modifier.weight(1f).tvFocusable(isTvOrCar, scaleFocused = 1f),
                busy = filling,
            )
            AuraHeaderButton(
                icon = AuraIcons.Play,
                label = stringResource(R.string.play),
                onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_PLAY); onPlay() },
                accent = true,
                enabled = songs.isNotEmpty() && !filling,
                modifier = Modifier.weight(1f).tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
        }

        Spacer(Modifier.height(12.dp))

        // Guardar · Descargar · Buscar · Más. «Guardar» (row 1006) keeps a shortcut in Biblioteca; no «Compartir»: no link of its own.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            horizontalArrangement = rowArrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (saved != null) {
                AuraHeaderCircleButton(
                    icon = if (saved) AuraIcons.HeartFilled else AuraIcons.Heart,
                    contentDescription = stringResource(if (saved) R.string.saved else R.string.save),
                    onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_SAVE); onToggleSave() },
                    accent = false,
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
            }
            AuraHeaderCircleButton(
                icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                contentDescription = stringResource(R.string.download_or_export_title),
                onClick = {
                    ActionLog.tap(ActionId.ARTITEMS_LIST_DOWNLOAD)
                    sheetSongs = songs
                    showDownloadSheet = true
                },
                enabled = songs.isNotEmpty() && !filling,
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
            AuraHeaderCircleButton(
                icon = AuraIcons.Search,
                contentDescription = stringResource(R.string.search),
                onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_SEARCH); onSearch() },
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
            AuraHeaderCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.more_options),
                onClick = { ActionLog.tap(ActionId.ARTITEMS_LIST_MENU); onMenu() },
                enabled = songs.isNotEmpty() && !filling,
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= AURA_WIDE_HERO_MIN_WIDTH) {
            AuraWideTop(
                thumbnailUrl = covers.firstOrNull(),
                seed = title,
                // Never the blurred backdrop on a TV or in a car, whatever the performance setting says.
                lean = rememberLeanMode() || isTvOrCar,
                modifier = Modifier.padding(bottom = 8.dp),
                coverContent = { cover(AURA_WIDE_TOP_COVER) },
                info = { info(true) },
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                AuraAlbumHero(
                    thumbnailUrl = covers.firstOrNull().takeIf { covers.size == 1 },
                    albumId = null,
                    canvasPrimaryUrl = null,
                    canvasFallbackUrl = null,
                    canvasEnabled = false,
                    isPlaying = false,
                    listState = listState,
                    seed = title,
                    // Cycled to four so 2–3 covers never leave an empty cell in the 2×2.
                    mosaic = if (covers.size >= 2) List(4) { covers[it % covers.size] } else null,
                )

                info(false)
            }
        }
    }

    if (showDownloadSheet) {
        val downloadItems = remember(sheetSongs) { sheetSongs.map { it.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = title,
            offlineState = downloadState,
            onDismiss = { showDownloadSheet = false },
        )
    }
}
