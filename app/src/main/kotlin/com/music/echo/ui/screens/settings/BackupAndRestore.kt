

package iad1tya.echo.music.ui.screens.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.db.entities.Song
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.ui.menu.AddToPlaylistDialogOnline
import iad1tya.echo.music.ui.menu.CsvColumnMappingDialog
import iad1tya.echo.music.ui.menu.CsvImportProgressDialog
import iad1tya.echo.music.ui.menu.LoadingScreen
import iad1tya.echo.music.viewmodels.BackupRestoreViewModel
import iad1tya.echo.music.viewmodels.ConvertedSongLog
import iad1tya.echo.music.viewmodels.CsvImportState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import iad1tya.echo.music.utils.dataStore
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

enum class BackupSubScreen { MAIN, IMPORT }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackupAndRestore(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: BackupRestoreViewModel = hiltViewModel(),
) {
    var importedTitle by remember { mutableStateOf("") }
    val importedSongs = remember { mutableStateListOf<Song>() }
    var showChoosePlaylistDialogOnline by rememberSaveable {
        mutableStateOf(false)
    }

    var isProgressStarted by rememberSaveable {
        mutableStateOf(false)
    }

    var progressPercentage by rememberSaveable {
        mutableIntStateOf(0)
    }

    
    var csvImportState by remember { mutableStateOf<CsvImportState?>(null) }
    var showCsvColumnMapping by rememberSaveable { mutableStateOf(false) }
    var showCsvImportProgress by rememberSaveable { mutableStateOf(false) }
    var csvImportProgress by rememberSaveable { mutableIntStateOf(0) }
    val csvRecentLogs = remember { mutableStateListOf<ConvertedSongLog>() }
    var pendingCsvUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val database = iad1tya.echo.music.LocalDatabase.current

    // Registry row 908: «Copia automática» (always on, row 2303) — the same ZIP as the local backup, by WorkManager, into
    // Downloads/Aura or a folder the user picks, the last 5 kept. Restored through «Importar desde archivo local», unchanged.
    val autoBackupFrequency by iad1tya.echo.music.utils.rememberEnumPreference(
        iad1tya.echo.music.backup.AutoBackupFrequencyKey,
        iad1tya.echo.music.backup.AutoBackupFrequency.WEEKLY,
    )
    val autoBackupFolder by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupFolderKey, "")
    val autoBackupLastOk by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupLastOkKey, 0L)
    val autoBackupLastFailed by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupLastFailedKey, 0L)
    val autoBackupLastDbFailed by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupLastDbFailedKey, 0L)
    val autoBackupLastEmpty by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupLastEmptyKey, 0L)
    val autoBackupShrunk by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupShrunkKey, false)
    val autoBackupAnchorAt by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupAnchorAtKey, 0L)
    val autoBackupElsewhere by iad1tya.echo.music.utils.rememberPreference(iad1tya.echo.music.backup.AutoBackupElsewhereKey, false)
    val autoBackupFolderName by androidx.compose.runtime.produceState<String?>(null, autoBackupFolder) {
        value = if (autoBackupFolder.isBlank()) null else kotlinx.coroutines.withContext(Dispatchers.IO) {
            runCatching { androidx.documentfile.provider.DocumentFile.fromTreeUri(context, android.net.Uri.parse(autoBackupFolder))?.name }.getOrNull()
        }
    }
    // Writes the settings first and schedules after, so a run never reads the folder before.
    fun applyAutoBackup(frequency: iad1tya.echo.music.backup.AutoBackupFrequency, folder: String? = null) {
        coroutineScope.launch {
            context.dataStore.edit { p ->
                p[iad1tya.echo.music.backup.AutoBackupFrequencyKey] = frequency.name
                if (folder != null) p[iad1tya.echo.music.backup.AutoBackupFolderKey] = folder
            }
            iad1tya.echo.music.backup.AutoBackupWorker.schedule(context, frequency)
            // Row 1177: a folder just chosen gets a copy now.
            if (folder != null) iad1tya.echo.music.backup.AutoBackupWorker.runOnce(context)
        }
    }
    val autoBackupFolderLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            applyAutoBackup(autoBackupFrequency, uri.toString())
        }
    // Some devices (no DocumentsUI: certain TVs, stripped ROMs, Android Go) have no folder picker and would crash with
    // ActivityNotFoundException, as StorageSettings already guards.
    fun pickAutoBackupFolder() {
        try {
            autoBackupFolderLauncher.launch(null)
        } catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(context, context.getString(R.string.export_directory_picker_unavailable), android.widget.Toast.LENGTH_LONG).show()
        }
    }

    var cloudStatus by remember { mutableStateOf("") }
    var showCloudRestoreConfirm by rememberSaveable { mutableStateOf(false) }
    // Row 2293: the copies made before each Google account had its own space may be somebody else's who uses the same license.
    var olderCopy by remember { mutableStateOf<String?>(null) }
    olderCopy?.let { older ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { olderCopy = null },
            title = { Text("Copia guardada con tu licencia") },
            text = { Text("Tu cuenta de Google no tiene ninguna copia propia. La que hay con tu licencia es de antes y puede ser de otra persona que también la usa. ¿Restaurarla aquí?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    ActionLog.tap(ActionId.BACKUP_CLOUD_RESTORE_CONFIRM)
                    olderCopy = null
                    coroutineScope.launch {
                        val tmp = java.io.File(context.cacheDir, "cloud_restore_${System.currentTimeMillis()}.zip")
                        restoreCloudCopy(context, tmp, iad1tya.echo.music.edge.EdgeClient.backupDownload(context, older, tmp), viewModel)
                    }
                }) { Text("Restaurar") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.BACKUP_CLOUD_RESTORE_CANCEL); olderCopy = null }) { Text("Cancelar") }
            },
        )
    }
    if (showCloudRestoreConfirm) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCloudRestoreConfirm = false },
            title = { Text("Restaurar desde la nube") },
            text = { Text("Se reemplazará tu biblioteca actual por la de la última copia y la app se reiniciará. ¿Continuar?") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    ActionLog.tap(ActionId.BACKUP_CLOUD_RESTORE_CONFIRM)
                    showCloudRestoreConfirm = false
                    coroutineScope.launch {
                        val secret = cloudSecret(context)
                        if (secret == null) {
                            android.widget.Toast.makeText(context, "Primero activa tu licencia o crea un código en Sincronizar dispositivos", android.widget.Toast.LENGTH_LONG).show()
                            return@launch
                        }
                        deleteCloudTemps(context)
                        val tmp = java.io.File(context.cacheDir, "cloud_restore_${System.currentTimeMillis()}.zip")
                        val download = iad1tya.echo.music.edge.EdgeClient.backupDownload(context, secret, tmp)
                        // Row 851: a code moves the copies to a new space; the ones made before under key + email are still restored
                        // when the code's space has none. Row 1831: for every license, not only a master key.
                        val older = licenseSecret(context)
                        if (download.exceptionOrNull()?.message == "no-backup" && older != null && older != secret) {
                            // Not restored unasked: it may be another person's.
                            tmp.delete()
                            olderCopy = older
                            return@launch
                        }
                        restoreCloudCopy(context, tmp, download, viewModel)
                    }
                }) { Text("Restaurar") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.BACKUP_CLOUD_RESTORE_CANCEL); showCloudRestoreConfirm = false }) { Text("Cancelar") }
            },
        )
    }

    val importJrLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val result = runCatching {
                    val content = context.contentResolver.openInputStream(uri)?.use {
                        it.readBytes().decodeToString()
                    } ?: return@runCatching null
                    val file = iad1tya.echo.music.playlistimport.JrPlaylistImporter.parse(content)
                    iad1tya.echo.music.playlistimport.JrPlaylistImporter.import(database, file)
                }.getOrNull()
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    val msg = if (result == null) {
                        "Couldn't import playlist"
                    } else {
                        "Imported ${result.resolved}/${result.total} tracks into \"${result.playlistName}\""
                    }
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }

    // Row 2376: what goes in the local copy is picked first.
    var showBackupChoice by rememberSaveable { mutableStateOf(false) }
    var backupChoice by rememberSaveable { mutableStateOf<iad1tya.echo.music.backup.BackupChoice?>(null) }
    val backupLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            if (uri != null) {
                viewModel.backupChosen(context, uri, "", backupChoice)
            }
        }
    val restoreLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                viewModel.restore(context, uri)
            }
        }
    // Row 2376: the copies of Downloads/Aura, on a device with no file picker.
    var backupCopies by remember { mutableStateOf<List<Pair<String, android.net.Uri>>?>(null) }
    val importPlaylistFromCsv =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            pendingCsvUri = uri
            // Read/parse the CSV off the main thread (previewCsvFile is suspend + Dispatchers.IO),
            // then apply the Compose state on Main. Avoids an ANR on large/cloud-backed files.
            coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                val previewState = viewModel.previewCsvFile(context, uri)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    csvImportState = previewState
                    showCsvColumnMapping = true
                }
            }
        }
    val importM3uLauncherOnline = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Read/parse the M3U off the main thread (loadM3UOnline is suspend + Dispatchers.IO),
        // then apply the Compose state on Main. Avoids an ANR on large/cloud-backed files.
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val result = viewModel.loadM3UOnline(context, uri)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                importedSongs.clear()
                importedSongs.addAll(result)

                if (importedSongs.isNotEmpty()) {
                    showChoosePlaylistDialogOnline = true
                }
            }
        }
    }

    // Selective migration (playlists / all artists / all EQ presets) — additive, never destructive.
    var showSelectiveExportDialog by rememberSaveable { mutableStateOf(false) }
    val selectedPlaylistIds = remember { mutableStateListOf<String>() }
    var includeArtists by rememberSaveable { mutableStateOf(true) }
    var includePresets by rememberSaveable { mutableStateOf(true) }
    val selectivePlaylists by viewModel.playlists.collectAsState()

    val selectiveExportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) viewModel.exportSelective(
                context, uri, selectedPlaylistIds.toList(), includeArtists, includePresets,
            )
        }
    val selectiveImportLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) viewModel.importSelective(context, uri)
        }

    var currentScreen by rememberSaveable { mutableStateOf(BackupSubScreen.MAIN) }

    BackHandler(enabled = currentScreen != BackupSubScreen.MAIN) {
        currentScreen = BackupSubScreen.MAIN
    }

    val titleRes = when (currentScreen) {
        BackupSubScreen.MAIN -> stringResource(R.string.backup_restore)
        BackupSubScreen.IMPORT -> "Import"
    }

    // Classic layout used Crossfade + Column(verticalScroll) with TopAppBar drawn AFTER the
    // content. Crossfade did not constrain height, so scroll never activated and Import options
    // (Spotify / whole-library migration) were clipped under the bar and mini-player.
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                title = { Text(titleRes) },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            ActionLog.tap(ActionId.BACKUP_BACK)
                            if (currentScreen != BackupSubScreen.MAIN) {
                                currentScreen = BackupSubScreen.MAIN
                            } else {
                                navController.navigateUp()
                            }
                        },
                        onLongClick = null,
                    ) {
                        Icon(
                            painterResource(R.drawable.arrow_back),
                            contentDescription = null,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Crossfade(
            targetState = currentScreen,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            label = "BackupSubScreen",
        ) { screen ->
            Column(
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(
                        LocalPlayerAwareWindowInsets.current.only(
                            WindowInsetsSides.Horizontal,
                        ),
                    )
                    .verticalScroll(rememberScrollState())
                    .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
            ) {
                when (screen) {
                    BackupSubScreen.MAIN -> {
                        Material3SettingsGroup(
                            items = listOf(
                                Material3SettingsItem(
                                    title = { Text("Copia de seguridad local") },
                                    description = { Text("Guarda en un archivo tu biblioteca (listas, me gusta, artistas, historial y letras), tus ecualizaciones y el tamaño de la pantalla; no lleva tus demás ajustes, tu sesión ni tu licencia") },
                                    icon = painterResource(R.drawable.backup),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_LOCAL_BACKUP)
                                        showBackupChoice = true
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Migración selectiva (Aura)") },
                                    description = {
                                        Text("Elige qué playlists migrar, y/o todos los artistas y todos los presets de EQ")
                                    },
                                    icon = painterResource(R.drawable.backup),
                                    onClick = { ActionLog.tap(ActionId.BACKUP_SELECTIVE_EXPORT); showSelectiveExportDialog = true },
                                ),
                            ),
                        )
                        Spacer(modifier = Modifier.padding(8.dp))

                        // Registry row 908: «Copia automática».
                        // Row 1176 (review): each outcome says what really happened (AutoBackupPolicy.status).
                        val autoBackupDateFormat = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT)
                        val autoBackupStatus = when (
                            iad1tya.echo.music.backup.AutoBackupPolicy.status(
                                autoBackupLastOk, autoBackupLastFailed, autoBackupLastDbFailed, autoBackupLastEmpty, autoBackupShrunk, autoBackupElsewhere,
                            )
                        ) {
                            iad1tya.echo.music.backup.AutoBackupStatus.FOLDER_FAILED -> stringResource(R.string.auto_backup_last_failed)
                            iad1tya.echo.music.backup.AutoBackupStatus.DB_FAILED -> stringResource(R.string.auto_backup_db_failed)
                            iad1tya.echo.music.backup.AutoBackupStatus.EMPTY -> stringResource(R.string.auto_backup_skipped_empty)
                            iad1tya.echo.music.backup.AutoBackupStatus.OK_SHRUNK -> stringResource(
                                R.string.auto_backup_last_ok_shrunk,
                                autoBackupDateFormat.format(java.util.Date(autoBackupLastOk)),
                                autoBackupDateFormat.format(java.util.Date(autoBackupAnchorAt)),
                            )
                            iad1tya.echo.music.backup.AutoBackupStatus.OK_ELSEWHERE -> stringResource(
                                R.string.auto_backup_last_ok_elsewhere,
                                autoBackupDateFormat.format(java.util.Date(autoBackupLastOk)),
                            )
                            iad1tya.echo.music.backup.AutoBackupStatus.OK -> stringResource(
                                R.string.auto_backup_last_ok,
                                autoBackupDateFormat.format(java.util.Date(autoBackupLastOk)),
                            )
                            iad1tya.echo.music.backup.AutoBackupStatus.PENDING -> stringResource(R.string.auto_backup_on_pending)
                        }
                        Material3SettingsGroup(
                            items = listOf(
                                Material3SettingsItem(
                                    title = { Text(stringResource(R.string.auto_backup_title)) },
                                    description = { Text(stringResource(R.string.auto_backup_desc) + "\n" + autoBackupStatus) },
                                    icon = painterResource(R.drawable.backup),
                                ),
                                Material3SettingsItem(
                                    title = { Text(stringResource(R.string.auto_backup_frequency)) },
                                    description = {
                                        Text(
                                            stringResource(
                                                if (autoBackupFrequency == iad1tya.echo.music.backup.AutoBackupFrequency.DAILY) R.string.auto_backup_daily
                                                else R.string.auto_backup_weekly,
                                            ),
                                        )
                                    },
                                    icon = painterResource(R.drawable.backup),
                                    onClick = {
                                        val next = if (autoBackupFrequency == iad1tya.echo.music.backup.AutoBackupFrequency.DAILY) {
                                            iad1tya.echo.music.backup.AutoBackupFrequency.WEEKLY
                                        } else {
                                            iad1tya.echo.music.backup.AutoBackupFrequency.DAILY
                                        }
                                        applyAutoBackup(next)
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text(stringResource(R.string.auto_backup_folder)) },
                                    description = { Text(autoBackupFolderName ?: stringResource(R.string.auto_backup_folder_none)) },
                                    icon = painterResource(R.drawable.backup),
                                    onClick = { pickAutoBackupFolder() },
                                ),
                            ),
                        )
                        Text(
                            stringResource(R.string.auto_backup_restore_hint),
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        Spacer(modifier = Modifier.padding(8.dp))

                        // Function 5 of the Worker plan: the same ZIP, encrypted on this phone, kept on Aura's server (last 3 copies).
                        Material3SettingsGroup(
                            items = listOf(
                                Material3SettingsItem(
                                    title = { Text("Guardar copia en la nube de Aura") },
                                    description = { Text(cloudStatus.ifBlank { "Cifrada en tu móvil: el servidor solo guarda bytes que no puede leer. Se conservan las últimas 3." }) },
                                    icon = painterResource(R.drawable.backup),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_CLOUD_BACKUP)
                                        coroutineScope.launch {
                                            val secret = cloudSecret(context)
                                            if (secret == null) {
                                                android.widget.Toast.makeText(context, "Primero activa tu licencia o crea un código en Sincronizar dispositivos", android.widget.Toast.LENGTH_LONG).show()
                                                return@launch
                                            }
                                            cloudStatus = "Guardando…"
                                            deleteCloudTemps(context)
                                            val tmp = java.io.File(context.cacheDir, "cloud_backup_${System.currentTimeMillis()}.zip")
                                            val made = kotlinx.coroutines.CompletableDeferred<Boolean>()
                                            viewModel.backup(context, android.net.Uri.fromFile(tmp)) { made.complete(it) }
                                            // The unencrypted copy never stays behind, also when the screen is left mid-upload.
                                            val result = try {
                                                if (made.await()) iad1tya.echo.music.edge.EdgeClient.backupUpload(context, secret, tmp)
                                                else Result.failure(IllegalStateException("zip"))
                                            } finally {
                                                tmp.delete()
                                            }
                                            cloudStatus = ""
                                            result.fold(
                                                onSuccess = {
                                                    android.widget.Toast.makeText(context, "Copia guardada en la nube de Aura", android.widget.Toast.LENGTH_LONG).show()
                                                    cloudStatus = cloudInfoText(context, secret)
                                                },
                                                onFailure = {
                                                    val msg = when (it.message) {
                                                        "too-big" -> "La copia es demasiado grande para la nube (máximo 230 MB)"
                                                        "no-address" -> "Los servicios de Aura están apagados (Ajustes ▸ Servicios Aura)"
                                                        else -> "No se pudo guardar la copia"
                                                    }
                                                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                                                },
                                            )
                                        }
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Restaurar la última copia de la nube") },
                                    description = { Text("Reemplaza tu biblioteca por la de la copia y reinicia la app") },
                                    icon = painterResource(R.drawable.restore),
                                    onClick = { ActionLog.tap(ActionId.BACKUP_CLOUD_RESTORE); showCloudRestoreConfirm = true },
                                ),
                            ),
                        )
                        Spacer(modifier = Modifier.padding(8.dp))

                        Material3SettingsGroup(
                            items = listOf(
                                Material3SettingsItem(
                                    title = { Text("Importar") },
                                    description = { Text("Restaura datos desde copias de seguridad u otras fuentes") },
                                    icon = painterResource(R.drawable.restore),
                                    onClick = { ActionLog.tap(ActionId.BACKUP_IMPORT); currentScreen = BackupSubScreen.IMPORT },
                                ),
                            ),
                        )
                    }
                    BackupSubScreen.IMPORT -> {
                        Material3SettingsGroup(
                            title = "Import Data",
                            items = listOf(
                                Material3SettingsItem(
                                    title = { Text("Importar desde Spotify") },
                                    icon = painterResource(R.drawable.ic_spotify),
                                    onClick = { ActionLog.tap(ActionId.BACKUP_IMPORT_SPOTIFY); navController.navigate("settings/spotify_import") },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Importar desde archivo local") },
                                    icon = painterResource(R.drawable.restore),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_LOCAL_RESTORE)
                                        // Use */* so the custom ".backup" file is always selectable:
                                        // SAF derives MIME from the unknown ".backup" extension and an
                                        // octet-stream-only filter greys it out on many devices.
                                        try {
                                            if (iad1tya.echo.music.backup.DownloadsBackupFolder.noFilePicker(context, android.content.Intent.ACTION_OPEN_DOCUMENT)) throw android.content.ActivityNotFoundException()
                                            restoreLauncher.launch(arrayOf("*/*"))
                                        } catch (_: android.content.ActivityNotFoundException) {
                                            coroutineScope.launch(Dispatchers.IO) {
                                                backupCopies = iad1tya.echo.music.backup.DownloadsBackupFolder.copies(context)
                                            }
                                        }
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Importar lista 'm3u'") },
                                    icon = painterResource(R.drawable.playlist_add),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_IMPORT_M3U)
                                        importM3uLauncherOnline.launch(arrayOf("audio/*"))
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Importar lista 'csv'") },
                                    icon = painterResource(R.drawable.playlist_add),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_IMPORT_CSV)
                                        importPlaylistFromCsv.launch(
                                            arrayOf(
                                                "text/csv",
                                                "text/comma-separated-values",
                                                "application/csv",
                                                "text/plain",
                                            ),
                                        )
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Importar lista de Aura Hi-Res Player") },
                                    description = { Text(".jrpl.json exported from the desktop app") },
                                    icon = painterResource(R.drawable.playlist_add),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_IMPORT_JR)
                                        importJrLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                    },
                                ),
                                Material3SettingsItem(
                                    title = { Text("Importar migración selectiva (Aura)") },
                                    description = {
                                        Text("Playlists, artistas y presets exportados de Aura — aditivo, no borra nada")
                                    },
                                    icon = painterResource(R.drawable.restore),
                                    onClick = {
                                        ActionLog.tap(ActionId.BACKUP_SELECTIVE_IMPORT)
                                        selectiveImportLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                ),
                            ),
                        )
                    }
                }
            }
        }
    }

    AddToPlaylistDialogOnline(
        isVisible = showChoosePlaylistDialogOnline,
        allowSyncing = false,
        initialTextFieldValue = importedTitle,
        songs = importedSongs,
        onDismiss = { showChoosePlaylistDialogOnline = false },
        onProgressStart = { newVal -> isProgressStarted = newVal },
        onPercentageChange = { newPercentage -> progressPercentage = newPercentage }
    )

    LaunchedEffect(progressPercentage, isProgressStarted) {
        if (isProgressStarted && progressPercentage == 99) {
            delay(10000)
            if (progressPercentage == 99) {
                isProgressStarted = false
                progressPercentage = 0
            }
        }
    }

    LoadingScreen(
        isVisible = isProgressStarted,
        value = progressPercentage,
        onDismissRequest = {
            isProgressStarted = false
            progressPercentage = 0
        },
    )

    
    csvImportState?.let { state ->
        CsvColumnMappingDialog(
            isVisible = showCsvColumnMapping,
            csvState = state,
            onDismiss = {
                showCsvColumnMapping = false
                csvImportState = null
            },
            onConfirm = { mappingState ->
                showCsvColumnMapping = false
                csvImportState = mappingState
                pendingCsvUri?.let { uri ->
                    showCsvImportProgress = true
                    coroutineScope.launch(Dispatchers.Default) {
                        val result = viewModel.importPlaylistFromCsv(
                            context,
                            uri,
                            mappingState,
                            onProgress = { progress ->
                                csvImportProgress = progress
                            },
                            onLogUpdate = { logs ->
                                csvRecentLogs.clear()
                                csvRecentLogs.addAll(logs)
                            },
                        )
                        importedSongs.clear()
                        importedSongs.addAll(result)
                        // Audit phase 3 (2026-12-17): an empty result closed nothing and the progress dialog (no dismiss) hung.
                        showCsvImportProgress = false
                        csvImportProgress = 0
                        csvRecentLogs.clear()
                        if (result.isNotEmpty()) {
                            showChoosePlaylistDialogOnline = true
                        }
                    }
                }
            },
        )
    }

    
    CsvImportProgressDialog(
        isVisible = showCsvImportProgress,
        progress = csvImportProgress,
        recentLogs = csvRecentLogs.toList(),
        onDismiss = {

        },
    )

    if (showBackupChoice) {
        val amounts by androidx.compose.runtime.produceState(emptyMap<iad1tya.echo.music.backup.BackupPart, Int>()) { value = viewModel.backupAmounts() }
        BackupChoiceDialog(
            playlists = selectivePlaylists,
            amounts = amounts,
            onDismiss = { showBackupChoice = false },
            onSave = { choice ->
                showBackupChoice = false
                backupChoice = choice
                val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                val name = "${context.getString(R.string.app_name)}_${LocalDateTime.now().format(formatter)}.backup"
                try {
                    if (iad1tya.echo.music.backup.DownloadsBackupFolder.noFilePicker(context, android.content.Intent.ACTION_CREATE_DOCUMENT)) throw android.content.ActivityNotFoundException()
                    backupLauncher.launch(name)
                } catch (_: android.content.ActivityNotFoundException) {
                    viewModel.backupChosen(context, null, name, choice)
                }
            },
        )
    }
    backupCopies?.let { copies ->
        BackupCopiesDialog(copies, onDismiss = { backupCopies = null }, onPick = { uri -> backupCopies = null; viewModel.restore(context, uri) })
    }

    if (showSelectiveExportDialog) {
        SelectiveExportDialog(
            playlists = selectivePlaylists,
            selectedIds = selectedPlaylistIds,
            includeArtists = includeArtists,
            includePresets = includePresets,
            onToggleArtists = { includeArtists = it },
            onTogglePresets = { includePresets = it },
            onDismiss = { showSelectiveExportDialog = false },
            onExport = {
                showSelectiveExportDialog = false
                val formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                selectiveExportLauncher.launch("aura-migracion-${LocalDateTime.now().format(formatter)}.json")
            },
        )
    }
}

