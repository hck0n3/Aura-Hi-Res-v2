package iad1tya.echo.music.ui.tv

import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.YouTube
import iad1tya.echo.music.ui.screens.artist.ArtistMusicVideos
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.filterExplicit
import com.music.innertube.models.filterVideoSongs
import com.music.innertube.pages.SearchSummary
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HideExplicitKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.PauseSearchHistoryKey
import iad1tya.echo.music.constants.SearchSource
import iad1tya.echo.music.constants.SearchSourceKey
import iad1tya.echo.music.db.MusicDatabase
import iad1tya.echo.music.db.entities.SearchHistory
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraLocalSearchResults
import iad1tya.echo.music.ui.newui.AuraOfflineSearchResults
import iad1tya.echo.music.ui.newui.AuraOnlineSearchSuggestions
import iad1tya.echo.music.ui.newui.auraResultFilters
import iad1tya.echo.music.ui.newui.auraRunSearch
import iad1tya.echo.music.ui.newui.rememberAuraVoiceSearch
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.NetworkState
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.MoodAndGenresViewModel
import iad1tya.echo.music.viewmodels.OnlineSearchViewModel
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Buscar on the TV (the reference): a wide rounded field under the top bar and «Búsquedas recientes» below it. While the
 * user types, the Aura search's own panels answer (suggestions online, the library or the offline index), and with an
 * empty field the three Aura tabs (Explorar · Tendencias · Álbumes nuevos) sit under the recent searches. The search itself
 * is [auraRunSearch] — the same history write, link handling and results route as the phone.
 */
