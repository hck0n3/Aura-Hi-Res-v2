package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudAlbumRow
import iad1tya.echo.music.cloud.CloudAlbumSort
import iad1tya.echo.music.cloud.CloudArtistRow
import iad1tya.echo.music.cloud.CloudArtistSort
import iad1tya.echo.music.cloud.CloudBrowse
import iad1tya.echo.music.cloud.CloudFolderTree
import iad1tya.echo.music.cloud.CloudSongFilter
import iad1tya.echo.music.cloud.CloudSongSort
import iad1tya.echo.music.constants.CloudAlbumSortDescendingKey
import iad1tya.echo.music.constants.CloudAlbumSortKey
import iad1tya.echo.music.constants.CloudAlbumViewTypeKey
import iad1tya.echo.music.constants.CloudArtistSortDescendingKey
import iad1tya.echo.music.constants.CloudArtistSortKey
import iad1tya.echo.music.constants.CloudArtistViewTypeKey
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.LibraryViewType
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.ui.component.DraggableScrollbar
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.OwnArtistFollow
import iad1tya.echo.music.utils.followedNameKeys
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberLibraryArtistPhoto
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.CloudLibraryViewModel

/*
 * Owner 2026-12-21 («que sea como otro reproductor donde se pueda explorar por álbumes, carpetas y canciones») — the pages of
 * Biblioteca ▸ «Nube» (AuraCloudLibraryScreen.kt): Inicio, Álbumes, Artistas, Carpetas, Canciones and the search. They only
 * draw what CloudBrowse computed and hand every tap to [AuraCloudTaps]; the cards, rows, sort pill and grids are the ones the
 * rest of the Biblioteca uses.
 */

internal enum class AuraCloudTab(val label: Int) {
    HOME(R.string.home),
    ALBUMS(R.string.albums),
    ARTISTS(R.string.artists),
    FOLDERS(R.string.local_folders),
    SONGS(R.string.songs),
}

/** What the pages can ask for; the screen does it. */
internal class AuraCloudTaps(
    /** A song of the shown list [queue]. */
    val song: (queue: List<Song>, song: Song) -> Unit,
    /** A card of a shelf: the shelf is the queue. */
    val card: (title: String, queue: List<Song>, song: Song) -> Unit,
    val songMenu: (Song) -> Unit,
    val songLongPress: (Song) -> Unit,
    val like: (Song) -> Unit,
    val addToPlaylist: (Song) -> Unit,
    val album: (CloudAlbumRow) -> Unit,
    val albumPlay: (CloudAlbumRow) -> Unit,
    val albumMenu: (CloudAlbumRow) -> Unit,
    val artist: (CloudArtistRow) -> Unit,
    val artistMenu: (CloudArtistRow) -> Unit,
    val folder: (String) -> Unit,
    val folderUp: (String) -> Unit,
    val folderPlay: (String) -> Unit,
    val folderShuffle: (String) -> Unit,
    val folderMenu: (String) -> Unit,
)

/** What every song row reads: the song playing, the lap of «Aleatorio» and the selection (null = not selecting). */
internal data class AuraCloudRowState(
    val nowPlayingId: String?,
    val isPlaying: Boolean,
    val playedInShuffle: Set<String>,
    val selection: Set<String>?,
    /** Without connection only what is downloaded sounds for sure: the rest is dimmed, not hidden. */
    val offline: Boolean,
)

/** Wide pane only: the genre column (the ARTIST's genre, from the phone's own cache, never guessed), as the other lists. */
internal data class AuraCloudGenres(val genres: AuraTrackGenres, val show: Boolean)

@Composable
private fun rememberCloudGenres(songs: List<Song>): AuraCloudGenres {
    val genres = rememberAuraTrackGenres(remember(songs) { songs.mapNotNull { it.artists.firstOrNull()?.name } })
    return remember(genres, songs) { AuraCloudGenres(genres, genres.anyKnown(songs) { song -> song.artists.map { it.name } }) }
}

