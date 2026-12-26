

package iad1tya.echo.music.echomusic.updater


import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Observer
import androidx.navigation.NavHostController
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import iad1tya.echo.music.ui.component.auraSettingsBarPlate
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.utils.get
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.R
import coil3.compose.AsyncImage
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import iad1tya.echo.music.echomusic.updater.downloadmanager.UpdateDownloadWorker
import iad1tya.echo.music.echomusic.updater.downloadmanager.DownloadNotificationManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern
import iad1tya.echo.music.ui.component.ChangelogItem
import iad1tya.echo.music.ui.component.leadingItemShape
import iad1tya.echo.music.ui.component.middleItemShape
import iad1tya.echo.music.ui.component.endItemShape
import iad1tya.echo.music.ui.component.detachedItemShape
import iad1tya.echo.music.ui.component.parseMarkdown
import iad1tya.echo.music.ui.component.AnimatedActionButton
import iad1tya.echo.music.ui.component.ExpressiveIconButton
import iad1tya.echo.music.ui.component.ErrorSnackbar
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.SnackbarHostState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.ClickableText
import androidx.compose.ui.text.style.TextDecoration
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.component.AuraOutlinedButton
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraShapes
import iad1tya.echo.music.ui.newui.AuraType

data class ChangelogSection(val title: String, val items: List<String>)

sealed class EchoUpdateStatus {
    object Idle : EchoUpdateStatus()
    object Checking : EchoUpdateStatus()
    data class Available(
        val version: String,
        val changelog: List<ChangelogSection>,
        val size: String,
        /** Exact asset size in bytes, as GitHub reports it — the authority on "is the file complete". */
        val sizeBytes: Long,
        val releaseDate: String,
        val description: String?,
        val imageUrl: String?,
        val apkUrl: String?
    ) : EchoUpdateStatus()

