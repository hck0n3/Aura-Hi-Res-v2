package iad1tya.echo.music.ui.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.CountryCodeToName
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.podcast.PodcastEpisode
import iad1tya.echo.music.podcast.PodcastRegionByLocation
import iad1tya.echo.music.podcast.PodcastShow
import iad1tya.echo.music.podcast.toMediaMetadata
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.PodcastViewModel
import kotlinx.coroutines.delay

/** The full «Podcasts» page (its search and the region of the charts), opened from «Buscar» of the TV page. */
internal const val TV_PODCASTS_MANAGE_ROUTE = "tv_podcasts_manage"

/**
 * «Podcasts» on the TV (route `podcasts?feedUrl=…`): the catalogue as TV shelves («Continuar escuchando», «Tus podcasts» and one
 * per category) and a show as the TV list page (its cover, «Guardar» and the episodes). Same [PodcastViewModel], queues and
 * resume points as the phone page; its search and its region stay on the full page behind «Buscar». Back from a show opened
 * here returns to the shelves, as the phone page's arrow; a show opened from Inicio or Buscar goes back where it came from.
 */
@Composable
internal fun TvPodcastScreen(
    navController: NavController,
    viewModel: PodcastViewModel = hiltViewModel(),
) {
    val selectedShow by viewModel.selectedShow.collectAsState()
    var openedHere by rememberSaveable { mutableStateOf(false) }
    var pickingRegion by rememberSaveable { mutableStateOf(false) }
    // The shelves keep their scroll and remembered card while a show or the region list covers them: Atrás lands where it left.
    val catalogueState = rememberSaveableStateHolder()
    val show = selectedShow
    BackHandler(enabled = show != null && openedHere) {
        ActionLog.tap(ActionId.PODCAST_SHOW_BACK)
        openedHere = false
        viewModel.closeShow()
    }
    BackHandler(enabled = show == null && pickingRegion) {
        ActionLog.tap(ActionId.PODCAST_REGION_CLOSE)
        pickingRegion = false
    }
    when {
        show != null -> TvPodcastShowPage(viewModel, show)
        pickingRegion -> TvPodcastRegionPage(viewModel) { pickingRegion = false }
        else -> catalogueState.SaveableStateProvider("tv_podcasts_catalogue") {
            TvPodcastCatalogue(navController, viewModel, onPickRegion = { pickingRegion = true }) { picked ->
                openedHere = true
                viewModel.openShow(picked)
            }
        }
    }
}

