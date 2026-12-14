package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.Text
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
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
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.db.entities.LocalItem
import iad1tya.echo.music.db.entities.Artist
import iad1tya.echo.music.db.entities.Playlist
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.viewmodels.LocalFilter
import iad1tya.echo.music.viewmodels.LocalSearchViewModel
import iad1tya.echo.music.viewmodels.OnlineSearchSuggestionViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.flow.drop

/**
 * # The two panels behind the Buscar bar
 *
 * [AuraOnlineSearchSuggestions] replaces `OnlineSearchScreen` and [AuraLocalSearchResults] replaces
 * `LocalSearchScreen`. Both are pure presentation over the SAME view models the classic panels use —
 * the debounce, the link parsing, the explicit/video filtering and the database queries all stay where
 * they already are.
 */

// ── 1. En línea: historial + sugerencias + mejor resultado ─────────────────────────────────────────

/**
 * History (each row deletable), YouTube's own query suggestions, and the "mejor resultado" items.
 *
 * Every control of the classic panel survives:
 *  · tap a row → run that search,
 *  · ✕ on a history row → delete that single entry from the database,
 *  · ↖ on any row → copy it into the field instead of running it,
 *  · tap a result → play / open it, long-press or ⋯ → its full YouTube menu.
 */
@Composable
fun AuraOnlineSearchSuggestions(
    query: String,
    onQueryChange: (TextFieldValue) -> Unit,
    navController: NavController,
    onSearch: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnlineSearchSuggestionViewModel = hiltViewModel(),
) {
    val database = LocalDatabase.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val viewState by viewModel.viewState.collectAsState()

    val lazyListState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { lazyListState.isScrollInProgress }

    // Hide the keyboard on a manual scroll (so the user can see more results), but NOT when the
    // offset shifts because new suggestions streamed in and reflowed the list — `isScrollInProgress`
    // is true only for a real touch-driven drag/fling, never for a content-driven relayout, so this
    // is what stopped the keyboard from disappearing mid-type as debounced results arrived.
    LaunchedEffect(Unit) {
        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
            .drop(1)
            .collect { if (lazyListState.isScrollInProgress) keyboardController?.hide() }
    }

    // The view model owns the debounce; the panel only hands it the current text.
    LaunchedEffect(query) { viewModel.query.value = query }

    // New suggestions must start from the top — otherwise typing leaves the list mid-scroll and
    // history/suggestions appear to "rise from the bottom".
    val resetGate = rememberAuraScrollResetGate()
    LaunchedEffect(query, viewState.copy(suggestionArt = emptyMap())) {
        if (!resetGate.shouldReset(query)) return@LaunchedEffect
        if (!lazyListState.isScrollInProgress) {
            lazyListState.scrollToItem(0)
        }
    }

    val openMenu: (YTItem) -> Unit = { item ->
        menuState.show {
            val dismiss = {
                menuState.dismiss()
                onDismiss()
            }
            when (item) {
                is SongItem -> YouTubeSongMenu(
                    song = item,
                    navController = navController,
                    onDismiss = dismiss,
                )

                is AlbumItem -> YouTubeAlbumMenu(
                    albumItem = item,
                    navController = navController,
                    onDismiss = dismiss,
                )

                is ArtistItem -> YouTubeArtistMenu(artist = item, onDismiss = dismiss)

                is PlaylistItem -> YouTubePlaylistMenu(
                    playlist = item,
                    coroutineScope = scope,
                    onDismiss = dismiss,
                )
            }
        }
    }

    // WIDE WINDOW (owner 2026-10-20, unfolded Z Fold): the top results get the same master-detail as the results route —
    // bigger rows with a type pill, and tapping one shows its hero + its menu in the OTHER half instead of opening a
    // floating menu or leaving the panel. Decided on the room this panel really has, so a folded phone, a phone on its
    // side and a panel squeezed by the split player keep today's single column.
    BoxWithConstraints(modifier.fillMaxSize()) {
    val split = auraSearchSplitFits(maxWidth.value, maxHeight.value)
    // Back from a result opened in full screen: the detail that was open comes back with it (the id is in the saved state).
    var pickedYtId by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember {
        mutableStateOf<AuraSearchPick?>(
            pickedYtId?.let { id -> auraYtResultById(id, sequenceOf(viewState.items)) }?.let { AuraSearchPick.Yt(it) },
        )
    }
    SideEffect { pickedYtId = (picked as? AuraSearchPick.Yt)?.item?.id }
    val detailBottom = LocalPlayerAwareWindowInsets.current
        .only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 12.dp
    val list: @Composable () -> Unit = {
    LazyColumn(
        state = lazyListState,
        contentPadding = LocalPlayerAwareWindowInsets.current
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            .asPaddingValues(),
        // Never steal focus from the search field while suggestions recompose mid-type.
        modifier = Modifier
            .fillMaxSize()
            .focusProperties { canFocus = false },
    ) {
        if (viewState.history.isNotEmpty()) {
            item(key = "aura_history_header", contentType = "aura_history_header") {
                AuraSearchHistoryHeader(onClearAll = { database.query { clearSearchHistory() } })
            }
        }

        itemsIndexed(viewState.history, key = { _, h -> "aura_history_${h.query}" }) { index, history ->
            AuraQueryRow(
                query = history.query,
                fromHistory = true,
                first = index == 0,
                last = index == viewState.history.lastIndex,
                onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY); onSearch(history.query) },
                onDelete = { ActionLog.tap(ActionId.SEARCH_HISTORY_REMOVE); database.query { delete(history) } },
                onFillTextField = {
                    ActionLog.tap(ActionId.SEARCH_HISTORY_FILL)
                    onQueryChange(
                        TextFieldValue(history.query, TextRange(history.query.length)),
                    )
                },
                modifier = Modifier,
            )
        }

        if (viewState.suggestions.isNotEmpty()) {
            item(key = "aura_suggestions_header", contentType = "aura_suggestions_header") {
                AuraSectionHeader(
                    title = stringResource(R.string.suggestions),
                    modifier = Modifier,
                )
            }
        }

        itemsIndexed(viewState.suggestions, key = { _, q -> "aura_suggestion_$q" }) { index, suggestion ->
            AuraQueryRow(
                query = suggestion,
                fromHistory = false,
                first = index == 0,
                last = index == viewState.suggestions.lastIndex,
                onClick = { ActionLog.tap(ActionId.SEARCH_SUGGESTION); onSearch(suggestion) },
                onDelete = null,
                onFillTextField = {
                    ActionLog.tap(ActionId.SEARCH_SUGGESTION_FILL)
                    onQueryChange(TextFieldValue(suggestion, TextRange(suggestion.length)))
                },
                modifier = Modifier,
                art = viewState.suggestionArt[suggestion],
            )
        }

        if (viewState.items.isNotEmpty()) {
            item(key = "aura_top_result_header", contentType = "aura_top_result_header") {
                AuraSectionHeader(
                    title = stringResource(
                        if (viewState.isFromLink) R.string.parsed_from_link else R.string.top_result
                    ),
                    accent = AuraPalette.Teal,
                    modifier = Modifier,
                )
            }
        }

        items(viewState.items, key = { "aura_item_${it.id}" }) { item ->
            if (split) {
                AuraYtWideRow(
                    item = item,
                    selected = picked.isYt(item),
                    isActive = when (item) {
                        is SongItem -> mediaMetadata?.id == item.id
                        is AlbumItem -> mediaMetadata?.album?.id == item.id
                        else -> false
                    },
                    isPlaying = isPlaying,
                    onClick = { ActionLog.tap(ActionId.SEARCH_ITEM_PICK); picked = AuraSearchPick.Yt(item) },
                    onLongClick = {
                        ActionLog.tap(ActionId.SEARCH_SUGGESTION_ITEM_LONG)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        picked = AuraSearchPick.Yt(item)
                    },
                    modifier = Modifier.padding(horizontal = AuraSpacing.Gutter - 8.dp),
                )
            } else AuraYtItemRow(
                item = item,
                isActive = when (item) {
                    is SongItem -> mediaMetadata?.id == item.id
                    is AlbumItem -> mediaMetadata?.album?.id == item.id
                    else -> false
                },
                isPlaying = isPlaying,
                onClick = {
                    ActionLog.tap(ActionId.SEARCH_ITEM)
                    when (item) {
                        is SongItem -> if (item.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playerConnection.playQueue(
                                YouTubeQueue.radio(item.toMediaMetadata()),
                            )
                            onDismiss()
                        }

                        is AlbumItem -> {
                            navController.navigateOnce("album/${item.id}")
                            onDismiss()
                        }

                        is ArtistItem -> {
                            navController.navigateOnce("artist/${item.id}")
                            onDismiss()
                        }

                        is PlaylistItem -> {
                            navController.navigateOnce("online_playlist/${item.id}")
                            onDismiss()
                        }
                    }
                },
                onLongClick = {
                    ActionLog.tap(ActionId.SEARCH_SUGGESTION_ITEM_MENU)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    openMenu(item)
                },
                onMenuClick = { openMenu(item) },
                modifier = Modifier,
            )
        }

        item(key = "aura_suggestions_bottom_spacer", contentType = "aura_suggestions_bottom_spacer") {
            Spacer(Modifier.height(24.dp))
        }
    }
    }
    if (split) {
        AuraSearchSplit(
            detailWidth = auraSearchDetailWidth(maxWidth),
            bottomPadding = detailBottom,
            list = list,
            detail = {
                AuraSearchDetailCard {
                    AuraSearchDetailPane(
                        pick = picked,
                        navController = navController,
                        afterNavigate = onDismiss,
                    )
                }
            },
        )
    } else {
        list()
    }
    }
}

