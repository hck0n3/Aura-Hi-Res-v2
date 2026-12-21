package iad1tya.echo.music.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.cloud.CloudAccountStatus
import iad1tya.echo.music.cloud.CloudFailure
import iad1tya.echo.music.cloud.CloudIndexPolicy
import iad1tya.echo.music.cloud.CloudLibraryIndexer
import iad1tya.echo.music.cloud.CloudLoginState
import iad1tya.echo.music.cloud.CloudProvider
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.component.AuraTopAppBar
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.newui.AuraCloudGradientButton
import iad1tya.echo.music.ui.newui.AuraCloudHero
import iad1tya.echo.music.ui.newui.AuraCloudImportStatus
import iad1tya.echo.music.ui.newui.AuraCloudOutlineButton
import iad1tya.echo.music.ui.newui.AuraCloudPill
import iad1tya.echo.music.ui.newui.AuraCloudSectionLabel
import iad1tya.echo.music.ui.newui.AuraCloudStats
import iad1tya.echo.music.ui.newui.AuraPanel
import iad1tya.echo.music.ui.newui.AuraPanelSkin
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.viewmodels.CloudAccountsViewModel

/**
 * Registry row 890 — Ajustes ▸ Cuentas y sincronización ▸ «Nube (OneDrive y Dropbox)». Connect (provider's own sign-in
 * page in a browser tab), see whether each account still answers, disconnect. Read-only: nothing here writes to a cloud.
 * Leaving the page cancels a sign-in in progress (the ViewModel goes with the page).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudAccountsScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val viewModel: CloudAccountsViewModel = hiltViewModel()
    val ui by viewModel.ui.collectAsState()
    val context = LocalContext.current
    var confirmDisconnect by remember { mutableStateOf<CloudProvider?>(null) }

    // rclone's local sign-in page opens once per sign-in; «Abrir de nuevo» opens it again.
    val waiting = ui.login as? CloudLoginState.WaitingForBrowser
    var openedFor by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(waiting?.authUrl) {
        val url = waiting?.authUrl ?: return@LaunchedEffect
        if (openedFor != url.hashCode()) {
            openedFor = url.hashCode()
            openCloudSignInPage(context, url)
        }
    }

    val skin = rememberAuraPanelSkin()
    val progress by viewModel.progress.collectAsState()

    Scaffold(
        topBar = {
            AuraTopAppBar(
                title = { Text(stringResource(R.string.cloud_title)) },
                navigationIcon = {
                    IconButton(onClick = { ActionLog.tap(ActionId.CLOUD_BACK); navController.navigateUp() }, onLongClick = null) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            // Owner 2026-12-21 («estético y pro al estilo de Aura»): the promise first — read only, nothing downloaded.
            AuraCloudHero(skin = skin, title = stringResource(R.string.cloud_hero_title), body = stringResource(R.string.cloud_intro))

            when {
                ui.available == false -> CloudNotice(skin, stringResource(R.string.cloud_unavailable), warn = true)
                ui.loading -> CloudNotice(skin, stringResource(R.string.cloud_checking), busy = true)
                ui.problem != null -> CloudNotice(skin, stringResource(R.string.cloud_error_generic), warn = true) {
                    AuraCloudOutlineButton(skin, stringResource(R.string.retry), onClick = { ActionLog.tap(ActionId.CLOUD_RETRY); viewModel.refresh() })
                }
            }

            AuraCloudSectionLabel(skin, stringResource(R.string.cloud_accounts_header))
            val canConnect = ui.available == true && !ui.loading && !ui.login.busy
            CloudProvider.entries.forEach { provider ->
                CloudAccountCard(
                    skin = skin,
                    provider = provider,
                    status = ui.accounts[provider],
                    folders = ui.folders[provider].orEmpty().size,
                    canConnect = canConnect,
                    foldersEnabled = !ui.indexing,
                    onConnect = {
                        if (provider == CloudProvider.ONEDRIVE) ActionLog.tap(ActionId.CLOUD_CONNECT_ONEDRIVE)
                        else ActionLog.tap(ActionId.CLOUD_CONNECT_DROPBOX)
                        viewModel.connect(provider)
                    },
                    onDisconnect = {
                        if (provider == CloudProvider.ONEDRIVE) ActionLog.tap(ActionId.CLOUD_DISCONNECT_ONEDRIVE)
                        else ActionLog.tap(ActionId.CLOUD_DISCONNECT_DROPBOX)
                        confirmDisconnect = provider
                    },
                    onFolders = {
                        if (provider == CloudProvider.ONEDRIVE) ActionLog.tap(ActionId.CLOUD_FOLDERS_ONEDRIVE)
                        else ActionLog.tap(ActionId.CLOUD_FOLDERS_DROPBOX)
                        viewModel.openFolders(provider)
                    },
                )
            }

            CloudLoginPanel(
                skin = skin,
                login = ui.login,
                onOpenAgain = { url -> ActionLog.tap(ActionId.CLOUD_LOGIN_REOPEN); openCloudSignInPage(context, url) },
                onCancel = { ActionLog.tap(ActionId.CLOUD_LOGIN_CANCEL); viewModel.cancelLogin() },
                onRetry = { provider -> ActionLog.tap(ActionId.CLOUD_LOGIN_RETRY); viewModel.connect(provider) },
            )

            // Row 891: the music of each account that answers (or could not be checked right now).
            val withMusic = CloudProvider.entries.filter {
                ui.accounts[it] == CloudAccountStatus.CONNECTED || ui.accounts[it] == CloudAccountStatus.UNCHECKED
            }
            val stats = ui.stats
            if (withMusic.any { ui.folders[it].orEmpty().isNotEmpty() } || (stats != null && stats.songs > 0)) {
                AuraCloudSectionLabel(skin, stringResource(R.string.cloud_library_header))
                CloudLibraryCard(
                    skin = skin,
                    ui = ui,
                    progress = progress,
                    canIndex = withMusic.any { ui.folders[it].orEmpty().isNotEmpty() },
                    onIndex = { ActionLog.tap(ActionId.CLOUD_INDEX_NOW); viewModel.indexNow() },
                    onOpenLibrary = { ActionLog.tap(ActionId.CLOUD_OPEN_LIBRARY); navController.navigate("cloud_library") },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    ui.browser?.let { browser ->
        CloudFolderDialog(
            browser = browser,
            onOpen = { path -> ActionLog.tap(ActionId.CLOUD_FOLDERS_OPEN); viewModel.browse(path) },
            onUp = { ActionLog.tap(ActionId.CLOUD_FOLDERS_UP); viewModel.browseUp() },
            onToggle = { path -> ActionLog.tap(ActionId.CLOUD_FOLDERS_TOGGLE); viewModel.toggleFolder(path) },
            onSave = { ActionLog.tap(ActionId.CLOUD_FOLDERS_SAVE); viewModel.saveFolders() },
            onDismiss = { ActionLog.tap(ActionId.CLOUD_FOLDERS_CANCEL); viewModel.closeFolders() },
        )
    }

    confirmDisconnect?.let { provider ->
        AuraAlertDialog(
            onDismissRequest = { confirmDisconnect = null },
            title = { Text(stringResource(R.string.cloud_disconnect_title, provider.label)) },
            text = { Text(stringResource(R.string.cloud_disconnect_body)) },
            confirmButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.CLOUD_DISCONNECT_CONFIRM)
                    confirmDisconnect = null
                    viewModel.disconnect(provider)
                }) { Text(stringResource(R.string.cloud_disconnect)) }
            },
            dismissButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.CLOUD_DISCONNECT_CANCEL); confirmDisconnect = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

/** OneDrive's and Dropbox's own blue, as a small mark next to the name (no logo is drawn). */
private fun CloudProvider.brandTone(): Color = when (this) {
    CloudProvider.ONEDRIVE -> Color(0xFF0A84FF)
    CloudProvider.DROPBOX -> Color(0xFF0061FE)
}

