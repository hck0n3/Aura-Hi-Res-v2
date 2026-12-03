package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.NovedadesShelves
import iad1tya.echo.music.ui.newui.SeenWhenVisible
import iad1tya.echo.music.ui.newui.novedadesVisitEnds
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.viewmodels.NovedadesViewModel

/**
 * Novedades on the TV, laid out like the TV Inicio: the focused release's cover faded behind, its title at the top left, and
 * the shelves below — «Lanzamientos recientes» (the release radar, the same rows as the Aura tab) and «Próximamente» (OK
 * opens the album when YouTube has it, a long press saves it for the release day). The radar rules are the Aura tab's: a
 * release counts as seen when its card is on screen ([SeenWhenVisible]) and the visit ends when this entry leaves the stack.
 */
@Composable
internal fun TvNovedadesScreen(
    navController: NavController,
    viewModel: NovedadesViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()
    val radar by viewModel.radarReleases.collectAsState()
    val upcoming by viewModel.upcoming.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()

    // Row 675: the visit ends only once this entry is off the back stack (an album opened on top is not leaving).
    val visitEntryId = (LocalLifecycleOwner.current as? NavBackStackEntry)?.id
    DisposableEffect(Unit) {
        onDispose {
            if (novedadesVisitEnds(visitEntryId, navController.currentBackStack.value.map { it.id })) viewModel.endRadarVisit()
        }
    }

    // The radar rows as album cards, built exactly as the Aura tab builds them.
    val releases = remember(radar) {
        radar.mapNotNull { r ->
            val browse = r.playId.ifBlank { return@mapNotNull null }
            AlbumItem(
                browseId = browse,
                playlistId = "",
                title = r.title,
                artists = listOf(Artist(name = r.artist, id = r.artistId.ifEmpty { null })),
                year = runCatching { r.releaseDate.year }.getOrNull(),
                thumbnail = r.artworkUri ?: "",
                description = NovedadesShelves.typeHint(r.type),
            )
        }.distinctBy { it.id }
    }
    val upcomingShown = remember(upcoming, releases) {
        val taken = releases.mapTo(HashSet()) { it.id }
        upcoming.filter { it.id !in taken }
    }

    val offline = rememberOfflineState()
    var focusedTile by remember { mutableStateOf<TvTile?>(null) }
    val heroTile = rememberTvDebounced(focusedTile)
    memory.RestoreFocus(ready = releases.isNotEmpty() || upcomingShown.isNotEmpty() || !isRefreshing)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Ground),
    ) {
        TvBackdrop(url = heroTile?.artworkUrl, modifier = Modifier.tvBleedUnderTopBar())
        Column(Modifier.fillMaxSize()) {
            TvHero(tile = heroTile, modifier = Modifier.height(180.dp))
            if (offline.offline) {
                TvMessage(stringResource(R.string.offline_auto_novedades))
                return@Column
            }
            LazyColumn(
                state = rememberLazyListState(),
                contentPadding = PaddingValues(bottom = 48.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(memory.fallback)
                    .focusRestorer(),
            ) {
                item(key = "tv_nov_refresh") {
                    Row(Modifier.padding(horizontal = TvSpacing.Edge, vertical = 8.dp)) {
                        TvChip(
                            text = stringResource(R.string.refresh),
                            selected = isRefreshing,
                            onClick = { ActionLog.tap(ActionId.TV_NOV_REFRESH); viewModel.refreshByUser() },
                        )
                    }
                }
                if (releases.isNotEmpty()) {
                    item(key = "tv_nov_recent") {
                        TvShelf(
                            title = stringResource(R.string.novedades_recent_releases),
                            modifier = Modifier.padding(bottom = TvSpacing.ShelfGap),
                        ) {
                            items(releases, key = { it.id }) { album ->
                                val tile = album.toTvTile(kinds)
                                SeenWhenVisible(album.id, viewModel::markReleaseShown) {
                                    TvCard(
                                        tile = tile,
                                        memory = memory,
                                        active = mediaMetadata?.album?.id == album.id,
                                        onFocused = { focusedTile = tile },
                                        onClick = { ActionLog.tap(ActionId.NOV_OPEN); actions.openYt(album) },
                                        onLongClick = { ActionLog.tap(ActionId.NOV_MENU); actions.menuYt(album) },
                                    )
                                }
                            }
                        }
                    }
                }
                if (upcomingShown.isNotEmpty()) {
                    item(key = "tv_nov_upcoming") {
                        TvShelf(
                            title = stringResource(R.string.novedades_coming_soon),
                            modifier = Modifier.padding(bottom = TvSpacing.ShelfGap),
                        ) {
                            items(upcomingShown, key = { it.id }) { item ->
                                val tile = TvTile(
                                    key = item.id,
                                    title = item.title,
                                    subtitle = if (item.presaved) {
                                        tvSubtitle(item.artistName, stringResource(R.string.action_presaved))
                                    } else {
                                        item.artistName
                                    },
                                    artworkUrl = item.artworkUri,
                                )
                                TvCard(
                                    tile = tile,
                                    memory = memory,
                                    active = item.presaved,
                                    onFocused = { focusedTile = tile },
                                    onClick = {
                                        ActionLog.tap(ActionId.NOV_UPCOMING_OPEN)
                                        item.youtubeBrowseId?.let { navController.navigate("album/$it") }
                                    },
                                    onLongClick = { ActionLog.tap(ActionId.NOV_PRESAVE); viewModel.togglePresave(item) },
                                )
                            }
                        }
                    }
                }
                if (releases.isEmpty() && upcomingShown.isEmpty() && !isRefreshing) {
                    item(key = "tv_nov_empty") {
                        Box(Modifier.padding(top = 24.dp), contentAlignment = Alignment.Center) {
                            TvMessage(stringResource(R.string.novedades_caught_up))
                        }
                    }
                }
            }
        }
    }
}
