package iad1tya.echo.music.ui.newui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.media3.exoplayer.offline.Download
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.extensions.toMediaItem
import iad1tya.echo.music.playback.enqueueSongDownloads
import iad1tya.echo.music.ui.component.LocalMenuState
import iad1tya.echo.music.ui.menu.AutoPlaylistMenu
import iad1tya.echo.music.ui.menu.SongMenu
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.CloudLibraryViewModel

/**
 * Registry row 1212 (owner 2026-12-14: «NECESITO QUE EN LA BIBLIOTECA HAYA UN APARTADO PARA ESA MÚSICA DE NUBE, QUE SE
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
    val progress by viewModel.progress.collectAsState()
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
            // With nothing chosen and no songs, the empty state carries the door to Ajustes ▸ Nube.
            if (!isSearching && ui.hasFolders != null && (hasFolders || !songs.isNullOrEmpty())) {
                item(key = "aura_cloud_hero", contentType = "aura_cloud_card") {
                    AuraCloudLibraryCard(
                        ui = ui,
                        progress = progress,
                        hasFolders = hasFolders,
                        onClick = { ActionLog.tap(ActionId.CLOUDLIB_SYNC); viewModel.sync() },
                        onSettings = { ActionLog.tap(ActionId.CLOUDLIB_SETTINGS); openSettings() },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        },
    )
}

/** The line under the numbers: the same words as «Actualizar música de la nube» in Ajustes ▸ Nube (row 891). */
@Composable
private fun cloudSyncStatus(ui: CloudLibraryViewModel.Ui): String {
    val result = ui.result
    return when {
        // Until the index reports its first step (it may be waiting for one started elsewhere).
        ui.syncing -> stringResource(R.string.cloud_index_running)
        ui.failed -> stringResource(R.string.cloud_error_generic)
        result == null -> stringResource(R.string.cloud_import_no_download)
        result.complete -> stringResource(R.string.cloud_index_done, result.songs)
        else -> stringResource(R.string.cloud_index_done, result.songs) + " " + stringResource(R.string.cloud_index_partial)
    }
}

/**
 * Owner 2026-12-21 («estético y pro al estilo de Aura»): one card above the songs instead of two plain rows — the library's
 * numbers (songs, albums, artists, what it weighs in the cloud), the import's live progress, «Sincronizar» (Aura's gradient
 * button; only with folders chosen) and «Nube (OneDrive y Dropbox)» (Ajustes ▸ Nube).
 */
@Composable
private fun AuraCloudLibraryCard(
    ui: CloudLibraryViewModel.Ui,
    progress: CloudLibraryIndexer.Progress?,
    hasFolders: Boolean,
    /** «Sincronizar». */
    onClick: () -> Unit,
    onSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val skin = rememberAuraPanelSkin()
    val stats = ui.stats
    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = AuraSpacing.Gutter, vertical = 6.dp)
            .clip(AuraShapes.Card)
            .background(AuraPalette.CardFill)
            .background(
                Brush.linearGradient(
                    listOf(AuraPalette.Teal.copy(alpha = 0.16f), AuraPalette.Blue.copy(alpha = 0.08f), AuraPalette.Violet.copy(alpha = 0.14f)),
                ),
            )
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Card)
            .padding(16.dp),
    ) {
        if (stats != null && stats.songs > 0) AuraCloudStats(skin, stats)
        if (hasFolders) {
            AuraCloudImportStatus(skin, running = ui.syncing, progress = progress, idle = cloudSyncStatus(ui), failed = ui.failed)
        }
        if (hasFolders) {
            AuraCloudGradientButton(
                skin,
                stringResource(R.string.action_sync),
                onClick = onClick,
                enabled = !ui.syncing,
                icon = R.drawable.sync,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        AuraCloudOutlineButton(
            skin,
            stringResource(R.string.cloud_title),
            onClick = onSettings,
            icon = R.drawable.cloud,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