@Composable
private fun SelectiveExportDialog(
    playlists: List<iad1tya.echo.music.db.entities.Playlist>,
    selectedIds: androidx.compose.runtime.snapshots.SnapshotStateList<String>,
    includeArtists: Boolean,
    includePresets: Boolean,
    onToggleArtists: (Boolean) -> Unit,
    onTogglePresets: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onExport: () -> Unit,
) {
    iad1tya.echo.music.ui.component.AuraAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Migración selectiva") },
        text = {
            Column {
                Text(
                    "Elige qué exportar a un archivo. Al importarlo se añade a tu biblioteca sin borrar nada.",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.padding(4.dp))
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(checked = includeArtists, onCheckedChange = onToggleArtists)
                    Spacer(Modifier.padding(4.dp))
                    Text("Todos los artistas seguidos")
                }
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Switch(checked = includePresets, onCheckedChange = onTogglePresets)
                    Spacer(Modifier.padding(4.dp))
                    Text("Todos los presets de EQ")
                }
                Spacer(Modifier.padding(4.dp))
                Text("Playlists (elige cuáles):", style = androidx.compose.material3.MaterialTheme.typography.titleSmall)
                if (playlists.isEmpty()) {
                    Text(
                        "No tienes playlists.",
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 240.dp),
                    ) {
                        items(playlists) { pl ->
                            val id = pl.playlist.id
                            val checked = selectedIds.contains(id)
                            androidx.compose.foundation.layout.Row(
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { ActionLog.tap(ActionId.BACKUP_SELECTIVE_ITEM); if (checked) selectedIds.remove(id) else selectedIds.add(id) }
                                    .padding(vertical = 4.dp),
                            ) {
                                androidx.compose.material3.Checkbox(
                                    checked = checked,
                                    onCheckedChange = { if (it) selectedIds.add(id) else selectedIds.remove(id) },
                                )
                                Spacer(Modifier.padding(4.dp))
                                Text(pl.playlist.name)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { ActionLog.tap(ActionId.BACKUP_SELECTIVE_EXPORT_CONFIRM); onExport() },
                enabled = selectedIds.isNotEmpty() || includeArtists || includePresets,
            ) { Text("Exportar") }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.BACKUP_SELECTIVE_EXPORT_CANCEL); onDismiss() }) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

