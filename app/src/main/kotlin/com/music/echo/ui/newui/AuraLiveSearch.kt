package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_ALBUM
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_ARTIST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_COMMUNITY_PLAYLIST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_FEATURED_PLAYLIST
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_SONG
import com.music.innertube.YouTube.SearchFilter.Companion.FILTER_VIDEO
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.ArtistRadioShaper
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.reco.SearchMemory
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.shimmer.ShimmerHost
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.LiveSearchRules
import iad1tya.echo.music.viewmodels.LiveSearchViewModel
import java.util.Locale
import kotlinx.coroutines.flow.drop

/**
 * # Buscar while typing — registry row 977
 *
 * Owner 2026-12-06: «Búsqueda: mientras escribo debe comportarse como la búsqueda de la app Levyra-deepsound». The online panel
 * of Buscar (phone and tablet; the TV keeps `TvSearchScreen`) shows RESULTS as the user types, with no Enter: from
 * [LiveSearchRules.MIN_CHARS] characters, provisional ones from the suggestion call almost at once, then the full search
 * ([LiveSearchViewModel]). While a new query loads, the previous results stay with a small progress indicator; the skeleton
 * only shows when there is nothing at all.
 *
 * Top to bottom: the suggestion chips (at most 6, the words not typed yet in bold, a cover once known; tap = search it, long
 * press = copy it into the field), the type chips («Todo» and only the types this answer has) with the progress indicator, then
 * on «Todo»: the matching history (✕, ↖, «Borrar todo», as before), the TOP RESULT card (an artist: photo, «Aleatorio», «Mix»
 * and 3 of its songs; anything else: a big card with «Reproducir»), the library matches, and artists, albums, playlists, songs
 * and videos. A type chip shows that type's own paged search. Rows, menus and the wide split with its detail pane are the
 * results page's own; Enter or a chip still opens the results page (with every chip it has, podcasts included).
 */