/**
 * One suggestion row: a leading history/search glyph, the query, and the two trailing affordances the
 * classic `SuggestionItem` has — delete (history only) and "copy into the field".
 */
@Composable
internal fun AuraQueryRow(
    query: String,
    fromHistory: Boolean,
    onClick: () -> Unit,
    onDelete: (() -> Unit)?,
    onFillTextField: () -> Unit,
    modifier: Modifier = Modifier,
    first: Boolean = true,
    last: Boolean = true,
    art: YTItem? = null,
    /** Row 1110 (Buscar «C · Dial» on the phone): the history rows as one solid group, as the other groups of the dial. */
    grouped: Boolean = false,
) {
    // Fila 498 (dueño 2026-10-21: «el historial de Buscar con el estilo de las opciones del menú ⋯»): las filas del historial
    // (y las sugerencias) son una losa de cristal continua — el mismo material, el texto grande y los separadores finos del
    // menú ⋯ — en vez de filas sueltas sobre el fondo. Los gestos son los de siempre: tocar busca, ✕ borra, ↖ copia al campo.
    // Dueño 2026-12-12 («hay mucho cristal», historial incluido): dentro de Buscar con el diseño nuevo, la misma forma en sólido.
    val searchSolid = LocalAuraSearchSolid.current
    AuraGlassRow(
        title = query,
        onClick = onClick,
        icon = if (fromHistory) R.drawable.history else R.drawable.search,
        iconTint = AuraPalette.OnGroundMuted,
        leading = if (fromHistory) null else { { AuraSuggestionArt(art) } },
        modifier = modifier
            .padding(horizontal = AuraSpacing.Gutter)
            .then(
                if (grouped) {
                    Modifier.auraSearchSolidSegment(first = first, last = last, dividerInset = 56.dp)
                } else if (fromHistory && searchSolid) {
                    Modifier
                        .padding(bottom = 6.dp)
                        .clip(AuraShapes.Card)
                        .background(AuraSearchSolidFill)
                } else if (fromHistory && auraBitChordGlass()) {
                    Modifier
                        .padding(bottom = 6.dp)
                        .clip(AuraShapes.Card)
                        .auraTopControlGlass(AuraShapes.Card)
                } else if (searchSolid) {
                    Modifier.auraSearchSolidSegment(first = first, last = last, dividerInset = 32.dp + AuraSuggestionArtSize)
                } else {
                    Modifier.auraGlassSegment(first = first, last = last, dividerInset = if (fromHistory) 56.dp else 32.dp + AuraSuggestionArtSize)
                },
            ),
        trailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (onDelete != null) {
                    AuraIconButton(
                        // The render's close glyph is a "+" turned 45°.
                        icon = AuraIcons.Plus,
                        contentDescription = stringResource(R.string.search_history_remove),
                        onClick = onDelete,
                        size = 15.dp,
                        tint = AuraPalette.OnGroundMuted,
                        modifier = Modifier.graphicsLayer { rotationZ = 45f },
                    )
                }
                AuraIconButton(
                    // A chevron turned 135° anticlockwise points up-and-left: the classic "↖".
                    icon = AuraIcons.ChevronRight,
                    contentDescription = stringResource(R.string.search_use_suggestion),
                    onClick = onFillTextField,
                    size = 16.dp,
                    tint = AuraPalette.OnGroundMuted,
                    modifier = Modifier.graphicsLayer { rotationZ = -135f },
                )
            }
        },
    )
}

