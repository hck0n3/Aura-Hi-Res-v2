package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.pullToRefresh
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudFolderTree
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.cloud.CloudSongFilter
import iad1tya.echo.music.cloud.isCloudSongId
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.enqueueSongDownloads
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.LocalAlbumRadio
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.AddToPlaylistDialog
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.ArtistMenu
import iad1tya.echo.music.ui.menu.AutoPlaylistMenu
import iad1tya.echo.music.ui.menu.SelectionSongMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.viewmodels.CloudLibraryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Registry row 1212 (owner 2026-12-14: «NECESITO QUE EN LA BIBLIOTECA HAYA UN APARTADO PARA ESA MÚSICA DE NUBE, QUE SE
 * SINCRONICE DESDE ALLÍ») — Biblioteca ▸ «Nube» (route `cloud_library`): the songs of the folders chosen in Ajustes ▸ Nube.
 * Tapping a song plays it from the cloud (row 892), or from its download (row 893). «Sincronizar» (the card, or pulling the
 * page) runs the cloud index; «Nube (OneDrive y Dropbox)» opens Ajustes ▸ Nube to connect an account or choose folders.
 * Nothing runs on its own: no timer, no polling.
 *
 * Owner 2026-12-21 («que sea como otro reproductor donde se pueda explorar por álbumes, y carpetas y canciones, bien ordenado
 * como un reproductor de música en nube profesional, y agrega todo lo que tú creas que haga falta»): no longer one flat list.
 * Its own player inside the Biblioteca: Inicio, Álbumes, Artistas, Carpetas and Canciones ([AuraCloudTab], drawn in
 * AuraCloudPlayerTabs.kt) and a search of the whole cloud.
 */
@Composable
fun CloudLibraryScreenHost(navController: NavController) {
    AuraPaletteSync()
    CompositionLocalProvider(LocalAuraBrandWhenMissing provides true) { AuraCloudLibraryScreen(navController) }
}

