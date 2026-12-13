package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import iad1tya.echo.music.constants.LibraryFilter
import iad1tya.echo.music.constants.LibraryPinSortDescendingKey
import iad1tya.echo.music.constants.LibraryPinSortKey
import iad1tya.echo.music.constants.LibraryPinsViewTypeKey
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.LibraryPin
import iad1tya.echo.music.utils.LibraryPinKind
import iad1tya.echo.music.utils.LibraryPinSort
import iad1tya.echo.music.utils.LibraryPins
import iad1tya.echo.music.utils.LibraryPinsStore
import iad1tya.echo.music.utils.rememberLibraryPins
import iad1tya.echo.music.utils.rememberSavedExternalLists
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.reportException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.WatchEndpoint
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.navigateToTab
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.constants.AlbumFilter
import iad1tya.echo.music.constants.AlbumFilterKey
import iad1tya.echo.music.constants.AlbumSortDescendingKey
import iad1tya.echo.music.constants.AlbumSortType
import iad1tya.echo.music.constants.AlbumSortTypeKey
import iad1tya.echo.music.constants.ArtistSortDescendingKey
import iad1tya.echo.music.constants.ArtistSortType
import iad1tya.echo.music.constants.ArtistSortTypeKey
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.LibraryViewType
import iad1tya.echo.music.constants.PlaylistSortDescendingKey
import iad1tya.echo.music.constants.PlaylistSortType
import iad1tya.echo.music.constants.PlaylistSortTypeKey
import iad1tya.echo.music.constants.ShowExportedPlaylistKey
import iad1tya.echo.music.constants.ShowExportedVideosPlaylistKey
import iad1tya.echo.music.constants.ShowLikedPlaylistKey
import iad1tya.echo.music.constants.ShowTopPlaylistKey
import iad1tya.echo.music.constants.ShowDownloadedPlaylistKey
import iad1tya.echo.music.constants.ShowCachedPlaylistKey
import iad1tya.echo.music.constants.SongFilter
import iad1tya.echo.music.constants.SongFilterKey
import iad1tya.echo.music.constants.SongSortDescendingKey
import iad1tya.echo.music.constants.SongSortType
import iad1tya.echo.music.constants.SongSortTypeKey
import iad1tya.echo.music.constants.SongViewTypeKey
import iad1tya.echo.music.constants.WeeklyDiscoveryKey
import iad1tya.echo.music.constants.YtmSyncKey
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.ShuffleContexts
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.EnhancedShuffleChip
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.ArtistMenu
import iad1tya.echo.music.ui.menu.PlaylistMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.SavedExternalListMenu
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.LibraryAlbumsViewModel
import iad1tya.echo.music.viewmodels.LibraryArtistsViewModel
import iad1tya.echo.music.viewmodels.LibraryMixViewModel
import iad1tya.echo.music.viewmodels.LibraryPlaylistsViewModel
import iad1tya.echo.music.viewmodels.LibrarySongsViewModel
import iad1tya.echo.music.ui.component.librarySectionEmptyText
import iad1tya.echo.music.ui.component.rememberSubscribedArtistsEmpty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.LocalDensity

/**
 * The five tabs of the new Biblioteca.
 *
 * Each one holds the SAME `hiltViewModel()` the classic tab holds, reads the SAME sort/filter/view
 * preference keys, and plays through the SAME `ListQueue` with the SAME `contextId` — so the
 * "Aleatorio mejorado" no-repeat memory is one shared memory, not a second one that would make songs
 * repeat the moment the user toggles the interface.
 */

// ── Shared tab furniture ──────────────────────────────────────────────────────────────────────────

/**
 * The sort control: the current criterion opens a menu, the arrow flips ascending/descending.
 * The menu itself is a plain `DropdownMenu` — popups are not one of the six screens.
 *
 * ## It also hosts the search toggle now
 * The magnifying glass used to be pinned at the right of the Biblioteca chip strip, level with the
 * chips and clipping them — the owner's *"arruina mi diseño y se ve feo eso allí"*. It is not deleted,
 * because on Listas de reproducción it is the ONLY way to reach that tab's own name filter: it moves
 * here, next to the two controls it belongs with, inside the tab's own scrolling content. Pass
 * [onToggleSearch] together with [searchLabel] (Spanish, from the same string resource the field's
 * placeholder uses) on the three tabs that own a search field; leave both null on the ones that do not
 * — Álbumes and the hub — so nothing dead is drawn.
 */
@Composable
private fun <T : Enum<T>> AuraSortControl(
    sortType: T,
    sortDescending: Boolean,
    options: List<Pair<T, Int>>,
    onSortTypeChange: (T) -> Unit,
    onSortDescendingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    searchLabel: String? = null,
    searchOpen: Boolean = false,
    onToggleSearch: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** false hides the ascending/descending arrow (the hub's «Mi orden» is the user's own order: a direction means nothing). */
    showDirection: Boolean = true,
) {
    var expanded by remember { mutableStateOf(false) }
    val currentLabelRes = options.firstOrNull { it.first == sortType }?.second
    val crystal = auraBitChordGlass()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = auraLibraryGutter(), end = 6.dp, top = 12.dp),
    ) {
        Box {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    // The pill DRAWS at the render's height (~34 dp with a 14 dp glyph); the finger gets
                    // the 48 dp Android requires. minimumInteractiveComponentSize expands the touch
                    // bounds without stretching the background, so the look is unchanged.
                    .minimumInteractiveComponentSize()
                    .auraTvRing(AuraShapes.Pill, scaleFocused = 1.06f)
                    .clip(AuraShapes.Pill)
                    .then(
                        if (crystal) {
                            Modifier.auraTopControlGlass(AuraShapes.Pill)
                        } else {
                            // Row 567: SurfaceFill + hairline when BitChord glass is off.
                            Modifier
                                .background(AuraPalette.SurfaceFill)
                                .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
                        },
                    )
                    .auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.LIB_SORT_OPEN); expanded = true },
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
        if (showDirection) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .then(if (crystal) Modifier.auraTopControlGlass(CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                AuraIconButton(
                    icon = AuraIcons.ChevronDown,
                    // The classic header hardcodes "Toggle sort order" in English; the new UI owns this string
                    // and the app's user-facing language is Spanish.
                    contentDescription = stringResource(R.string.cd_reverse_sort_order),
                    onClick = { onSortDescendingChange(!sortDescending) },
                    size = 16.dp,
                    tint = AuraPalette.OnGroundMuted,
                    modifier = Modifier.graphicsLayer { rotationZ = if (sortDescending) 0f else 180f },
                )
            }
        }
        // Grouped with the two controls it belongs with, and BEFORE the weighted spacer, so the 48 dp
        // touch target this costs is taken out of the trailing count — the only shrinkable thing in the
        // row and the one whose loss costs least, since it repeats what the list itself shows. The
        // criterion and the direction stay whole at every width. At the default sort ("Fecha añadida")
        // there is slack for the whole count on a 393 dp phone; on the longest label ("Tiempo de
        // reproducción") the count ellipsises, which it already did before this glyph arrived.
        if (onToggleSearch != null && searchLabel != null) {
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .then(if (crystal) Modifier.auraTopControlGlass(CircleShape) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                AuraIconButton(
                    icon = AuraIcons.Search,
                    contentDescription = searchLabel,
                    onClick = { ActionLog.tap(ActionId.LIB_SEARCH); onToggleSearch() },
                    size = 16.dp,
                    tint = if (searchOpen) AuraPalette.Teal else AuraPalette.OnGroundFaint,
                )
            }
        }
        Box(Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Row 1032: BitChord's 16 dp gutter where the new design's Biblioteca provides its metrics; Aura's otherwise. */
@Composable
private fun auraLibraryGutter(): androidx.compose.ui.unit.Dp = LocalAuraShelfMetrics.current?.gutter ?: AuraSpacing.Gutter

/**
 * Row 1032: a tab's grid padding. The covers take [auraLibraryGutter]; the list keeps Aura's, because its rows bleed back over
 * exactly [AuraSpacing.Gutter] (`AuraLibraryCell`) to run edge to edge.
 */
@Composable
private fun auraLibraryGridGutter(viewType: LibraryViewType): androidx.compose.ui.unit.Dp =
    if (viewType == LibraryViewType.LIST) AuraSpacing.Gutter else auraLibraryGutter()

/** A count line: "%d canciones", "%d álbumes"… kept as the same plural resource. */
@Composable
private fun AuraCount(text: String, modifier: Modifier = Modifier) {
    // Do NOT uppercase the whole phrase — "53 LISTAS DE REPRODUCCIÓN" was crushing the sort row into
    // "53 LIST…" on phones. Sentence case keeps the number readable.
    AuraTechnicalText(
        text = text,
        modifier = modifier.padding(end = 12.dp),
        color = AuraPalette.OnGroundGhost,
    )
}

/** The in-tab search field, shown when the header's search glyph is toggled on. */
@Composable
private fun AuraSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = auraLibraryGutter(), vertical = 10.dp)
            .clip(AuraShapes.Card)
            .then(
                if (auraBitChordGlass()) {
                    Modifier.auraTopControlGlass(AuraShapes.Card)
                } else {
                    Modifier
                        .background(AuraPalette.SurfaceFill)
                        .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
                },
            )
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
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            AuraIconButton(
                // A "+" turned 45° is the render's own close glyph — no separate icon needed.
                icon = AuraIcons.Plus,
                contentDescription = stringResource(R.string.search_clear_query),
                onClick = { ActionLog.tap(ActionId.LIB_SEARCH_CLEAR); onValueChange("") },
                size = 16.dp,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.graphicsLayer { rotationZ = 45f },
            )
        }
    }
}

// ── 1. Hub ────────────────────────────────────────────────────────────────────────────────────────