@Composable
internal fun TvSearchScreen(navController: NavController) {
    val database = LocalDatabase.current
    val playerConnection = LocalPlayerConnection.current
    val scope = rememberCoroutineScope()
    val offlineMode = rememberOfflineState().offline
    var searchSource by rememberEnumPreference(SearchSourceKey, SearchSource.ONLINE)
    val effectiveSource = if (offlineMode) SearchSource.LOCAL else searchSource
    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Null until the database answers, so the first focus waits for the recent searches.
    // 981: a cover saved as "" (before beta3) is no cover: the card keeps the history glyph instead of a blank tile.
    val historyOrNull by remember(database) {
        database.searchHistory().map { rows -> rows.map { if (it.thumbnailUrl?.isBlank() == true) it.copy(thumbnailUrl = null) else it } }
    }.collectAsState(initial = null)
    val history = historyOrNull.orEmpty()
    val memory = rememberTvFocusMemory()
    val listState = rememberLazyListState()
    val kinds = rememberTvKinds()
    val actions = rememberTvItemActions(navController)
    // «Explorar» (genres and moods): the Aura tab's own view model, read here so its tiles are rows of this list.
    val moodsViewModel: MoodAndGenresViewModel = hiltViewModel()
    val moodsSections by moodsViewModel.moodAndGenres.collectAsState()
    val moodsLoading by moodsViewModel.isLoading.collectAsState()

    val onSearch: (String) -> Unit = { raw ->
        auraRunSearch(
            rawQuery = raw,
            playerConnection = playerConnection,
            navController = navController,
            database = database,
            scope = scope,
            offlineMode = offlineMode,
            pauseSearchHistory = pauseSearchHistory,
            navigateToResults = { encoded -> navController.navigate("search/$encoded") },
        )
    }
    val voice = rememberAuraVoiceSearch(
        onPartial = { spoken -> query = TextFieldValue(spoken, TextRange(spoken.length)) },
        onResult = { spoken ->
            query = TextFieldValue(spoken, TextRange(spoken.length))
            onSearch(spoken)
        },
    )
    // The first focus goes to the first recent search (or the first tab), never to the field: a focused field raises the TV
    // keyboard over the screen (`tvModalFocusGroup`'s warning). With text already typed, to the microphone.
    memory.RestoreFocus(ready = historyOrNull != null)
    // The tab pressed again: back to the top, the remote on the first row under the field.
    memory.ScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // 981: the recent searches still without a cover look it up once, one after another, only online; leaving Buscar
    // cancels it.
    val context = LocalContext.current
    LaunchedEffect(offlineMode) { if (!offlineMode) tvLookUpRecentSearchCovers(context, database) }
    val wash = rememberTvPlayingTint()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .tvCoverWash(wash),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp, bottom = 10.dp)
                .height(TvSearchBarHeight)
                .tvGlass(TvShapes.Pill)
                .padding(end = 8.dp),
        ) {
            TvSearchField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(
                    if (effectiveSource == SearchSource.LOCAL) R.string.search_library else R.string.search_yt_music,
                ),
                onSubmit = { ActionLog.tap(ActionId.TV_SEARCH_SUBMIT); onSearch(query.text) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            if (!offlineMode) {
                TvChip(
                    text = stringResource(if (searchSource == SearchSource.LOCAL) R.string.filter_library else R.string.tv_source_online),
                    selected = searchSource == SearchSource.LOCAL,
                    onClick = {
                        ActionLog.tap(ActionId.SEARCH_SOURCE_TOGGLE)
                        searchSource = if (searchSource == SearchSource.LOCAL) SearchSource.ONLINE else SearchSource.LOCAL
                    },
                )
            }
            TvAccentPill(
                text = stringResource(if (voice.active) R.string.listening else R.string.tv_search_speak),
                icon = AuraIcons.Mic,
                active = voice.active,
                onClick = { ActionLog.tap(ActionId.SEARCH_VOICE); voice.launch() },
                modifier = if (query.text.isNotEmpty()) Modifier.focusRequester(memory.fallback) else Modifier,
            )
        }

        if (query.text.isNotEmpty()) {
            // Typing: the Aura panels, with the remote's ring (they draw nothing extra on touch).
            Box(Modifier.fillMaxSize().padding(horizontal = TvSpacing.Edge - 16.dp)) {
                AuraTvFocusScope {
                    when {
                        effectiveSource == SearchSource.LOCAL && offlineMode -> AuraOfflineSearchResults(
                            query = query.text,
                            navController = navController,
                            onDismiss = { query = TextFieldValue() },
                        )
                        effectiveSource == SearchSource.LOCAL -> AuraLocalSearchResults(
                            query = query.text,
                            navController = navController,
                            onDismiss = { query = TextFieldValue() },
                        )
                        else -> AuraOnlineSearchSuggestions(
                            query = query.text,
                            onQueryChange = { query = it },
                            navController = navController,
                            onSearch = { picked -> onSearch(picked) },
                            onDismiss = { query = TextFieldValue() },
                        )
                    }
                }
            }
            return@Column
        }

        // The list starts with the recent searches: composed before the database answers, it would stay on the tabs under them.
        if (historyOrNull == null) return@Column

        // The Aura tabs' own view models, asked only while their tab is open (as when the tabs themselves were shown here).
        val trending = if (tab == 1) rememberTvTrending(navController) else null
        val newAlbums = if (tab == 2) rememberTvNewAlbums() else null
        val foot = with(LocalDensity.current) { TvPageFoot.toPx() }
        CompositionLocalProvider(LocalTvLargeCards provides true, LocalBringIntoViewSpec provides remember(foot) { TvWholeSpec(foot) }) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 20.dp),
            modifier = Modifier.fillMaxSize().focusRequester(memory.fallback).focusRestorer(),
        ) {
            if (history.isNotEmpty()) {
                item(key = "tv_recent") {
                    TvRecentSearches(
                        entries = history.take(20),
                        memory = memory,
                        modifier = Modifier.tvWholeOnly(listState, "tv_recent").tvBringWhole(),
                        onOpen = { entry ->
                            ActionLog.tap(ActionId.TV_SEARCH_RECENT)
                            query = TextFieldValue(entry.query, TextRange(entry.query.length))
                            onSearch(entry.query)
                        },
                        // «Borrar entrada del historial» (UI_INVENTORY §11.1): a long press on the remote's OK.
                        onDelete = { entry ->
                            ActionLog.tap(ActionId.TV_SEARCH_RECENT_DELETE)
                            scope.launch(Dispatchers.IO) { database.query { delete(entry) } }
                        },
                    )
                }
            }
            item(key = "tv_search_tabs") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .tvWholeOnly(listState, "tv_search_tabs")
                        .tvBringWhole()
                        .padding(horizontal = TvSpacing.Edge, vertical = 8.dp)
                        .focusRestorer()
                        .tvTop(memory, history.isEmpty())
                        // A plain Row: without its own focus target the restorer above saves nothing (UI 1.13).
                        .focusGroup(),
                ) {
                    listOf(R.string.tab_explore, R.string.tab_Suggestions, R.string.tab_album).forEachIndexed { index, label ->
                        TvChip(
                            text = stringResource(label),
                            selected = tab == index,
                            onClick = { ActionLog.tap(ActionId.TV_SEARCH_TAB); tab = index },
                        )
                    }
                }
            }
            if (tab == 0) {
                // «Explorar todo»: the genres and moods as rows of THIS list (the Aura tab's own LazyColumn nested in a fixed box
                // was a second scroller the remote could not get down past). Same view model, same destination per tile.
                val moods = moodsSections
                if (moods == null) {
                    item(key = "tv_search_moods_state") {
                        if (moodsLoading) {
                            TvMessage(stringResource(R.string.tv_loading))
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                                TvMessage(stringResource(R.string.couldnt_load_recommendations))
                                TvPillButton(
                                    text = stringResource(R.string.retry),
                                    onClick = { ActionLog.tap(ActionId.TV_SEARCH_RETRY); moodsViewModel.retry() },
                                )
                            }
                        }
                    }
                } else {
                    tvGenreSections(moods, "tv_search_moods", memory, listState) { entry ->
                        ActionLog.tap(ActionId.SEARCHTAB_GENRE)
                        navController.navigate(tvGenreRoute(entry))
                    }
                }
            } else if (trending != null) {
                // «Tendencias» and «Álbumes nuevos» too: rows of THIS list, never a list in a 720 dp box (taller than the screen).
                tvTrendingShelves(trending, memory, listState)
            } else if (newAlbums != null) {
                tvNewAlbumRows(newAlbums, memory, kinds, actions, listState)
            }
        }
        }
    }
}