    data class NoUpdate(val version: String) : EchoUpdateStatus()
    data class Error(val message: String) : EchoUpdateStatus()
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateScreen(navController: NavHostController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<EchoUpdateStatus>(EchoUpdateStatus.NoUpdate(BuildConfig.VERSION_NAME)) }
    var isDownloading by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0f) }
    var isDownloadComplete by remember { mutableStateOf(false) }
    var downloadedFile by remember { mutableStateOf<File?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    // The release this screen is currently offering. EVERY piece of download state is keyed on it: a
    // WorkManager result, a file on disk or a notification belonging to a different release must not
    // be able to drive this screen. Null until a check says an update exists.
    val offeredVersion = remember { mutableStateOf<String?>(null) }

    val currentVersion = BuildConfig.VERSION_NAME
    val autoUpdateCheckEnabled = getAutoUpdateCheckSetting(context)

    LaunchedEffect(Unit) {
        DownloadNotificationManager.initialize(context)
    }


    // Observe the download WorkInfo with an observer that is explicitly removed when this
    // composable leaves composition. Using observeForever inside a LaunchedEffect would leak
    // the observer (and duplicate it on every screen re-entry), since observeForever is not
    // tied to the composition/coroutine lifecycle. DisposableEffect guarantees cleanup.
    //
    // Keyed on the offered version, and filtered by that version's tag. WorkManager REPLAYS the last
    // result of a unique work name for days, so after any earlier update the first thing this screen
    // used to receive was the PREVIOUS release's SUCCEEDED run, complete with the path of the APK it
    // had downloaded back then. That is what turned the action button into "Install" the moment the
    // screen opened and installed the old build — no download, no error, no way to tell.
    DisposableEffect(offeredVersion.value) {
        val version = offeredVersion.value
        if (version == null) {
            onDispose { }
        } else {
            val wantedTag = UpdateApkFiles.versionTag(version)
            val liveData = WorkManager.getInstance(context)
                .getWorkInfosForUniqueWorkLiveData(UpdateDownloadWorker.WORK_NAME)
            val observer = Observer<List<WorkInfo>> { workInfos ->
                val workInfo = workInfos?.firstOrNull { it.tags.contains(wantedTag) } ?: return@Observer

                when (workInfo.state) {
                    WorkInfo.State.RUNNING -> {
                        isDownloading = true
                        downloadProgress = workInfo.progress.getFloat("progress", 0f)
                    }
                    WorkInfo.State.SUCCEEDED -> {
                        isDownloading = false
                        val filePath = workInfo.outputData.getString("file_path")
                        if (filePath != null) {
                            downloadedFile = File(filePath)
                            isDownloadComplete = true
                        }
                    }
                    WorkInfo.State.FAILED -> {
                        isDownloading = false
                        val signature = workInfo.outputData.getString(UpdateDownloadWorker.KEY_FAILURE) ==
                            UpdateDownloadWorker.FAILURE_SIGNATURE
                        if (signature) {
                            isDownloadComplete = false
                            downloadedFile = null
                        }
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                context.getString(
                                    if (signature) R.string.update_signature_different else R.string.download_failed,
                                ),
                            )
                        }
                    }
                    WorkInfo.State.CANCELLED -> {
                        isDownloading = false
                        downloadProgress = 0f
                    }
                    else -> {}
                }
            }
            liveData.observeForever(observer)
            onDispose {
                liveData.removeObserver(observer)
            }
        }
    }

    // Second gate, on the file itself: a path is only worth an "Install" button if the archive at the
    // end of it really is this release. getPackageArchiveInfo reads the version out of the APK, so a
    // leftover, truncated or tampered file answers for itself and is thrown away instead of installed.
    LaunchedEffect(isDownloadComplete, downloadedFile, offeredVersion.value) {
        val file = downloadedFile
        val version = offeredVersion.value
        if (!isDownloadComplete || file == null || version == null) return@LaunchedEffect
        val exists = withContext(Dispatchers.IO) { file.isFile }
        if (!exists) {
            isDownloadComplete = false
            downloadedFile = null
            downloadProgress = 0f
            return@LaunchedEffect
        }
        val gate = withContext(Dispatchers.IO) {
            ApkVersionInspector.installGate(context, file, version)
        }
        when (gate) {
            UpdateApkFiles.InstallGate.INSTALL -> Unit
            UpdateApkFiles.InstallGate.REDOWNLOAD -> {
                withContext(Dispatchers.IO) { file.delete() }
                isDownloadComplete = false
                downloadedFile = null
                downloadProgress = 0f
                snackbarHostState.showSnackbar(context.getString(R.string.update_version_mismatch))
            }
            // Never delete here: that file is what keeps a re-tap from downloading it again.
            UpdateApkFiles.InstallGate.SIGNATURE_MISMATCH -> {
                isDownloadComplete = false
                downloadedFile = null
                snackbarHostState.showSnackbar(context.getString(R.string.update_signature_different))
            }
        }
    }

    fun triggerUpdateCheck() {
        status = EchoUpdateStatus.Checking
        scope.launch {
            
            delay(1000L)
            checkForUpdate(
                context = context,
                onSuccess = { tag, isAvailable, changelog, size, sizeBytes, date, description, imageUrl, apkUrl ->
                    saveLastCheckedTime(context, LocalDateTime.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a")))
                    saveUpdateAvailableState(context, isAvailable, tag)
                    // Re-key the download state on whatever release the server is offering NOW. If it
                    // is not the one the screen was showing, the old download state is meaningless.
                    val newVersion = tag.takeIf { isAvailable }
                    if (offeredVersion.value != newVersion) {
                        offeredVersion.value = newVersion
                        isDownloading = false
                        isDownloadComplete = false
                        downloadedFile = null
                        downloadProgress = 0f
                    }
                    status = if (isAvailable) {
                        EchoUpdateStatus.Available(
                            version = tag,
                            changelog = changelog,
                            size = size,
                            sizeBytes = sizeBytes,
                            releaseDate = date,
                            description = description,
                            imageUrl = imageUrl,
                            apkUrl = apkUrl
                        )
                    } else {
                        EchoUpdateStatus.NoUpdate(tag)
                    }
                },
                onError = {
                    status = EchoUpdateStatus.Error(context.getString(R.string.cant_check_updates))
                }
            )
        }
    }

    LaunchedEffect(Unit) {
        if (autoUpdateCheckEnabled) {
            triggerUpdateCheck()
        }
    }

    // Row 2298: this screen's installer and its direct link leave a copy of the library first, as the card does.
    var savingCopy by remember { mutableStateOf(false) }
    var afterFailedCopy by remember { mutableStateOf<(() -> Unit)?>(null) }
    fun withLibraryCopy(next: () -> Unit) {
        if (savingCopy) return
        savingCopy = true
        scope.launch {
            try {
                if (!UpdateBackup.restoreRunning() && UpdateBackup.freshCopy()) {
                    next()
                    return@launch
                }
                when (UpdateBackup.beforeInstall(context)) {
                    UpdateBackup.Outcome.FAILED -> afterFailedCopy = next
                    UpdateBackup.Outcome.RESTORING ->
                        android.widget.Toast.makeText(context, R.string.update_card_restore_running, android.widget.Toast.LENGTH_LONG).show()
                    else -> next()
                }
            } finally {
                savingCopy = false
            }
        }
    }
    afterFailedCopy?.let { next ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { afterFailedCopy = null },
            title = { Text(stringResource(R.string.update_card_backup_failed_title)) },
            text = { Text(stringResource(R.string.update_card_backup_failed_body)) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    ActionLog.tap(ActionId.UPDCARD_RETRY)
                    afterFailedCopy = null
                    withLibraryCopy(next)
                }) { Text(stringResource(R.string.retry)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    ActionLog.tap(ActionId.UPDCARD_INSTALL_ANYWAY)
                    afterFailedCopy = null
                    if (!UpdateBackup.restoreRunning()) next()
                }) { Text(stringResource(R.string.update_card_install_anyway)) }
            },
        )
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    // Owner 2026-12-02 («Pantalla de Actualización»): on the Aura ground every piece below wears Aura colours and type
    // (bar, back plate, actions, spinner, states, changelog, progress). Same states, texts, taps and logs; light ground: Material.
    val premium = iad1tya.echo.music.ui.newui.rememberAuraPanelSkin().darkGround
    // Owner 2026-12-03 («en la tablet… cuando voy a actualizar se ve muy vacía la interfaz»): a wide window (the wide
    // shell's own rule, so never a phone on its side) centres the screen instead of leaving it against the left edge, and
    // an expanded one with an update on offer splits it: the release and its download on the left, above «Más tarde» /
    // «Actualización», the changelog on the right. A phone keeps the layout it had.
    val window = iad1tya.echo.music.ui.newui.auraWindowInfo()
    val wideWindow = iad1tya.echo.music.ui.utils.isWideLayoutWindow(window.widthDp, window.heightDp)
    val twoPane = wideWindow && status is EchoUpdateStatus.Available &&
        iad1tya.echo.music.ui.newui.auraPaneWidthDp() >= iad1tya.echo.music.ui.newui.AURA_EXPANDED_MIN_WIDTH_DP
    // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): in Ajustes' right pane, on the deep ground, the screen lets the
    // index's ground show; its bar and its foot wear the bar plate.
    val deepSettings = premium && iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()
    val ground = if (deepSettings) Color.Transparent else if (premium) AuraPalette.Ground else MaterialTheme.colorScheme.background

    Scaffold(
        topBar = {
            LargeTopAppBar(
                modifier = Modifier.auraSettingsBarPlate(deepSettings),
                title = {
                    val titleText = if (status is EchoUpdateStatus.Available) {
                        buildAnnotatedString {
                            append(stringResource(R.string.new_update) + " ")
                            withStyle(
                                SpanStyle(
                                    color = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold
                                )
                            ) {
                                append((status as EchoUpdateStatus.Available).version)
                            }
                        }
                    } else {
                        AnnotatedString(stringResource(R.string.settings_check_updates_title))
                    }
                    Text(text = titleText, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    Box(modifier = Modifier.padding(start = 16.dp, end = 16.dp)) {
                        ExpressiveIconButton(
                            onClick = { ActionLog.tap(ActionId.UPDATE_CANCEL); navController.navigateUp() },
                            painter = painterResource(R.drawable.arrow_back),
                            contentDescription = stringResource(R.string.cancel),
                            containerColor = if (premium) AuraPalette.SurfaceFill else MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = if (premium) AuraPalette.OnGround else MaterialTheme.colorScheme.onSurface,
                            border = if (premium) BorderStroke(1.dp, AuraPalette.SurfaceLine) else null,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = if (premium) {
                    // The Aura bar (the ground, then the raised ground once scrolled), as Música local and Registros.
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = ground,
                        scrolledContainerColor = AuraPalette.GroundRaised,
                        titleContentColor = AuraPalette.OnGround,
                    )
                } else {
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                }
            )
        },
        bottomBar = {
            Surface(
                color = ground,
                modifier = Modifier.fillMaxWidth().auraSettingsBarPlate(deepSettings)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(WindowInsets.navigationBars.asPaddingValues())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = if (twoPane) Alignment.Start else Alignment.CenterHorizontally
                ) {
                    if (savingCopy) {
                        Text(
                            text = stringResource(R.string.update_card_backing_up),
                            style = if (premium) AuraType.RowSubtitle else MaterialTheme.typography.bodyMedium,
                            color = if (premium) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                    }
                    when (val currentStatus = status) {
                        is EchoUpdateStatus.Idle, is EchoUpdateStatus.Checking, is EchoUpdateStatus.NoUpdate, is EchoUpdateStatus.Error -> {
                            AnimatedActionButton(
                                text = stringResource(R.string.check_for_update),
                                onClick = { ActionLog.tap(ActionId.UPDATE_CHECK); triggerUpdateCheck() },
                                enabled = currentStatus !is EchoUpdateStatus.Checking && !isDownloading,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        is EchoUpdateStatus.Available -> {
                            Row(
                                // Two panes: under the left one, the same width as its content.
                                modifier = Modifier.fillMaxWidth(if (twoPane) UPDATE_TWO_PANE_LEFT_FRACTION else 1f),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                AnimatedActionButton(
                                    text = stringResource(R.string.later),
                                    onClick = { ActionLog.tap(ActionId.UPDATE_LATER); navController.navigateUp() },
                                    modifier = Modifier.weight(1f),
                                    isOutlined = true,
                                    enabled = !isDownloading
                                )
                                AnimatedActionButton(
                                    text = if (isDownloading) "${(downloadProgress * 100).toInt()}%" else if (isDownloadComplete) stringResource(R.string.install) else stringResource(R.string.update_available),
                                    onClick = {
                                        ActionLog.tap(ActionId.UPDATE_INSTALL)
                                        if (isDownloadComplete) {
                                            val file = downloadedFile
                                            if (file == null || !file.exists()) {
                                                isDownloadComplete = false
                                                downloadedFile = null
                                                downloadProgress = 0f
                                                return@AnimatedActionButton
                                            }
                                            file.let { f ->
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                    if (!context.packageManager.canRequestPackageInstalls()) {
                                                        val intent = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                                                            data = Uri.parse("package:${context.packageName}")
                                                        }
                                                        context.startActivity(intent)
                                                        return@let
                                                    }
                                                }
                                                // Last gate before the system installer, re-run at the moment of
                                                // the tap: the archive must declare the version we are offering
                                                // (a stale or truncated file cannot fake that) AND carry our
                                                // signing certificate (a tampered/MITM'd APK cannot fake that).
                                                when (ApkVersionInspector.installGate(context, f, currentStatus.version)) {
                                                    UpdateApkFiles.InstallGate.INSTALL -> Unit
                                                    UpdateApkFiles.InstallGate.REDOWNLOAD -> {
                                                        f.delete()
                                                        isDownloadComplete = false
                                                        downloadedFile = null
                                                        downloadProgress = 0f
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            context.getString(R.string.update_version_mismatch),
                                                            android.widget.Toast.LENGTH_LONG
                                                        ).show()
                                                        return@let
                                                    }
                                                    UpdateApkFiles.InstallGate.SIGNATURE_MISMATCH -> {
                                                        android.widget.Toast.makeText(
                                                            context,
                                                            context.getString(R.string.update_signature_different),
                                                            android.widget.Toast.LENGTH_LONG
                                                        ).show()
                                                        return@let
                                                    }
                                                }
                                                withLibraryCopy {
                                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", f)
                                                    val installIntent = Intent(Intent.ACTION_VIEW).apply {
                                                        setDataAndType(uri, "application/vnd.android.package-archive")
                                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                    }
                                                    ContextCompat.startActivity(context, installIntent, null)
                                                }
                                            }
                                        } else {
                                            val urlToDownload = currentStatus.apkUrl ?: "https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/${currentStatus.version}/${UpdateApkFiles.apkFileName(currentStatus.version)}"
                                            isDownloading = true
                                            scope.launch {
                                                val workManager = WorkManager.getInstance(context)
                                                val versionTag = UpdateApkFiles.versionTag(currentStatus.version)
                                                // A run left ENQUEUED by a failed attempt keeps ITS OWN input
                                                // data — the previous release's URL. Under a blanket KEEP that
                                                // stale run swallowed every later tap and then downloaded the
                                                // old APK. KEEP still applies to a run for THIS version, so a
                                                // re-tap resumes it instead of restarting.
                                                val pendingOtherVersion = withContext(Dispatchers.IO) {
                                                    runCatching {
                                                        workManager
                                                            .getWorkInfosForUniqueWork(UpdateDownloadWorker.WORK_NAME)
                                                            .get()
                                                            .any { !it.state.isFinished && !it.tags.contains(versionTag) }
                                                    }.getOrDefault(false)
                                                }
                                                val downloadRequest = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
                                                    .setInputData(
                                                        workDataOf(
                                                            UpdateDownloadWorker.KEY_APK_URL to urlToDownload,
                                                            UpdateDownloadWorker.KEY_VERSION to currentStatus.version,
                                                            UpdateDownloadWorker.KEY_FILE_SIZE to currentStatus.size,
                                                            UpdateDownloadWorker.KEY_FILE_SIZE_BYTES to currentStatus.sizeBytes,
                                                        )
                                                    )
                                                    .setConstraints(
                                                        androidx.work.Constraints.Builder()
                                                            .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED)
                                                            .build()
                                                    )
                                                    .setBackoffCriteria(androidx.work.BackoffPolicy.LINEAR, 10, java.util.concurrent.TimeUnit.SECONDS)
                                                    .addTag(UpdateDownloadWorker.WORK_NAME)
                                                    .addTag(versionTag)
                                                    .build()
                                                val enqueued = runCatching {
                                                    workManager.enqueueUniqueWork(
                                                        UpdateDownloadWorker.WORK_NAME,
                                                        if (pendingOtherVersion) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                                                        downloadRequest,
                                                    )
                                                }.isSuccess
                                                if (!enqueued) {
                                                    // Never leave the button stuck on "downloading" for a
                                                    // download that was never queued.
                                                    isDownloading = false
                                                    snackbarHostState.showSnackbar(context.getString(R.string.download_failed))
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = !savingCopy && (!isDownloading || isDownloadComplete)
                                )
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { ErrorSnackbar(hostState = snackbarHostState) },
        containerColor = ground,
        modifier = Modifier
            .then(
                when {
                    twoPane -> Modifier
                    // Centred, on the screen's own ground (the sides used to show whatever was behind, on the right only).
                    wideWindow -> Modifier
                        .fillMaxSize()
                        .background(ground)
                        .wrapContentWidth(Alignment.CenterHorizontally)
                        .widthIn(max = 700.dp)
                    else -> Modifier.widthIn(max = 700.dp)
                },
            )
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    val contentModifier = if (status is EchoUpdateStatus.Available && !twoPane) {
                        Modifier.fillMaxWidth()
                    } else {
                        Modifier.fillParentMaxSize()
                    }

                    Box(
                        modifier = contentModifier,
                        contentAlignment = Alignment.Center
                    ) {
                        when (val currentStatus = status) {
                            is EchoUpdateStatus.Checking -> {
                                if (premium) {
                                    CircularProgressIndicator(color = AuraPalette.Teal)
                                } else {
                                    androidx.compose.material3.ContainedLoadingIndicator(
                                        modifier = Modifier.size(64.dp)
                                    )
                                }
                            }

                            is EchoUpdateStatus.NoUpdate -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.deployed_app_update),
                                        contentDescription = null,
                                        modifier = Modifier.size(120.dp),
                                        tint = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Text(
                                        text = stringResource(R.string.on_latest_version),
                                        style = if (premium) AuraType.ContentSection else MaterialTheme.typography.titleLarge,
                                        color = if (premium) AuraPalette.OnGround else MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Text(
                                        text = stringResource(R.string.current_version_v, currentStatus.version),
                                        style = if (premium) AuraType.RowSubtitle else MaterialTheme.typography.bodyMedium,
                                        color = if (premium) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            is EchoUpdateStatus.Error -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.error),
                                        contentDescription = null,
                                        modifier = Modifier.size(120.dp),
                                        tint = if (premium) AuraPalette.StatusRed else MaterialTheme.colorScheme.error
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    Text(
                                        text = currentStatus.message,
                                        style = if (premium) AuraType.ContentSection else MaterialTheme.typography.titleLarge,
                                        color = if (premium) AuraPalette.StatusRed else MaterialTheme.colorScheme.error,
                                        textAlign = TextAlign.Center,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    val openDirectDownload = {
                                        ActionLog.tap(ActionId.UPDATE_DIRECT_DOWNLOAD)
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/hck0n3/Aura-Hi-Res-v2/releases/latest"))
                                        withLibraryCopy { ContextCompat.startActivity(context, intent, null) }
                                    }
                                    if (premium) {
                                        // The Aura secondary pill (SurfaceFill + hairline) with the link in teal.
                                        AuraOutlinedButton(onClick = openDirectDownload) {
                                            Text(
                                                text = "Descarga directa",
                                                style = AuraType.Chip,
                                                color = AuraPalette.Teal,
                                            )
                                        }
                                    } else {
                                        androidx.compose.material3.TextButton(
                                            onClick = openDirectDownload
                                        ) {
                                            Text(
                                                text = "Descarga directa",
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.Bold,
                                                textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                                            )
                                        }
                                    }
                                }
                            }

                            is EchoUpdateStatus.Available -> if (twoPane) {
                                Row(modifier = Modifier.fillMaxSize()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth(UPDATE_TWO_PANE_LEFT_FRACTION)
                                            .fillMaxHeight()
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Spacer(modifier = Modifier.height(12.dp))
                                        UpdateReleaseDetails(currentStatus, premium)
                                        UpdateDownloadBar(isDownloading, downloadProgress, premium)
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .padding(start = 32.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        UpdateChangelogSections(currentStatus.changelog, premium)
                                    }
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.Start
                                ) {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    UpdateReleaseDetails(currentStatus, premium)
                                    UpdateChangelogSections(currentStatus.changelog, premium)
                                    UpdateDownloadBar(isDownloading, downloadProgress, premium)
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
        }
    }
}



/** Share of the width the release and the buttons take when the update screen is split in two (wide windows). */
private const val UPDATE_TWO_PANE_LEFT_FRACTION = 0.42f

/** Date, size, picture and description of the release on offer. */
@Composable
private fun UpdateReleaseDetails(status: EchoUpdateStatus.Available, premium: Boolean) {
    val context = LocalContext.current
    Text(
        text = stringResource(R.string.release_date_v, status.releaseDate),
        style = if (premium) AuraType.RowSubtitle else MaterialTheme.typography.bodyMedium,
        color = if (premium) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = stringResource(R.string.update_size_v, status.size),
        style = if (premium) AuraType.RowSubtitle else MaterialTheme.typography.bodyMedium,
        color = if (premium) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(modifier = Modifier.height(24.dp))
    if (!status.imageUrl.isNullOrBlank()) {
        AsyncImage(
            model = status.imageUrl,
            contentDescription = null,
            modifier = Modifier
                .fillMaxWidth()
                .height(200.dp)
                .clip(
                    when {
                        iad1tya.echo.music.ui.component.auraSettingsDialOn() -> iad1tya.echo.music.ui.component.AuraSettingsDialPlateShape
                        premium -> AuraShapes.Card
                        else -> RoundedCornerShape(24.dp)
                    }
                ),
            contentScale = ContentScale.Crop
        )
        Spacer(modifier = Modifier.height(24.dp))
    }
    if (!status.description.isNullOrBlank()) {
        val annotatedText = status.description.parseMarkdown()

        ClickableText(
            text = annotatedText,
            onClick = { offset ->
                ActionLog.tap(ActionId.UPDATE_LINK)
                annotatedText.getStringAnnotations("URL", offset, offset).firstOrNull()?.let {
                    ContextCompat.startActivity(context, Intent(Intent.ACTION_VIEW, Uri.parse(it.item)), null)
                }
            },
            style = MaterialTheme.typography.bodyMedium.copy(
                color = if (premium) AuraPalette.OnGroundMuted else MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            ),
            modifier = Modifier.padding(bottom = 24.dp)
        )
    }
}

/** The changelog of the release, a title per group and its bullet cards. */
@Composable
private fun UpdateChangelogSections(changelog: List<ChangelogSection>, premium: Boolean) {
    // Row 1137: in «C · Dial» a group is a small-capitals label over one opaque plate (its items, segment by segment).
    val dial = iad1tya.echo.music.ui.component.auraSettingsDialOn()
    changelog.forEach { section ->
        if (dial) {
            iad1tya.echo.music.ui.component.AuraSettingsDialPlateLabel(section.title)
        } else Text(
            text = section.title,
            style = if (premium) AuraType.RowTitle else MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (premium) AuraPalette.OnGround else MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp)
        )
        section.items.forEachIndexed { index, item ->
            val shape = when {
                dial -> iad1tya.echo.music.ui.newui.auraSettingsSegmentShape(
                    first = index == 0,
                    last = index == section.items.size - 1,
                )
                section.items.size == 1 -> detachedItemShape()
                index == 0 -> leadingItemShape()
                index == section.items.size - 1 -> endItemShape()
                else -> middleItemShape()
            }
            ChangelogItem(text = item, shape = shape)
            if (index != section.items.size - 1 && !dial) {
                Spacer(modifier = Modifier.height(2.dp))
            }
        }
    }

    if (changelog.isNotEmpty()) {
        Spacer(modifier = Modifier.height(24.dp))
    }
}

/** The download bar while the update is downloading. */
@Composable
private fun UpdateDownloadBar(isDownloading: Boolean, progress: Float, premium: Boolean) {
    if (isDownloading) {
        if (progress > 0f) {
            androidx.compose.material3.LinearProgressIndicator(
                progress = progress,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)),
                color = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                trackColor = if (premium) AuraPalette.TrackEmpty else MaterialTheme.colorScheme.surfaceContainerHigh
            )
        } else {
            androidx.compose.material3.LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp)),
                color = if (premium) AuraPalette.Teal else MaterialTheme.colorScheme.primary,
                trackColor = if (premium) AuraPalette.TrackEmpty else MaterialTheme.colorScheme.surfaceContainerHigh
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

const val PREFS_NAME = "settings"
const val KEY_AUTO_UPDATE_CHECK = "auto_update_check"
const val KEY_LAST_CHECKED_TIME = "last_checked_time"
const val KEY_BETA_UPDATES = "beta_updates"
const val KEY_UPDATE_AVAILABLE = "update_available"

const val KEY_UPDATE_AVAILABLE_TAG = "update_available_tag"

/**
 * Is an update on offer? The flag is only trusted while the release it was stored for is STILL newer than the build that
 * is running: it used to be written once and cleared only by a manual check, so after installing the update the settings
 * kept saying "Update" (owner 2026-10-19). Comparing against the running version heals it with no network.
 */
fun getUpdateAvailableState(context: Context): Boolean {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (!sharedPrefs.getBoolean(KEY_UPDATE_AVAILABLE, false)) return false
    return UpdateApkFiles.isStoredOfferStillNew(
        sharedPrefs.getString(KEY_UPDATE_AVAILABLE_TAG, null),
        BuildConfig.VERSION_NAME,
    )
}

/** [tag] is the release the flag is stored for; a "true" with no tag is read back as false. */
fun saveUpdateAvailableState(context: Context, available: Boolean, tag: String? = null) {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    sharedPrefs.edit().apply {
        putBoolean(KEY_UPDATE_AVAILABLE, available)
        if (available && !tag.isNullOrBlank()) putString(KEY_UPDATE_AVAILABLE_TAG, tag) else remove(KEY_UPDATE_AVAILABLE_TAG)
    }.apply()
}

/** Id of the "update available" notification ([UpdateCheckWorker] and the startup check post it with this id). */
const val UPDATE_NOTIFICATION_ID = 2003

/**
 * Offline housekeeping at startup: if the release the stored flag / the last notification announced is no longer newer
 * than the running build (the user just installed it), drop the flag and take the notification out of the shade, so
 * neither keeps announcing an update that is already installed.
 */
suspend fun reconcileStaleUpdateOffer(context: Context) {
    val current = BuildConfig.VERSION_NAME
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    if (sharedPrefs.getBoolean(KEY_UPDATE_AVAILABLE, false) && !getUpdateAvailableState(context)) {
        saveUpdateAvailableState(context, false)
    }
    val lastNotified = runCatching {
        context.dataStore.get(iad1tya.echo.music.constants.LastUpdateNotifiedTagKey, "")
    }.getOrDefault("")
    if (lastNotified.isNotBlank() && !UpdateApkFiles.isNewerRelease(lastNotified, current)) {
        runCatching {
            context.getSystemService(android.app.NotificationManager::class.java).cancel(UPDATE_NOTIFICATION_ID)
        }
        iad1tya.echo.music.utils.AuraNotices.remove(context, iad1tya.echo.music.utils.AuraNotices.ID_UPDATE)
    }
}

fun getAutoUpdateCheckSetting(context: Context): Boolean {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return sharedPrefs.getBoolean(KEY_AUTO_UPDATE_CHECK, true)
}

fun saveAutoUpdateCheckSetting(context: Context, enabled: Boolean) {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    sharedPrefs.edit().putBoolean(KEY_AUTO_UPDATE_CHECK, enabled).apply()
}

const val KEY_UPDATE_NOTIFICATIONS = "update_notifications"

fun getUpdateNotificationsSetting(context: Context): Boolean {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return sharedPrefs.getBoolean(KEY_UPDATE_NOTIFICATIONS, true)
}

fun saveUpdateNotificationsSetting(context: Context, enabled: Boolean) {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    sharedPrefs.edit().putBoolean(KEY_UPDATE_NOTIFICATIONS, enabled).apply()
}

fun saveLastCheckedTime(context: Context, timestamp: String) {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    sharedPrefs.edit().putString(KEY_LAST_CHECKED_TIME, timestamp).apply()
}

fun getBetaUpdatesSetting(context: Context): Boolean {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    return sharedPrefs.getBoolean(KEY_BETA_UPDATES, false)
}

fun saveBetaUpdatesSetting(context: Context, enabled: Boolean) {
    val sharedPrefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    sharedPrefs.edit().putBoolean(KEY_BETA_UPDATES, enabled).apply()
}

private fun formatGitHubDate(githubDate: String): String = try {
    val githubFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'")
    val displayFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy, h:mm a")
    val dateTime = LocalDateTime.parse(githubDate, githubFormatter)
    dateTime.format(displayFormatter)
} catch (e: Exception) {
    githubDate
}


fun isNewerVersion(latestVersion: String, currentVersion: String): Boolean {
    val latestVersionClean = latestVersion.removePrefix("b").removePrefix("v")
    val currentVersionClean = currentVersion.removePrefix("b").removePrefix("v")

    val latestParts = latestVersionClean.split(".").map { it.toIntOrNull() ?: 0 }
    val currentParts = currentVersionClean.split(".").map { it.toIntOrNull() ?: 0 }
    
    
    for (i in 0 until maxOf(latestParts.size, currentParts.size)) {
        val latest = latestParts.getOrElse(i) { 0 }
        val current = currentParts.getOrElse(i) { 0 }
        when {
            latest > current -> return true
            latest < current -> return false
        }
    }
    
    
    if (latestVersionClean == currentVersionClean) {
        val latestIsBeta = latestVersion.startsWith("b")
        val currentIsBeta = currentVersion.startsWith("b")
        
        if (currentIsBeta && !latestIsBeta) return true
    }
    
    return false
}


suspend fun checkForUpdate(
    context: Context,
    onSuccess: (tag: String, isAvailable: Boolean, changelog: List<ChangelogSection>, size: String, sizeBytes: Long, date: String, description: String?, imageUrl: String?, apkUrl: String?) -> Unit,
    onError: () -> Unit,
) {
    // Private no-subscription test build: never look for updates (so it can't pull the public/paid APK).
    if (!BuildConfig.REQUIRE_SUBSCRIPTION) {
        onSuccess(BuildConfig.VERSION_NAME, false, emptyList(), "", 0L, "", null, null, null)
        return
    }
    withContext(Dispatchers.IO) {
        try {
            // BETA CHANNEL (owner directive 2026-09-13: "publicas la beta privada para yo probar… que
            // salga a través del actualizador"). The "Recibir versiones beta" switch existed in prefs
            // but nothing read it: `releases/latest` excludes prereleases, so a beta could only be
            // installed by hand. With the switch ON the check also considers prereleases and offers
            // the NEWEST release of all; OFF keeps the stable-only path byte-identical.
            val latestStable = runCatching {
                JSONObject(
                    readUpdateUrl("https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/releases/latest")
                )
            }
            val targetRelease = if (getBetaUpdatesSetting(context)) {
                val listed = newestReleaseIncludingBetas() ?: latestStable.getOrThrow()
                // The release list can lag an hour behind a release that is already out (see nextReleaseTagsToProbe).
                if (UpdateApkFiles.isNewerRelease(listed.getString("tag_name"), BuildConfig.VERSION_NAME)) listed
                else probeNextRelease(BuildConfig.VERSION_NAME) ?: listed
            } else {
                latestStable.getOrThrow()
            }
            
            val currentVersion = BuildConfig.VERSION_NAME
            val targetTagName = targetRelease.getString("tag_name")
            val currentClean = currentVersion.removePrefix("b").removePrefix("v").trim()
            val targetClean = targetTagName.removePrefix("b").removePrefix("v").trim()
            // Only a STRICTLY NEWER release is an update. This was `currentClean != targetClean`, which
            // offered any release that merely differed — and `releases/latest` skips prereleases, so a
            // user on a -beta build was offered the previous STABLE release as if it were new. Taking
            // that offer is a downgrade: the same "it installed the older version" symptom, arrived at
            // from the check rather than from the file on disk.
            val shouldShow = UpdateApkFiles.isNewerRelease(targetTagName, currentVersion)

            if (shouldShow) {
                val tagWithPrefix = targetRelease.getString("tag_name")
                val displayTag = tagWithPrefix

                
                val changelogList = mutableListOf<ChangelogSection>()
                var description: String? = null
                var imageUrl: String? = null
                try {
                    val changelogJson =
                        readUpdateUrl("https://github.com/hck0n3/Aura-Hi-Res-v2/releases/download/$tagWithPrefix/changelog.json")
                    val changelogData = JSONObject(changelogJson)

                    description = changelogData.optString("description").takeIf { it.isNotEmpty() }
                    imageUrl = changelogData.optString("image").takeIf { it.isNotEmpty() }

                    val changelogArray = changelogData.getJSONArray("changelog")
                    for (j in 0 until changelogArray.length()) {
                        val sectionObj = changelogArray.getJSONObject(j)
                        val title = sectionObj.getString("title")
                        val itemsArray = sectionObj.getJSONArray("items")
                        val itemsList = mutableListOf<String>()
                        for (k in 0 until itemsArray.length()) {
                            itemsList.add(itemsArray.getString(k))
                        }
                        changelogList.add(ChangelogSection(title, itemsList))
                    }
                } catch (e: Exception) {

                    val body = targetRelease.optString("body", context.getString(R.string.no_changelog_available))
                    val fallbackItems = body.split("\n").filter { it.isNotBlank() }
                    changelogList.add(ChangelogSection(context.getString(R.string.changelog), fallbackItems))
                }

                // Aggregate the changelog of EVERY version the user skipped (strictly between their
                // current version and the target), so they see all the changes they're getting — not
                // just the latest release's notes. One section per skipped version, newest first.
                try {
                    val releasesJson =
                        readUpdateUrl("https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/releases?per_page=50")
                    val releasesArr = org.json.JSONArray(releasesJson)
                    val skipped = ArrayList<Pair<String, ChangelogSection>>()
                    for (i in 0 until releasesArr.length()) {
                        val rel = releasesArr.getJSONObject(i)
                        val ver = rel.optString("tag_name").removePrefix("b").removePrefix("v").trim()
                        if (ver.isBlank()) continue
                        // Strictly between current and target (target's notes are already shown above).
                        // Same comparator as the offer itself: compareVersions() reads "61-beta9" as 0,
                        // so a skipped BETA's notes were silently dropped from this list.
                        if (UpdateApkFiles.isNewerRelease(ver, currentClean) &&
                            UpdateApkFiles.isNewerRelease(targetClean, ver)
                        ) {
                            val items = rel.optString("body", "").split("\n")
                                .map { it.trim().trimStart('#', '-', '*', ' ').trim() }
                                .filter { it.isNotBlank() }
                            if (items.isNotEmpty()) {
                                val relName = rel.optString("name").takeIf { it.isNotBlank() } ?: "v$ver"
                                skipped.add(ver to ChangelogSection(relName, items))
                            }
                        }
                    }
                    skipped.sortWith(Comparator { a, b ->
                        when {
                            UpdateApkFiles.isNewerRelease(a.first, b.first) -> -1
                            UpdateApkFiles.isNewerRelease(b.first, a.first) -> 1
                            else -> 0
                        }
                    })
                    skipped.forEach { changelogList.add(it.second) }
                } catch (_: Exception) { /* best-effort aggregation */ }

                val publishedAt = targetRelease.getString("published_at")
                val formattedReleaseDate = formatGitHubDate(publishedAt)
                val assets = targetRelease.getJSONArray("assets")

                // Plan B4 (row 331): arm64 phones take the small arm64 APK, every other device the
                // universal one; see UpdateApkFiles.pickApkAsset for the naming contract old installs rely on.
                val apkAssets = (0 until assets.length()).map { j ->
                    val asset = assets.getJSONObject(j)
                    UpdateApkFiles.ReleaseApk(
                        asset.getString("name"),
                        asset.getString("browser_download_url"),
                        asset.optLong("size"),
                    )
                }
                val chosen = UpdateApkFiles.pickApkAsset(apkAssets, android.os.Build.SUPPORTED_ABIS.toList())
                if (chosen != null) {
                    timber.log.Timber.i(
                        "UPDATE asset=%s abi=%s",
                        UpdateApkFiles.kindOf(chosen.name).name.lowercase(),
                        android.os.Build.SUPPORTED_ABIS.firstOrNull(),
                    )
                }

                var apkSizeInMB = ""
                var apkDownloadUrl = ""
                var apkSizeBytes = 0L
                if (chosen != null) {
                    apkSizeInMB = String.format("%.1f", chosen.size / (1024.0 * 1024.0))
                    apkDownloadUrl = chosen.url
                    apkSizeBytes = chosen.size
                }

                if (apkDownloadUrl.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        onSuccess(displayTag, true, changelogList, apkSizeInMB, apkSizeBytes, formattedReleaseDate, description, imageUrl, apkDownloadUrl)
                    }
                    return@withContext
                }
            }


            withContext(Dispatchers.Main) {
                onSuccess(currentVersion, false, emptyList(), "", 0L, "", null, null, null)
            }
        } catch (e: Exception) {
            Log.e("UpdateCheck", "Error checking for updates: ${e.message}", e)
            withContext(Dispatchers.Main) { onError() }
        }
    }
}
/**
 * Newest non-draft release that ships an installable APK, prereleases included, or null when the list
 * cannot be read. Ordered with [UpdateApkFiles.isNewerRelease] — the same rule the offer itself uses, so
 * a stable `v2.0.40` correctly outranks its own `v2.0.40-beta1`.
 */
/**
 * Row 1667 (owner 2026-12-18: «el actualizador solo se queda buscando y no da respuesta de nada»): every request of the check
 * gives up after [UPDATE_CHECK_TIMEOUT_MS] without an answer. `URL.openStream` waits forever on a stalled connection, so the
 * screen stayed on «Buscando» instead of saying the check failed. A 404 still throws, as before.
 */
private const val UPDATE_CHECK_TIMEOUT_MS = 10_000

private fun readUpdateUrl(url: String): String {
    val connection = URL(url).openConnection() as java.net.HttpURLConnection
    connection.connectTimeout = UPDATE_CHECK_TIMEOUT_MS
    connection.readTimeout = UPDATE_CHECK_TIMEOUT_MS
    try {
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally {
        connection.disconnect()
    }
}

/**
 * The first of [UpdateApkFiles.nextReleaseTagsToProbe] that is published (not a draft) and ships an APK this device can
 * install, asked for by tag — a tag that does not exist yet is a 404, which is simply "not out yet".
 */
private fun probeNextRelease(currentVersion: String): JSONObject? {
    for (tag in UpdateApkFiles.nextReleaseTagsToProbe(currentVersion)) {
        val release = runCatching {
            JSONObject(
                readUpdateUrl("https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/releases/tags/$tag")
            )
        }.getOrNull() ?: continue
        if (release.optBoolean("draft", false)) continue
        val assets = release.optJSONArray("assets") ?: continue
        val hasApk = UpdateApkFiles.pickApkAsset(
            (0 until assets.length()).map { j ->
                val asset = assets.getJSONObject(j)
                UpdateApkFiles.ReleaseApk(asset.optString("name"), asset.optString("browser_download_url"), asset.optLong("size"))
            },
            android.os.Build.SUPPORTED_ABIS.toList(),
        ) != null
        if (hasApk && UpdateApkFiles.isNewerRelease(release.getString("tag_name"), currentVersion)) return release
    }
    return null
}

private fun newestReleaseIncludingBetas(): JSONObject? = runCatching {
    val releases = JSONArray(
        readUpdateUrl("https://api.github.com/repos/hck0n3/Aura-Hi-Res-v2/releases?per_page=30")
    )
    var best: JSONObject? = null
    for (i in 0 until releases.length()) {
        val release = releases.getJSONObject(i)
        if (release.optBoolean("draft", false)) continue
        val assets = release.optJSONArray("assets") ?: continue
        // Only a release with an APK THIS device can install (never offer an arm64-only build to a TV).
        val hasApk = UpdateApkFiles.pickApkAsset(
            (0 until assets.length()).map { j ->
                val asset = assets.getJSONObject(j)
                UpdateApkFiles.ReleaseApk(asset.optString("name"), asset.optString("browser_download_url"), asset.optLong("size"))
            },
            android.os.Build.SUPPORTED_ABIS.toList(),
        ) != null
        if (!hasApk) continue
        val current = best
        if (current == null ||
            UpdateApkFiles.isNewerRelease(release.getString("tag_name"), current.getString("tag_name"))
        ) {
            best = release
        }
    }
    best
}.getOrNull()

fun String.extractUrls(): List<Pair<IntRange, String>> {
    val urlPattern = Pattern.compile(
        "(?:^|[\\s])((https?://|www\\.|pic\\.)[\\w-]+(\\.[\\w-]+)+([/?].*)?)"
    )
    val matcher = urlPattern.matcher(this)
    val urlList = mutableListOf<Pair<IntRange, String>>()

    while (matcher.find()) {
        val url = matcher.group(1)?.trim() ?: continue
        val range = IntRange(matcher.start(1), matcher.end(1) - 1)
        
        val fullUrl = if (url.startsWith("http")) url else "https://$url"
        urlList.add(range to fullUrl)
    }

    return urlList
}
