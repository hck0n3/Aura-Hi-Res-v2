package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.feature.radio.LiveRadioViewModel
import iad1tya.echo.music.feature.radio.RadioCategory
import iad1tya.echo.music.feature.radio.RadioStation
import iad1tya.echo.music.feature.radio.radioCoverIsFullBleed
import iad1tya.echo.music.feature.radio.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.AuraModalBottomSheet
import iad1tya.echo.music.ui.newui.AURA_BITCHORD_GUTTER
import iad1tya.echo.music.ui.newui.AuraBitChordHomeScope
import iad1tya.echo.music.ui.newui.AuraBitChordPageTitle
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.ui.newui.AuraCoverThemeScope
import iad1tya.echo.music.ui.newui.AuraEmpty
import iad1tya.echo.music.ui.newui.AuraIconButton
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPlayingBars
import iad1tya.echo.music.ui.newui.AuraScreenHeader
import iad1tya.echo.music.ui.newui.AuraScrollToTopOnReselect
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraSpacing
import iad1tya.echo.music.ui.newui.AuraTopActions
import iad1tya.echo.music.ui.newui.AuraTopFadeBlur
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.ScrollStateBusReporter
import iad1tya.echo.music.ui.newui.auraBitChordContentPadding
import iad1tya.echo.music.ui.newui.auraBitChordGlass
import iad1tya.echo.music.ui.newui.auraClickableInternal
import iad1tya.echo.music.ui.newui.auraDetailTopFadeOn
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.auraTabContentTop
import iad1tya.echo.music.ui.newui.auraTopControlGlass
import iad1tya.echo.music.ui.newui.auraTopFadeSource
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.newui.rememberAuraTopFadeHazeState
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import java.util.Locale
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.res.painterResource
import iad1tya.echo.music.ui.newui.AuraGlassRowMinHeight
import iad1tya.echo.music.ui.newui.auraGlassSegment
import iad1tya.echo.music.ui.newui.auraMenuRowLabel
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.flow.first
import iad1tya.echo.music.ui.component.LocalBottomSheetPageState
import iad1tya.echo.music.ui.newui.LocalOverlayHazeState
import iad1tya.echo.music.ui.newui.LocalAuraOverlayHost
import iad1tya.echo.music.ui.newui.LocalInsideDialogWindow
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import iad1tya.echo.music.ui.newui.AuraGlassCorner
import iad1tya.echo.music.ui.newui.passVerticalToParent
import iad1tya.echo.music.ui.newui.rememberAuraShelfFlingBehavior
import iad1tya.echo.music.ui.utils.tvFocusRestorer

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveRadioScreen(
    navController: NavController,
    viewModel: LiveRadioViewModel = hiltViewModel(),
) {
    // Owner 2026-12-12 («radio está básica y simple», chose «Estilo Inicio completo»): on the dark skin the new design draws
    // Inicio's page, with everything this one has (covers, Mundial by country); the rest keeps this one. Row 1151: no account pill.
    if (rememberAuraNewHomeScale() != null && rememberAuraPanelSkin().darkGround) {
        AuraLiveRadioPage(navController, viewModel)
        return
    }
    val state by viewModel.state.collectAsState()
    val playerConnection = LocalPlayerConnection.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.let { it.isInRoom && !it.isHost } ?: false
    val skin = rememberAuraPanelSkin()
    val auraDark = skin.darkGround
    // The new design's frosted bar (owner 2026-12-11); row 1151: without the account pill, which Inicio alone has.
    val bitChord = rememberAuraNewHomeScale() != null
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    var showCountryPicker by rememberSaveable { mutableStateOf(false) }
    val insets = LocalPlayerAwareWindowInsets.current

    LaunchedEffect(Unit) { viewModel.activate() }

    val listState = rememberLazyListState()
    AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    ScrollStateBusReporter { listState.isScrollInProgress }
    LaunchedEffect(listState, state.canLoadMore, state.loadingMore, state.loading) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= (info.totalItemsCount - 4).coerceAtLeast(0)
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd && state.canLoadMore && !state.loading && !state.loadingMore) {
                viewModel.loadMore()
            }
        }
    }

    if (showCountryPicker) {
        LiveRadioCountryPickerSheet(
            selectedCountryCode = state.worldwideCountryCode,
            onDismiss = { showCountryPicker = false },
            onCountrySelected = { code ->
                showCountryPicker = false
                viewModel.setWorldwideCountry(code)
            },
        )
    }

    val onCategorySelect: (RadioCategory) -> Unit = { category ->
        ActionLog.tap(ActionId.RADIO_CATEGORY)
        if (category == RadioCategory.Worldwide && state.category == RadioCategory.Worldwide) {
            showCountryPicker = true
        } else {
            viewModel.selectCategory(category)
            if (category == RadioCategory.Worldwide) {
                showCountryPicker = true
            }
        }
    }

    AuraCoverThemeScope(enabled = auraDark) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (auraDark) {
                        Modifier.auraScreenBackground(bloom, intensity = 0.38f)
                    } else {
                        Modifier.background(MaterialTheme.colorScheme.surface)
                    },
                ),
        ) {
            val bitChordChrome = bitChord && auraDark
            Column(
                Modifier
                    .fillMaxSize()
                    .then(
                        if (bitChordChrome) {
                            // Row 1151 (review): no frosted bar — the page starts right under the status bar (same as Novedades).
                            Modifier.padding(top = auraTabContentTop())
                        } else {
                            Modifier
                        },
                    )
                    .windowInsetsPadding(
                        insets.only(
                            if (bitChordChrome) WindowInsetsSides.Horizontal
                            else WindowInsetsSides.Top + WindowInsetsSides.Horizontal,
                        ),
                    ),
            ) {
                when {
                    bitChordChrome -> {
                        AuraBitChordPageTitle(stringResource(R.string.live_radio), bottom = 14.dp)
                    }
                    auraDark -> {
                        AuraScreenHeader(
                            title = stringResource(R.string.live_radio),
                            trailing = { AuraTopActions() },
                            collapseTrailing = true,
                            glassActions = true,
                        )
                    }
                    else -> {
                        Text(
                            text = stringResource(R.string.live_radio),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                        )
                    }
                }
                LiveRadioSearchField(
                    query = state.query,
                    onQueryChange = viewModel::setQuery,
                    auraDark = auraDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                )
                if (state.query.isBlank()) {
                    LiveRadioCategoryRow(
                        selected = state.category,
                        auraDark = auraDark,
                        onSelect = onCategorySelect,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AuraSpacing.Gutter),
                    )
                    if (state.category == RadioCategory.Worldwide && !state.worldwideCountryCode.isNullOrBlank()) {
                        val context = LocalContext.current
                        val countryLabel = remember(state.worldwideCountryCode, context) {
                            Locale("", state.worldwideCountryCode!!).getDisplayCountry(
                                context.resources.configuration.locales[0],
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = AuraSpacing.Gutter, vertical = 4.dp),
                        ) {
                            AuraChip(
                                text = stringResource(R.string.live_radio_worldwide_country, countryLabel),
                                selected = true,
                                onClick = { showCountryPicker = true },
                            )
                        }
                    }
                }
                when {
                    state.loading && state.stations.isEmpty() -> {
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            CircularProgressIndicator(
                                color = if (auraDark) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    state.error && state.stations.isEmpty() -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (auraDark) {
                                AuraEmpty(text = stringResource(R.string.live_radio_error))
                            } else {
                                Text(stringResource(R.string.live_radio_error))
                            }
                            TextButton(onClick = {
                                ActionLog.tap(ActionId.RADIO_RETRY)
                                viewModel.retry()
                            }) {
                                Text(stringResource(R.string.retry))
                            }
                        }
                    }
                    else -> {
                        val bottomInset = insets.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
                        LazyColumn(
                            state = listState,
                            contentPadding = PaddingValues(bottom = bottomInset + 96.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            if (state.query.isBlank() && state.favorites.isNotEmpty()) {
                                item(key = "favorites_header") {
                                    LiveRadioSectionHeader(
                                        title = stringResource(R.string.live_radio_favorites),
                                        auraDark = auraDark,
                                    )
                                }
                                if (auraDark) {
                                    item(key = "favorites_shelf") {
                                        LiveRadioCoverShelf(
                                            stations = state.favorites,
                                            covers = state.covers,
                                            favoriteIds = state.favoriteIds,
                                            enabled = !isGuest,
                                            onPlay = { station ->
                                                if (!isGuest && playerConnection != null) {
                                                    ActionLog.tap(ActionId.RADIO_PLAY)
                                                    playStation(playerConnection, viewModel, station)
                                                }
                                            },
                                            onToggleFavorite = { station ->
                                                ActionLog.tap(ActionId.RADIO_FAVORITE)
                                                viewModel.toggleFavorite(station)
                                            },
                                        )
                                    }
                                } else {
                                    items(state.favorites, key = { "fav-${it.uuid}" }) { station ->
                                        LiveRadioStationRow(
                                            station = station,
                                            favorited = true,
                                            enabled = !isGuest,
                                            auraDark = auraDark,
                                            onPlay = {
                                                if (isGuest || playerConnection == null) return@LiveRadioStationRow
                                                ActionLog.tap(ActionId.RADIO_PLAY)
                                                playStation(playerConnection, viewModel, station)
                                            },
                                            onToggleFavorite = {
                                                ActionLog.tap(ActionId.RADIO_FAVORITE)
                                                viewModel.toggleFavorite(station)
                                            },
                                        )
                                    }
                                }
                                item(key = "favorites_spacer") { Spacer(Modifier.height(8.dp)) }
                            }
                            if (state.query.isBlank() && state.recent.isNotEmpty() && state.favorites.isEmpty()) {
                                item(key = "recent_header") {
                                    LiveRadioSectionHeader(
                                        title = stringResource(R.string.live_radio_recent),
                                        auraDark = auraDark,
                                    )
                                }
                                if (auraDark) {
                                    item(key = "recent_shelf") {
                                        LiveRadioCoverShelf(
                                            stations = state.recent.take(8),
                                            covers = state.covers,
                                            favoriteIds = state.favoriteIds,
                                            enabled = !isGuest,
                                            onPlay = { station ->
                                                if (!isGuest && playerConnection != null) {
                                                    ActionLog.tap(ActionId.RADIO_PLAY)
                                                    playStation(playerConnection, viewModel, station)
                                                }
                                            },
                                            onToggleFavorite = { station ->
                                                ActionLog.tap(ActionId.RADIO_FAVORITE)
                                                viewModel.toggleFavorite(station)
                                            },
                                        )
                                    }
                                } else {
                                    items(state.recent.take(8), key = { "recent-${it.uuid}" }) { station ->
                                        LiveRadioStationRow(
                                            station = station,
                                            favorited = station.uuid.lowercase() in state.favoriteIds,
                                            enabled = !isGuest,
                                            auraDark = auraDark,
                                            onPlay = {
                                                if (isGuest || playerConnection == null) return@LiveRadioStationRow
                                                ActionLog.tap(ActionId.RADIO_PLAY)
                                                playStation(playerConnection, viewModel, station)
                                            },
                                            onToggleFavorite = {
                                                ActionLog.tap(ActionId.RADIO_FAVORITE)
                                                viewModel.toggleFavorite(station)
                                            },
                                        )
                                    }
                                }
                            }
                            item(key = "stations_header") {
                                LiveRadioSectionHeader(
                                    title = stringResource(R.string.live_radio_stations),
                                    auraDark = auraDark,
                                )
                            }
                            if (state.stations.isEmpty() && !state.loading) {
                                item(key = "stations_empty") {
                                    if (auraDark) {
                                        AuraEmpty(text = stringResource(R.string.no_results_found))
                                    } else {
                                        Text(
                                            text = stringResource(R.string.no_results_found),
                                            modifier = Modifier.padding(AuraSpacing.Gutter),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            if (auraDark) {
                                items(state.stations, key = { "cover-${it.uuid}" }) { station ->
                                    LiveRadioCoverCard(
                                        station = station,
                                        coverUrl = state.covers[station.uuid],
                                        favorited = station.uuid.lowercase() in state.favoriteIds,
                                        enabled = !isGuest,
                                        wide = true,
                                        onPlay = {
                                            if (!isGuest && playerConnection != null) {
                                                ActionLog.tap(ActionId.RADIO_PLAY)
                                                playStation(playerConnection, viewModel, station)
                                            }
                                        },
                                        onToggleFavorite = {
                                            ActionLog.tap(ActionId.RADIO_FAVORITE)
                                            viewModel.toggleFavorite(station)
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
                                    )
                                }
                            } else {
                                items(state.stations, key = { it.uuid }) { station ->
                                    LiveRadioStationRow(
                                        station = station,
                                        favorited = station.uuid.lowercase() in state.favoriteIds,
                                        enabled = !isGuest,
                                        auraDark = auraDark,
                                        onPlay = {
                                            if (isGuest || playerConnection == null) return@LiveRadioStationRow
                                            ActionLog.tap(ActionId.RADIO_PLAY)
                                            playStation(playerConnection, viewModel, station)
                                        },
                                        onToggleFavorite = {
                                            ActionLog.tap(ActionId.RADIO_FAVORITE)
                                            viewModel.toggleFavorite(station)
                                        },
                                    )
                                }
                            }
                            if (state.loadingMore) {
                                item(key = "loading_more") {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        Alignment.Center,
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(28.dp),
                                            color = if (auraDark) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveRadioSectionHeader(title: String, auraDark: Boolean) {
    if (auraDark) {
        AuraSectionHeader(title = title)
    } else {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = AuraSpacing.Gutter, vertical = 8.dp),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LiveRadioCountryPickerSheet(
    selectedCountryCode: String?,
    onDismiss: () -> Unit,
    onCountrySelected: (String) -> Unit,
) {
    // Owner 2026-12-12 («El menú de la radio tiene el estilo pero no tiene el mismo blur del cristal de las demás»): a Material
    // sheet is a window, where One UI's window blur is compiled out; the ⋯ menus' in-window page samples the screen and blurs it.
    val pageState = LocalBottomSheetPageState.current
    val inWindowGlass = rememberAuraPanelSkin().darkGround && LocalOverlayHazeState.current != null &&
        LocalAuraOverlayHost.current != null && !LocalInsideDialogWindow.current && !rememberIsTvShell()
    if (inWindowGlass) {
        val body by rememberUpdatedState<@Composable () -> Unit> {
            LiveRadioCountryPickerBody(selectedCountryCode, 0.dp, onCountrySelected)
        }
        DisposableEffect(pageState) {
            pageState.show { body() }
            onDispose { pageState.dismiss() }
        }
        val dismiss by rememberUpdatedState(onDismiss)
        LaunchedEffect(pageState) {
            snapshotFlow { pageState.isVisible }.first { !it }
            dismiss()
        }
        return
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    AuraModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        LiveRadioCountryPickerBody(selectedCountryCode, AuraSpacing.Gutter, onCountrySelected)
    }
}

@Composable
private fun LiveRadioCountryPickerBody(
    selectedCountryCode: String?,
    gutter: Dp,
    onCountrySelected: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = context.resources.configuration.locales[0]
    var query by rememberSaveable { mutableStateOf("") }
    val countries = remember(locale) {
        Locale.getISOCountries()
            .map { code -> code.uppercase(Locale.ROOT) to Locale("", code).getDisplayCountry(locale) }
            .filter { (_, name) -> name.isNotBlank() }
            .sortedBy { it.second }
    }
    val filtered = remember(countries, query) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            countries
        } else {
            countries.filter { (code, name) ->
                name.contains(needle, ignoreCase = true) || code.contains(needle, ignoreCase = true)
            }
        }
    }
    Text(
        text = stringResource(R.string.live_radio_country_picker_title),
        style = AuraType.SheetTitle,
        modifier = Modifier.padding(horizontal = gutter, vertical = 8.dp),
    )
    LiveRadioSearchField(
        query = query,
        onQueryChange = { query = it },
        auraDark = rememberAuraPanelSkin().darkGround,
        hint = stringResource(R.string.live_radio_country_search_hint),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = gutter, vertical = 4.dp),
    )
    // Owner 2026-12-12 («el sub menú que aparece en Mundial tiene que ser de los mismos estilos de los otros menús
    // flotantes»): the countries in ONE slab with its separators, as «Añadir a lista» (AddToPlaylistDialog), not a pill each.
    val crystal = auraBitChordGlass()
    LazyColumn(
        contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp),
        modifier = Modifier.height(420.dp),
    ) {
        itemsIndexed(filtered, key = { _, country -> country.first }) { index, (code, name) ->
            val selected = code.equals(selectedCountryCode, ignoreCase = true)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = if (crystal) {
                    Modifier
                        .padding(horizontal = gutter)
                        .fillMaxWidth()
                        .auraGlassSegment(first = index == 0, last = index == filtered.lastIndex)
                        .clickable { onCountrySelected(code) }
                        .heightIn(min = AuraGlassRowMinHeight)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                } else {
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = gutter, vertical = 4.dp)
                        .clickable { onCountrySelected(code) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                },
            ) {
                Text(
                    text = name,
                    style = if (crystal) auraMenuRowLabel() else AuraType.RowTitle,
                    color = if (selected) AuraPalette.Teal else AuraPalette.OnGround,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        imageVector = AuraIcons.Check,
                        contentDescription = null,
                        tint = AuraPalette.Teal,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

private fun playStation(
    playerConnection: iad1tya.echo.music.playback.PlayerConnection,
    viewModel: LiveRadioViewModel,
    station: RadioStation,
) {
    val meta = station.toMediaMetadata()
    if (meta.id.isBlank()) return
    playerConnection.playQueue(
        ListQueue(
            title = station.name,
            items = listOf(meta.toMediaItem()),
            sourceRoute = "live_radio",
        ),
    )
    viewModel.onStationPlayed(station)
}

@Composable
private fun LiveRadioSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    auraDark: Boolean,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    val shape = RoundedCornerShape(14.dp)
    val fieldBg = if (auraDark) {
        Color.White.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val hintColor = if (auraDark) AuraPalette.OnGroundGhost else MaterialTheme.colorScheme.onSurfaceVariant
    val textColor = if (auraDark) AuraPalette.OnGround else MaterialTheme.colorScheme.onSurface
    val iconTint = if (auraDark) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = textColor),
        cursorBrush = SolidColor(if (auraDark) AuraPalette.Teal else MaterialTheme.colorScheme.primary),
        decorationBox = { inner ->
            val crystal = auraDark && auraBitChordGlass()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(shape)
                    .then(if (crystal) Modifier.auraTopControlGlass(shape) else Modifier.background(fieldBg))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = AuraIcons.Search,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            hint ?: stringResource(R.string.live_radio_search_hint),
                            color = hintColor,
                        )
                    }
                    inner()
                }
            }
        },
        modifier = modifier,
    )
}

@Composable
private fun LiveRadioCategoryRow(
    selected: RadioCategory,
    auraDark: Boolean,
    onSelect: (RadioCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioCategory.entries.forEach { category ->
            if (auraDark) {
                AuraChip(
                    text = categoryLabel(category),
                    selected = category == selected,
                    glass = true,
                    onClick = { onSelect(category) },
                )
            } else {
                FilterChip(
                    selected = category == selected,
                    onClick = { onSelect(category) },
                    label = { Text(categoryLabel(category)) },
                )
            }
        }
    }
}

@Composable
private fun categoryLabel(category: RadioCategory): String = stringResource(
    when (category) {
        RadioCategory.Popular -> R.string.live_radio_category_popular
        RadioCategory.Music -> R.string.live_radio_category_music
        RadioCategory.Rock -> R.string.live_radio_category_rock
        RadioCategory.Jazz -> R.string.live_radio_category_jazz
        RadioCategory.News -> R.string.live_radio_category_news
        RadioCategory.Worldwide -> R.string.live_radio_category_worldwide
    },
)

@Composable
private fun LiveRadioCoverShelf(
    stations: List<RadioStation>,
    covers: Map<String, String>,
    favoriteIds: Set<String>,
    enabled: Boolean,
    onPlay: (RadioStation) -> Unit,
    onToggleFavorite: (RadioStation) -> Unit,
    wide: Boolean = false,
) {
    if (stations.isEmpty()) return
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cardWidth = if (wide) (maxWidth * 0.78f).coerceIn(240.dp, 340.dp) else 168.dp
        LazyRow(
            contentPadding = PaddingValues(horizontal = AuraSpacing.Gutter),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(stations, key = { it.uuid }) { station ->
                LiveRadioCoverCard(
                    station = station,
                    coverUrl = covers[station.uuid],
                    favorited = station.uuid.lowercase() in favoriteIds,
                    enabled = enabled,
                    wide = wide,
                    onPlay = { onPlay(station) },
                    onToggleFavorite = { onToggleFavorite(station) },
                    modifier = Modifier.width(cardWidth),
                )
            }
        }
    }
}

/** Full-bleed station card. Apple artwork fills the tile; a logo sits on a cover ground, never an empty box. */
@Composable
private fun LiveRadioCoverCard(
    station: RadioStation,
    coverUrl: String?,
    favorited: Boolean,
    enabled: Boolean,
    wide: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fullBleed = radioCoverIsFullBleed(coverUrl)
    val shape = RoundedCornerShape(18.dp)
    Column(modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (wide) Modifier.height(220.dp) else Modifier.aspectRatio(1f))
                .clip(shape)
                .clickable(enabled = enabled, onClick = onPlay),
        ) {
            LiveRadioCoverGround(station.name, Modifier.fillMaxSize())
            if (!coverUrl.isNullOrBlank()) {
                AsyncImage(
                    model = coverUrl,
                    contentDescription = null,
                    contentScale = if (fullBleed) ContentScale.Crop else ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(if (fullBleed) 0.dp else 28.dp),
                )
            } else {
                Text(
                    text = radioCoverMark(station.name),
                    style = AuraType.ScreenTitle,
                    color = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f)),
                        ),
                    )
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            ) {
                Column {
                    Text(
                        text = station.name,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        style = if (wide) AuraType.ScreenTitle else AuraType.RowTitle,
                        color = Color.White,
                    )
                    val subtitle = station.country.takeIf { it.isNotBlank() }
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = AuraType.RowSubtitle,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                }
            }
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.align(Alignment.TopEnd),
            ) {
                Icon(
                    imageVector = if (favorited) AuraIcons.HeartFilled else AuraIcons.Heart,
                    contentDescription = stringResource(
                        if (favorited) R.string.action_remove_like else R.string.action_like,
                    ),
                    tint = if (favorited) AuraPalette.Teal else Color.White,
                )
            }
        }
    }
}