@Composable
internal fun AuraCloudTabs(selected: AuraCloudTab, onSelect: (AuraCloudTab) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = AuraSpacing.Gutter),
    ) {
        AuraCloudTab.entries.forEach { tab ->
            AuraChip(text = stringResource(tab.label), selected = tab == selected, glass = true, onClick = { ActionLog.tap(ActionId.CLOUDLIB_TAB); onSelect(tab) })
        }
    }
}

/** Reproducir · Aleatorio · ⋯, and the «Aleatorio mejorado» count of a list that keeps one. */
@Composable
internal fun AuraCloudPlayRow(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onMore: () -> Unit,
    moreLabel: String,
    modifier: Modifier = Modifier,
    playedCount: Int? = null,
    total: Int = 0,
    /** «128 canciones · 8:32:10». */
    meta: String? = null,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = modifier.fillMaxWidth().padding(horizontal = AuraSpacing.Gutter)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val tv = rememberAuraTvFocus()
            AuraHeaderButton(AuraIcons.Play, stringResource(R.string.play), onPlay, accent = true, modifier = Modifier.weight(1f).tvFocusable(tv, scaleFocused = 1f))
            AuraHeaderButton(AuraIcons.Shuffle, stringResource(R.string.shuffle), onShuffle, accent = false, modifier = Modifier.weight(1f).tvFocusable(tv, scaleFocused = 1f))
            AuraHeaderCircleButton(AuraIcons.More, moreLabel, onMore, modifier = Modifier.tvFocusable(tv, scaleFocused = 1f))
        }
        if (meta != null) Text(meta, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow, modifier = Modifier.padding(top = 10.dp))
        if (playedCount != null) {
            EnhancedShuffleChip(playedCount = playedCount, total = total, modifier = Modifier.padding(top = 10.dp), glass = auraBitChordChrome())
        }
    }
}

/** One node for the list and its scrollbar: siblings in the page's column would leave the bar no height at all. */
@Composable
private fun WithScrollbar(state: LazyListState, padding: PaddingValues, headerItems: Int, list: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        list()
        DraggableScrollbar(scrollState = state, headerItems = headerItems, modifier = Modifier.padding(padding).align(Alignment.CenterEnd))
    }
}

// ── Inicio ────────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraCloudHomeTab(
    browse: CloudBrowse,
    padding: PaddingValues,
    rows: AuraCloudRowState,
    taps: AuraCloudTaps,
    playRow: @Composable () -> Unit,
    card: @Composable (Modifier) -> Unit,
    cardFirst: Boolean,
) {
    val state = rememberLazyListState()
    ScrollStateBusReporter { state.isScrollInProgress }
    LazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize().tvFocusRestorer()) {
        // Always there (a hairline when the card is at the foot): a card that comes in at the top while the page rests there is seen.
        item(key = "aura_cloud_card_top", contentType = "aura_cloud_card") { if (cardFirst) card(Modifier) else Spacer(Modifier.height(1.dp)) }
        item(key = "aura_cloud_play", contentType = "aura_cloud_play") { playRow() }
        songShelf("recent", R.string.keep_listening, browse.recent, rows, taps)
        if (browse.newAlbums.isNotEmpty()) {
            item(key = "aura_cloud_shelf_new", contentType = "aura_cloud_album_shelf") {
                Column(Modifier.animateItem()) {
                    AuraSectionHeader(title = stringResource(R.string.cloud_browse_new_albums))
                    AlbumShelf(browse.newAlbums, taps)
                }
            }
        }
        songShelf("new_songs", R.string.recently_added, browse.newSongs, rows, taps)
        songShelf("top", R.string.most_played_songs, browse.mostPlayed, rows, taps)
        songShelf("liked", R.string.liked_songs, browse.liked, rows, taps)
        songShelf("downloaded", R.string.downloaded_songs, browse.downloaded, rows, taps)
        if (!cardFirst) {
            item(key = "aura_cloud_card", contentType = "aura_cloud_card") { card(Modifier.animateItem().padding(top = AuraSpacing.SectionTop)) }
        }
        item(key = "aura_cloud_home_tail", contentType = "aura_cloud_tail") { Spacer(Modifier.height(50.dp)) }
    }
}