/** The search a folder was opened from ([folder]), and where the page was before it: Back returns to both. */
private data class CloudSearchBehind(val words: String, val tab: AuraCloudTab, val folderAt: String?, val folder: String) : java.io.Serializable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuraCloudLibraryScreen(
    navController: NavController,
    viewModel: CloudLibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val database = LocalDatabase.current
    val syncUtils = LocalSyncUtils.current
    val scope = rememberCoroutineScope()
    val openArtist = rememberOpenArtist(navController)
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsStateWithLifecycle()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsStateWithLifecycle()

    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val browse by viewModel.browse.collectAsStateWithLifecycle()
    val songList by viewModel.songList.collectAsStateWithLifecycle()
    val songView by viewModel.songView.collectAsStateWithLifecycle()
    val albumList by viewModel.albumList.collectAsStateWithLifecycle()
    val artistList by viewModel.artistList.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val found by viewModel.found.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val progress by viewModel.progress.collectAsStateWithLifecycle()
    // Each time the page shows (coming back from Ajustes ▸ Nube included): a file read, no network.
    LaunchedEffect(Unit) { viewModel.loadFolders() }

    val name = stringResource(R.string.cloud_library_title)
    val hasFolders = ui.hasFolders == true
    val openSettings = { navController.navigate("settings/cloud") }

    var tab by rememberSaveable { mutableStateOf(AuraCloudTab.HOME) }
    // Null until the user moves: Carpetas opens at the first folder that holds something ([CloudFolderTree.start]).
    var folderAt by rememberSaveable { mutableStateOf<String?>(null) }
    var searchBehind by rememberSaveable { mutableStateOf<CloudSearchBehind?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var addToPlaylistId by rememberSaveable { mutableStateOf<String?>(null) }
    // Each page, and each folder, keeps its own scroll: coming back to it is coming back to where it was.
    val pages = rememberSaveableStateHolder()

    val library = browse
    val tree = library?.folders
    val folder = tree?.let { it.nearest(folderAt ?: it.start()) } ?: CloudFolderTree.ROOT
    val folderSongs = remember(library, folder) { library?.let { l -> l.folders.songsIn(folder).mapNotNull(l.byId::get) }.orEmpty() }
    val shown = when {
        searching -> found?.songs.orEmpty()
        tab == AuraCloudTab.FOLDERS -> folderSongs
        else -> songList.orEmpty()
    }

    val closeSearch = {
        searching = false
        viewModel.setQuery("")
        viewModel.setSelection(null)
        focusManager.clearFocus()
    }
    val openFolder = { path: String ->
        folderAt = path
        // Kept while inside the folder that was found.
        if (searchBehind?.folder?.let { path == it || path.startsWith("$it/") } != true) searchBehind = null
        viewModel.setSelection(null)
    }
    // What the filter, the words or a sync take off the list is no longer marked: the menu acts only on what is seen.
    LaunchedEffect(shown) {
        val marked = selection ?: return@LaunchedEffect
        if (library == null || (tab == AuraCloudTab.SONGS && !searching && songList == null)) return@LaunchedEffect
        val visible = shown.mapTo(HashSet()) { it.id }
        if (!visible.containsAll(marked)) viewModel.setSelection(marked.intersect(visible).takeIf { it.isNotEmpty() })
    }
    // The selection first, then the search, then back to the results or one folder up; the header's arrow does the same.
    val backInside: (() -> Unit)? = when {
        selection != null -> ({ viewModel.setSelection(null) })
        searching -> closeSearch
        tab != AuraCloudTab.FOLDERS || tree == null -> null
        searchBehind != null && folder == searchBehind?.folder -> ({
            searchBehind?.let { behind ->
                viewModel.setQuery(behind.words)
                tab = behind.tab
                folderAt = behind.folderAt
            }
            searchBehind = null
            searching = true
        })
        folder != CloudFolderTree.ROOT && folder != tree.start() -> ({ openFolder(CloudFolderTree.parent(folder)) })
        else -> null
    }
    BackHandler(backInside != null) { backInside?.invoke() }

    val contextId = "AP:cloud"
    val playedInShuffle = rememberPlayedShuffleSet(contextId)
    val everySong = songs.orEmpty()
    val playedCount = remember(playedInShuffle, songs) { everySong.count { it.id in playedInShuffle } }

    fun play(title: String, queue: List<Song>, start: Song?, memory: String?) {
        if (queue.isEmpty()) return
        playerConnection.playQueue(
            ListQueue(
                title = title,
                items = queue.map { it.toMediaItem() },
                startIndex = if (start == null) 0 else queue.indexOfFirst { it.id == start.id }.coerceAtLeast(0),
                contextId = memory,
            ),
        )
    }
    val onShuffleAll = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = playedCount,
        totalCount = everySong.size,
    ) { resetMemory ->
        auraStartSongCollectionShuffle(playerConnection, name, everySong, contextId, playedInShuffle, resetMemory)
    }
    fun songsUnder(path: String): List<Song> = library?.let { l -> l.folders.songsUnder(path).mapNotNull(l.byId::get) }.orEmpty()
    fun folderTitle(path: String): String = CloudFolderTree.nameOf(path).ifEmpty { name }
    fun toggle(song: Song) {
        val marked = selection.orEmpty()
        viewModel.setSelection(if (song.id in marked) marked - song.id else marked + song.id)
    }
    fun toggleOrPlay(song: Song, start: () -> Unit) {
        if (song.id == mediaMetadata?.id) playerConnection.togglePlayPause() else start()
    }

    val taps = AuraCloudTaps(
        song = { queue, song ->
            if (selection != null) {
                ActionLog.tap(ActionId.CLOUDLIB_SELECT)
                toggle(song)
            } else {
                ActionLog.tap(ActionId.CLOUDLIB_SONG)
                // «Canciones» without a filter is the whole cloud: the same no-repeat memory as its «Aleatorio».
                val whole = !searching && tab == AuraCloudTab.SONGS && songView?.filter == CloudSongFilter.ALL
                val title = if (!searching && tab == AuraCloudTab.FOLDERS) folderTitle(folder) else name
                toggleOrPlay(song) {
                    // A song found starts there and the rest of the cloud follows, as searching in any list of the Biblioteca.
                    if (searching) play(name, everySong, song, contextId) else play(title, queue, song, contextId.takeIf { whole })
                }
            }
        },
        card = { title, queue, song ->
            ActionLog.tap(ActionId.CLOUDLIB_CARD)
            toggleOrPlay(song) { play(title, queue, song, null) }
        },
        songMenu = { song ->
            ActionLog.tap(ActionId.CLOUDLIB_SONG_MENU)
            menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
        },
        songLongPress = { song ->
            ActionLog.tap(ActionId.CLOUDLIB_SELECT)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            toggle(song)
        },
        like = { song ->
            val toggled = song.song.toggleLike()
            database.query {
                update(toggled)
                syncUtils.likeSong(toggled)
            }
        },
        addToPlaylist = { song -> addToPlaylistId = song.id },
        album = { album -> ActionLog.tap(ActionId.CLOUDLIB_ALBUM); navController.navigateOnce("album/${album.id}") },
        albumPlay = { album ->
            ActionLog.tap(ActionId.CLOUDLIB_ALBUM_PLAY)
            scope.launch {
                withContext(Dispatchers.IO) { database.albumWithSongs(album.id).firstOrNull() }?.let {
                    playerConnection.playQueue(LocalAlbumRadio(it, contextId = ShuffleContexts.album(it.album.id)))
                }
            }
        },
        albumMenu = { album ->
            ActionLog.tap(ActionId.CLOUDLIB_ALBUM_MENU)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch {
                withContext(Dispatchers.IO) { database.album(album.id).firstOrNull() }?.let {
                    menuState.show { AlbumMenu(it, navController, menuState::dismiss) }
                }
            }
        },
        artist = { artist -> ActionLog.tap(ActionId.CLOUDLIB_ARTIST); openArtist(artist.id) {} },
        artistMenu = { artist ->
            ActionLog.tap(ActionId.CLOUDLIB_ARTIST_MENU)
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            scope.launch {
                withContext(Dispatchers.IO) { database.artist(artist.id).firstOrNull() }?.let {
                    menuState.show { ArtistMenu(it, scope, menuState::dismiss) }
                }
            }
        },
        folder = { path ->
            ActionLog.tap(ActionId.CLOUDLIB_FOLDER)
            val behind = if (searching) CloudSearchBehind(query, tab, folderAt, path) else searchBehind
            if (searching) closeSearch()
            tab = AuraCloudTab.FOLDERS
            searchBehind = behind
            openFolder(path)
        },
        folderUp = { path -> ActionLog.tap(ActionId.CLOUDLIB_FOLDER_UP); openFolder(path) },
        folderPlay = { path -> ActionLog.tap(ActionId.CLOUDLIB_FOLDER_PLAY); play(folderTitle(path), songsUnder(path), null, null) },
        folderShuffle = { path ->
            ActionLog.tap(ActionId.CLOUDLIB_FOLDER_SHUFFLE)
            auraStartSongCollectionShuffle(playerConnection, folderTitle(path), songsUnder(path), null, emptySet(), resetMemory = true)
        },
        folderMenu = { path ->
            ActionLog.tap(ActionId.CLOUDLIB_FOLDER_MENU)
            val inside = songsUnder(path)
            if (inside.isNotEmpty()) {
                menuState.show { SelectionSongMenu(songSelection = inside, onDismiss = menuState::dismiss, clearAction = {}) }
            }
        },
    )

    val rows = AuraCloudRowState(mediaMetadata?.id, isPlaying, playedInShuffle, selection, rememberOfflineState().offline)
    val playRow: @Composable () -> Unit = {
        // With a filter on, the buttons are of what is listed.
        val whole = tab != AuraCloudTab.SONGS || songView?.filter == CloudSongFilter.ALL
        val listed = if (tab == AuraCloudTab.SONGS) songList.orEmpty() else everySong
        AuraCloudPlayRow(
            onPlay = { ActionLog.tap(ActionId.CLOUDLIB_PLAY_ALL); play(name, listed, null, contextId.takeIf { whole }) },
            onShuffle = {
                ActionLog.tap(ActionId.CLOUDLIB_SHUFFLE_ALL)
                if (whole) onShuffleAll() else auraStartSongCollectionShuffle(playerConnection, name, listed, null, emptySet(), resetMemory = true)
            },
            onMore = {
                ActionLog.tap(ActionId.CLOUDLIB_MORE)
                menuState.show {
                    AutoPlaylistMenu(
                        downloadState = Download.STATE_STOPPED,
                        onQueue = { playerConnection.addToQueue(listed.map { it.toMediaItem() }) },
                        onDownload = {
                            listed.forEach { song -> enqueueSongDownloads(context, song.id, song.song.title, isVideoSong = false) }
                        },
                        onDismiss = menuState::dismiss,
                    )
                }
            },
            moreLabel = stringResource(R.string.cd_collection_more_options),
            modifier = Modifier.padding(top = 10.dp),
            playedCount = playedCount.takeIf { whole },
            total = everySong.size,
            meta = if (tab == AuraCloudTab.SONGS || library == null) {
                null
            } else {
                pluralStringResource(R.plurals.n_song, everySong.size, everySong.size) + " · " + makeTimeString(library.totalSeconds * 1000L)
            },
        )
    }
    val card: @Composable (Modifier) -> Unit = { modifier ->
        AuraCloudLibraryCard(
            // The numbers are those of the tabs, once they are known.
            ui = if (library == null) ui else ui.copy(stats = ui.stats?.copy(songs = library.songs.size, albums = library.albums.size, artists = library.artists.size)),
            progress = progress,
            hasFolders = hasFolders,
            onClick = { ActionLog.tap(ActionId.CLOUDLIB_SYNC); viewModel.sync() },
            onSettings = { ActionLog.tap(ActionId.CLOUDLIB_SETTINGS); openSettings() },
            modifier = modifier,
        )
    }

    AuraPageGround(everySong.firstOrNull()?.song?.thumbnailUrl)
    val bitChord = auraBitChordChrome()
    // Row 1205 (review 2): at screen level, so the foot is still there when it scrolls back in.
    // Owner 2026-12-22 («no coinciden las sugerencias con lo que estoy escuchando»): about the artist that plays when it is the
    // cloud's, about the open folder in «Carpetas», about the whole cloud otherwise.
    val playingArtists = mediaMetadata?.takeIf { it.id.isCloudSongId() }?.artists?.mapNotNull { it.id }.orEmpty()
    val footSongs = remember(everySong, library, tab, folder, folderSongs, playingArtists, bitChord) {
        when {
            !bitChord -> emptyList()
            tab == AuraCloudTab.FOLDERS && folderSongs.isNotEmpty() -> folderSongs
            // A folder of folders: what is under it.
            tab == AuraCloudTab.FOLDERS && folder != CloudFolderTree.ROOT ->
                library?.let { l -> l.folders.songsUnder(folder).mapNotNull(l.byId::get) }.orEmpty().ifEmpty { everySong }
            else -> everySong.filter { song -> song.artists.any { it.id in playingArtists } }.ifEmpty { everySong }
        }
    }
    val footerPage = rememberFooterPage<Song>(footSongs) { it.asFooterSong() }
    val foot: (@Composable (Modifier) -> Unit)? = if (!bitChord) null else ({ modifier ->
        AuraSuggestedFooter(
            footerPage = footerPage,
            withOnline = true,
            ofCloud = true,
            excludeIds = emptySet(),
            navController = navController,
            modifier = modifier,
        )
    })
    val pullRefreshState = rememberPullToRefreshState()
    val bottomPadding = LocalPlayerAwareWindowInsets.current.union(WindowInsets.ime)
        .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal).asPaddingValues()

    addToPlaylistId?.let { id ->
        AddToPlaylistDialog(
            isVisible = true,
            songIdsForMembership = listOf(id),
            onGetSong = { listOf(id) },
            onDismiss = { addToPlaylistId = null },
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(rememberAuraBloom(mediaMetadata?.id), intensity = 0.40f)
            .pullToRefresh(
                state = pullRefreshState,
                isRefreshing = ui.syncing,
                enabled = hasFolders,
                onRefresh = { ActionLog.tap(ActionId.CLOUDLIB_PULL_SYNC); viewModel.sync() },
            ),
    ) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top))) {
            val marked = selection
            AuraDetailHeader(
                title = if (marked != null) pluralStringResource(R.plurals.n_selected, marked.size, marked.size) else name,
                onBack = {
                    if (marked != null) {
                        ActionLog.tap(ActionId.CLOUDLIB_SELECT_CLOSE)
                        viewModel.setSelection(null)
                    } else {
                        ActionLog.tap(ActionId.CLOUDLIB_BACK)
                        if (backInside != null) backInside() else navController.navigateUp()
                    }
                },
                big = bitChord,
                trailing = {
                    if (marked != null) {
                        CloudSelectionActions(
                            marked = marked,
                            shown = shown,
                            onMark = viewModel::setSelection,
                            onMenu = {
                                menuState.show {
                                    SelectionSongMenu(
                                        songSelection = everySong.filter { it.id in marked },
                                        onDismiss = menuState::dismiss,
                                        clearAction = { viewModel.setSelection(null) },
                                    )
                                }
                            },
                        )
                    } else if (everySong.isNotEmpty()) {
                        if (hasFolders && !searching) {
                            AuraIconButton(
                                icon = ImageVector.vectorResource(R.drawable.sync),
                                contentDescription = stringResource(R.string.action_sync),
                                enabled = !ui.syncing,
                                onClick = { ActionLog.tap(ActionId.CLOUDLIB_SYNC); viewModel.sync() },
                            )
                        }
                        // Row 2324: the cloud's lists that fill themselves, as Aura PC has them.
                        if (!searching) {
                            AuraIconButton(
                                icon = ImageVector.vectorResource(R.drawable.auto_awesome),
                                contentDescription = stringResource(R.string.own_auto_title),
                                onClick = { ActionLog.tap(ActionId.OWN_AUTO_PAGE); navController.navigate("own_auto_lists/cloud") },
                            )
                        }
                        AuraIconButton(
                            icon = if (searching) AuraReleaseCloseIcon else AuraIcons.Search,
                            contentDescription = stringResource(if (searching) R.string.close else R.string.cloud_browse_search),
                            onClick = { ActionLog.tap(ActionId.CLOUDLIB_SEARCH); if (searching) closeSearch() else searching = true },
                        )
                    }
                },
            )
            when {
                // Nothing until the folders are read too, so the empty state never says the wrong thing first.
                songs == null || library == null || ui.hasFolders == null -> Unit
                everySong.isEmpty() -> LazyColumn(contentPadding = bottomPadding, modifier = Modifier.fillMaxSize()) {
                    if (hasFolders) {
                        item(key = "aura_cloud_first_card", contentType = "aura_cloud_card") { card(Modifier) }
                    }
                    if (!ui.syncing) {
                        item(key = "aura_cloud_empty", contentType = "aura_cloud_empty") {
                            AuraEmpty(
                                text = stringResource(if (hasFolders) R.string.cloud_library_empty else R.string.cloud_library_setup),
                                actionLabel = if (hasFolders) null else stringResource(R.string.cloud_title),
                                onAction = { ActionLog.tap(ActionId.CLOUDLIB_SETTINGS); openSettings() },
                            )
                        }
                    }
                }
                searching -> {
                    val focusRequester = remember { FocusRequester() }
                    // Coming back from an album found keeps the words and does not raise the keyboard over the results.
                    LaunchedEffect(Unit) { if (viewModel.query.value.isEmpty()) focusRequester.requestFocus() }
                    AuraInlineSearchField(
                        value = query,
                        onValueChange = viewModel::setQuery,
                        placeholder = stringResource(R.string.cloud_browse_search),
                        focusRequester = focusRequester,
                        onSearch = { focusManager.clearFocus() },
                    )
                    pages.SaveableStateProvider("search") { AuraCloudSearchResults(found, bottomPadding, rows, taps) }
                }
                else -> {
                    AuraCloudTabs(tab) {
                        tab = it
                        searchBehind = null
                        viewModel.clearSyncResult()
                        viewModel.setSelection(null)
                    }
                    val syncNews = ui.syncing || ui.failed || ui.result != null
                    // Inicio says it on its card; the other tabs, in a line.
                    if (syncNews && tab != AuraCloudTab.HOME) {
                        Text(
                            cloudSyncStatus(ui),
                            style = AuraType.RowSubtitle,
                            color = AuraPalette.OnGroundMuted,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = AuraSpacing.Gutter, vertical = 4.dp),
                        )
                    }
                    pages.SaveableStateProvider(if (tab == AuraCloudTab.FOLDERS) "folder:$folder" else tab.name) {
                        when (tab) {
                            AuraCloudTab.HOME -> AuraCloudHomeTab(library, bottomPadding, rows, taps, playRow, card, cardFirst = syncNews)
                            AuraCloudTab.ALBUMS -> albumList?.let { AuraCloudAlbumsTab(it, bottomPadding, mediaMetadata?.album?.id, isPlaying, taps) }
                            AuraCloudTab.ARTISTS -> artistList?.let {
                                // A song's stand-in cover is not a person's photo.
                                CompositionLocalProvider(LocalAuraBrandWhenMissing provides false) { AuraCloudArtistsTab(it, bottomPadding, taps) }
                            }
                            AuraCloudTab.FOLDERS -> AuraCloudFoldersTab(library, folder, folderSongs, bottomPadding, rows, taps, foot)
                            AuraCloudTab.SONGS -> songList?.let { list ->
                                AuraCloudSongsTab(
                                    songs = list,
                                    view = songView ?: CloudLibraryViewModel.SongView(),
                                    onView = viewModel::setSongView,
                                    padding = bottomPadding,
                                    rows = rows,
                                    taps = taps,
                                    playRow = playRow,
                                    // Owner 2026-12-12 («siempre tiene que haber abajo contenido sugerido»), as the other lists.
                                    foot = foot,
                                )
                            }
                        }
                    }
                }
            }
        }
        if (hasFolders) AuraPullRefreshIndicator(state = pullRefreshState, isRefreshing = ui.syncing)
    }
}