@Composable
fun AuraLiveSearchResults(
    query: String,
    onQueryChange: (TextFieldValue) -> Unit,
    navController: NavController,
    /** Commit: write the history, hide the keyboard and open the results page (the tab's own search action). */
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LiveSearchViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val openLibraryArtist = rememberOpenArtist(navController)
    val database = LocalDatabase.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val listenTogether = LocalListenTogetherManager.current
    val isGuest = listenTogether?.isInRoom == true && !listenTogether.isHost

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val state by viewModel.state.collectAsState()
    val filtered by viewModel.filtered.collectAsState()
    val filter by viewModel.filter.collectAsState()
    val view = state.view
    val sections = view.sections
    val searchable = LiveSearchRules.isSearchable(query)

    // The view model owns the timing; the panel only hands it the current text.
    LaunchedEffect(query) { viewModel.query.value = query }

    val lazyListState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { lazyListState.isScrollInProgress }

    // A manual scroll hides the keyboard; results streaming in (a content-driven relayout) never does.
    LaunchedEffect(Unit) {
        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
            .drop(1)
            .collect { if (lazyListState.isScrollInProgress) keyboardController?.hide() }
    }

    // Another answer (another top result, another chip) starts from the top, unless the user is scrolling it (row 618).
    val firstId = if (filter == null) sections.top?.id else filtered.page?.items?.firstOrNull()?.id
    val resetGate = rememberAuraScrollResetGate()
    LaunchedEffect(firstId, filter) {
        if (firstId == null) return@LaunchedEffect
        if (!resetGate.shouldReset("${filter?.value}|$firstId")) return@LaunchedEffect
        if (!lazyListState.isScrollInProgress) lazyListState.scrollToItem(0)
    }

    // A type chip's next page, when its loading row comes into view (the results page's infinite scroll).
    LaunchedEffect(lazyListState) {
        snapshotFlow { lazyListState.layoutInfo.visibleItemsInfo.any { it.key == "aura_live_loading" } }
            .collect { if (it) viewModel.loadMore() }
    }

    val isActive: (YTItem) -> Boolean = { item ->
        when (item) {
            is SongItem -> mediaMetadata?.id == item.id
            is AlbumItem -> mediaMetadata?.album?.id == item.id
            else -> false
        }
    }

    val openMenu: (YTItem) -> Unit = { item ->
        menuState.show {
            when (item) {
                is SongItem -> YouTubeSongMenu(song = item, navController = navController, onDismiss = menuState::dismiss)
                is AlbumItem -> YouTubeAlbumMenu(albumItem = item, navController = navController, onDismiss = menuState::dismiss)
                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss)
                is PlaylistItem -> YouTubePlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss)
            }
        }
    }

    // Row 2040: a result opened or played from here teaches the search which artists he goes back to.
    val learn: (YTItem) -> Unit = { SearchMemory.opened(context, it, query) }

    // Tapping a result hides the keyboard, then does what the results page does with it.
    val openItem: (YTItem) -> Unit = { item ->
        keyboardController?.hide()
        learn(item)
        when (item) {
            is SongItem -> if (item.id == mediaMetadata?.id) {
                playerConnection.togglePlayPause()
            } else {
                playerConnection.playQueue(YouTubeQueue(WatchEndpoint(videoId = item.id), item.toMediaMetadata()))
            }

            is AlbumItem -> navController.navigateOnce("album/${item.id}")
            is ArtistItem -> navController.navigateOnce("artist/${item.id}")
            is PlaylistItem -> navController.navigateOnce("online_playlist/${item.id}")
        }
    }

    val playLibrarySong: (Song) -> Unit = { song ->
        playerConnection.playQueue(
            ListQueue(title = context.getString(R.string.queue_searched_songs), items = listOf(song.toMediaItem())),
        )
    }

    // The library matches belong to this query or to one it grew out of (they are replaced as soon as the new ones are read).
    val library = state.library.takeIf { searchable && LiveSearchRules.related(state.libraryKey, state.key) }.orEmpty()
    val busy = searchable && (state.loading || view.stale || (filter != null && filtered.loading))

    // The type chips: «Todo», and only the types this answer has (the selected one stays while the answer changes).
    val filters = remember(view.types, filter) {
        auraResultFilters().filter { (f, _) ->
            f == null || f == filter || auraLiveFilterType(f)?.let { it in view.types } == true
        }
    }

    // WIDE WINDOW: the results page's master-detail — big rows, and a tap shows the result's hero and menu in the other half.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val split = auraSearchSplitFits(maxWidth.value, maxHeight.value)
        // Row 1110 (owner 2026-12-12, Buscar «C · Dial» on the phone): a type dial, and each part of «Todo» as a group.
        val dial = rememberAuraSearchDialPhone() && !split
        val dialTypes = remember(filters) { filters.mapNotNull { (f, _) -> auraLiveDialType(f) }.distinct() }
        val dialSelected = auraLiveDialType(filter)
        val showType: (YouTube.SearchFilter) -> Unit = { f ->
            ActionLog.tap(ActionId.SEARCH_LIVE_FILTER)
            if (viewModel.filter.value != f) viewModel.filter.value = f
        }
        // Back from a result opened in full screen: the detail that was open comes back with it (the id is in the saved state).
        var pickedYtId by rememberSaveable { mutableStateOf<String?>(null) }
        var pickedLocalId by rememberSaveable { mutableStateOf<String?>(null) }
        var picked by remember {
            mutableStateOf<AuraSearchPick?>(
                pickedYtId?.let { id -> auraYtResultById(id, sequenceOf(sections.all(), filtered.page?.items.orEmpty())) }
                    ?.let { AuraSearchPick.Yt(it) }
                    ?: pickedLocalId?.let { id -> state.library.firstOrNull { it.id == id } }?.let { AuraSearchPick.Local(it) },
            )
        }
        SideEffect {
            pickedYtId = (picked as? AuraSearchPick.Yt)?.item?.id
            pickedLocalId = (picked as? AuraSearchPick.Local)?.item?.id
        }
        val pick: (AuraSearchPick) -> Unit = {
            keyboardController?.hide()
            when (it) {
                is AuraSearchPick.Yt -> learn(it.item)
                is AuraSearchPick.Local -> learnLibraryPick(context, it.item, query)
            }
            picked = it
        }

        val ytRowIn: @Composable (YTItem, Dp) -> Unit = { item, inset ->
            if (split) {
                AuraYtWideRow(
                    item = item,
                    selected = picked.isYt(item),
                    isActive = isActive(item),
                    isPlaying = isPlaying,
                    onClick = { ActionLog.tap(ActionId.SEARCH_LIVE_ITEM_PICK); pick(AuraSearchPick.Yt(item)) },
                    onLongClick = {
                        ActionLog.tap(ActionId.SEARCH_LIVE_ITEM_PICK)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        pick(AuraSearchPick.Yt(item))
                    },
                    modifier = Modifier.padding(horizontal = AuraSpacing.Gutter - 8.dp),
                )
            } else {
                AuraYtItemRow(
                    item = item,
                    isActive = isActive(item),
                    isPlaying = isPlaying,
                    onClick = { ActionLog.tap(ActionId.SEARCH_LIVE_ITEM); openItem(item) },
                    onLongClick = {
                        ActionLog.tap(ActionId.SEARCH_LIVE_ITEM_MENU)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        openMenu(item)
                    },
                    onMenuClick = { ActionLog.tap(ActionId.SEARCH_LIVE_ITEM_MENU); openMenu(item) },
                    inset = inset,
                )
            }
        }
        val ytRow: @Composable (YTItem) -> Unit = { item -> ytRowIn(item, AuraSpacing.Gutter) }
        val ytPlate: @Composable (YTItem, Boolean, Boolean) -> Unit = { item, first, last ->
            AuraSearchPlateRow(first = first, last = last) { ytRowIn(item, AuraSearchPlateInset) }
        }

        val libraryRowIn: @Composable (LocalItem, Dp) -> Unit = { item, inset ->
            val active = when (item) {
                is Song -> item.id == mediaMetadata?.id
                is Album -> item.id == mediaMetadata?.album?.id
                else -> false
            }
            if (split) {
                val wideRow: @Composable () -> Unit = {
                    AuraSearchWideRow(
                        entry = auraLocalSearchEntry(item),
                        selected = picked.isLocal(item),
                        isActive = active,
                        isPlaying = isPlaying,
                        onClick = { ActionLog.tap(ActionId.SEARCH_LIVE_LIBRARY); pick(AuraSearchPick.Local(item)) },
                        onLongClick = {
                            ActionLog.tap(ActionId.SEARCH_LIVE_LIBRARY_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            pick(AuraSearchPick.Local(item))
                        },
                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter - 8.dp),
                    )
                }
                // The swipe-to-queue gesture of the phone row survives on library songs (as in the library panel).
                if (item is Song) AuraSwipeSongBox(mediaItem = item.toMediaItem()) { wideRow() } else wideRow()
            } else {
                AuraLiveLibraryRow(
                    item = item,
                    isActive = active,
                    isPlaying = isPlaying,
                    onClick = {
                        ActionLog.tap(ActionId.SEARCH_LIVE_LIBRARY)
                        keyboardController?.hide()
                        learnLibraryPick(context, item, query)
                        when (item) {
                            is Song -> if (active) playerConnection.togglePlayPause() else playLibrarySong(item)
                            is Album -> navController.navigateOnce("album/${item.id}")
                            is Artist -> openLibraryArtist(item.id) {}
                            is Playlist -> navController.navigateOnce("local_playlist/${item.id}")
                        }
                    },
                    onMenu = (item as? Song)?.let { song ->
                        {
                            ActionLog.tap(ActionId.SEARCH_LIVE_LIBRARY_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
                            }
                        }
                    },
                    inset = inset,
                )
            }
        }
        val libraryRow: @Composable (LocalItem) -> Unit = { item -> libraryRowIn(item, AuraSpacing.Gutter) }

        val list: @Composable () -> Unit = {
            LazyColumn(
                state = lazyListState,
                contentPadding = LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    .asPaddingValues(),
                // Never steal focus from the search field while the results recompose mid-type.
                modifier = Modifier
                    .fillMaxSize()
                    .focusProperties { canFocus = false },
            ) {
                // One letter has no results: back to «Todo» (the history) even with a type chip chosen.
                if (filter == null || !searchable) {
                    // The 3 latest searches that start the same, with their ✕, ↖ and «Borrar todo», as before.
                    if (state.history.isNotEmpty()) {
                        item(key = "aura_live_history_header", contentType = "aura_live_history_header") {
                            AuraSearchHistoryHeader(onClearAll = { database.query { clearSearchHistory() } }, grouped = dial)
                        }
                        itemsIndexed(
                            state.history,
                            // Not «aura_live_history_<query>»: a saved search «header» would reuse the header's key and crash.
                            key = { _, h -> "aura_live_history_row_${h.query}" },
                            contentType = { _, _ -> "aura_live_history" },
                        ) { index, history ->
                            AuraQueryRow(
                                query = history.query,
                                fromHistory = true,
                                first = index == 0,
                                last = index == state.history.lastIndex,
                                grouped = dial,
                                onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY); onSearch(history.query) },
                                onDelete = { ActionLog.tap(ActionId.SEARCH_HISTORY_REMOVE); database.query { delete(history) } },
                                onFillTextField = {
                                    ActionLog.tap(ActionId.SEARCH_HISTORY_FILL)
                                    onQueryChange(TextFieldValue(history.query, TextRange(history.query.length)))
                                },
                            )
                        }
                    }

                    if (searchable) {
                        sections.top?.let { top ->
                            if (dial) {
                                item(key = "aura_live_top_label", contentType = "aura_live_section") {
                                    AuraSearchGroupLabel(
                                        text = stringResource(R.string.top_result),
                                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
                                    )
                                }
                            }
                            item(key = "aura_live_top", contentType = "aura_live_top") {
                                val artist = top as? ArtistItem
                                AuraLiveTopResult(
                                    item = top,
                                    selected = picked.isYt(top),
                                    grouped = dial,
                                    groupLast = sections.topSongs.isEmpty(),
                                    onOpen = {
                                        ActionLog.tap(ActionId.SEARCH_LIVE_TOP)
                                        if (split) pick(AuraSearchPick.Yt(top)) else openItem(top)
                                    },
                                    onMenu = {
                                        ActionLog.tap(ActionId.SEARCH_LIVE_TOP_MENU)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        if (split) pick(AuraSearchPick.Yt(top)) else openMenu(top)
                                    },
                                    onPlay = when (top) {
                                        is SongItem -> ({ ActionLog.tap(ActionId.SEARCH_LIVE_TOP_PLAY); openItem(top) })
                                        is AlbumItem -> ({
                                            ActionLog.tap(ActionId.SEARCH_LIVE_TOP_PLAY)
                                            keyboardController?.hide()
                                            learn(top)
                                            novedadesPlayRelease(top, scope, context, playerConnection)
                                        })

                                        is PlaylistItem -> top.playEndpoint?.let { endpoint ->
                                            {
                                                ActionLog.tap(ActionId.SEARCH_LIVE_TOP_PLAY)
                                                keyboardController?.hide()
                                                playerConnection.playQueue(YouTubeQueue(endpoint))
                                            }
                                        }

                                        is ArtistItem -> null
                                    },
                                    // The artist page's own Aleatorio and Radio, hidden for a Listen Together guest like there.
                                    onShuffle = artist?.shuffleEndpoint?.takeIf { !isGuest }?.let { endpoint ->
                                        {
                                            ActionLog.tap(ActionId.SEARCH_LIVE_TOP_SHUFFLE)
                                            keyboardController?.hide()
                                            learn(top)
                                            playerConnection.playQueue(YouTubeQueue(endpoint))
                                        }
                                    },
                                    onMix = artist?.radioEndpoint?.takeIf { !isGuest }?.let { endpoint ->
                                        {
                                            ActionLog.tap(ActionId.SEARCH_LIVE_TOP_MIX)
                                            keyboardController?.hide()
                                            learn(top)
                                            playerConnection.playQueue(
                                                ArtistRadioShaper.queue(
                                                    context = context,
                                                    endpoint = endpoint,
                                                    artistId = top.id,
                                                    artistName = top.title,
                                                    popular = sections.topSongs,
                                                ),
                                            )
                                        }
                                    },
                                )
                            }
                            items(sections.topSongs, key = { "aura_live_top_song_${it.id}" }, contentType = { it::class }) { song ->
                                if (dial) ytPlate(song, false, song.id == sections.topSongs.last().id) else ytRow(song)
                            }
                        }

                        if (library.isNotEmpty()) {
                            item(key = "aura_live_library_header", contentType = "aura_live_section") {
                                if (dial) {
                                    AuraSearchGroupLabel(
                                        text = stringResource(R.string.from_your_library),
                                        modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
                                    )
                                } else {
                                    AuraSectionHeader(title = stringResource(R.string.from_your_library))
                                }
                            }
                            items(library, key = { "aura_live_library_${it.id}" }, contentType = { it::class }) { item ->
                                if (dial) {
                                    AuraSearchPlateRow(first = item.id == library.first().id, last = item.id == library.last().id) {
                                        libraryRowIn(item, AuraSearchPlateInset)
                                    }
                                } else {
                                    libraryRow(item)
                                }
                            }
                        }

                        val plate: (@Composable (YTItem, Boolean, Boolean) -> Unit)? = if (dial) ytPlate else null
                        auraLiveSection("artists", R.string.filter_artists, sections.artists, ytRow, plate) { showType(FILTER_ARTIST) }
                        auraLiveSection("albums", R.string.filter_albums, sections.albums, ytRow, plate) { showType(FILTER_ALBUM) }
                        val playlistsTitle = if (dial) R.string.search_dial_playlists else R.string.filter_playlists
                        auraLiveSection("playlists", playlistsTitle, sections.playlists, ytRow, plate) { showType(FILTER_COMMUNITY_PLAYLIST) }
                        auraLiveSection("songs", R.string.filter_songs, sections.songs, ytRow, plate) { showType(FILTER_SONG) }
                        auraLiveSection("videos", R.string.filter_videos, sections.videos, ytRow, plate) { showType(FILTER_VIDEO) }

                        val nothing = sections.isEmpty && library.isEmpty()
                        // A failed full search always offers «Reintentar», under what this query still shows (suggestions, library).
                        if (state.failed) {
                            item(key = "aura_live_error", contentType = "aura_live_error") {
                                AuraDetailErrorState(message = stringResource(R.string.couldnt_load_search), onRetry = viewModel::retry)
                            }
                        } else if (nothing && (state.loading || view.stale)) {
                            // Only when there is nothing at all to show: otherwise the previous results stay.
                            item(key = "aura_live_skeleton", contentType = "aura_live_skeleton") {
                                ShimmerHost { repeat(6) { AuraSkeletonRow() } }
                            }
                        } else if (nothing && state.summaryKey == state.key) {
                            item(key = "aura_live_empty", contentType = "aura_live_empty") {
                                AuraEmpty(text = stringResource(R.string.no_results_found))
                            }
                        }
                    }
                } else {
                    val page = filtered.page
                    val rows = page?.items.orEmpty().distinctBy { it.id }
                    items(rows, key = { "aura_live_filtered_${it.id}" }, contentType = { it::class }) { item ->
                        ytRow(item)
                    }
                    if (page?.continuation != null) {
                        item(key = "aura_live_loading", contentType = "aura_live_loading") {
                            ShimmerHost { repeat(3) { AuraSkeletonRow() } }
                        }
                    }
                    if (page == null && filtered.failed) {
                        item(key = "aura_live_filtered_error", contentType = "aura_live_error") {
                            AuraDetailErrorState(message = stringResource(R.string.couldnt_load_search), onRetry = viewModel::retry)
                        }
                    } else if (page == null) {
                        item(key = "aura_live_filtered_skeleton", contentType = "aura_live_skeleton") {
                            ShimmerHost { repeat(6) { AuraSkeletonRow() } }
                        }
                    } else if (rows.isEmpty() && !filtered.loading) {
                        item(key = "aura_live_filtered_empty", contentType = "aura_live_empty") {
                            // P22A: next step = the «Todo» chip's own action.
                            AuraEmpty(
                                text = stringResource(R.string.no_results_found),
                                actionLabel = stringResource(R.string.empty_action_show_all_results),
                                onAction = { ActionLog.tap(ActionId.SEARCH_LIVE_FILTER); viewModel.filter.value = null },
                            )
                        }
                    }
                }

                item(key = "aura_live_bottom_spacer", contentType = "aura_live_bottom_spacer") {
                    Spacer(Modifier.height(24.dp))
                }
            }
        }

        Column(Modifier.fillMaxSize()) {
            // The suggestion chips, ABOVE the type chips and the results: both are on screen together.
            if (view.chips.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusProperties { canFocus = false },
                ) {
                    items(view.chips, key = { "aura_live_chip_$it" }) { suggestion ->
                        AuraLiveSuggestionChip(
                            text = suggestion,
                            query = query,
                            art = state.art[suggestion],
                            onClick = { ActionLog.tap(ActionId.SEARCH_LIVE_SUGGESTION); onSearch(suggestion) },
                            onFill = {
                                ActionLog.tap(ActionId.SEARCH_LIVE_SUGGESTION_FILL)
                                onQueryChange(TextFieldValue(suggestion, TextRange(suggestion.length)))
                            },
                        )
                    }
                }
            }
            if (searchable && dial) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = AuraSpacing.Gutter, top = 4.dp, bottom = 4.dp),
                ) {
                    AuraSearchIconDial(
                        cells = dialTypes.map { it.icon to stringResource(it.label) },
                        selected = dialSelected?.let { dialTypes.indexOf(it) } ?: -1,
                        onSelect = { index ->
                            val type = dialTypes[index]
                            if (type != dialSelected) {
                                ActionLog.tap(ActionId.SEARCH_LIVE_FILTER)
                                viewModel.filter.value = filters.firstOrNull { (f, _) -> auraLiveDialType(f) == type }?.first
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    // The type chips' small progress indicator, in a slot of its own so the dial never moves.
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.width(AuraSpacing.Gutter)) {
                        if (busy) CircularProgressIndicator(color = AuraPalette.Teal, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                    }
                }
                // «Listas» keeps both kinds of playlists of the results page apart, as two chips under the dial.
                val playlistKinds = filters.filter { (f, _) -> auraLiveDialType(f) == AuraLiveDialType.PLAYLISTS }
                if (dialSelected == AuraLiveDialType.PLAYLISTS && playlistKinds.size > 1) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusProperties { canFocus = false },
                    ) {
                        items(playlistKinds, key = { it.first?.value ?: "all" }) { (f, labelRes) ->
                            AuraChip(
                                text = stringResource(labelRes),
                                selected = filter == f,
                                onClick = { f?.let(showType) },
                            )
                        }
                    }
                }
            }
            if (searchable && !dial) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        contentPadding = PaddingValues(start = AuraSpacing.Gutter, end = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .focusProperties { canFocus = false },
                    ) {
                        items(filters, key = { it.first?.value ?: "all" }) { (f, labelRes) ->
                            AuraChip(
                                text = stringResource(labelRes),
                                selected = filter == f,
                                onClick = {
                                    ActionLog.tap(ActionId.SEARCH_LIVE_FILTER)
                                    if (viewModel.filter.value != f) viewModel.filter.value = f
                                },
                            )
                        }
                    }
                    // A small progress indicator while the new answer loads: what is on screen stays.
                    if (busy) {
                        CircularProgressIndicator(
                            color = AuraPalette.Teal,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .padding(end = AuraSpacing.Gutter)
                                .size(16.dp),
                        )
                    }
                }
            }
            if (split) {
                AuraSearchSplit(
                    detailWidth = auraSearchDetailWidth(this@BoxWithConstraints.maxWidth),
                    bottomPadding = LocalPlayerAwareWindowInsets.current
                        .only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 12.dp,
                    list = list,
                    detail = {
                        AuraSearchDetailCard {
                            AuraSearchDetailPane(pick = picked, navController = navController, playLocalSong = playLibrarySong)
                        }
                    },
                )
            } else {
                list()
            }
        }
    }
}