private fun LazyListScope.songShelf(key: String, title: Int, songs: List<Song>, rows: AuraCloudRowState, taps: AuraCloudTaps) {
    if (songs.isEmpty()) return
    item(key = "aura_cloud_shelf_$key", contentType = "aura_cloud_song_shelf") {
        val name = stringResource(title)
        Column(Modifier.animateItem()) {
            AuraSectionHeader(title = name)
            AuraShelf {
                items(songs, key = { it.id }, contentType = { "aura_cloud_song_card" }) { song ->
                    AuraCoverCard(
                        title = song.song.title,
                        subtitle = song.artists.joinToString { it.name },
                        thumbnailUrl = song.song.thumbnailUrl,
                        seed = song.id,
                        width = 132.dp,
                        isActive = song.id == rows.nowPlayingId,
                        isPlaying = rows.isPlaying,
                        onClick = { taps.card(name, songs, song) },
                        onLongClick = { taps.songMenu(song) },
                    )
                }
            }
        }
    }
}

@Composable
private fun AlbumShelf(albums: List<CloudAlbumRow>, taps: AuraCloudTaps) {
    AuraShelf {
        items(albums, key = { it.id }, contentType = { "aura_cloud_album_card" }) { album ->
            AuraCoverCard(
                title = album.title,
                subtitle = album.artist,
                thumbnailUrl = album.thumbnailUrl,
                seed = album.id,
                width = 148.dp,
                onClick = { taps.album(album) },
                onLongClick = { taps.albumMenu(album) },
                onPlay = { taps.albumPlay(album) },
            )
        }
    }
}

// ── Álbumes ───────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraCloudAlbumsTab(albums: List<CloudAlbumRow>, padding: PaddingValues, playingAlbumId: String?, isPlaying: Boolean, taps: AuraCloudTaps) {
    val state = rememberLazyGridState()
    ScrollStateBusReporter { state.isScrollInProgress }
    val (sort, onSort) = rememberEnumPreference(CloudAlbumSortKey, CloudAlbumSort.NAME)
    val (descending, onDescending) = rememberPreference(CloudAlbumSortDescendingKey, false)
    var viewType by rememberEnumPreference(CloudAlbumViewTypeKey, LibraryViewType.GRID)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val cell = auraLibraryCellSize(gridItemSize == GridItemSize.BIG)
    val listColumns = rememberAuraLibraryListColumns()
    LazyVerticalGrid(
        state = state,
        columns = auraLibraryColumns(viewType, cell, listColumns),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = AuraSpacing.Gutter).tvFocusRestorer(),
    ) {
        item(key = "aura_cloud_albums_sort", contentType = "aura_cloud_sort", span = { GridItemSpan(maxLineSpan) }) {
            AuraSortControl(
                sortType = sort,
                sortDescending = descending,
                options = listOf(
                    CloudAlbumSort.NAME to R.string.sort_by_name,
                    CloudAlbumSort.ARTIST to R.string.sort_by_artist,
                    CloudAlbumSort.ADDED to R.string.sort_by_create_date,
                    CloudAlbumSort.YEAR to R.string.sort_by_year,
                    CloudAlbumSort.SONG_COUNT to R.string.sort_by_song_count,
                ),
                onSortTypeChange = onSort,
                onSortDescendingChange = onDescending,
                trailing = {
                    AuraCount(pluralStringResource(R.plurals.n_album, albums.size, albums.size))
                    AuraViewTypeToggle(viewType) { viewType = it }
                },
            )
        }
        if (albums.isEmpty()) {
            item(key = "aura_cloud_albums_empty", contentType = "aura_cloud_empty", span = { GridItemSpan(maxLineSpan) }) {
                AuraEmpty(stringResource(R.string.cloud_browse_no_albums))
            }
        }
        items(albums, key = { it.id }, contentType = { "aura_cloud_album" }) { album ->
            AuraLibraryCell(
                viewType = viewType,
                bleed = listColumns == 1,
                title = album.title,
                subtitle = listOfNotNull(album.artist.takeIf(String::isNotEmpty), album.year?.toString()).joinToString(" · "),
                thumbnailUrl = album.thumbnailUrl,
                seed = album.id,
                width = cell,
                isActive = album.id == playingAlbumId,
                isPlaying = isPlaying,
                modifier = Modifier.animateItem(),
                coverModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Album, album.id),
                onClick = { taps.album(album) },
                onLongClick = { taps.albumMenu(album) },
                onPlay = { taps.albumPlay(album) },
            )
        }
    }
}