/** Restores the copy downloaded to [tmp], or says why there is none. */
private fun restoreCloudCopy(context: android.content.Context, tmp: java.io.File, download: Result<Unit>, viewModel: BackupRestoreViewModel) {
    download.fold(
        onSuccess = { viewModel.restore(context, android.net.Uri.fromFile(tmp)) },
        onFailure = {
            tmp.delete()
            val msg = when (it.message) {
                "no-backup" -> "No hay ninguna copia en la nube para tu cuenta"
                "wrong-secret" -> "La copia no se pudo abrir con tu código o licencia actuales"
                "no-address" -> "Los servicios de Aura están apagados (Ajustes ▸ Servicios Aura)"
                else -> "No se pudo descargar la copia"
            }
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
        },
    )
}

/**
 * The secret behind the user's cloud copies: the typed pairing code, else the license key + purchase email + the Google account in use;
 * null when there is none.
 */
private suspend fun cloudSecret(context: android.content.Context): String? {
    val prefs = context.dataStore.data.first()
    val code = iad1tya.echo.music.devicesync.SyncCode.normalize(prefs[iad1tya.echo.music.devicesync.DeviceSyncCodeKey].orEmpty())
    val identity = iad1tya.echo.music.license.LicenseManager.purchaseIdentity(context)
    return iad1tya.echo.music.edge.BackupCrypto.secretFor(code, identity?.first, identity?.second, iad1tya.echo.music.devicesync.SyncCode.accountOf(prefs))
}