/** Beta5's station grounds (owner 2026-12-12: never the playing cover's); the category tiles have their own, [radioCategoryAccent]. */
private val RadioCoverBases = listOf(
    Color(0xFF5B2A86),
    Color(0xFF0E4D6C),
    Color(0xFF8C2F39),
    Color(0xFF1F6B4A),
    Color(0xFF3D3A8C),
    Color(0xFF8A4B12),
)

private fun radioCoverBrush(name: String): Brush =
    Brush.linearGradient(listOf(RadioCoverBases[(name.hashCode() and 0x7fffffff) % RadioCoverBases.size], Color(0xFF120814)))

@Composable
private fun LiveRadioCoverGround(name: String, modifier: Modifier = Modifier) {
    Box(modifier.background(radioCoverBrush(name)))
}

private fun radioCoverMark(name: String): String {
    val words = name.split(' ', '-', '.').filter { it.length >= 2 }.take(2)
    val letters = words.map { it.first().uppercaseChar() }
    return if (letters.isEmpty()) "●" else letters.joinToString("")
}

@Composable
private fun LiveRadioStationRow(
    station: RadioStation,
    favorited: Boolean,
    enabled: Boolean,
    auraDark: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    val titleStyle = if (auraDark) AuraType.RowTitle else MaterialTheme.typography.bodyLarge
    val subtitleStyle = if (auraDark) AuraType.RowSubtitle else MaterialTheme.typography.bodySmall
    val titleColor = if (auraDark) AuraPalette.OnGround else Color.Unspecified
    val subtitleColor = if (auraDark) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onPlay)
            .padding(horizontal = AuraSpacing.Gutter, vertical = 10.dp),
    ) {
        AsyncImage(
            model = station.safeFaviconUrl.takeIf { it.isNotBlank() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    if (auraDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant,
                ),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = station.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = titleStyle,
                color = titleColor,
                fontWeight = if (auraDark) null else FontWeight.Medium,
            )
            val subtitle = remember(station) {
                listOfNotNull(
                    station.country.takeIf { it.isNotBlank() },
                    station.qualityLabel.takeIf { it.isNotBlank() },
                ).joinToString(" · ")
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = subtitleStyle,
                    color = subtitleColor,
                )
            }
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (favorited) AuraIcons.HeartFilled else AuraIcons.Heart,
                contentDescription = stringResource(
                    if (favorited) R.string.action_remove_like else R.string.action_like,
                ),
                tint = when {
                    favorited -> if (auraDark) AuraPalette.Teal else MaterialTheme.colorScheme.primary
                    auraDark -> AuraPalette.OnGroundMuted
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

// ── The new design ────────────────────────────────────────────────────────────────────────────────

/**
 * Owner 2026-12-12 («radio está básica y simple… bonito y premium como la página de inicio»): the same stations, search,
 * categories, favourites, recent stations, paging, retry and guest rule as [LiveRadioScreen], on Inicio's page — the cover's
 * ground, BitChord's big title and frosted bar, the request bar's look for the search and the station playing marked with the
 * «sonando» bars. Owner 2026-12-12 chose «C · Dial» for its content: the categories as one glass segmented control, the country
 * of «Mundial» as a glass row, the favourites and the stations as glass groups of rows, the recent stations as a strip of logos.
 */
@Composable
private fun AuraLiveRadioPage(
    navController: NavController,
    viewModel: LiveRadioViewModel,
) {
    val state by viewModel.state.collectAsState()
    val playerConnection = LocalPlayerConnection.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.let { it.isInRoom && !it.isHost } ?: false
    val mediaMetadata = playerConnection?.mediaMetadata?.collectAsState()?.value
    val isPlaying = playerConnection?.isEffectivelyPlaying?.collectAsState()?.value ?: false
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    val window = auraWindowInfo()
    val phone = window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight
    // Row 1120 (owner 2026-12-13, «D · Revista»): the phone only; wide, tablet and fold keep «C · Dial» (row 1105).
    val revista = phone
    val title = stringResource(R.string.live_radio)

    LaunchedEffect(Unit) { viewModel.activate() }

    val listState = rememberLazyListState()
    AuraScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    ScrollStateBusReporter { listState.isScrollInProgress }
    LaunchedEffect(listState, state.canLoadMore, state.loadingMore, state.loading) {
        snapshotFlow {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= (info.totalItemsCount - 4).coerceAtLeast(0)
        }.distinctUntilChanged().collect { nearEnd ->
            if (nearEnd && state.canLoadMore && !state.loading && !state.loadingMore) {
                viewModel.loadMore()
            }
        }
    }

    val playingId = mediaMetadata?.id
    val isActive: (RadioStation) -> Boolean = { station ->
        playingId != null && station.preferredStreamUrl.isNotBlank() && station.preferredStreamUrl == playingId
    }
    val play: (RadioStation) -> Unit = { station ->
        if (!isGuest && playerConnection != null) {
            ActionLog.tap(ActionId.RADIO_PLAY)
            playStation(playerConnection, viewModel, station)
        }
    }
    val toggleFavorite: (RadioStation) -> Unit = { station ->
        ActionLog.tap(ActionId.RADIO_FAVORITE)
        viewModel.toggleFavorite(station)
    }
    // Beta5 (owner 2026-12-11): «Mundial» opens the country picker, and tapping it again changes the country.
    var showCountryPicker by rememberSaveable { mutableStateOf(false) }
    if (showCountryPicker) {
        LiveRadioCountryPickerSheet(
            selectedCountryCode = state.worldwideCountryCode,
            onDismiss = { showCountryPicker = false },
            onCountrySelected = { code ->
                showCountryPicker = false
                viewModel.setWorldwideCountry(code)
            },
        )
    }
    val onCategorySelect: (RadioCategory) -> Unit = { category ->
        ActionLog.tap(ActionId.RADIO_CATEGORY)
        if (category == RadioCategory.Worldwide && state.category == RadioCategory.Worldwide) {
            showCountryPicker = true
        } else {
            viewModel.selectCategory(category)
            if (category == RadioCategory.Worldwide) showCountryPicker = true
        }
    }
    val context = LocalContext.current
    val worldwideCountry = remember(state.category, state.worldwideCountryCode, context) {
        state.worldwideCountryCode?.takeIf { state.category == RadioCategory.Worldwide && it.isNotBlank() }?.let { code ->
            Locale("", code).getDisplayCountry(context.resources.configuration.locales[0])
        }
    }
    // Owner 2026-12-12 («C · Dial»): the stations' group is headed by the country of «Mundial» or the chosen category.
    // Fresh review: while the chosen category's first page loads (or failed), the list is still the previous one's — plain heading.
    val stationsTitle = if (state.query.isNotBlank() || state.loading || state.error) {
        stringResource(R.string.live_radio_stations)
    } else {
        stringResource(R.string.live_radio_stations_of, worldwideCountry ?: categoryLabel(state.category))
    }
    // «D · Revista»: the big «Estaciones» with the category or country beside it in grey (none while searching, loading or failed).
    val stationsSub = if (state.query.isNotBlank() || state.loading || state.error) {
        null
    } else {
        worldwideCountry ?: categoryLabel(state.category)
    }
    val unknownCountry = stringResource(R.string.unknown)
    val stationGroups = remember(revista, state.stations, context, unknownCountry) {
        if (revista) radioCountryGroups(state.stations, context.resources.configuration.locales[0], unknownCountry) else emptyList()
    }

    // Row 1140: the album page's gate — a real blur on a narrow pane whatever the Liquid Glass switch says.
    val topFadeHaze = rememberAuraTopFadeHazeState(phoneDetail = auraDetailTopFadeOn())
    AuraCoverThemeScope(enabled = true) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 1f),
    ) {
        val insets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
        AuraBitChordHomeScope(enabled = true, phone = phone) {
            LazyColumn(
                state = listState,
                // Row 1151 (review): no frosted bar over the list any more — it starts right under the status bar.
                contentPadding = auraBitChordContentPadding(insets, auraTabContentTop()),
                modifier = Modifier
                    .fillMaxSize()
                    .auraTopFadeSource(topFadeHaze, noBar = true),
            ) {
                item(key = "radio_title", contentType = "radio_title") {
                    if (revista) AuraLiveRadioRevistaTitle(title) else AuraBitChordPageTitle(title, bottom = 14.dp)
                }
                item(key = "radio_search", contentType = "radio_search") {
                    AuraLiveRadioSearchBar(
                        query = state.query,
                        onQueryChange = viewModel::setQuery,
                        modifier = Modifier.padding(horizontal = AURA_BITCHORD_GUTTER, vertical = 4.dp),
                        shape = if (revista) RoundedCornerShape(14.dp) else AuraShapes.Pill,
                    )
                }
                if (state.query.isBlank()) {
                    item(key = "radio_categories", contentType = "radio_categories") {
                        if (revista) {
                            AuraLiveRadioCategoryTiles(
                                selected = state.category,
                                worldwideCountry = worldwideCountry,
                                onSelect = onCategorySelect,
                                modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 12.dp),
                            )
                        } else {
                            AuraLiveRadioCategoryDial(
                                selected = state.category,
                                onSelect = onCategorySelect,
                                modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 12.dp),
                            )
                        }
                    }
                    // Beta5: the chosen country of «Mundial», tap to change it.
                    if (worldwideCountry != null) {
                        item(key = "radio_country", contentType = "radio_country") {
                            AuraLiveRadioCountryRow(
                                country = worldwideCountry,
                                onClick = { showCountryPicker = true },
                                modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 12.dp),
                            )
                        }
                    }
                }
                when {
                    state.loading && state.stations.isEmpty() -> item(key = "radio_loading", contentType = "radio_state") {
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = AuraPalette.Teal, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                        }
                    }
                    state.error && state.stations.isEmpty() -> item(key = "radio_error", contentType = "radio_state") {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AURA_BITCHORD_GUTTER, vertical = 48.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.live_radio_error),
                                style = AuraType.RowSubtitle,
                                color = AuraPalette.OnGroundMuted,
                            )
                            Spacer(Modifier.height(14.dp))
                            val retry = stringResource(R.string.retry)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(AuraShapes.Pill)
                                    .background(AuraPalette.Teal)
                                    .auraClickableInternal(
                                        onClick = {
                                            ActionLog.tap(ActionId.RADIO_RETRY)
                                            viewModel.retry()
                                        },
                                        contentDescription = retry,
                                    )
                                    .padding(horizontal = 22.dp, vertical = 12.dp),
                            ) {
                                Text(text = retry, style = AuraType.RowTitle, color = AuraPalette.OnAccent)
                            }
                        }
                    }
                    else -> {
                        // «D · Revista»: the last station heard (recent[0]) as a strip; «Sonando ahora» while it is the one on.
                        val lastPlayed = state.recent.firstOrNull()
                        if (revista && state.query.isBlank() && lastPlayed != null) {
                            item(key = "radio_last_played", contentType = "radio_last_played") {
                                val active = isActive(lastPlayed)
                                AuraLiveRadioRevistaStrip(
                                    station = lastPlayed,
                                    coverUrl = state.covers[lastPlayed.uuid],
                                    favorited = lastPlayed.uuid.lowercase() in state.favoriteIds,
                                    enabled = !isGuest,
                                    active = active,
                                    isPlaying = isPlaying,
                                    onListen = {
                                        if (active) {
                                            if (!isGuest) playerConnection?.togglePlayPause()
                                        } else {
                                            play(lastPlayed)
                                        }
                                    },
                                    onToggleFavorite = { toggleFavorite(lastPlayed) },
                                    modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 16.dp),
                                )
                            }
                        }
                        if (state.query.isBlank() && state.favorites.isNotEmpty()) {
                            item(key = "radio_favorites_header", contentType = "radio_header") {
                                if (revista) {
                                    AuraLiveRadioRevistaHeading(stringResource(R.string.live_radio_favorites_short))
                                } else {
                                    AuraLiveRadioGroupLabel(stringResource(R.string.live_radio_favorites))
                                }
                            }
                            itemsIndexed(state.favorites, key = { _, station -> "fav-${station.uuid}" }, contentType = { _, _ -> "radio_station" }) { index, station ->
                                AuraLiveRadioRow(
                                    station = station,
                                    coverUrl = state.covers[station.uuid],
                                    favorited = true,
                                    enabled = !isGuest,
                                    active = isActive(station),
                                    isPlaying = isPlaying,
                                    first = index == 0,
                                    last = index == state.favorites.lastIndex,
                                    onPlay = { play(station) },
                                    onToggleFavorite = { toggleFavorite(station) },
                                    revista = revista,
                                    showCountry = true,
                                )
                            }
                        }
                        // Owner 2026-12-12 chose «C · Dial», which shows the recent stations with the favourites too.
                        // «D · Revista»: the first recent is the strip above, the row goes on with the rest (8 in all, as before).
                        val recentShelf = if (revista) state.recent.take(8).drop(1) else state.recent.take(8)
                        if (state.query.isBlank() && recentShelf.isNotEmpty()) {
                            item(key = "radio_recent", contentType = "radio_shelf") {
                                Column {
                                    if (revista) {
                                        AuraLiveRadioRevistaHeading(stringResource(R.string.live_radio_recent_short))
                                    } else {
                                        AuraLiveRadioGroupLabel(stringResource(R.string.live_radio_recent))
                                    }
                                    val (recentState, recentFling) = rememberAuraShelfFlingBehavior()
                                    LazyRow(
                                        state = recentState,
                                        flingBehavior = recentFling,
                                        contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
                                        horizontalArrangement = Arrangement.spacedBy(if (revista) 14.dp else 12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .passVerticalToParent(recentState)
                                            .tvFocusRestorer(),
                                    ) {
                                        items(recentShelf, key = { "recent-${it.uuid}" }) { station ->
                                            AuraLiveRadioRecentTile(
                                                station = station,
                                                coverUrl = state.covers[station.uuid],
                                                favorited = station.uuid.lowercase() in state.favoriteIds,
                                                enabled = !isGuest,
                                                active = isActive(station),
                                                isPlaying = isPlaying,
                                                onPlay = { play(station) },
                                                onToggleFavorite = { toggleFavorite(station) },
                                                revista = revista,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "radio_stations_header", contentType = "radio_header") {
                            if (revista) {
                                AuraLiveRadioRevistaHeading(stringResource(R.string.live_radio_stations), sub = stationsSub)
                            } else {
                                AuraLiveRadioGroupLabel(stationsTitle)
                            }
                        }
                        if (state.stations.isEmpty() && !state.loading) {
                            item(key = "radio_empty", contentType = "radio_state") {
                                Text(
                                    text = stringResource(R.string.no_results_found),
                                    style = AuraType.RowSubtitle,
                                    color = AuraPalette.OnGroundMuted,
                                    modifier = Modifier.padding(horizontal = AURA_BITCHORD_GUTTER, vertical = 16.dp),
                                )
                            }
                        }
                        // «D · Revista»: grouped by country (flag, name, count), the list's order kept inside each; «Mundial» is one
                        // country, already in the heading, so it stays a single group.
                        if (revista && worldwideCountry == null) {
                            stationGroups.forEach { group ->
                                item(key = "radio_country_group_${group.key}", contentType = "radio_country_group") {
                                    AuraLiveRadioCountryGroupLabel(group)
                                }
                                itemsIndexed(group.stations, key = { _, station -> station.uuid }, contentType = { _, _ -> "radio_station" }) { index, station ->
                                    AuraLiveRadioRow(
                                        station = station,
                                        coverUrl = state.covers[station.uuid],
                                        favorited = station.uuid.lowercase() in state.favoriteIds,
                                        enabled = !isGuest,
                                        active = isActive(station),
                                        isPlaying = isPlaying,
                                        first = index == 0,
                                        last = index == group.stations.lastIndex,
                                        onPlay = { play(station) },
                                        onToggleFavorite = { toggleFavorite(station) },
                                        revista = true,
                                        showCountry = false,
                                    )
                                }
                            }
                        } else {
                            itemsIndexed(state.stations, key = { _, station -> station.uuid }, contentType = { _, _ -> "radio_station" }) { index, station ->
                                AuraLiveRadioRow(
                                    station = station,
                                    coverUrl = state.covers[station.uuid],
                                    favorited = station.uuid.lowercase() in state.favoriteIds,
                                    enabled = !isGuest,
                                    active = isActive(station),
                                    isPlaying = isPlaying,
                                    first = index == 0,
                                    last = index == state.stations.lastIndex,
                                    onPlay = { play(station) },
                                    onToggleFavorite = { toggleFavorite(station) },
                                    revista = revista,
                                    showCountry = !revista || state.query.isNotBlank() || state.loading,
                                )
                            }
                        }
                        if (state.loadingMore) {
                            item(key = "radio_loading_more", contentType = "radio_state") {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = AuraPalette.Teal, strokeWidth = 2.dp, modifier = Modifier.size(24.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        AuraTopFadeBlur(
            hazeState = topFadeHaze,
            pageColor = { AuraPalette.PageGroundDrawn },
            topFadeAlpha = { 1f },
            modifier = Modifier.align(Alignment.TopCenter),
            phoneDetail = auraDetailTopFadeOn(),
            // Row 1151 (review): a tab with no frosted bar (no account pill, Inicio alone has it): the strip covers the status bar
            // and its run only.
            noBar = true,
        )
    }
    }
}

/** The search, drawn as Inicio's «Pedir música» bar (AuraBitChordRequestBar): the same pill, plate, fill and edge. */
@Composable
private fun AuraLiveRadioSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = AuraShapes.Pill,
) {
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = AuraType.RowTitle.copy(color = AuraPalette.OnGround),
        cursorBrush = SolidColor(AuraPalette.Teal),
        decorationBox = { inner ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(shape)
                    .background(AuraPalette.FloatingWindowPlate)
                    .background(AuraPalette.SurfaceFill)
                    .border(1.dp, AuraPalette.SurfaceLine, shape)
                    .padding(horizontal = 16.dp),
            ) {
                Icon(
                    imageVector = AuraIcons.Search,
                    contentDescription = null,
                    tint = AuraPalette.OnGround,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = stringResource(R.string.live_radio_search_hint),
                            style = AuraType.RowTitle,
                            color = AuraPalette.OnGroundMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
            }
        },
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * Owner 2026-12-12 («C · Dial»): the six categories as ONE glass segmented control, each an icon over its label; the chosen
 * one filled with the mock's green and a white edge.
 */
@Composable
private fun AuraLiveRadioCategoryDial(
    selected: RadioCategory,
    onSelect: (RadioCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(AuraGlassCorner)
    val cellShape = RoundedCornerShape(AuraGlassCorner - 5.dp)
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, shape)
            .padding(5.dp),
    ) {
        RadioCategory.entries.forEach { category ->
            val on = category == selected
            val label = categoryLabel(category)
            val ink = if (on) Color.White else AuraPalette.OnGround.copy(alpha = 0.85f)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(cellShape)
                    .then(
                        if (on) {
                            Modifier
                                .background(AURA_RADIO_DIAL_ON)
                                .border(1.5.dp, Color.White.copy(alpha = 0.85f), cellShape)
                        } else {
                            Modifier
                        },
                    )
                    // `selectable` carries Role.Tab itself: an outer clickable's Role.Button overrode the semantics' role.
                    .selectable(selected = on, role = Role.Tab, onClick = { onSelect(category) })
                    .padding(horizontal = 2.dp, vertical = 6.dp),
            ) {
                Icon(
                    painter = painterResource(radioCategoryGlyph(category)),
                    contentDescription = null,
                    tint = ink,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = AuraType.RowSubtitle.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold),
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 11.sp),
                )
            }
        }
    }
}

/** The chosen category's fill in «C · Dial»: the mock's green, beta5's fourth station ground. */
private val AURA_RADIO_DIAL_ON = RadioCoverBases[3]

/**
 * «País: España» under the dial while «Mundial» is chosen: one glass row with the globe and a chevron; it opens the picker.
 * Row 1114: Podcasts «C · Dial» draws its «Lo más escuchado en: País» with it ([title] and [hint] its own).
 */
@Composable
internal fun AuraLiveRadioCountryRow(
    country: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.live_radio_worldwide_country, country),
    hint: String = stringResource(R.string.live_radio_worldwide_country_hint),
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .auraGlassSegment(first = true, last = true)
            .auraClickableInternal(onClick = onClick, contentDescription = title)
            .heightIn(min = AuraGlassRowMinHeight)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.White.copy(alpha = 0.16f)),
        ) {
            Icon(
                painter = painterResource(radioCategoryGlyph(RadioCategory.Worldwide)),
                contentDescription = null,
                tint = AuraPalette.OnGround,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                // Two lines: the country is the row's information and goes last («Lo más escuchado en: Estados Unidos»).
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hint,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Icon(
            imageVector = AuraIcons.ChevronRight,
            contentDescription = null,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** A group's heading in «C · Dial»: small capitals in grey, just inside the glass group under it. */
@Composable
private fun AuraLiveRadioGroupLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
        color = AuraPalette.OnGroundMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER + 6.dp, end = AURA_BITCHORD_GUTTER + 6.dp, top = 14.dp, bottom = 7.dp),
    )
}