private val AuraSuggestionArtSize = 38.dp

/** What a suggestion row leads with: the cover of what its text names once known, the search glyph until then. */
@Composable
private fun AuraSuggestionArt(art: YTItem?) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(AuraSuggestionArtSize)) {
        if (art != null) {
            AuraCover(
                thumbnailUrl = art.thumbnail,
                size = AuraSuggestionArtSize,
                seed = art.id,
                shape = auraTypeVisual(art).shape,
                decodeTo = 128,
            )
        } else {
            Icon(
                painter = painterResource(R.drawable.search),
                contentDescription = null,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

/** A YouTube search result as an Aura row: typed thumb (circle / 16:9 / release), title, subtitle. */
@Composable
internal fun AuraYtItemRow(
    item: YTItem,
    isActive: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1110: the row inside a Buscar «C · Dial» plate keeps its content [AuraSearchPlateInset] from the plate's edge. */
    inset: Dp = AuraSpacing.Gutter,
) {
    val database = LocalDatabase.current
    val songFlow = remember(item.id) {
        if (item is SongItem) database.song(item.id) else flowOf(null)
    }
    val dbSong by songFlow.collectAsState(initial = null)
    val alreadyPlayed = item is SongItem && (dbSong?.song?.totalPlayTime ?: 0L) > 0L
    val visual = auraTypeVisual(item)

    AuraSongRow(
        title = item.title,
        subtitle = auraSearchYtSubtitle(item),
        thumbnailUrl = iad1tya.echo.music.utils.rememberSearchArtistPhoto(item),
        seed = item.id,
        isActive = isActive,
        isPlaying = isPlaying,
        explicit = item.explicit,
        playedInShuffle = alreadyPlayed,
        artworkShape = visual.shape,
        artworkRatio = visual.ratio,
        artworkSize = visual.rowWidth,
        typeChip = visual.label.takeIf {
            visual.kind != AuraContentKind.Song && visual.kind != AuraContentKind.Album && visual.kind != AuraContentKind.Playlist
        },
        generated = (item as? PlaylistItem)?.let { auraGeneratedCoverFor(it) },
        listArt = item is PlaylistItem,
        onClick = onClick,
        onLongClick = onLongClick,
        onMenuClick = onMenuClick,
        menuContentDescription = item.title,
        modifier = modifier.padding(horizontal = inset),
    )
}

/** Owner-facing type label: canción / vídeo / álbum / EP / Single / playlist / artista. */
internal fun auraYtTypeLabel(item: YTItem): String = auraTypeLabel(auraContentKind(item))

internal fun auraLooksLikeEp(item: AlbumItem): Boolean {
    val t = item.title.trim()
    val d = item.description.orEmpty()
    return t.contains(Regex("""(?i)(^|[^\w])EP([^\w]|$)""")) ||
        t.endsWith(" - EP", ignoreCase = true) ||
        d.contains(Regex("""(?i)\bEP\b"""))
}

/** The subtitle the classic `YouTubeListItem` builds for each result type, plus a type prefix. */
@Composable
internal fun auraSearchYtSubtitle(item: YTItem): String? {
    val type = auraYtTypeLabel(item)
    val detail = when (item) {
        is SongItem -> item.artists.joinToString { it.name }.takeIf { it.isNotBlank() }

        is AlbumItem -> listOfNotNull(
            item.artists?.joinToString { it.name }?.takeIf { it.isNotBlank() },
            item.year?.toString(),
        ).joinToString(" · ").takeIf { it.isNotBlank() }

        // Row 997: «Artista · 489 M oyentes mensuales»; «Artista» alone when there are none.
        is ArtistItem -> iad1tya.echo.music.utils.rememberArtistMonthlyListeners(item)

        is PlaylistItem -> listOfNotNull(
            item.author?.name,
            item.songCountText,
        ).joinToString(" · ").takeIf { it.isNotBlank() }

        else -> null
    }
    return when {
        type.isBlank() -> detail
        detail.isNullOrBlank() -> type
        else -> "$type · $detail"
    }
}

// ── 2. Biblioteca: resultados locales ──────────────────────────────────────────────────────────────

/**
 * The library panel: the five filter chips, then live database results. Same `LocalSearchViewModel`,
 * same three-per-section preview under "Todo", same `queue_searched_songs` queue title, and the same
 * section rows that jump straight to a single filter.
 */
@Composable
fun AuraLocalSearchResults(
    query: String,
    navController: NavController,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    isFromCache: Boolean = false,
    /**
     * Wide window, the caller owns the detail half (the player's quick search keeps its card split itself): the rows are
     * the big ones with a type pill, and a tap hands the result to [onPick] instead of opening a floating menu / leaving.
     * Null = this panel decides on the room it has and, if it fits, draws its own results + detail side by side.
     */
    onPick: ((AuraSearchPick) -> Unit)? = null,
    /** With [onPick]: use the big rows (the caller already knows the window is wide). */
    wideRows: Boolean = false,
    /** With [onPick]: key of the result whose detail is open ([AuraSearchPick.key]), to highlight its row. */
    selectedKey: String? = null,
    viewModel: LocalSearchViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return

    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val searchFilter by viewModel.filter.collectAsState()
    val result by viewModel.result.collectAsState()

    val lazyListState = rememberLazyListState()
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { lazyListState.isScrollInProgress }

    // See AuraOnlineSearchSuggestions above for why this is gated on isScrollInProgress: without it,
    // a content-driven reflow (local results arriving as the user types) could hide the keyboard too.
    LaunchedEffect(Unit) {
        snapshotFlow { lazyListState.firstVisibleItemScrollOffset }
            .drop(1)
            .collect { if (lazyListState.isScrollInProgress) keyboardController?.hide() }
    }

    LaunchedEffect(query) { viewModel.query.value = query }

    // WIDE WINDOW (owner 2026-10-20): same master-detail as the online panel — see AuraOnlineSearchSuggestions.
    BoxWithConstraints(modifier.fillMaxSize()) {
    val ownSplit = onPick == null && auraSearchSplitFits(maxWidth.value, maxHeight.value)
    val wideList = ownSplit || (onPick != null && wideRows)
    // Back from a result opened in full screen: the detail that was open comes back with it (the id is in the saved state).
    var pickedLocalId by rememberSaveable { mutableStateOf<String?>(null) }
    var picked by remember {
        mutableStateOf<AuraSearchPick?>(
            pickedLocalId?.let { id -> result.map.values.firstNotNullOfOrNull { list -> list.firstOrNull { it.id == id } } }
                ?.let { AuraSearchPick.Local(it) },
        )
    }
    SideEffect { pickedLocalId = (picked as? AuraSearchPick.Local)?.item?.id }
    val openKey = if (onPick != null) selectedKey else picked?.key
    val pickLocal: (LocalItem) -> Unit = { local ->
        val p = AuraSearchPick.Local(local)
        if (onPick != null) {
            onPick(p)
        } else {
            picked = p
        }
    }
    val playSearchedSong: (Song) -> Unit = { song ->
        val songs = result.map
            .getOrDefault(LocalFilter.SONG, emptyList())
            .filterIsInstance<Song>()
            .map { it.toMediaItem() }
        val index = songs.indexOfFirst { it.mediaId == song.id }
        playerConnection.playQueue(
            if (index >= 0) {
                ListQueue(title = context.getString(R.string.queue_searched_songs), items = songs, startIndex = index)
            } else {
                ListQueue(title = context.getString(R.string.queue_searched_songs), items = listOf(song.toMediaItem()))
            },
        )
    }
    val detailBottom = LocalPlayerAwareWindowInsets.current
        .only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding() + 12.dp
    val list: @Composable () -> Unit = {
    LazyColumn(
        state = lazyListState,
        contentPadding = LocalPlayerAwareWindowInsets.current
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            .asPaddingValues(),
        modifier = Modifier
            .fillMaxSize()
            .focusProperties { canFocus = false },
    ) {
        item(key = "aura_local_filters", contentType = "aura_local_filters") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AuraSpacing.Gutter, vertical = 2.dp),
            ) {
                auraLocalFilters().forEach { (filter, labelRes) ->
                    AuraChip(
                        text = stringResource(labelRes),
                        selected = searchFilter == filter,
                        onClick = { ActionLog.tap(ActionId.SEARCH_LOCAL_FILTER); viewModel.filter.value = filter },
                    )
                }
            }
        }

        result.map.forEach { (filter, items) ->
            if (result.filter == LocalFilter.ALL) {
                item(key = "aura_local_section_${filter.name}", contentType = "aura_local_section") {
                    AuraSectionHeader(
                        title = stringResource(auraLocalFilterLabel(filter)),
                        onClick = { ActionLog.tap(ActionId.SEARCH_LOCAL_SECTION); viewModel.filter.value = filter },
                        modifier = Modifier,
                    )
                }
            }

            items(
                items = items.distinctBy { it.id },
                key = { "aura_local_${filter.name}_${it.id}" },
            ) { item ->
                if (wideList) {
                    val wideRow: @Composable () -> Unit = {
                        AuraSearchWideRow(
                            entry = auraLocalSearchEntry(item),
                            selected = openKey == "local:${item.id}",
                            isActive = when (item) {
                                is Song -> item.id == mediaMetadata?.id
                                is Album -> item.id == mediaMetadata?.album?.id
                                else -> false
                            },
                            isPlaying = isPlaying,
                            onClick = { ActionLog.tap(ActionId.SEARCH_LOCAL_ITEM); pickLocal(item) },
                            onLongClick = {
                                ActionLog.tap(ActionId.SEARCH_LOCAL_ITEM_LONG)
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                pickLocal(item)
                            },
                            modifier = Modifier.padding(horizontal = AuraSpacing.Gutter - 8.dp),
                        )
                    }
                    // The swipe-to-queue gesture of the phone row survives on library songs.
                    if (item is Song) {
                        AuraSwipeSongBox(mediaItem = item.toMediaItem()) { wideRow() }
                    } else {
                        wideRow()
                    }
                } else when (item) {
                    is Song -> AuraSongRow(
                        title = item.song.title,
                        subtitle = item.artists.joinToString { it.name },
                        thumbnailUrl = item.song.thumbnailUrl,
                        seed = item.id,
                        isActive = item.id == mediaMetadata?.id,
                        isPlaying = isPlaying,
                        liked = item.song.liked,
                        explicit = item.song.explicit,
                        inLibrary = item.song.inLibrary != null,
                        downloadId = item.id,
                        format = item.format,
                        swipeMediaItem = item.toMediaItem(),
                        onClick = {
                            ActionLog.tap(ActionId.SEARCH_LOCAL_SONG)
                            if (item.id == mediaMetadata?.id) {
                                playerConnection.togglePlayPause()
                            } else {
                                val songs = result.map
                                    .getOrDefault(LocalFilter.SONG, emptyList())
                                    .filterIsInstance<Song>()
                                    .map { it.toMediaItem() }
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = context.getString(R.string.queue_searched_songs),
                                        items = songs,
                                        startIndex = songs.indexOfFirst { it.mediaId == item.id },
                                    ),
                                )
                            }
                        },
                        onLongClick = {
                            ActionLog.tap(ActionId.SEARCH_LOCAL_SONG_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                SongMenu(
                                    originalSong = item,
                                    navController = navController,
                                    onDismiss = {
                                        onDismiss()
                                        menuState.dismiss()
                                    },
                                    isFromCache = isFromCache,
                                )
                            }
                        },
                        onMenuClick = {
                            menuState.show {
                                SongMenu(
                                    originalSong = item,
                                    navController = navController,
                                    onDismiss = {
                                        onDismiss()
                                        menuState.dismiss()
                                    },
                                    isFromCache = isFromCache,
                                )
                            }
                        },
                        modifier = Modifier
                            
                            .padding(horizontal = AuraSpacing.Gutter),
                    )

                    is Album -> {
                        val visual = auraTypeVisual(AuraContentKind.Album)
                        AuraSongRow(
                        title = item.album.title,
                        subtitle = "${visual.label} · ${item.artists.joinToString { it.name }}",
                        thumbnailUrl = item.album.thumbnailUrl,
                        seed = item.id,
                        isActive = item.id == mediaMetadata?.album?.id,
                        isPlaying = isPlaying,
                        artworkShape = visual.shape,
                        artworkSize = visual.rowWidth,
                        typeChip = visual.label,
                        onClick = {
                            ActionLog.tap(ActionId.SEARCH_LOCAL_ALBUM)
                            onDismiss()
                            navController.navigateOnce("album/${item.id}")
                        },
                        modifier = Modifier
                            
                            .padding(horizontal = AuraSpacing.Gutter),
                    )
                    }

                    is Artist -> {
                        val visual = auraTypeVisual(AuraContentKind.Artist)
                        AuraSongRow(
                        title = item.artist.name,
                        subtitle = pluralStringResource(
                            R.plurals.n_song,
                            item.songCount,
                            item.songCount,
                        ),
                        thumbnailUrl = iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist),
                        seed = item.id,
                        artworkShape = visual.shape,
                        artworkSize = visual.rowWidth,
                        typeChip = visual.label,
                        onClick = {
                            ActionLog.tap(ActionId.SEARCH_LOCAL_ARTIST)
                            onDismiss()
                            navController.navigateOnce("artist/${item.id}")
                        },
                        modifier = Modifier
                            
                            .padding(horizontal = AuraSpacing.Gutter),
                    )
                    }

                    is Playlist -> {
                        val visual = auraTypeVisual(AuraContentKind.Playlist)
                        AuraSongRow(
                        title = item.playlist.name,
                        subtitle = "${visual.label} · " + pluralStringResource(
                            R.plurals.n_song,
                            item.songCount,
                            item.songCount,
                        ),
                        thumbnailUrl = item.thumbnails.firstOrNull(),
                        seed = item.id,
                        artworkShape = visual.shape,
                        artworkSize = visual.rowWidth,
                        generated = auraGeneratedCoverFor(item.playlist),
                        listArt = item.playlist.thumbnailUrl != null,
                        onClick = {
                            ActionLog.tap(ActionId.SEARCH_LOCAL_PLAYLIST)
                            onDismiss()
                            navController.navigateOnce("local_playlist/${item.id}")
                        },
                        modifier = Modifier
                            
                            .padding(horizontal = AuraSpacing.Gutter),
                    )
                    }

                    else -> Unit
                }
            }
        }

        if (result.query.isNotEmpty() && result.map.isEmpty()) {
            item(key = "aura_local_no_result", contentType = "aura_local_no_result") {
                AuraEmpty(text = stringResource(R.string.no_results_found))
            }
        }

        item(key = "aura_local_bottom_spacer", contentType = "aura_local_bottom_spacer") {
            Spacer(Modifier.height(24.dp))
        }
    }
    }
    if (ownSplit) {
        AuraSearchSplit(
            detailWidth = auraSearchDetailWidth(maxWidth),
            bottomPadding = detailBottom,
            list = list,
            detail = {
                AuraSearchDetailCard {
                    AuraSearchDetailPane(
                        pick = picked,
                        navController = navController,
                        afterNavigate = onDismiss,
                        playLocalSong = playSearchedSong,
                    )
                }
            },
        )
    } else {
        list()
    }
    }
}