/**
 * Biblioteca › hub — redesigned (owner 2026-10-20: *«no quiero que se vean todos los artistas allá abajo, ni mis playlists, a
 * menos de que yo pueda pinear playlists y álbumes… e incluso artistas… y esta parte rediséñala»*).
 *
 *  1. **Shortcuts** — every button the hub always had (Me gusta, Exportado, Vídeos exportados, Mi top, Descargado, En caché,
 *     Álbumes favoritos, Novedades, Podcasts, Local), same toggles, now Inicio-style glass tiles ([AuraLibraryShortcutGrid]).
 *  2. **Fijados** — what the user PINNED (playlists, albums, artists; pinned from each item's menu, see `libraryPinMenuItem`)
 *     as a big cover grid, two columns on a phone up to four unfolded ([auraLibraryPinColumns]); the same list/grid switch and
 *     the sort the hub had; «Editar» turns it into a reorderable list with a ✕ per item. Nothing pinned → a card that says how.
 *  3. **Ver todo** — the three full lists are one tap away (the chips above are untouched), so nothing is lost: the hub just
 *     stopped dumping every artist, playlist and album under the shortcuts.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraLibraryHub(
    navController: NavController,
    onOpenLocal: () -> Unit,
    onOpenFilter: (LibraryFilter) -> Unit,
    viewModel: LibraryMixViewModel = hiltViewModel(),
    /**
     * Row 1032: BitChord's Library page (new design). Non-null: this big title and [bitChordChips] scroll as the list's first
     * item, the shortcuts are BitChord's folder rows, «Fijados» takes its shelf heading and grid, and the frosted bar and the top
     * blur float over the list. Null: exactly as before.
     */
    bitChordTitle: String? = null,
    bitChordChips: (@Composable () -> Unit)? = null,
    /**
     * Row 1121 (owner 2026-12-13, «D · Revista»): non-null = the phone's magazine hub — the bigger title, «Tu música» as a two-column
     * index, «Fijados» with the first pin featured and the rest numbered, «Ver todo» as big links with «+ Nueva lista», which calls
     * this (the screen's «+» menu). Null: exactly as before.
     */
    revistaNewList: (() -> Unit)? = null,
) {
    val revista = revistaNewList != null
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val coroutineScope = rememberCoroutineScope()

    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val topSize by viewModel.topValue.collectAsState(initial = 50)

    val (showLiked) = rememberPreference(ShowLikedPlaylistKey, true)
    val (showExported) = rememberPreference(ShowExportedPlaylistKey, true)
    val (showExportedVideos) = rememberPreference(ShowExportedVideosPlaylistKey, true)
    val (showTop) = rememberPreference(ShowTopPlaylistKey, true)
    val (showDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val (showCached) = rememberPreference(ShowCachedPlaylistKey, true)

    val (pinSort, onPinSortChange) = rememberEnumPreference(LibraryPinSortKey, LibraryPinSort.MANUAL)
    val (pinSortDescending, onPinSortDescendingChange) = rememberPreference(LibraryPinSortDescendingKey, false)
    var viewType by rememberEnumPreference(LibraryPinsViewTypeKey, LibraryViewType.GRID)
    val pinSortOptions = listOf(
        LibraryPinSort.MANUAL to R.string.library_pins_sort_manual,
        LibraryPinSort.CREATE_DATE to R.string.sort_by_create_date,
        LibraryPinSort.NAME to R.string.sort_by_name,
        LibraryPinSort.LAST_UPDATED to R.string.sort_by_last_updated,
    )

    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val pins by rememberLibraryPins()
    val (weeklyShown) = rememberPreference(WeeklyDiscoveryKey, true)

    var editing by rememberSaveable { mutableStateOf(false) }
    var kindFilterOrdinal by rememberSaveable { mutableIntStateOf(0) }
    BackHandler(enabled = editing) { editing = false }
    LaunchedEffect(pins.isEmpty()) { if (pins.isEmpty()) editing = false }

    val resolved = remember(pins, playlists, albums, artists, weeklyShown) {
        withoutHiddenWeeklyPin(resolveLibraryPins(pins, playlists, albums, artists), weeklyShown)
    }
    val byKey = remember(resolved) { resolved.associateBy { it.key } }
    val presentKinds = remember(resolved) { resolved.mapTo(HashSet()) { it.filterKind } }
    val selectedFilter = AuraPinFilter.entries.getOrNull(kindFilterOrdinal) ?: AuraPinFilter.ALL
    // A filter whose kind was just unpinned falls back to «Todo» instead of showing an empty grid.
    val activeFilter = if (selectedFilter.kind == null || selectedFilter.kind in presentKinds) selectedFilter else AuraPinFilter.ALL
    val visible = remember(resolved, activeFilter, pinSort, pinSortDescending) {
        val ofKind = activeFilter.kind?.let { kind -> resolved.filter { it.filterKind == kind } } ?: resolved
        LibraryPins.sorted(
            items = ofKind,
            sort = pinSort,
            descending = pinSortDescending,
            pinnedAt = { it.pin.pinnedAt },
            name = { it.title },
            updatedAt = { it.updatedAtMillis() },
        )
    }

    LaunchedEffect(Unit) {
        if (ytmSync) withContext(Dispatchers.IO) { viewModel.syncAllLibrary() }
    }

    // A pin of a LOCAL playlist the user has since deleted would sit in the grid for ever. The library list cannot say "gone"
    // (it is empty before it loads), so the database is asked: no row = deleted. Only the pins the lists did not resolve are
    // asked about, so this is a no-op in the normal case.
    LaunchedEffect(resolved) {
        val unresolved = resolved.filter { it.pin.kind == LibraryPinKind.PLAYLIST && it.pin.local && it.playlist == null }
        if (unresolved.isNotEmpty()) {
            try {
                val dead = withContext(Dispatchers.IO) {
                    unresolved.filter { database.playlist(it.pin.id).first() == null }.map { it.key }
                }
                if (dead.isNotEmpty()) {
                    LibraryPinsStore.update(context) { current -> current.filterNot { it.key in dead } }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportException(e)
            }
        }
    }

    // ── Opening and menus: the SAME routes and the SAME menus the full lists use ──────────────────
    val openPin: (AuraResolvedPin) -> Unit = { r ->
        when (r.pin.kind) {
            LibraryPinKind.ARTIST -> navController.navigateOnce("artist/${r.pin.id}")
            LibraryPinKind.ALBUM -> navController.navigateOnce("album/${r.pin.id}")
            LibraryPinKind.PLAYLIST -> {
                val inLibrary = r.playlist
                if (inLibrary != null) {
                    navController.navigate(auraLibraryPlaylistRoute(inLibrary))
                } else {
                    // Not in the library list (yet / any more): ask the database, like Inicio does for its pinned playlists.
                    coroutineScope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            database.playlist(r.pin.id).first() ?: database.playlistByBrowseId(r.pin.id).first()
                        }
                        when {
                            saved != null -> navController.navigate(auraLibraryPlaylistRoute(saved))
                            // A LOCAL playlist that was deleted: say so and drop the dead pin instead of opening an empty page.
                            r.pin.local -> {
                                Toast.makeText(context, context.getString(R.string.library_pins_missing), Toast.LENGTH_SHORT).show()
                                LibraryPinsStore.update(context) { LibraryPins.without(it, r.key) }
                            }
                            else -> navController.navigateOnce("online_playlist/${r.pin.id}")
                        }
                    }
                }
            }
            LibraryPinKind.EXTERNAL_LIST -> ArtistLists.parseKey(r.pin.id)?.let { key ->
                auraOpenDiscoveryList(navController, key, r.title, r.thumbnailUrl)
            }
        }
    }
    val openPinMenu: (AuraResolvedPin) -> Unit = { r ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        menuState.show { AuraPinMenu(r, navController, coroutineScope, menuState::dismiss) }
    }
    val playAlbum: (String) -> Unit = { albumId ->
        coroutineScope.launch {
            val albumWithSongs = withContext(Dispatchers.IO) { database.albumWithSongs(albumId).firstOrNull() }
            albumWithSongs?.let {
                playerConnection.playQueue(
                    iad1tya.echo.music.playback.queues.LocalAlbumRadio(
                        it,
                        contextId = ShuffleContexts.album(it.album.id),
                    ),
                )
            }
        }
    }

    // ── Edit mode: reorder by dragging (the same library as the queue and the playlist page) ─────────
    val listState = rememberLazyListState()
    AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }
    // Row 1032: BitChord's top chrome — the blur over what passes under it (row 1037: no bar title; the scroll is read only for the fade over the covers, in its draw).
    val topFadeHaze = if (bitChordTitle != null) rememberAuraTopFadeHazeState() else null
    // Owner 2026-12-12: the covers' heading only on a phone held upright, as Inicio's hero (rememberAuraHomeHeroPlan).
    val heroWindow = auraWindowInfo()
    val heroPhone = heroWindow.widthClass == AuraWidthClass.Compact && !heroWindow.isCompactHeight
    val heroCovers = remember(albums, playlists, heroPhone) {
        if (bitChordTitle != null && heroPhone) auraLibraryHeroCovers(albums, playlists) else emptyList()
    }
    // Inicio's top blur over its hero: none while the covers show, full once the list has scrolled a bar's height.
    val heroTopFadeChrome = remember { AuraHomeHeroChrome() }
    val hubTopFade = rememberAuraHomeHeroTopFade(listState, heroCovers.isNotEmpty(), heroTopFadeChrome) { 1f }
    val editKeys = remember { mutableStateListOf<String>() }
    var dragDirty by remember { mutableStateOf(false) }
    val reorderInsets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
    val reorderState = rememberReorderableLazyListState(
        lazyListState = listState,
        // Row 1032 (review): on BitChord's hub the list starts under the frosted bar — the drag scrolls up from its edge,
        // not once the row is already hidden under it.
        scrollThresholdPadding = if (bitChordTitle != null) {
            auraBitChordContentPadding(reorderInsets, reorderInsets.calculateTopPadding() + auraTopBarContentPadding())
        } else {
            reorderInsets
        },
    ) { from, to ->
        // Key-based, not index arithmetic: the shortcut and header items before the rows move the list indexes.
        val fromKey = from.key as? String
        val toKey = to.key as? String
        if (fromKey != null && toKey != null) {
            val fromIndex = editKeys.indexOf(fromKey)
            val toIndex = editKeys.indexOf(toKey)
            if (fromIndex >= 0 && toIndex >= 0) {
                editKeys.add(toIndex, editKeys.removeAt(fromIndex))
                dragDirty = true
            }
        }
    }
    // The working order follows the stored pins whenever the user is not holding one (a pin removed with ✕, a pin added
    // from a menu while editing).
    LaunchedEffect(pins, editing) {
        if (editing && !reorderState.isAnyItemDragging) {
            editKeys.clear()
            editKeys.addAll(pins.map { it.key })
        }
    }
    // Commit once, when the finger lifts: one DataStore write per drag, not one per row crossed.
    LaunchedEffect(reorderState.isAnyItemDragging) {
        if (!reorderState.isAnyItemDragging && dragDirty) {
            dragDirty = false
            val order = editKeys.toList()
            LibraryPinsStore.update(context) { LibraryPins.reordered(it, order) }
        }
    }

    val likedLabel = stringResource(R.string.liked)
    val exportedLabel = stringResource(R.string.action_exported)
    val exportedVideosLabel = stringResource(R.string.exported_videos_playlist)
    val topLabel = stringResource(R.string.my_top) + " $topSize"
    val downloadedLabel = stringResource(R.string.offline)
    val cachedLabel = stringResource(R.string.cached_playlist)
    val favoriteAlbumsLabel = stringResource(R.string.favorite_albums)
    val podcastsLabel = stringResource(R.string.podcasts)
    val localLabel = stringResource(R.string.filter_local)
    // The tiles obey the same toggles as the classic UI (F9: every appearance setting must work in the new UI too).
    val shortcuts = buildList<AuraLibraryShortcut> {
        if (showLiked) add(AuraLibraryShortcut(AuraIcons.HeartFilled, likedLabel) { navController.navigate("auto_playlist/liked") })
        if (showExported) add(AuraLibraryShortcut(AuraIcons.Export, exportedLabel) { navController.navigate("auto_playlist/exported") })
        if (showExportedVideos) {
            add(AuraLibraryShortcut(AuraIcons.Video, exportedVideosLabel) { navController.navigate("auto_playlist/exported_videos") })
        }
        if (showTop) add(AuraLibraryShortcut(AuraIcons.Speed, topLabel) { navController.navigate("top_playlist/$topSize") })
        if (showDownloaded) add(AuraLibraryShortcut(AuraIcons.Downloaded, downloadedLabel) { navController.navigate("auto_playlist/downloaded") })
        if (showCached) add(AuraLibraryShortcut(AuraIcons.Cloud, cachedLabel) { navController.navigate("cache_playlist/cached") })
        add(AuraLibraryShortcut(AuraIcons.Album, favoriteAlbumsLabel) { navController.navigate("favorite_albums") })
        // Row 570: the «Novedades» tile that sat here is gone (owner 2026-10-31: «no quiero nada repetido en Aura»). It opened the classic
        // radar list; the Novedades tab of the bar shows the SAME radar rows (plus the hero, the upcoming ones and YouTube's new
        // albums) and also pulls to refresh. The `release_radar` route stays registered: the radar notification opens it (NotificationTapIntents).
        add(AuraLibraryShortcut(AuraIcons.Lyrics, podcastsLabel) { navController.navigate("podcasts") })
        // Owner request: Local must be visible the moment Biblioteca opens — it switches to the LOCAL chip in place (same
        // embedded LocalSongScreen, same scan sheet — no second route, no second screen).
        add(AuraLibraryShortcut(AuraIcons.Device, localLabel, onOpenLocal))
    }

    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val pullRefreshState = rememberPullToRefreshState()

    val body: @Composable () -> Unit = {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The PANE, not the window: with the player column open the Library is much narrower than the screen.
            val paneWidth = maxWidth
            // Row 1032: BitChord's library grid (as many 140 dp cards as fit, 2 to 5, 12 dp apart) inside its 16 dp gutters.
            val bitChordGrid = if (bitChordTitle != null) auraBitChordLibraryGrid(paneWidth - AURA_BITCHORD_GUTTER * 2) else null
            val columns = bitChordGrid?.first ?: auraLibraryPinColumns(paneWidth)
            val cardWidth = bitChordGrid?.second ?: auraLibraryPinCardWidth(paneWidth, columns)
            val gutter = if (bitChordTitle != null) AURA_BITCHORD_GUTTER else AuraSpacing.Gutter
            val compactHeight = auraWindowInfo().isCompactHeight
            val insetPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues()
            LazyColumn(
                state = listState,
                contentPadding = if (bitChordTitle != null) {
                    auraBitChordContentPadding(insetPadding, insetPadding.calculateTopPadding() + auraTopBarContentPadding())
                } else {
                    insetPadding
                },
                // Row 897: the remote comes back to the row it left instead of the first one.
                modifier = Modifier.fillMaxSize().auraTopFadeSource(topFadeHaze).tvFocusRestorer(),
            ) {
                if (bitChordTitle != null) {
                    item(key = "aura_hub_bitchord_header", contentType = "aura_hub_bitchord_header") {
                        Column {
                            // Owner 2026-12-12 («Cabecera como Inicio»): the saved covers under the big title, as Inicio's hero.
                            if (heroCovers.isNotEmpty()) {
                                AuraLibraryHero(
                                    title = bitChordTitle,
                                    covers = heroCovers,
                                    pullUp = insetPadding.calculateTopPadding() + auraTopBarContentPadding(),
                                    bigTitle = revista,
                                )
                            } else {
                                AuraBitChordPageTitle(bitChordTitle)
                            }
                            bitChordChips?.invoke()
                        }
                    }
                }
                // While reordering the shortcuts step aside: the list being dragged gets the screen (they are back on «Listo»).
                if (!editing && revista) {
                    // Row 1121: «Tu música», every shortcut kept (same list, same hide rules, same actions) as a two-column index.
                    item(key = "aura_hub_revista_index", contentType = "aura_hub_revista_index") {
                        Column(Modifier.animateItem()) {
                            AuraRevistaHeadline(title = stringResource(R.string.library_revista_your_music))
                            AuraRevistaShortcutIndex(shortcuts = shortcuts)
                        }
                    }
                }
                if (!editing && !revista) {
                    item(key = "aura_hub_shortcuts", contentType = "aura_hub_shortcuts") {
                        if (bitChordTitle != null) {
                            // Row 1032: BitChord's folder rows, every shortcut kept.
                            AuraBitChordLinkList(
                                links = shortcuts,
                                modifier = Modifier
                                    .animateItem()
                                    .padding(top = 10.dp),
                            )
                        } else {
                        AuraLibraryShortcutGrid(
                            shortcuts = shortcuts,
                            columns = auraLibraryShortcutColumns(paneWidth),
                            modifier = Modifier
                                .animateItem()
                                .padding(top = 10.dp),
                        )
                        }
                    }
                }

                val toggleEdit = {
                    if (!editing) {
                        // Seeded here too, not only by the effect, so the first edit frame is not an empty list.
                        editKeys.clear()
                        editKeys.addAll(pins.map { it.key })
                    }
                    editing = !editing
                }
                item(key = "aura_hub_pins_header", contentType = "aura_hub_pins_header") {
                    if (revista) {
                        // Row 1121: the headline carries «N elementos», the sort, the grid / list switch and «Editar» / «Listo»; the kind
                        // filter goes under it as text tabs. Same conditions as before: controls with 2+ pins and not editing.
                        val pinControls = resolved.size >= 2 && !editing
                        AuraRevistaPinsHeader(
                            count = resolved.size,
                            editing = editing,
                            onToggleEdit = toggleEdit,
                            controls = if (pinControls) {
                                ({
                                    AuraRevistaSortControl(
                                        sortType = pinSort,
                                        sortDescending = pinSortDescending,
                                        options = pinSortOptions,
                                        onSortTypeChange = onPinSortChange,
                                        onSortDescendingChange = onPinSortDescendingChange,
                                        showDirection = pinSort != LibraryPinSort.MANUAL,
                                    )
                                    AuraViewTypeToggle(viewType) { viewType = it }
                                })
                            } else {
                                null
                            },
                            filter = if (pinControls && presentKinds.size > 1) {
                                ({
                                    AuraRevistaTextTabs(
                                        options = AuraPinFilter.entries
                                            .filter { it.kind == null || it.kind in presentKinds }
                                            .map { it to stringResource(it.labelRes) },
                                        selected = activeFilter,
                                        onSelect = { ActionLog.tap(ActionId.LIB_FILTER_CHIP); kindFilterOrdinal = it.ordinal },
                                        idleAlpha = 0.5f,
                                    )
                                })
                            } else {
                                null
                            },
                            modifier = Modifier.animateItem(),
                        )
                    } else if (bitChordTitle != null) {
                        // Row 1032: «Fijados» as BitChord's shelf heading; «Editar» / «Listo» is its text action.
                        val count = resolved.size
                        AuraBitChordShelfHeader(
                            title = stringResource(R.string.library_pins_title),
                            subtitle = if (count > 0) pluralStringResource(R.plurals.library_pins_count, count, count) else null,
                            action = if (count > 0) {
                                stringResource(if (editing) R.string.library_pins_done else R.string.library_pins_edit)
                            } else {
                                null
                            },
                            actionDescription = stringResource(if (editing) R.string.library_pins_done else R.string.library_pins_edit_cd),
                            onAction = { ActionLog.tap(ActionId.LIBPIN_PINS_EDIT); toggleEdit() },
                            modifier = Modifier.animateItem(),
                        )
                    } else {
                    AuraPinsHeader(
                        count = resolved.size,
                        editing = editing,
                        onToggleEdit = toggleEdit,
                        modifier = Modifier.animateItem(),
                    )
                    }
                }

                if (resolved.isEmpty()) {
                    item(key = "aura_hub_pins_empty", contentType = "aura_hub_pins_empty") {
                        AuraPinsEmptyCard(onOpenFilter = onOpenFilter, modifier = Modifier.animateItem())
                    }
                } else if (editing) {
                    item(key = "aura_hub_pins_edit_hint", contentType = "aura_hub_pins_edit_hint") {
                        Text(
                            text = stringResource(R.string.library_pins_edit_hint),
                            style = AuraType.RowSubtitle,
                            color = AuraPalette.OnGroundMuted,
                            modifier = Modifier
                                .animateItem()
                                .padding(horizontal = gutter, vertical = 8.dp),
                        )
                    }
                    items(editKeys, key = { it }, contentType = { "aura_hub_pin_edit_row" }) { key ->
                        val r = byKey[key]
                        if (r != null) {
                            ReorderableItem(state = reorderState, key = key) { isDragging ->
                                val dragHandle: @Composable () -> Unit = {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .sizeIn(
                                                minWidth = AuraSpacing.MinTouchTarget,
                                                minHeight = AuraSpacing.MinTouchTarget,
                                            )
                                            .clip(CircleShape)
                                            .draggableHandle(),
                                    ) {
                                        AuraIconGlyph(
                                            icon = AuraIcons.DragHandle,
                                            contentDescription = stringResource(R.string.cd_reorder),
                                            size = 21.dp,
                                            tint = AuraPalette.OnGroundDisabled,
                                        )
                                    }
                                }
                                AuraRow(
                                    title = r.title,
                                    subtitle = r.subtitleText(),
                                    leading = dragHandle,
                                    artwork = {
                                        AuraCover(
                                            thumbnailUrl = r.thumbnailUrl,
                                            size = 52.dp,
                                            seed = r.pin.id,
                                            shape = auraTypeVisual(r.contentKind).shape,
                                        )
                                    },
                                    trailing = {
                                        AuraIconButton(
                                            // A "+" turned 45° is the render's own close glyph.
                                            icon = AuraIcons.Plus,
                                            contentDescription = stringResource(R.string.library_pins_remove_cd),
                                            onClick = {
                                                ActionLog.tap(ActionId.LIB_PIN_REMOVE)
                                                LibraryPinsStore.updateDetached(context) { LibraryPins.without(it, key) }
                                            },
                                            size = 20.dp,
                                            tint = AuraPalette.OnGroundMuted,
                                            modifier = Modifier.graphicsLayer { rotationZ = 45f },
                                        )
                                    },
                                    modifier = Modifier
                                        .then(
                                            if (isDragging) {
                                                Modifier.background(AuraPalette.FloatingFill, AuraShapes.Highlight)
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .padding(horizontal = gutter),
                                )
                            }
                        }
                    }
                    if (!revista) item(key = "aura_hub_pins_jump_edit", contentType = "aura_hub_pins_jump") {
                        AuraLibraryJumpRow(onOpenFilter = onOpenFilter, modifier = Modifier.padding(top = 8.dp))
                    }
                } else {
                    if (resolved.size >= 2 && !revista) {
                        item(key = "aura_hub_pins_controls", contentType = "aura_hub_pins_controls") {
                            Column(Modifier.animateItem()) {
                                AuraSortControl(
                                    sortType = pinSort,
                                    sortDescending = pinSortDescending,
                                    options = pinSortOptions,
                                    onSortTypeChange = onPinSortChange,
                                    onSortDescendingChange = onPinSortDescendingChange,
                                    // «Mi orden» is the user's own order: a direction would mean nothing.
                                    showDirection = pinSort != LibraryPinSort.MANUAL,
                                    trailing = { AuraViewTypeToggle(viewType) { viewType = it } },
                                )
                                if (presentKinds.size > 1) {
                                    AuraSubFilterRow(
                                        options = AuraPinFilter.entries
                                            .filter { it.kind == null || it.kind in presentKinds }
                                            .map { it to it.labelRes },
                                        selected = activeFilter,
                                        onSelect = { kindFilterOrdinal = it.ordinal },
                                    )
                                }
                            }
                        }
                    }

                    if (revista) {
                        // Row 1121: the first pin featured across the page; the rest numbered 02, 03… as the pinned list's rows, or
                        // in two columns of the pinned covers in grid view. Same taps, menus, ▶ and «sonando» marks as before.
                        visible.firstOrNull()?.let { featured ->
                            item(key = "aura_hub_revista_featured", contentType = "aura_hub_revista_featured") {
                                AuraRevistaFeaturedPin(
                                    resolved = featured,
                                    isActive = featured.pin.kind == LibraryPinKind.ALBUM && featured.pin.id == mediaMetadata?.album?.id,
                                    isPlaying = isPlaying,
                                    onClick = { ActionLog.tap(ActionId.LIB_PIN); openPin(featured) },
                                    onLongClick = { ActionLog.tap(ActionId.LIB_PIN_MENU); openPinMenu(featured) },
                                    onPlay = if (featured.album != null) ({ playAlbum(featured.pin.id) }) else null,
                                    modifier = Modifier
                                        .animateItem()
                                        .padding(horizontal = gutter, vertical = 6.dp),
                                )
                            }
                        }
                        val rest = visible.drop(1)
                        if (viewType == LibraryViewType.GRID) {
                            val revistaCardWidth = (paneWidth - gutter * 2 - AURA_LIBRARY_PIN_GAP) / 2
                            items(
                                rest.chunked(2),
                                key = { row -> "aura_hub_revista_pin_row_" + row.first().key },
                                contentType = { "aura_hub_pin_row" },
                            ) { row ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(AURA_LIBRARY_PIN_GAP),
                                    modifier = Modifier
                                        .animateItem()
                                        .fillMaxWidth()
                                        .padding(start = gutter, end = gutter, top = 6.dp, bottom = AURA_BC_GRID_ROW_GAP - 8.dp),
                                ) {
                                    row.forEach { r ->
                                        AuraPinCard(
                                            resolved = r,
                                            width = revistaCardWidth,
                                            isActive = r.pin.kind == LibraryPinKind.ALBUM && r.pin.id == mediaMetadata?.album?.id,
                                            isPlaying = isPlaying,
                                            onClick = { ActionLog.tap(ActionId.LIB_PIN); openPin(r) },
                                            onLongClick = { ActionLog.tap(ActionId.LIB_PIN_MENU); openPinMenu(r) },
                                            onPlay = if (r.album != null) ({ playAlbum(r.pin.id) }) else null,
                                        )
                                    }
                                    repeat(2 - row.size) { Spacer(Modifier.width(revistaCardWidth)) }
                                }
                            }
                        } else {
                            itemsIndexed(
                                rest,
                                key = { _, r -> r.key },
                                contentType = { _, _ -> "aura_hub_revista_numbered" },
                            ) { index, r ->
                                val visual = auraTypeVisual(r.contentKind)
                                AuraRevistaNumbered(number = index + 2, modifier = Modifier.animateItem()) {
                                    AuraSongRow(
                                        title = r.title,
                                        fullTitle = r.contentKind == AuraContentKind.Playlist,
                                        subtitle = r.subtitleText(),
                                        thumbnailUrl = r.thumbnailUrl,
                                        seed = r.pin.id,
                                        isActive = r.pin.kind == LibraryPinKind.ALBUM && r.pin.id == mediaMetadata?.album?.id,
                                        isPlaying = isPlaying,
                                        artworkShape = visual.shape,
                                        artworkSize = visual.rowWidth,
                                        typeChip = visual.label,
                                        generated = auraGeneratedCoverFor(r),
                                        onClick = { ActionLog.tap(ActionId.LIB_PIN); openPin(r) },
                                        onLongClick = { ActionLog.tap(ActionId.LIB_PIN_MENU); openPinMenu(r) },
                                        onMenuClick = { openPinMenu(r) },
                                    )
                                }
                            }
                        }
                    } else if (viewType == LibraryViewType.GRID) {
                        items(
                            visible.chunked(columns),
                            key = { row -> "aura_hub_pin_row_" + row.first().key },
                            contentType = { "aura_hub_pin_row" },
                        ) { row ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(AURA_LIBRARY_PIN_GAP),
                                modifier = Modifier
                                    .animateItem()
                                    .fillMaxWidth()
                                    .padding(horizontal = gutter)
                                    // Row 1032: BitChord's 20 dp between grid rows (each card keeps 4 dp above and below).
                                    .then(if (bitChordTitle != null) Modifier.padding(bottom = AURA_BC_GRID_ROW_GAP - 8.dp) else Modifier),
                            ) {
                                row.forEach { r ->
                                    AuraPinCard(
                                        resolved = r,
                                        width = cardWidth,
                                        isActive = r.pin.kind == LibraryPinKind.ALBUM && r.pin.id == mediaMetadata?.album?.id,
                                        isPlaying = isPlaying,
                                        onClick = { ActionLog.tap(ActionId.LIB_PIN); openPin(r) },
                                        onLongClick = { ActionLog.tap(ActionId.LIB_PIN_MENU); openPinMenu(r) },
                                        // Only an album that is in the library can be played from its cover (it needs its songs).
                                        onPlay = if (r.album != null) ({ playAlbum(r.pin.id) }) else null,
                                    )
                                }
                                // An incomplete last row keeps the column width instead of stretching its covers.
                                repeat(columns - row.size) { Spacer(Modifier.width(cardWidth)) }
                            }
                        }
                    } else {
                        val pinListRow: @Composable (AuraResolvedPin, Modifier) -> Unit = { r, rowModifier ->
                            val visual = auraTypeVisual(r.contentKind)
                            AuraSongRow(
                                title = r.title,
                                fullTitle = r.contentKind == AuraContentKind.Playlist,
                                subtitle = r.subtitleText(),
                                thumbnailUrl = r.thumbnailUrl,
                                seed = r.pin.id,
                                isActive = r.pin.kind == LibraryPinKind.ALBUM && r.pin.id == mediaMetadata?.album?.id,
                                isPlaying = isPlaying,
                                artworkShape = visual.shape,
                                artworkSize = visual.rowWidth,
                                typeChip = visual.label,
                                generated = auraGeneratedCoverFor(r),
                                onClick = { ActionLog.tap(ActionId.LIB_PIN); openPin(r) },
                                onLongClick = { ActionLog.tap(ActionId.LIB_PIN_MENU); openPinMenu(r) },
                                onMenuClick = { openPinMenu(r) },
                                modifier = rowModifier
                                    .padding(horizontal = gutter),
                            )
                        }
                        // Row 875: on a wide pane the pinned rows sit in two or three columns; one on a phone, as always.
                        val listColumns = auraLibraryListColumns(paneWidth.value, compactHeight)
                        if (listColumns > 1) {
                            items(
                                visible.chunked(listColumns),
                                key = { line -> "aura_hub_pin_list_line_" + line.first().key },
                                contentType = { "aura_hub_pin_list_line" },
                            ) { line ->
                                Row(
                                    modifier = Modifier
                                        .animateItem()
                                        .fillMaxWidth(),
                                ) {
                                    line.forEach { r -> pinListRow(r, Modifier.weight(1f)) }
                                    // An incomplete last line keeps the column width instead of stretching its rows.
                                    repeat(listColumns - line.size) { Spacer(Modifier.weight(1f)) }
                                }
                            }
                        } else {
                            items(visible, key = { it.key }, contentType = { "aura_hub_pin_list_row" }) { r ->
                                pinListRow(r, Modifier.animateItem())
                            }
                        }
                    }

                    if (!revista) item(key = "aura_hub_pins_jump", contentType = "aura_hub_pins_jump") {
                        AuraLibraryJumpRow(onOpenFilter = onOpenFilter, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                // Row 1121: «Ver todo» closes the page in every state (no pins, editing, pinned): the three full lists and «+ Nueva
                // lista», the hub's only door to the «+» menu now that the floating «+» stays on Listas alone.
                if (revistaNewList != null) {
                    item(key = "aura_hub_revista_see_all", contentType = "aura_hub_revista_see_all") {
                        AuraRevistaSeeAll(
                            onOpenFilter = onOpenFilter,
                            onNewList = revistaNewList,
                            modifier = Modifier
                                .animateItem()
                                .padding(bottom = 12.dp),
                        )
                    }
                }
            }
            if (bitChordTitle != null) {
                // Row 1032: siblings drawn over the list they sample (AuraFrostedTopBar.kt); BitChord's Library fades from the top.
                AuraTopFadeBlur(
                    hazeState = topFadeHaze,
                    pageColor = { AuraPalette.GroundDrawn },
                    topFadeAlpha = hubTopFade,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
                AuraFrostedTopBar(
                    title = null,
                    scrolled = { false },
                    actions = if (auraHasTopActions()) ({ AuraBitChordTopActions(barWidth = paneWidth) }) else null,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            }
        }
    }

    if (editing) {
        // No pull-to-refresh while reordering: dragging a row near the top would be read as a pull.
        Box(Modifier.fillMaxSize()) { body() }
    } else {
        PullToRefreshBox(
            state = pullRefreshState,
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            indicator = {
                AuraPullRefreshIndicator(
                    state = pullRefreshState,
                    isRefreshing = isRefreshing,
                    // Row 1032: under BitChord's bar, not behind it.
                    modifier = if (bitChordTitle != null) Modifier.padding(top = auraTopBarHeight()) else Modifier,
                )
            },
        ) { body() }
    }
}

/** A library playlist is pinned when its local id OR its YouTube browse id is (a pin made from the YouTube menu uses the latter). */
private fun auraIsPlaylistPinned(pinnedKeys: Set<String>, playlist: Playlist): Boolean {
    if (LibraryPin.keyOf(LibraryPinKind.PLAYLIST, playlist.id) in pinnedKeys) return true
    val browseId = playlist.playlist.browseId ?: return false
    return LibraryPin.keyOf(LibraryPinKind.PLAYLIST, browseId) in pinnedKeys
}

/**
 * Where a library playlist opens. Copied verbatim from the Listas tab: a saved-but-unfetched YouTube playlist opens ONLINE,
 * everything else opens local. Getting this wrong sends a synced playlist to an empty local screen.
 */
private fun auraLibraryPlaylistRoute(playlist: Playlist): String =
    if (!playlist.playlist.isEditable &&
        playlist.songCount == 0 &&
        playlist.playlist.remoteSongCount != 0
    ) {
        "online_playlist/${playlist.playlist.browseId}"
    } else {
        "local_playlist/${playlist.id}"
    }

/**
 * The long-press / ⋯ menu of a pinned item: the library menu when the item IS in the library, the YouTube one (built from the
 * pin's snapshot) when it is not — both carry the «Anclar / Quitar de Biblioteca» row, so a pin can always be removed from here.
 */
@Composable
private fun AuraPinMenu(
    resolved: AuraResolvedPin,
    navController: NavController,
    coroutineScope: CoroutineScope,
    onDismiss: () -> Unit,
) {
    val database = LocalDatabase.current
    val pin = resolved.pin
    when (pin.kind) {
        LibraryPinKind.ARTIST -> {
            val artist = resolved.artist
            if (artist != null) {
                ArtistMenu(artist, coroutineScope, onDismiss)
            } else {
                YouTubeArtistMenu(
                    artist = ArtistItem(
                        id = pin.id,
                        title = resolved.title,
                        thumbnail = resolved.thumbnailUrl,
                        shuffleEndpoint = null,
                        radioEndpoint = null,
                    ),
                    onDismiss = onDismiss,
                )
            }
        }

        LibraryPinKind.ALBUM -> {
            val liveAlbum by remember(pin.id) { database.album(pin.id) }.collectAsState(initial = null)
            val album = resolved.album ?: liveAlbum
            if (album != null) {
                AlbumMenu(album, navController, onDismiss)
            } else {
                YouTubeAlbumMenu(
                    albumItem = AlbumItem(
                        browseId = pin.id,
                        playlistId = pin.extra.orEmpty(),
                        title = resolved.title,
                        artists = pin.subtitle?.split(", ")?.map { com.music.innertube.models.Artist(name = it, id = null) },
                        thumbnail = resolved.thumbnailUrl.orEmpty(),
                    ),
                    navController = navController,
                    onDismiss = onDismiss,
                )
            }
        }

        LibraryPinKind.PLAYLIST -> {
            val byId by remember(pin.id) { database.playlist(pin.id) }.collectAsState(initial = null)
            val byBrowse by remember(pin.id) { database.playlistByBrowseId(pin.id) }.collectAsState(initial = null)
            val saved = resolved.playlist ?: byId ?: byBrowse
            if (saved != null) {
                PlaylistMenu(playlist = saved, coroutineScope = coroutineScope, onDismiss = onDismiss)
            } else {
                YouTubePlaylistMenu(
                    playlist = PlaylistItem(
                        id = pin.id,
                        title = resolved.title,
                        author = pin.subtitle?.let { com.music.innertube.models.Artist(name = it, id = null) },
                        songCountText = null,
                        thumbnail = resolved.thumbnailUrl,
                        playEndpoint = null,
                        shuffleEndpoint = null,
                        radioEndpoint = null,
                    ),
                    coroutineScope = coroutineScope,
                    onDismiss = onDismiss,
                )
            }
        }

        LibraryPinKind.EXTERNAL_LIST -> ArtistLists.parseKey(pin.id)?.let { key ->
            SavedExternalListMenu(key, resolved.title, resolved.thumbnailUrl, onDismiss)
        }
    }
}

// ── 2. Canciones ──────────────────────────────────────────────────────────────────────────────────

/**
 * Biblioteca › Canciones — the tab the render actually draws: filter chips, rows, quality badge on the
 * right, download tick, and the shuffle action.
 */
@Composable
fun AuraLibrarySongsTab(
    navController: NavController,
    searchOpen: Boolean,
    onToggleSearch: () -> Unit,
    viewModel: LibrarySongsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val (sortType, onSortTypeChange) = rememberEnumPreference(SongSortTypeKey, SongSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(SongSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val hideExplicit by rememberPreference(HideExplicitKey, false)
    var filter by rememberEnumPreference(SongFilterKey, SongFilter.LIKED)
    // Uploaded filter removed from product — migrate stale prefs.
    LaunchedEffect(filter) {
        if (filter == SongFilter.UPLOADED) filter = SongFilter.LIBRARY
    }

    val songs by viewModel.allSongs.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    // Audit F-011 (owner 2026-11-22): entering a tab follows the sync cadence the user chose, like the app start does.
    val syncUtils = iad1tya.echo.music.LocalSyncUtils.current
    LaunchedEffect(Unit) {
        if (ytmSync) syncUtils.tryAutoSync()
    }

    // `remember`ed (registry 395): this filtered the WHOLE library on every recomposition and every keystroke of the search
    // box — with 10-20k songs that is a stall on a weak phone, and free to fix on every tier.
    val filteredSongs = remember(songs, hideExplicit, searchQuery) {
        songs
            .let { list -> if (hideExplicit) list.filter { !it.song.explicit } else list }
            .let { list ->
                if (searchQuery.isBlank()) list
                else list.filter { it.song.title.contains(searchQuery, ignoreCase = true) }
            }
    }

    // Identical bucket derivation to the classic tab — the no-repeat memory must be ONE memory.
    val canonicalCollectionId = when (filter) {
        SongFilter.LIKED -> "AP:liked"
        SongFilter.DOWNLOADED -> "AP:downloaded"
        SongFilter.UPLOADED -> "LIB:LIBRARY"
        SongFilter.EXPORTED -> "AP:exported"
        SongFilter.LIBRARY -> "LIB:LIBRARY"
    }
    val libraryContextId = when {
        searchQuery.isNotBlank() -> null
        hideExplicit && filter == SongFilter.LIBRARY -> "$canonicalCollectionId:NX"
        else -> canonicalCollectionId
    }
    val shufflePlayedSet = rememberPlayedShuffleSet(libraryContextId)

    // Row 349 (C2 decision 2): list/grid switch, same key and default as the classic Canciones tab.
    var viewType by rememberEnumPreference(SongViewTypeKey, LibraryViewType.LIST)
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val gridCellSize = auraLibraryCellSize(gridItemSize == GridItemSize.BIG)
    // Row 875: on a wide pane the list view lays its rows out in two or three columns (one on a phone, as always).
    val listColumns = rememberAuraLibraryListColumns()
    val isGrid = viewType == LibraryViewType.GRID
    val listState = rememberLazyGridState()
    AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (searchOpen) {
                AuraSearchField(
                    value = searchQuery,
                    onValueChange = { viewModel.searchQuery.value = it },
                    placeholder = stringResource(R.string.search_library),
                )
            }
            LazyVerticalGrid(
                state = listState,
                columns = auraLibraryColumns(viewType, gridCellSize, listColumns),
                horizontalArrangement = Arrangement.spacedBy(if (isGrid) 11.dp else 0.dp),
                contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .then(if (isGrid) Modifier.padding(horizontal = auraLibraryGutter()) else Modifier)
                    .tvFocusRestorer(),
            ) {
            item(key = "aura_songs_subfilters", contentType = "aura_songs_subfilters", span = { GridItemSpan(maxLineSpan) }) {
                AuraSubFilterRow(
                    options = listOf(
                        SongFilter.LIKED to R.string.filter_liked,
                        SongFilter.LIBRARY to R.string.filter_library,
                        SongFilter.DOWNLOADED to R.string.filter_downloaded,
                        SongFilter.EXPORTED to R.string.action_exported,
                    ),
                    selected = filter,
                    onSelect = { filter = it },
                )
            }

            item(key = "aura_songs_sort", contentType = "aura_songs_sort", span = { GridItemSpan(maxLineSpan) }) {
                AuraSortControl(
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
                    searchLabel = stringResource(R.string.search_library),
                    searchOpen = searchOpen,
                    onToggleSearch = onToggleSearch,
                    trailing = {
                        AuraCount(
                            pluralStringResource(
                                R.plurals.n_song,
                                filteredSongs.size,
                                filteredSongs.size,
                            ),
                        )
                        AuraViewTypeToggle(viewType) { viewType = it }
                    },
                )
            }

            if (libraryContextId != null) {
                item(key = "aura_songs_shuffle_chip", contentType = "aura_songs_shuffle_chip", span = { GridItemSpan(maxLineSpan) }) {
                    val playedCount = remember(shufflePlayedSet, filteredSongs) {
                        filteredSongs.count { it.id in shufflePlayedSet }
                    }
                    Box(
                        Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        EnhancedShuffleChip(playedCount = playedCount, total = filteredSongs.size)
                    }
                }
            }

            itemsIndexed(filteredSongs, key = { _, item -> item.song.id }) { index, song ->
                val playSong: () -> Unit = {
                    ActionLog.tap(ActionId.LIB_SONG_GRID)
                    if (song.id == mediaMetadata?.id) {
                        playerConnection.togglePlayPause()
                    } else {
                        playerConnection.playQueue(
                            ListQueue(
                                title = context.getString(R.string.queue_all_songs),
                                items = filteredSongs.map { it.toMediaItem() },
                                startIndex = index,
                                contextId = libraryContextId,
                            ),
                        )
                    }
                }
                if (isGrid) {
                    // Row 349: the classic song grid card — cover, title, artists; same tap and menu.
                    AuraCoverCard(
                        title = song.song.title,
                        subtitle = song.artists.joinToString { it.name },
                        thumbnailUrl = song.song.thumbnailUrl,
                        seed = song.id,
                        width = gridCellSize,
                        isActive = song.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        modifier = Modifier.animateItem(),
                        onClick = playSong,
                        onLongClick = {
                            ActionLog.tap(ActionId.LIB_SONG_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                SongMenu(
                                    originalSong = song,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                    )
                    return@itemsIndexed
                }
                AuraAppleListRowFrame(
                    showDivider = index < filteredSongs.lastIndex,
                    dividerInset = AuraAppleCoverDividerInset,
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
                        inLibrary = song.song.inLibrary != null,
                        // The DOWNLOADED tab is all downloads: the tick there would be noise, as today.
                        downloadId = if (filter != SongFilter.DOWNLOADED) song.id else null,
                        format = song.format,
                        playedInShuffle = song.id in shufflePlayedSet || song.song.totalPlayTime > 0L,
                        swipeMediaItem = song.toMediaItem(),
                        onClick = {
                            ActionLog.tap(ActionId.LIB_SONG)
                            if (song.id == mediaMetadata?.id) {
                                playerConnection.togglePlayPause()
                            } else {
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = context.getString(R.string.queue_all_songs),
                                        items = filteredSongs.map { it.toMediaItem() },
                                        startIndex = index,
                                        contextId = libraryContextId,
                                    ),
                                )
                            }
                        },
                        onLongClick = {
                            ActionLog.tap(ActionId.LIB_SONG_GRID_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                SongMenu(
                                    originalSong = song,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                        onMenuClick = {
                            menuState.show {
                                SongMenu(
                                    originalSong = song,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                    )
                }
            }
        }
        }

        // Shuffle: the SAME memory prompt and the SAME unplayed-first ordering as the classic tab.
        val onShuffleClick = rememberShuffleMemoryPrompt(
            contextId = libraryContextId,
            playedCount = filteredSongs.count { it.id in shufflePlayedSet },
            totalCount = filteredSongs.size,
        ) { resetMemory ->
            val seed = ShuffleContexts.seedPlayedIds(
                resetMemory = resetMemory,
                songIds = filteredSongs.map { it.id },
                shufflePlayed = shufflePlayedSet,
                playTimeMs = { id ->
                    filteredSongs.firstOrNull { it.id == id }?.song?.totalPlayTime ?: 0L
                },
            )
            val ordered = if (resetMemory) {
                filteredSongs.shuffled()
            } else {
                val (unheard, heard) = filteredSongs.partition { it.id !in seed }
                unheard.shuffled() + heard.shuffled()
            }
            playerConnection.playQueue(
                ListQueue(
                    title = context.getString(R.string.queue_all_songs),
                    items = ordered.map { it.toMediaItem() },
                    contextId = libraryContextId,
                    startShuffled = true,
                    seedPlayedIds = seed,
                ),
            )
        }

        if (filteredSongs.isNotEmpty()) {
            val shuffleTabHazeState = LocalShellHazeState.current
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 20.dp)
                    .auraTvRing(CircleShape, scaleFocused = 1.06f)
                    .clip(CircleShape)
                    .then(
                        if (shuffleTabHazeState != null) {
                            // AUDIT P3: plate under the glass — descendant no-op insurance.
                            Modifier
                                .background(AuraPalette.PlayButtonGradient)
                                .shellGlass(shuffleTabHazeState)
                        } else {
                            Modifier.background(AuraPalette.PlayButtonGradient)
                        },
                    )
                    .auraClickableInternal(
                        onClick = { ActionLog.tap(ActionId.LIB_SHUFFLE); onShuffleClick() },
                        contentDescription = stringResource(R.string.shuffle),
                    )
                    .auraButtonName(stringResource(R.string.shuffle)),
                contentAlignment = Alignment.Center,
            ) {
                // Ink follows the ground: dark OnAccent on the teal gradient plate.
                Box(Modifier.padding(16.dp)) {
                    AuraIconGlyph(
                        icon = AuraIcons.Shuffle,
                        contentDescription = null,
                        size = 24.dp,
                        tint = AuraPalette.OnAccent,
                    )
                }
            }
        }
    }
}

// ── 3. Álbumes ────────────────────────────────────────────────────────────────────────────────────

@Composable
fun AuraLibraryAlbumsTab(
    navController: NavController,
    viewModel: LibraryAlbumsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    var filter by rememberEnumPreference(AlbumFilterKey, AlbumFilter.LIKED)
    LaunchedEffect(filter) {
        if (filter == AlbumFilter.UPLOADED) filter = AlbumFilter.LIBRARY
    }
    val (sortType, onSortTypeChange) = rememberEnumPreference(AlbumSortTypeKey, AlbumSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(AlbumSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)

    val allAlbums by viewModel.allAlbums.collectAsState()
    // Row 627 (owner 2026-11-01: «en el modo offline, en las listas de reproducción y álbumes solo muestre las que están descargadas»):
    // offline, an album that has nothing downloaded cannot be played, so it is not listed.
    val offlineLibrary = iad1tya.echo.music.utils.rememberOfflineState().offline
    val downloadedAlbumIds by viewModel.downloadedAlbumIds.collectAsState()
    val albums = remember(allAlbums, offlineLibrary, downloadedAlbumIds) {
        if (offlineLibrary) allAlbums.filter { it.id in downloadedAlbumIds.toHashSet() } else allAlbums
    }
    // What is already pinned to the Library shows its pin on the cover (grid view).
    val pins by rememberLibraryPins()
    val pinnedKeys = remember(pins) { pins.mapTo(HashSet()) { it.key } }

    val syncUtils = iad1tya.echo.music.LocalSyncUtils.current
    LaunchedEffect(Unit) {
        if (ytmSync) syncUtils.tryAutoSync()
    }

    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val gridCellSize = auraLibraryCellSize(gridItemSize == GridItemSize.BIG)
    // Row 875: on a wide pane the list view lays its rows out in two or three columns (one on a phone, as always).
    val listColumns = rememberAuraLibraryListColumns()
    // Row 349: list/grid switch, same key as the classic tab.
    var viewType by rememberEnumPreference(iad1tya.echo.music.constants.AlbumViewTypeKey, iad1tya.echo.music.constants.LibraryViewType.GRID)
    val albumPlayScope = rememberCoroutineScope()
    val albumPlayDatabase = LocalDatabase.current
    val listState = rememberLazyGridState()
    AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { listState.isScrollInProgress }

    LazyVerticalGrid(
        state = listState,
        columns = auraLibraryColumns(viewType, gridCellSize, listColumns),
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = auraLibraryGridGutter(viewType))
            .tvFocusRestorer(),
    ) {
        item(key = "aura_albums_subfilters", contentType = "aura_albums_subfilters", span = { GridItemSpan(maxLineSpan) }) {
            AuraSubFilterRow(
                options = listOf(
                    AlbumFilter.LIKED to R.string.filter_liked,
                    AlbumFilter.LIBRARY to R.string.filter_library,
                ),
                selected = filter,
                onSelect = { filter = it },
            )
        }
        item(key = "aura_albums_sort", contentType = "aura_albums_sort", span = { GridItemSpan(maxLineSpan) }) {
            AuraSortControl(
                sortType = sortType,
                sortDescending = sortDescending,
                options = listOf(
                    AlbumSortType.CREATE_DATE to R.string.sort_by_create_date,
                    AlbumSortType.NAME to R.string.sort_by_name,
                    AlbumSortType.ARTIST to R.string.sort_by_artist,
                    AlbumSortType.YEAR to R.string.sort_by_year,
                    AlbumSortType.SONG_COUNT to R.string.sort_by_song_count,
                    AlbumSortType.LENGTH to R.string.sort_by_length,
                    AlbumSortType.PLAY_TIME to R.string.sort_by_play_time,
                ),
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                modifier = Modifier.padding(start = 0.dp),
                trailing = {
                    AuraCount(pluralStringResource(R.plurals.n_album, albums.size, albums.size))
                    AuraViewTypeToggle(viewType) { viewType = it }
                },
            )
        }

        if (albums.isEmpty()) {
            item(key = "aura_albums_empty", contentType = "aura_albums_empty", span = { GridItemSpan(maxLineSpan) }) {
                AuraEmpty(
                    text = librarySectionEmptyText(
                        section = { it.likedAlbums },
                        emptyText = stringResource(R.string.library_album_empty),
                    ),
                    modifier = Modifier.animateItem(),
                    // P22A: next step = the bottom bar's own «Buscar» (navigateToTab).
                    actionLabel = stringResource(R.string.empty_action_search_music),
                    onAction = { navController.navigateToTab(Screens.Search.route) },
                )
            }
        }

        items(albums, key = { it.id }) { album ->
            AuraLibraryCell(
                viewType = viewType,
                bleed = listColumns == 1,
                title = album.album.title,
                subtitle = album.artists.joinToString { it.name },
                thumbnailUrl = album.album.thumbnailUrl,
                seed = album.id,
                width = gridCellSize,
                isActive = album.id == mediaMetadata?.album?.id,
                isPlaying = isPlaying,
                badge = if (LibraryPin.keyOf(LibraryPinKind.ALBUM, album.id) in pinnedKeys) {
                    ({ AuraPinnedBadge(circle = false) })
                } else {
                    null
                },
                modifier = Modifier.animateItem(),
                onClick = { ActionLog.tap(ActionId.LIB_ALBUM); navController.navigateOnce("album/${album.id}") },
                onLongClick = {
                    ActionLog.tap(ActionId.LIB_ALBUM_MENU)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuState.show { AlbumMenu(album, navController, menuState::dismiss) }
                },
                // Row 348 (C2 audit): ▶ on the cover plays the album without opening it, like the classic
                // grid — same queue and context id as the classic button (Items.kt AlbumPlayButton).
                onPlay = {
                    albumPlayScope.launch {
                        val albumWithSongs = withContext(Dispatchers.IO) {
                            albumPlayDatabase.albumWithSongs(album.id).firstOrNull()
                        }
                        albumWithSongs?.let {
                            playerConnection.playQueue(
                                iad1tya.echo.music.playback.queues.LocalAlbumRadio(
                                    it,
                                    contextId = ShuffleContexts.album(it.album.id),
                                ),
                            )
                        }
                    }
                },
            )
        }
    }
}

// ── 4. Artistas ───────────────────────────────────────────────────────────────────────────────────

@Composable
fun AuraLibraryArtistsTab(
    navController: NavController,
    searchOpen: Boolean,
    onToggleSearch: () -> Unit,
    viewModel: LibraryArtistsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val (sortType, onSortTypeChange) = rememberEnumPreference(ArtistSortTypeKey, ArtistSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(ArtistSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)

    val searchQuery by viewModel.searchQuery.collectAsState()
    val artists by viewModel.filteredArtists.collectAsState()
    val subscribedEmpty = rememberSubscribedArtistsEmpty(searching = searchQuery.isNotEmpty())
    // Row 1003: shown again, the photos whose request failed may be asked again (after their wait).
    LaunchedEffect(viewModel) { viewModel.onShown() }
    // What is already pinned to the Library shows its pin on the cover (grid view).
    val pins by rememberLibraryPins()
    val pinnedKeys = remember(pins) { pins.mapTo(HashSet()) { it.key } }

    val syncUtils = iad1tya.echo.music.LocalSyncUtils.current
    LaunchedEffect(Unit) {
        if (ytmSync) syncUtils.tryAutoSync()
    }

    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    val gridCellSize = auraLibraryCellSize(gridItemSize == GridItemSize.BIG)
    // Row 875: on a wide pane the list view lays its rows out in two or three columns (one on a phone, as always).
    val listColumns = rememberAuraLibraryListColumns()
    // Row 349: list/grid switch, same key as the classic tab.
    var viewType by rememberEnumPreference(iad1tya.echo.music.constants.ArtistViewTypeKey, iad1tya.echo.music.constants.LibraryViewType.GRID)
    val artistVisual = auraTypeVisual(AuraContentKind.Artist)

    Column(Modifier.fillMaxSize()) {
        if (searchOpen) {
            AuraSearchField(
                value = searchQuery,
                onValueChange = { viewModel.searchQuery.value = it },
                placeholder = stringResource(R.string.search_library),
            )
        }
        val listState = rememberLazyGridState()
        AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
        // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
        ScrollStateBusReporter { listState.isScrollInProgress }
        LazyVerticalGrid(
        state = listState,
        columns = auraLibraryColumns(viewType, gridCellSize, listColumns),
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .padding(horizontal = auraLibraryGridGutter(viewType))
            .tvFocusRestorer(),
    ) {
        item(key = "aura_artists_sort", contentType = "aura_artists_sort", span = { GridItemSpan(maxLineSpan) }) {
            AuraSortControl(
                sortType = sortType,
                sortDescending = sortDescending,
                options = listOf(
                    ArtistSortType.CREATE_DATE to R.string.sort_by_create_date,
                    ArtistSortType.NAME to R.string.sort_by_name,
                    ArtistSortType.SONG_COUNT to R.string.sort_by_song_count,
                    ArtistSortType.PLAY_TIME to R.string.sort_by_play_time,
                ),
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                searchLabel = stringResource(R.string.search_library),
                searchOpen = searchOpen,
                onToggleSearch = onToggleSearch,
                modifier = Modifier.padding(start = 0.dp),
                trailing = {
                    AuraCount(pluralStringResource(R.plurals.n_artist, artists.size, artists.size))
                    AuraViewTypeToggle(viewType) { viewType = it }
                },
            )
        }

        if (artists.isEmpty()) {
            item(key = "aura_artists_empty", contentType = "aura_artists_empty", span = { GridItemSpan(maxLineSpan) }) {
                // The list is the account's subscriptions ONLY, so empty means "none synced yet": say
                // where artists come from and (signed in, not already syncing) offer «Sincronizar».
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.animateItem(),
                ) {
                    AuraEmpty(text = subscribedEmpty.title, secondary = subscribedEmpty.hint)
                    if (subscribedEmpty.canSync) {
                        AuraChip(
                            text = stringResource(R.string.action_sync),
                            selected = true,
                            onClick = { ActionLog.tap(ActionId.LIB_SYNC); viewModel.sync() },
                        )
                    }
                }
            }
        }

        items(artists, key = { it.id }) { artist ->
            AuraLibraryCell(
                viewType = viewType,
                bleed = listColumns == 1,
                title = artist.artist.name,
                subtitle = pluralStringResource(R.plurals.n_song, artist.songCount, artist.songCount),
                thumbnailUrl = artist.artist.thumbnailUrl,
                seed = artist.id,
                width = gridCellSize,
                shape = artistVisual.shape,
                badge = if (LibraryPin.keyOf(LibraryPinKind.ARTIST, artist.id) in pinnedKeys) {
                    ({ AuraPinnedBadge(circle = true) })
                } else {
                    null
                },
                modifier = Modifier.animateItem(),
                onClick = { ActionLog.tap(ActionId.LIB_ARTIST); navController.navigateOnce("artist/${artist.id}") },
                onLongClick = {
                    ActionLog.tap(ActionId.LIB_ARTIST_MENU)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuState.show { ArtistMenu(artist, coroutineScope, menuState::dismiss) }
                },
            )
        }
    }
    }
}

// ── 5. Listas ─────────────────────────────────────────────────────────────────────────────────────

@Composable
fun AuraLibraryPlaylistsTab(
    navController: NavController,
    searchOpen: Boolean,
    onToggleSearch: () -> Unit,
    /** Opens the screen's «Crear lista» dialog (the floating «+» menu's own action). Null: the empty state has no button. */
    onCreatePlaylist: (() -> Unit)? = null,
    /**
     * Owner 2026-12-12 («Lista como Apple Music»), new design: Inicio's big title and the tabs' chips, scrolling as the list's
     * first item (the hub's pattern, row 1032); the bar then has no title (row 1037: a title that scrolls away).
     */
    bitChordTitle: String? = null,
    bitChordChips: (@Composable () -> Unit)? = null,
    viewModel: LibraryPlaylistsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    val (sortType, onSortTypeChange) = rememberEnumPreference(PlaylistSortTypeKey, PlaylistSortType.CREATE_DATE)
    val (sortDescending, onSortDescendingChange) = rememberPreference(PlaylistSortDescendingKey, true)
    val (ytmSync) = rememberPreference(YtmSyncKey, true)
    val topSize by viewModel.topValue.collectAsState(initial = 50)

    val (showLiked) = rememberPreference(ShowLikedPlaylistKey, true)
    val (showExported) = rememberPreference(ShowExportedPlaylistKey, true)
    val (showExportedVideos) = rememberPreference(ShowExportedVideosPlaylistKey, true)
    val (showTop) = rememberPreference(ShowTopPlaylistKey, true)
    val (showDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val (showCached) = rememberPreference(ShowCachedPlaylistKey, true)

    val allPlaylists by viewModel.allPlaylists.collectAsState()
    // Row 627: offline, only the playlists with something downloaded (the automatic ones — Liked, Downloaded… — are not in this list).
    val offlineLibrary = iad1tya.echo.music.utils.rememberOfflineState().offline
    val downloadedPlaylistIds by viewModel.downloadedPlaylistIds.collectAsState()
    val playlists = remember(allPlaylists, offlineLibrary, downloadedPlaylistIds) {
        if (offlineLibrary) allPlaylists.filter { it.id in downloadedPlaylistIds.toHashSet() } else allPlaylists
    }
    // What is already pinned to the Library shows its pin on the cover (grid view).
    val pins by rememberLibraryPins()
    val pinnedKeys = remember(pins) { pins.mapTo(HashSet()) { it.key } }
    var playlistSearchQuery by rememberSaveable { mutableStateOf("") }

    // Row 1006 (owner 2026-12-07): the Spotify and Apple Music playlists saved from their page, as shortcuts that read the list
    // again when opened (so none offline), after the library's own lists; the search box filters them too.
    val savedExternal by rememberSavedExternalLists()
    val shownExternal = remember(savedExternal, offlineLibrary, playlistSearchQuery) {
        val q = playlistSearchQuery.trim()
        fun norm(s: String) =
            java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD).replace(Regex("\\p{Mn}+"), "")
        when {
            offlineLibrary -> emptyList()
            q.isEmpty() -> savedExternal
            else -> savedExternal.filter { norm(it.title).contains(norm(q)) }
        }
    }

    // Same diacritic-insensitive match as the classic tab: "cancion" finds "Canción".
    val filteredPlaylists = remember(playlists, playlistSearchQuery) {
        val q = playlistSearchQuery.trim()
        if (q.isEmpty()) playlists
        else {
            fun norm(s: String) =
                java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{Mn}+"), "")
            val nq = norm(q)
            playlists.filter { norm(it.playlist.name).contains(nq) }
        }
    }

    val syncUtils = iad1tya.echo.music.LocalSyncUtils.current
    LaunchedEffect(Unit) {
        if (ytmSync) syncUtils.tryAutoSync()
    }

    // "Tamaño de la celda de la cuadrícula" (Grande / Pequeño). This grid used to be a bare `150.dp`
    // constant, so the setting moved the ~13 classic grids AND the new Novedades tab
    // (AuraSearchTabs.kt:600) and left the new Biblioteca alone — the user changed one control and saw
    // half the app follow it. Same key, same enum, and the two sizes are the classic pair:
    // `GridThumbnailHeight ± 24.dp` = 152 / 104 (LibraryAlbumsScreen.kt:259 and the twelve grids beside
    // it), rounded to the 150 this grid already drew so "Grande" is unchanged from what shipped.
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    // Row 875: on a wide pane the list view lays its rows out in two or three columns (one on a phone, as always).
    val listColumns = rememberAuraLibraryListColumns()
    // Row 349: list/grid switch, same key as the classic tab.
    // Owner 2026-12-12 («Lista como Apple Music»): with the new design this tab opens as the list unless the switch was set
    // (the switch keeps both); the previous design, TV and car keep the grid (row 1032).
    val appleList = bitChordTitle != null
    var viewType by rememberEnumPreference(
        iad1tya.echo.music.constants.PlaylistViewTypeKey,
        if (appleList) iad1tya.echo.music.constants.LibraryViewType.LIST else iad1tya.echo.music.constants.LibraryViewType.GRID,
    )
    // Row 1090 (owner 2026-12-12, grid «C · Destacada»): the new design's grid has three columns on a phone (four with «Pequeño»).
    val featuredGrid = appleList && viewType == LibraryViewType.GRID
    val gridCellSize = if (featuredGrid) {
        auraLibraryFeaturedCellDp(auraPaneWidthDp(), auraLibraryGutter().value, gridItemSize == GridItemSize.BIG)?.dp
            ?: auraLibraryCellSize(false).let { if (gridItemSize == GridItemSize.BIG) it else it * AURA_LIBRARY_DENSE_SMALL }
    } else {
        auraLibraryCellSize(gridItemSize == GridItemSize.BIG)
    }
    // Row 1090: «La que más escuchas» on top of that grid — the visible list whose songs were played longest these 30 days
    // (none without such plays: nothing made up), not while the name filter is in use; it stays in the grid below too.
    val mostPlayedIds by viewModel.mostPlayedIds.collectAsState()
    val featured = remember(featuredGrid, mostPlayedIds, filteredPlaylists, playlistSearchQuery) {
        if (!featuredGrid || playlistSearchQuery.isNotBlank()) {
            null
        } else {
            mostPlayedIds.firstNotNullOfOrNull { id -> filteredPlaylists.firstOrNull { it.id == id && it.songCount > 0 } }
        }
    }
    // Row 1090 (owner 2026-12-12, list «B · Grupos de cristal»): with one column the shortcuts and the lists sit in two glass groups.
    val glassGroups = appleList && viewType == LibraryViewType.LIST && listColumns == 1
    val groupKeys = remember(filteredPlaylists, shownExternal) {
        filteredPlaylists.distinctBy { it.id }.map { it.id } +
            shownExternal.filter { ArtistLists.parseKey(it.key) != null }.map { "aura_saved_external_${it.key}" }
    }
    fun groupOf(key: String): AuraShortcutGroup? =
        if (glassGroups) AuraShortcutGroup(first = key == groupKeys.firstOrNull(), last = key == groupKeys.lastOrNull()) else null

    Column(Modifier.fillMaxSize()) {
        // With the big title the field goes under it and the chips, as on the other tabs (title → chips → search).
        if (searchOpen && !appleList) {
            AuraSearchField(
                value = playlistSearchQuery,
                onValueChange = { playlistSearchQuery = it },
                placeholder = stringResource(R.string.search_playlists),
            )
        }
        val listState = rememberLazyGridState()
        AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
        // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
        ScrollStateBusReporter { listState.isScrollInProgress }
        LazyVerticalGrid(
        state = listState,
        columns = auraLibraryColumns(viewType, gridCellSize, listColumns),
        contentPadding = LocalPlayerAwareWindowInsets.current.asPaddingValues(),
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = Modifier
            .weight(1f)
            .fillMaxSize()
            .padding(horizontal = auraLibraryGridGutter(viewType))
            .tvFocusRestorer(),
    ) {
        if (bitChordTitle != null) {
            item(key = "aura_playlists_title", contentType = "aura_playlists_title", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.auraBleedHorizontal(auraLibraryGridGutter(viewType))) {
                    // AuraBitChordPageTitle's type and margins; «Listas de reproducción» is long, so it shrinks to fit one line —
                    // with a large system font (where shrinking 30 % is not enough) it takes a second line instead of «…».
                    val largeFont = LocalDensity.current.fontScale > 1.15f
                    Text(
                        text = bitChordTitle,
                        style = AuraType.ScreenTitle,
                        color = AuraPalette.OnGround,
                        maxLines = if (largeFont) 2 else 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = if (largeFont) {
                            null
                        } else {
                            TextAutoSize.StepBased(
                                minFontSize = AuraType.ScreenTitle.fontSize * 0.7f,
                                maxFontSize = AuraType.ScreenTitle.fontSize,
                            )
                        },
                        modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp, bottom = 8.dp),
                    )
                    bitChordChips?.invoke()
                }
            }
            if (searchOpen) {
                item(key = "aura_playlists_search", contentType = "aura_playlists_search", span = { GridItemSpan(maxLineSpan) }) {
                    AuraSearchField(
                        value = playlistSearchQuery,
                        onValueChange = { playlistSearchQuery = it },
                        placeholder = stringResource(R.string.search_playlists),
                        modifier = Modifier.auraBleedHorizontal(auraLibraryGridGutter(viewType)),
                    )
                }
            }
        }
        item(key = "aura_playlists_sort", contentType = "aura_playlists_sort", span = { GridItemSpan(maxLineSpan) }) {
            AuraSortControl(
                sortType = sortType,
                sortDescending = sortDescending,
                options = listOf(
                    PlaylistSortType.CREATE_DATE to R.string.sort_by_create_date,
                    PlaylistSortType.NAME to R.string.sort_by_name,
                    PlaylistSortType.SONG_COUNT to R.string.sort_by_song_count,
                    PlaylistSortType.LAST_UPDATED to R.string.sort_by_last_updated,
                ),
                onSortTypeChange = onSortTypeChange,
                onSortDescendingChange = onSortDescendingChange,
                modifier = Modifier.padding(start = 0.dp),
                // The glass that used to sit at the top right of the chip strip. This is the ONLY door
                // to this tab's name filter, so it moves rather than disappears.
                searchLabel = stringResource(R.string.search_playlists),
                searchOpen = searchOpen,
                onToggleSearch = onToggleSearch,
                trailing = {
                    // Owner 2026-12-12: the switch first — after a long count it got no room and was not drawn at all.
                    AuraViewTypeToggle(viewType) { viewType = it }
                    AuraCount(
                        pluralStringResource(
                            R.plurals.n_playlist,
                            filteredPlaylists.size + shownExternal.size,
                            filteredPlaylists.size + shownExternal.size,
                        ),
                    )
                },
            )
        }
        item(key = "aura_playlists_auto", contentType = "aura_playlists_auto", span = { GridItemSpan(maxLineSpan) }) {
            if (appleList && viewType == LibraryViewType.LIST) {
                // Owner 2026-12-12 («Lista como Apple Music»): «Nueva lista» first, then the fixed lists, as rows like the lists'.
                val bleed = listColumns == 1
                // With no list at all the empty state below already offers «Crear lista»: not twice.
                val emptyOffersCreate = filteredPlaylists.isEmpty() && shownExternal.isEmpty() && playlistSearchQuery.isBlank()
                val create = onCreatePlaylist != null && !emptyOffersCreate
                // Row 1090: one glass group; each shortcut knows whether it opens or closes it.
                val shown = listOf(create, showLiked, showExported, showExportedVideos)
                val firstShown = shown.indexOf(true)
                val lastShown = shown.lastIndexOf(true)
                fun group(index: Int): AuraShortcutGroup? =
                    if (glassGroups) AuraShortcutGroup(first = index == firstShown, last = index == lastShown) else null
                Column(Modifier.padding(top = if (glassGroups) 10.dp else 6.dp, bottom = if (glassGroups) 12.dp else 6.dp)) {
                    if (create && onCreatePlaylist != null) {
                        AuraPlaylistsShortcutRow(AuraIcons.Plus, stringResource(R.string.create_playlist), bleed, accent = true, group = group(0), onClick = onCreatePlaylist)
                    }
                    if (showLiked) {
                        AuraPlaylistsShortcutRow(AuraIcons.HeartFilled, stringResource(R.string.liked), bleed, group = group(1)) {
                            navController.navigate("auto_playlist/liked")
                        }
                    }
                    if (showExported) {
                        AuraPlaylistsShortcutRow(AuraIcons.Export, stringResource(R.string.action_exported), bleed, group = group(2)) {
                            navController.navigate("auto_playlist/exported")
                        }
                    }
                    if (showExportedVideos) {
                        AuraPlaylistsShortcutRow(AuraIcons.Video, stringResource(R.string.exported_videos_playlist), bleed, group = group(3)) {
                            navController.navigate("auto_playlist/exported_videos")
                        }
                    }
                }
                return@item
            }
            FlowRow(
                maxItemsInEachRow = 2,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
            ) {
                val tile = Modifier.weight(1f)
                if (showLiked) {
                    AuraTile(AuraIcons.HeartFilled, stringResource(R.string.liked),
                        { navController.navigate("auto_playlist/liked") }, tile)
                }
                if (showExported) {
                    AuraTile(AuraIcons.Export, stringResource(R.string.action_exported),
                        { navController.navigate("auto_playlist/exported") }, tile)
                }
                    if (showExportedVideos) {
                        AuraTile(AuraIcons.Video, stringResource(R.string.exported_videos_playlist),
                            { navController.navigate("auto_playlist/exported_videos") }, tile)
                    }
            }
        }
        featured?.let { top ->
            item(key = "aura_playlists_featured", contentType = "aura_playlists_featured", span = { GridItemSpan(maxLineSpan) }) {
                AuraFeaturedPlaylistCard(
                    playlist = top,
                    // It has songs here (that is how it was picked), so it opens and offers its menu as a local list.
                    onClick = {
                        ActionLog.tap(ActionId.LIB_PLAYLIST)
                        navController.navigateOnce("local_playlist/${top.id}")
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.LIB_PLAYLIST_MENU)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show { PlaylistMenu(playlist = top, coroutineScope = coroutineScope, onDismiss = menuState::dismiss) }
                    },
                    modifier = Modifier.padding(bottom = 14.dp).animateItem(),
                )
            }
        }
        // With the big title, no second «Listas de reproducción» under it (Apple Music's list goes straight on).
        if (!appleList) {
            item(key = "aura_playlists_header", contentType = "aura_playlists_header", span = { GridItemSpan(maxLineSpan) }) {
                AuraSectionHeader(
                    title = stringResource(R.string.filter_playlists),
                    modifier = Modifier.padding(start = 0.dp),
                )
            }
        }

        // Esta pestaña no tenía NINGÚN hueco vacío: con la lista vacía dibujaba una cuadrícula en
        // blanco, que es indistinguible de "todavía está sincronizando" — justo el caso que el dueño
        // describió al iniciar sesión ("las listas… sin estar esperando que cargue"). Ahora dice cuál
        // de las dos cosas es. `library_playlist_empty` ya existía en strings.xml sin un solo uso.
        if (filteredPlaylists.isEmpty() && shownExternal.isEmpty()) {
            item(key = "aura_playlists_empty", contentType = "aura_playlists_empty", span = { GridItemSpan(maxLineSpan) }) {
                AuraEmpty(
                    text = if (playlistSearchQuery.isNotBlank()) {
                        stringResource(R.string.no_results_found)
                    } else {
                        librarySectionEmptyText(
                            section = { it.playlists },
                            emptyText = stringResource(R.string.library_playlist_empty),
                        )
                    },
                    modifier = Modifier.animateItem(),
                    // P22A: with no list yet, the next step is the «+» menu's own «Crear lista» dialog.
                    actionLabel = if (playlistSearchQuery.isBlank() && onCreatePlaylist != null) {
                        stringResource(R.string.create_playlist)
                    } else {
                        null
                    },
                    onAction = onCreatePlaylist,
                )
            }
        }

        items(filteredPlaylists.distinctBy { it.id }, key = { it.id }) { playlist ->
            val pinned = auraIsPlaylistPinned(pinnedKeys, playlist)
            AuraLibraryCell(
                viewType = viewType,
                bleed = listColumns == 1,
                group = groupOf(playlist.id),
                title = playlist.playlist.name,
                fullTitle = true,
                subtitle = pluralStringResource(
                    R.plurals.n_song,
                    playlist.songCount,
                    playlist.songCount,
                ),
                thumbnailUrl = playlist.thumbnails.firstOrNull(),
                seed = playlist.id,
                // Owner 2026-12-12 («Portada limpia solo en la lista»): rows show the list's own cover; the grid keeps row 979's frame.
                generated = if (appleList && viewType == LibraryViewType.LIST) null else auraGeneratedCoverFor(playlist.playlist)?.copy(badgeTopStart = pinned),
                // The card must be the cell, or "Pequeño" would re-column the grid and keep drawing
                // 150 dp cards inside 104 dp cells.
                width = gridCellSize,
                badge = if (pinned) {
                    ({ AuraPinnedBadge(circle = false) })
                } else {
                    null
                },
                // Creating, importing, deleting and re-sorting all move cards around this grid while it
                // is on screen. `animateItem` is available on LazyGridItemScope exactly as it is on the
                // list scopes, and the `it.id` key above is what makes it work.
                modifier = Modifier.animateItem(),
                // Routing copied verbatim from `LibraryPlaylistGridItem`: a saved-but-unfetched YouTube
                // playlist opens ONLINE, everything else opens local. Getting this wrong sends a synced
                // playlist to an empty local screen.
                onClick = {
                    ActionLog.tap(ActionId.LIB_PLAYLIST)
                    if (!playlist.playlist.isEditable &&
                        playlist.songCount == 0 &&
                        playlist.playlist.remoteSongCount != 0
                    ) {
                        navController.navigateOnce("online_playlist/${playlist.playlist.browseId}")
                    } else {
                        navController.navigateOnce("local_playlist/${playlist.id}")
                    }
                },
                onLongClick = {
                    ActionLog.tap(ActionId.LIB_PLAYLIST_MENU)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuState.show {
                        if (playlist.playlist.isEditable || playlist.songCount != 0) {
                            PlaylistMenu(
                                playlist = playlist,
                                coroutineScope = coroutineScope,
                                onDismiss = menuState::dismiss,
                            )
                        } else {
                            playlist.playlist.browseId?.let { browseId ->
                                YouTubePlaylistMenu(
                                    playlist = PlaylistItem(
                                        id = browseId,
                                        title = playlist.playlist.name,
                                        author = null,
                                        songCountText = null,
                                        thumbnail = playlist.thumbnails.getOrNull(0) ?: "",
                                        playEndpoint = WatchEndpoint(
                                            playlistId = browseId,
                                            params = playlist.playlist.playEndpointParams,
                                        ),
                                        shuffleEndpoint = WatchEndpoint(
                                            playlistId = browseId,
                                            params = playlist.playlist.shuffleEndpointParams,
                                        ),
                                        radioEndpoint = WatchEndpoint(
                                            playlistId = "RDAMPL$browseId",
                                            params = playlist.playlist.radioEndpointParams,
                                        ),
                                        isEditable = false,
                                    ),
                                    coroutineScope = coroutineScope,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        }
                    }
                },
            )
        }

        items(shownExternal, key = { "aura_saved_external_${it.key}" }) { saved ->
            val key = ArtistLists.parseKey(saved.key) ?: return@items
            val open = {
                ActionLog.tap(ActionId.LIB_EXTERNAL_LIST)
                auraOpenDiscoveryList(navController, key, saved.title, saved.coverUrl)
            }
            AuraLibraryCell(
                viewType = viewType,
                bleed = listColumns == 1,
                group = groupOf("aura_saved_external_${saved.key}"),
                title = saved.title,
                fullTitle = true,
                subtitle = stringResource(
                    if (key.kind == ArtistLists.Kind.SPOTIFY_PLAYLIST) R.string.artist_bio_source_spotify else R.string.album_description_source_apple,
                ),
                thumbnailUrl = saved.coverUrl,
                seed = saved.key,
                width = gridCellSize,
                badge = if (LibraryPin.keyOf(LibraryPinKind.EXTERNAL_LIST, saved.key) in pinnedKeys) {
                    ({ AuraPinnedBadge(circle = false) })
                } else {
                    null
                },
                modifier = Modifier.animateItem(),
                onClick = open,
                // «Quitar de la biblioteca» here too: a list its platform took down never shows its page's «Guardada».
                onLongClick = {
                    ActionLog.tap(ActionId.LIB_PLAYLIST_MENU)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    menuState.show { SavedExternalListMenu(key, saved.title, saved.coverUrl, menuState::dismiss) }
                },
            )
        }
    }
    }
}

/** Row 1090: a row's place in one of the glass groups of Listas' list view («B · Grupos de cristal»). */
internal data class AuraShortcutGroup(val first: Boolean, val last: Boolean)

/** Row 1090: three columns of the grid, four with «Pequeño» (the small cell shrunk by this share). */
internal const val AURA_LIBRARY_DENSE_SMALL = 0.78f

private val AuraGroupArt = 48.dp
private val AuraGroupPadding = 12.dp

/** A row inside a glass group: its segment of the slab, inset rows and a separator from the text on. */
@Composable
private fun Modifier.auraGroupSegment(group: AuraShortcutGroup): Modifier =
    auraGlassSegment(group.first, group.last, dividerInset = AuraGroupPadding + AuraGroupArt + AuraSpacing.RowInner)
        .padding(horizontal = AuraGroupPadding)

@Composable
private fun AuraGroupChevron() {
    Icon(
        imageVector = AuraIcons.ChevronRight,
        contentDescription = null,
        tint = AuraPalette.OnGroundGhost,
        modifier = Modifier.size(18.dp),
    )
}

/** A fixed entry of the Listas list (Nueva lista, Me gusta, Exportadas…): a list row with its glyph where the cover goes. */
@Composable
private fun AuraPlaylistsShortcutRow(
    icon: ImageVector,
    label: String,
    bleed: Boolean,
    accent: Boolean = false,
    group: AuraShortcutGroup? = null,
    onClick: () -> Unit,
) {
    AuraRow(
        title = label,
        onClick = onClick,
        artwork = {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(if (group != null) AuraGroupArt else if (LocalAuraBitChordHome.current) AURA_BITCHORD_ROW_ART else 50.dp)
                    .clip(AuraShapes.Artwork)
                    .background(AuraPalette.SurfaceFill),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = AuraPalette.Teal, modifier = Modifier.size(24.dp))
            }
        },
        highlighted = accent,
        trailing = if (group != null) ({ AuraGroupChevron() }) else null,
        // As the lists' rows (AuraLibraryCell): edge to edge with one column, inside its own cell with two or three (row 875).
        modifier = when {
            group != null -> Modifier.auraGroupSegment(group)
            bleed -> Modifier.auraBleedHorizontal(AuraSpacing.Gutter)
            else -> Modifier
        },
    )
}

/** Row 1090: a list in the second glass group of Listas' list view — cover, name, count and ›; same taps as the cells. */
@Composable
internal fun AuraPlaylistGroupRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    seed: String,
    first: Boolean,
    last: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AuraRow(
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        onLongClick = onLongClick,
        titleMaxLines = Int.MAX_VALUE,
        artwork = { AuraCover(thumbnailUrl = thumbnailUrl, size = AuraGroupArt, seed = seed) },
        trailing = { AuraGroupChevron() },
        modifier = modifier.auraGroupSegment(AuraShortcutGroup(first, last)),
    )
}

/**
 * Row 1090 (owner 2026-12-12, grid «C · Destacada»): «La que más escuchas» — the list's cover over its own cover enlarged and
 * darkened (decoded tiny, so the enlargement is the blur: no blur effect redrawn while the grid scrolls), its name, its count
 * and «Reproducir» (its songs in order, as the list menu's Reproducir; hidden for a guest of Escuchar juntos).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AuraFeaturedPlaylistCard(
    playlist: Playlist,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val listenTogether = iad1tya.echo.music.LocalListenTogetherManager.current
    val isGuest = listenTogether?.isInRoom == true && !listenTogether.isHost
    val scope = rememberCoroutineScope()
    val cover = playlist.thumbnails.firstOrNull()
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraPalette.SurfaceFill)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick, role = Role.Button),
    ) {
        AuraStableCoverImage(
            url = cover,
            contentScale = ContentScale.Crop,
            decodeTo = 24,
            seed = playlist.id,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            Modifier
                .matchParentSize()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.6f)))),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp),
        ) {
            AuraCover(
                thumbnailUrl = cover,
                size = 116.dp,
                seed = playlist.id,
                generated = auraGeneratedCoverFor(playlist.playlist),
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.library_most_played_list).uppercase(),
                    style = AuraType.SectionLabel,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = playlist.playlist.name,
                    style = AuraType.SheetTitle,
                    color = Color.White,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = pluralStringResource(R.plurals.n_song, playlist.songCount, playlist.songCount),
                    style = AuraType.RowSubtitle,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                if (playerConnection != null && !isGuest) {
                    Spacer(Modifier.height(10.dp))
                    val play = stringResource(R.string.play)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable(onClickLabel = play, role = Role.Button) {
                                ActionLog.tap(ActionId.LIB_FEATURED_PLAY)
                                scope.launch {
                                    val songs = database.playlistSongs(playlist.id).first().map { it.song }
                                    if (songs.isNotEmpty()) {
                                        playerConnection.playQueue(
                                            ListQueue(title = playlist.playlist.name, items = songs.map { it.toMediaItem() }),
                                        )
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Icon(imageVector = AuraIcons.Play, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(text = play, style = AuraType.Chip, color = Color.Black, maxLines = 1, overflow = AuraDefaultOverflow)
                    }
                }
            }
        }
    }
}

// ── Sub-filter chips (Me gusta / Biblioteca / Subido / Descargado / Exportado) ─────────────────────

@Composable
private fun <T> AuraSubFilterRow(
    options: List<Pair<T, Int>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(start = auraLibraryGutter(), end = auraLibraryGutter(), top = 8.dp),
    ) {
        options.forEach { (option, labelRes) ->
            AuraChip(
                glass = true,
                text = stringResource(labelRes),
                selected = selected == option,
                onClick = { ActionLog.tap(ActionId.LIB_FILTER_CHIP); onSelect(option) },
            )
        }
    }
}