// ── Artistas ──────────────────────────────────────────────────────────────────────────────────────

/** Row 2330: the names of the artists subscribed to; null until read. */
@Composable
private fun rememberFollowedNames(): Set<String>? {
    val database = LocalDatabase.current
    return remember(database) { database.followedNameKeys() }.collectAsState(initial = null).value
}

private fun CloudArtistRow.isFollowed(followed: Set<String>?): Boolean? = OwnArtistFollow.key(name)?.let { key -> followed?.contains(key) }

/** Null draws an empty line, so the cards never change height. */
@Composable
private fun AuraCloudFollowMark(followed: Boolean?) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (followed == true) AuraIconGlyph(icon = AuraIcons.Check, contentDescription = null, size = 12.dp, tint = AuraPalette.Teal)
        Text(
            followed?.let { stringResource(if (it) R.string.subscribed else R.string.not_subscribed) }.orEmpty(),
            style = AuraType.RowSubtitle,
            color = if (followed == true) AuraPalette.Teal else AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

@Composable
internal fun AuraCloudArtistsTab(artists: List<CloudArtistRow>, padding: PaddingValues, taps: AuraCloudTaps) {
    val state = rememberLazyGridState()
    ScrollStateBusReporter { state.isScrollInProgress }
    val (sort, onSort) = rememberEnumPreference(CloudArtistSortKey, CloudArtistSort.NAME)
    val (descending, onDescending) = rememberPreference(CloudArtistSortDescendingKey, false)
    var viewType by rememberEnumPreference(CloudArtistViewTypeKey, LibraryViewType.GRID)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val cell = auraLibraryCellSize(gridItemSize == GridItemSize.BIG)
    val listColumns = rememberAuraLibraryListColumns()
    val shape = auraTypeVisual(AuraContentKind.Artist).shape
    val followedNames = rememberFollowedNames()
    LazyVerticalGrid(
        state = state,
        columns = auraLibraryColumns(viewType, cell, listColumns),
        contentPadding = padding,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier.fillMaxSize().padding(horizontal = AuraSpacing.Gutter).tvFocusRestorer(),
    ) {
        item(key = "aura_cloud_artists_bar", contentType = "aura_cloud_sort", span = { GridItemSpan(maxLineSpan) }) {
            AuraSortControl(
                sortType = sort,
                sortDescending = descending,
                options = listOf(CloudArtistSort.NAME to R.string.sort_by_name, CloudArtistSort.SONG_COUNT to R.string.sort_by_song_count),
                onSortTypeChange = onSort,
                onSortDescendingChange = onDescending,
                trailing = {
                    AuraCount(pluralStringResource(R.plurals.n_artist, artists.size, artists.size))
                    AuraViewTypeToggle(viewType) { viewType = it }
                },
            )
        }
        items(artists, key = { it.id }, contentType = { "aura_cloud_artist" }) { artist ->
            val followed = artist.isFollowed(followedNames)
            val songs = pluralStringResource(R.plurals.n_song, artist.songCount, artist.songCount)
            AuraLibraryCell(
                viewType = viewType,
                bleed = listColumns == 1,
                title = artist.name,
                subtitle = if (viewType == LibraryViewType.LIST && followed != null) {
                    songs + " · " + stringResource(if (followed) R.string.subscribed else R.string.not_subscribed)
                } else songs,
                thumbnailUrl = rememberLibraryArtistPhoto(artist.artist) ?: artist.coverUrl,
                seed = artist.id,
                width = cell,
                shape = shape,
                modifier = Modifier.animateItem(),
                coverModifier = Modifier.auraSharedCoverElement(AuraSharedHeroKind.Artist, artist.id),
                onClick = { taps.artist(artist) },
                onLongClick = { taps.artistMenu(artist) },
                below = { AuraCloudFollowMark(followed) },
            )
        }
    }
}

// ── Carpetas ──────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraCloudFoldersTab(
    browse: CloudBrowse,
    path: String,
    songs: List<Song>,
    padding: PaddingValues,
    rows: AuraCloudRowState,
    taps: AuraCloudTaps,
    foot: (@Composable (Modifier) -> Unit)? = null,
) {
    val state = rememberLazyListState()
    ScrollStateBusReporter { state.isScrollInProgress }
    val tree = browse.folders
    val folder = tree.folder(path)
    val subfolders = remember(browse, path) { tree.subfolders(path) }
    val genres = rememberCloudGenres(songs)
    WithScrollbar(state, padding, headerItems = 2) {
        LazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize().tvFocusRestorer()) {
            item(key = "aura_cloud_trail", contentType = "aura_cloud_trail") { FolderTrail(path, taps.folderUp) }
            if (folder == null || folder.songCount == 0) {
                item(key = "aura_cloud_folders_empty", contentType = "aura_cloud_empty") { AuraEmpty(stringResource(R.string.cloud_browse_nothing)) }
            } else {
                item(key = "aura_cloud_folder_play", contentType = "aura_cloud_play") {
                    AuraCloudPlayRow(
                        onPlay = { taps.folderPlay(path) },
                        onShuffle = { taps.folderShuffle(path) },
                        onMore = { taps.folderMenu(path) },
                        moreLabel = stringResource(R.string.cd_collection_more_options),
                        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
                    )
                }
            }
            items(subfolders, key = { "f:" + it.path }, contentType = { "aura_cloud_folder" }) { FolderRow(it, taps, Modifier.animateItem()) }
            cloudSongs(songs, genres, rows, taps)
            if (foot != null && (songs.isNotEmpty() || subfolders.isNotEmpty()) && rows.selection == null) {
                item(key = "aura_cloud_folder_suggested", contentType = "aura_cloud_suggested") { foot(Modifier.animateItem()) }
            }
            item(key = "aura_cloud_folders_tail", contentType = "aura_cloud_tail") { Spacer(Modifier.height(50.dp)) }
        }
    }
}