@Composable
private fun TvPodcastCatalogue(
    navController: NavController,
    viewModel: PodcastViewModel,
    onPickRegion: () -> Unit,
    onOpenShow: (PodcastShow) -> Unit,
) {
    val playerConnection = LocalPlayerConnection.current
    val trending by viewModel.trending.collectAsState()
    val pinned by viewModel.pinned.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val region by viewModel.region.collectAsState()
    val memory = rememberTvFocusMemory()
    memory.RestoreFocus(ready = true)
    val continueList = progress.values
        .filter { !it.finished && it.title.isNotBlank() && it.positionMs > 0 }
        .sortedByDescending { it.updatedAt }
        .take(15)
    val wash = rememberTvPlayingTint()
    LazyColumn(
        state = rememberLazyListState(),
        contentPadding = PaddingValues(bottom = 48.dp),
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .tvCoverWash(wash)
            .focusRestorer(),
    ) {
        item(key = "tv_podcasts_header") {
            Text(
                text = stringResource(R.string.podcasts),
                style = TvType.Title,
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp, bottom = 12.dp),
            )
        }
        item(key = "tv_podcasts_search") {
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, bottom = TvSpacing.ShelfGap),
            ) {
                // Both pills are remembered as the cards are: Atrás from the full page or the region list lands on the pill left
                // (setRegion empties the category shelves, so a remembered card there would be gone).
                TvPillButton(
                    text = stringResource(R.string.search),
                    icon = AuraIcons.Search,
                    modifier = Modifier.focusRequester(memory.fallback).tvRemembered(memory, "tv_podcasts_search"),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_MANAGE)
                        memory.key = "tv_podcasts_search"
                        navController.navigate(TV_PODCASTS_MANAGE_ROUTE)
                    },
                )
                // The phone page's region row: the charts' country, and where it is changed.
                TvPillButton(
                    text = "Lo más escuchado en: ${CountryCodeToName[region.uppercase()] ?: region.uppercase()}",
                    modifier = Modifier.tvRemembered(memory, "tv_podcasts_region"),
                    onClick = { ActionLog.tap(ActionId.PODCAST_REGION); memory.key = "tv_podcasts_region"; onPickRegion() },
                )
            }
        }
        if (continueList.isNotEmpty()) {
            item(key = "tv_podcasts_continue") {
                TvShelf(title = stringResource(R.string.tv_podcasts_continue), modifier = Modifier.padding(bottom = TvSpacing.ShelfGap)) {
                    items(continueList, key = { it.audioUrl }) { p ->
                        TvCard(
                            tile = TvTile(p.audioUrl, p.title, "▶ min ${p.positionMs / 60000} · ${p.showTitle}", p.artworkUrl),
                            memory = memory,
                            onClick = {
                                ActionLog.tap(ActionId.PODCAST_CONTINUE)
                                val md = MediaMetadata(
                                    id = p.audioUrl,
                                    title = p.title,
                                    artists = listOf(MediaMetadata.Artist(null, p.showTitle)),
                                    duration = (p.durationMs / 1000).toInt(),
                                    thumbnailUrl = p.artworkUrl,
                                )
                                playerConnection?.playQueue(
                                    ListQueue(
                                        title = p.showTitle,
                                        items = listOf(md.toMediaItem()),
                                        startIndex = 0,
                                        position = p.positionMs,
                                    ),
                                )
                            },
                        )
                    }
                }
            }
        }
        if (pinned.isNotEmpty()) {
            item(key = "tv_podcasts_pinned") {
                TvShelf(title = stringResource(R.string.home_your_podcasts), modifier = Modifier.padding(bottom = TvSpacing.ShelfGap)) {
                    items(pinned.distinctBy { it.id }, key = { it.id }) { show ->
                        TvCard(
                            tile = TvTile(show.id, show.title, show.author, show.artworkUrl),
                            memory = memory,
                            onClick = { ActionLog.tap(ActionId.PODCAST_OPEN_SHOW); onOpenShow(show) },
                        )
                    }
                }
            }
        }
        viewModel.categories.forEach { cat ->
            val list = trending[cat]
            if (!list.isNullOrEmpty()) {
                item(key = "tv_podcasts_cat_${cat.genreId}") {
                    TvShelf(title = cat.name, modifier = Modifier.padding(bottom = TvSpacing.ShelfGap)) {
                        items(list, key = { it.id }) { show ->
                            TvCard(
                                tile = TvTile("${cat.genreId}/${show.id}", show.title, show.author, show.artworkUrl),
                                memory = memory,
                                onClick = { ActionLog.tap(ActionId.PODCAST_OPEN_SHOW); onOpenShow(show) },
                            )
                        }
                    }
                }
            }
        }
        if (viewModel.loadingTrending && trending.isEmpty()) {
            item(key = "tv_podcasts_loading") { TvMessage(stringResource(R.string.tv_loading)) }
        }
    }
}

/**
 * The region of the charts as the phone page's list («Región de los podcasts»: «Según tu ubicación», Estados
 * Unidos, then every country). OK sets it (the charts reload, as on the phone) and goes back to the shelves; the remote starts on the current one.
 */
@Composable
private fun TvPodcastRegionPage(viewModel: PodcastViewModel, onDone: () -> Unit) {
    val region by viewModel.pickedRegion.collectAsState()
    val regions = remember {
        (listOf(PodcastRegionByLocation, "us" to "Estados Unidos") + CountryCodeToName.toList().map { it.first.lowercase() to it.second })
            .distinctBy { it.first }
    }
    val start = remember { regions.indexOfFirst { it.first == region }.coerceAtLeast(0) }
    val current = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        repeat(TV_FOCUS_RESTORE_ATTEMPTS) {
            if (tvRequestFocus(current)) return@LaunchedEffect
            delay(50)
        }
    }
    LazyColumn(
        state = rememberLazyListState(initialFirstVisibleItemIndex = start),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp, bottom = 48.dp),
        modifier = Modifier
            .fillMaxSize()
            .tvGround(),
    ) {
        item(key = "tv_podcasts_region_title") {
            Text("Región de los podcasts", style = TvType.Title, color = TvColors.OnGround, modifier = Modifier.padding(bottom = 4.dp))
        }
        itemsIndexed(regions, key = { _, r -> r.first }) { index, (code, name) ->
            TvChip(
                text = name,
                selected = code == region,
                modifier = if (index == start) Modifier.focusRequester(current) else Modifier,
                onClick = {
                    ActionLog.tap(ActionId.PODCAST_REGION_PICK)
                    viewModel.setRegion(code)
                    onDone()
                },
            )
        }
    }
}

