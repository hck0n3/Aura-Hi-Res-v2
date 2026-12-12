package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.graphics.graphicsLayer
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

    // Tapping a result hides the keyboard, then does what the results page does with it.
    val openItem: (YTItem) -> Unit = { item ->
        keyboardController?.hide()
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
        val songs = state.library.filterIsInstance<Song>().map { it.toMediaItem() }
        val index = songs.indexOfFirst { it.mediaId == song.id }
        playerConnection.playQueue(
            if (index >= 0) {
                ListQueue(title = context.getString(R.string.queue_searched_songs), items = songs, startIndex = index)
            } else {
                ListQueue(title = context.getString(R.string.queue_searched_songs), items = listOf(song.toMediaItem()))
            },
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
            picked = it
        }

        val ytRow: @Composable (YTItem) -> Unit = { item ->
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
                )
            }
        }

        val libraryRow: @Composable (LocalItem) -> Unit = { item ->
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
                        when (item) {
                            is Song -> if (active) playerConnection.togglePlayPause() else playLibrarySong(item)
                            is Album -> navController.navigateOnce("album/${item.id}")
                            is Artist -> navController.navigateOnce("artist/${item.id}")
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
                )
            }
        }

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
                            AuraSearchHistoryHeader(onClearAll = { database.query { clearSearchHistory() } })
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
                            item(key = "aura_live_top", contentType = "aura_live_top") {
                                val artist = top as? ArtistItem
                                AuraLiveTopResult(
                                    item = top,
                                    selected = picked.isYt(top),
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
                                            playerConnection.playQueue(YouTubeQueue(endpoint))
                                        }
                                    },
                                    onMix = artist?.radioEndpoint?.takeIf { !isGuest }?.let { endpoint ->
                                        {
                                            ActionLog.tap(ActionId.SEARCH_LIVE_TOP_MIX)
                                            keyboardController?.hide()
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
                                ytRow(song)
                            }
                        }

                        if (library.isNotEmpty()) {
                            item(key = "aura_live_library_header", contentType = "aura_live_section") {
                                AuraSectionHeader(title = stringResource(R.string.from_your_library))
                            }
                            items(library, key = { "aura_live_library_${it.id}" }, contentType = { it::class }) { item ->
                                libraryRow(item)
                            }
                        }

                        auraLiveSection("artists", R.string.filter_artists, sections.artists, ytRow)
                        auraLiveSection("albums", R.string.filter_albums, sections.albums, ytRow)
                        auraLiveSection("playlists", R.string.filter_playlists, sections.playlists, ytRow)
                        auraLiveSection("songs", R.string.filter_songs, sections.songs, ytRow)
                        auraLiveSection("videos", R.string.filter_videos, sections.videos, ytRow)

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
            if (searchable) {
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

/** One «Todo» section: its header, then its rows. Nothing when the answer has none of that type. */
private fun LazyListScope.auraLiveSection(name: String, titleRes: Int, items: List<YTItem>, row: @Composable (YTItem) -> Unit) {
    if (items.isEmpty()) return
    item(key = "aura_live_section_$name", contentType = "aura_live_section") {
        AuraSectionHeader(title = stringResource(titleRes))
    }
    items(items, key = { "aura_live_${name}_${it.id}" }, contentType = { it::class }) { item -> row(item) }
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
            icon = AuraIcons.ChevronRight,
            contentDescription = stringResource(R.string.search_use_suggestion),
            onClick = onFill,
            size = 14.dp,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.graphicsLayer { rotationZ = -135f },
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
            .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp)
            .clip(AuraShapes.Card)
            .then(
                when {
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
                thumbnailUrl = item.thumbnail,
                size = coverSize,
                seed = item.id,
                shape = visual.shape,
                ratio = visual.ratio,
                decodeTo = 384,
                generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.top_result).uppercase(Locale.ROOT),
                    style = AuraType.SectionLabel,
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                Spacer(Modifier.height(4.dp))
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
            modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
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
                modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
            )
        }

        is Artist -> {
            val visual = auraTypeVisual(AuraContentKind.Artist)
            AuraSongRow(
                title = item.artist.name,
                subtitle = pluralStringResource(R.plurals.n_song, item.songCount, item.songCount),
                thumbnailUrl = item.artist.thumbnailUrl,
                seed = item.id,
                artworkShape = visual.shape,
                artworkSize = visual.rowWidth,
                typeChip = visual.label,
                onClick = onClick,
                modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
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
                typeChip = visual.label,
                generated = auraGeneratedCoverFor(item.playlist),
                onClick = onClick,
                modifier = Modifier.padding(horizontal = AuraSpacing.Gutter),
            )
        }
    }
}
