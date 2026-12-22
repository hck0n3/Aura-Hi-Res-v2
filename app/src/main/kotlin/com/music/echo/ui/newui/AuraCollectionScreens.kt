package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.navigation.NavController
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.MyTopFilter
import iad1tya.echo.music.constants.SongSortDescendingKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.constants.SongSortTypeKey
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ExoDownloadService
import iad1tya.echo.music.playback.PlayerConnection
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.DraggableScrollbar
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.CachePlaylistMenu
import iad1tya.echo.music.ui.menu.SelectionSongMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.TopPlaylistMenu
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.rememberIsWideLayout
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.CachePlaylistViewModel
import iad1tya.echo.music.viewmodels.TopPlaylistViewModel
import java.time.LocalDateTime
import java.util.Locale
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * # Auto-colecciones — "Interfaz nueva"
 *
 * Three classic screens draw the SAME thing: a cover, a title, Aleatorio / Reproducir / ⋯, a sort
 * control and a flat list of [Song] rows with search, multi-select and a per-row ⋯.
 *
 *  · `auto_playlist/{playlist}` — Descargado / Me gusta / Subidas / Exportado ([AuraAutoPlaylistScreen]).
 *  · `cache_playlist/{playlist}` — En caché ([AuraCachePlaylistScreen]).
 *  · `top_playlist/{top}` — Mi Top N ([AuraTopPlaylistScreen]).
 *
 * The audit found the first one redesigned and the other two still classic, so inside ONE feature some
 * lists looked new and others old. They could not be collapsed into a single call of
 * [AuraAutoPlaylistScreen] with different arguments — each has its OWN ViewModel
 * ([iad1tya.echo.music.viewmodels.AutoPlaylistViewModel] / [CachePlaylistViewModel] /
 * [TopPlaylistViewModel]), its own sheet ([iad1tya.echo.music.ui.menu.AutoPlaylistMenu] /
 * [CachePlaylistMenu] / [TopPlaylistMenu]) and, in Mi Top's case, a "sort" that is really a PERIOD
 * filter with no direction. What they CAN share is the shape, so the shape lives here once
 * ([AuraSongCollectionScaffold]) and the three screens are thin bindings on top of it. One dialect,
 * three screens, one place to fix.
 *
 * ## Presentation only
 * Every list, order, filter and action below is the classic one: the same `hiltViewModel()`, the same
 * `"AP:"` shuffle-memory context ids (so the user keeps one no-repeat memory), the same [SongMenu] / [SelectionSongMenu] / per-collection sheets, the same
 * `DownloadService` calls.
 */

// ── The shared shape ──────────────────────────────────────────────────────────────────────────────

