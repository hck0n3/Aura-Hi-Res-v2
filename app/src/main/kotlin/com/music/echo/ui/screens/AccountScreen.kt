

package iad1tya.echo.music.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.GridItemSize
import iad1tya.echo.music.constants.GridItemsSizeKey
import iad1tya.echo.music.constants.GridThumbnailHeight
import iad1tya.echo.music.ui.component.ChipsRow
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.component.YouTubeGridItem
import iad1tya.echo.music.ui.menu.YouTubeAlbumMenu
import iad1tya.echo.music.ui.menu.YouTubeArtistMenu
import iad1tya.echo.music.ui.menu.YouTubePlaylistMenu
import iad1tya.echo.music.ui.newui.AuraLoadingLine
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.viewmodels.AccountContentType
import iad1tya.echo.music.viewmodels.AccountViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.component.auraDrawnGround
import iad1tya.echo.music.ui.component.auraDrawnGroundOn
import androidx.compose.foundation.layout.fillMaxSize

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AccountScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: AccountViewModel = hiltViewModel(),
) {
    val menuState = LocalMenuState.current
    val haptic = LocalHapticFeedback.current

    val coroutineScope = rememberCoroutineScope()

    val playlists by viewModel.playlists.collectAsState()
    val albums by viewModel.albums.collectAsState()
    val artists by viewModel.artists.collectAsState()
    val selectedContentType by viewModel.selectedContentType.collectAsState()
    val gridItemSize by rememberEnumPreference(GridItemsSizeKey, GridItemSize.BIG)
    // Row 1137 (owner 2026-12-13, «todo lo quiero en ese estilo»): on a «C · Dial» page each cover sits on the Dial's
    // opaque plate; off it (old design, light ground) the tiles are as before.
    val dialTile = if (iad1tya.echo.music.ui.component.auraSettingsDialOn()) {
        Modifier
            .padding(4.dp)
            .clip(iad1tya.echo.music.ui.component.AuraSettingsDialPlateShape)
            .background(iad1tya.echo.music.ui.component.AuraSettingsDialPlateFill)
    } else {
        Modifier
    }

    // Row 1296 (review): on the new design's flat ground this page paints the ground while drawing, the colour of its bar's plate
    // (also darkened beside the split player); otherwise it stands on the theme's ground as before. In Ajustes' right pane it lets
    // the Ajustes deep ground through, as before (row 1213).
    val drawnGround = auraDrawnGroundOn() && !iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = GridThumbnailHeight + if (gridItemSize == GridItemSize.BIG) 24.dp else (-24).dp),
        modifier = if (drawnGround) Modifier.fillMaxSize().auraDrawnGround(true) else Modifier,
        // Registry row 518: the page draws its own bar over the grid, so the grid keeps the bar's height clear.
        contentPadding = LocalPlayerAwareWindowInsets.current
            .add(androidx.compose.foundation.layout.WindowInsets(top = iad1tya.echo.music.constants.AppBarHeight))
            .asPaddingValues(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ChipsRow(
                chips = listOf(
                    AccountContentType.PLAYLISTS to stringResource(R.string.filter_playlists),
                    AccountContentType.ALBUMS to stringResource(R.string.filter_albums),
                    AccountContentType.ARTISTS to stringResource(R.string.filter_artists),
                ),
                currentValue = selectedContentType,
                onValueUpdate = { viewModel.setSelectedContentType(it) },
            )
        }

        when (selectedContentType) {
            AccountContentType.PLAYLISTS -> {
                items(
                    items = playlists.orEmpty().distinctBy { it.id },
                    key = { it.id },
                ) { item ->
                    YouTubeGridItem(
                        item = item,
                        fillMaxWidth = true,
                        modifier = dialTile
                            .combinedClickable(
                                onClick = {
                                    ActionLog.tap(ActionId.ACCOUNT_PLAYLIST)
                                    navController.navigate("online_playlist/${item.id}")
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ACCOUNT_PLAYLIST_MENU)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuState.show {
                                        YouTubePlaylistMenu(
                                            playlist = item,
                                            coroutineScope = coroutineScope,
                                            onDismiss = menuState::dismiss,
                                        )
                                    }
                                },
                            ),
                    )
                }

                if (playlists == null) {
                    // The Aura loading line (Buscar ▸ Explorar, Estado de ánimo y géneros) instead of the classic grey tiles.
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        AuraLoadingLine()
                    }
                }
            }

            AccountContentType.ALBUMS -> {
                items(
                    items = albums.orEmpty().distinctBy { it.id },
                    key = { it.id }
                ) { item ->
                    YouTubeGridItem(
                        item = item,
                        fillMaxWidth = true,
                        modifier = dialTile
                            .combinedClickable(
                                onClick = {
                                    ActionLog.tap(ActionId.ACCOUNT_ALBUM)
                                    navController.navigate("album/${item.id}")
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ACCOUNT_ALBUM_MENU)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuState.show {
                                        YouTubeAlbumMenu(
                                            albumItem = item,
                                            navController = navController,
                                            onDismiss = menuState::dismiss
                                        )
                                    }
                                }
                            )
                    )
                }

                if (albums == null) {
                    // The Aura loading line (Buscar ▸ Explorar, Estado de ánimo y géneros) instead of the classic grey tiles.
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        AuraLoadingLine()
                    }
                }
            }

            AccountContentType.ARTISTS -> {
                items(
                    items = artists.orEmpty().distinctBy { it.id },
                    key = { it.id }
                ) { item ->
                    YouTubeGridItem(
                        item = item,
                        fillMaxWidth = true,
                        modifier = dialTile
                            .combinedClickable(
                                onClick = {
                                    ActionLog.tap(ActionId.ACCOUNT_ARTIST)
                                    navController.navigate("artist/${item.id}")
                                },
                                onLongClick = {
                                    ActionLog.tap(ActionId.ACCOUNT_ARTIST_MENU)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    menuState.show {
                                        YouTubeArtistMenu(
                                            artist = item,
                                            onDismiss = menuState::dismiss
                                        )
                                    }
                                }
                            )
                    )
                }

                if (artists == null) {
                    // The Aura loading line (Buscar ▸ Explorar, Estado de ánimo y géneros) instead of the classic grey tiles.
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        AuraLoadingLine()
                    }
                }
            }
        }
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.account)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.ACCOUNT_BACK); navController.navigateUp() },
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
