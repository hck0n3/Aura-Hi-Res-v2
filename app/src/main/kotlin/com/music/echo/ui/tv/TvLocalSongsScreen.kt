package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.common.Player
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.LocalSongsSortDescendingKey
import iad1tya.echo.music.constants.LocalSongsSortTypeKey
import iad1tya.echo.music.constants.ShowDownloadedPlaylistKey
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.screens.library.LocalSongSortType
import iad1tya.echo.music.ui.screens.library.autoListsRoute
import iad1tya.echo.music.ui.screens.library.localVisibleSongs
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.LocalSongsViewModel
import java.text.Collator
import java.util.Locale

/** The full «Local» page (search, order, the device scan and its folders), opened from «Gestionar» of the TV page. */
internal const val TV_LOCAL_SONGS_MANAGE_ROUTE = "tv_local_songs_manage"

/** The same full page with its scan sheet already open: «Escanear dispositivo» of the empty TV page. */
internal const val TV_LOCAL_SONGS_SCAN_ROUTE = "tv_local_songs_scan"

/**
 * «Local» on the TV (route `local_songs`): the TV list page with the songs of the device in the order chosen on the phone page
 * ([localVisibleSongs], the same function), its queue (`local:music`) and song menu; «Descargado» and «En caché» as chips, as
 * the phone page's two tiles. The search, the order and the scan stay on the full page behind «Gestionar».
 */
@Composable
internal fun TvLocalSongsScreen(
    navController: NavController,
    viewModel: LocalSongsViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val memory = rememberTvFocusMemory()

    val songs by viewModel.songs.collectAsState()
    val albumPositions by viewModel.albumPositions.collectAsState()
    val (showDownloaded) = rememberPreference(ShowDownloadedPlaylistKey, true)
    val (sortDescending) = rememberPreference(LocalSongsSortDescendingKey, true)
    val (sortTypeName) = rememberPreference(LocalSongsSortTypeKey, LocalSongSortType.MODIFIED.name)
    val sortType = remember(sortTypeName) { LocalSongSortType.valueOf(sortTypeName) }
    val collator = remember { Collator.getInstance(Locale.getDefault()).apply { strength = Collator.PRIMARY } }
    val visibleSongs = remember(songs, sortType, sortDescending, collator, albumPositions) {
        localVisibleSongs(songs, "", sortType, sortDescending, collator, albumPositions)
    }
    val title = stringResource(R.string.local_history)
    val contextId = "local:music"
    memory.RestoreFocus(ready = true)

    val playFrom: (Int) -> Unit = { index ->
        playerConnection.playQueue(
            ListQueue(
                title = title,
                items = visibleSongs.map { it.toMediaItem() },
                startIndex = index,
                contextId = contextId,
            ),
        )
    }
    val queueIsThis = mediaMetadata != null && playerConnection.shuffleContextId == contextId
    val playingThis = isPlaying && queueIsThis
    val cover = visibleSongs.firstOrNull()?.song?.thumbnailUrl

    TvCollectionLayout(
        coverUrl = cover,
        seed = contextId,
        title = title,
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = pluralStringResource(R.plurals.n_song, visibleSongs.size, visibleSongs.size),
        backdropUrl = cover,
        memory = memory,
        cover = { size -> TvIconPlate(icon = AuraIcons.Device, size = size, shape = TvShapes.Card) },
        actions = {
            TvPlayButton(
                playing = playingThis,
                contentDescription = stringResource(if (playingThis) R.string.pause else R.string.play),
                playIcon = AuraIcons.Play,
                pauseIcon = AuraIcons.Pause,
                modifier = Modifier.focusRequester(memory.fallback),
                place = memory.play,
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_PLAY)
                    when {
                        playingThis -> playerConnection.togglePlayPause()
                        queueIsThis && playerConnection.player.playbackState != Player.STATE_ENDED -> playerConnection.play()
                        visibleSongs.isNotEmpty() -> playFrom(0)
                    }
                },
            )
            TvPillButton(
                text = stringResource(R.string.tv_library_manage),
                onClick = { ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigate(TV_LOCAL_SONGS_MANAGE_ROUTE) },
            )
        },
        content = {
            if (showDownloaded || songs.isNotEmpty()) {
                item(key = "tv_local_doors") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier.focusRestorer(),
                    ) {
                        if (showDownloaded) {
                            item(key = "downloaded") {
                                TvChip(
                                    text = stringResource(R.string.offline),
                                    selected = false,
                                    onClick = { ActionLog.tap(ActionId.LOCAL_DOWNLOADED); navController.navigate("auto_playlist/downloaded") },
                                )
                            }
                        }
                        // Row 2324.
                        if (songs.isNotEmpty()) {
                            item(key = "auto") {
                                TvChip(
                                    text = stringResource(R.string.own_auto_title),
                                    selected = false,
                                    onClick = { ActionLog.tap(ActionId.OWN_AUTO_PAGE); navController.navigate(autoListsRoute("local")) },
                                )
                            }
                        }
                    }
                }
            }
            if (visibleSongs.isEmpty()) {
                // The phone's empty card: its title and its scan, which opens the scan sheet straight away.
                item(key = "tv_local_empty") {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        TvMessage(stringResource(R.string.local_songs_empty_title))
                        TvPillButton(
                            text = stringResource(R.string.local_songs_empty_scan_action),
                            onClick = { ActionLog.tap(ActionId.LOCAL_SCAN_SETTINGS); navController.navigate(TV_LOCAL_SONGS_SCAN_ROUTE) },
                        )
                    }
                }
            }
            itemsIndexed(visibleSongs, key = { _, song -> song.id }) { index, song ->
                TvTrackRow(
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.thumbnailUrl,
                    seed = song.id,
                    saved = song.song.liked,
                    active = song.id == mediaMetadata?.id,
                    explicit = song.song.explicit,
                    modifier = Modifier.tvRemembered(memory, song.id).tvFirstSong(memory.music, index == 0),
                    onClick = {
                        ActionLog.tap(ActionId.LOCAL_SONG)
                        memory.key = song.id
                        if (tvPicksVideo(song.song.isVideo, song.id)) {
                            tvPlayVideo(scope, playerConnection, song.id) { playFrom(index) }
                        } else if (song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playFrom(index)
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.LOCAL_SONG_MENU)
                        memory.key = song.id
                        menuState.show {
                            SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss)
                        }
                    },
                )
            }
        },
    )
}