/** The five library filters, in the classic order. */
private fun auraLocalFilters(): List<Pair<LocalFilter, Int>> = listOf(
    LocalFilter.ALL to R.string.filter_all,
    LocalFilter.SONG to R.string.filter_songs,
    LocalFilter.ALBUM to R.string.filter_albums,
    LocalFilter.ARTIST to R.string.filter_artists,
    LocalFilter.PLAYLIST to R.string.filter_playlists,
)

private fun auraLocalFilterLabel(filter: LocalFilter): Int = when (filter) {
    LocalFilter.SONG -> R.string.filter_songs
    LocalFilter.ALBUM -> R.string.filter_albums
    LocalFilter.ARTIST -> R.string.filter_artists
    LocalFilter.PLAYLIST -> R.string.filter_playlists
    LocalFilter.ALL -> R.string.filter_all
}

/**
 * The «Historial de búsquedas» header with a «Borrar todo» on its right (owner 2026-10-18: *«el historial de la búsqueda
 * quiero que también se pueda borrar, tanto del reproductor como de la búsqueda en general»*). Each row already had its ✕;
 * the whole list had no way out short of Ajustes ▸ Privacidad. Asks first, with the same words the Privacidad screen uses.
 */
@Composable
internal fun AuraSearchHistoryHeader(
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    /** Row 1110 (Buscar «C · Dial» on the phone): «RECIENTES» in small capitals with «Borrar todo», as the dial's other groups. */
    grouped: Boolean = false,
) {
    var confirm by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (confirm) {
        AuraClearSearchHistoryDialog(
            onDismiss = { confirm = false },
            onConfirm = {
                confirm = false
                onClearAll()
            },
        )
    }
    if (grouped) {
        AuraSearchGroupLabel(
            text = stringResource(R.string.search_recent_title),
            modifier = modifier.padding(horizontal = AuraSpacing.Gutter),
            actionLabel = stringResource(R.string.search_history_clear_all),
            onAction = { ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR_ASK); confirm = true },
        )
        return
    }
    androidx.compose.foundation.layout.Row(
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        AuraSectionHeader(title = stringResource(R.string.search_history), modifier = Modifier.weight(1f))
        androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR_ASK); confirm = true }) {
            androidx.compose.material3.Text(
                text = stringResource(R.string.search_history_clear_all),
                style = AuraType.RowSubtitle,
                color = AuraPalette.Teal,
            )
        }
    }
}