/**
 * One «Todo» section: its header, then its rows. Nothing when the answer has none of that type. Row 1110 (Buscar «C · Dial»):
 * with [plate] the rows are one solid group under a small-capitals title whose › shows that type's own results ([onMore]).
 */
private fun LazyListScope.auraLiveSection(
    name: String,
    titleRes: Int,
    items: List<YTItem>,
    row: @Composable (YTItem) -> Unit,
    plate: (@Composable (YTItem, Boolean, Boolean) -> Unit)? = null,
    onMore: () -> Unit = {},
) {
    if (items.isEmpty()) return
    item(key = "aura_live_section_$name", contentType = "aura_live_section") {
        if (plate != null) {
            AuraSearchGroupLabel(
                text = stringResource(titleRes),
                modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
                onMore = onMore,
            )
        } else {
            AuraSectionHeader(title = stringResource(titleRes))
        }
    }
    if (plate != null) {
        itemsIndexed(items, key = { _, entry -> "aura_live_${name}_${entry.id}" }, contentType = { _, entry -> entry::class }) { index, item ->
            plate(item, index == 0, index == items.lastIndex)
        }
    } else {
        items(items, key = { "aura_live_${name}_${it.id}" }, contentType = { it::class }) { item -> row(item) }
    }
}

/** Row 1110: the type dial of Buscar «C · Dial» — the six types of the type chips; both kinds of playlists are one «Listas» cell. */
private enum class AuraLiveDialType(val icon: Int, val label: Int) {
    ALL(R.drawable.grid_view, R.string.filter_all),
    SONGS(R.drawable.music_note, R.string.filter_songs),
    ARTISTS(R.drawable.person, R.string.filter_artists),
    ALBUMS(R.drawable.album, R.string.filter_albums),
    PLAYLISTS(R.drawable.queue_music, R.string.search_dial_playlists),
    VIDEOS(R.drawable.videocam, R.string.filter_videos),
}

