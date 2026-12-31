package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.ui.player.rememberSongCover
import iad1tya.echo.music.utils.exportedSongIdsOnDevice
import iad1tya.echo.music.constants.ExportedVideoIdsKey
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalSyncUtils
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ShowDownloadedPlaylistKey
import iad1tya.echo.music.constants.ShowExportedPlaylistKey
import iad1tya.echo.music.constants.ShowExportedVideosPlaylistKey
import iad1tya.echo.music.constants.ShowLikedPlaylistKey
import iad1tya.echo.music.constants.ShowTopPlaylistKey
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.constants.YtmSyncKey
import iad1tya.echo.music.db.getSongsByIdsFlowChunked
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SavedExternalListMenu
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.resolveLibraryPins
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.SavedExternalList
import iad1tya.echo.music.utils.rememberLibraryPins
import iad1tya.echo.music.utils.rememberSavedExternalLists
import iad1tya.echo.music.ui.newui.auraOpenDiscoveryList
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.LibraryAlbumsViewModel
import iad1tya.echo.music.viewmodels.LibraryArtistsViewModel
import iad1tya.echo.music.viewmodels.LibraryPlaylistsViewModel

/** The chips of «Tu biblioteca» on the TV, in the reference's order. */
internal enum class TvLibraryFilter { ALL, PLAYLISTS, PODCASTS, ALBUMS, ARTISTS }

/** The route of the full Aura library (sorting, editing, pins, import, local scan…), opened from the «Más» chip. */
internal const val TV_LIBRARY_MANAGE_ROUTE = "tv_library_manage"

/** One door of the library hub (Me gusta, Descargado…): a fixed route, the Aura library's own list. */
@Immutable
internal data class TvLibraryShortcut(val key: String, val title: String, val route: String)

/**
 * The library hub's doors for the TV, with the SAME toggles and routes as the Aura library (UI_INVENTORY §17.1.2): liked,
 * exported (songs and videos), my top, downloaded, favourite albums, podcasts, local, plus history and statistics
 * (the TV has no header actions for them). Pure, for test.
 */
internal fun tvLibraryShortcuts(
    showLiked: Boolean,
    showExported: Boolean,
    showExportedVideos: Boolean,
    showTop: Boolean,
    showDownloaded: Boolean,
    topSize: String,
    labels: Map<String, String>,
): List<TvLibraryShortcut> = buildList {
    fun door(key: String, route: String) = add(TvLibraryShortcut(key, labels[key].orEmpty(), route))
    if (showLiked) door("liked", "auto_playlist/liked")
    if (showDownloaded) door("downloaded", "auto_playlist/downloaded")
    if (showTop) door("top", "top_playlist/$topSize")
    door("favorite_albums", "favorite_albums")
    door("podcasts", "podcasts")
    if (showExported) door("exported", "auto_playlist/exported")
    if (showExportedVideos) door("exported_videos", "auto_playlist/exported_videos")
    door("local", "local_songs")
    door("history", "history")
    door("stats", "stats")
}

/** The doors that are lists of songs (Me gusta, Exportado, Mi top, Descargado): under «Listas» too. Pure. */
internal fun tvLibrarySongListDoors(shortcuts: List<TvLibraryShortcut>): List<TvLibraryShortcut> =
    shortcuts.filter { it.route.substringBefore('/').endsWith("_playlist") }

/**
 * Row 955: what is pinned in Biblioteca ▸ Fijados (by the user, or by Aura itself: «Descubrimiento semanal», «Recomendado para
 * ti (IA)») comes first, in the pin order, matched like the phone's Fijados ([resolveLibraryPins]); the rest keeps its order. A pin
 * that is not among [items] (another chip, or not in the library) adds nothing. Pure, for test.
 */