/** «Búsquedas recientes»: two rows of glass pills with their cover and the whole search, more to the right. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TvRecentSearches(
    entries: List<SearchHistory>,
    memory: TvFocusMemory,
    onOpen: (SearchHistory) -> Unit,
    onDelete: (SearchHistory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rows = if (entries.size > TV_RECENTS_PER_ROW) 2 else 1
    val inset = with(LocalDensity.current) { TvLargeRowInset.toPx() }
    Column(modifier.padding(bottom = 4.dp)) {
        TvSectionTitle(stringResource(R.string.tv_recent_searches), Modifier.padding(bottom = 2.dp))
        CompositionLocalProvider(LocalBringIntoViewSpec provides remember(inset) { TvWholeSpec(inset) }) {
            LazyHorizontalGrid(
                rows = GridCells.Fixed(rows),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(TvLargeRowInset),
                modifier = Modifier
                    .padding(horizontal = TvSpacing.Edge - TvLargeRowInset)
                    .fillMaxWidth()
                    .height(TvRecentHeight * rows + 10.dp * (rows - 1) + TvLargeRowInset * 2)
                    .tvTop(memory)
                    .focusRestorer(),
            ) {
                items(entries, key = { it.id }) { entry ->
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    val tileKey = "q_" + entry.id
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(11.dp),
                        modifier = Modifier
                            .size(TvRecentWidth, TvRecentHeight)
                            .tvFocusScale(focused, 1.03f)
                            .tvRemembered(memory, tileKey)
                            .onFocusChanged { if (it.isFocused) memory.key = tileKey }
                            .tvGlass(TvShapes.Pill)
                            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Button,
                                onLongClick = { onDelete(entry) },
                                onClick = { onOpen(entry) },
                            )
                            .padding(start = 5.dp, end = 14.dp),
                    ) {
                        if (entry.thumbnailUrl == null) {
                            TvIconPlate(icon = AuraIcons.History, size = 40.dp, shape = CircleShape)
                        } else {
                            AuraCover(thumbnailUrl = entry.thumbnailUrl, size = 40.dp, seed = tileKey, shape = CircleShape, decodeTo = 160)
                        }
                        TvFitText(entry.query, TvType.PlayerArtist, Modifier.weight(1f).heightIn(max = 40.dp), min = 10.sp, lines = 2)
                    }
                }
            }
        }
    }
}

private const val TV_RECENTS_PER_ROW = 3
private val TvRecentWidth = 281.dp
private val TvRecentHeight = 50.dp
private val TvSearchBarHeight = 58.dp

/**
 * The wide rounded field of the reference; focused, the white outline. Reaching it with the remote does not raise the TV
 * keyboard (the field stays read-only); OK on it — or a touch — makes it editable, which opens the keyboard. It goes back to
 * read-only when the remote leaves it.
 */