/** «Tu nube › OneDrive › Música › Rock»: every step but the last one goes there. */
@Composable
private fun FolderTrail(path: String, onOpen: (String) -> Unit) {
    val scroll = rememberScrollState()
    LaunchedEffect(path, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    val steps = listOf(CloudFolderTree.ROOT to stringResource(R.string.cloud_browse_root)) +
        CloudFolderTree.trail(path).map { it to CloudFolderTree.nameOf(it) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().horizontalScroll(scroll).padding(horizontal = AuraSpacing.Gutter - 6.dp),
    ) {
        steps.forEachIndexed { index, (target, name) ->
            val here = index == steps.lastIndex
            if (index > 0) AuraIconGlyph(AuraIcons.ChevronRight, contentDescription = null, size = 14.dp, tint = AuraPalette.OnGroundGhost)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .heightIn(min = AuraSpacing.MinTouchTarget)
                    .clip(AuraShapes.Pill)
                    .auraClickableInternal(onClick = { onOpen(target) }, enabled = !here, contentDescription = name)
                    .padding(horizontal = 6.dp),
            ) {
                Text(name, style = AuraType.Chip, color = if (here) AuraPalette.OnGround else AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderRow(folder: CloudFolderTree.Folder, taps: AuraCloudTaps, modifier: Modifier = Modifier) {
    val counts = listOfNotNull(
        folder.folderCount.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.cloud_browse_n_folder, it, it) },
        pluralStringResource(R.plurals.n_song, folder.songCount, folder.songCount),
    ).joinToString(" · ")
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AuraSpacing.RowInner),
        modifier = modifier
            .fillMaxWidth()
            .tvFocusable(rememberAuraTvFocus(), AuraShapes.Highlight, scaleFocused = 1f)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = folder.name,
                onLongClick = { taps.folderMenu(folder.path) },
                onClick = { taps.folder(folder.path) },
            )
            .padding(start = AuraSpacing.Gutter, end = 6.dp, top = 7.dp, bottom = 7.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(50.dp)
                .clip(AuraShapes.Artwork)
                .background(AuraPalette.SurfaceFill)
                .background(Brush.linearGradient(listOf(AuraPalette.Teal.copy(alpha = 0.22f), AuraPalette.Violet.copy(alpha = 0.18f)))),
        ) {
            Icon(painterResource(R.drawable.folder), contentDescription = null, tint = AuraPalette.OnGround, modifier = Modifier.size(24.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(folder.name, style = AuraType.RowTitle, color = AuraPalette.OnGround, maxLines = 2, overflow = AuraDefaultOverflow)
            Text(counts, style = AuraType.RowSubtitle, color = AuraPalette.OnGroundMuted, maxLines = 1, overflow = AuraDefaultOverflow)
        }
        AuraIconButton(
            icon = AuraIcons.More,
            contentDescription = stringResource(R.string.cloud_browse_folder_menu, folder.name),
            onClick = { taps.folderMenu(folder.path) },
            size = 18.dp,
            tint = AuraPalette.OnGroundDisabled,
        )
    }
}

// ── Canciones ─────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraCloudSongsTab(
    songs: List<Song>,
    view: CloudLibraryViewModel.SongView,
    onView: (CloudLibraryViewModel.SongView) -> Unit,
    padding: PaddingValues,
    rows: AuraCloudRowState,
    taps: AuraCloudTaps,
    playRow: @Composable () -> Unit,
    foot: (@Composable (Modifier) -> Unit)?,
) {
    val state = rememberLazyListState()
    ScrollStateBusReporter { state.isScrollInProgress }
    val genres = rememberCloudGenres(songs)
    WithScrollbar(state, padding, headerItems = 3) {
        LazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize().tvFocusRestorer()) {
            item(key = "aura_cloud_filters", contentType = "aura_cloud_filters") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = AuraSpacing.Gutter),
                ) {
                    listOf(
                        CloudSongFilter.ALL to R.string.filter_all,
                        CloudSongFilter.LIKED to R.string.filter_liked,
                        CloudSongFilter.DOWNLOADED to R.string.filter_downloaded,
                        CloudSongFilter.LOSSLESS to R.string.cloud_browse_lossless,
                    ).forEach { (filter, label) ->
                        AuraChip(text = stringResource(label), selected = view.filter == filter, glass = true, onClick = { ActionLog.tap(ActionId.CLOUDLIB_FILTER); onView(view.copy(filter = filter)) })
                    }
                }
            }
            if (songs.isNotEmpty()) item(key = "aura_cloud_songs_play", contentType = "aura_cloud_play") { playRow() }
            item(key = "aura_cloud_songs_sort", contentType = "aura_cloud_sort") {
                AuraSortControl(
                    sortType = view.sort,
                    sortDescending = view.descending,
                    options = listOf(
                        CloudSongSort.NAME to R.string.sort_by_name,
                        CloudSongSort.ARTIST to R.string.sort_by_artist,
                        CloudSongSort.ALBUM to R.string.sort_by_album,
                        CloudSongSort.ADDED to R.string.sort_by_create_date,
                        CloudSongSort.LENGTH to R.string.sort_by_length,
                        CloudSongSort.PLAY_TIME to R.string.sort_by_play_time,
                    ),
                    onSortTypeChange = { onView(view.copy(sort = it)) },
                    onSortDescendingChange = { onView(view.copy(descending = it)) },
                    trailing = { AuraCount(pluralStringResource(R.plurals.n_song, songs.size, songs.size)) },
                )
            }
            if (songs.isEmpty()) {
                item(key = "aura_cloud_songs_empty", contentType = "aura_cloud_empty") { AuraEmpty(stringResource(if (view.filter == CloudSongFilter.ALL) R.string.cloud_browse_nothing else R.string.cloud_browse_no_match)) }
            }
            cloudSongs(songs, genres, rows, taps)
            if (foot != null && songs.isNotEmpty() && rows.selection == null) {
                item(key = "aura_cloud_suggested", contentType = "aura_cloud_suggested") { foot(Modifier.animateItem()) }
            }
            item(key = "aura_cloud_songs_tail", contentType = "aura_cloud_tail") { Spacer(Modifier.height(50.dp)) }
        }
    }
}

