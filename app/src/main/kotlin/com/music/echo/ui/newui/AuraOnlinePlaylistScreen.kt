package iad1tya.echo.music.ui.newui

import iad1tya.echo.music.utils.rememberLeanMode
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.WatchEndpoint
import com.music.innertube.utils.completed
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.LocalDownloadUtil
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.SuppressedPlaylistIdsKey
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.PlaylistEntity
import iad1tya.echo.music.db.entities.PlaylistSongMap
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.YouTubePlaylistQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberHeardSongIds
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSelectionSongMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.OnlinePlaylistViewModel
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeProgressive
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * # Lista de YouTube Music — "Interfaz nueva"
 *
 * The redesigned `OnlinePlaylistScreen` (route `online_playlist/{playlistId}`).
 *
 * Presentation only. The songs, the paging, the background "completion" repair, the error and the
 * retry all come from the same [OnlinePlaylistViewModel]; Guardar writes exactly the transaction the
 * classic header writes, with the same "never persist a playlist whose songs have not loaded" guard;
 * Descargar / Compartir / ⋯ are the same calls and the same [YouTubePlaylistMenu].
 *
 * ## Honest scope, carried over from the classic screen
 * Aleatorio uses context `OL:<playlistId>` so followed YouTube lists share the same no-repeat
 * memory as a saved copy of that list. The "already played" checkmark uses lifetime play time
 * even when Aleatorio mejorado is off.
 *
 * @param scrollBehavior accepted for signature parity with the classic screen; this shape draws its own
 *   header instead of a `TopAppBar`, so there is no collapsing bar to drive with it.
 */