/** The dial cell of a type chip (null = a chip the live panel does not offer: podcasts). */
private fun auraLiveDialType(filter: YouTube.SearchFilter?): AuraLiveDialType? = when (filter) {
    null -> AuraLiveDialType.ALL
    FILTER_SONG -> AuraLiveDialType.SONGS
    FILTER_ARTIST -> AuraLiveDialType.ARTISTS
    FILTER_ALBUM -> AuraLiveDialType.ALBUMS
    FILTER_COMMUNITY_PLAYLIST, FILTER_FEATURED_PLAYLIST -> AuraLiveDialType.PLAYLISTS
    FILTER_VIDEO -> AuraLiveDialType.VIDEOS
    else -> null
}

/** Which answer type a results-page chip filters (null = a chip the live panel does not offer: podcasts). */
private fun auraLiveFilterType(filter: YouTube.SearchFilter): LiveSearchRules.Type? = when (filter) {
    FILTER_SONG -> LiveSearchRules.Type.SONGS
    FILTER_VIDEO -> LiveSearchRules.Type.VIDEOS
    FILTER_ARTIST -> LiveSearchRules.Type.ARTISTS
    FILTER_ALBUM -> LiveSearchRules.Type.ALBUMS
    FILTER_COMMUNITY_PLAYLIST, FILTER_FEATURED_PLAYLIST -> LiveSearchRules.Type.PLAYLISTS
    else -> null
}