/**
 * The body of an auto-collection screen.
 *
 * @param songs `null` while the collection is still loading — nothing is drawn, exactly as the classic
 *   screens do. An EMPTY list is a real "there is nothing here" and draws the empty state.
 * @param contextId the "Aleatorio mejorado" bucket. Always the classic `"AP:…"` id of the collection.
 * @param sortItem drawn as a list item above the rows; it receives the FILTERED list so it can print
 *   the visible count. Null for a collection with no sort control.
 * @param extraItems rows inserted between the header and the sort control (the Descargado screen's
 *   storage card and in-flight downloads). [extraItemsPresent] tells the empty state that those rows
 *   exist, so a collection with zero songs but an active download is not called empty.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AuraSongCollectionScaffold(
    title: String,
    songs: List<Song>?,
    contextId: String?,
    aboutTitleRes: Int,
    aboutText: String,
    onBack: () -> Unit,
    onHeaderMenu: () -> Unit,
    onSongMenu: (Song) -> Unit,
    modifier: Modifier = Modifier,
    queueTitle: String = title,
    coverUrl: String? = songs?.firstOrNull()?.song?.thumbnailUrl,
    showDownloadTick: Boolean = true,
    canRefresh: Boolean = false,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    sortItem: (@Composable (List<Song>) -> Unit)? = null,
    extraItemsPresent: Boolean = false,
    extraItems: (LazyListScope.(isSearching: Boolean) -> Unit)? = null,
    /** Overrides the default "playlist is empty" copy (e.g. Exported videos CTA). */
    emptyText: String? = null,
    /** P22A: the empty state's ONE next step — an action that already exists elsewhere (see [AuraEmpty]). */
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    /** Use [R.plurals.n_video] in the header count (exported videos). */
    useVideoCount: Boolean = false,
    /** 16:9 header cover; rows open in video mode, long press = the menu (exported videos). */
    videoPosterLayout: Boolean = false,
    /** Owner 2026-12-12: the suggestions at the foot (none without it). */
    navController: NavController? = null,
) {
    // Row 1080 (owner 2026-12-12, «las portadas de las playlist… tienen que salir con el mismo estilo de las portadas de los
    // álbumes», «Todas las listas»), reversing row 1044 here: the new design draws these lists (Me gusta, Descargadas, Más escuchadas, Caché, automatic lists), as his own lists, so going from one to the other never changes design, as the album's release page
    // (row 1030, LocalAuraBitChordRelease) — the framed, centred sleeve, never the full-screen cover.
    if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAuraBitChordRelease provides true) {
            AuraSongCollectionScaffold(
                title = title,
                songs = songs,
                contextId = contextId,
                aboutTitleRes = aboutTitleRes,
                aboutText = aboutText,
                onBack = onBack,
                onHeaderMenu = onHeaderMenu,
                onSongMenu = onSongMenu,
                modifier = modifier,
                queueTitle = queueTitle,
                coverUrl = coverUrl,
                showDownloadTick = showDownloadTick,
                canRefresh = canRefresh,
                isRefreshing = isRefreshing,
                onRefresh = onRefresh,
                sortItem = sortItem,
                extraItemsPresent = extraItemsPresent,
                extraItems = extraItems,
                emptyText = emptyText,
                emptyActionLabel = emptyActionLabel,
                onEmptyAction = onEmptyAction,
                useVideoCount = useVideoCount,
                videoPosterLayout = videoPosterLayout,
                navController = navController,
            )
        }
        return
    }
    val bitChordRelease = LocalAuraBitChordRelease.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isTvOrCar = rememberIsTvOrCar()
    val database = iad1tya.echo.music.LocalDatabase.current
    val syncUtils = iad1tya.echo.music.LocalSyncUtils.current

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    AuraPageGround(coverUrl)
    // Row 1205 (review 2): at screen level, not in the foot's list item: the item leaves composition when scrolled away and would
    // come back with no page, its shelf popping in above «Seguir escuchando» again.
    val footerPage = rememberFooterPage<Song>(if (bitChordRelease && navController != null) songs.orEmpty() else emptyList()) { it.asFooterSong() }

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    // Row 1030: on the release page the field is a list item and focuses itself once attached (searchFocusPending).
    var searchFocusPending by remember { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        if (isSearching && !bitChordRelease) focusRequester.requestFocus()
        searchFocusPending = isSearching && bitChordRelease
    }

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<String>, String>(
            save = { it.toList() },
            restore = { it.toMutableStateList() },
        ),
    ) { mutableStateListOf<String>() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = ""
        }
    } else if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    val shufflePlayedSet = rememberPlayedShuffleSet(contextId)
    val likeLength = remember(songs) { songs?.sumOf { it.song.duration } ?: 0 }

    // Same filter the classic screens apply: title OR any artist name.
    val filteredSongs = remember(songs, query) {
        if (query.isEmpty()) songs ?: emptyList()
        else songs?.filter { song ->
            song.song.title.contains(query, true) ||
                song.artists.any { it.name.contains(query, true) }
        } ?: emptyList()
    }

    LaunchedEffect(filteredSongs) {
        selection.toList().forEach { songId ->
            if (filteredSongs.none { it.id == songId }) selection.remove(songId)
        }
    }

    // Wide pane only: genre column. The genre is the ARTIST's (on-device GenreCache), never guessed.
    val trackGenres = rememberAuraTrackGenres(
        remember(filteredSongs) { filteredSongs.mapNotNull { it.artists.firstOrNull()?.name } },
    )
    val showGenreColumn = remember(trackGenres, filteredSongs) {
        trackGenres.anyKnown(filteredSongs) { song -> song.artists.map { it.name } }
    }
    val artworkSlot = rememberAuraAppleArtworkSlot(remember(filteredSongs, videoPosterLayout) { videoPosterLayout || filteredSongs.any { it.song.isVideo } })

    val listState = rememberLazyListState()
    // Row 876: in two columns the header has a list of its own (the hero's parallax follows it there).
    val headerListState = rememberLazyListState()
    // Opens on the cover, never scrolled past it: Descargado puts its cards in the list before the songs (and the header)
    // arrive, and the header inserted above them would otherwise push the page down (see AuraOpenAtTop).
    AuraOpenAtTop(listState)
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }
    val pullRefreshState = rememberPullToRefreshState()
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    // Row 876 (plan, phase 1 item 4): a pane wide enough for two columns keeps the phone header (cover, title, buttons,
    // «Acerca de») in a left column that stays in view; the extra cards, the sort bar and the songs scroll on their own in
    // the right one. Only with songs and outside the search, as the header itself.
    val headerWidth = rememberAuraDetailHeaderWidth()?.takeIf { songs?.isNotEmpty() == true && !isSearching }
    val heroListState = if (headerWidth != null) headerListState else listState
    // Row 1064: BitChord's top blur stays over the list while it scrolls; not while the inline search field holds the top.
    val topFadeOn = !bitChordRelease && auraDetailTopFadeOn() && songs != null && !isSearching
    val fadeHaze = if (bitChordRelease || topFadeOn) rememberAuraTopFadeHazeState(phoneDetail = topFadeOn || bitChordRelease && auraDetailTopFadeOn()) else null
    if (bitChordRelease) {
        // BitChord brings the opened field up under the top bar (its SEARCH_ITEM_INDEX, offset by topBarContentPadding).
        val topPadPx = with(androidx.compose.ui.platform.LocalDensity.current) { auraTopBarContentPadding().roundToPx() }
        LaunchedEffect(isSearching) {
            if (isSearching && songs?.isNotEmpty() == true) {
                listState.animateScrollToItem(if (headerWidth == null) 1 else 0, -topPadPx)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 0.40f)
            .then(
                if (canRefresh) {
                    Modifier.pullToRefresh(
                        state = pullRefreshState,
                        isRefreshing = isRefreshing,
                        onRefresh = onRefresh,
                    )
                } else Modifier,
            ),
    ) {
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
            listState = listState,
            headerListState = headerListState,
            contentPadding = if (isSearching) {
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            } else if (songs?.isNotEmpty() == true) {
                // Top = 0: the header wears the album/playlist hero, which is full-bleed and scrolls under the status bar
                // (owner 2026-10-19: «las portadas de me gusta, mp3 exportados, mi top, descargados y en caché sean como las
                // de las listas»). The empty state keeps the inset: it has no hero to hold the top.
                LocalPlayerAwareWindowInsets.current
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    .asPaddingValues()
            } else {
                LocalPlayerAwareWindowInsets.current.asPaddingValues()
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxSize()
                .auraTopFadeSource(fadeHaze),
            header = header@{
            // Still loading: nothing is drawn, exactly as the classic screens do. Bound to a local so
            // every nested lambda below reads the same non-null list without a smart cast.
            val list = songs ?: return@header

            if (list.isEmpty() && !extraItemsPresent) {
                item(key = "aura_coll_empty", contentType = "aura_coll_empty") {
                    AuraEmpty(
                        text = emptyText ?: stringResource(R.string.playlist_is_empty),
                        modifier = Modifier.animateItem(),
                        actionLabel = emptyActionLabel,
                        onAction = onEmptyAction,
                    )
                }
            }

            if (list.isNotEmpty() && (!isSearching || bitChordRelease)) {
                item(key = "aura_coll_header", contentType = "aura_coll_header") {
                    AuraCollectionHeader(
                        name = title,
                        queueTitle = queueTitle,
                        songs = list,
                        likeLength = likeLength,
                        contextId = contextId,
                        coverUrl = coverUrl,
                        aboutTitleRes = aboutTitleRes,
                        aboutText = aboutText,
                        onMenu = onHeaderMenu,
                        onSearch = { isSearching = true },
                        useVideoCount = useVideoCount,
                        videoPosterLayout = videoPosterLayout,
                        listState = heroListState,
                        modifier = Modifier.animateItem(),
                    )
                }
            }
            },
        ) {
            val list = songs ?: return@AuraDetailColumns

            if (bitChordRelease && isSearching && list.isNotEmpty()) {
                // Row 1030: BitChord's search field, right under the header.
                item(key = "aura_coll_search", contentType = "aura_coll_search") {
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

            extraItems?.invoke(this, isSearching)

            if (list.isNotEmpty()) {
                if (sortItem != null) {
                    item(key = "aura_coll_sort", contentType = "aura_coll_sort") { sortItem(filteredSongs) }
                }

                // Searching with no match is NOT an empty collection — the classic "En caché" screen is
                // the only one of the three that says so today; all three do now.
                if (isSearching && filteredSongs.isEmpty()) {
                    item(key = "aura_coll_no_results", contentType = "aura_coll_no_results") {
                        AuraEmpty(
                            text = stringResource(R.string.no_results_found),
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }

            itemsIndexed(
                items = filteredSongs,
                // Unique by construction: every source list is a set of distinct songs keyed by the
                // song's own primary key (most-played rows, a cache-key set, a DB relation).
                key = { _, song -> song.id },
            ) { index, song ->
                val selected = song.id in selection
                val onCheckedChange: (Boolean) -> Unit = { checked ->
                    if (checked) selection.add(song.id) else selection.remove(song.id)
                }
                val dimmed = (song.id in shufflePlayedSet || song.song.totalPlayTime > 0L) &&
                    song.id != mediaMetadata?.id
                // Row 957: every exported video is an MP4, whatever the song it came from.
                val videoRow = videoPosterLayout || song.song.isVideo
                val playFromFiltered = {
                        when {
                            inSelectMode -> onCheckedChange(!selected)
                            song.song.id == mediaMetadata?.id -> {
                                playerConnection.togglePlayPause()
                                if (videoPosterLayout) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)
                            }
                            else -> {
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = queueTitle,
                                        items = filteredSongs.map { it.toMediaItem() },
                                        startIndex = filteredSongs.indexOfFirst { it.id == song.id },
                                        contextId = contextId,
                                    ),
                                )
                                // Exported videos: always open in video mode; user can switch to audio later.
                                if (videoPosterLayout) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)
                            }
                        }
                }

                    // Row 506: the like / add-to-a-list swipe of the albums and artists' songs, also here (Me gusta, Descargadas,
                    // Mi top, En caché…): these are the lists the Biblioteca pins, and they had no such gesture.
                    var showSwipeAddToPlaylist by rememberSaveable(song.id) { mutableStateOf(false) }
                    AddToPlaylistDialog(
                        isVisible = showSwipeAddToPlaylist,
                        songIdsForMembership = listOf(song.id),
                        onGetSong = { listOf(song.id) },
                        onDismiss = { showSwipeAddToPlaylist = false },
                    )
                    AuraLibrarySwipeActionsBox(
                        modifier = Modifier.animateItem(),
                        // Row 957: «Vídeos exportados» keeps only its own actions (its menu shares or exports), as on its posters.
                        enabled = !inSelectMode && !videoPosterLayout,
                        liked = song.song.liked,
                        onToggleLike = {
                            val toggled = song.song.toggleLike()
                            database.query {
                                update(toggled)
                                syncUtils.likeSong(toggled)
                            }
                        },
                        onAddToPlaylist = { showSwipeAddToPlaylist = true },
                    ) {
                    AuraAppleListRowFrame(
                        showDivider = index < filteredSongs.lastIndex,
                        dividerInset = auraAppleDividerInset(videoRow, artworkSlot),
                    ) {
                    AuraSongRow(
                        title = song.song.title,
                        subtitle = song.artists.joinToString { it.name },
                        thumbnailUrl = song.song.thumbnailUrl,
                        seed = song.id,
                        isActive = song.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        liked = song.song.liked,
                        explicit = song.song.explicit,
                        // Row 348 (C2 audit §9.12): the classic rows showed «en biblioteca»; this was hard-coded off.
                        inLibrary = song.song.inLibrary != null,
                        downloadId = song.id.takeIf { showDownloadTick },
                        // Row 348: swipe → «Reproducir a continuación» / «Añadir a la cola» (setting «Deslizar
                        // canción»), as in the classic lists and Aura's Biblioteca > Canciones.
                        swipeMediaItem = song.toMediaItem().takeIf { !inSelectMode && !videoPosterLayout },
                        format = song.format,
                        playedInShuffle = dimmed,
                        artworkSize = auraAppleArtworkWidth(videoRow),
                        artworkRatio = auraAppleArtworkRatio(videoRow),
                        artworkSlotWidth = artworkSlot,
                        selected = selected.takeIf { inSelectMode },
                        onSelectedChange = if (inSelectMode) onCheckedChange else null,
                        durationLabel = auraAppleDurationLabel(song.song.duration.takeIf { it > 0 }),
                        showQualityBadge = false,
                        appleLayout = true,
                        genre = trackGenres.of(song.artists.map { it.name }),
                        showGenreColumn = showGenreColumn,
                        onClick = click@{
                            // Row 957: «Vídeos exportados» keeps its posters' tap (the list shown, in video mode).
                            if (videoPosterLayout) { ActionLog.tap(ActionId.COLL_VIDEO); playFromFiltered(); return@click }
                            ActionLog.tap(ActionId.COLL_SONG)
                            when {
                                inSelectMode -> onCheckedChange(!selected)
                                song.song.id == mediaMetadata?.id -> playerConnection.togglePlayPause()
                                else -> playerConnection.playQueue(
                                    ListQueue(
                                        title = queueTitle,
                                        items = list.map { it.toMediaItem() },
                                        startIndex = list.indexOfFirst { it.id == song.id },
                                        contextId = contextId,
                                    ),
                                )
                            }
                        },
                        onLongClick = longClick@{
                            if (videoPosterLayout) {
                                ActionLog.tap(ActionId.COLL_VIDEO_MENU)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                if (inSelectMode) onCheckedChange(!selected) else onSongMenu(song)
                                return@longClick
                            }
                            ActionLog.tap(ActionId.COLL_SONG_SELECT)
                            if (!inSelectMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                inSelectMode = true
                                onCheckedChange(true)
                            }
                        },
                        onMenuClick = if (inSelectMode) null else {
                            { onSongMenu(song) }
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
            // Owner 2026-12-12 («siempre tiene que haber abajo contenido sugerido»): the foot always ends with suggestions.
            val footSongs = songs
            if (bitChordRelease && navController != null && !isSearching && !inSelectMode && !footSongs.isNullOrEmpty()) {
                item(key = "aura_coll_suggested", contentType = "aura_coll_suggested") {
                    AuraSuggestedFooter(
                        footerPage = footerPage,
                        withOnline = true,
                        excludeIds = emptySet(),
                        navController = navController,
                        modifier = Modifier.animateItem(),
                    )
                }
            }

            item(key = "aura_coll_tail", contentType = "aura_coll_tail") { Spacer(Modifier.height(50.dp)) }
        }
        }

        if (topFadeOn) {
            AuraListTopFade(hazeState = fadeHaze, listState = listState, modifier = Modifier.align(Alignment.TopCenter))
        }

        DraggableScrollbar(
            modifier = Modifier
                .padding(
                    LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime).asPaddingValues(),
                )
                .align(Alignment.CenterEnd),
            scrollState = listState,
            // In two columns the header is in the other list: only the sort bar sits above the songs here.
            headerItems = if (headerWidth != null) 1 else 2,
        )

        if (canRefresh) {
            AuraPullRefreshIndicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
            )
        }

        // Sticky chrome: back only (owner: no floating title + lupa on liked/downloads/cache/top).
        // Search lives in the scrolling [AuraCollectionHeader], same as local/online playlists.
        AuraDetailTopBar(
            listState = listState,
            title = title,
            onBack = {
                when {
                    isSearching -> {
                        isSearching = false
                        query = ""
                        focusManager.clearFocus()
                    }
                    inSelectMode -> onExitSelectionMode()
                    else -> onBack()
                }
            },
            inSelectMode = inSelectMode,
            selectionCount = selection.size,
            // Never force the sticky title plate while searching — it covers the search field
            // and results (owner: New UI playlists / liked / downloads / cache / exported).
            forceOpaque = false,
            pinTitleOnScroll = false,
            topFadeHaze = fadeHaze,
            // Row 1030: the header's Search and ⋯ ride in the top bar's pill on the release page.
            actions = if (bitChordRelease && songs?.isNotEmpty() == true) {
                {
                    AuraIconButton(
                        icon = if (isSearching) AuraReleaseCloseIcon else AuraIcons.Search,
                        contentDescription = stringResource(if (isSearching) R.string.close else R.string.search),
                        onClick = {
                            ActionLog.tap(ActionId.COLL_SEARCH)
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
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.cd_collection_more_options),
                        onClick = { ActionLog.tap(ActionId.COLL_MORE); onHeaderMenu() },
                        size = 20.dp,
                    )
                }
            } else null,
            selectionActions = {
                Checkbox(
                    checked = selection.size == filteredSongs.size && selection.isNotEmpty(),
                    onCheckedChange = {
                        if (selection.size == filteredSongs.size) {
                            selection.clear()
                        } else {
                            selection.clear()
                            selection.addAll(filteredSongs.map { it.id })
                        }
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = AuraPalette.Teal,
                        uncheckedColor = AuraPalette.OnGroundDisabled,
                        checkmarkColor = AuraPalette.OnAccent,
                    ),
                )
                AuraIconButton(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.cd_selection_actions),
                    enabled = selection.isNotEmpty(),
                    onClick = {
                        ActionLog.tap(ActionId.COLL_SELECTION_MENU)
                        menuState.show {
                            SelectionSongMenu(
                                songSelection = filteredSongs.filter { it.id in selection },
                                onDismiss = menuState::dismiss,
                                clearAction = onExitSelectionMode,
                            )
                        }
                    },
                    size = 20.dp,
                )
            },
        )
    }
}

// ── Cabecera de la colección ──────────────────────────────────────────────────────────────────────

/**
 * «Aleatorio» of an automatic list, once its lap question is answered: the songs not heard in this lap first, as one
 * shuffled queue on the list's shuffle context. Shared by the header below and the TV page of these lists (ui/tv).
 */
internal fun auraStartSongCollectionShuffle(
    playerConnection: PlayerConnection,
    queueTitle: String,
    songs: List<Song>,
    contextId: String?,
    shufflePlayed: Set<String>,
    resetMemory: Boolean,
) {
    val seedIds = ShuffleContexts.seedPlayedIds(
        resetMemory = resetMemory,
        songIds = songs.map { it.id },
        shufflePlayed = shufflePlayed,
        playTimeMs = { id -> songs.firstOrNull { it.id == id }?.song?.totalPlayTime ?: 0L },
    )
    val ordered = if (resetMemory) {
        songs.shuffled()
    } else {
        val (unheard, heard) = songs.partition { it.id !in seedIds }
        unheard.shuffled() + heard.shuffled()
    }
    playerConnection.playQueue(
        ListQueue(
            title = queueTitle,
            items = ordered.map { it.toMediaItem() },
            contextId = contextId,
            startShuffled = true,
            seedPlayedIds = seedIds,
        ),
    )
}

/**
 * Cover, title, Aleatorio / Reproducir / ⋯, the count line, the "Aleatorio mejorado" pill and the
 * "Acerca de" block — the classic headers' contents, in the new language.
 *
 * The cover is the OWN LISTS' and the albums' design (owner 2026-10-19: *«las portadas de las canciones que me gustan, mp3
 * exportados, mi top, descargados, en caché sean como las de las listas, plegado y desplegado»*): on a phone the full-bleed
 * [AuraAlbumHero] that dissolves into the page, with the cover of the collection's first song (row 1236: one cover, no mosaic); on a wide
 * pane ([AURA_WIDE_HERO_MIN_WIDTH]) [AuraWideTop], the cover on the left and the title and buttons on its right. Both are the
 * composables the local playlist screen uses, not copies.
 *
 * The shuffle button is the SAME [rememberShuffleMemoryPrompt] + unplayed-first ordering the classic
 * headers use; re-deriving it would have given these screens a shuffle that behaves differently from
 * the identical button one tab away.
 */
@Composable
internal fun AuraCollectionHeader(
    name: String,
    songs: List<Song>,
    likeLength: Int,
    contextId: String?,
    coverUrl: String?,
    aboutTitleRes: Int,
    aboutText: String,
    onMenu: () -> Unit,
    onSearch: () -> Unit,
    listState: LazyListState,
    modifier: Modifier = Modifier,
    queueTitle: String = name,
    useVideoCount: Boolean = false,
    videoPosterLayout: Boolean = false,
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val isTvOrCar = rememberIsTvOrCar()
    val countPlural = if (useVideoCount) R.plurals.n_video else R.plurals.n_song
    val seed = contextId ?: name

    // Row 1236 (owner 2026-12-14: «No quiero cuadrícula en las listas solo quiero una sola portada» → «Sí, en todas»): ONE cover,
    // the caller's [coverUrl] when it is set, else the collection's first song's; none → the brand placeholder gradient (AuraCover
    // draws it from the seed), never an empty square.
    val covers = remember(songs, coverUrl) {
        buildList {
            coverUrl?.let { add(it) }
            songs.forEach { song -> song.song.thumbnailUrl?.let { add(it) } }
        }.take(1)
    }

    val cover: @Composable BoxScope.(Dp) -> Unit = { coverSize -> AuraCollectionCover(covers, coverSize, seed) }

    if (LocalAuraBitChordRelease.current) {
        // Row 1030: BitChord's release header for a list that lives on this device — its pair Play · Aleatorio; Search and
        // ⋯ are in the top bar's pill.
        val playedForStart = rememberPlayedShuffleSet(contextId)
        val startShuffle: (Boolean) -> Unit = { resetMemory ->
            auraStartSongCollectionShuffle(playerConnection, queueTitle, songs, contextId, playedForStart, resetMemory)
        }
        val onShuffleClick = rememberShuffleMemoryPrompt(
            contextId = contextId,
            playedCount = songs.count { it.id in playedForStart },
            totalCount = songs.size,
            onShuffle = startShuffle,
        )
        val meta = listOfNotNull(
            pluralStringResource(countPlural, songs.size, songs.size),
            likeLength.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) },
        ).joinToString(" · ")
        Column(modifier.fillMaxWidth()) {
            AuraBitChordReleaseHeader(
                title = name,
                credit = null,
                meta = meta,
                topPadding = auraReleaseHeaderTop(),
                sleeve = { side -> AuraCollectionCover(covers, side, seed) },
                actions = {
                    AuraReleasePill(
                        icon = AuraIcons.Play,
                        label = stringResource(R.string.play),
                        filled = true,
                        onClick = {
                            ActionLog.tap(ActionId.COLL_PLAY)
                            playerConnection.playQueue(
                                ListQueue(
                                    title = queueTitle,
                                    items = songs.map { it.toMediaItem() },
                                    contextId = contextId,
                                ),
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    AuraCollectionShuffleChoice(
                        contextId = contextId,
                        queueTitle = queueTitle,
                        songs = songs,
                        played = playedForStart,
                        onShuffleClick = onShuffleClick,
                        startShuffle = startShuffle,
                        modifier = Modifier.weight(1f),
                    ) { onClick, busy, buttonModifier ->
                        AuraReleasePill(
                            icon = AuraIcons.Shuffle,
                            label = stringResource(R.string.shuffle),
                            filled = false,
                            onClick = onClick,
                            busy = busy,
                            modifier = buttonModifier,
                        )
                    }
                },
                below = if (contextId != null) {
                    {
                        val playedCount = remember(playedForStart, songs) { songs.count { it.id in playedForStart } }
                        EnhancedShuffleChip(playedCount = playedCount, total = songs.size, modifier = Modifier.padding(top = 12.dp))
                    }
                } else null,
                // Row 1134: beside the sleeve on a wide pane, under the header otherwise (as before).
                about = { wide ->
                    if (!wide) AuraReleaseAboutTitle(stringResource(aboutTitleRes))
                    AuraExpandableText(
                        text = aboutText,
                        collapsedMaxLines = 2,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = if (wide) 0.dp else AuraReleaseAboutGutter),
                    )
                },
            )
            Spacer(Modifier.height(12.dp))
        }
        return
    }

    val info: @Composable ColumnScope.(Boolean) -> Unit = { wide ->
        val sidePad = if (wide) 0.dp else AuraSpacing.Gutter
        val textPad = if (wide) 0.dp else 32.dp
        val rowArrangement = Arrangement.spacedBy(12.dp, if (wide) Alignment.Start else Alignment.CenterHorizontally)
        // Row 1064 (owner, beta9): under the phone hero the name and its line centred, in BitChord's release-header type.
        val bitChordTitle = !wide && auraBitChordChrome()

        Text(
            text = name,
            style = if (bitChordTitle) AuraBitChordHeaderType.Title else AuraType.ScreenTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(horizontal = if (bitChordTitle) AURA_BITCHORD_HEADER_GUTTER else textPad),
        )

        Spacer(Modifier.height(6.dp))

        Text(
            text = buildString {
                append(pluralStringResource(countPlural, songs.size, songs.size))
                if (likeLength > 0) {
                    append(" • ")
                    append(makeTimeString(likeLength * 1000L))
                }
            },
            style = if (bitChordTitle) AuraBitChordHeaderType.Meta else AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = if (bitChordTitle) Modifier.padding(horizontal = AURA_BITCHORD_HEADER_GUTTER) else Modifier,
        )

        // "Aleatorio mejorado · X/Y reproducidas" — feature-gated inside the shared chip, and inert
        // when this collection has no persistent memory bucket.
        if (contextId != null) {
            val playedSet = rememberPlayedShuffleSet(contextId)
            val playedCount = remember(playedSet, songs) {
                songs.count { it.id in playedSet }
            }
            EnhancedShuffleChip(
                playedCount = playedCount,
                total = songs.size,
                modifier = Modifier.padding(top = 10.dp),
                glass = auraBitChordChrome(),
            )
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            horizontalArrangement = rowArrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val playedForStart = rememberPlayedShuffleSet(contextId)
            val startShuffle: (Boolean) -> Unit = { resetMemory ->
                auraStartSongCollectionShuffle(playerConnection, queueTitle, songs, contextId, playedForStart, resetMemory)
            }
            val onShuffleClick = rememberShuffleMemoryPrompt(
                contextId = contextId,
                playedCount = songs.count { it.id in playedForStart },
                totalCount = songs.size,
                onShuffle = startShuffle,
            )

            AuraCollectionShuffleChoice(
                contextId = contextId,
                queueTitle = queueTitle,
                songs = songs,
                played = playedForStart,
                onShuffleClick = onShuffleClick,
                startShuffle = startShuffle,
                modifier = Modifier.weight(1f),
            ) { onClick, busy, buttonModifier ->
                AuraHeaderButton(
                    icon = AuraIcons.Shuffle,
                    label = stringResource(R.string.shuffle),
                    onClick = onClick,
                    accent = false,
                    busy = busy,
                    modifier = buttonModifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
            }
            AuraHeaderButton(
                icon = AuraIcons.Play,
                label = stringResource(R.string.play),
                onClick = {
                    ActionLog.tap(ActionId.COLL_PLAY)
                    playerConnection.playQueue(
                        ListQueue(
                            title = queueTitle,
                            items = songs.map { it.toMediaItem() },
                            contextId = contextId,
                        ),
                    )
                },
                accent = true,
                modifier = Modifier.weight(1f).tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
        }

        Spacer(Modifier.height(12.dp))

        // Search · Más — in the scrolling header (owner: no sticky title + lupa plate).
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
            horizontalArrangement = rowArrangement,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AuraHeaderCircleButton(
                icon = AuraIcons.Search,
                contentDescription = stringResource(R.string.search),
                onClick = { ActionLog.tap(ActionId.COLL_SEARCH); onSearch() },
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
            AuraHeaderCircleButton(
                icon = AuraIcons.More,
                contentDescription = stringResource(R.string.cd_collection_more_options),
                onClick = { ActionLog.tap(ActionId.COLL_MORE); onMenu() },
                modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
            )
        }

        Spacer(Modifier.height(18.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = sidePad),
        ) {
            AuraSectionLabel(text = stringResource(aboutTitleRes).uppercase(Locale.ROOT))
            Spacer(Modifier.height(6.dp))
            AuraExpandableText(text = aboutText, collapsedMaxLines = 3)
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        if (maxWidth >= AURA_WIDE_HERO_MIN_WIDTH) {
            AuraWideTop(
                thumbnailUrl = covers.firstOrNull(),
                seed = seed,
                lean = rememberLeanMode(),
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
                    thumbnailUrl = covers.firstOrNull(),
                    albumId = null,
                    canvasPrimaryUrl = null,
                    canvasFallbackUrl = null,
                    canvasEnabled = false,
                    isPlaying = false,
                    listState = listState,
                    seed = seed,
                    // Row 1236: one cover, never the 2×2 mosaic (row 458's, superseded).
                    mosaic = null,
                )

                info(false)
            }
        }
    }
}

/**
 * The collection's cover: the first of [covers] alone (row 1236: one cover, never a 2×2 mosaic); none → the brand placeholder
 * gradient (AuraCover draws it from the seed), never an empty square. Shared by [AuraCollectionHeader] and the TV artist list page
 * (ui/tv).
 */
@Composable
internal fun AuraCollectionCover(covers: List<String>, coverSize: Dp, seed: String) {
    // Row 1080: inside the album's sleeve, the sleeve's square corners (it clips at 12 dp) and its sharpness.
    val sleeve = LocalAuraBitChordRelease.current
    val decode = if (sleeve) auraReleaseSleeveDecode() else 512
    when (covers.size) {
        0 -> AuraCover(thumbnailUrl = null, size = coverSize, seed = seed, shape = if (sleeve) RectangleShape else AuraShapes.Artwork)
        else -> AuraCover(
            thumbnailUrl = covers[0],
            size = coverSize,
            seed = seed,
            shape = if (sleeve) RectangleShape else AuraShapes.Artwork,
            decodeTo = decode,
        )
    }
}

// ── Muebles compartidos ───────────────────────────────────────────────────────────────────────────

/**
 * The classic headers' "Acerca de" text with its Mostrar más / Mostrar menos toggle, in the new UI's
 * own colours.
 *
 * `ui/component/ExpandableText` is not reused here for one reason: it paints itself with
 * `MaterialTheme.colorScheme.onSurfaceVariant`, and these screens draw their own near-black ground
 * WITHOUT installing a Material theme. Same `R.string.show_more` / `R.string.show_less` labels, same
 * collapse behaviour.
 */
@Composable
internal fun AuraExpandableText(
    text: String,
    modifier: Modifier = Modifier,
    collapsedMaxLines: Int = 3,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var hasOverflow by rememberSaveable { mutableStateOf(false) }
    // Row 1030: BitChord's «About» text on a release page — bodyLarge Medium, the toggle in labelLarge.
    val release = LocalAuraBitChordRelease.current

    Column(modifier) {
        Text(
            text = text,
            style = if (release) {
                androidx.compose.material3.MaterialTheme.typography.bodyLarge
                    .copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            } else AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedMaxLines,
            overflow = AuraDefaultOverflow,
            onTextLayout = { result -> if (!expanded) hasOverflow = result.hasVisualOverflow },
        )
        if (hasOverflow || expanded) {
            Text(
                text = stringResource(if (expanded) R.string.show_less else R.string.show_more),
                style = if (release) androidx.compose.material3.MaterialTheme.typography.labelLarge else AuraType.Chip,
                color = AuraPalette.Teal,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier
                    .padding(top = if (release) 0.dp else 4.dp)
                    // Row 1030 review: BitChord's small toggle keeps its look with a 48 dp touch area.
                    .then(if (release) Modifier.auraReleaseTouchHeight() else Modifier)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.COLL_DESCRIPTION); expanded = !expanded },
                        contentDescription = null,
                    )
                    .then(if (release) Modifier.wrapContentHeight() else Modifier)
                    .padding(vertical = if (release) 4.dp else 8.dp, horizontal = if (release) 0.dp else 4.dp),
            )
        }
    }
}

/** Aleatorio / Reproducir / Guardar… as labeled pills. Prefer [AuraHeaderCircleButton] in collection
 *  headers (icon-only); keep this for full-width actions that still need a word (Añadir música, Reintentar). */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun AuraHeaderButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    accent: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    /** Null (every caller but the own list's «Aleatorio», whose long press offers «Mezcla inteligente»): tap only, as before. */
    onLongClick: (() -> Unit)? = null,
    /** What TalkBack says the long press does («Mezcla inteligente»). */
    onLongClickLabel: String? = null,
    /** A spinner instead of the icon while the action prepares (the own list's «Mezcla inteligente»). */
    busy: Boolean = false,
) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .height(48.dp)
            .clip(AuraShapes.Pill)
            .then(
                if (accent && auraBitChordChrome()) {
                    // Row 1044: the main button as accent glass in the new design.
                    Modifier.auraAccentGlassButton(AuraShapes.Pill)
                } else if (accent) {
                    Modifier.background(AuraPalette.PlayButtonGradient)
                } else if (auraBitChordChrome()) {
                    // Row 1024: BitChord's light veil + glass rim in the new design.
                    Modifier.auraRimButton(AuraShapes.Pill)
                } else {
                    Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                },
            )
            .then(
                if (onLongClick == null) {
                    Modifier.auraClickableInternal(
                        onClick = onClick,
                        enabled = enabled,
                        contentDescription = label,
                    )
                } else {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        onClickLabel = label,
                        role = Role.Button,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                },
            )
            .padding(horizontal = 16.dp),
    ) {
        val alpha = if (enabled) 1f else 0.4f
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(19.dp),
                strokeWidth = 2.dp,
                color = AuraPalette.Teal,
                trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
            )
        } else {
            AuraIconGlyph(
                icon = icon,
                contentDescription = null,
                size = 19.dp,
                tint = (if (accent) AuraPalette.OnAccent else AuraPalette.OnGround).copy(alpha = alpha),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = AuraType.Chip,
            color = (if (accent) AuraPalette.OnAccent else AuraPalette.OnGround).copy(alpha = alpha),
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** 48 dp circular header action — shuffle / play / save / download / search / ⋯ / share.
 *  [accent] = play gradient (the one full-colour control). Labels live only in [contentDescription]. */
@Composable
internal fun AuraHeaderCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    enabled: Boolean = true,
    /** A spinner instead of the icon while the action prepares (the own list's «Mezcla inteligente»). */
    busy: Boolean = false,
) {
    val shape = CircleShape
    val alpha = if (enabled) 1f else 0.4f
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(shape)
            .then(
                if (accent && auraBitChordChrome()) {
                    // Row 1044: the main button as accent glass in the new design.
                    Modifier.auraAccentGlassButton(shape)
                } else if (accent) {
                    Modifier.background(AuraPalette.PlayButtonGradient)
                } else if (auraBitChordChrome()) {
                    // Row 1024: BitChord's light veil + glass rim in the new design.
                    Modifier.auraRimButton(shape)
                } else {
                    Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, shape)
                },
            )
            .auraClickableInternal(
                onClick = onClick,
                enabled = enabled,
                contentDescription = contentDescription,
            )
            .auraButtonName(contentDescription),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(19.dp),
                strokeWidth = 2.dp,
                color = AuraPalette.Teal,
                trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
            )
        } else {
            AuraIconGlyph(
                icon = icon,
                contentDescription = null,
                size = 20.dp,
                tint = (if (accent) AuraPalette.OnAccent else AuraPalette.OnGround).copy(alpha = alpha),
            )
        }
    }
}