/** While selecting: all of what is listed, and the menu of what is marked. */
@Composable
private fun CloudSelectionActions(marked: Set<String>, shown: List<Song>, onMark: (Set<String>) -> Unit, onMenu: () -> Unit) {
    val all = shown.isNotEmpty() && shown.all { it.id in marked }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = all,
            onCheckedChange = {
                ActionLog.tap(ActionId.CLOUDLIB_SELECT_ALL)
                onMark(if (all) emptySet() else shown.mapTo(HashSet()) { it.id })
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
            enabled = marked.isNotEmpty(),
            onClick = { ActionLog.tap(ActionId.CLOUDLIB_SELECT_MENU); onMenu() },
        )
    }
}

/** The line under the numbers: the same words as «Actualizar música de la nube» in Ajustes ▸ Nube (row 891). */
@Composable
private fun cloudSyncStatus(ui: CloudLibraryViewModel.Ui): String {
    val result = ui.result
    return when {
        // Until the index reports its first step (it may be waiting for one started elsewhere).
        ui.syncing -> stringResource(R.string.cloud_index_running)
        ui.failed -> stringResource(R.string.cloud_error_generic)
        result == null -> stringResource(R.string.cloud_import_no_download)
        result.complete -> stringResource(R.string.cloud_index_done, result.songs)
        else -> stringResource(R.string.cloud_index_done, result.songs) + " " + stringResource(R.string.cloud_index_partial)
    }
}