@Suppress("UNUSED_PARAMETER")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraOnlinePlaylistScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: OnlinePlaylistViewModel = hiltViewModel(),
) {
    // Row 1080 (owner 2026-12-12, «las portadas de las playlist… tienen que salir con el mismo estilo de las portadas de los
    // álbumes», «Todas las listas»), reversing row 1044 here: the new design draws this page as the album's release page
    // (row 1030, LocalAuraBitChordRelease) — the framed, centred sleeve, never the full-screen cover.
    if (auraBitChordChrome() && !LocalAuraBitChordRelease.current) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAuraBitChordRelease provides true) {
            AuraOnlinePlaylistScreen(navController, scrollBehavior, viewModel)
        }
        return
    }
    val bitChordRelease = LocalAuraBitChordRelease.current
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val downloadUtil = LocalDownloadUtil.current
    val coroutineScope = rememberCoroutineScope()
    val isTvOrCar = rememberIsTvOrCar()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val playlist by viewModel.playlist.collectAsState()
    val songs by viewModel.playlistSongs.collectAsState()
    val dbPlaylist by viewModel.dbPlaylist.collectAsState()
    // Row 1205 (review 1): YouTube Music's related items of the list, only what is tied to the list's artists (owner 2026-12-14:
    // «me salen recomendaciones que nada que ver»); the same page also seeds the foot below.
    val allRelatedItems by viewModel.relatedItems.collectAsState()
    val footerPage = rememberFooterPage(songs) { it.asFooterSong() }
    val relatedItems = rememberRelatedForPage(allRelatedItems, footerPage)
    // Beta9 D (owner 2026-12-10): the foot of the Spotify and Apple lists (row 975); its requests only while this list is seen.
    val footerState by viewModel.footer.state.collectAsState()
    // Row 1066: only with the new design (this page also opens with the switch off).
    val footerDesign = auraBitChordChrome()
    val listVisible = iad1tya.echo.music.ui.utils.rememberIsAppInForeground()
    androidx.compose.runtime.DisposableEffect(listVisible) {
        viewModel.footer.shown.value = listVisible
        onDispose { viewModel.footer.shown.value = false }
    }
    val isLoading by viewModel.isLoading.collectAsState()
    val isLoadingMore by viewModel.isLoadingMore.collectAsState()
    val hasMorePages by viewModel.hasMorePages.collectAsState()
    val error by viewModel.error.collectAsState()
    val onlineShuffleContextId = playlist?.let { ShuffleContexts.onlinePlaylist(it.id) }
    val shufflePlayedSet = rememberPlayedShuffleSet(onlineShuffleContextId)
    val heardIds = rememberHeardSongIds(songs.map { it.id })

    val hideExplicit by rememberPreference(key = HideExplicitKey, defaultValue = false)

    val lazyListState = rememberLazyListState()
    // Row 876: in two columns the header has a list of its own.
    val headerListState = rememberLazyListState()
    // Opens on the cover, never scrolled past it (see AuraOpenAtTop).
    AuraOpenAtTop(lazyListState)
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { lazyListState.isScrollInProgress }
    val snackbarHostState = remember { SnackbarHostState() }

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    // Row 1030: on the release page the field is a list item and focuses itself once attached (searchFocusPending).
    var searchFocusPending by remember { mutableStateOf(false) }
    LaunchedEffect(isSearching) {
        if (isSearching && !bitChordRelease) focusRequester.requestFocus()
        searchFocusPending = isSearching && bitChordRelease
    }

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

    // Pairs of (position in the full list, song) — the position is what the queue's startIndex needs.
    // Row 972: the rows are keyed by the song (its id and which copy of it), unique by construction too; a later page
    // places its videos above the songs, and a key by position would show another song in the row under the finger.
    val rowKeys = remember(songs) { iad1tya.echo.music.utils.VideosFirst.rowKeys(songs) { it.id } }
    val filteredSongs = remember(songs, query) {
        if (query.isEmpty()) songs.mapIndexed { i, s -> i to s }
        else songs.mapIndexed { i, s -> i to s }.filter {
            it.second.title.contains(query, true) ||
                it.second.artists.any { a -> a.name.contains(query, true) }
        }
    }
    val videoPlaylist = remember(songs) {
        songs.isNotEmpty() && songs.count { it.isVideoSong } * 2 >= songs.size
    }
    val artworkSlot = rememberAuraAppleArtworkSlot(remember(songs) { songs.any { it.isVideoSong } })
    // Wide pane only: genre column. The genre is the ARTIST's (on-device GenreCache), never guessed.
    val trackGenres = rememberAuraTrackGenres(
        remember(songs) { songs.mapNotNull { it.artists.firstOrNull()?.name } },
    )
    val showGenreColumn = remember(trackGenres, filteredSongs) {
        trackGenres.anyKnown(filteredSongs) { (_, song) -> song.artists.map { it.name } }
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

    LaunchedEffect(filteredSongs) {
        selection.toList().forEach { songId ->
            if (filteredSongs.none { it.second.id == songId }) selection.remove(songId)
        }
    }

    if (isSearching) {
        BackHandler {
            isSearching = false
            query = ""
        }
    } else if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    // Load the next page when the list is scrolled near its end — the classic screen pages proactively
    // in the ViewModel and exposes [OnlinePlaylistViewModel.loadMoreSongs] for the manual case.
    val shouldLoadMore by remember {
        derivedStateOf {
            val info = lazyListState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            last >= info.totalItemsCount - 3
        }
    }
    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) viewModel.loadMoreSongs()
    }

    // Fila 360: this screen wears ITS cover's colours (not the song playing) while it is shown.
    val screenCover = playlist?.thumbnail
    // Row 1236 review: the list's own picture — its colours are the first cover's when YouTube sends its 2×2 collage.
    AuraCoverFocusEffect(screenCover, listArt = true)
    val bloom = rememberAuraBloomForCover(screenCover, mediaMetadata?.id, listArt = true)
    val currentPlaylist = playlist
    // Row 876 (plan, phase 1 item 4): a pane wide enough for two columns keeps the phone header (cover, title, buttons,
    // «Acerca de») in a left column that stays in view; the songs, the paging and «También te puede gustar» scroll on their
    // own in the right one. Only once the playlist is there and outside the search, as the header itself.
    // Row 1030: the release page's download button is in the top bar, so its sheet lives here (the header may be scrolled away).
    var releaseSheetSongs by remember { mutableStateOf<List<SongItem>?>(null) }
    val headerWidth = rememberAuraDetailHeaderWidth()?.takeIf { currentPlaylist != null && !isSearching }
    // Row 1064: BitChord's top blur stays over the list while it scrolls; not while the inline search field holds the top.
    val topFadeOn = !bitChordRelease && auraDetailTopFadeOn() && currentPlaylist != null && !isSearching
    val fadeHaze = if (bitChordRelease || topFadeOn) rememberAuraTopFadeHazeState(phoneDetail = topFadeOn || bitChordRelease && auraDetailTopFadeOn()) else null
    if (bitChordRelease) {
        // BitChord brings the opened field up under the top bar (its SEARCH_ITEM_INDEX, offset by topBarContentPadding).
        val topPadPx = with(androidx.compose.ui.platform.LocalDensity.current) { auraTopBarContentPadding().roundToPx() }
        LaunchedEffect(isSearching) {
            if (isSearching && currentPlaylist != null) {
                lazyListState.animateScrollToItem(if (headerWidth == null) 1 else 0, -topPadPx)
            }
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
            // Row 1044: in the new design the hero runs under the status bar, as on the Spotify / Apple list page.
            contentPadding = if (isSearching || bitChordRelease || auraBitChordChrome() && currentPlaylist != null) {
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
                .auraTopFadeSource(fadeHaze),
            header = {
            // Gated on the PLAYLIST only, never on the song list: an online playlist with 0 songs still
            // has a header, and hiding it rendered literally nothing. A terminal failure shows a retry
            // instead of a blank screen forever.
            if (currentPlaylist == null) {
                if (isLoading) {
                    item(key = "aura_op_loading", contentType = "aura_op_loading") {
                        // Row 1298 second review: a page a cover's press opened shows that cover's picture in the sleeve while the
                        // list loads (the single column), wearing the destination the real sleeve takes over — row 1070's way.
                        val opening = auraHeroOpening(AuraSharedHeroKind.Playlist)
                            ?.takeIf { bitChordRelease && rememberAuraDetailHeaderWidth() == null }
                        val spinner: @Composable (Boolean) -> Unit = { underHeader ->
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = if (underHeader) 24.dp else 120.dp, bottom = 32.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                CircularProgressIndicator(color = AuraPalette.Teal)
                            }
                        }
                        if (opening != null) {
                            Column {
                                AuraOnlinePlaylistOpeningHeader(opening)
                                spinner(true)
                            }
                        } else {
                            spinner(false)
                        }
                    }
                } else {
                    item(key = "aura_op_error", contentType = "aura_op_error") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 120.dp, start = AuraSpacing.Gutter, end = AuraSpacing.Gutter),
                        ) {
                            Text(
                                text = stringResource(R.string.couldnt_load_playlist),
                                style = AuraType.RowTitle,
                                color = AuraPalette.OnGroundMuted,
                                textAlign = TextAlign.Center,
                            )
                            // Raw cause as a muted secondary line (technical, not translated) so a
                            // failure is diagnosable without hiding the localized headline.
                            error?.let { detail ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = detail,
                                    style = AuraType.RowSubtitle,
                                    color = AuraPalette.OnGroundGhost,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Spacer(Modifier.height(16.dp))
                            AuraHeaderButton(
                                icon = AuraIcons.Radio,
                                label = stringResource(R.string.retry),
                                onClick = { ActionLog.tap(ActionId.OPL_RETRY); viewModel.retry() },
                                accent = true,
                            )
                        }
                    }
                }
            } else {
                if (!isSearching || bitChordRelease) {
                    item(key = "aura_op_header", contentType = "aura_op_header") {
                        // Row 1298 third review: the picture of the cover whose press opened the page (null otherwise).
                        val openingPicture = auraHeroOpening(AuraSharedHeroKind.Playlist)?.picture
                        // Row 1236: the header's covers are the list's own YouTube picture: a 2×2 collage is cut to its first
                        // cover, a single picture is drawn as it comes.
                        androidx.compose.runtime.CompositionLocalProvider(LocalAuraListArt provides true) {
                            AuraOnlinePlaylistHeader(
                                playlist = currentPlaylist,
                                songs = songs,
                                dbPlaylist = dbPlaylist,
                                downloadState = downloadState,
                                coroutineScope = coroutineScope,
                                continuation = viewModel.continuation,
                                onSearch = { isSearching = true },
                                videoPlaylist = videoPlaylist,
                                shuffleContextId = onlineShuffleContextId,
                                shufflePlayedSet = shufflePlayedSet,
                                heardIds = heardIds,
                                listState = if (headerWidth != null) headerListState else lazyListState,
                                // Row 1298 third review: after a press, the header takes the provisional one's place at once — no fade in
                                // from nothing over it (the loading item leaves without one).
                                modifier = if (openingPicture != null) Modifier.animateItem(fadeInSpec = null) else Modifier.animateItem(),
                                openingPicture = openingPicture,
                            )
                        }
                    }
                }
            }
            },
        ) {
            if (currentPlaylist != null) {
                if (bitChordRelease && isSearching) {
                    // Row 1030: BitChord's search field, right under the header.
                    item(key = "aura_op_search", contentType = "aura_op_search") {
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
                itemsIndexed(
                    items = filteredSongs,
                    // The song and which copy of it (a playlist may legitimately hold the same track twice).
                    key = { _, entry -> "aura_op_song_${rowKeys[entry.first]}" },
                ) { filteredIndex, entry ->
                    val index = entry.first
                    val songItem = entry.second
                    val selected = songItem.id in selection
                    val onCheckedChange: (Boolean) -> Unit = { checked ->
                        if (checked) selection.add(songItem.id) else selection.remove(songItem.id)
                    }
                    val isActive = mediaMetadata?.id == songItem.id
                    val blocked = hideExplicit && songItem.explicit
                    val dbSong by remember(songItem.id) { database.song(songItem.id) }.collectAsState(initial = null)
                    val alreadyPlayed = (
                        songItem.id in shufflePlayedSet ||
                            songItem.id in heardIds ||
                            (dbSong?.song?.totalPlayTime ?: 0L) > 0L
                        ) && !isActive

                    // Row 506 (owner 2026-10-29: «en las listas fijadas, al entrar, no puedo deslizar las canciones para dar me
                    // gusta o añadirlas a una lista»): a YouTube list (a Mix, a playlist of someone else's) had only the queue
                    // swipe, off by default. It now has the same gesture as an album or an artist's songs: right = like,
                    // left = add to a list. The song is inserted in the library first (a SongItem has no row guaranteed).
                    var showSwipeAddToPlaylist by rememberSaveable(songItem.id) { mutableStateOf(false) }
                    AddToPlaylistDialog(
                        isVisible = showSwipeAddToPlaylist,
                        songIdsForMembership = listOf(songItem.id),
                        onGetSong = {
                            database.query { insert(songItem.toMediaMetadata()) }
                            listOf(songItem.id)
                        },
                        onDismiss = { showSwipeAddToPlaylist = false },
                    )
                    AuraLibrarySwipeActionsBox(
                        modifier = Modifier.animateItem(),
                        enabled = !inSelectMode && !blocked,
                        liked = dbSong?.song?.liked == true,
                        onToggleLike = {
                            database.query {
                                insert(songItem.toMediaMetadata())
                                getSongByIdBlocking(songItem.id)?.song?.let { entity ->
                                    val toggled = entity.toggleLike()
                                    update(toggled)
                                    syncUtils.likeSong(toggled)
                                }
                            }
                        },
                        onAddToPlaylist = { showSwipeAddToPlaylist = true },
                    ) {
                    AuraAppleListRowFrame(
                        showDivider = filteredIndex < filteredSongs.lastIndex,
                        dividerInset = auraAppleDividerInset(songItem.isVideoSong, artworkSlot),
                    ) {
                    AuraSongRow(
                        title = songItem.title,
                        subtitle = songItem.artists.joinToString { it.name },
                        thumbnailUrl = songItem.thumbnail,
                        seed = songItem.id,
                        isActive = isActive,
                        isPlaying = isPlaying,
                        liked = dbSong?.song?.liked == true,
                        explicit = songItem.explicit,
                        inLibrary = false,
                        downloadId = songItem.id,
                        format = dbSong?.format,
                        playedInShuffle = alreadyPlayed,
                        dimContent = blocked,
                        // Row 348 (C2 audit §9.12): swipe → play next / add to queue, as in the classic list.
                        swipeMediaItem = songItem.toMediaItem().takeIf { !inSelectMode && !blocked },
                        artworkSize = auraAppleArtworkWidth(songItem.isVideoSong),
                        artworkRatio = auraAppleArtworkRatio(songItem.isVideoSong),
                        artworkSlotWidth = artworkSlot,
                        artworkShape = AuraShapes.Artwork,
                        typeChip = null,
                        selected = selected.takeIf { inSelectMode },
                        onSelectedChange = if (inSelectMode) onCheckedChange else null,
                        durationLabel = auraAppleDurationLabel(songItem.duration),
                        showQualityBadge = false,
                        appleLayout = true,
                        genre = trackGenres.of(songItem.artists.map { it.name }),
                        showGenreColumn = showGenreColumn,
                        onClick = if (blocked) null else {
                            {
                                when {
                                    inSelectMode -> onCheckedChange(!selected)
                                    isActive -> playerConnection.togglePlayPause()
                                    else -> playerConnection.playQueue(
                                        YouTubePlaylistQueue(
                                            playlistId = currentPlaylist.id,
                                            playlistTitle = currentPlaylist.title,
                                            initialSongs = songs,
                                            initialContinuation = viewModel.continuation,
                                            startIndex = index,
                                            contextId = onlineShuffleContextId,
                                        ),
                                    )
                                }
                                // Row 957: a list of videos still opens a tapped row in video mode, as its poster cards did.
                                if (videoPlaylist && !inSelectMode) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)
                            }
                        },
                        onLongClick = if (blocked) null else {
                            {
                                if (!inSelectMode) {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    inSelectMode = true
                                    onCheckedChange(true)
                                }
                            }
                        },
                        onMenuClick = if (inSelectMode || blocked) null else {
                            {
                                menuState.show {
                                    YouTubeSongMenu(
                                        songItem,
                                        navController,
                                        menuState::dismiss,
                                    )
                                }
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

                if (isLoadingMore) {
                    item(key = "aura_op_loading_more", contentType = "aura_op_loading_more") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = AuraPalette.Teal,
                                strokeWidth = 2.dp,
                                modifier = Modifier.height(22.dp).width(22.dp),
                            )
                        }
                    }
                }

                // Beta9 D (owner 2026-12-10): on the phone, the foot of the Spotify and Apple lists (row 975): «Quizá te interese» with its
                // author's other lists before YouTube Music's related ones, then «Artistas destacados». Old design, TV and two columns as before.
                val listFooter = viewModel.footer.takeIf { footerDesign && !isTvOrCar && headerWidth == null }
                val shelfItems = if (listFooter == null) relatedItems else {
                    footerState.ownLists.filterNot { own -> relatedItems.any { it is PlaylistItem && it.id == own.id } } + relatedItems
                }
                val shelfTitle = if (listFooter != null) R.string.album_you_might_also_like else R.string.you_might_also_like
                if (shelfItems.isNotEmpty() && !isSearching) {
                    item(key = "aura_op_related_title", contentType = "aura_op_related_title") {
                        if (bitChordRelease) {
                            AuraBitChordSectionHeading(
                                title = stringResource(shelfTitle),
                                onShowAll = null,
                                modifier = Modifier.animateItem().padding(top = 22.dp),
                            )
                        } else AuraSectionLabel(
                            text = stringResource(shelfTitle).uppercase(Locale.ROOT),
                            modifier = Modifier
                                .animateItem()
                                .padding(
                                    start = AuraSpacing.Gutter,
                                    end = AuraSpacing.Gutter,
                                    top = AuraSpacing.SectionTop,
                                    bottom = AuraSpacing.SectionGap,
                                ),
                        )
                    }
                    item(key = "aura_op_related", contentType = "aura_op_related") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = if (bitChordRelease) AuraReleaseRowGutter else AuraSpacing.Gutter),
                            horizontalArrangement = Arrangement.spacedBy(if (bitChordRelease) 14.dp else 12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .animateItem(),
                        ) {
                            // POSITION as the key: "you might also like" comes from the server, and
                            // 0.6.148-beta1 crashed on exactly this shape of list because several
                            // entries shared one id.
                            itemsIndexed(
                                items = shelfItems,
                                key = { position, _ -> "aura_op_rel_$position" },
                            ) { _, item ->
                                AuraTypedYtCoverCard(
                                    item = item,
                                    cardScale = if (bitChordRelease) auraReleaseShelfCardScale(item) else 1f,
                                    squareArtists = true,
                                    onClick = {
                                        ActionLog.tap(ActionId.OPL_RELATED)
                                        when (item) {
                                            is PlaylistItem ->
                                                navController.navigateOnce("online_playlist/${item.id}")

                                            is AlbumItem ->
                                                navController.navigateOnce("album/${item.browseId}")

                                            is ArtistItem ->
                                                navController.navigateOnce("artist/${item.id}")

                                            is SongItem -> playerConnection.playQueue(
                                                YouTubeQueue(WatchEndpoint(videoId = item.id)),
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        ActionLog.tap(ActionId.OPL_RELATED_MENU)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        menuState.show {
                                            when (item) {
                                                is PlaylistItem -> YouTubePlaylistMenu(
                                                    playlist = item,
                                                    coroutineScope = coroutineScope,
                                                    onDismiss = menuState::dismiss,
                                                )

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
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
                // Row 1066: like aura_xl_footer, read only once the whole list is in (no page, load or «more» to come); by id, so a
                // like that only reorders the rows reads nothing again.
                if (listFooter != null && !isSearching && !isLoading && !isLoadingMore && !hasMorePages) {
                    item(key = "aura_op_featured", contentType = "aura_op_featured") {
                        val footerSongs = remember(songs) { songs.sortedBy { it.id } }
                        LaunchedEffect(footerSongs) { listFooter.load(footerSongs, currentPlaylist.author?.id) }
                        iad1tya.echo.music.ui.screens.playlist.FeaturedArtistsSection(
                            artists = remember(footerState.artists) {
                                footerState.artists.map {
                                    iad1tya.echo.music.db.entities.ArtistEntity(id = it.id, name = it.title, thumbnailUrl = it.thumbnail)
                                }
                            },
                            navController = navController,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                // Owner 2026-12-12 («siempre tiene que haber abajo contenido sugerido»): the foot always ends with suggestions.
                if (bitChordRelease && !isSearching && !isLoading && !isLoadingMore && !hasMorePages && songs.isNotEmpty()) {
                    item(key = "aura_op_suggested", contentType = "aura_op_suggested") {
                        AuraSuggestedFooter(
                            footerPage = footerPage,
                            withOnline = shelfItems.isEmpty(),
                            excludeIds = setOf(currentPlaylist.id),
                            navController = navController,
                            modifier = Modifier.animateItem(),
                        )
                    }
                }

                item(key = "aura_op_tail", contentType = "aura_op_tail") { Spacer(Modifier.height(50.dp)) }
            }
        }
        }

        if (topFadeOn) {
            AuraListTopFade(hazeState = fadeHaze, listState = lazyListState, modifier = Modifier.align(Alignment.TopCenter))
        }

        // Sticky chrome: back only. Title/search stay in the scrolling header (owner: no black
        // sticky bar with playlist name + search).
        AuraDetailTopBar(
            listState = lazyListState,
            title = currentPlaylist?.title.orEmpty(),
            onBack = {
                when {
                    isSearching -> {
                        isSearching = false
                        query = ""
                        focusManager.clearFocus()
                    }

                    inSelectMode -> onExitSelectionMode()
                    else -> navController.navigateUp()
                }
            },
            inSelectMode = inSelectMode,
            selectionCount = selection.size,
            forceOpaque = false,
            pinTitleOnScroll = false,
            topFadeHaze = fadeHaze,
            actions = if (bitChordRelease && currentPlaylist != null) {
                {
                    AuraIconButton(
                        icon = if (isSearching) AuraReleaseCloseIcon else AuraIcons.Search,
                        contentDescription = stringResource(if (isSearching) R.string.close else R.string.search),
                        onClick = {
                            ActionLog.tap(ActionId.OPL_SEARCH)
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
                        enabled = songs.isNotEmpty(),
                        onClick = {
                            ActionLog.tap(ActionId.OPL_DOWNLOAD)
                            // As the header's button: the whole list (completed first when YouTube holds pages back).
                            coroutineScope.launch {
                                val all = if (viewModel.continuation == null) {
                                    songs
                                } else {
                                    withContext(Dispatchers.IO) {
                                        YouTube.playlist(currentPlaylist.id).completed().getOrNull()?.songs.orEmpty()
                                    }.ifEmpty { songs }
                                }
                                if (all.isEmpty()) {
                                    android.widget.Toast.makeText(
                                        context,
                                        context.getString(R.string.playlist_download_empty),
                                        android.widget.Toast.LENGTH_SHORT,
                                    ).show()
                                } else {
                                    releaseSheetSongs = all
                                }
                            }
                        },
                        size = 20.dp,
                    )
                    AuraIconButton(
                        icon = AuraIcons.Share,
                        contentDescription = stringResource(R.string.share),
                        onClick = {
                            ActionLog.tap(ActionId.OPL_SHARE)
                            val intent = Intent().apply {
                                action = Intent.ACTION_SEND
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, iad1tya.echo.music.utils.ShareLinks.playlistShareText(currentPlaylist.id, currentPlaylist.title))
                            }
                            context.startActivity(Intent.createChooser(intent, null))
                        },
                        size = 20.dp,
                    )
                    AuraIconButton(
                        icon = AuraIcons.More,
                        contentDescription = stringResource(R.string.more_options),
                        onClick = {
                            ActionLog.tap(ActionId.OPL_MENU)
                            menuState.show {
                                YouTubePlaylistMenu(
                                    playlist = currentPlaylist,
                                    songs = songs,
                                    coroutineScope = coroutineScope,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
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
                            selection.addAll(filteredSongs.map { it.second.id })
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
                        ActionLog.tap(ActionId.OPL_SELECTION_MENU)
                        menuState.show {
                            YouTubeSelectionSongMenu(
                                songSelection = filteredSongs
                                    .filter { it.second.id in selection }
                                    .map { it.second },
                                onDismiss = menuState::dismiss,
                                clearAction = onExitSelectionMode,
                            )
                        }
                    },
                    size = 20.dp,
                )
            },
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }

    val sheetSongs = releaseSheetSongs
    if (sheetSongs != null && currentPlaylist != null) {
        val downloadItems = remember(sheetSongs) { sheetSongs.map { it.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = currentPlaylist.title,
            offlineState = downloadState,
            onDismiss = { releaseSheetSongs = null },
        )
    }
}

// ── Cabecera ──────────────────────────────────────────────────────────────────────────────────────

/** «Guardar» of an online playlist (save / un-save in the library). Shared by this header and the TV playlist (ui/tv). */
internal fun auraToggleOnlinePlaylistSaved(
    context: android.content.Context,
    database: iad1tya.echo.music.db.MusicDatabase,
    coroutineScope: CoroutineScope,
    playlist: PlaylistItem,
    songs: List<SongItem>,
    dbPlaylist: Playlist?,
) {
    coroutineScope.launch(Dispatchers.IO) {
        context.dataStore.edit { prefs ->
            val current = prefs[SuppressedPlaylistIdsKey].orEmpty().split(',').filter { it.isNotBlank() && it != playlist.id }
            prefs[SuppressedPlaylistIdsKey] = current.joinToString(",")
        }
        if (dbPlaylist != null) {
            database.withTransaction {
                // Save/un-save ONLY. Deliberately does NOT refresh metadata here: this
                // screen's PlaylistItem comes from YouTube.playlist(), which hardcodes
                // playEndpoint = null and can yield an empty title/thumbnail; and
                // refreshing thumbnailUrl would DESTROY a custom cover. The library sync
                // owns metadata refresh. This also un-tombstones a row removed from the
                // app, so saving again reuses it instead of creating a duplicate.
                update(dbPlaylist.playlist.toggleLike())
            }
        } else {
            // Never persist a NEW playlist before its songs have loaded: the header
            // renders as soon as `playlist` is set (songs arrive later), and saving in
            // that window wrote a PlaylistEntity with remoteSongCount = N and ZERO
            // PlaylistSongMap rows. `enabled` below already blocks the tap; this is the
            // backstop.
            if (songs.isEmpty()) return@launch
            database.withTransaction {
                val playlistEntity = PlaylistEntity(
                    name = playlist.title,
                    browseId = playlist.id,
                    thumbnailUrl = playlist.thumbnail,
                    isEditable = playlist.isEditable,
                    remoteSongCount = playlist.songCountText?.let {
                        Regex("""\d+""").find(it)?.value?.toIntOrNull()
                    },
                    playEndpointParams = playlist.playEndpoint?.params,
                    shuffleEndpointParams = playlist.shuffleEndpoint?.params,
                    radioEndpointParams = playlist.radioEndpoint?.params,
                ).toggleLike()
                insert(playlistEntity)
                songs.map { it.toMediaMetadata() }
                    .onEach { insert(it) }
                    .mapIndexed { index, song ->
                        PlaylistSongMap(
                            songId = song.id,
                            playlistId = playlistEntity.id,
                            position = index,
                            setVideoId = song.setVideoId,
                        )
                    }
                    .forEach { insert(it) }
            }
        }
    }
}

/**
 * «Aleatorio» of an online playlist: the shared memory prompt on its shuffle context, unheard songs first. Shared by this
 * header and the TV playlist (ui/tv).
 */
@Composable
internal fun rememberAuraOnlinePlaylistShuffle(
    playlist: PlaylistItem,
    songs: List<SongItem>,
    continuation: String?,
    shuffleContextId: String?,
    shufflePlayedSet: Set<String>,
    heardIds: Set<String>,
): () -> Unit {
    val playerConnection = LocalPlayerConnection.current
    val contextId = shuffleContextId ?: ShuffleContexts.onlinePlaylist(playlist.id)
    return rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = songs.count { it.id in shufflePlayedSet },
        totalCount = songs.size,
    ) { resetMemory ->
        if (playerConnection == null) return@rememberShuffleMemoryPrompt
        val seed = ShuffleContexts.seedPlayedIds(
            resetMemory = resetMemory,
            songIds = songs.map { it.id },
            shufflePlayed = shufflePlayedSet,
            playTimeMs = { id -> if (id in heardIds) 1L else 0L },
        )
        val ordered = if (resetMemory) {
            songs.shuffled()
        } else {
            val (unheard, heard) = songs.partition { it.id !in seed }
            unheard.shuffled() + heard.shuffled()
        }
        playerConnection.playQueue(
            YouTubePlaylistQueue(
                playlistId = playlist.id,
                playlistTitle = playlist.title,
                initialSongs = ordered,
                initialContinuation = continuation,
                contextId = contextId,
                startShuffled = true,
                seedPlayedIds = seed,
            ),
        )
    }
}

/**
 * Row 1298 second review: the provisional release header of a list page a cover's press opened, while the list loads — the
 * tapped picture as that cover asked for it in the sleeve, with the destination of its flight (the real sleeve takes it over),
 * and the buttons drawn disabled where the real ones will be ([AuraAlbumPreviewHeader]'s way).
 */
@Composable
private fun AuraOnlinePlaylistOpeningHeader(opening: AuraHeroOrigin.Flight) {
    val picture = opening.picture ?: return
    AuraBitChordReleaseHeader(
        title = "",
        credit = null,
        meta = "",
        topPadding = auraReleaseHeaderTop(),
        sleeve = { side ->
            AuraCover(
                thumbnailUrl = picture.url,
                size = side,
                seed = picture.url,
                shape = RectangleShape,
                decodeTo = picture.decodeTo,
                fillBleed = true,
                listArt = picture.listArt,
            )
        },
        sleeveModifier = Modifier.auraSharedOpeningElement(opening),
        actions = {
            AuraReleaseCircle(icon = AuraIcons.Shuffle, contentDescription = stringResource(R.string.shuffle_label), onClick = {}, enabled = false)
            AuraReleasePill(
                icon = AuraIcons.Play,
                label = stringResource(R.string.play),
                filled = true,
                onClick = {},
                modifier = Modifier.weight(1f),
                enabled = false,
            )
            AuraReleaseCircle(icon = AuraIcons.Plus, contentDescription = stringResource(R.string.add_to_library), onClick = {}, enabled = false)
        },
    )
}

@OptIn(ExperimentalHazeApi::class)
@Composable
private fun AuraOnlinePlaylistHeader(
    playlist: PlaylistItem,
    songs: List<SongItem>,
    dbPlaylist: Playlist?,
    downloadState: Int,
    coroutineScope: CoroutineScope,
    continuation: String?,
    onSearch: () -> Unit,
    videoPlaylist: Boolean = false,
    shuffleContextId: String? = null,
    shufflePlayedSet: Set<String> = emptySet(),
    heardIds: Set<String> = emptySet(),
    /** Row 1044: what the new design's hero follows for its parallax (the Spotify list page's [AuraAlbumHero]). */
    listState: androidx.compose.foundation.lazy.LazyListState? = null,
    modifier: Modifier = Modifier,
    /**
     * Row 1298 third review: the picture of the cover whose press opened the page, null otherwise. It stays over the sleeve until
     * the sleeve's own picture is on screen: the provisional header hands over without the empty gradient between.
     */
    openingPicture: AuraHeroOrigin.Picture? = null,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isTvOrCar = rememberIsTvOrCar()
    var showDownloadSheet by remember { mutableStateOf(false) }
    var sheetSongs by remember { mutableStateOf<List<SongItem>>(emptyList()) }

    val saved = dbPlaylist?.playlist?.bookmarkedAt != null
    val playingThisPlaylist = isPlaying && mediaMetadata?.album?.id == playlist.id
    val hasExplicitContent = remember(songs) { songs.any { it.explicit } }
    val totalDuration = remember(songs) { songs.sumOf { it.duration ?: 0 } }

    // The whole list (completed first when YouTube still holds pages back), then the unified sheet.
    val openDownloadSheet: () -> Unit = {
        coroutineScope.launch {
            val all = if (continuation == null) {
                songs
            } else {
                withContext(Dispatchers.IO) {
                    YouTube.playlist(playlist.id).completed().getOrNull()?.songs.orEmpty()
                }.ifEmpty { songs }
            }
            if (all.isEmpty()) {
                android.widget.Toast.makeText(
                    context,
                    context.getString(R.string.playlist_download_empty),
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            } else {
                sheetSongs = all
                showDownloadSheet = true
            }
        }
    }

    if (LocalAuraBitChordRelease.current) {
        // Row 1298 third review: once the sleeve's own picture is on screen, the press's picture leaves for good.
        var sleeveShown by remember { mutableStateOf(false) }
        // Row 1030: BitChord's release header. Row 1080 (row 1049(2): the owner disliked the whole frame as a preview): the
        // sleeve shows the list's own cover, never the frame.
        val onShuffleClick = rememberAuraOnlinePlaylistShuffle(
            playlist = playlist,
            songs = songs,
            continuation = continuation,
            shuffleContextId = shuffleContextId,
            shufflePlayedSet = shufflePlayedSet,
            heardIds = heardIds,
        )
        val countLabel = if (videoPlaylist) {
            pluralStringResource(R.plurals.n_video, songs.size, songs.size)
        } else {
            pluralStringResource(R.plurals.n_song, songs.size, songs.size)
        }
        val meta = listOfNotNull(
            countLabel,
            totalDuration.takeIf { it > 0 }?.let { makeTimeString(it * 1000L) },
        ).joinToString(" · ")
        val playedCount = remember(shufflePlayedSet, heardIds, songs) { songs.count { it.id in shufflePlayedSet } }
        AuraBitChordReleaseHeader(
            title = playlist.title,
            credit = playlist.author?.name?.let { androidx.compose.ui.text.AnnotatedString(it) },
            meta = meta,
            topPadding = auraReleaseHeaderTop(),
            modifier = modifier,
            sleeve = { side ->
                AuraReleaseSleeveCover(
                    thumbnailUrl = playlist.thumbnail,
                    side = side,
                    seed = playlist.id,
                    onShown = if (openingPicture != null) ({ sleeveShown = true }) else null,
                    overlay = if (openingPicture != null && !sleeveShown) ({ AuraHeroOpeningPicture(openingPicture, Modifier.fillMaxSize()) }) else null,
                )
            },
            // Row 1298: the list's cover grows here from the one tapped.
            sleeveModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.id),
            extras = if (hasExplicitContent) {
                { AuraExplicitBadge(modifier = Modifier.padding(top = 6.dp)) }
            } else null,
            actions = {
                AuraReleaseCircle(
                    icon = AuraIcons.Shuffle,
                    contentDescription = stringResource(R.string.shuffle_label),
                    onClick = { ActionLog.tap(ActionId.OPL_SHUFFLE); onShuffleClick() },
                    enabled = songs.isNotEmpty(),
                )
                AuraReleasePill(
                    icon = if (playingThisPlaylist) AuraIcons.Pause else AuraIcons.Play,
                    label = stringResource(if (playingThisPlaylist) R.string.pause else R.string.play),
                    filled = true,
                    enabled = songs.isNotEmpty(),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_PLAY)
                        if (songs.isNotEmpty()) {
                            playerConnection.playQueue(
                                YouTubePlaylistQueue(
                                    playlistId = playlist.id,
                                    playlistTitle = playlist.title,
                                    initialSongs = songs,
                                    initialContinuation = continuation,
                                    contextId = shuffleContextId ?: ShuffleContexts.onlinePlaylist(playlist.id),
                                ),
                            )
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                AuraReleaseCircle(
                    icon = if (saved) AuraIcons.Check else AuraIcons.Plus,
                    contentDescription = stringResource(if (saved) R.string.remove_from_library else R.string.add_to_library),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_SAVE)
                        auraToggleOnlinePlaylistSaved(context, database, coroutineScope, playlist, songs, dbPlaylist)
                    },
                    enabled = songs.isNotEmpty() || dbPlaylist != null,
                )
            },
            below = {
                EnhancedShuffleChip(playedCount = playedCount, total = songs.size, modifier = Modifier.padding(top = 12.dp))
            },
        )
    } else BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        // Wide pane (an unfolded foldable, a tablet): the cover on the left and this information on its right,
        // start-aligned; narrow: the full-bleed hero with everything centred under it (as it always was).
        val wide = maxWidth >= AURA_WIDE_HERO_MIN_WIDTH
        // Row 1044: the new design's phone header is the Spotify / Apple list page's (AuraExternalListScreen).
        val newDesignHero = auraBitChordChrome() && listState != null
        val textPad = if (wide) 0.dp else 32.dp
        val rowPad = if (wide) 0.dp else AuraSpacing.Gutter
        val rowArrangement = Arrangement.spacedBy(12.dp, if (wide) Alignment.Start else Alignment.CenterHorizontally)
        // Row 1064 (owner, beta9): under the phone hero the name and its lines centred, in BitChord's release-header type.
        val bitChordTitle = newDesignHero && !wide
        val bitChordPad = if (bitChordTitle) AURA_BITCHORD_HEADER_GUTTER else textPad
        val info: @Composable ColumnScope.() -> Unit = {
            Text(
                text = playlist.title,
                style = if (bitChordTitle) AuraBitChordHeaderType.Title else AuraType.ScreenTitle,
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.padding(horizontal = bitChordPad),
            )

            playlist.author?.name?.let { authorName ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = authorName,
                    style = if (bitChordTitle) AuraBitChordHeaderType.Credit else AuraType.RowSubtitle,
                    color = AuraPalette.Teal,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier.padding(horizontal = bitChordPad),
                )
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = buildString {
                    append(
                        if (videoPlaylist) {
                            pluralStringResource(R.plurals.n_video, songs.size, songs.size)
                        } else {
                            pluralStringResource(R.plurals.n_song, songs.size, songs.size)
                        },
                    )
                    if (totalDuration > 0) {
                        append(" • ")
                        val hours = totalDuration / 3600
                        val minutes = (totalDuration % 3600) / 60
                        // Row 1044: «48 canciones • 2:51:48», as the Spotify list page, in the new design.
                        if (newDesignHero) append(makeTimeString(totalDuration * 1000L))
                        else if (hours > 0) append("${hours}h ${minutes}m") else append("${minutes}m")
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

            run {
                val playedCount = remember(shufflePlayedSet, heardIds, songs) {
                    songs.count { it.id in shufflePlayedSet }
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
                    .padding(horizontal = rowPad),
                horizontalArrangement = rowArrangement,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Hybrid (Apple + YTM): primary actions keep their name; search/more stay icon-only.
                val onShuffleClick = rememberAuraOnlinePlaylistShuffle(
                    playlist = playlist,
                    songs = songs,
                    continuation = continuation,
                    shuffleContextId = shuffleContextId,
                    shufflePlayedSet = shufflePlayedSet,
                    heardIds = heardIds,
                )
                AuraHeaderButton(
                    icon = AuraIcons.Shuffle,
                    label = stringResource(R.string.shuffle_label),
                    onClick = { ActionLog.tap(ActionId.OPL_SHUFFLE); onShuffleClick() },
                    accent = false,
                    enabled = songs.isNotEmpty(),
                    modifier = Modifier.weight(1f).tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
                AuraHeaderButton(
                    icon = if (playingThisPlaylist) AuraIcons.Pause else AuraIcons.Play,
                    label = stringResource(if (playingThisPlaylist) R.string.pause else R.string.play),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_PLAY)
                        if (songs.isNotEmpty()) {
                            playerConnection.playQueue(
                                YouTubePlaylistQueue(
                                    playlistId = playlist.id,
                                    playlistTitle = playlist.title,
                                    initialSongs = songs,
                                    initialContinuation = continuation,
                                    contextId = shuffleContextId ?: ShuffleContexts.onlinePlaylist(playlist.id),
                                ),
                            )
                        }
                    },
                    accent = true,
                    enabled = songs.isNotEmpty(),
                    modifier = Modifier.weight(1f).tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
            }

            Spacer(Modifier.height(12.dp))

            // Guardar · Descargar · Compartir · Buscar · Más — secondary row.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = rowPad),
                horizontalArrangement = rowArrangement,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuraHeaderCircleButton(
                    icon = if (saved) AuraIcons.HeartFilled else AuraIcons.Heart,
                    contentDescription = stringResource(if (saved) R.string.saved else R.string.save),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_SAVE)
                        auraToggleOnlinePlaylistSaved(context, database, coroutineScope, playlist, songs, dbPlaylist)
                    },
                    accent = false,
                    // Saving a playlist that has no songs yet would store an empty one; un-saving an already
                    // saved playlist stays available because it touches no song rows.
                    enabled = songs.isNotEmpty() || dbPlaylist != null,
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
                // EL BOTÓN DE DESCARGA VUELVE, UNIFICADO (dueño, 2026-10-19: *«que el botón de descargar esté
                // unificado… visible debajo de las portadas de los álbumes, playlists o singles»*). El 2026-09-17 el
                // dueño lo quitó de aquí porque duplicaba el «Descargar» del menú ⋮; ahora es OTRA cosa: un solo botón
                // que abre la hoja con las tres salidas (sin conexión · MP3 · vídeo) y, para una lista, pregunta
                // «todas o elegir». El menú ⋮ conserva todo lo que tenía. Si la lista aún no cargó entera
                // (`continuation`), se completa antes de ofrecerla, como hace el menú.
                AuraHeaderCircleButton(
                    icon = if (downloadState == Download.STATE_COMPLETED) AuraIcons.Downloaded else AuraIcons.Download,
                    contentDescription = stringResource(R.string.download_or_export_title),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_DOWNLOAD)
                        openDownloadSheet()
                    },
                    enabled = songs.isNotEmpty(),
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
                AuraHeaderCircleButton(
                    icon = AuraIcons.Share,
                    contentDescription = stringResource(R.string.share),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_SHARE)
                        val intent = Intent().apply {
                            action = Intent.ACTION_SEND
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, iad1tya.echo.music.utils.ShareLinks.playlistShareText(playlist.id, playlist.title))
                        }
                        context.startActivity(Intent.createChooser(intent, null))
                    },
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
                AuraHeaderCircleButton(
                    icon = AuraIcons.Search,
                    contentDescription = stringResource(R.string.search),
                    onClick = { ActionLog.tap(ActionId.OPL_SEARCH); onSearch() },
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
                AuraHeaderCircleButton(
                    icon = AuraIcons.More,
                    contentDescription = stringResource(R.string.more_options),
                    onClick = {
                        ActionLog.tap(ActionId.OPL_MENU)
                        menuState.show {
                            YouTubePlaylistMenu(
                                playlist = playlist,
                                songs = songs,
                                coroutineScope = coroutineScope,
                                onDismiss = menuState::dismiss,
                            )
                        }
                    },
                    modifier = Modifier.tvFocusable(isTvOrCar, scaleFocused = 1f),
                )
            }
        }
        if (wide) {
            AuraWideTop(
                thumbnailUrl = playlist.thumbnail,
                seed = playlist.id,
                lean = rememberLeanMode(),
                modifier = Modifier.padding(bottom = 8.dp),
                coverModifier = Modifier.auraSharedHeaderElement(AuraSharedHeroKind.Playlist, playlist.id),
                // Row 1049 (review): with the new design the wide header draws no frame either — the list's plain cover.
                generated = if (auraBitChordChrome()) null else auraGeneratedCoverFor(playlist),
                info = info,
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
            // Row 1002 (owner 2026-12-06: «Cuando entre dentro de las playlist quiero que siempre mantenga el mismo diseño con
            // marcos»): a list that wears the frame shows it whole, name and mark, as a centred card; any other keeps the hero.
            val generated = auraGeneratedCoverFor(playlist)
            if (newDesignHero && listState != null) {
                // Row 1044 (owner 2026-12-09: «así como muestra los marcos de Spotify en pantalla completa de sus playlists, así
                // mismo las quiero para las de YouTube Music»): the Spotify list page's hero — the cover the width of the page,
                // dissolving into it. Row 1049 (owner 2026-12-09, beta8: «siempre se vea en pantalla completa pero sin el marco»):
                // never the frame there, the list's plain cover.
                AuraAlbumHero(
                    thumbnailUrl = playlist.thumbnail,
                    albumId = null,
                    canvasPrimaryUrl = null,
                    canvasFallbackUrl = null,
                    canvasEnabled = false,
                    isPlaying = false,
                    listState = listState,
                    seed = playlist.id,
                )
            } else if (generated != null) {
                // The list's padding already holds the status bar (LocalPlayerAwareWindowInsets, top included).
                AuraFramedHeaderCard(statusBarInset = false) { side ->
                    AuraCover(
                        thumbnailUrl = playlist.thumbnail,
                        size = side,
                        seed = playlist.id,
                        shape = AuraShapes.Artwork,
                        decodeTo = if (rememberLeanMode()) 640 else 900,
                        ratio = 1f,
                        generated = generated,
                    )
                }
            } else {
            // 🔴 LA PORTADA, DE LADO A LADO (dueño, 2026-09-17, punto 6: *"hacer que la portada ocupe
            // todo el ancho de la pantalla, de lado a lado, sin orillas, manteniendo el efecto de cristal
            // borroso en la parte inferior para crear un diseño en armonía y que se vea completa, similar
            // a las portadas de los artistas"*).
            //
            // Era una tarjeta CENTRADA de 260/320 dp con 48 dp de margen a cada lado y esquinas
            // redondeadas. Ahora es la receta del héroe de artista: ancho completo, cuadrada, y con el
            // mismo cristal de abajo — la capa de la portada es la FUENTE del haze y una banda de 200 dp
            // la muestrea con `progressive`, así que el radio CRECE hacia abajo en vez de ser uniforme con
            // la opacidad en rampa. Esa diferencia es la que se lee "como cristal".
            //
            // El espaciador de 56 dp se va con la tarjeta: existía para despegarla de la barra superior, y
            // "sin orillas" significa precisamente que la imagen llega al borde de arriba — igual que la de
            // artista, que tampoco lo tiene.
            //
            // El contrato térmico se respeta igual: el desenfoque NO es a pantalla completa, se queda en
            // 200 dp para que su coste no crezca con el alto de la portada, mientras el oscurecido — que es
            // solo color — dispone del 70 % para subir. Una rampa corta obliga a una pendiente de opacidad
            // fuerte, y una pendiente fuerte ES el borde visible que se intenta evitar.
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                // Izado: dentro del Box de dentro el receptor implícito más cercano es BoxScope, no
                // BoxWithConstraintsScope, así que `maxWidth` no se alcanza ahí sin receptor explícito.
                val heroWidth = maxWidth
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        // Fila 355: dissolves into the page instead of ending on a line (AuraHeroFade.kt).
                        .auraHeroDissolve(),
                ) {
                    val heroHaze = remember { HazeState() }
                    // Lean mode (registry 395): no blur sampling, a smaller decode — the hero keeps its scrim and its dissolve.
                    val lean = rememberLeanMode()
                    // Row 1383: the «light effects» tier drops the hero band's blur too (the scrim and the dissolve stay).
                    val heroBlurOff = lean || iad1tya.echo.music.utils.rememberAuraLightTier()
                    Box(modifier = Modifier.fillMaxSize().then(if (heroBlurOff) Modifier else Modifier.hazeSource(heroHaze))) {
                        AuraCover(
                            thumbnailUrl = playlist.thumbnail,
                            size = heroWidth,
                            seed = playlist.id,
                            shape = RectangleShape,
                            decodeTo = if (lean) 640 else 1200,
                            ratio = 1f,
                        )
                    }

                    // El desenfoque progresivo. 200 dp y radio 32 dp, los valores del original.
                    // Owner 2026-12-11: sharp at rest, like the artist cover; the crystal band comes in once it scrolls.
                    val coverBlurOn by remember(listState) {
                        derivedStateOf {
                            listState != null && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .align(Alignment.BottomCenter)
                            .then(
                                if (heroBlurOff) {
                                    Modifier
                                } else if (!coverBlurOn) {
                                    Modifier
                                } else {
                                    Modifier.hazeEffect(heroHaze) {
                                        blurRadius = 32.dp
                                        // Row 1156: sampled at a third of the resolution, like the shell's glass (without noise: row 1063's mosaic at
                                        // that scale).
                                        noiseFactor = 0f
                                        inputScale = HazeInputScale.Fixed(AuraFixedGlass.HAZE_INPUT_SCALE)
                                        progressive = HazeProgressive.verticalGradient(
                                            startIntensity = 0f,
                                            endIntensity = 1f,
                                        )
                                    }
                                },
                            ),
                    )

                    // El oscurecido, APARTE y más alto que el desenfoque — ver arriba.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(heroWidth * 0.7f)
                            .align(Alignment.BottomCenter)
                            .drawWithCache {
                                val scrim = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, AuraPalette.PageGroundDrawn.copy(alpha = HERO_SCRIM_ALPHA)),
                                )
                                onDrawBehind { drawRect(scrim) }
                            },
                    )
                }
            }
            }

                // Row 1044: the Spotify list page's title sits right on the hero's dissolving foot.
                if (!newDesignHero) Spacer(Modifier.height(18.dp))

                info()
            }
        }
    }

    if (showDownloadSheet) {
        val downloadItems = remember(sheetSongs) { sheetSongs.map { it.toAuraDownloadItem() } }
        AuraDownloadSheet(
            songs = downloadItems,
            title = playlist.title,
            offlineState = downloadState,
            onDismiss = { showDownloadSheet = false },
        )
    }
}