private fun radioCategoryGlyph(category: RadioCategory): Int = when (category) {
    RadioCategory.Popular -> R.drawable.trending_up
    RadioCategory.Music -> R.drawable.music_note
    RadioCategory.Rock -> R.drawable.star
    RadioCategory.Jazz -> R.drawable.mic
    RadioCategory.News -> R.drawable.radio
    RadioCategory.Worldwide -> R.drawable.globe
}

/**
 * A station's artwork: beta5's fetched cover filling the square, else its logo whole and centred on a light plate (a favicon is
 * a small logo, not a cover — stretched it would blur). Owner 2026-12-12: never an empty square — the station's initials on its
 * own colour ([LiveRadioCoverGround]'s, never the playing cover's) until a picture has loaded, and for good when none does.
 */
@Composable
private fun AuraLiveRadioArt(station: RadioStation, coverUrl: String?, size: Dp, shape: Shape, modifier: Modifier = Modifier) {
    val sources = remember(coverUrl, station.safeFaviconUrl) {
        listOfNotNull(coverUrl?.takeIf { it.isNotBlank() }, station.safeFaviconUrl.takeIf { it.isNotBlank() }).distinct()
    }
    var tried by remember(sources) { mutableIntStateOf(0) }
    val url = sources.getOrNull(tried)
    var ink by remember(url) { mutableStateOf<RadioLogoInk?>(null) }
    val loaded = ink != null
    val fullBleed = radioCoverIsFullBleed(url)
    val context = LocalContext.current
    val model = remember(url, fullBleed) {
        if (url == null || fullBleed) url else ImageRequest.Builder(context).data(url).allowHardware(false).build()
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(radioCoverBrush(station.name)),
    ) {
        if (!loaded) {
            Text(
                text = radioCoverMark(station.name),
                style = if (size < 96.dp) AuraType.RowTitle.copy(fontWeight = FontWeight.Bold) else AuraType.ScreenTitle,
                color = Color.White.copy(alpha = 0.92f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (!fullBleed && ink == RadioLogoInk.DARK) {
            Box(Modifier.fillMaxSize().background(AURA_RADIO_LOGO_PLATE))
        }
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                contentScale = if (fullBleed) ContentScale.Crop else ContentScale.Fit,
                onSuccess = { state ->
                    val read = if (fullBleed) RadioLogoInk.DARK else radioLogoInkOf(state.result.image)
                    if (read == RadioLogoInk.EMPTY) tried++ else ink = read
                },
                onError = { tried++ },
                modifier = if (fullBleed) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier
                        .size(size * 0.62f)
                        .clip(RoundedCornerShape(size * 0.12f))
                },
            )
        }
    }
}