/**
 * Owner 2026-12-21 («estético y pro al estilo de Aura»): one card above the songs instead of two plain rows — the library's
 * numbers (songs, albums, artists, what it weighs in the cloud), the import's live progress, «Sincronizar» (Aura's gradient
 * button; only with folders chosen) and «Nube (OneDrive y Dropbox)» (Ajustes ▸ Nube).
 */
@Composable
private fun AuraCloudLibraryCard(
    ui: CloudLibraryViewModel.Ui,
    progress: CloudLibraryIndexer.Progress?,
    hasFolders: Boolean,
    /** «Sincronizar». */
    onClick: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = auraCloudDarkSkin()
    val stats = ui.stats
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 6.dp)
            .clip(AuraShapes.Card)
            .background(AuraPalette.CardFill)
            .background(
                Brush.linearGradient(
                    listOf(AuraPalette.Teal.copy(alpha = 0.16f), AuraPalette.Blue.copy(alpha = 0.08f), AuraPalette.Violet.copy(alpha = 0.14f)),
                ),
            )
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(16.dp),
    ) {
        if (stats != null && stats.songs > 0) AuraCloudStats(skin, stats)
        if (hasFolders) {
            AuraCloudImportStatus(skin, running = ui.syncing, progress = progress, idle = cloudSyncStatus(ui), failed = ui.failed)
        }
        if (hasFolders) {
            AuraCloudGradientButton(
                skin,
                stringResource(R.string.action_sync),
                onClick = onClick,
                enabled = !ui.syncing,
                icon = R.drawable.sync,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AuraCloudOutlineButton(
            skin,
            stringResource(R.string.cloud_title),
            onClick = onSettings,
            icon = R.drawable.cloud,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
