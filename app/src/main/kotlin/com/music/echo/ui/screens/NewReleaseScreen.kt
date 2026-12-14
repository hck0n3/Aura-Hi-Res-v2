

package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.GridThumbnailHeight
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.playback.queues.YouTubeAlbumRadio
import iad1tya.echo.music.ui.component.YouTubeGridItem
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.newui.AuraLoadingLine
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.viewmodels.NewReleaseViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.component.auraDrawnGround
import iad1tya.echo.music.ui.component.auraDrawnGroundOn
import androidx.compose.foundation.layout.fillMaxSize

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NewReleaseScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: NewReleaseViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState()
    val mediaMetadata by playerConnection.mediaMetadata.collectAsState()

    val newReleaseAlbums by viewModel.newReleaseAlbums.collectAsState()

    val coroutineScope = rememberCoroutineScope()
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)

    // Row 1296 (review): on the new design's flat ground this page paints the ground while drawing, the colour of its bar's plate
    // (also darkened beside the split player); otherwise it stands on the theme's ground as before.
    val drawnGround = auraDrawnGroundOn()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp),
        modifier = if (drawnGround) Modifier.fillMaxSize().auraDrawnGround(true) else Modifier,
        contentPadding = LocalPlayerAwareWindowInsets.current
            .add(androidx.compose.foundation.layout.WindowInsets(top = iad1tya.echo.music.constants.AppBarHeight))
            .asPaddingValues(),
    ) {
        items(
            items = newReleaseAlbums.distinctBy { it.id },
            key = { it.id },
        ) { album ->
            YouTubeGridItem(
                item = album,
                isActive = mediaMetadata?.album?.id == album.id,
                isPlaying = isPlaying,
                fillMaxWidth = true,
                coroutineScope = coroutineScope,
                modifier =
                Modifier
                    .combinedClickable(
                        onClick = {
                            ActionLog.tap(ActionId.NEWREL_ITEM)
                            // Play the new release directly (album radio: its songs + continuation) instead of
                            // opening the album page. "Go to album / artist" stays available via long-press.
                            // Ronda 10: contextId para que la continuación ceda al motor de contexto/género
                            // de MusicService en vez de la radio nativa sin filtrar — ver Items.kt.
                            playerConnection.playQueue(
                                YouTubeAlbumRadio(
                                    album.playlistId,
                                    contextId = iad1tya.echo.music.playback.ShuffleContexts.album(album.id),
                                ),
                            )
                        },
                        onLongClick = {
                            ActionLog.tap(ActionId.NEWREL_ITEM_MENU)
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            menuState.show {
                                YouTubeAlbumMenu(
                                    albumItem = album,
                                    navController = navController,
                                    onDismiss = menuState::dismiss,
                                )
                            }
                        },
                    ),
            )
        }

        if (newReleaseAlbums.isEmpty()) {
            // The Aura loading line (Buscar ▸ Explorar, Estado de ánimo y géneros) instead of the classic grey tiles.
            item(span = { GridItemSpan(maxLineSpan) }) {
                AuraLoadingLine()
            }
        }
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.new_release_albums)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.NEWREL_BACK); navController.navigateUp() },
                onLongClick = null,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        },
    )
}