internal fun tvPinnedFirst(items: List<LocalItem>, pins: List<LibraryPin>): List<LocalItem> {
    if (pins.isEmpty() || items.isEmpty()) return items
    val pinned = resolveLibraryPins(
        pins,
        items.filterIsInstance<Playlist>(),
        items.filterIsInstance<Album>(),
        items.filterIsInstance<Artist>(),
    ).mapNotNull { it.playlist ?: it.album ?: it.artist }.distinct()
    if (pinned.isEmpty()) return items
    val pinnedSet = pinned.toHashSet()
    return pinned + items.filterNot { it in pinnedSet }
}

/**
 * Row 1006: the grid's library items ([tvPinnedFirst]) and the saved Spotify / Apple Music lists. A saved list pinned in Fijados
 * comes first with the other pins, in the pin order; the rest follow the library's items, as before. Pure, for test.
 */
internal fun tvWithSavedExternal(items: List<LocalItem>, saved: List<SavedExternalList>, pins: List<LibraryPin>): List<Any> {
    val savedByKey = saved.associateBy { it.key }
    if (pins.none { it.kind == LibraryPinKind.EXTERNAL_LIST && it.id in savedByKey }) return items + saved
    val pinned = resolveLibraryPins(
        pins,
        items.filterIsInstance<Playlist>(),
        items.filterIsInstance<Album>(),
        items.filterIsInstance<Artist>(),
    ).mapNotNull { r -> r.playlist ?: r.album ?: r.artist ?: if (r.pin.kind == LibraryPinKind.EXTERNAL_LIST) savedByKey[r.pin.id] else null }
        .distinct()
    val pinnedSet = pinned.toHashSet()
    return pinned + items.filterNot { it in pinnedSet } + saved.filterNot { it in pinnedSet }
}

/** One cover per place, in order: its first one no other place took yet, else its first; null without covers. Pure, for test. */
internal fun tvDoorCovers(places: List<List<String?>>): List<String?> {
    val taken = mutableSetOf<String>()
    return places.map { covers ->
        val own = covers.filterNot { it.isNullOrBlank() }
        (own.firstOrNull { it !in taken } ?: own.firstOrNull())?.also { taken += it }
    }
}

/** The glyph of a library door: the one the Aura library's shortcut tile draws for the same place (AuraLibraryTabs.kt). */
internal fun tvLibraryDoorIcon(key: String): ImageVector = when (key) {
    "liked" -> AuraIcons.HeartFilled
    "exported" -> AuraIcons.Export
    "exported_videos" -> AuraIcons.Video
    "top" -> AuraIcons.Speed
    "downloaded" -> AuraIcons.Downloaded
    "favorite_albums" -> AuraIcons.Album
    "podcasts" -> AuraIcons.Lyrics
    "local" -> AuraIcons.Device
    "history" -> AuraIcons.History
    else -> AuraIcons.Equalizer
}

/**
 * «Tu biblioteca» on the TV (the reference): chips (Todo · Listas · Podcasts · Álbumes · Artistas) over a dense grid of
 * covers, round for artists, with «Playlist • autor» under each. The data is the Aura library's (the same view models and
 * hub toggles); a long press opens each item's own menu; «Más» opens the full Aura library for what a grid does not show
 * (sorting, pins, editing, import, the local scan).
 */