@Composable
private fun TvPodcastShowPage(viewModel: PodcastViewModel, show: PodcastShow) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val episodes by viewModel.episodes.collectAsState()
    val progress by viewModel.progress.collectAsState()
    val pinned by viewModel.pinned.collectAsState()
    val showPinned = pinned.any { it.id == show.id }
    val memory = rememberTvFocusMemory()
    memory.RestoreFocus(ready = true)
    // The phone page's episode tap: the show's episodes as the queue, from this one, at its resume point.
    val onPlay: (PodcastEpisode) -> Unit = { ep ->
        val resumeMs = progress[ep.id]?.takeIf { !it.finished }?.positionMs ?: 0L
        val globalIndex = episodes.indexOfFirst { it.id == ep.id }
        viewModel.recordPlay(ep, show.feedUrl, show.artworkUrl)
        playerConnection.playQueue(
            ListQueue(
                title = show.title,
                items = episodes.map { it.toMediaMetadata().toMediaItem() },
                startIndex = globalIndex.coerceAtLeast(0),
                position = resumeMs,
            ),
        )
    }

    TvCollectionLayout(
        coverUrl = show.artworkUrl,
        seed = show.id,
        title = show.title,
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = show.author.takeIf { it.isNotBlank() },
        backdropUrl = show.artworkUrl,
        memory = memory,
        actions = {
            TvPlayButton(
                playing = false,
                contentDescription = stringResource(R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                place = memory.play,
                onClick = {
                    ActionLog.tap(ActionId.PODCAST_EPISODE)
                    episodes.firstOrNull()?.let(onPlay)
                },
            )
            TvCircleButton(
                icon = if (showPinned) AuraIcons.HeartFilled else AuraIcons.Heart,
                contentDescription = stringResource(R.string.save),
                active = showPinned,
                onClick = { ActionLog.tap(ActionId.PODCAST_SHOW_PIN); viewModel.togglePin(show) },
            )
        },
        content = {
            when {
                viewModel.loadingEpisodes && episodes.isEmpty() ->
                    item(key = "tv_podcast_loading") { TvMessage(stringResource(R.string.tv_loading)) }
                episodes.isEmpty() ->
                    item(key = "tv_podcast_failed") { TvMessage(stringResource(R.string.aura_pane_load_failed)) }
            }
            items(episodes, key = { it.id }) { ep ->
                val prog = progress[ep.id]
                val meta = buildString {
                    ep.episode?.let { append("Ep. $it") }
                    ep.durationSec?.let {
                        if (isNotEmpty()) append(" · ")
                        append("${it / 60} min")
                    }
                }
                val state = when {
                    prog?.finished == true -> "✓"
                    prog != null && prog.positionMs > 0 -> "▶ min ${prog.positionMs / 60000}"
                    else -> null
                }
                TvTrackRow(
                    title = ep.title,
                    subtitle = listOfNotNull(meta.takeIf { it.isNotBlank() }, state).joinToString(" · "),
                    thumbnailUrl = ep.artworkUrl ?: show.artworkUrl,
                    seed = ep.id,
                    saved = false,
                    active = ep.audioUrl == mediaMetadata?.id,
                    modifier = Modifier.tvRemembered(memory, ep.id),
                    onClick = {
                        ActionLog.tap(ActionId.PODCAST_EPISODE)
                        memory.key = ep.id
                        onPlay(ep)
                    },
                    onLongClick = {},
                )
            }
        },
    )
}
