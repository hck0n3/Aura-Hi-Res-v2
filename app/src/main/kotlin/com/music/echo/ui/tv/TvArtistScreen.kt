package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.playback.queues.YouTubeQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.screens.artist.ArtistDiscography
import iad1tya.echo.music.ui.screens.artist.ArtistSectionBuffer
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.ArtistViewModel

/**
 * The artist page on the TV (the reference): on the LEFT the round portrait, the name, the listeners line and the buttons
 * (Siguiendo / Seguir, radio, shuffle, more, the big play); on the RIGHT chips (Todo + each section of the page) over the
 * page's shelves. The same [ArtistViewModel] as the phone: the follow toggle, YouTube's play / shuffle / radio endpoints, the
 * sections and each section's «ver todo» (YouTube's own list, or the discography reconciliation) are the phone's calls.
 */
@Composable
internal fun TvArtistScreen(
    navController: NavController,
    viewModel: ArtistViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val artistPage = viewModel.artistPage
    val libraryArtist by viewModel.libraryArtist.collectAsState()
    val subscribed by viewModel.isSubscribed.collectAsState()
    val allLibrarySongs by viewModel.allLibrarySongs.collectAsState()
    val hasFailed by viewModel.hasFailed.collectAsState()
    var chip by rememberSaveable { mutableIntStateOf(0) }

    val name = artistPage?.artist?.title ?: libraryArtist?.artist?.name ?: ""
    val portrait = artistPage?.artist?.thumbnail ?: libraryArtist?.artist?.thumbnailUrl
    val sections = artistPage?.sections.orEmpty()
        .map { it to ArtistDiscography.dedupe(it.items) }
        .filter { it.second.isNotEmpty() }
    val playing = isPlaying && mediaMetadata?.artists?.any { it.id == viewModel.artistId } == true
    memory.RestoreFocus(ready = artistPage != null || libraryArtist != null || hasFailed)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvColors.Ground),
    ) {
        TvBackdrop(url = portrait, widthFraction = 0.55f, heightFraction = 0.7f, modifier = Modifier.tvBleedUnderTopBar())
        Row(Modifier.fillMaxSize()) {
            // ── LEFT: who it is and what to do ──
            Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier
                    .fillMaxWidth(0.34f)
                    .fillMaxHeight()
                    .padding(start = TvSpacing.Edge, end = 24.dp, bottom = 24.dp),
            ) {
                AuraCover(
                    thumbnailUrl = portrait,
                    size = 180.dp,
                    seed = viewModel.artistId,
                    shape = CircleShape,
                    decodeTo = TV_CARD_DECODE_PX,
                )
                Spacer(Modifier.height(18.dp))
                Text(name, style = TvType.Title, color = TvColors.OnGround, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = artistPage?.monthlyListenerCount ?: artistPage?.subscriberCountText
                if (!meta.isNullOrBlank()) {
                    Text(meta, style = TvType.Body, color = TvColors.OnGroundMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(20.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TvPillButton(
                        text = stringResource(if (subscribed) R.string.subscribed else R.string.subscribe),
                        icon = if (subscribed) AuraIcons.Check else AuraIcons.Plus,
                        active = subscribed,
                        onClick = { ActionLog.tap(ActionId.TV_ART_FOLLOW); viewModel.toggleSubscription() },
                    )
                    artistPage?.artist?.shuffleEndpoint?.let { endpoint ->
                        TvCircleButton(
                            icon = AuraIcons.Shuffle,
                            contentDescription = stringResource(R.string.shuffle),
                            onClick = { ActionLog.tap(ActionId.TV_ART_SHUFFLE); playerConnection.playQueue(YouTubeQueue(endpoint)) },
                        )
                    }
                    artistPage?.artist?.radioEndpoint?.let { endpoint ->
                        TvCircleButton(
                            icon = AuraIcons.Radio,
                            contentDescription = stringResource(R.string.radio),
                            onClick = { ActionLog.tap(ActionId.TV_ART_RADIO); playerConnection.playQueue(YouTubeQueue(endpoint)) },
                        )
                    }
                    artistPage?.artist?.let { item ->
                        TvCircleButton(
                            icon = AuraIcons.More,
                            contentDescription = stringResource(R.string.more_options),
                            onClick = {
                                ActionLog.tap(ActionId.TV_ART_MENU)
                                menuState.show { YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss) }
                            },
                        )
                    }
                    val playEndpoint = artistPage?.artist?.playEndpoint
                        ?: artistPage?.artist?.shuffleEndpoint
                        ?: artistPage?.artist?.radioEndpoint
                    if (playEndpoint != null || allLibrarySongs.isNotEmpty()) {
                        TvPlayButton(
                            playing = playing,
                            contentDescription = stringResource(if (playing) R.string.pause else R.string.play),
                            playIcon = AuraIcons.Play,
                            pauseIcon = AuraIcons.Pause,
                            modifier = Modifier.focusRequester(memory.fallback),
                            onClick = {
                                ActionLog.tap(ActionId.TV_ART_PLAY)
                                when {
                                    playing -> playerConnection.togglePlayPause()
                                    playEndpoint != null -> playerConnection.playQueue(YouTubeQueue(playEndpoint))
                                    // Offline / a library-only artist: their songs in the library.
                                    else -> playerConnection.playQueue(
                                        ListQueue(title = name, items = allLibrarySongs.map { it.toMediaItem() }),
                                    )
                                }
                            },
                        )
                    }
                }
                if (allLibrarySongs.isNotEmpty()) {
                    Spacer(Modifier.height(14.dp))
                    // Row 673: «Tu biblioteca» on an artist (likes and own playlists only).
                    TvPillButton(
                        text = stringResource(R.string.your_library),
                        icon = AuraIcons.Library,
                        onClick = {
                            ActionLog.tap(ActionId.TV_ART_LIBRARY)
                            navController.navigate("artist/${viewModel.artistId}/songs?ownLibrary=true")
                        },
                    )
                }
                if (hasFailed && artistPage == null) {
                    Spacer(Modifier.height(14.dp))
                    TvPillButton(
                        text = stringResource(R.string.retry),
                        onClick = { ActionLog.tap(ActionId.TV_ART_RETRY); viewModel.fetchArtistsFromYTM() },
                    )
                }
            }

            // ── RIGHT: chips and shelves ──
            Column(Modifier.fillMaxSize()) {
                if (sections.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(start = 8.dp, end = TvSpacing.Edge, top = 12.dp, bottom = 12.dp),
                        modifier = Modifier.focusRestorer(),
                    ) {
                        item(key = "all") {
                            TvChip(
                                text = stringResource(R.string.filter_all),
                                selected = chip == 0,
                                onClick = { ActionLog.tap(ActionId.TV_ART_CHIP); chip = 0 },
                            )
                        }
                        itemsIndexed(sections, key = { i, _ -> "chip_$i" }) { i, (section, _) ->
                            TvChip(
                                text = section.title,
                                selected = chip == i + 1,
                                onClick = { ActionLog.tap(ActionId.TV_ART_CHIP); chip = i + 1 },
                            )
                        }
                    }
                }
                LazyColumn(
                    state = rememberLazyListState(),
                    contentPadding = PaddingValues(bottom = 48.dp),
                    modifier = Modifier.fillMaxSize().focusRestorer(),
                ) {
                    sections.forEachIndexed { index, (section, sectionItems) ->
                        if (chip != 0 && chip != index + 1) return@forEachIndexed
                        item(key = "section_$index") {
                            Column(Modifier.padding(bottom = TvSpacing.ShelfGap)) {
                                Text(
                                    text = section.title,
                                    style = TvType.Shelf,
                                    color = TvColors.OnGround,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 8.dp, bottom = 12.dp),
                                )
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(TvSpacing.CardGap),
                                    contentPadding = PaddingValues(start = 8.dp, end = TvSpacing.Edge, top = 8.dp, bottom = 8.dp),
                                    modifier = Modifier.fillMaxWidth().focusRestorer(),
                                ) {
                                    items(sectionItems, key = { it.id }) { yt ->
                                        TvCard(
                                            tile = yt.toTvTile(kinds),
                                            memory = memory,
                                            active = yt.id == mediaMetadata?.id || yt.id == mediaMetadata?.album?.id,
                                            onClick = { ActionLog.tap(ActionId.TV_ART_ITEM); actions.openYt(yt) },
                                            onLongClick = { ActionLog.tap(ActionId.TV_ART_ITEM_MENU); actions.menuYt(yt) },
                                        )
                                    }
                                    item(key = "see_all") {
                                        TvSeeAllCard(
                                            onClick = {
                                                ActionLog.tap(ActionId.TV_ART_SEE_ALL)
                                                // The Aura artist page's «ver todos», term for term (AuraArtistScreen.kt).
                                                val more = section.moreEndpoint
                                                if (more != null) {
                                                    navController.navigate(
                                                        "artist/${viewModel.artistId}/items" +
                                                            "?browseId=${more.browseId}&params=${more.params}",
                                                    )
                                                } else if (sectionItems.all { it is AlbumItem }) {
                                                    ArtistSectionBuffer.open(section.title, sectionItems)
                                                    navController.navigate(
                                                        "artist/${viewModel.artistId}/items" +
                                                            "?browseId=${ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID}_$index",
                                                    )
                                                } else {
                                                    ArtistSectionBuffer.open(section.title, sectionItems)
                                                    navController.navigate("artist_section_buffer")
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (artistPage == null && !hasFailed) {
                        item(key = "loading") { TvMessage(stringResource(R.string.tv_loading)) }
                    }
                }
            }
        }
    }
}