/** What a loaded station logo shows: dark ink (it goes on the light plate), only light ink (it stays on its colour), or nothing. */
internal enum class RadioLogoInk { DARK, LIGHT, EMPTY }

/** Reads a loaded logo once, on a 24×24 grid, so a blank or white-on-clear favicon never leaves an empty square. */
private fun radioLogoInkOf(image: coil3.Image): RadioLogoInk = runCatching {
    val source = image.toBitmap()
    val bitmap = if (source.config == android.graphics.Bitmap.Config.HARDWARE) source.copy(android.graphics.Bitmap.Config.ARGB_8888, false) else source
    val grid = 24
    val pixels = IntArray(grid * grid) { i ->
        bitmap.getPixel((i % grid) * (bitmap.width - 1) / (grid - 1), (i / grid) * (bitmap.height - 1) / (grid - 1))
    }
    radioLogoInk(pixels)
}.getOrDefault(RadioLogoInk.DARK)

/** [RadioLogoInk] of ARGB pixels: visible pixels that are not near-white are ink; a picture that is all near-white or all clear is empty. */
internal fun radioLogoInk(pixels: IntArray): RadioLogoInk {
    if (pixels.isEmpty()) return RadioLogoInk.EMPTY
    var dark = 0
    var light = 0
    for (p in pixels) {
        if ((p ushr 24) < 64) continue
        val nearWhite = (p shr 16 and 0xFF) >= 230 && (p shr 8 and 0xFF) >= 230 && (p and 0xFF) >= 230
        if (nearWhite) light++ else dark++
    }
    val min = maxOf(1, pixels.size * 3 / 200)
    return when {
        dark >= min -> RadioLogoInk.DARK
        light >= min && light < pixels.size * 9 / 10 -> RadioLogoInk.LIGHT
        else -> RadioLogoInk.EMPTY
    }
}

