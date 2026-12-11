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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveRadioScreen(
    navController: NavController,
    viewModel: LiveRadioViewModel = hiltViewModel(),
) {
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
                    // As a New UI bottom-tab root, previous is another tab — no back chevron (owner bar order).
                    // The glass-mini shortcut still pushes over a detail screen; then back stays.
                    val prev = navController.previousBackStackEntry?.destination?.route
                    val tabRoots = setOf(
                        Screens.Home.route,
                        Screens.Novedades.route,
                        Screens.Radio.route,
                        Screens.Library.route,
                        Screens.Search.route,
                        Screens.ListenTogether.route,
                    )
                    if (prev != null && prev !in tabRoots) {
                        IconButton(onClick = {
                            ActionLog.tap(ActionId.RADIO_BACK)
                            navController.navigateUp()
                        }) {
                            Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                        }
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
