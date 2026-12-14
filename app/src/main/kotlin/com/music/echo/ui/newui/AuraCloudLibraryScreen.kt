package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.enqueueSongDownloads
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AutoPlaylistMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.ui.utils.rememberAuraTvFocus
import iad1tya.echo.music.ui.utils.tvFocusable
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.CloudLibraryViewModel

/**
 * Registry row 1207 (owner 2026-12-14: «NECESITO QUE EN LA BIBLIOTECA HAYA UN APARTADO PARA ESA MÚSICA DE NUBE, QUE SE
 * SINCRONICE DESDE ALLÍ») — Biblioteca ▸ «Nube» (route `cloud_library`): the songs of the folders chosen in Ajustes ▸ Nube,
 * in the shape every automatic list of the Library has ([AuraSongCollectionScaffold]: cover, title, Aleatorio /
 * Reproducir / ⋯, search, selection, a row's ⋯ and the songs). Tapping a song plays it from the cloud (row 892), or from
 * its download (row 893). «Sincronizar» (the card, or pulling the list) runs the cloud index; «Nube (OneDrive y Dropbox)»
 * opens Ajustes ▸ Nube to connect an account or choose folders. Nothing runs on its own: no timer, no polling.
 */
@Composable
fun CloudLibraryScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraCloudLibraryScreen(navController)
}

@Composable
private fun AuraCloudLibraryScreen(
    navController: NavController,
    viewModel: CloudLibraryViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val menuState = LocalMenuState.current
    val playerConnection = LocalPlayerConnection.current ?: return
    val songs by viewModel.songs.collectAsState()
    val ui by viewModel.ui.collectAsState()
    // Each time the page shows (coming back from Ajustes ▸ Nube included): a file read, no network.
    LaunchedEffect(Unit) { viewModel.loadFolders() }

    val name = stringResource(R.string.cloud_library_title)
    val hasFolders = ui.hasFolders == true
    val openSettings = { navController.navigate("settings/cloud") }

    AuraSongCollectionScaffold(
        title = name,
        // Nothing until the folders are read too, so the empty state never says the wrong thing first.
        songs = songs?.takeIf { ui.hasFolders != null },
        contextId = "AP:cloud",
        aboutTitleRes = R.string.about_album,
        navController = navController,
        aboutText = stringResource(R.string.aura_auto_playlist_about, name),
        onBack = { navController.navigateUp() },
        emptyText = stringResource(if (hasFolders) R.string.cloud_library_empty else R.string.cloud_library_setup),
        emptyActionLabel = if (hasFolders) null else stringResource(R.string.cloud_title),
        onEmptyAction = { ActionLog.tap(ActionId.CLOUDLIB_SETTINGS); openSettings() },
        onHeaderMenu = {
            menuState.show {
                AutoPlaylistMenu(
                    downloadState = Download.STATE_STOPPED,
                    onQueue = { playerConnection.addToQueue(songs.orEmpty().map { it.toMediaItem() }) },
                    onDownload = {
                        songs.orEmpty().forEach { song ->
                            enqueueSongDownloads(context, song.id, song.song.title, isVideoSong = false)
                        }
                    },
                    onDismiss = menuState::dismiss,
                )
            }
        },
        onSongMenu = { song ->
            menuState.show {
                SongMenu(
                    originalSong = song,
                    navController = navController,
                    onDismiss = menuState::dismiss,
                )
            }
        },
        canRefresh = hasFolders,
        isRefreshing = ui.syncing,
        onRefresh = { ActionLog.tap(ActionId.CLOUDLIB_PULL_SYNC); viewModel.sync() },
        extraItems = { isSearching ->
            if (!isSearching && ui.hasFolders != null) {
                if (hasFolders) {
                    item(key = "aura_cloud_sync", contentType = "aura_cloud_card") {
                        AuraCloudCard(
                            icon = ImageVector.vectorResource(R.drawable.sync),
                            title = stringResource(R.string.action_sync),
                            status = cloudSyncStatus(ui),
                            failed = ui.failed && !ui.syncing,
                            busy = ui.syncing,
                            onClick = { ActionLog.tap(ActionId.CLOUDLIB_SYNC); viewModel.sync() },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
                // With nothing chosen and no songs, the empty state carries this same door.
                if (hasFolders || !songs.isNullOrEmpty()) {
                    item(key = "aura_cloud_settings", contentType = "aura_cloud_card") {
                        AuraCloudCard(
                            icon = ImageVector.vectorResource(R.drawable.cloud),
                            title = stringResource(R.string.cloud_title),
                            status = stringResource(R.string.cloud_choose_folders),
                            failed = false,
                            busy = false,
                            onClick = { ActionLog.tap(ActionId.CLOUDLIB_SETTINGS); openSettings() },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        },
    )
}

/** The line under «Sincronizar»: the same words as «Actualizar música de la nube» in Ajustes ▸ Nube (row 891). */
@Composable
private fun cloudSyncStatus(ui: CloudLibraryViewModel.Ui): String {
    val result = ui.result
    return when {
        ui.syncing -> stringResource(R.string.cloud_index_running)
        ui.failed -> stringResource(R.string.cloud_error_generic)
        result == null -> stringResource(R.string.cloud_index_hint)
        result.complete -> stringResource(R.string.cloud_index_done, result.songs)
        else -> stringResource(R.string.cloud_index_done, result.songs) + " " + stringResource(R.string.cloud_index_partial)
    }
}

/** Material's DARK error role, as the migration wizard: the redesign paints its own near-black ground. */
private val AuraCloudWarnTone = darkColorScheme().error

/** One card above the songs, in the shape of Descargado's storage card: glyph, title, a line of state, spinner or chevron. */
@Composable
private fun AuraCloudCard(
    icon: ImageVector,
    title: String,
    status: String,
    failed: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 6.dp)
            .tvFocusable(rememberAuraTvFocus(), AuraShapes.Card, scaleFocused = 1f)
            .clip(AuraShapes.Card)
            .background(AuraPalette.CardFill)
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .auraClickableInternal(onClick = onClick, enabled = !busy, contentDescription = title)
            .padding(horizontal = 14.dp, vertical = 13.dp),
    ) {
        AuraIconGlyph(icon = icon, contentDescription = null, size = 19.dp, tint = AuraPalette.Teal)
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = status,
                style = AuraType.RowSubtitle,
                color = if (failed) AuraCloudWarnTone else AuraPalette.OnGroundMuted,
            )
        }
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(19.dp),
                strokeWidth = 2.dp,
                color = AuraPalette.Teal,
                trackColor = AuraPalette.OnGround.copy(alpha = 0.18f),
            )
        } else {
            AuraIconGlyph(icon = AuraIcons.ChevronRight, contentDescription = null, size = 16.dp, tint = AuraPalette.OnGroundDisabled)
        }
    }
}