/** «Borrar todo»'s confirmation, with the words of Ajustes ▸ Privacidad: the history header and the recent-search chips ask the same. */
@Composable
private fun AuraClearSearchHistoryDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    iad1tya.echo.music.ui.component.DefaultDialog(
        forceWindow = true,
        onDismiss = onDismiss,
        content = {
            androidx.compose.material3.Text(
                text = stringResource(R.string.clear_search_history_confirm),
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
        },
        buttons = {
            androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR_CANCEL); onDismiss() }) {
                androidx.compose.material3.Text(text = stringResource(android.R.string.cancel))
            }
            androidx.compose.material3.TextButton(
                onClick = {
                    ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR)
                    onConfirm()
                },
            ) {
                androidx.compose.material3.Text(text = stringResource(android.R.string.ok))
            }
        },
    )
}

/**
 * Row 976 follow-up (owner 2026-12-06: «que se vea el contenido que está debajo de la barra siempre y cuando el historial de la
 * búsqueda no lo supere, o haz que el historial se adapte mejor para que cuando uno busque el usuario sepa que allí hay más cosas»):
 * with the field empty, the search history as ONE horizontal row of chips, newest first (the same list the old empty panel showed),
 * between the bar and the tabs. The row runs to the screen edge, so the last chip is cut there and tells that more scrolls in.
 * Tap = run that search; long press = «Quitar del historial» or «Borrar todo» (asking first, as the history header does).
 */