/** The in-list search field. */
@Composable
internal fun AuraInlineSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    focusRequester: FocusRequester,
    onSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 10.dp)
            .clip(AuraShapes.Card)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        AuraIconGlyph(
            icon = AuraIcons.Search,
            contentDescription = null,
            size = 16.dp,
            tint = AuraPalette.OnGroundMuted,
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = AuraType.RowTitle.copy(color = AuraPalette.OnGround),
                cursorBrush = SolidColor(AuraPalette.Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
        }
        if (value.isNotEmpty()) {
            AuraIconButton(
                icon = AuraIcons.Plus,
                contentDescription = stringResource(R.string.search_clear_query),
                onClick = {
                    ActionLog.tap(ActionId.COLL_SEARCH_CLEAR)
                    onValueChange("")
                    onSearch()
                },
                size = 16.dp,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.graphicsLayer { rotationZ = 45f },
            )
        }
    }
}

/**
 * The sort control: the criterion opens a menu, the arrow flips ascending/descending — the same two
 * controls `SortHeader` gives the classic screens, writing the same preference keys.
 *
 * @param showDescending mirrors `SortHeader`'s own flag: Mi Top's control is a PERIOD filter with no
 *   direction, so it hides the arrow instead of showing one that writes nothing.
 * @param trailingSlot drawn at the far right (the visible song count, the lock toggle).
 */