/** The plate under a station's logo: Apple Music's light card, so a dark logo reads (a logo drawn white is rare in favicons). */
private val AURA_RADIO_LOGO_PLATE = Color(0xFFF5F5F7)

/** The station's line under its name: country · quality, as the rows of [LiveRadioScreen]. */
private fun RadioStation.auraSubtitle(): String = listOfNotNull(
    country.takeIf { it.isNotBlank() },
    qualityLabel.takeIf { it.isNotBlank() },
).joinToString(" · ")

/** The heart of a station, the same toggle as [LiveRadioStationRow]'s. */
@Composable
private fun AuraLiveRadioHeart(favorited: Boolean, onToggleFavorite: () -> Unit, modifier: Modifier = Modifier) {
    AuraIconButton(
        icon = if (favorited) AuraIcons.HeartFilled else AuraIcons.Heart,
        contentDescription = stringResource(if (favorited) R.string.action_remove_like else R.string.action_like),
        onClick = onToggleFavorite,
        tint = if (favorited) AuraPalette.Teal else AuraPalette.OnGroundMuted,
        modifier = modifier,
    )
}

/**
 * A recent station in «C · Dial»'s strip: the rounded-square logo with the name under it. The «sonando» bars and the heart
 * the shelf card had stay, as small badges on the logo's corners.
 */