/**
 * A suggestion chip: the words already typed in the chip's normal weight, the new ones in bold, and the cover of what it names
 * once known (owner 2026-12-05: «cuando busco algo y sale la sugerencia quiero que también salga la portada»).
 */
@Composable
private fun AuraLiveSuggestionChip(
    text: String,
    query: String,
    art: YTItem?,
    onClick: () -> Unit,
    onFill: () -> Unit,
) {
    val label = remember(text, query) {
        buildAnnotatedString {
            LiveSearchRules.segments(query, text).forEach { segment ->
                if (segment.novel) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = AuraPalette.OnGround)) { append(segment.text) }
                } else {
                    append(segment.text)
                }
            }
        }
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .widthIn(max = 300.dp)
            .clip(AuraShapes.Pill)
            .background(Color.White.copy(alpha = 0.08f))
            .combinedClickable(
                onClickLabel = text,
                role = Role.Button,
                onLongClickLabel = stringResource(R.string.search_use_suggestion),
                onLongClick = onFill,
                onClick = onClick,
            )
            .padding(start = if (art != null) 8.dp else 14.dp),
    ) {
        if (art != null) {
            AuraCover(
                thumbnailUrl = art.thumbnail,
                size = 28.dp,
                seed = art.id,
                shape = auraTypeVisual(art).shape,
                decodeTo = 96,
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = AuraType.Chip.copy(fontWeight = FontWeight.Normal),
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f, fill = false),
        )
        // The old suggestion row's ↖ (copy it into the field instead of searching it), still on screen: hiding is losing.
        AuraIconButton(
            icon = AuraIcons.ArrowUpLeft,
            contentDescription = stringResource(R.string.search_use_suggestion),
            onClick = onFill,
            size = 14.dp,
            tint = AuraPalette.OnGroundMuted,
        )
    }
}

