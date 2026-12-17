

package iad1tya.echo.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastForEachReversed
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.utils.parseCookieString
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.HistorySource
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.extensions.metadata
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.ChipsRow
import iad1tya.echo.music.ui.component.HideOnScrollFAB
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.NavigationTitle
import iad1tya.echo.music.ui.component.YouTubeListItem
import iad1tya.echo.music.ui.menu.SelectionMediaMetadataMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.menu.YouTubeSongMenu
import iad1tya.echo.music.ui.newui.AuraAppleCoverDividerInset
import iad1tya.echo.music.ui.newui.AuraAppleListRowFrame
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.ui.newui.AuraDefaultOverflow
import iad1tya.echo.music.ui.newui.AuraCoverThemeScope
import iad1tya.echo.music.ui.newui.AuraEmpty
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraSongRow
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.LocalShellHazeState
import iad1tya.echo.music.ui.newui.auraAppleDurationLabel
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.listItemShape
import iad1tya.echo.music.utils.rememberLeanMode
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.DateAgo
import iad1tya.echo.music.viewmodels.HistoryViewModel
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import iad1tya.echo.music.ui.newui.AuraHistoryPeriodPanel
import iad1tya.echo.music.ui.newui.HistoryPeriod
import iad1tya.echo.music.ui.newui.auraBitChordChrome
import iad1tya.echo.music.ui.newui.historyDateLabel
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.constants.AppBarHeight
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import iad1tya.echo.music.ui.newui.AURA_BITCHORD_GUTTER
import iad1tya.echo.music.ui.newui.AuraBitChordPageTitle
import iad1tya.echo.music.ui.newui.AuraFrostedTopBar
import iad1tya.echo.music.ui.newui.AuraHistoryGroupLabel
import iad1tya.echo.music.ui.newui.AuraIconButton
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraGroundDepthPlate
import iad1tya.echo.music.ui.newui.auraTopBarHeight
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.rememberAuraTopChromeScroll
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.component.auraDrawnGround

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    navController: NavController,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    // Owner 2026-10-20: «la parte de cuando entro al historial no tiene los mismos colores de la app».
    // Every other page sits on the cover-tinted ground (Aura screens paint it themselves, Ajustes gets
    // it from the shell); this one was a bare Material page on the flat theme background with the
    // theme's own accent. Read the skin and the Material colours HERE, outside AuraCoverThemeScope:
    // inside it surface/background are transparent, which would flip the dark-ground test.
    val skin = rememberAuraPanelSkin()
    val auraDark = skin.darkGround
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val remoteHeaderBg = if (auraDark) AuraPalette.Ground else MaterialTheme.colorScheme.background
    val localHeaderBg = if (auraDark) AuraPalette.Ground else MaterialTheme.colorScheme.surface
    // Row 1296 (review): on the new design's flat ground the sticky date headers paint the ground while drawing, like the page
    // under them and the dial band (also darkened beside the split player).
    val drawnHeaders = iad1tya.echo.music.ui.component.auraDrawnGroundOn()

    var inSelectMode by rememberSaveable { mutableStateOf(false) }
    val selection = rememberSaveable(
        saver = listSaver<MutableList<Long>, Long>(
            save = { it.toList() },
            restore = { it.toMutableStateList() }
        )
    ) { mutableStateListOf() }
    val onExitSelectionMode = {
        inSelectMode = false
        selection.clear()
    }

    var isSearching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue())
    }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(isSearching) {
        if (isSearching) {
            focusRequester.requestFocus()
        }
    }
    if (isSearching) {
        BackHandler {
            isSearching = false
            query = TextFieldValue()
        }
    } else if (inSelectMode) {
        BackHandler(onBack = onExitSelectionMode)
    }

    val historySource by viewModel.historySource.collectAsState()

    val historyPage by viewModel.historyPage.collectAsState()
    
    val events by viewModel.events.collectAsState()

    val innerTubeCookie by rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) {
        "SAPISID" in parseCookieString(innerTubeCookie)
    }

    fun dateAgoToString(dateAgo: DateAgo): String {
        return when (dateAgo) {
            DateAgo.Today -> context.getString(R.string.today)
            DateAgo.Yesterday -> context.getString(R.string.yesterday)
            DateAgo.ThisWeek -> context.getString(R.string.this_week)
            DateAgo.LastWeek -> context.getString(R.string.last_week)
            is DateAgo.Other -> dateAgo.date.format(DateTimeFormatter.ofPattern("yyyy/MM"))
        }
    }

    val filteredEvents = remember(events, query) {
        if (query.text.isEmpty()) {
            events
        } else {
            events.mapValues { (_, songs) ->
                songs.filter { event ->
                    event.song.song.title.contains(query.text, ignoreCase = true) ||
                            event.song.artists.any {
                                it.name.contains(
                                    query.text,
                                    ignoreCase = true
                                )
                            }
                }
            }.filterValues { it.isNotEmpty() }
        }
    }

    val filteredRemoteContent = remember(historyPage, query) {
        if (query.text.isEmpty()) {
            historyPage?.sections
        } else {
            historyPage?.sections?.map { section ->
                section.copy(
                    songs = section.songs.filter { song ->
                        song.title.contains(query.text, ignoreCase = true) ||
                                song.artists.any { it.name.contains(query.text, ignoreCase = true) }
                    }
                )
            }?.filter { it.songs.isNotEmpty() }
        }
    }

    // Owner 2026-12-12 («apartados de historial por día, semana, mes y año… estadístico, no solo una simple lista»): in the
    // new design the local history is one period at a time — its figures above, its listens by day below.
    val periodView = auraBitChordChrome() && !(historySource == HistorySource.REMOTE && isLoggedIn)
    LaunchedEffect(periodView) { viewModel.periodActive.value = periodView }
    // Review: a search looks through the whole history, as before; the period's list is shown while nothing is typed.
    val periodList = periodView && query.text.isEmpty()
    // Owner 2026-12-12 chose «C · Ajustes / Dial»: the new design on a phone (tablet / wide window, TV, car and the previous
    // design keep the page above). The remote list keeps its own rows (YouTube items can carry video covers).
    val window = auraWindowInfo()
    val dial = auraDark && auraBitChordChrome() && window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight
    val period by viewModel.period.collectAsState()
    val periodOffset by viewModel.periodOffset.collectAsState()
    val periodDays by viewModel.periodDays.collectAsState()
    val periodSummary by viewModel.periodSummary.collectAsState()
    val today = remember(periodDays, period, periodOffset) { LocalDate.now() }
    val locale = Locale.getDefault()
    val todayLabel = stringResource(R.string.today)
    val yesterdayLabel = stringResource(R.string.yesterday)
    /** (key, header, listens) of each group the local list draws. */
    val shownGroups = remember(periodList, filteredEvents, periodDays, today, todayLabel, yesterdayLabel, locale) {
        if (periodList) {
            periodDays.mapNotNull { (day, shown) ->
                val title = when (day) {
                    today -> todayLabel
                    today.minusDays(1) -> yesterdayLabel
                    else -> historyDateLabel(HistoryPeriod.DAY, day, locale)
                }
                if (shown.isEmpty()) null else Triple(day.toString(), title, shown)
            }
        } else {
            filteredEvents.map { (dateAgo, dateEvents) -> Triple(dateAgo.toString(), dateAgoToString(dateAgo), dateEvents) }
        }
    }

    val allEvents = remember(shownGroups) {
        shownGroups.flatMap { it.third }
    }

    LaunchedEffect(allEvents) {
        selection.fastForEachReversed { eventId ->
            if (allEvents.find { it.event.id == eventId } == null) {
                selection.remove(eventId)
            }
        }
    }

    val lazyListState = rememberLazyListState()
    val topChrome = rememberAuraTopChromeScroll(lazyListState)
    val remoteHasSongs = filteredRemoteContent?.any { it.songs.isNotEmpty() } == true
    val remoteHistorySettled by viewModel.remoteHistorySettled.collectAsState()
    val showRemoteLoading = historySource == HistorySource.REMOTE && isLoggedIn &&
        historyPage == null && !remoteHistorySettled && query.text.isEmpty()

    val onHistorySourceChange: (HistorySource) -> Unit = {
        viewModel.historySource.value = it
        if (it == HistorySource.REMOTE) {
            viewModel.fetchRemoteHistory()
        }
    }

    // New UI: the cover's accents/ink (Checkbox, FAB, headers, rows) + the cover's ground and bloom.
    // Classic (auraDark false): the scope hands the outer scheme straight back and no ground is drawn.
    // Owner 2026-12-02: the floating button samples the list behind it — the list is its own haze source (the button is
    // a sibling, never a descendant). Liquid Glass off or lean mode: no source, the Aura plate alone.
    val fabHaze = remember { HazeState() }
    val fabGlass = LocalShellHazeState.current != null && !rememberLeanMode() &&
        !iad1tya.echo.music.utils.rememberAuraLightTier() // row 1383
    AuraCoverThemeScope(enabled = auraDark) {
    Box(
        Modifier
            .fillMaxSize()
            .then(if (auraDark) Modifier.auraScreenBackground(bloom, intensity = 0.40f) else Modifier),
    ) {
    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            state = lazyListState,
            // The top bar below is drawn over this list and «history» reserves no bar height (MainActivity: not a top-level
            // route): its 64 dp go here, or the first row (the Local / YouTube chips) sits under the title.
            contentPadding = LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)
                .add(WindowInsets(top = AppBarHeight))
                .asPaddingValues(),
            modifier = Modifier
                .then(if (fabGlass) Modifier.hazeSource(fabHaze) else Modifier)
                .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Top
                )
            )
        ) {
            if (dial) {
                item(key = "history_title") {
                    AuraBitChordPageTitle(stringResource(R.string.history), bottom = 6.dp)
                }
            }
            item(key = "chips_row") {
                val sourceChips = if (isLoggedIn) listOf(
                    HistorySource.LOCAL to stringResource(R.string.local_history),
                    HistorySource.REMOTE to stringResource(R.string.remote_history),
                ) else {
                    listOf(HistorySource.LOCAL to stringResource(R.string.local_history))
                }
                val visibleCount = if (historySource == HistorySource.REMOTE && isLoggedIn) {
                    filteredRemoteContent?.sumOf { it.songs.size } ?: 0
                } else if (periodList) {
                    // The same count as the period's «Canciones»: each song once.
                    allEvents.distinctBy { it.song.id }.size
                } else {
                    allEvents.size
                }
                val showCount = !showRemoteLoading && (visibleCount > 0 || query.text.isNotEmpty())
                if (dial) {
                    // «C · Dial»: Local / Remoto and «N canciones» on one line.
                    Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AURA_BITCHORD_GUTTER, vertical = 4.dp),
                    ) {
                        sourceChips.forEach { (source, label) ->
                            AuraChip(
                                text = label,
                                selected = historySource == source,
                                glass = true,
                                onClick = { ActionLog.tap(ActionId.HISTORY_SOURCE); onHistorySourceChange(source) },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        if (showCount) {
                            Text(
                                text = pluralStringResource(R.plurals.n_song, visibleCount, visibleCount),
                                style = AuraType.RowSubtitle,
                                color = AuraPalette.OnGroundMuted,
                                maxLines = 1,
                                overflow = AuraDefaultOverflow,
                            )
                        }
                    }
                } else if (auraDark) {
                    // The same filter chip as Biblioteca / Cola / Buscar; summary line under them (owner 2026-12-11).
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            sourceChips.forEach { (source, label) ->
                                AuraChip(
                                    text = label,
                                    selected = historySource == source,
                                    glass = true,
                                    onClick = { ActionLog.tap(ActionId.HISTORY_SOURCE); onHistorySourceChange(source) },
                                )
                            }
                        }
                        if (showCount) {
                            Text(
                                text = pluralStringResource(R.plurals.n_song, visibleCount, visibleCount),
                                style = AuraType.SectionLabel,
                                color = AuraPalette.OnGroundFaint,
                                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
                            )
                        }
                    }
                } else {
                    ChipsRow(
                        chips = sourceChips,
                        currentValue = historySource,
                        onValueUpdate = onHistorySourceChange,
                    )
                }
            }

            if (periodList) {
                item(key = "history_period") {
                    AuraHistoryPeriodPanel(
                        period = period,
                        offset = periodOffset,
                        today = today,
                        summary = periodSummary,
                        listEmpty = allEvents.isEmpty(),
                        onPeriod = {
                            viewModel.period.value = it
                            viewModel.periodOffset.value = 0
                        },
                        onOffset = { viewModel.periodOffset.value = it.coerceAtLeast(0) },
                        onTopSong = { entry ->
                            periodDays.firstNotNullOfOrNull { (_, day) -> day.firstOrNull { it.song.id == entry.id } }?.let { event ->
                                if (event.song.id == mediaMetadata?.id) {
                                    playerConnection.togglePlayPause()
                                } else {
                                    playerConnection.playQueue(
                                        ListQueue(title = context.getString(R.string.history), items = listOf(event.song.toMediaItem())),
                                    )
                                }
                            }
                        },
                        onTopArtist = { entry -> navController.navigateOnce("artist/${entry.id}") },
                        modifier = Modifier.padding(bottom = 8.dp),
                        dial = dial,
                    )
                }
            }

            if (historySource == HistorySource.REMOTE && isLoggedIn) {
                when {
                    showRemoteLoading -> {
                        item(key = "history_remote_loading") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp)
                                    .animateItem(),
                                contentAlignment = androidx.compose.ui.Alignment.Center,
                            ) {
                                CircularProgressIndicator(
                                    color = if (auraDark) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                    query.text.isNotEmpty() && !remoteHasSongs -> {
                        item(key = "history_remote_search_empty") {
                            HistoryEmptyPlaceholder(
                                text = stringResource(R.string.history_empty_search),
                                auraDark = auraDark,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    query.text.isEmpty() && remoteHistorySettled && !remoteHasSongs -> {
                        item(key = "history_remote_empty") {
                            HistoryEmptyPlaceholder(
                                text = stringResource(R.string.history_empty_remote),
                                auraDark = auraDark,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
                if (remoteHasSongs) {
                filteredRemoteContent?.forEach { section ->
                    stickyHeader {
                        HistoryDateHeader(
                            title = section.title,
                            auraDark = auraDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (drawnHeaders) Modifier.auraDrawnGround(true) else Modifier.background(remoteHeaderBg))
                        )
                    }

                    items(
                        items = section.songs,
                        key = { "${section.title}_${it.id}_${section.songs.indexOf(it)}" }
                    ) { song ->
                        YouTubeListItem(
                            item = song,
                            isActive = song.id == mediaMetadata?.id,
                            isPlaying = isPlaying,
                            shape = listItemShape(section.songs.indexOf(song), section.songs.size),
                            trailingContent = {
                                IconButton(
                                    onClick = {
                                        ActionLog.tap(ActionId.HISTORY_REMOTE_SONG_MENU)
                                        menuState.show {
                                            YouTubeSongMenu(
                                                song = song,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                                onHistoryRemoved = {
                                                    viewModel.fetchRemoteHistory()
                                                }
                                            )
                                        }
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.more_vert),
                                        contentDescription = null
                                    )
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        ActionLog.tap(ActionId.HISTORY_REMOTE_SONG)
                                        if (song.id == mediaMetadata?.id) {
                                            playerConnection.togglePlayPause()
                                        } else {
                                            playerConnection.playQueue(
                                                YouTubeQueue.radio(song.toMediaMetadata())
                                            )
                                        }
                                    },
                                    onLongClick = {
                                        ActionLog.tap(ActionId.HISTORY_REMOTE_SONG_LONG)
                                        menuState.show {
                                            YouTubeSongMenu(
                                                song = song,
                                                navController = navController,
                                                onDismiss = menuState::dismiss,
                                                onHistoryRemoved = {
                                                    viewModel.fetchRemoteHistory()
                                                }
                                            )
                                        }
                                    }
                                )
                                .animateItem()
                        )
                    }
                }
                }
            } else {
                when {
                    query.text.isNotEmpty() && allEvents.isEmpty() -> {
                        item(key = "history_local_search_empty") {
                            HistoryEmptyPlaceholder(
                                text = stringResource(R.string.history_empty_search),
                                auraDark = auraDark,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                    // The period's panel says «nothing in this period» itself.
                    query.text.isEmpty() && allEvents.isEmpty() && !periodList -> {
                        item(key = "history_local_empty") {
                            HistoryEmptyPlaceholder(
                                text = stringResource(R.string.history_empty_local),
                                auraDark = auraDark,
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
                if (allEvents.isNotEmpty()) {
                shownGroups.forEach { (groupKey, groupTitle, dateEvents) ->
                    stickyHeader {
                        if (dial) {
                            // «C · Dial»: the day's label in grey capitals, its songs counted at its end (period view).
                            AuraHistoryGroupLabel(
                                text = groupTitle,
                                trailing = if (periodList) pluralStringResource(R.plurals.n_song, dateEvents.size, dateEvents.size) else null,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (drawnHeaders) Modifier.auraDrawnGround(true) else Modifier.background(localHeaderBg))
                                    .padding(horizontal = AURA_BITCHORD_GUTTER + 6.dp),
                            )
                        } else {
                        HistoryDateHeader(
                            title = groupTitle,
                            auraDark = auraDark,
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (drawnHeaders) Modifier.auraDrawnGround(true) else Modifier.background(localHeaderBg))
                        )
                        }
                    }

                    itemsIndexed(
                        items = dateEvents,
                        key = { index, event -> "${groupKey}_${event.event.id}_$index" }
                    ) { index, event ->
                        val onCheckedChange: (Boolean) -> Unit = {
                            if (it) {
                                selection.add(event.event.id)
                            } else {
                                selection.remove(event.event.id)
                            }
                        }

                        // Apple-style renglones (owner request): local history is a PURE song
                        // list, so it gets the same row design as Local/Downloads. Selection mode
                        // maps onto AuraSongRow's native `selected` checkbox. The REMOTE section
                        // above stays classic on purpose: YouTube items can carry video covers.
                        val songRow: @Composable () -> Unit = {
                            AuraSongRow(
                                title = event.song.song.title,
                                subtitle = event.song.artists.joinToString { it.name },
                                thumbnailUrl = event.song.song.thumbnailUrl,
                                seed = event.song.id,
                                isActive = event.song.id == mediaMetadata?.id,
                                isPlaying = isPlaying,
                                liked = event.song.song.liked,
                                explicit = event.song.song.explicit,
                                inLibrary = event.song.song.inLibrary != null,
                                format = event.song.format,
                                artworkSize = if (dial) HistoryDialArt else 50.dp,
                                quietBadges = dial,
                                durationLabel = auraAppleDurationLabel(event.song.song.duration.takeIf { it > 0 }),
                                swipeMediaItem = event.song.toMediaItem(),
                                selected = if (inSelectMode) event.event.id in selection else null,
                                onSelectedChange = onCheckedChange,
                                onClick = {
                                    ActionLog.tap(ActionId.HISTORY_SONG)
                                    if (inSelectMode) {
                                        onCheckedChange(event.event.id !in selection)
                                    } else if (event.song.id == mediaMetadata?.id) {
                                        playerConnection.togglePlayPause()
                                    } else {
                                        playerConnection.playQueue(
                                            ListQueue(
                                                title = groupTitle,
                                                items = dateEvents.map { it.song.toMediaItem() },
                                                startIndex = index
                                            )
                                        )
                                    }
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.HISTORY_SONG_SELECT)
                                    if (!inSelectMode) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        inSelectMode = true
                                        onCheckedChange(true)
                                    }
                                },
                                onMenuClick = {
                                    menuState.show {
                                        SongMenu(
                                            originalSong = event.song,
                                            event = event.event,
                                            navController = navController,
                                            onDismiss = menuState::dismiss
                                        )
                                    }
                                },
                            )
                        }
                        if (dial) {
                            // «C · Dial»: the day's songs as one glass group (a segment per row, as Radio's stations).
                            Box(
                                Modifier
                                    .animateItem()
                                    .padding(horizontal = AURA_BITCHORD_GUTTER)
                                    .fillMaxWidth()
                                    .auraGlassSegment(
                                        first = index == 0,
                                        last = index == dateEvents.lastIndex,
                                        dividerInset = HistoryDialRowInset + HistoryDialArt + AuraSpacing.RowInner,
                                    )
                                    .padding(horizontal = HistoryDialRowInset, vertical = 2.dp),
                            ) {
                                songRow()
                            }
                        } else {
                        AuraAppleListRowFrame(
                            showDivider = index < dateEvents.lastIndex,
                            dividerInset = AuraAppleCoverDividerInset,
                            modifier = Modifier.animateItem(),
                        ) {
                            songRow()
                        }
                        }
                    }
                }
                }
            }

            item(key = "bottom_spacer_history") {
                Spacer(modifier = Modifier.height(16.dp).animateItem())
            }
        }

        HideOnScrollFAB(
            visible = if (historySource == HistorySource.REMOTE) {
                filteredRemoteContent?.any { it.songs.isNotEmpty() } == true
            } else {
                allEvents.isNotEmpty()
            },
            lazyListState = lazyListState,
            icon = R.drawable.shuffle,
            glassState = if (fabGlass) fabHaze else null,
            onClick = {
                ActionLog.tap(ActionId.HISTORY_SHUFFLE)
                if (historySource == HistorySource.REMOTE && historyPage != null) {
                    val songs = filteredRemoteContent?.flatMap { it.songs } ?: emptyList()
                    if (songs.isNotEmpty()) {
                        playerConnection.playQueue(
                            ListQueue(
                                title = context.getString(R.string.history),
                                items = songs.map { it.toMediaItem() }.shuffled()
                            )
                        )
                    }
                } else {
                    playerConnection.playQueue(
                        ListQueue(
                            title = context.getString(R.string.history),
                            items = allEvents.map { it.song.toMediaItem() }.shuffled()
                        )
                    )
                }
            }
        )
    }

    if (dial && !inSelectMode && !isSearching) {
        // «C · Dial»: the floating back / search of the new design over a band of the page's ground once the big title has gone
        // (read while drawing). No title comes in on scroll (row 1037). Selection and search keep the bar below.
        Box(
            Modifier
                .fillMaxWidth()
                .height(auraTopBarHeight())
                .graphicsLayer { alpha = topChrome.topFadeAlpha() }
                .drawBehind { drawRect(AuraPalette.GroundDrawn.copy(alpha = 0.94f)) }
                // Row 1131: the deep ground's depth over the band, so it ends on the ground it covers.
                .auraGroundDepthPlate { AuraPalette.GroundDrawn },
        )
        AuraFrostedTopBar(
            title = null,
            scrolled = { false },
            onBack = { ActionLog.tap(ActionId.HISTORY_BACK); navController.navigateUp() },
            actions = {
                AuraIconButton(
                    icon = AuraIcons.Search,
                    contentDescription = stringResource(R.string.search),
                    onClick = { ActionLog.tap(ActionId.HISTORY_SEARCH); isSearching = true },
                )
            },
        )
    } else {
    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = {
            if (inSelectMode) {
                Text(pluralStringResource(R.plurals.n_selected, selection.size, selection.size))
            } else if (isSearching) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleLarge,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            } else {
                Text(
                    stringResource(R.string.history),
                    style = if (auraDark) AuraType.ScreenTitle else MaterialTheme.typography.titleLarge,
                    color = if (auraDark) AuraPalette.OnGround else MaterialTheme.colorScheme.onSurface,
                )
            }
        },
        navigationIcon = {
            if (inSelectMode) {
                IconButton(onClick = { ActionLog.tap(ActionId.HISTORY_SELECT_EXIT); onExitSelectionMode() }) {
                    Icon(
                        painter = painterResource(R.drawable.close),
                        contentDescription = null,
                    )
                }
            } else {
                IconButton(
                    onClick = {
                        ActionLog.tap(ActionId.HISTORY_BACK)
                        if (isSearching) {
                            isSearching = false
                            query = TextFieldValue()
                        } else {
                            navController.navigateUp()
                        }
                    },
                    onLongClick = null
                ) {
                    Icon(
                        painter = painterResource(R.drawable.arrow_back),
                        contentDescription = null
                    )
                }
            }
        },
        actions = {
            if (inSelectMode) {
                Checkbox(
                    checked = selection.size == allEvents.size && selection.isNotEmpty(),
                    onCheckedChange = {
                        if (selection.size == allEvents.size) {
                            selection.clear()
                        } else {
                            selection.clear()
                            selection.addAll(allEvents.map { it.event.id })
                        }
                    }
                )
                IconButton(
                    enabled = selection.isNotEmpty(),
                    onClick = {
                        ActionLog.tap(ActionId.HISTORY_SELECT_MENU)
                        menuState.show {
                            SelectionMediaMetadataMenu(
                                songSelection = selection.mapNotNull { eventId ->
                                    allEvents.find { it.event.id == eventId }?.song?.toMediaItem()?.metadata
                                },
                                onDismiss = menuState::dismiss,
                                clearAction = onExitSelectionMode,
                                currentItems = emptyList()
                            )
                        }
                    }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.more_vert),
                        contentDescription = null
                    )
                }
            } else if (!isSearching) {
                IconButton(
                    onClick = { ActionLog.tap(ActionId.HISTORY_SEARCH); isSearching = true }
                ) {
                    Icon(
                        painter = painterResource(R.drawable.search),
                        contentDescription = null
                    )
                }
            }
        }
    )
    }
    }
    }
}

/** «C · Dial»: a day's song cover, and the room between the glass group's edge and the row. */
private val HistoryDialArt = 42.dp
private val HistoryDialRowInset = 10.dp

/**
 * A sticky date / section header. Dark ground: the tracked mono section label every Aura screen uses;
 * light ground: the Material one. Opaque by construction (rows scroll under it) — the caller supplies the ground.
 */
@Composable
private fun HistoryEmptyPlaceholder(
    text: String,
    auraDark: Boolean,
    modifier: Modifier = Modifier,
) {
    if (auraDark) {
        AuraEmpty(text = text, modifier = modifier)
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = AuraSpacing.Gutter, vertical = 48.dp),
        )
    }
}

@Composable
private fun HistoryDateHeader(title: String, auraDark: Boolean, modifier: Modifier = Modifier) {
    if (auraDark) {
        AuraSectionHeader(
            title = title,
            modifier = modifier.padding(top = 6.dp, bottom = 2.dp),
        )
    } else {
        NavigationTitle(title = title, modifier = modifier)
    }
}
