package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.queues.ListQueue
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.rememberPlayedShuffleSet
import iad1tya.echo.music.ui.component.rememberShuffleMemoryPrompt
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.screens.artist.artistSongsShuffle
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.ArtistSongsViewModel
import iad1tya.echo.music.viewmodels.FavoriteAlbumsViewModel

/** The route of an artist's «Tu biblioteca» full page (the order of the songs): the TV page's «Gestionar». */
internal const val TV_ARTIST_SONGS_MANAGE_ROUTE = "tv_artist_songs_manage"

/**
 * An artist's «Tu biblioteca» on the TV (route `artist/{id}/songs`, from the TV artist page): the TV's list page with the classic
 * page's data ([ArtistSongsViewModel]: the same songs, in the order chosen there), its queue, its shuffle (the artist's no-repeat
 * memory, "AR:<id>") and its song menu. The order of the songs is chosen on that page, behind «Gestionar».
 */
@Composable
internal fun TvArtistSongsScreen(
    navController: NavController,
    artistId: String,
    ownLibrary: Boolean,
    matchName: String,
    viewModel: ArtistSongsViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val scope = rememberCoroutineScope()
    val menuState = LocalMenuState.current
    val memory = rememberTvFocusMemory()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val artist by viewModel.artist.collectAsState()
    val songs by viewModel.songs.collectAsState()

    memory.RestoreFocus(ready = true)
    val name = artist?.artist?.name
    val title = name ?: stringResource(R.string.your_library)
    val contextId = artist?.id?.let { "AR:$it" }
    val playedForStart = rememberPlayedShuffleSet(contextId)
    val onShuffle = rememberShuffleMemoryPrompt(
        contextId = contextId,
        playedCount = songs.count { it.id in playedForStart },
        totalCount = songs.size,
    ) { resetMemory ->
        artistSongsShuffle(playerConnection, name, songs, contextId, playedForStart, resetMemory)
    }
    val queueTitle = stringResource(R.string.queue_all_songs)
    val playFrom: (Int) -> Unit = { index ->
        playerConnection.playQueue(
            ListQueue(
                title = queueTitle,
                items = songs.map { it.toMediaItem() },
                startIndex = index,
            ),
        )
    }
    val photo = artist?.artist?.thumbnailUrl

    TvCollectionLayout(
        coverUrl = photo,
        seed = artistId,
        title = title,
        artistName = null,
        artistAvatar = null,
        onArtistClick = null,
        meta = pluralStringResource(R.plurals.n_song, songs.size, songs.size),
        backdropUrl = photo,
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
                    ActionLog.tap(ActionId.TV_COL_PLAY)
                    if (songs.isNotEmpty()) playFrom(0)
                },
            )
            TvCircleButton(
                icon = AuraIcons.Shuffle,
                contentDescription = stringResource(R.string.shuffle),
                enabled = songs.isNotEmpty(),
                onClick = { ActionLog.tap(ActionId.TV_COL_SHUFFLE); onShuffle() },
            )
            TvPillButton(
                text = stringResource(R.string.tv_library_manage),
                onClick = {
                    ActionLog.tap(ActionId.TV_COL_MANAGE)
                    navController.navigateOnce("$TV_ARTIST_SONGS_MANAGE_ROUTE/$artistId?ownLibrary=$ownLibrary&matchName=${android.net.Uri.encode(matchName)}")
                },
            )
        },
        content = {
            items(songs, key = { it.id }) { song ->
                TvTrackRow(
                    title = song.song.title,
                    subtitle = song.artists.joinToString { it.name },
                    thumbnailUrl = song.song.thumbnailUrl,
                    seed = song.id,
                    saved = song.song.liked,
                    active = song.id == mediaMetadata?.id,
                    explicit = song.song.explicit,
                    modifier = Modifier.tvRemembered(memory, song.id),
                    onClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG)
                        memory.key = song.id
                        if (tvPicksVideo(song.song.isVideo, song.id)) {
                            tvPlayVideo(scope, playerConnection, song.id) { playFrom(songs.indexOfFirst { it.id == song.id }) }
                        } else if (song.id == mediaMetadata?.id) {
                            playerConnection.togglePlayPause()
                        } else {
                            playFrom(songs.indexOfFirst { it.id == song.id })
                        }
                    },
                    onLongClick = {
                        ActionLog.tap(ActionId.TV_COL_SONG_MENU)
                        memory.key = song.id
                        menuState.show { SongMenu(originalSong = song, navController = navController, onDismiss = menuState::dismiss) }
                    },
                )
            }
        },
    )
}

/**
 * «Álbumes favoritos» on the TV (route `favorite_albums`, a door of «Tu biblioteca»): the Aura grid's data
 * ([FavoriteAlbumsViewModel]) in a grid of cards with its title and count; OK opens the album, the long press its menu.
 */
@Composable
internal fun TvFavoriteAlbumsScreen(
    navController: NavController,
    viewModel: FavoriteAlbumsViewModel = hiltViewModel(),
) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()
    val actions = rememberTvItemActions(navController)
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()
    val albums by viewModel.albums.collectAsState()
    val gridState = rememberLazyGridState()
    memory.RestoreFocus(ready = true)

    TvGridPage(
        title = stringResource(R.string.favorite_albums),
        countLabel = pluralStringResource(R.plurals.n_album, albums.size, albums.size),
        gridState = gridState,
        memory = memory,
    ) {
        if (albums.isEmpty()) {
            item(key = "empty", span = { GridItemSpan(maxLineSpan) }) { TvMessage(stringResource(R.string.library_album_empty)) }
        }
        items(albums.distinctBy { it.id }, key = { it.id }) { album ->
            TvCard(
                tile = album.toTvTile(kinds),
                memory = memory,
                active = album.id == mediaMetadata?.album?.id,
                onClick = { ActionLog.tap(ActionId.TV_FAV_ALBUM); actions.openLocal(album) },
                onLongClick = { ActionLog.tap(ActionId.TV_FAV_ALBUM_MENU); actions.menuLocal(album) },
            )
        }
    }
}