@Composable
private fun AuraLiveRadioRecentTile(
    station: RadioStation,
    coverUrl: String?,
    favorited: Boolean,
    enabled: Boolean,
    active: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    revista: Boolean = false,
) {
    val heartLabel = stringResource(if (favorited) R.string.action_remove_like else R.string.action_like)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            // Row 1120 («D · Revista»): round logos of 64 dp.
            .width(if (revista) 70.dp else 64.dp)
            .clip(AuraShapes.Highlight)
            .auraClickableInternal(onClick = onPlay, enabled = enabled, contentDescription = station.name),
    ) {
        Box {
            AuraLiveRadioArt(
                station = station,
                coverUrl = coverUrl,
                size = if (revista) 64.dp else 56.dp,
                shape = if (revista) CircleShape else RoundedCornerShape(12.dp),
            )
            if (active) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(3.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                ) {
                    AuraPlayingBars(isPlaying = isPlaying)
                }
            }
            // Fresh review: a 36 dp touch box (the old card's heart was a full icon button) around the 24 dp badge.
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 3.dp, y = 3.dp)
                    .size(36.dp)
                    .clip(CircleShape)
                    .auraClickableInternal(onClick = onToggleFavorite, contentDescription = heartLabel),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                ) {
                    Icon(
                        imageVector = if (favorited) AuraIcons.HeartFilled else AuraIcons.Heart,
                        contentDescription = heartLabel,
                        tint = if (favorited) AuraPalette.Teal else AuraPalette.OnGround,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = station.name,
            style = AuraType.RowSubtitle.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold),
            color = if (active) AuraPalette.Teal else AuraPalette.OnGround,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        // Fresh review: the old recents card showed «país · códec / kbps»; hiding it would lose it.
        val subtitle = remember(station) { station.auraSubtitle() }
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = AuraType.RowSubtitle.copy(fontSize = 10.sp, lineHeight = 13.sp),
                color = AuraPalette.OnGroundMuted,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * A station of a glass group (favourites, the list): a 40 dp logo, the name over «país · códec / kbps», the «sonando» bars and
 * the heart at its end; [first] / [last] round the group's ends, a hairline separates the rest.
 */
@Composable
private fun AuraLiveRadioRow(
    station: RadioStation,
    coverUrl: String?,
    favorited: Boolean,
    enabled: Boolean,
    active: Boolean,
    isPlaying: Boolean,
    first: Boolean,
    last: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
    revista: Boolean = false,
    showCountry: Boolean = true,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(horizontal = AURA_BITCHORD_GUTTER)
            .fillMaxWidth()
            .auraGlassSegment(first = first, last = last, dividerInset = 12.dp)
            .auraClickableInternal(onClick = onPlay, enabled = enabled, contentDescription = station.name)
            .heightIn(min = AuraGlassRowMinHeight)
            .padding(start = 12.dp, end = 4.dp, top = 7.dp, bottom = 7.dp),
    ) {
        AuraLiveRadioArt(
            station = station,
            coverUrl = coverUrl,
            size = if (revista) 42.dp else 40.dp,
            shape = RoundedCornerShape(if (revista) 9.dp else 8.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = station.name,
                style = AuraType.RowTitle,
                color = if (active) AuraPalette.Teal else AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Row 1120 («D · Revista»): the tags under the name (after the country where the group does not say it); the
            // quality goes to the right.
            val subtitle = remember(station, revista, showCountry) {
                if (revista) station.auraRevistaSubtitle(showCountry) else station.auraSubtitle()
            }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (revista) AuraLiveRadioQuality(station, Modifier.padding(start = 8.dp))
        if (active) {
            Spacer(Modifier.width(8.dp))
            AuraPlayingBars(isPlaying = isPlaying)
        }
        AuraLiveRadioHeart(favorited = favorited, onToggleFavorite = onToggleFavorite)
    }
}

/** Row 1120 (owner 2026-12-13, «D · Revista»): «Radio» enormous (46), shrinking before it is cut with a large system font. */
@Composable
private fun AuraLiveRadioRevistaTitle(title: String) {
    Text(
        text = title,
        style = AuraType.ScreenTitle.copy(fontSize = 46.sp, lineHeight = 52.sp, fontWeight = FontWeight.Black, letterSpacing = (-1).sp),
        color = AuraPalette.OnGround,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 46.sp),
        modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 8.dp, bottom = 14.dp),
    )
}

