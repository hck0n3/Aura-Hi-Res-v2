package iad1tya.echo.music.ui.tv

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
import androidx.compose.runtime.State
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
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
import iad1tya.echo.music.releaseradar.RadarPlaylist
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.NovedadesShelves
import iad1tya.echo.music.ui.newui.SeenWhenVisible
import iad1tya.echo.music.ui.newui.auraPlayAllSongs
import iad1tya.echo.music.ui.newui.novedadesPlayRelease
import iad1tya.echo.music.ui.newui.novedadesVisitEnds
import iad1tya.echo.music.ui.newui.rememberNovedadesToday
import iad1tya.echo.music.ui.newui.upcomingStatusLabel
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberOfflineState
import iad1tya.echo.music.viewmodels.NovedadesViewModel

/**
 * Novedades on the TV, laid out like the TV Inicio: the focused release's cover faded behind, its title at the top left, and
 * the shelves below — «Lanzamientos recientes» (the release radar, the same rows as the Aura tab) and «Próximamente» (row
 * 969: OK does nothing — nothing is out yet to open —, a long press is «Guardar al estrenarse»). The radar rules are the Aura
 * tab's: a release counts as seen when its card is on screen ([SeenWhenVisible]) and the visit ends when this entry leaves the
 * stack.
 */
