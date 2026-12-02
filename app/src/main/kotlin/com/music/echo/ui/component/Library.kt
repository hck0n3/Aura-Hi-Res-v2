

package iad1tya.echo.music.ui.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavController
import iad1tya.echo.music.db.entities.Album
import iad1tya.echo.music.ui.menu.AlbumMenu
import kotlinx.coroutines.CoroutineScope
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LibraryAlbumGridItem(
    modifier: Modifier = Modifier,
    navController: NavController,
    menuState: MenuState,
    coroutineScope: CoroutineScope,
    album: Album,
    isActive: Boolean = false,
    isPlaying: Boolean = false,
    subtitleYearOnly: Boolean = false,
) = AlbumGridItem(
    album = album,
    isActive = isActive,
    isPlaying = isPlaying,
    coroutineScope = coroutineScope,
    fillMaxWidth = true,
    subtitleYearOnly = subtitleYearOnly,
    modifier = modifier
        .fillMaxWidth()
        .combinedClickable(
            onClick = {
                ActionLog.tap(ActionId.LIBITEM_ALBUM_GRID_OPEN)
                navController.navigate("album/${album.id}")
            },
            onLongClick = {
                ActionLog.tap(ActionId.LIBITEM_ALBUM_GRID_MENU)
                menuState.show {
                    AlbumMenu(
                        originalAlbum = album,
                        navController = navController,
                        onDismiss = menuState::dismiss
                    )
                }
            }
        )
)