@Composable
internal fun <T : Enum<T>> AuraInlineSortControl(
    sortType: T,
    sortDescending: Boolean,
    options: List<Pair<T, Int>>,
    onSortTypeChange: (T) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    showDescending: Boolean = true,
    trailing: (@Composable () -> Unit)? = null,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabelRes = options.firstOrNull { it.first == sortType }?.second
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = AuraSpacing.Gutter, end = 6.dp, top = 12.dp),
    ) {
        // Registry 2003: the count and the lock are measured first; the sort name takes what they leave and shrinks to fit.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(Modifier.weight(1f, fill = false)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(AuraShapes.Pill)
                        .background(AuraPalette.SurfaceFill)
                        .auraClickableInternal(
                            onClick = { ActionLog.tap(ActionId.COLL_SORT_OPEN); expanded = true },
                            contentDescription = stringResource(R.string.cd_change_sort_order),
                        )
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                ) {
                    Text(
                        text = currentLabelRes?.let { stringResource(it) } ?: sortType.name,
                        style = AuraType.Chip,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = AuraType.Chip.fontSize),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    AuraIconGlyph(
                        icon = AuraIcons.ChevronDown,
                        contentDescription = null,
                        size = 14.dp,
                        tint = AuraPalette.OnGroundMuted,
                    )
                }
                AuraGlassMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                ) {
                    options.forEach { (option, labelRes) ->
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(labelRes), color = AuraPalette.OnGround)
                            },
                            onClick = {
                                onSortTypeChange(option)
                                expanded = false
                            },
                        )
                    }
                }
            }
            if (showDescending) {
                AuraIconButton(
                    icon = AuraIcons.ChevronDown,
                    contentDescription = stringResource(R.string.cd_reverse_sort_order),
                    onClick = { onSortDescendingChange(!sortDescending) },
                    size = 16.dp,
                    tint = AuraPalette.OnGroundMuted,
                    modifier = Modifier.graphicsLayer { rotationZ = if (sortDescending) 0f else 180f },
                )
            }
        }
        trailing?.invoke()
    }
}