private fun LazyListScope.cloudSongs(songs: List<Song>, genres: AuraCloudGenres, rows: AuraCloudRowState, taps: AuraCloudTaps) {
    itemsIndexed(songs, key = { _, song -> song.id }, contentType = { _, _ -> "aura_cloud_song" }) { index, song ->
        CloudSongRow(song, showDivider = index < songs.lastIndex, genres, rows, onClick = { taps.song(songs, song) }, taps, Modifier.animateItem())
    }
}

/** The row of the Biblioteca's lists: the swipes (like, add to a list; or the queue ones), the download, the quality and ⋯. */
@Composable
private fun CloudSongRow(
    song: Song,
    showDivider: Boolean,
    genres: AuraCloudGenres,
    rows: AuraCloudRowState,
    onClick: () -> Unit,
    taps: AuraCloudTaps,
    modifier: Modifier = Modifier,
) {
    val selecting = rows.selection != null
    val selected = rows.selection?.contains(song.id) == true
    val active = song.id == rows.nowPlayingId
    AuraLibrarySwipeActionsBox(
        modifier = modifier,
        enabled = !selecting,
        liked = song.song.liked,
        onToggleLike = { taps.like(song) },
        onAddToPlaylist = { taps.addToPlaylist(song) },
    ) {
        AuraAppleListRowFrame(showDivider = showDivider, dividerInset = AuraAppleCoverDividerInset) {
            AuraSongRow(
                title = song.song.title,
                subtitle = song.artists.joinToString { it.name },
                thumbnailUrl = song.song.thumbnailUrl,
                seed = song.id,
                isActive = active,
                isPlaying = rows.isPlaying,
                liked = song.song.liked,
                explicit = song.song.explicit,
                inLibrary = song.song.inLibrary != null,
                downloadId = song.id,
                swipeMediaItem = song.toMediaItem().takeIf { !selecting },
                format = song.format,
                dimContent = rows.offline && !song.song.isDownloaded && !active,
                playedInShuffle = !active && (song.id in rows.playedInShuffle || song.song.totalPlayTime > 0L),
                selected = selected.takeIf { selecting },
                onSelectedChange = if (selecting) ({ _ -> taps.songLongPress(song) }) else null,
                durationLabel = auraAppleDurationLabel(song.song.duration.takeIf { it > 0 }),
                appleLayout = true,
                genre = genres.genres.of(song.artists.map { it.name }),
                showGenreColumn = genres.show,
                onClick = onClick,
                onLongClick = { taps.songLongPress(song) },
                onMenuClick = if (selecting) null else ({ taps.songMenu(song) }),
                modifier = Modifier.tvFocusable(rememberAuraTvFocus(), AuraShapes.Highlight, scaleFocused = 1f),
            )
        }
    }
}