@Composable
internal fun TvSearchField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(focused) { if (!focused) editing = false }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = !editing,
        singleLine = true,
        textStyle = TvType.Shelf.copy(color = TvColors.OnGround, fontWeight = FontWeight.Medium),
        cursorBrush = SolidColor(TvColors.OnGround),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        interactionSource = interaction,
        modifier = modifier
            .onPreviewKeyEvent { event ->
                if (editing || !tvIsSelectKey(event.key)) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyUp) editing = true
                true
            }
            .pointerInput(editing) {
                if (!editing) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        editing = true
                    }
                }
            },
        decorationBox = { inner ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
                    .padding(horizontal = 20.dp),
            ) {
                Icon(AuraIcons.Search, contentDescription = null, tint = TvColors.OnGround, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (value.text.isEmpty()) TvFitText(placeholder, TvType.Shelf.copy(fontWeight = FontWeight.Medium), color = TvColors.OnGround.copy(alpha = 0.85f), min = 12.sp)
                    inner()
                }
            }
        },
    )
}

/** OK on a remote (centre of the D-pad) or Enter on a keyboard. */
private fun tvIsSelectKey(key: Key): Boolean =
    key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/** «Todo» on the TV: the shelves that open with an artist go first; the rest keep YouTube's order. */
internal fun tvArtistsFirst(summaries: List<SearchSummary>): List<SearchSummary> =
    summaries.sortedBy { if (it.items.firstOrNull() is ArtistItem) 0 else 1 }

/** The cover a recent search keeps: its main result's (the first shelf's head that has one), in YouTube's order. Pure, for test. */
internal fun tvRecentSearchCover(summaries: List<SearchSummary>): String? =
    // 981: an artist, album or list head without a thumbnail parses as "" — not a cover (it hid the history glyph).
    summaries.firstNotNullOfOrNull { it.items.firstOrNull()?.thumbnail?.takeIf { url -> url.isNotBlank() } }

/**
 * What the results screen searches for a typed [historyQuery]: [auraRunSearch] encodes it with [searchRouteArg] (twice), Navigation
 * decodes the route once and [OnlineSearchViewModel] URL-decodes it again, so it is the query itself («C++» stays «C++»). Pure, for test.
 */
internal fun tvSearchedAs(historyQuery: String): String = historyQuery

/** 981: how many recent searches Buscar looks a missing cover up for — the first cards of the shelf. */
internal const val TV_RECENT_COVER_LOOKUPS = 8

/** The recent searches Buscar looks a cover up for: among the first cards, those still without one and not tried yet. Pure, for test. */
internal fun tvRecentSearchesWithoutCover(history: List<SearchHistory>, tried: Set<Long>): List<SearchHistory> =
    history.take(TV_RECENT_COVER_LOOKUPS).filter { it.thumbnailUrl.isNullOrBlank() && it.id !in tried }

// The history rows already looked up in this process: a search with no cover to find is not asked again on every visit.
private val tvRecentCoverTried: MutableSet<Long> = ConcurrentHashMap.newKeySet()

/**
 * 981: the recent searches saved without a cover (before row 954, on the phone, offline, or whose results never arrived)
 * look theirs up once, one after another: the first item the search suggestions recommend — the call and filters of the
 * suggestions' own covers — saved with row 954's UPDATE. Nothing with the history paused or without a network; nothing logged.
 */
internal suspend fun tvLookUpRecentSearchCovers(context: Context, database: MusicDatabase) = withContext(Dispatchers.IO) {
    val prefs = context.dataStore.data.first()
    if (prefs[PauseSearchHistoryKey] == true) return@withContext
    val hideExplicit = prefs[HideExplicitKey] ?: false
    val hideVideoSongs = prefs[HideVideoSongsKey] ?: false
    for (entry in tvRecentSearchesWithoutCover(database.searchHistory().first(), tvRecentCoverTried)) {
        if (!NetworkState.online.value) break
        val answer = YouTube.searchSuggestions(tvSearchedAs(entry.query))
        // The call swallows a cancellation (runCatching): leaving Buscar stops here, and this search is tried again next time.
        ensureActive()
        // A failed call (Wi-Fi still reconnecting after standby) is not an answer: the search is tried again on the next visit.
        if (answer.isFailure) continue
        val item = answer.getOrNull()?.recommendedItems?.filterExplicit(hideExplicit)?.filterVideoSongs(hideVideoSongs)?.firstOrNull()
        tvRecentCoverTried += entry.id
        val cover = item?.thumbnail?.takeIf { it.isNotBlank() } ?: continue
        database.query { setSearchHistoryThumbnail(entry.query, cover) }
    }
}