/** "N CANCIONES" / "N VÍDEOS" at the right of a sort row. */
@Composable
internal fun AuraSongCountLabel(count: Int, useVideoCount: Boolean = false) {
    val plural = if (useVideoCount) R.plurals.n_video else R.plurals.n_song
    Text(
        text = pluralStringResource(plural, count, count).uppercase(Locale.ROOT),
        // No letter spacing: it is a fixed size that the shrinking below would not reduce.
        style = AuraType.Technical.copy(letterSpacing = 0.sp),
        color = AuraPalette.OnGroundGhost,
        maxLines = 1,
        overflow = AuraDefaultOverflow,
        // Registry 2003: with a long sort name and the lock beside it the count shrinks to fit instead of ending in «…».
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = AuraType.Technical.fontSize),
        modifier = Modifier.padding(end = 12.dp),
    )
}

// ── En caché ──────────────────────────────────────────────────────────────────────────────────────

/** «En caché» in the classic screen's ordering, term for term. Shared by the page below and its TV page (ui/tv). */
internal fun auraSortedCachedSongs(cachedSongs: List<Song>, sortType: SongSortType, sortDescending: Boolean): List<Song> {
    val sorted = when (sortType) {
        SongSortType.CREATE_DATE -> cachedSongs.sortedBy { it.song.dateDownload ?: LocalDateTime.MIN }
        SongSortType.NAME -> cachedSongs.sortedBy { it.song.title }
        SongSortType.ARTIST -> cachedSongs.sortedBy { song ->
            song.artists.joinToString(separator = "") { it.name }
        }
        SongSortType.PLAY_TIME -> cachedSongs.sortedBy { it.song.totalPlayTime }
    }
    return if (sortDescending) sorted.reversed() else sorted
}

