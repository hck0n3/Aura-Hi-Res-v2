package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.feature.radio.LiveRadioViewModel
import iad1tya.echo.music.feature.radio.RadioCategory
import iad1tya.echo.music.feature.radio.RadioStation
import iad1tya.echo.music.feature.radio.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.AuraTopAppBar
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.ui.newui.AURA_BITCHORD_GUTTER
import iad1tya.echo.music.ui.newui.AURA_BITCHORD_ROW_ART
import iad1tya.echo.music.ui.newui.AuraBitChordHomeScope
import iad1tya.echo.music.ui.newui.AuraBitChordPageTitle
import iad1tya.echo.music.ui.newui.AuraFrostedTopBar
import iad1tya.echo.music.ui.newui.AuraIconButton
import iad1tya.echo.music.ui.newui.AuraIconGlyph
import iad1tya.echo.music.ui.newui.AuraPlayingBars
import iad1tya.echo.music.ui.newui.AuraSectionHeader
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraShelf
import iad1tya.echo.music.ui.newui.AuraTopFadeBlur
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.AuraWidthClass
import iad1tya.echo.music.ui.newui.auraBitChordCardShape
import iad1tya.echo.music.ui.newui.auraBitChordContentPadding
import iad1tya.echo.music.ui.newui.auraBitChordRowArtShape
import iad1tya.echo.music.ui.newui.auraClickableInternal
import iad1tya.echo.music.ui.newui.auraScreenBackground
import iad1tya.echo.music.ui.newui.auraTopBarContentPadding
import iad1tya.echo.music.ui.newui.auraTopFadeSource
import iad1tya.echo.music.ui.newui.auraWindowInfo
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale
import iad1tya.echo.music.ui.newui.rememberAuraTopFadeHazeState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveRadioScreen(
    navController: NavController,
    viewModel: LiveRadioViewModel = hiltViewModel(),
) {
    // Owner 2026-12-12 («radio está básica y simple»): the new design draws Inicio's page; the TV and the previous design keep this one.
    if (rememberAuraNewHomeScale() != null) {
        AuraLiveRadioPage(navController, viewModel)
        return
    }
    val state by viewModel.state.collectAsState()
    val playerConnection = LocalPlayerConnection.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val isGuest = listenTogetherManager?.let { it.isInRoom && !it.isHost } ?: false
    val skin = rememberAuraPanelSkin()
    val ground = if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.surface

    LaunchedEffect(Unit) { viewModel.activate() }

    val listState = rememberLazyListState()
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

    Scaffold(
        containerColor = ground,
        topBar = {
            AuraTopAppBar(
                title = {
                    Text(
                        stringResource(R.string.live_radio),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        ActionLog.tap(ActionId.RADIO_BACK)
                        navController.navigateUp()
                    }) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ground,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(ground)
                .padding(padding),
        ) {
            LiveRadioSearchField(
                query = state.query,
                onQueryChange = viewModel::setQuery,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
            if (state.query.isBlank()) {
                LiveRadioCategoryRow(
                    selected = state.category,
                    onSelect = viewModel::selectCategory,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )
            }
            when {
                state.loading && state.stations.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                state.error && state.stations.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(stringResource(R.string.live_radio_error))
                        TextButton(onClick = {
                            ActionLog.tap(ActionId.RADIO_RETRY)
                            viewModel.retry()
                        }) {
                            Text(stringResource(R.string.retry))
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(bottom = 96.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        if (state.query.isBlank() && state.favorites.isNotEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.live_radio_favorites),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(state.favorites, key = { "fav-${it.uuid}" }) { station ->
                                LiveRadioStationRow(
                                    station = station,
                                    favorited = true,
                                    enabled = !isGuest,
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
                            item { Spacer(Modifier.height(8.dp)) }
                        }
                        if (state.query.isBlank() && state.recent.isNotEmpty() && state.favorites.isEmpty()) {
                            item {
                                Text(
                                    text = stringResource(R.string.live_radio_recent),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                            items(state.recent.take(8), key = { "recent-${it.uuid}" }) { station ->
                                LiveRadioStationRow(
                                    station = station,
                                    favorited = station.uuid.lowercase() in state.favoriteIds,
                                    enabled = !isGuest,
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
                        item {
                            Text(
                                text = stringResource(R.string.live_radio_stations),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                        if (state.stations.isEmpty() && !state.loading) {
                            item {
                                Text(
                                    text = stringResource(R.string.no_results_found),
                                    modifier = Modifier.padding(16.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        items(state.stations, key = { it.uuid }) { station ->
                            LiveRadioStationRow(
                                station = station,
                                favorited = station.uuid.lowercase() in state.favoriteIds,
                                enabled = !isGuest,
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
                        if (state.loadingMore) {
                            item {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    Alignment.Center,
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                }
                            }
                        }
                    }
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
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(14.dp)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { inner ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(shape)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = AuraIcons.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            stringResource(R.string.live_radio_search_hint),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    onSelect: (RadioCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RadioCategory.entries.forEach { category ->
            FilterChip(
                selected = category == selected,
                onClick = {
                    ActionLog.tap(ActionId.RADIO_CATEGORY)
                    onSelect(category)
                },
                label = { Text(categoryLabel(category)) },
            )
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
private fun LiveRadioStationRow(
    station: RadioStation,
    favorited: Boolean,
    enabled: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onPlay)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        AsyncImage(
            model = station.safeFaviconUrl.takeIf { it.isNotBlank() },
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(48.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = station.name,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                imageVector = if (favorited) AuraIcons.HeartFilled else AuraIcons.Heart,
                contentDescription = stringResource(
                    if (favorited) R.string.action_remove_like else R.string.action_like,
                ),
                tint = if (favorited) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ── The new design ────────────────────────────────────────────────────────────────────────────────

/**
 * Owner 2026-12-12 («radio está básica y simple… bonito y premium como la página de inicio»): the same stations, search,
 * categories, favourites, recent stations, paging, retry and guest rule as [LiveRadioScreen], on Inicio's page — the cover's
 * ground, BitChord's big title and frosted bar, the request bar's look for the search, the favourites and the recent stations as
 * Inicio's large-cover shelves, the categories as colour tiles and the station playing marked with the «sonando» bars.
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
    val cardWidth = AURA_RADIO_CARD * (rememberAuraNewHomeScale() ?: 1f)
    val title = stringResource(R.string.live_radio)

    LaunchedEffect(Unit) { viewModel.activate() }

    val listState = rememberLazyListState()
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

    val topFadeHaze = rememberAuraTopFadeHazeState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .auraScreenBackground(bloom, intensity = 1f),
    ) {
        val insets = LocalPlayerAwareWindowInsets.current.asPaddingValues()
        AuraBitChordHomeScope(enabled = true, phone = phone) {
            LazyColumn(
                state = listState,
                contentPadding = auraBitChordContentPadding(insets, auraTopBarContentPadding()),
                modifier = Modifier
                    .fillMaxSize()
                    .auraTopFadeSource(topFadeHaze),
            ) {
                item(key = "radio_title", contentType = "radio_title") {
                    AuraBitChordPageTitle(title, bottom = 14.dp)
                }
                item(key = "radio_search", contentType = "radio_search") {
                    AuraLiveRadioSearchBar(
                        query = state.query,
                        onQueryChange = viewModel::setQuery,
                        modifier = Modifier.padding(horizontal = AURA_BITCHORD_GUTTER, vertical = 4.dp),
                    )
                }
                if (state.query.isBlank()) {
                    item(key = "radio_categories", contentType = "radio_categories") {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = AURA_BITCHORD_GUTTER),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 14.dp, bottom = 4.dp),
                        ) {
                            items(RadioCategory.entries, key = { it.name }) { category ->
                                AuraLiveRadioCategoryTile(
                                    label = categoryLabel(category),
                                    seed = category.name,
                                    selected = category == state.category,
                                    onClick = {
                                        ActionLog.tap(ActionId.RADIO_CATEGORY)
                                        viewModel.selectCategory(category)
                                    },
                                )
                            }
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
                        if (state.query.isBlank() && state.favorites.isNotEmpty()) {
                            item(key = "radio_favorites", contentType = "radio_shelf") {
                                Column {
                                    AuraSectionHeader(title = stringResource(R.string.live_radio_favorites))
                                    AuraShelf {
                                        items(state.favorites, key = { "fav-${it.uuid}" }) { station ->
                                            AuraLiveRadioCard(
                                                station = station,
                                                width = cardWidth,
                                                favorited = true,
                                                enabled = !isGuest,
                                                active = isActive(station),
                                                isPlaying = isPlaying,
                                                onPlay = { play(station) },
                                                onToggleFavorite = { toggleFavorite(station) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (state.query.isBlank() && state.recent.isNotEmpty() && state.favorites.isEmpty()) {
                            item(key = "radio_recent", contentType = "radio_shelf") {
                                Column {
                                    AuraSectionHeader(title = stringResource(R.string.live_radio_recent))
                                    AuraShelf {
                                        items(state.recent.take(8), key = { "recent-${it.uuid}" }) { station ->
                                            AuraLiveRadioCard(
                                                station = station,
                                                width = cardWidth,
                                                favorited = station.uuid.lowercase() in state.favoriteIds,
                                                enabled = !isGuest,
                                                active = isActive(station),
                                                isPlaying = isPlaying,
                                                onPlay = { play(station) },
                                                onToggleFavorite = { toggleFavorite(station) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "radio_stations_header", contentType = "radio_header") {
                            AuraSectionHeader(title = stringResource(R.string.live_radio_stations))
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
                        items(state.stations, key = { it.uuid }, contentType = { "radio_station" }) { station ->
                            AuraLiveRadioRow(
                                station = station,
                                favorited = station.uuid.lowercase() in state.favoriteIds,
                                enabled = !isGuest,
                                active = isActive(station),
                                isPlaying = isPlaying,
                                onPlay = { play(station) },
                                onToggleFavorite = { toggleFavorite(station) },
                            )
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
            pageColor = { AuraPalette.GroundDrawn },
            topFadeAlpha = { 1f },
            modifier = Modifier.align(Alignment.TopCenter),
        )
        AuraFrostedTopBar(
            title = title,
            scrolled = { listState.firstVisibleItemIndex > 0 },
            onBack = {
                ActionLog.tap(ActionId.RADIO_BACK)
                navController.navigateUp()
            },
            modifier = Modifier.align(Alignment.TopCenter),
        )
    }
}

/** A shelf card's width at Inicio's regular size (its 150 dp cover card), times the user's Inicio scale. */
private val AURA_RADIO_CARD = 150.dp

/** The search, drawn as Inicio's «Pedir música» bar (AuraBitChordRequestBar): the same pill, plate, fill and edge. */
@Composable
private fun AuraLiveRadioSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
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
                    .clip(AuraShapes.Pill)
                    .background(AuraPalette.FloatingWindowPlate)
                    .background(AuraPalette.SurfaceFill)
                    .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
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

/** A category as a colour tile (Buscar's browse tiles): the label in white over its colour; the chosen one is outlined. */
@Composable
private fun AuraLiveRadioCategoryTile(
    label: String,
    seed: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    // Owner 2026-12-12 («lo más premium posible»): Buscar's solid tile (AuraGenreTile) — the name at the top, a glyph tilted
    // past the corner.
    Box(
        modifier = Modifier
            .width(132.dp)
            .height(72.dp)
            .clip(AuraShapes.Card)
            .background(AuraPalette.coverPlaceholder("live-radio-$seed"))
            .background(Color.Black.copy(alpha = if (selected) 0.05f else 0.22f))
            .then(if (selected) Modifier.border(2.dp, AuraPalette.OnGround, AuraShapes.Card) else Modifier)
            .auraClickableInternal(onClick = onClick, contentDescription = label)
            .semantics { this.selected = selected },
    ) {
        Icon(
            imageVector = AuraIcons.Radio,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.32f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = 10.dp, y = 10.dp)
                .size(52.dp)
                .graphicsLayer { rotationZ = 22f },
        )
        Text(
            text = label,
            style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 12.dp, top = 10.dp, end = 30.dp, bottom = 10.dp),
        )
    }
}

/**
 * A station's artwork: its logo, whole and centred, on a colour of its own (a station's favicon is a small logo, not a cover —
 * stretched to a whole card it would blur), or the radio glyph when it has none.
 */
@Composable
private fun AuraLiveRadioArt(station: RadioStation, size: Dp, shape: Shape, modifier: Modifier = Modifier) {
    val favicon = station.safeFaviconUrl.takeIf { it.isNotBlank() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(AuraPalette.coverPlaceholder(station.uuid)),
    ) {
        if (favicon != null) {
            AsyncImage(
                model = favicon,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(size * 0.62f)
                    .clip(RoundedCornerShape(size * 0.12f)),
            )
        } else {
            Icon(
                imageVector = AuraIcons.Radio,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.9f),
                modifier = Modifier.size(size * 0.36f),
            )
        }
    }
}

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

/** A favourite / recent station on a shelf: Inicio's cover card — the artwork, the name and its line, the heart beside them. */
@Composable
private fun AuraLiveRadioCard(
    station: RadioStation,
    width: Dp,
    favorited: Boolean,
    enabled: Boolean,
    active: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(AuraShapes.Highlight)
            .auraClickableInternal(onClick = onPlay, enabled = enabled, contentDescription = station.name),
    ) {
        Box {
            AuraLiveRadioArt(station = station, size = width, shape = auraBitChordCardShape())
            if (active) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(AuraPalette.Ground.copy(alpha = 0.72f)),
                ) {
                    AuraPlayingBars(isPlaying = isPlaying)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = station.name,
                    style = AuraType.RowTitle,
                    color = if (active) AuraPalette.Teal else AuraPalette.OnGround,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitle = remember(station) { station.auraSubtitle() }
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
            AuraLiveRadioHeart(favorited = favorited, onToggleFavorite = onToggleFavorite)
        }
    }
}

/** A station of the list: Inicio's song row (48 dp artwork, name over its line), the «sonando» bars and the heart at its end. */
@Composable
private fun AuraLiveRadioRow(
    station: RadioStation,
    favorited: Boolean,
    enabled: Boolean,
    active: Boolean,
    isPlaying: Boolean,
    onPlay: () -> Unit,
    onToggleFavorite: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .auraClickableInternal(onClick = onPlay, enabled = enabled, contentDescription = station.name)
            .padding(start = AURA_BITCHORD_GUTTER, end = 4.dp, top = 6.dp, bottom = 6.dp),
    ) {
        AuraLiveRadioArt(station = station, size = AURA_BITCHORD_ROW_ART, shape = auraBitChordRowArtShape())
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = station.name,
                style = AuraType.RowTitle,
                color = if (active) AuraPalette.Teal else AuraPalette.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val subtitle = remember(station) { station.auraSubtitle() }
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
        if (active) {
            Spacer(Modifier.width(8.dp))
            AuraPlayingBars(isPlaying = isPlaying)
        }
        AuraLiveRadioHeart(favorited = favorited, onToggleFavorite = onToggleFavorite)
    }
}