/** Row 1120 («D · Revista»): a section's big heading («Favoritas», «Recientes», «Estaciones»), [sub] beside it in grey. */
@Composable
private fun AuraLiveRadioRevistaHeading(text: String, sub: String? = null) {
    val muted = AuraPalette.OnGroundMuted
    val label = remember(text, sub, muted) {
        buildAnnotatedString {
            append(text)
            if (!sub.isNullOrBlank()) {
                append("  ")
                withStyle(SpanStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.sp, color = muted)) { append(sub) }
            }
        }
    }
    Text(
        text = label,
        style = AuraType.ScreenTitle.copy(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp),
        color = AuraPalette.OnGround,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER + 2.dp, end = AURA_BITCHORD_GUTTER, top = 20.dp, bottom = 9.dp),
    )
}

/**
 * Row 1120 («D · Revista»): the six categories as a 3×2 grid of colour tiles in place of the dial — each in its fixed
 * [radioCategoryAccent] (never the playing cover's: row 1078), the glyph at the top end, the name at the bottom; the chosen one
 * with a brighter edge and ✓, and «Mundial» with the chosen country under its name. The same choice as the dial: tabs of one group.
 */
@Composable
private fun AuraLiveRadioCategoryTiles(
    selected: RadioCategory,
    worldwideCountry: String?,
    onSelect: (RadioCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Every tile is as tall as the name plus the country line need at the system's font size, so a row stays even.
    val textBlock = with(LocalDensity.current) { 24.sp.toDp() + 14.sp.toDp() }
    val tileMin = maxOf(84.dp, 24.dp + 22.dp + textBlock)
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup(),
    ) {
        RadioCategory.entries.chunked(3).forEach { rowCategories ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                rowCategories.forEach { category ->
                    AuraLiveRadioCategoryTile(
                        category = category,
                        on = category == selected,
                        country = worldwideCountry?.takeIf { category == RadioCategory.Worldwide },
                        minHeight = tileMin,
                        onClick = { onSelect(category) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/**
 * Owner 2026-12-16 («¿Puedes cambiar los estilos de los botones de la radio a estos?», with a mock): each category in its own
 * colour ([radioCategoryAccent]) — a translucent tint that deepens toward the bottom end, a soft glow of the colour at the top
 * start drawn as a radial gradient (no blur: static, cached per size, the same in lean mode and every light tier), a 1 dp edge
 * in a lighter tint, the glyph in that tint at the top end and the name in white at the bottom start. The chosen one has a
 * brighter edge and a ✓ badge in its colour at the top start.
 */
@Composable
private fun AuraLiveRadioCategoryTile(
    category: RadioCategory,
    on: Boolean,
    country: String?,
    minHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = radioCategoryAccent(category)
    val light = remember(accent) { lerp(accent, Color.White, 0.35f) }
    val ground = remember(accent) {
        Brush.linearGradient(
            listOf(accent.copy(alpha = 0.34f), lerp(accent, AURA_RADIO_TILE_DEEP, 0.72f).copy(alpha = 0.62f)),
        )
    }
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .heightIn(min = minHeight)
            .clip(shape)
            .drawWithCache {
                val glow = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(size.width * 0.2f, size.height * 0.25f),
                    radius = maxOf(size.width, size.height) * 0.62f,
                )
                onDrawBehind {
                    // Opaque card first (row 1421): the page ground behind takes the playing cover's colour (row 1078).
                    drawRect(AURA_RADIO_TILE_DEEP)
                    drawRect(ground)
                    drawRect(glow)
                }
            }
            .border(if (on) 2.dp else 1.dp, light.copy(alpha = if (on) 0.95f else 0.5f), shape)
            // `selectable` carries Role.Tab itself (row 1105: an outer clickable's Role.Button overrode the semantics' role).
            .selectable(selected = on, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(
            painter = painterResource(radioCategoryGlyph(category)),
            contentDescription = null,
            tint = light,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(22.dp),
        )
        if (on) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(light),
            ) {
                Icon(
                    imageVector = AuraIcons.Check,
                    contentDescription = null,
                    tint = lerp(accent, AURA_RADIO_TILE_DEEP, 0.8f),
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(top = 22.dp),
        ) {
            Text(
                text = categoryLabel(category),
                style = AuraType.RowTitle.copy(fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = 20.sp),
            )
            if (country != null) {
                Text(
                    text = country,
                    style = AuraType.RowSubtitle.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
                    color = Color.White.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.5.sp),
                )
            }
        }
    }
}

/** Owner 2026-12-16 (the mock): one fixed colour per category — never the playing cover's (row 1078). */
private fun radioCategoryAccent(category: RadioCategory): Color = when (category) {
    RadioCategory.Popular -> Color(0xFFB04FE0)
    RadioCategory.Music -> Color(0xFF22B5BD)
    RadioCategory.Rock -> Color(0xFFE0483F)
    RadioCategory.Jazz -> Color(0xFF3FB866)
    RadioCategory.News -> Color(0xFF5D5CE6)
    RadioCategory.Worldwide -> Color(0xFFE89A2A)
}

/** Row 1120 («D · Revista»): a country's heading in the list — its flag, its name and how many of its stations are listed. */
@Composable
private fun AuraLiveRadioCountryGroupLabel(group: RadioCountryGroup) {
    val muted = AuraPalette.OnGroundMuted
    val count = group.stations.size
    val label = remember(group.flag, group.name, count, muted) {
        buildAnnotatedString {
            group.flag?.let { flag ->
                append(flag)
                append(" ")
            }
            append(group.name)
            append("  ")
            withStyle(SpanStyle(color = muted)) { append(count.toString()) }
        }
    }
    Text(
        text = label,
        style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold),
        color = AuraPalette.OnGround,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER + 6.dp, end = AURA_BITCHORD_GUTTER + 6.dp, top = 12.dp, bottom = 6.dp),
    )
}

/** The deep end of a «D · Revista» tile's gradient (the mock's 45 % of the category's colour over the night ground). */
private val AURA_RADIO_TILE_DEEP = Color(0xFF06121A)

/** The ink on white in «D · Revista» (the ✓ of the chosen tile and the «Escuchar» pill): the mock's dark teal. */
private val AURA_RADIO_PILL_INK = Color(0xFF123A48)

/**
 * Row 1120 («D · Revista»): the last station heard (the first of the recents) as an editorial strip — its big logo, the name in
 * large, «flag country · codec / kbps», «▶ Escuchar» and the heart. While it is the one on it says «Sonando ahora» and the pill
 * «En directo», with ⏸ that pauses it (▶ resumes) as the mini player's button does.
 */
@Composable
private fun AuraLiveRadioRevistaStrip(
    station: RadioStation,
    coverUrl: String?,
    favorited: Boolean,
    enabled: Boolean,
    active: Boolean,
    isPlaying: Boolean,
    onListen: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val live = active && isPlaying
    val kicker = stringResource(if (live) R.string.live_radio_now_playing else R.string.live_radio_last_played)
    val pillText = stringResource(if (live) R.string.live_radio_live else R.string.live_radio_listen)
    val actionLabel = when {
        !active -> pillText
        isPlaying -> stringResource(R.string.pause)
        else -> stringResource(R.string.play)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AuraGlassCorner))
            .auraGlassSegment(first = true, last = true),
    ) {
        AuraLiveRadioArt(station = station, coverUrl = coverUrl, size = 118.dp, shape = RectangleShape)
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 4.dp),
        ) {
            Text(
                text = kicker.uppercase(),
                style = AuraType.RowSubtitle.copy(fontSize = 10.5.sp, lineHeight = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
                color = AuraPalette.Teal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.5.sp),
            )
            Text(
                text = station.name,
                style = AuraType.RowTitle.copy(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black),
                color = AuraPalette.OnGround,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
            val line = remember(station) {
                listOfNotNull(radioFlagEmoji(station.countryCode), station.auraSubtitle().takeIf { it.isNotBlank() }).joinToString(" ")
            }
            if (line.isNotBlank()) {
                Text(
                    text = line,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // A 48 dp touch box around the white pill.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .heightIn(min = 48.dp)
                        .clip(AuraShapes.Pill)
                        .auraClickableInternal(onClick = onListen, enabled = enabled, contentDescription = actionLabel),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(AuraShapes.Pill)
                            .background(Color.White)
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Icon(
                            imageVector = if (active && isPlaying) AuraIcons.Pause else AuraIcons.Play,
                            contentDescription = null,
                            tint = AURA_RADIO_PILL_INK,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = pillText,
                            style = AuraType.RowTitle.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.ExtraBold),
                            color = AURA_RADIO_PILL_INK,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AuraLiveRadioHeart(favorited = favorited, onToggleFavorite = onToggleFavorite)
            }
        }
    }
}