@Composable
internal fun TvLibraryScreen(
    navController: NavController,
    playlistsViewModel: LibraryPlaylistsViewModel = hiltViewModel(),
    albumsViewModel: LibraryAlbumsViewModel = hiltViewModel(),
    artistsViewModel: LibraryArtistsViewModel = hiltViewModel(),
) {
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()
    var filterIndex by rememberSaveable { mutableIntStateOf(TvLibraryFilter.ALL.ordinal) }
    val filter = TvLibraryFilter.entries[filterIndex]

    val playlists by playlistsViewModel.allPlaylists.collectAsState()
    val albums by albumsViewModel.allAlbums.collectAsState()
    val artists by artistsViewModel.allArtists.collectAsState()
    // Row 1003: shown again, the artist photos whose request failed may be asked again (after their wait).
    LaunchedEffect(artistsViewModel) { artistsViewModel.onShown() }
    val pins by rememberLibraryPins()
    // Row 1006: the Spotify and Apple Music lists saved from their page, after the library's lists (read again when opened, so none
    // offline), as on the phone's Biblioteca ▸ Listas.
    val savedExternal by rememberSavedExternalLists()
    val offline = iad1tya.echo.music.utils.rememberOfflineState().offline
    val menuState = LocalMenuState.current
    val spotifyLabel = stringResource(R.string.artist_bio_source_spotify)
    val appleLabel = stringResource(R.string.album_description_source_apple)
    val topSize by rememberPreference(TopSize, "50")
    val (showLiked) = rememberPreference(ShowLikedPlaylistKey, true)
    val (showExported) = rememberPreference(ShowExportedPlaylistKey, true)
    val (showExportedVideos) = rememberPreference(ShowExportedVideosPlaylistKey, true)
    val (showTop) = rememberPreference(ShowTopPlaylistKey, true)
    val (showDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, true)
    // The account's lists not pulled yet arrive on open, as on the Aura library's tabs (its own cadence and cooldown).
    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val syncUtils = LocalSyncUtils.current
    LaunchedEffect(Unit) {
        if (ytmSync) syncUtils.tryAutoSync()
    }
    val labels = mapOf(
        "liked" to stringResource(R.string.liked),
        "exported" to stringResource(R.string.action_exported),
        "exported_videos" to stringResource(R.string.exported_videos_playlist),
        "top" to stringResource(R.string.my_top) + " $topSize",
        "downloaded" to stringResource(R.string.offline),
        "favorite_albums" to stringResource(R.string.favorite_albums),
        "podcasts" to stringResource(R.string.podcasts),
        "local" to stringResource(R.string.filter_local),
        "history" to stringResource(R.string.history),
        "stats" to stringResource(R.string.stats),
    )
    val shortcuts = tvLibraryShortcuts(showLiked, showExported, showExportedVideos, showTop, showDownloaded, topSize, labels)

    val libraryItems: List<LocalItem> = remember(filter, playlists, albums, artists, pins) {
        tvPinnedFirst(
            when (filter) {
                TvLibraryFilter.ALL -> playlists + albums + artists
                TvLibraryFilter.PLAYLISTS -> playlists
                TvLibraryFilter.PODCASTS -> emptyList()
                TvLibraryFilter.ALBUMS -> albums
                TvLibraryFilter.ARTISTS -> artists
            },
            pins,
        )
    }
    val shownExternal = if (!offline && (filter == TvLibraryFilter.ALL || filter == TvLibraryFilter.PLAYLISTS)) savedExternal else emptyList()
    val gridItems = remember(libraryItems, shownExternal, pins) { tvWithSavedExternal(libraryItems, shownExternal, pins) }
    // The cover peeking out of the doors that hold the listener's own music.
    val database = LocalDatabase.current
    val likedCovers by remember(database) { database.latestLikedCovers(TV_LIBRARY_DOOR_COVERS) }.collectAsState(initial = emptyList())
    val downloadedCovers by remember(database) { database.latestDownloadedCovers(TV_LIBRARY_DOOR_COVERS) }.collectAsState(initial = emptyList())
    val localCovers by remember(database) { database.latestLocalCovers(TV_LIBRARY_DOOR_COVERS) }.collectAsState(initial = emptyList())
    val context = LocalContext.current
    val (exportedVideoIds) = rememberPreference(ExportedVideoIdsKey, "")
    // Asked once per visit: the listening history grows with every song, and the exports are looked up on the disk.
    val visitCovers by produceState(emptyMap<String, List<String?>>(), database, exportedVideoIds) {
        value = withContext(Dispatchers.IO) {
            suspend fun covers(ids: List<String>) =
                if (ids.isEmpty()) emptyList() else database.getSongsByIdsFlowChunked(ids.take(TV_LIBRARY_DOOR_COVERS)).first().map { it.song.thumbnailUrl }
            mapOf(
                "top" to database.topSongsByPlays(0L, TV_LIBRARY_DOOR_COVERS).first().map { it.song.thumbnailUrl },
                "history" to database.recentEventsWithSong(TV_LIBRARY_DOOR_COVERS).first().map { it.song.song.thumbnailUrl },
                "exported" to covers(exportedSongIdsOnDevice(context).first()),
                "exported_videos" to covers(exportedVideoIds.split(",").filter { it.isNotBlank() }),
            )
        }
    }
    val doorCovers = remember(likedCovers, downloadedCovers, albums, localCovers, visitCovers) {
        val places = mapOf(
            "liked" to likedCovers,
            "downloaded" to downloadedCovers,
            "favorite_albums" to albums.map { it.album.thumbnailUrl },
            "local" to localCovers,
        ) + visitCovers
        places.keys.zip(tvDoorCovers(places.values.toList())).toMap()
    }
    // The page's picture: an artist of the library, else the last song liked.
    val backdrop = remember(artists, likedCovers) {
        artists.firstNotNullOfOrNull { it.artist.thumbnailUrl?.takeIf(String::isNotBlank) } ?: likedCovers.firstOrNull()
    }
    val doors = when (filter) {
        TvLibraryFilter.ALL -> shortcuts
        TvLibraryFilter.PLAYLISTS -> tvLibrarySongListDoors(shortcuts)
        TvLibraryFilter.PODCASTS -> shortcuts.filter { it.key == "podcasts" }
        else -> emptyList()
    }
    memory.RestoreFocus(ready = true)

    val chipLabels = listOf(
        stringResource(R.string.filter_all),
        stringResource(R.string.filter_playlists),
        stringResource(R.string.podcasts),
        stringResource(R.string.filter_albums),
        stringResource(R.string.filter_artists),
    )
    Box(Modifier.fillMaxSize().tvGround()) {
        TvBackdrop(rememberSongCover(backdrop, searching = null), Modifier.tvBleedUnderTopBar().graphicsLayer { alpha = TV_LIBRARY_BACKDROP }, widthFraction = 0.8f, heightFraction = 1f, wash = true)
    }
    Column(Modifier.fillMaxSize().tvDownTo(memory.music)) {
        TvLazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 10.dp),
            modifier = Modifier.focusRestorer().tvTop(memory),
        ) {
            itemsIndexed(chipLabels) { index, label ->
                TvChip(
                    text = label,
                    selected = filterIndex == index,
                    onClick = { ActionLog.tap(ActionId.TV_LIB_CHIP); filterIndex = index },
                )
            }
            item(key = "manage") {
                TvChip(
                    text = stringResource(R.string.tv_library_manage),
                    selected = false,
                    onClick = { ActionLog.tap(ActionId.TV_LIB_MANAGE); navController.navigate(TV_LIBRARY_MANAGE_ROUTE) },
                )
            }
        }
        // One grid state per chip, saved with the screen: Back (and a chip chosen again) comes back to the same place.
        val gridStates = TvLibraryFilter.entries.map { chip ->
            key(chip.ordinal) { rememberSaveable(saver = LazyGridState.Saver) { LazyGridState() } }
        }
        val gridState = gridStates[filterIndex]
        // The tab pressed again: the grid back to the top, the remote on the chips.
        memory.ScrollToTopOnReselect(navController) { gridState.animateScrollToItem(0) }
        val inset = with(LocalDensity.current) { TvLargeRowInset.toPx() }
        CompositionLocalProvider(
            LocalTvLargeCards provides true,
            LocalBringIntoViewSpec provides remember(inset) { TvWholeSpec(inset) },
        ) {
            LazyVerticalGrid(
                state = gridState,
                // Six cards or five doors per row: every cell carries half the gap at each side.
                columns = GridCells.Fixed(TV_LARGE_CARDS_PER_ROW * TV_LIBRARY_DOORS_PER_ROW),
                contentPadding = PaddingValues(horizontal = TvSpacing.Edge - TvLargeCardGap / 2, vertical = TvLargeRowInset),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(memory.fallback)
                    .tvMusic(memory.music)
                    .focusRestorer(),
            ) {
                items(doors, key = { "door_" + it.key }, span = { GridItemSpan(TV_LARGE_CARDS_PER_ROW) }) { door ->
                    val doorKey = "door_" + door.key
                    TvColourCard(
                        title = door.title,
                        look = tvDoorLook(door.key),
                        icon = tvLibraryDoorIcon(door.key),
                        covers = listOfNotNull(doorCovers[door.key]),
                        coverSize = 48.dp,
                        style = TvType.CardTitle.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier
                            .tvWholeOnly(gridState, doorKey)
                            .padding(horizontal = TvLargeCardGap / 2)
                            .height(TvLibraryDoorHeight)
                            .tvRemembered(memory, doorKey),
                        onFocused = { memory.key = doorKey },
                        onClick = { ActionLog.tap(ActionId.TV_LIB_SHORTCUT); navController.navigate(door.route) },
                    )
                }
                if (doors.isNotEmpty() && gridItems.isNotEmpty()) {
                    item(key = "yours", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(R.string.tv_library_yours),
                            style = TvType.Shelf,
                            color = TvColors.OnGround,
                            modifier = Modifier.tvWholeOnly(gridState, "yours").padding(horizontal = TvLargeCardGap / 2),
                        )
                    }
                }
                items(
                    gridItems,
                    key = { if (it is LocalItem) it.javaClass.simpleName + it.id else "saved_external_" + (it as SavedExternalList).key },
                    span = { GridItemSpan(TV_LIBRARY_DOORS_PER_ROW) },
                ) { item ->
                    if (item is LocalItem) {
                        TvCard(
                            tile = item.toTvTile(kinds),
                            modifier = Modifier.tvWholeOnly(gridState, item.javaClass.simpleName + item.id).wrapContentWidth(),
                            memory = memory,
                            onClick = { ActionLog.tap(ActionId.TV_LIB_ITEM); actions.openLocal(item) },
                            onLongClick = { ActionLog.tap(ActionId.TV_LIB_ITEM_MENU); actions.menuLocal(item) },
                        )
                        return@items
                    }
                    val saved = item as SavedExternalList
                    val key = ArtistLists.parseKey(saved.key) ?: return@items
                    TvCard(
                        tile = TvTile(
                            key = "saved_external_" + saved.key,
                            title = saved.title,
                            subtitle = if (key.kind == ArtistLists.Kind.SPOTIFY_PLAYLIST) spotifyLabel else appleLabel,
                            artworkUrl = saved.coverUrl,
                        ),
                        modifier = Modifier.tvWholeOnly(gridState, "saved_external_" + saved.key).wrapContentWidth(),
                        memory = memory,
                        onClick = { ActionLog.tap(ActionId.LIB_EXTERNAL_LIST); auraOpenDiscoveryList(navController, key, saved.title, saved.coverUrl) },
                        onLongClick = {
                            ActionLog.tap(ActionId.TV_LIB_ITEM_MENU)
                            menuState.show { SavedExternalListMenu(key, saved.title, saved.coverUrl, menuState::dismiss) }
                        },
                    )
                }
                if (doors.isEmpty() && gridItems.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { TvMessage(stringResource(R.string.tv_library_empty)) }
                }
            }
        }
    }
}

private const val TV_LIBRARY_DOORS_PER_ROW = 5
private val TvLibraryDoorHeight = 66.dp

/** Covers read for a door, so two doors that share songs still show different ones. */
private const val TV_LIBRARY_DOOR_COVERS = 4

/** How strong the page's picture is under its tiles. */
private const val TV_LIBRARY_BACKDROP = 0.45f