/**
 * The results of a search on the TV: the chips of the Aura results (Todo, Canciones, Artistas, Álbumes, listas, Vídeos,
 * Podcasts) over shelves of cards — «Todo» is YouTube's summary, one shelf per section plus the podcasts; a filter is a grid
 * that loads more near its end. Same [OnlineSearchViewModel] as the phone.
 */
@Composable
internal fun TvSearchResultScreen(
    navController: NavController,
    viewModel: OnlineSearchViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val actions = rememberTvItemActions(navController)
    // Row 2040: a result opened from here teaches the search which artists he goes back to.
    val learn: (com.music.innertube.models.YTItem) -> Unit = {
        iad1tya.echo.music.reco.SearchMemory.opened(navController.context, it, mediaMetadata?.id)
    }
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()
    val searchFilter by viewModel.filter.collectAsState()
    val summary = viewModel.summaryPage
    SaveSearchHistoryCover(viewModel)
    val itemsPage = searchFilter?.let { viewModel.viewStateMap[it.value] }
    memory.RestoreFocus(ready = summary != null || itemsPage != null || viewModel.hasFailed)
    val wash = rememberTvPlayingTint()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .tvDownTo(memory.music)
            .tvGround()
            .tvCoverWash(wash),
    ) {
        TvFitText(
            text = viewModel.query,
            style = TvType.Title,
            modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp, bottom = 8.dp),
        )
        TvLazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 8.dp),
            modifier = Modifier.focusRestorer(),
        ) {
            items(auraResultFilters(), key = { it.first?.value ?: "all" }) { (filter, label) ->
                TvChip(
                    text = stringResource(label),
                    selected = searchFilter == filter,
                    onClick = {
                        ActionLog.tap(ActionId.TV_SEARCH_FILTER)
                        if (viewModel.filter.value != filter) viewModel.filter.value = filter
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            viewModel.hasFailed -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                TvMessage(stringResource(R.string.error_unknown))
                TvPillButton(
                    text = stringResource(R.string.retry),
                    onClick = { ActionLog.tap(ActionId.TV_SEARCH_RETRY); viewModel.retry() },
                    modifier = Modifier.focusRequester(memory.fallback),
                )
            }
            // Owner 2026-12-08: the results opened on the last one. The focus only comes into this list from below or from the
            // right when nothing on screen holds it, and Compose then picks the bottom-right card: it goes to the first shelf.
            searchFilter == null -> Box(
                Modifier
                    .focusProperties {
                        onEnter = {
                            if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Left ||
                                requestedFocusDirection == FocusDirection.Previous
                            ) {
                                tvRequestFocus(memory.top)
                            }
                        }
                    }
                    .tvMusic(memory.music)
                    .focusGroup(),
            ) { LazyColumn(
                contentPadding = PaddingValues(bottom = 48.dp),
                modifier = Modifier.fillMaxSize().focusRequester(memory.fallback).focusRestorer(),
            ) {
                val firstShown = tvArtistsFirst(summary?.summaries.orEmpty()).indexOfFirst { it.items.isNotEmpty() }
                tvArtistsFirst(summary?.summaries.orEmpty()).forEachIndexed { index, section ->
                    if (section.items.isEmpty()) return@forEachIndexed
                    item(key = "tv_result_$index") {
                        TvShelf(title = section.title, modifier = Modifier.padding(bottom = TvSpacing.ShelfGap).tvTop(memory, index == firstShown)) {
                            itemsIndexed(section.items, key = { position, item -> "${section.title}/${item.id}/$position" }) { _, yt ->
                                TvCard(
                                    tile = yt.toTvTile(kinds).copy(ownFrame = ArtistMusicVideos.isVideosShelf(section.title, section.items)),
                                    memory = memory,
                                    active = yt.id == mediaMetadata?.id,
                                    onClick = { ActionLog.tap(ActionId.TV_SEARCH_RESULT); learn(yt); actions.openYt(yt) },
                                    onLongClick = { ActionLog.tap(ActionId.TV_SEARCH_RESULT_MENU); actions.menuYt(yt) },
                                )
                            }
                        }
                    }
                }
                // The podcasts often answer first: drawn alone, the list stayed on them (its last row) when the results came above.
                val podcasts = viewModel.podcastResults
                if (summary != null && podcasts.isNotEmpty()) {
                    item(key = "tv_result_podcasts") {
                        TvShelf(
                            title = stringResource(R.string.podcasts),
                            modifier = Modifier.padding(bottom = TvSpacing.ShelfGap).tvTop(memory, firstShown == -1),
                        ) {
                            items(podcasts, key = { it.id }) { show ->
                                TvCard(
                                    tile = TvTile(show.id, show.title, show.author, show.artworkUrl),
                                    memory = memory,
                                    onClick = {
                                        ActionLog.tap(ActionId.TV_SEARCH_RESULT)
                                        navController.navigate("podcasts?feedUrl=" + java.net.URLEncoder.encode(show.feedUrl, "UTF-8"))
                                    },
                                )
                            }
                        }
                    }
                }
            } }
            else -> {
                val gridState = rememberLazyGridState()
                LaunchedEffect(gridState, searchFilter) {
                    snapshotFlow {
                        val info = gridState.layoutInfo
                        (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6
                    }.collect { nearEnd -> if (nearEnd) viewModel.loadMore() }
                }
                // The same entry as «Todo»: from below or from the right with nothing focused, the first card, not the last.
                val firstGridId = itemsPage?.items?.firstOrNull()?.id
                Box(
                    Modifier
                        .focusProperties {
                            onEnter = {
                                if (requestedFocusDirection == FocusDirection.Up || requestedFocusDirection == FocusDirection.Left ||
                                    requestedFocusDirection == FocusDirection.Previous
                                ) {
                                    tvRequestFocus(memory.top)
                                }
                            }
                        }
                        .tvMusic(memory.music)
                        .focusGroup(),
                ) { LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(TvCardWidth + TvSpacing.CardGap),
                    contentPadding = PaddingValues(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp, bottom = 48.dp),
                    verticalArrangement = Arrangement.spacedBy(TvSpacing.ShelfGap),
                    modifier = Modifier.fillMaxSize().focusRequester(memory.fallback).focusRestorer(),
                ) {
                    items(itemsPage?.items.orEmpty().distinctBy { it.id }, key = { it.id }) { yt ->
                        TvCard(
                            tile = yt.toTvTile(kinds).copy(ownFrame = searchFilter == YouTube.SearchFilter.FILTER_VIDEO),
                            modifier = Modifier.tvTop(memory, yt.id == firstGridId),
                            memory = memory,
                            active = yt.id == mediaMetadata?.id,
                            onClick = { ActionLog.tap(ActionId.TV_SEARCH_RESULT); learn(yt); actions.openYt(yt) },
                            onLongClick = { ActionLog.tap(ActionId.TV_SEARCH_RESULT_MENU); actions.menuYt(yt) },
                        )
                    }
                } }
            }
        }
    }
}

/**
 * Row 954: the recent search keeps the cover of its main result (YouTube's order, not the artists-first one) when its results
 * arrive — on the TV and, since 981, on the phone and the tablet too (`SearchResultHost`).
 */
@Composable
internal fun SaveSearchHistoryCover(viewModel: OnlineSearchViewModel) {
    val database = LocalDatabase.current
    val summary = viewModel.summaryPage
    val pauseSearchHistory by rememberPreference(PauseSearchHistoryKey, defaultValue = false)
    LaunchedEffect(summary) {
        if (pauseSearchHistory) return@LaunchedEffect
        val cover = tvRecentSearchCover(summary?.summaries.orEmpty()) ?: return@LaunchedEffect
        val typed = database.searchHistory().first().map { it.query }.filter { tvSearchedAs(it) == viewModel.query }
        database.query { typed.forEach { setSearchHistoryThumbnail(it, cover) } }
    }
}