/** A line of state in its own card: a spinner while [busy], red when [warn], and an optional action under it. */
@Composable
private fun CloudNotice(
    skin: AuraPanelSkin,
    text: String,
    warn: Boolean = false,
    busy: Boolean = false,
    action: (@Composable () -> Unit)? = null,
) {
    AuraPanel(skin, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = skin.accent)
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (warn) MaterialTheme.colorScheme.error else skin.inkMuted,
                )
            }
            action?.invoke()
        }
    }
}

/**
 * One provider. No account: «Conectar …» (Aura's gradient button) and what the provider asks for. Connected: its name, a
 * green «Conectado» (or «No se pudo comprobar ahora»), «Elegir carpetas de música» with how many are chosen, and
 * «Desconectar». Permission gone: a red «Vuelve a conectar…», «Conectar …» and «Desconectar».
 */
@Composable
private fun CloudAccountCard(
    skin: AuraPanelSkin,
    provider: CloudProvider,
    status: CloudAccountStatus?,
    folders: Int,
    canConnect: Boolean,
    foldersEnabled: Boolean,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onFolders: () -> Unit,
) {
    val connectText = stringResource(
        if (provider == CloudProvider.ONEDRIVE) R.string.cloud_connect_onedrive else R.string.cloud_connect_dropbox,
    )
    val noteText = stringResource(
        if (provider == CloudProvider.ONEDRIVE) R.string.cloud_onedrive_note else R.string.cloud_dropbox_note,
    )
    val connectedTone = Color(0xFF34C77B)
    AuraPanel(skin, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(provider.brandTone().copy(alpha = 0.18f)),
                ) {
                    Icon(painterResource(R.drawable.cloud), contentDescription = null, tint = provider.brandTone(), modifier = Modifier.size(22.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        provider.label,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = skin.ink,
                    )
                    when (status) {
                        null -> AuraCloudPill(stringResource(R.string.cloud_not_connected), skin.inkMuted)
                        CloudAccountStatus.RECONNECT -> AuraCloudPill(stringResource(R.string.cloud_reconnect), MaterialTheme.colorScheme.error)
                        CloudAccountStatus.CONNECTED -> AuraCloudPill(stringResource(R.string.cloud_connected), connectedTone)
                        CloudAccountStatus.UNCHECKED -> AuraCloudPill(stringResource(R.string.cloud_unchecked), skin.inkMuted)
                    }
                }
            }
            when (status) {
                null -> {
                    Text(noteText, style = MaterialTheme.typography.bodySmall, color = skin.inkMuted)
                    AuraCloudGradientButton(skin, connectText, onClick = onConnect, enabled = canConnect, modifier = Modifier.fillMaxWidth())
                }
                CloudAccountStatus.RECONNECT -> {
                    AuraCloudGradientButton(skin, connectText, onClick = onConnect, enabled = canConnect, modifier = Modifier.fillMaxWidth())
                    AuraCloudOutlineButton(
                        skin,
                        stringResource(R.string.cloud_disconnect),
                        onClick = onDisconnect,
                        enabled = canConnect,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                CloudAccountStatus.CONNECTED, CloudAccountStatus.UNCHECKED -> {
                    // Row 891: «Elegir carpetas de música» of this account, with how many are chosen.
                    val chosenText = if (folders == 0) {
                        stringResource(R.string.cloud_folders_none)
                    } else {
                        stringResource(R.string.cloud_folders_count, folders)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(skin.ink.copy(alpha = 0.05f))
                            .clickable(enabled = foldersEnabled, onClick = onFolders)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        Icon(painterResource(R.drawable.folder_managed), contentDescription = null, tint = skin.accent, modifier = Modifier.size(20.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.cloud_choose_folders),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (foldersEnabled) skin.ink else skin.inkMuted,
                            )
                            Text(chosenText, style = MaterialTheme.typography.bodySmall, color = skin.inkMuted)
                        }
                        Icon(painterResource(R.drawable.arrow_forward), contentDescription = null, tint = skin.inkFaint, modifier = Modifier.size(18.dp))
                    }
                    AuraCloudOutlineButton(
                        skin,
                        stringResource(R.string.cloud_disconnect),
                        onClick = onDisconnect,
                        enabled = canConnect,
                        tone = MaterialTheme.colorScheme.error,
                        modifier = Modifier.align(Alignment.End),
                    )
                }
            }
        }
    }
}