/**
 * The TOP RESULT card. An artist: its photo, its name, «Aleatorio» and «Mix» (the artist page's shuffle and radio); its 3 songs
 * are the rows right under the card. A song, video, album or playlist: a big cover and «Reproducir». Tap opens / plays it as
 * its row does, a long press opens its menu (in a wide window both select it for the detail half).
 */
@Composable
private fun AuraLiveTopResult(
    item: YTItem,
    selected: Boolean,
    onOpen: () -> Unit,
    onMenu: () -> Unit,
    onPlay: (() -> Unit)?,
    onShuffle: (() -> Unit)?,
    onMix: (() -> Unit)?,
    /** Row 1110 (Buscar «C · Dial»): the first segment of the «MEJOR RESULTADO» group, its title moved to the group's. */
    grouped: Boolean = false,
    /** With [grouped]: no songs follow the card in its group. */
    groupLast: Boolean = true,
) {
    val visual = auraTypeVisual(item)
    val coverSize = when {
        item is ArtistItem -> 96.dp
        visual.ratio != 1f -> 160.dp
        else -> 104.dp
    }
    // Owner 2026-12-12 («hay mucho cristal»): in the new design the top result is a solid card, its edge only for the selection.
    val solid = rememberAuraNewHomeScale() != null
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = if (grouped) 0.dp else 8.dp)
            .clip(if (grouped) RoundedCornerShape(0.dp) else AuraShapes.Card)
            .then(
                when {
                    grouped -> Modifier.auraSearchSolidSegment(first = true, last = groupLast, dividerInset = AuraSearchPlateInset)
                    selected -> Modifier
                        .background(if (solid) AuraSearchSolidFill else AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.Teal, AuraShapes.Card)
                    solid -> Modifier.background(AuraSearchSolidFill)
                    auraBitChordGlass() -> Modifier.auraTopControlGlass(AuraShapes.Card)
                    else -> Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
                },
            )
            .combinedClickable(
                onClickLabel = item.title,
                role = Role.Button,
                onLongClick = onMenu,
                onClick = onOpen,
            )
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AuraCover(
                thumbnailUrl = iad1tya.echo.music.utils.rememberSearchArtistPhoto(item),
                size = coverSize,
                seed = item.id,
                shape = visual.shape,
                ratio = visual.ratio,
                decodeTo = 384,
                generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },
                listArt = item is PlaylistItem,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                if (!grouped) {
                    Text(
                        text = stringResource(R.string.top_result).uppercase(Locale.ROOT),
                        style = AuraType.SectionLabel,
                        color = AuraPalette.Teal,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                    Spacer(Modifier.height(4.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.explicit) {
                        AuraExplicitBadge()
                        Spacer(Modifier.width(6.dp))
                    }
                    Text(
                        text = item.title,
                        style = AuraType.PlayerTitle,
                        color = AuraPalette.OnGround,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                    )
                }
                auraSearchYtSubtitle(item)?.let { subtitle ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = subtitle,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                }
            }
        }
        if (onPlay != null || onShuffle != null || onMix != null) {
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                if (onPlay != null) {
                    AuraDetailActionButton(
                        icon = AuraIcons.Play,
                        label = stringResource(R.string.play),
                        onClick = onPlay,
                        accent = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onShuffle != null) {
                    AuraDetailActionButton(
                        icon = AuraIcons.Shuffle,
                        label = stringResource(R.string.shuffle),
                        onClick = onShuffle,
                        accent = false,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (onMix != null) {
                    AuraDetailActionButton(
                        icon = AuraIcons.Radio,
                        label = stringResource(R.string.aura_live_search_mix),
                        onClick = onMix,
                        accent = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** A library match as the library panel draws it: a song (with its menu), or an album, artist or list with its type. */
@Composable
private fun AuraLiveLibraryRow(
    item: LocalItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMenu: (() -> Unit)?,
    /** Row 1110: inside a Buscar «C · Dial» plate the content keeps [AuraSearchPlateInset] from the plate's edge. */
    inset: Dp = AuraSpacing.Gutter,
) {
    when (item) {
        is Song -> AuraSongRow(
            title = item.song.title,
            subtitle = item.artists.joinToString { it.name },
            thumbnailUrl = item.song.thumbnailUrl,
            seed = item.id,
            isActive = isActive,
            isPlaying = isPlaying,
            liked = item.song.liked,
            explicit = item.song.explicit,
            inLibrary = item.song.inLibrary != null,
            downloadId = item.id,
            format = item.format,
            swipeMediaItem = item.toMediaItem(),
            onClick = onClick,
            onLongClick = onMenu,
            onMenuClick = onMenu,
            modifier = Modifier.padding(horizontal = inset),
        )

        is Album -> {
            val visual = auraTypeVisual(AuraContentKind.Album)
            AuraSongRow(
                title = item.album.title,
                subtitle = "${visual.label} · ${item.artists.joinToString { it.name }}",
                thumbnailUrl = item.album.thumbnailUrl,
                seed = item.id,
                isActive = isActive,
                isPlaying = isPlaying,
                artworkShape = visual.shape,
                artworkSize = visual.rowWidth,
                typeChip = visual.label,
                onClick = onClick,
                modifier = Modifier.padding(horizontal = inset),
            )
        }

        is Artist -> {
            val visual = auraTypeVisual(AuraContentKind.Artist)
            AuraSongRow(
                title = item.artist.name,
                subtitle = pluralStringResource(R.plurals.n_song, item.songCount, item.songCount),
                thumbnailUrl = iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist),
                seed = item.id,
                artworkShape = visual.shape,
                artworkSize = visual.rowWidth,
                typeChip = visual.label,
                onClick = onClick,
                modifier = Modifier.padding(horizontal = inset),
            )
        }

        is Playlist -> {
            val visual = auraTypeVisual(AuraContentKind.Playlist)
            AuraSongRow(
                title = item.playlist.name,
                subtitle = "${visual.label} · " + pluralStringResource(R.plurals.n_song, item.songCount, item.songCount),
                thumbnailUrl = item.thumbnails.firstOrNull(),
                seed = item.id,
                artworkShape = visual.shape,
                artworkSize = visual.rowWidth,
                generated = auraGeneratedCoverFor(item.playlist),
                listArt = item.playlist.thumbnailUrl != null,
                onClick = onClick,
                modifier = Modifier.padding(horizontal = inset),
            )
        }
    }
}

/** Row 2040: a library match opened from the search. A playlist, or a song or album with no artist, teaches nothing. */
private fun learnLibraryPick(context: android.content.Context, item: LocalItem, query: String) {
    val artist = when (item) {
        is Song -> item.artists.firstOrNull()
        is Album -> item.artists.firstOrNull()
        is Artist -> item.artist
        is Playlist -> null
    } ?: return
    SearchMemory.openedArtist(context, artist.name, artist.id, if (item is Artist) artist.thumbnailUrl else null, query)
}