// ── Buscar ────────────────────────────────────────────────────────────────────────────────────────

@Composable
internal fun AuraCloudSearchResults(
    found: CloudBrowse.Found?,
    padding: PaddingValues,
    rows: AuraCloudRowState,
    taps: AuraCloudTaps,
) {
    val state = rememberLazyListState()
    ScrollStateBusReporter { state.isScrollInProgress }
    val genres = rememberCloudGenres(found?.songs.orEmpty())
    // New words start at the top; coming back from an album found stays where it was.
    val shownFor = found?.query
    var scrolledFor by rememberSaveable { mutableStateOf(shownFor) }
    LaunchedEffect(shownFor) {
        if (shownFor != null && shownFor != scrolledFor) {
            state.scrollToItem(0)
            scrolledFor = shownFor
        }
    }
    LazyColumn(state = state, contentPadding = padding, modifier = Modifier.fillMaxSize().tvFocusRestorer()) {
        if (found == null) return@LazyColumn
        if (found.isEmpty) {
            item(key = "aura_cloud_no_results", contentType = "aura_cloud_empty") { AuraEmpty(stringResource(R.string.no_results_found)) }
        }
        if (found.artists.isNotEmpty()) {
            item(key = "aura_cloud_found_artists", contentType = "aura_cloud_artist_shelf") {
                val followedNames = rememberFollowedNames()
                Column {
                    AuraSectionHeader(title = stringResource(R.string.artists))
                    // A song's stand-in cover is not a person's photo.
                    CompositionLocalProvider(LocalAuraBrandWhenMissing provides false) {
                        AuraShelf {
                            items(found.artists, key = { it.id }, contentType = { "aura_cloud_artist_card" }) { artist ->
                                AuraCoverCard(
                                    title = artist.name,
                                    subtitle = pluralStringResource(R.plurals.n_song, artist.songCount, artist.songCount),
                                    thumbnailUrl = rememberLibraryArtistPhoto(artist.artist) ?: artist.coverUrl,
                                    seed = artist.id,
                                    width = 116.dp,
                                    shape = auraTypeVisual(AuraContentKind.Artist).shape,
                                    centerText = true,
                                    onClick = { taps.artist(artist) },
                                    onLongClick = { taps.artistMenu(artist) },
                                    below = { AuraCloudFollowMark(artist.isFollowed(followedNames)) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (found.albums.isNotEmpty()) {
            item(key = "aura_cloud_found_albums", contentType = "aura_cloud_album_shelf") {
                Column {
                    AuraSectionHeader(title = stringResource(R.string.albums))
                    AlbumShelf(found.albums, taps)
                }
            }
        }
        if (found.folders.isNotEmpty()) {
            item(key = "aura_cloud_found_folders", contentType = "aura_cloud_header") { AuraSectionHeader(title = stringResource(R.string.local_folders)) }
            items(found.folders, key = { "f:" + it.path }, contentType = { "aura_cloud_folder" }) { FolderRow(it, taps) }
        }
        if (found.songs.isNotEmpty()) {
            item(key = "aura_cloud_found_songs", contentType = "aura_cloud_header") { AuraSectionHeader(title = stringResource(R.string.songs)) }
            cloudSongs(found.songs, genres, rows, taps)
        }
        item(key = "aura_cloud_search_tail", contentType = "aura_cloud_tail") { Spacer(Modifier.height(50.dp)) }
    }
}