@Composable
internal fun TvNovedadesScreen(
    navController: NavController,
    viewModel: NovedadesViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val actions = rememberTvItemActions(navController)
    val menuState = LocalMenuState.current
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()
    val radar by viewModel.radarReleases.collectAsState()
    val radarCaughtUp by viewModel.radarCaughtUp.collectAsState()
    val upcoming by viewModel.upcoming.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val loaded by viewModel.loaded.collectAsState()
    val radarList by viewModel.radarPlaylist.collectAsState()
    val radarListSongs by viewModel.radarPlaylistSongs.collectAsState()
    // «Próximamente» by today's date, which turns at midnight on an open Novedades and on every resume (as on the phone).
    val today = rememberNovedadesToday()
    LaunchedEffect(today) { viewModel.onDayChanged(today) }

    // Row 675: the visit ends only once this entry is off the back stack (an album opened on top is not leaving).
    val visitEntryId = (LocalLifecycleOwner.current as? NavBackStackEntry)?.id
    // Owner 2026-12-21: the Novedades tab's dot (NovedadesDot) — on screen, nothing here is news any more.
    DisposableEffect(Unit) {
        iad1tya.echo.music.releaseradar.NovedadesDot.markVisited(context)
        onDispose { iad1tya.echo.music.releaseradar.NovedadesDot.markVisited(context) }
    }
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
    // The focused card, WRITTEN by the cards and READ only by the backdrop and the hero: a D-pad move recomposes those two.
    val focus = remember { mutableStateOf<TvTile?>(null) }
    // Row 966: a card gone from the shelves (hidden with «No recomendar» from its long press) leaves the hero and the backdrop
    // too; the next card the remote rests on fills them again.
    LaunchedEffect(releases, upcomingShown) {
        val key = focus.value?.key ?: return@LaunchedEffect
        if (releases.none { it.id == key } && upcomingShown.none { it.id == key }) focus.value = null
    }
    memory.RestoreFocus(ready = releases.isNotEmpty() || upcomingShown.isNotEmpty() || !isRefreshing)
    // The tab pressed again: back to the top, the remote on its first row («Reproducir» / «Actualizar»).
    val listState = rememberLazyListState()
    memory.ScrollToTopOnReselect(navController) { listState.animateScrollToItem(0) }
    // The featured release, as on the Aura Novedades (its hero is the first of the radar): «Reproducir» plays it, and the
    // backdrop shows it while that button has the remote.
    val featured = releases.firstOrNull()
    val featuredTile = featured?.toTvTile(kinds)
    val wash = rememberTvPlayingTint()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .tvGround(),
    ) {
        TvNovedadesBackdrop(focus)
        Column(Modifier.fillMaxSize().tvCoverWash(wash)) {
            TvNovedadesHero(focus, Modifier.height(180.dp))
            if (offline.offline) {
                TvMessage(stringResource(R.string.offline_auto_novedades))
                return@Column
            }
            // Row 968: every entry checks whether the radar is stale, as on the phone; past the offline return.
            LaunchedEffect(Unit) { viewModel.onScreenEntered() }
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 48.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(memory.fallback)
                    .focusRestorer(),
            ) {
                item(key = "tv_nov_refresh") {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = TvSpacing.Edge, vertical = 8.dp).tvTop(memory),
                    ) {
                        if (featured != null) {
                            val playingFeatured = isPlaying && mediaMetadata?.album?.id == featured.id
                            TvPillButton(
                                text = stringResource(if (playingFeatured) R.string.pause else R.string.play),
                                icon = if (playingFeatured) AuraIcons.Pause else AuraIcons.Play,
                                modifier = Modifier.onFocusChanged { if (it.isFocused) focus.value = featuredTile },
                                onClick = {
                                    ActionLog.tap(ActionId.TV_NOV_PLAY)
                                    if (featured.id == mediaMetadata?.album?.id) {
                                        playerConnection.togglePlayPause()
                                    } else {
                                        novedadesPlayRelease(featured, scope, context, playerConnection)
                                    }
                                },
                            )
                        }
                        TvChip(
                            text = stringResource(R.string.refresh),
                            selected = isRefreshing,
                            onClick = { ActionLog.tap(ActionId.TV_NOV_REFRESH); viewModel.refreshByUser() },
                        )
                    }
                }
                // Registry 998: «Radar de novedades», as on the phone: OK opens the list, ▶ plays it.
                val weekList = radarList
                if (weekList != null && radarListSongs.isNotEmpty()) {
                    item(key = "tv_nov_radar_list") {
                        val listTitle = stringResource(R.string.radar_playlist_title)
                        TvShelf(
                            title = listTitle,
                            modifier = Modifier.padding(bottom = TvSpacing.ShelfGap),
                            onPlayAll = {
                                ActionLog.tap(ActionId.TV_NOV_RADAR_LIST_PLAY)
                                auraPlayAllSongs(playerConnection, listTitle, radarListSongs)
                            },
                        ) {
                            item(key = weekList.id) {
                                val tile = weekList.toTvTile(kinds).copy(title = listTitle)
                                TvCard(
                                    tile = tile,
                                    memory = memory,
                                    onFocused = { focus.value = tile },
                                    onClick = {
                                        ActionLog.tap(ActionId.TV_NOV_RADAR_LIST_OPEN)
                                        navController.navigate("local_playlist/${RadarPlaylist.PLAYLIST_ID}")
                                    },
                                )
                            }
                        }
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
                                        onFocused = { focus.value = tile },
                                        onClick = { ActionLog.tap(ActionId.NOV_OPEN); actions.openYt(album) },
                                        onLongClick = {
                                            ActionLog.tap(ActionId.NOV_MENU)
                                            menuState.show {
                                                YouTubeAlbumMenu(
                                                    albumItem = album,
                                                    navController = navController,
                                                    onDismiss = menuState::dismiss,
                                                    dropArtistToo = true,
                                                )
                                            }
                                        },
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
                                // Owner 2026-12-03: «Próximamente · fecha» / «No disponible aún», as on the Aura card.
                                val status = key(today) { upcomingStatusLabel(item) }
                                val tile = TvTile(
                                    key = item.id,
                                    title = item.title,
                                    subtitle = if (item.presaved) {
                                        tvSubtitle(tvSubtitle(item.artistName, status), stringResource(R.string.action_presaved))
                                    } else {
                                        tvSubtitle(item.artistName, status)
                                    },
                                    artworkUrl = item.artworkUri,
                                )
                                TvCard(
                                    tile = tile,
                                    memory = memory,
                                    active = item.presaved,
                                    onFocused = { focus.value = tile },
                                    // Row 969: OK does nothing visible (the card is not a button on the phone either).
                                    onClick = {},
                                    onLongClick = { ActionLog.tap(ActionId.NOV_PRESAVE); viewModel.togglePresave(item) },
                                )
                            }
                        }
                    }
                }
                // Row 970: not before the database's first answer (the starting empty lists are not an empty radar).
                if (releases.isEmpty() && upcomingShown.isEmpty() && !isRefreshing && loaded) {
                    item(key = "tv_nov_empty") {
                        // Row 968: «Estás al día» only when the radar had releases and all were seen and played (row 674), as on
                        // the phone; a radar that never had any says so, with the hint.
                        Column(Modifier.padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (radarCaughtUp) {
                                TvMessage(stringResource(R.string.novedades_caught_up))
                            } else {
                                TvMessage(stringResource(R.string.release_radar_empty))
                                TvMessage(stringResource(R.string.novedades_empty_hint))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Novedades' backdrop: the focused card's artwork once the focus rests; reads the focus HERE, not in the screen. */
@Composable
private fun TvNovedadesBackdrop(focus: State<TvTile?>) {
    val focusedTile = focus.value
    val heroTile = rememberTvDebounced(focusedTile)
    TvBackdrop(url = heroTile?.artworkUrl, modifier = Modifier.tvBleedUnderTopBar())
}

/** Novedades' hero text, following the same rested focus. */
@Composable
private fun TvNovedadesHero(focus: State<TvTile?>, modifier: Modifier) {
    TvHero(tile = rememberTvDebounced(focus.value), modifier = modifier)
}