/**
 * Row 891 + owner 2026-12-21: the cloud library — its numbers, the import's live progress, «Importar biblioteca» (first
 * time) or «Actualizar música de la nube» (the same index), and «Ver en Biblioteca».
 */
@Composable
private fun CloudLibraryCard(
    skin: AuraPanelSkin,
    ui: CloudAccountsViewModel.Ui,
    progress: CloudLibraryIndexer.Progress?,
    canIndex: Boolean,
    onIndex: () -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val result = ui.indexResult
    val stats = ui.stats
    val idle = when {
        // Until the index reports its first step (it may be waiting for one started elsewhere).
        ui.indexing -> stringResource(R.string.cloud_index_running)
        ui.indexFailed -> stringResource(R.string.cloud_error_generic)
        result == null -> stringResource(R.string.cloud_import_no_download)
        result.complete -> stringResource(R.string.cloud_index_done, result.songs)
        else -> stringResource(R.string.cloud_index_done, result.songs) + " " + stringResource(R.string.cloud_index_partial)
    }
    AuraPanel(skin, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (stats != null && stats.songs > 0) AuraCloudStats(skin, stats)
            AuraCloudImportStatus(skin, running = ui.indexing, progress = progress, idle = idle, failed = ui.indexFailed)
            val firstImport = stats == null || !stats.indexed
            AuraCloudGradientButton(
                skin,
                stringResource(if (firstImport) R.string.cloud_import_now else R.string.cloud_index_now),
                onClick = onIndex,
                enabled = canIndex && !ui.indexing,
                icon = R.drawable.sync,
                modifier = Modifier.fillMaxWidth(),
            )
            if (stats != null && stats.songs > 0) {
                AuraCloudOutlineButton(
                    skin,
                    stringResource(R.string.cloud_open_library),
                    onClick = onOpenLibrary,
                    icon = R.drawable.library_music,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Row 891: browse an account's folders (folders only, the first [CloudIndexPolicy.FOLDER_BROWSER_LIMIT]) and tick the
 * ones with music. Tapping a name opens it; the box ticks it (a ticked folder takes everything under it). «Guardar»
 * saves and indexes.
 */
@Composable
private fun CloudFolderDialog(
    browser: CloudAccountsViewModel.FolderBrowser,
    onOpen: (String) -> Unit,
    onUp: () -> Unit,
    onToggle: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val location = if (browser.path.isEmpty()) browser.provider.label else "${browser.provider.label} / ${browser.path}"
    AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.cloud_choose_folders)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painterResource(R.drawable.cloud),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 8.dp).size(18.dp),
                    )
                    Text(
                        location,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onUp, enabled = browser.path.isNotEmpty()) { Text(stringResource(R.string.cloud_folders_up)) }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { onToggle(browser.path) },
                ) {
                    Checkbox(checked = browser.path in browser.chosen, onCheckedChange = { onToggle(browser.path) })
                    Text(
                        stringResource(if (browser.path.isEmpty()) R.string.cloud_folders_whole else R.string.cloud_folders_this),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
                val folders = browser.folders
                when {
                    folders == null -> CircularProgressIndicator(modifier = Modifier.padding(4.dp).size(24.dp))
                    browser.failed -> Text(stringResource(R.string.cloud_error_generic), color = MaterialTheme.colorScheme.error)
                    folders.isEmpty() -> Text(stringResource(R.string.cloud_folders_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else -> LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                        items(folders, key = { it.path }) { folder ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { onOpen(folder.path) },
                            ) {
                                Checkbox(checked = folder.path in browser.chosen, onCheckedChange = { onToggle(folder.path) })
                                Icon(
                                    painterResource(R.drawable.folder),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(end = 10.dp).size(20.dp),
                                )
                                Text(folder.name, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Icon(painterResource(R.drawable.arrow_forward), contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
                if (browser.truncated) {
                    Text(
                        stringResource(R.string.cloud_folders_truncated, CloudIndexPolicy.FOLDER_BROWSER_LIMIT),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun CloudLoginPanel(
    skin: AuraPanelSkin,
    login: CloudLoginState,
    onOpenAgain: (String) -> Unit,
    onCancel: () -> Unit,
    onRetry: (CloudProvider) -> Unit,
) {
    when (login) {
        CloudLoginState.Idle -> Unit
        is CloudLoginState.Starting -> CloudNotice(skin, stringResource(R.string.cloud_login_starting), busy = true) {
            AuraCloudOutlineButton(skin, stringResource(R.string.cancel), onClick = onCancel)
        }
        is CloudLoginState.Finishing -> CloudNotice(skin, stringResource(R.string.cloud_login_finishing), busy = true)
        is CloudLoginState.WaitingForBrowser -> CloudNotice(skin, stringResource(R.string.cloud_login_waiting), busy = true) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AuraCloudGradientButton(skin, stringResource(R.string.cloud_login_open_again), onClick = { onOpenAgain(login.authUrl) })
                AuraCloudOutlineButton(skin, stringResource(R.string.cancel), onClick = onCancel)
            }
        }
        is CloudLoginState.Connected -> CloudNotice(skin, stringResource(R.string.cloud_login_connected, login.provider.label))
        is CloudLoginState.Failed -> if (login.reason == CloudFailure.NO_BINARY) {
            CloudNotice(skin, stringResource(failureText(login.reason)), warn = true)
        } else {
            CloudNotice(skin, stringResource(failureText(login.reason)), warn = true) {
                AuraCloudOutlineButton(skin, stringResource(R.string.retry), onClick = { onRetry(login.provider) })
            }
        }
    }
}

private fun failureText(reason: CloudFailure): Int = when (reason) {
    CloudFailure.NO_BINARY -> R.string.cloud_unavailable
    CloudFailure.NO_NETWORK -> R.string.cloud_error_no_network
    CloudFailure.CANCELLED -> R.string.cloud_error_cancelled
    CloudFailure.TIMEOUT -> R.string.cloud_error_timeout
    CloudFailure.DENIED -> R.string.cloud_error_denied
    CloudFailure.RECONNECT -> R.string.cloud_error_reconnect
    CloudFailure.OTHER -> R.string.cloud_error_generic
}

/** The provider's sign-in, through rclone's local page, in a browser tab (a plain browser if no tab can open). */
private fun openCloudSignInPage(context: Context, url: String) {
    val uri = Uri.parse(url)
    runCatching { CustomTabsIntent.Builder().build().launchUrl(context, uri) }
        .recoverCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