/**
 * The redesigned `CachePlaylistScreen` (route `cache_playlist/{playlist}`).
 *
 * @param scrollBehavior accepted for signature parity with the classic screen; this shape draws its own
 *   header instead of a `TopAppBar`, so there is no collapsing bar to drive with it.
 */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraCachePlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: CachePlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val cachedSongs by viewModel.cachedSongs.collectAsState()

    // The SAME "AP:" bucket the classic screen uses (vs real playlists' "PL:"), so this virtual id stays
    // out of the PL:%-orphan prune and its no-repeat memory survives every launch.
    val contextId = "AP:cached"
    val name = stringResource(R.string.cached_playlist)

    val (sortType, onSortTypeChange) = rememberEnumPreference(SongSortTypeKey, SongSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)

    val sortedSongs = remember(cachedSongs, sortType, sortDescending) { auraSortedCachedSongs(cachedSongs, sortType, sortDescending) }

    AuraSongCollectionScaffold(
        title = name,
        songs = sortedSongs,
        contextId = contextId,
        aboutTitleRes = R.string.about_album,
        navController = navController,
        aboutText = stringResource(R.string.aura_auto_playlist_about, name),
        onBack = { navController.navigateUp() },
        onHeaderMenu = {
            menuState.show {
                CachePlaylistMenu(
                    // The classic header hardcodes STATE_STOPPED here: nothing in "En caché" is
                    // downloaded by definition, so the sheet always offers "Descargar".
                    downloadState = Download.STATE_STOPPED,
                    onQueue = {
                        playerConnection.addToQueue(sortedSongs.map { it.toMediaItem() })
                    },
                    onDownload = {
                        sortedSongs.forEach { song ->
                            val request = DownloadRequest
                                .Builder(song.id, song.id.toUri())
                                .setCustomCacheKey(song.id)
                                .setData(song.title.toByteArray())
                                .build()
                            DownloadService.sendAddDownload(
                                context,
                                ExoDownloadService::class.java,
                                request,
                                false,
                            )
                        }
                    },
                    onDismiss = menuState::dismiss,
                )
            }
        },
        onSongMenu = { song ->
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                    // Carries "Quitar de la caché" — the one entry this screen's rows must have.
                    isFromCache = true,
                )
            }
        },
        sortItem = { filtered ->
            AuraInlineSortControl(
                sortType = sortType,
                sortDescending = sortDescending,
                options = listOf(
                    SongSortType.CREATE_DATE to R.string.sort_by_create_date,
                    SongSortType.NAME to R.string.sort_by_name,
                    SongSortType.ARTIST to R.string.sort_by_artist,
                    SongSortType.PLAY_TIME to R.string.sort_by_play_time,
                ),
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                trailing = { AuraSongCountLabel(filtered.size) },
            )
        },
    )
}