@Composable
internal fun AuraRecentSearchesStrip(
    visible: Boolean,
    viewModel: OnlineSearchSuggestionViewModel,
    onSearch: (String) -> Unit,
    /** Row 1110 (Buscar «C · Dial» on the phone): the history is the «RECIENTES» group of the content ([AuraRecentSearchesGroup]). */
    inContent: Boolean = false,
) {
    if (inContent) return
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val viewState by viewModel.viewState.collectAsState()
    val history = viewState.history
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) {
        AuraClearSearchHistoryDialog(
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                database.query { clearSearchHistory() }
            },
        )
    }
    AnimatedVisibility(
        visible = visible && history.isNotEmpty(),
        enter = expandVertically(animationSpec = AuraMotion.intSize) + fadeIn(animationSpec = AuraMotion.float),
        exit = shrinkVertically(animationSpec = AuraMotion.intSize) + fadeOut(animationSpec = AuraMotion.float),
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            // Never steal the focus from the search field (the keyboard stays up while the row scrolls).
            modifier = Modifier
                .fillMaxWidth()
                .focusProperties { canFocus = false },
        ) {
            items(history, key = { "aura_recent_search_${it.query}" }, contentType = { "aura_recent_search" }) { entry ->
                AuraRecentSearchChip(
                    text = entry.query,
                    onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY); onSearch(entry.query) },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            AuraRecentSearchMenu(
                                query = entry.query,
                                onRemove = {
                                    ActionLog.tap(ActionId.SEARCH_HISTORY_REMOVE)
                                    menuState.dismiss()
                                    database.query { delete(entry) }
                                },
                                onClearAll = {
                                    ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR_ASK)
                                    menuState.dismiss()
                                    confirmClear = true
                                },
                            )
                        }
                    },
                )
            }
        }
    }
}

