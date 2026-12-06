package iad1tya.echo.music.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.AccountContentType
import iad1tya.echo.music.viewmodels.AccountViewModel

/**
 * «Cuenta» on the TV (route `account`, Inicio's «Tus listas de la nube» ▸ «Ver todo»): the title, the Listas / Álbumes /
 * Artistas chips and a grid of TV cards, like «Tu biblioteca». Same [AccountViewModel]; each card opens and offers the menu the
 * phone page's grid item does.
 */
@Composable
internal fun TvAccountScreen(
    navController: NavController,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val scope = rememberCoroutineScope()
    val kinds = rememberTvKinds()
    val memory = rememberTvFocusMemory()

    val playlists by viewModel.playlists.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val selectedContentType by viewModel.selectedContentType.collectAsState()
    val items: List<YTItem>? = when (selectedContentType) {
        AccountContentType.PLAYLISTS -> playlists
        AccountContentType.ALBUMS -> albums
        AccountContentType.ARTISTS -> artists
    }?.distinctBy { it.id }
    memory.RestoreFocus(ready = true)

    val chips = listOf(
        AccountContentType.PLAYLISTS to stringResource(R.string.filter_playlists),
        AccountContentType.ALBUMS to stringResource(R.string.filter_albums),
        AccountContentType.ARTISTS to stringResource(R.string.filter_artists),
    )
    val wash = rememberTvPlayingTint()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .tvGround()
            .tvCoverWash(wash),
    ) {
        Text(
            text = stringResource(R.string.account),
            style = TvType.Title,
            color = TvColors.OnGround,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 12.dp),
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(horizontal = TvSpacing.Edge, vertical = 12.dp),
            modifier = Modifier.focusRestorer(),
        ) {
            items(chips, key = { it.first.name }) { (type, label) ->
                TvChip(
                    text = label,
                    selected = selectedContentType == type,
                    modifier = if (type == AccountContentType.PLAYLISTS) Modifier.focusRequester(memory.fallback) else Modifier,
                    onClick = { viewModel.setSelectedContentType(type) },
                )
            }
        }
        LazyVerticalGrid(
            state = rememberLazyGridState(),
            columns = GridCells.Adaptive(TvCardWidth + 14.dp),
            contentPadding = PaddingValues(start = TvSpacing.Edge, end = TvSpacing.Edge, top = 8.dp, bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(TvSpacing.ShelfGap),
            modifier = Modifier
                .fillMaxSize()
                .focusRestorer(),
        ) {
            items(items.orEmpty(), key = { it.id }) { item ->
                TvCard(
                    tile = item.toTvTile(kinds),
                    memory = memory,
                    onClick = {
                        when (item) {
                            is PlaylistItem -> {
                                ActionLog.tap(ActionId.ACCOUNT_PLAYLIST)
                                navController.navigate("online_playlist/${item.id}")
                            }
                            is AlbumItem -> {
                                ActionLog.tap(ActionId.ACCOUNT_ALBUM)
                                navController.navigate("album/${item.id}")
                            }
                            is ArtistItem -> {
                                ActionLog.tap(ActionId.ACCOUNT_ARTIST)
                                navController.navigate("artist/${item.id}")
                            }
                            else -> Unit
                        }
                    },
                    onLongClick = {
                        when (item) {
                            is PlaylistItem -> {
                                ActionLog.tap(ActionId.ACCOUNT_PLAYLIST_MENU)
                                menuState.show { YouTubePlaylistMenu(playlist = item, coroutineScope = scope, onDismiss = menuState::dismiss) }
                            }
                            is AlbumItem -> {
                                ActionLog.tap(ActionId.ACCOUNT_ALBUM_MENU)
                                menuState.show { YouTubeAlbumMenu(albumItem = item, navController = navController, onDismiss = menuState::dismiss) }
                            }
                            is ArtistItem -> {
                                ActionLog.tap(ActionId.ACCOUNT_ARTIST_MENU)
                                menuState.show { YouTubeArtistMenu(artist = item, onDismiss = menuState::dismiss) }
                            }
                            else -> Unit
                        }
                    },
                )
            }
            if (items == null) {
                item(key = "tv_account_loading", span = { GridItemSpan(maxLineSpan) }) { TvMessage(stringResource(R.string.tv_loading)) }
            }
        }
    }
}