/** Row 1120 («D · Revista»): a station's quality at a row's end — the codec over its kbps (the same fields as [RadioStation.qualityLabel]). */
@Composable
private fun AuraLiveRadioQuality(station: RadioStation, modifier: Modifier = Modifier) {
    val codec = station.codec.trim().takeIf { it.isNotBlank() && !it.equals("UNKNOWN", ignoreCase = true) }
    val kbps = station.bitrateKbps.takeIf { it > 0 }?.let { "$it kbps" }
    if (codec == null && kbps == null) return
    Column(
        horizontalAlignment = Alignment.End,
        modifier = modifier.widthIn(max = 84.dp),
    ) {
        if (codec != null) {
            Text(
                text = codec,
                style = AuraType.RowSubtitle.copy(fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.ExtraBold),
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 12.sp),
            )
        }
        if (kbps != null) {
            Text(
                text = kbps,
                style = AuraType.RowSubtitle.copy(fontSize = 10.5.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold),
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 10.5.sp),
            )
        }
    }
}

/** The line under a station's name in «D · Revista»: the country where nothing above says it, then its tags as they come. */
private fun RadioStation.auraRevistaSubtitle(showCountry: Boolean): String = listOfNotNull(
    country.trim().takeIf { showCountry && it.isNotBlank() },
    tags.map { it.trim() }.filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() },
).joinToString(" · ")

/** A country's stations in «D · Revista»'s list: its flag (if its code is ISO), its name in the app's language, in list order. */
private class RadioCountryGroup(val key: String, val flag: String?, val name: String, val stations: List<RadioStation>)

/** Groups [stations] by country in the order each country first appears, keeping the list's order inside each group. */
private fun radioCountryGroups(stations: List<RadioStation>, locale: Locale, unknown: String): List<RadioCountryGroup> {
    val byKey = LinkedHashMap<String, MutableList<RadioStation>>()
    stations.forEach { station -> byKey.getOrPut(radioCountryKey(station)) { mutableListOf() }.add(station) }
    return byKey.map { (key, members) ->
        val first = members.first()
        val code = radioIsoCountryCode(first.countryCode)
        val name = code?.let { iso -> Locale("", iso).getDisplayCountry(locale).takeIf { it.isNotBlank() && !it.equals(iso, ignoreCase = true) } }
            ?: first.country.trim().ifBlank { unknown }
        RadioCountryGroup(key = key, flag = code?.let(::radioFlagEmoji), name = name, stations = members)
    }
}

private fun radioCountryKey(station: RadioStation): String =
    radioIsoCountryCode(station.countryCode)
        ?: station.country.trim().lowercase(Locale.ROOT).let { if (it.isBlank()) "-" else "n:$it" }

private fun radioIsoCountryCode(code: String): String? =
    code.trim().uppercase(Locale.ROOT).takeIf { it.length == 2 && it.all { c -> c in 'A'..'Z' } }

/** A two-letter ISO country code as its flag: the two regional-indicator symbols (the system's emoji font draws them). */
private fun radioFlagEmoji(code: String): String? = radioIsoCountryCode(code)?.let { iso ->
    buildString { iso.forEach { appendCodePoint(0x1F1E6 + (it - 'A')) } }
}