/** One recent search: the history glyph and the query on one line. Crystal when the new design is on; solid inside Buscar. */
@Composable
private fun AuraRecentSearchChip(text: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    // Dueño 2026-12-12 («hay mucho cristal», historial incluido).
    val searchSolid = LocalAuraSearchSolid.current
    val crystal = auraBitChordGlass() && !searchSolid
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .widthIn(max = 220.dp)
            .clip(AuraShapes.Pill)
            .then(
                if (crystal) {
                    Modifier.auraTopControlGlass(AuraShapes.Pill)
                } else {
                    Modifier.background(if (searchSolid) AuraSearchSolidFill else Color.White.copy(alpha = 0.08f))
                },
            )
            .combinedClickable(
                onClickLabel = text,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 9.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.history),
            contentDescription = null,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = text,
            style = AuraType.Chip.copy(fontWeight = FontWeight.Normal),
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
        )
    }
}

/** How many recent searches the «RECIENTES» group shows before «Ver las N búsquedas». */
private const val AURA_RECENT_GROUP_ROWS = 3

/**
 * Row 1110 (owner 2026-12-12, Buscar «C · Dial» on the phone): the recent searches of [AuraRecentSearchesStrip] as ONE solid
 * group under «RECIENTES» with «Borrar todo» (asking first), the newest three as rows with ✕ and «Ver las N búsquedas ›» for
 * the rest. Tap = run that search; long press = the chips' menu («Quitar del historial» / «Borrar todo»).
 */
