package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import iad1tya.echo.music.ui.screens.Screens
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
            .tvDownTo(memory.music) { listState.firstVisibleItemIndex == 0 }
            .tvGround(),
    ) {
        TvNovedadesBackdrop(focus)
        if (offline.offline) {
            Box(Modifier.fillMaxSize().tvCoverWash(wash)) { TvMessage(stringResource(R.string.offline_auto_novedades)) }
            return@Box
        }
        // Row 968: every entry checks whether the radar is stale, as on the phone; past the offline return.
        LaunchedEffect(Unit) { viewModel.onScreenEntered() }
        val weekList = radarList?.takeIf { radarListSongs.isNotEmpty() }
        CompositionLocalProvider(LocalTvLargeCards provides true) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .tvCoverWash(wash)
                    .focusRequester(memory.fallback)
                    .focusRestorer(),
            ) {
                item(key = TV_NOV_RECENT) {
                    TvPage(
                        state = listState,
                        key = TV_NOV_RECENT,
                        hero = {
                            Column(Modifier.fillMaxSize().padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp, bottom = 12.dp)) {
                                TvNovedadesTitle(focus, featuredTile, Modifier.weight(1f, fill = false).fillMaxWidth(0.66f))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(top = 14.dp).tvTop(memory).focusGroup(),
                                ) {
                                    if (featured != null) {
                                        val playingFeatured = isPlaying && mediaMetadata?.album?.id == featured.id
                                        TvAccentPill(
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
                                    if (weekList != null) {
                                        val listTitle = stringResource(R.string.radar_playlist_title)
                                        TvPillButton(
                                            text = listTitle,
                                            icon = AuraIcons.Play,
                                            onClick = {
                                                ActionLog.tap(ActionId.TV_NOV_RADAR_LIST_PLAY)
                                                auraPlayAllSongs(playerConnection, listTitle, radarListSongs)
                                            },
                                        )
                                    }
                                }
                            }
                        },
                    ) {
                        if (weekList != null || releases.isNotEmpty()) {
                            TvShelf(title = stringResource(R.string.tv_new_from_artists), modifier = Modifier.tvMusic(memory.music).focusGroup()) {
                                // Registry 998: «Radar de novedades», as on the phone: OK opens the list, its ▶ above plays it.
                                if (weekList != null) {
                                    item(key = weekList.id) {
                                        val tile = weekList.toTvTile(kinds).copy(title = stringResource(R.string.radar_playlist_title))
                                        TvColourCard(
                                            title = tile.title,
                                            look = TvRadarLook,
                                            covers = radarListSongs.mapNotNull { it.song.thumbnailUrl?.takeIf(String::isNotBlank) }.distinct().take(3),
                                            coverSize = 84.dp,
                                            note = pluralStringResource(R.plurals.n_song, radarListSongs.size, radarListSongs.size),
                                            style = TvType.Poster.copy(fontSize = 20.sp),
                                            modifier = Modifier
                                                .size(TvLargeCardWidth * 2 + TvLargeCardGap, TvLargeCardWidth)
                                                .tvRemembered(memory, tile.key),
                                            onFocused = { memory.key = tile.key; focus.value = tile },
                                            onClick = {
                                                ActionLog.tap(ActionId.TV_NOV_RADAR_LIST_OPEN)
                                                navController.navigate("local_playlist/${RadarPlaylist.PLAYLIST_ID}")
                                            },
                                        )
                                    }
                                }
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
                        // Row 970: not before the database's first answer (the starting empty lists are not an empty radar).
                        if (releases.isEmpty() && upcomingShown.isEmpty() && !isRefreshing && loaded) {
                            // Row 968: «Estás al día» only when the radar had releases and all were seen and played (row 674), as on
                            // the phone; a radar that never had any says so, with the hint.
                            Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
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
                if (upcomingShown.isNotEmpty()) {
                    item(key = TV_NOV_UPCOMING) {
                        TvPage(listState, TV_NOV_UPCOMING, hero = { TvNovedadesHero(focus) }) {
                            TvShelf(title = stringResource(R.string.novedades_coming_soon)) {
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
                }
            }
        }
        TvMoreHint(listState, Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = TvPageFoot), down = true)
    }
}

private const val TV_NOV_RECENT = "tv_nov_recent"
private const val TV_NOV_UPCOMING = "tv_nov_upcoming"

/** The first page's title: the focused release, or the newest one while the remote is elsewhere. */
@Composable
private fun TvNovedadesTitle(focus: State<TvTile?>, featured: TvTile?, modifier: Modifier) {
    val tile = rememberTvDebounced(focus.value) ?: featured
    Column(modifier) {
        TvKicker(stringResource(R.string.tv_new_just_out))
        TvFitText(
            text = tile?.title ?: stringResource(Screens.Novedades.titleId),
            style = TvType.Page.copy(fontSize = 48.sp),
            modifier = Modifier.weight(1f, fill = false).padding(top = 2.dp),
            min = 18.sp,
            lines = 2,
        )
        if (!tile?.subtitle.isNullOrBlank()) {
            TvFitText(tile?.subtitle.orEmpty(), TvType.PlayerArtist, Modifier.padding(top = 4.dp), color = TvColors.OnGroundMuted)
        }
    }
}

/** Novedades' backdrop: the focused card's artwork once the focus rests; reads the focus HERE, not in the screen. */
@Composable
private fun TvNovedadesBackdrop(focus: State<TvTile?>) {
    val focusedTile = focus.value
    val heroTile = rememberTvDebounced(focusedTile)
    val art = rememberTvSongTile(heroTile)?.artworkUrl
    // Row 2380: while a song's cover is looked for, the picture before stays.
    var before by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(art) { if (art != null) before = art }
    TvBackdrop(url = art ?: before.takeIf { heroTile?.artworkUrl != null }, modifier = Modifier.tvBleedUnderTopBar())
}

/** Novedades' hero text, following the same rested focus. */
@Composable
private fun TvNovedadesHero(focus: State<TvTile?>) {
    TvHero(tile = rememberTvDebounced(focus.value))
}
