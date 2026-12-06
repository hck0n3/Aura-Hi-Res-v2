package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.models.toMediaMetadata
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.stats.WrappedBuilder
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AlbumMenu
import iad1tya.echo.music.ui.menu.ArtistMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.auraStatsPlaySong
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.screens.OptionStats
import iad1tya.echo.music.ui.screens.statsPeriodChips
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.joinByBullet
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.viewmodels.StatsViewModel
import java.time.LocalDate
import java.time.LocalDateTime

/** The full «Estadísticas» (the listening summary sheet and «Tus hábitos»), opened from «Gestionar» of the TV page. */
internal const val TV_STATS_MANAGE_ROUTE = "tv_stats_manage"

/**
 * «Estadísticas» on the TV (route `stats`, a door of «Tu biblioteca»): the title, the period as chips (Continuo / Semanas /
 * Meses / Años, then its ranges), «Tu año en Aura» and «Tu mes», the shuffle of the most played and «Gestionar», then one TV
 * shelf each for songs, artists and albums. Same [StatsViewModel] and the same tap, menus and queues as the Aura page
 * ([auraStatsPlaySong]); the summary sheet and «Tus hábitos» stay on the full page behind «Gestionar».
 */
@Composable
internal fun TvStatsScreen(
    navController: NavController,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val memory = rememberTvFocusMemory()

    val indexChips by viewModel.indexChips.collectAsState()
    val selectedOption by viewModel.selectedOption.collectAsState()
    val mostPlayedSongs by viewModel.mostPlayedSongs.collectAsState()
    val mostPlayedSongsStats by viewModel.mostPlayedSongsStats.collectAsState()
    val mostPlayedArtists by viewModel.mostPlayedArtists.collectAsState()
    val mostPlayedAlbums by viewModel.mostPlayedAlbums.collectAsState()
    val firstEvent by viewModel.firstEvent.collectAsState()
    val songsById = remember(mostPlayedSongs) { mostPlayedSongs.associateBy { it.id } }
    val periodChips = statsPeriodChips(
        option = selectedOption,
        currentDate = LocalDateTime.now(),
        firstEventTimestamp = firstEvent?.event?.timestamp,
    )
    val modes = listOf(
        OptionStats.CONTINUOUS to stringResource(R.string.continuous),
        OptionStats.WEEKS to stringResource(R.string.weeks),
        OptionStats.MONTHS to stringResource(R.string.months),
        OptionStats.YEARS to stringResource(R.string.years),
    )
    val today = remember { LocalDate.now() }
    val wrappedYear = WrappedBuilder.yearArg(WrappedBuilder.wrappedYear(today))
    val wrappedMonth = WrappedBuilder.monthArg(WrappedBuilder.wrappedMonth(today))
    val shuffleQueueTitle = stringResource(R.string.most_played_songs)
    memory.RestoreFocus(ready = true)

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
        item(key = "tv_stats_header") {
            Text(
                text = stringResource(R.string.stats),
                style = TvType.Title,
                color = TvColors.OnGround,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp),
            )
        }
        item(key = "tv_stats_modes") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 8.dp),
                modifier = Modifier.focusRestorer(),
            ) {
                items(modes, key = { it.first.name }) { (mode, label) ->
                    TvChip(
                        text = label,
                        selected = selectedOption == mode,
                        modifier = if (mode == OptionStats.CONTINUOUS) Modifier.focusRequester(memory.fallback) else Modifier,
                        onClick = {
                            ActionLog.tap(ActionId.STATS_PERIOD_PICK)
                            // As the Aura page: switching the mode resets the index (index 0 means something else in every mode).
                            viewModel.selectedOption.value = mode
                            viewModel.indexChips.value = 0
                        },
                    )
                }
            }
        }
        if (periodChips.isNotEmpty()) {
            item(key = "tv_stats_periods") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 8.dp),
                    modifier = Modifier.focusRestorer(),
                ) {
                    items(periodChips, key = { "${selectedOption.name}_${it.first}" }) { (value, label) ->
                        TvChip(
                            text = label,
                            selected = value == indexChips,
                            onClick = { ActionLog.tap(ActionId.STATS_PERIOD_CHIP); viewModel.indexChips.value = value },
                        )
                    }
                }
            }
        }
        item(key = "tv_stats_actions") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp, bottom = TvSpacing.ShelfGap),
                modifier = Modifier.focusRestorer(),
            ) {
                item(key = "wrapped_year") {
                    TvPillButton(
                        text = stringResource(R.string.wrapped_year_title) + " " + wrappedYear,
                        onClick = { ActionLog.tap(ActionId.STATS_WRAPPED_YEAR); navController.navigateOnce("wrapped/$wrappedYear") },
                    )
                }
                item(key = "wrapped_month") {
                    TvPillButton(
                        text = stringResource(R.string.wrapped_month_title),
                        onClick = { ActionLog.tap(ActionId.STATS_WRAPPED_MONTH); navController.navigateOnce("wrapped/$wrappedMonth") },
                    )
                }
                if (mostPlayedSongs.isNotEmpty()) {
                    item(key = "shuffle") {
                        TvCircleButton(
                            icon = AuraIcons.Shuffle,
                            contentDescription = shuffleQueueTitle,
                            onClick = {
                                ActionLog.tap(ActionId.STATS_SHUFFLE)
                                playerConnection.playQueue(
                                    ListQueue(
                                        title = context.getString(R.string.most_played_songs),
                                        items = mostPlayedSongs.map { it.toMediaMetadata().toMediaItem() }.shuffled(),
                                    ),
                                )
                            },
                        )
                    }
                }
                item(key = "manage") {
                    TvPillButton(
                        text = stringResource(R.string.tv_library_manage),
                        onClick = { ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigate(TV_STATS_MANAGE_ROUTE) },
                    )
                }
            }
        }
        item(key = "tv_stats_songs") {
            TvShelf(
                title = "${mostPlayedSongsStats.size} ${stringResource(R.string.songs)}",
                modifier = Modifier.padding(bottom = TvSpacing.ShelfGap),
            ) {
                itemsIndexed(mostPlayedSongsStats, key = { _, song -> song.id }) { index, song ->
                    val original = songsById[song.id]
                    TvCard(
                        tile = TvTile(
                            key = "song_" + song.id,
                            title = "${index + 1}. ${song.title}",
                            subtitle = joinByBullet(
                                pluralStringResource(R.plurals.n_time, song.songCountListened, song.songCountListened),
                                makeTimeString(song.timeListened),
                            ),
                            artworkUrl = song.thumbnailUrl,
                        ),
                        memory = memory,
                        active = song.id == mediaMetadata?.id,
                        onClick = {
                            ActionLog.tap(ActionId.STATS_SONG)
                            auraStatsPlaySong(playerConnection, song, original, mediaMetadata?.id, shuffleQueueTitle)
                        },
                        onLongClick = if (original == null) null else ({
                            menuState.show {
                                SongMenu(originalSong = original, navController = navController, onDismiss = menuState::dismiss)
                            }
                        }),
                    )
                }
            }
        }
        item(key = "tv_stats_artists") {
            TvShelf(
                title = "${mostPlayedArtists.size} ${stringResource(R.string.artists)}",
                modifier = Modifier.padding(bottom = TvSpacing.ShelfGap),
            ) {
                itemsIndexed(mostPlayedArtists, key = { _, artist -> artist.id }) { index, artist ->
                    TvCard(
                        tile = TvTile(
                            key = "artist_" + artist.id,
                            title = "${index + 1}. ${artist.artist.name}",
                            subtitle = joinByBullet(
                                pluralStringResource(R.plurals.n_time, artist.songCount, artist.songCount),
                                makeTimeString(artist.timeListened?.toLong()),
                            ),
                            artworkUrl = artist.artist.thumbnailUrl,
                            round = true,
                        ),
                        memory = memory,
                        onClick = { ActionLog.tap(ActionId.STATS_ARTIST); navController.navigateOnce("artist/${artist.id}") },
                        onLongClick = {
                            ActionLog.tap(ActionId.STATS_ARTIST_MENU)
                            menuState.show {
                                ArtistMenu(originalArtist = artist, coroutineScope = scope, onDismiss = menuState::dismiss)
                            }
                        },
                    )
                }
            }
        }
        item(key = "tv_stats_albums") {
            TvShelf(
                title = "${mostPlayedAlbums.size} ${stringResource(R.string.albums)}",
                modifier = Modifier.padding(bottom = TvSpacing.ShelfGap),
            ) {
                itemsIndexed(mostPlayedAlbums, key = { _, album -> album.id }) { index, album ->
                    val played = album.songCountListened ?: 0
                    TvCard(
                        tile = TvTile(
                            key = "album_" + album.id,
                            title = "${index + 1}. ${album.album.title}",
                            subtitle = joinByBullet(
                                pluralStringResource(R.plurals.n_time, played, played),
                                makeTimeString(album.timeListened),
                            ),
                            artworkUrl = album.album.thumbnailUrl,
                        ),
                        memory = memory,
                        active = album.id == mediaMetadata?.album?.id,
                        onClick = { ActionLog.tap(ActionId.STATS_ALBUM); navController.navigateOnce("album/${album.id}") },
                        onLongClick = {
                            ActionLog.tap(ActionId.STATS_ALBUM_MENU)
                            menuState.show {
                                AlbumMenu(originalAlbum = album, navController = navController, onDismiss = menuState::dismiss)
                            }
                        },
                    )
                }
            }
        }
    }
}