@Composable
internal fun AuraRecentSearchesGroup(
    viewModel: OnlineSearchSuggestionViewModel,
    onSearch: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val viewState by viewModel.viewState.collectAsState()
    val history = viewState.history
    var confirmClear by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (confirmClear) {
        AuraClearSearchHistoryDialog(
            onDismiss = { confirmClear = false },
            onConfirm = {
                confirmClear = false
                database.query { clearSearchHistory() }
            },
        )
    }
    if (history.isEmpty()) return
    val more = history.size > AURA_RECENT_GROUP_ROWS
    val shown = if (expanded) history else history.take(AURA_RECENT_GROUP_ROWS)
    Column(modifier.fillMaxWidth()) {
        AuraSearchGroupLabel(
            text = stringResource(R.string.search_recent_title),
            actionLabel = stringResource(R.string.search_history_clear_all),
            onAction = { ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR_ASK); confirmClear = true },
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(AuraGlassCorner))
                .background(AuraSearchSolidFill),
        ) {
            shown.forEachIndexed { index, entry ->
                if (index > 0) AuraGlassDivider(inset = 46.dp)
                AuraRecentSearchRow(
                    text = entry.query,
                    onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY); onSearch(entry.query) },
                    onRemove = { ActionLog.tap(ActionId.SEARCH_HISTORY_REMOVE); database.query { delete(entry) } },
                    onLongClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        menuState.show {
                            AuraRecentSearchMenu(
                                query = entry.query,
                                onRemove = {
                                    ActionLog.tap(ActionId.SEARCH_HISTORY_REMOVE)
                                    menuState.dismiss()
                                    database.query { delete(entry) }
                                },
                                onClearAll = {
                                    ActionLog.tap(ActionId.SEARCH_HISTORY_CLEAR_ASK)
                                    menuState.dismiss()
                                    confirmClear = true
                                },
                            )
                        }
                    },
                )
            }
            if (more) {
                val label = if (expanded) {
                    stringResource(R.string.search_history_show_less)
                } else {
                    stringResource(R.string.search_history_show_all, history.size)
                }
                AuraGlassDivider(inset = 14.dp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .auraClickableInternal(
                            onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY_EXPAND); expanded = !expanded },
                            contentDescription = label,
                        )
                        .heightIn(min = AuraSpacing.MinTouchTarget)
                        .padding(horizontal = 14.dp),
                ) {
                    Text(
                        text = label,
                        style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                        color = AuraPalette.Teal,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(
                        imageVector = AuraIcons.ChevronRight,
                        contentDescription = null,
                        tint = AuraPalette.Teal,
                        modifier = Modifier
                            .size(16.dp)
                            .graphicsLayer { rotationZ = if (expanded) -90f else 0f },
                    )
                }
            }
        }
    }
}

/** One row of the «RECIENTES» group: the history glyph, the query on one line and its ✕. */
@Composable
private fun AuraRecentSearchRow(text: String, onClick: () -> Unit, onLongClick: () -> Unit, onRemove: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClickLabel = text,
                role = Role.Button,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .heightIn(min = AuraSpacing.MinTouchTarget)
            .padding(start = 14.dp, end = 2.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.history),
            contentDescription = null,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(
            text = text,
            style = AuraType.RowTitle.copy(fontWeight = FontWeight.Normal),
            color = AuraPalette.OnGround,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.weight(1f),
        )
        AuraIconButton(
            // The render's close glyph is a "+" turned 45°, as the history row's ✕.
            icon = AuraIcons.Plus,
            contentDescription = stringResource(R.string.search_history_remove),
            onClick = onRemove,
            size = 15.dp,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.graphicsLayer { rotationZ = 45f },
        )
    }
}

/** The long-press menu of a recent search: remove it, or clear the whole history. */
@Composable
private fun AuraRecentSearchMenu(query: String, onRemove: () -> Unit, onClearAll: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = AuraSpacing.Gutter)) {
        Text(
            text = query,
            style = AuraType.RowTitle,
            color = AuraPalette.OnGround,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(vertical = 8.dp),
        )
        AuraGlassSlab {
            AuraGlassRow(
                title = stringResource(R.string.search_history_remove),
                onClick = onRemove,
                icon = R.drawable.delete,
            )
            AuraGlassDivider(inset = 56.dp)
            AuraGlassRow(
                title = stringResource(R.string.search_history_clear_all),
                onClick = onClearAll,
                icon = R.drawable.clear_all,
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * The suggestions' slab in Buscar with the new design (owner 2026-12-12, «hay mucho cristal»): the shape and separators of
 * [auraGlassSegment] — rounded only at the ends of the run — filled solid, without the glass hairline.
 */
@Composable
internal fun Modifier.auraSearchSolidSegment(first: Boolean, last: Boolean, dividerInset: Dp): Modifier {
    val divider = AuraPalette.Divider
    val corners = RoundedCornerShape(
        topStart = if (first) AuraGlassCorner else 0.dp,
        topEnd = if (first) AuraGlassCorner else 0.dp,
        bottomStart = if (last) AuraGlassCorner else 0.dp,
        bottomEnd = if (last) AuraGlassCorner else 0.dp,
    )
    return this
        .clip(corners)
        .background(AuraSearchSolidFill)
        .drawBehind {
            if (!last) {
                val stroke = 1.dp.toPx()
                val y = size.height - stroke / 2f
                drawLine(color = divider, start = Offset(dividerInset.toPx(), y), end = Offset(size.width, y), strokeWidth = stroke)
            }
        }
}