/**
 * Rows 851 and 1831: the key + email secret of the license (where its copies lived before a pairing code was typed); null without
 * one. A master key and an ordinary license alike: an ordinary one that typed a code also had its copies there.
 */
private fun licenseSecret(context: android.content.Context): String? {
    val identity = iad1tya.echo.music.license.LicenseManager.purchaseIdentity(context) ?: return null
    return iad1tya.echo.music.edge.BackupCrypto.secretFor(null, identity.first, identity.second)
}

/**
 * The decrypted or not-yet-encrypted copies an earlier cloud backup or restore left in the cache (a restore restarts the app). Only
 * ones over an hour old (chosen, not measured: far past the 60 s upload and download timeouts), so a copy or restore still running
 * after a second tap keeps its file.
 */
private fun deleteCloudTemps(context: android.content.Context) {
    val cutoff = System.currentTimeMillis() - 3_600_000L
    context.cacheDir.listFiles()?.forEach { f ->
        if (f.isFile && (f.name.startsWith("cloud_backup_") || f.name.startsWith("cloud_restore_")) && f.name.endsWith(".zip") &&
            f.lastModified() < cutoff
        ) f.delete()
    }
}

private suspend fun cloudInfoText(context: android.content.Context, secret: String): String {
    val info = iad1tya.echo.music.edge.EdgeClient.backupInfo(context, secret) ?: return ""
    if (info.copies == 0) return ""
    val whenText = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT).format(java.util.Date(info.newestAtMs))
    return "Última copia: $whenText · ${info.copies} guardadas"
}