// ── Mi Top N ──────────────────────────────────────────────────────────────────────────────────────

/**
 * The redesigned `TopPlaylistScreen` (route `top_playlist/{top}`).
 *
 * @param scrollBehavior accepted for signature parity with the classic screen; this shape draws its own
 *   header instead of a `TopAppBar`, so there is no collapsing bar to drive with it.
 */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraTopPlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: TopPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val downloadUtil = LocalDownloadUtil.current

    val maxSize = viewModel.top
    val songs by viewModel.topSongs.collectAsState(initial = null)
    val period by viewModel.topPeriod.collectAsState()
    val name = stringResource(R.string.my_top) + " $maxSize"

    // The period is PART of the id because changing it changes the song list, so the per-period
    // no-repeat memories must never mix — the classic scheme, unchanged.
    val contextId = "AP:top:" + period.name

    var downloadState by remember { mutableIntStateOf(Download.STATE_STOPPED) }
    LaunchedEffect(songs) {
        if (songs?.isEmpty() != false) return@LaunchedEffect
        downloadUtil.downloads.collect { downloads ->
            downloadState = when {
                songs?.all { downloads[it.song.id]?.state == Download.STATE_COMPLETED } == true ->
                    Download.STATE_COMPLETED

                songs?.all {
                    downloads[it.song.id]?.state == Download.STATE_QUEUED ||
                        downloads[it.song.id]?.state == Download.STATE_DOWNLOADING ||
                        downloads[it.song.id]?.state == Download.STATE_COMPLETED
                } == true -> Download.STATE_DOWNLOADING

                else -> Download.STATE_STOPPED
            }
        }
    }

    var showRemoveDownloadDialog by remember { mutableStateOf(false) }
    if (showRemoveDownloadDialog) {
        // Owner 2026-12-17: say whether the list is downloaded and offer «Cancelar descarga» / «Eliminar de descargas».
        iad1tya.echo.music.ui.component.DownloadChoiceDialog(
            songs = songs.orEmpty().map { it.song.id to false },
            onDismiss = { showRemoveDownloadDialog = false },
        )
    }

    val currentSongs = songs
    AuraSongCollectionScaffold(
        title = name,
        songs = currentSongs,
        contextId = contextId,
        aboutTitleRes = R.string.about_album,
        navController = navController,
        aboutText = stringResource(R.string.aura_auto_playlist_about, name),
        onBack = { navController.navigateUp() },
        onHeaderMenu = {
            menuState.show {
                TopPlaylistMenu(
                    downloadState = downloadState,
                    onQueue = {
                        playerConnection.addToQueue(currentSongs.orEmpty().map { it.toMediaItem() })
                    },
                    onDownload = {
                        when (downloadState) {
                            Download.STATE_COMPLETED, Download.STATE_DOWNLOADING -> showRemoveDownloadDialog = true

                            else -> currentSongs.orEmpty().forEach { song ->
                                val request = DownloadRequest
                                    .Builder(song.id, song.id.toUri())
                                    .setCustomCacheKey(song.id)
                                    .setData(song.title.toByteArray())
                                    .build()
                                DownloadService.sendAddDownload(
                                    context,
                                    ExoDownloadService::class.java,
                                    request,
                                    false,
                                )
                            }
                        }
                    },
                    onDismiss = menuState::dismiss,
                )
            }
        },
        onSongMenu = { song ->
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )
            }
        },
        sortItem = { filtered ->
            AuraInlineSortControl(
                sortType = period,
                sortDescending = false,
                options = listOf(
                    MyTopFilter.ALL_TIME to R.string.all_time,
                    MyTopFilter.DAY to R.string.past_24_hours,
                    MyTopFilter.WEEK to R.string.past_week,
                    MyTopFilter.MONTH to R.string.past_month,
                    MyTopFilter.YEAR to R.string.past_year,
                ),
                onSortTypeChange = { viewModel.topPeriod.value = it },
                onSortDescendingChange = {},
                // "Mi Top" is ranked by play count; there is no ascending/descending to offer, and the
                // classic screen hides the arrow for the same reason (`showDescending = false`).
                showDescending = false,
                trailing = { AuraSongCountLabel(filtered.size) },
            )
        },
    )
}
