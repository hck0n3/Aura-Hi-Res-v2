

package iad1tya.echo.music.ui.screens.settings

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import coil3.annotation.ExperimentalCoilApi
import coil3.imageLoader
import iad1tya.echo.music.App
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.playback.StreamCacheKeys
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.ImageCacheCleaner
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.constants.MaxImageCacheSizeKey
import iad1tya.echo.music.constants.MaxSongCacheSizeKey
import iad1tya.echo.music.extensions.tryOrNull
import iad1tya.echo.music.ui.component.ActionPromptDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.ui.utils.formatFileSize
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import iad1tya.echo.music.constants.ExportDirectoryUriKey
import iad1tya.echo.music.constants.AutoDownloadOnLikeKey
import iad1tya.echo.music.constants.EnableExportAsMp3Key
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

@OptIn(ExperimentalCoilApi::class, ExperimentalMaterial3Api::class, DelicateCoilApi::class)
@Composable
fun StorageSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    autoOpenExportPicker: Boolean = false,
) {
    val context = LocalContext.current
    val database = LocalDatabase.current
    val imageDiskCache = context.imageLoader.diskCache ?: return
    val playerCache = LocalPlayerConnection.current?.service?.playerCache ?: return
    val downloadCache = LocalPlayerConnection.current?.service?.downloadCache ?: return
    val service = LocalPlayerConnection.current?.service

    val coroutineScope = rememberCoroutineScope()
    val songCacheString = stringResource(R.string.song_cache).lowercase()
    val imageCacheString = stringResource(R.string.image_cache).lowercase()
    // Defaults MUST be the ones the engine actually uses (App/AppModule read the same keys with these
    // fallbacks), otherwise the sliders show a limit that is not the one in force. The song cache default
    // is -1 = unlimited, which the slider already renders as its own step ("Unlimited"); it is never
    // silently rounded into a finite value.
    val (maxImageCacheSize, onMaxImageCacheSizeChange) = rememberPreference(
        key = MaxImageCacheSizeKey,
        defaultValue = App.DEFAULT_IMAGE_CACHE_SIZE_MB
    )
    val (maxSongCacheSize, onMaxSongCacheSizeChange) = rememberPreference(
        key = MaxSongCacheSizeKey,
        defaultValue = App.DEFAULT_SONG_CACHE_SIZE_MB
    )
    val (exportDirectoryUri, onExportDirectoryUriChange) = rememberPreference(
        key = ExportDirectoryUriKey,
        defaultValue = "",
    )
    // Moved here from PlayerSettings (IA consolidation — downloads live in Storage). Keys unchanged.
    val (autoDownloadOnLike, onAutoDownloadOnLikeChange) = rememberPreference(
        key = AutoDownloadOnLikeKey,
        defaultValue = true
    )
    val (enableExportAsMp3, onEnableExportAsMp3Change) = rememberPreference(
        key = EnableExportAsMp3Key,
        defaultValue = true
    )
    val exportDirectoryLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri != null) {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                onExportDirectoryUriChange(uri.toString())
            }
        }
    // Some devices (no Storage Access Framework / DocumentsUI, e.g. stripped ROMs, Android Go, certain TVs)
    // have no activity to handle ACTION_OPEN_DOCUMENT_TREE and crash with ActivityNotFoundException. Guard it.
    val openExportPicker: () -> Unit = {
        try {
            exportDirectoryLauncher.launch(null)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(
                context,
                context.getString(R.string.export_directory_picker_unavailable),
                Toast.LENGTH_LONG,
            ).show()
        }
    }
    var exportPickerAutoOpened by remember { mutableStateOf(false) }
    LaunchedEffect(autoOpenExportPicker) {
        if (autoOpenExportPicker && !exportPickerAutoOpened) {
            exportPickerAutoOpened = true
            openExportPicker()
        }
    }

    var clearDownloads by remember { mutableStateOf(false) }
    var clearCacheDialog by remember { mutableStateOf(false) }
    var clearImageCacheDialog by remember { mutableStateOf(false) }

    
    var showCacheWarningDialog by remember { mutableStateOf(false) }
    var cacheType by remember { mutableStateOf("") }
    var cacheUsage by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    var onConfirmAction by remember { mutableStateOf<() -> Unit>({}) }


    var imageCacheSize by remember {
        androidx.compose.runtime.mutableLongStateOf(imageDiskCache.size)
    }
    var playerCacheSize by remember {
        androidx.compose.runtime.mutableLongStateOf(tryOrNull { playerCache.cacheSpace } ?: 0)
    }
    var downloadCacheSize by remember {
        mutableLongStateOf(tryOrNull { downloadCache.cacheSpace } ?: 0)
    }
    val imageCacheProgress by animateFloatAsState(
        targetValue = (imageCacheSize.toFloat() / (maxImageCacheSize * 1024 * 1024L)).coerceIn(
            0f,
            1f
        ),
        label = "imageCacheProgress",
    )
    // UNLIMITED (-1, the default) must NEVER render as 0%: dividing the real usage by -1MB goes
    // negative, coerceIn(0,1) clamps it, and the bar read "empty" while gigabytes sat on disk —
    // the owner read that as "my app is not caching anything" (2026-08-31). With a numeric limit
    // the bar stays the real percentage as before.
    val playerCacheProgress by animateFloatAsState(
        targetValue = if (maxSongCacheSize <= 0) {
            0f
        } else {
            (playerCacheSize.toFloat() / (maxSongCacheSize * 1024 * 1024L)).coerceIn(0f, 1f)
        },
        label = "playerCacheProgress",
    )

    LaunchedEffect(maxImageCacheSize) {
        // Mirror the just-committed cache size into App BEFORE resetting the loader, so the rebuilt
        // ImageLoader reads the fresh value without a main-thread runBlocking DataStore read (P46/H4).
        // Read the committed value with the SAME 2048 fallback newImageLoader uses (NOT the 512 screen
        // default) via a non-blocking suspend read, so behavior is identical to the old runBlocking path.
        val committedCacheSize = context.dataStore.data
            .map { it[MaxImageCacheSizeKey] ?: App.DEFAULT_IMAGE_CACHE_SIZE_MB }
            .first()
        App.updateImageCacheSizeMirror(context, committedCacheSize)
        SingletonImageLoader.reset()
        if (maxImageCacheSize == 0) {
            coroutineScope.launch(Dispatchers.IO) {
                imageDiskCache.clear()
            }
        }
    }
    LaunchedEffect(maxSongCacheSize) {
        if (maxSongCacheSize == 0) {
            coroutineScope.launch(Dispatchers.IO) {
                playerCache.keys.forEach { key ->
                    playerCache.removeResource(key)
                }
            }
        } else if (maxSongCacheSize > 0) {
            // APPLY THE NEW LIMIT HOT (Echo-Music parity gap closed, owner complaint "el tamaño
            // máximo de caché no se aprovecha"): the SimpleCache singleton was built with the OLD
            // evictor, so a freshly picked limit did nothing until the next process restart — the
            // slider looked like a placebo. Trim to the new budget right here: LRU order is what
            // LeastRecentlyUsedCacheEvictor would keep (a resource's last use = its newest span's
            // timestamp). The currently playing song is never evicted (registry #35). Bounded
            // one-pass, off-main.
            val activeSongId = service?.currentMediaMetadata?.value?.id
            coroutineScope.launch(Dispatchers.IO) {
                tryOrNull {
                    val budgetBytes = maxSongCacheSize * 1024L * 1024L
                    if (playerCache.cacheSpace > budgetBytes) {
                        // Never evict the song currently playing (registry row #35's rule: purging
                        // the in-flight resource stutters playback mid-listen). The active song's
                        // bytes live under MULTIPLE keys — every yt-stream-<videoId>-<itag> of it
                        // (audio qualities AND video itags) plus its plain mediaId — so protect
                        // them ALL: matching only one key left the others evictable mid-listen
                        // (adversarial audit FASE 2-B #2).
                        val activeKeys = buildSet {
                            activeSongId?.let { id ->
                                add(id)
                                addAll(StreamCacheKeys.keysOf(playerCache.keys, id))
                            }
                        }
                        // Oldest-touch first: a resource's last use is its newest span's timestamp.
                        val touched = playerCache.keys
                            .filter { it !in activeKeys }
                            .mapNotNull { key ->
                                playerCache.getCachedSpans(key)
                                    .maxByOrNull { it.lastTouchTimestamp }
                                    ?.let { span -> key to span.lastTouchTimestamp }
                            }
                        var running = playerCache.cacheSpace
                        for ((key, _) in touched.sortedBy { it.second }) {
                            if (running <= budgetBytes) break
                            val size = tryOrNull { playerCache.getCachedSpans(key).sumOf { it.length } } ?: 0L
                            playerCache.removeResource(key)
                            running -= size
                        }
                    }
                }
            }
        }
    }

    val storageLifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(imageDiskCache) {
        storageLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(500)
                imageCacheSize = imageDiskCache.size
            }
        }
    }
    LaunchedEffect(playerCache) {
        storageLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(500)
                playerCacheSize = tryOrNull { playerCache.cacheSpace } ?: 0
            }
        }
    }
    LaunchedEffect(downloadCache) {
        storageLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(500)
                downloadCacheSize = tryOrNull { downloadCache.cacheSpace } ?: 0
            }
        }
    }

    if (clearDownloads) {
        ActionPromptDialog(
            title = stringResource(R.string.clear_all_downloads),
            onDismiss = { clearDownloads = false },
            onConfirm = {
                androidx.media3.exoplayer.offline.DownloadService.sendRemoveAllDownloads(
                    context,
                    iad1tya.echo.music.playback.ExoDownloadService::class.java,
                    false
                )
                clearDownloads = false
            },
            onCancel = { clearDownloads = false },
            content = {
                // Owner 2026-10-18: every downloaded song vanished at once from this button. The dialog now says HOW MUCH
                // is about to be erased, so a mis-tap in a row of "clear" options is not read as routine housekeeping.
                Text(text = stringResource(R.string.clear_downloads_dialog) + "\n\n" + formatFileSize(downloadCacheSize))
            }
        )
    }
    if (clearCacheDialog) {
        ActionPromptDialog(
            title = stringResource(R.string.clear_song_cache),
            onDismiss = { clearCacheDialog = false },
            onConfirm = {
                coroutineScope.launch(Dispatchers.IO) {
                    playerCache.keys.forEach { key ->
                        playerCache.removeResource(key)
                    }
                }
                clearCacheDialog = false
            },
            onCancel = { clearCacheDialog = false },
            content = {
                Text(text = stringResource(R.string.clear_song_cache_dialog))
            }
        )
    }
    if (clearImageCacheDialog) {
        ActionPromptDialog(
            title = stringResource(R.string.clear_image_cache),
            onDismiss = { clearImageCacheDialog = false },
            onConfirm = {
                // Owner 2026-10-20: «Borrar caché de imágenes no funciona». The old body deleted the files of
                // Coil's directory behind Coil's back, so `diskCache.size` (an in-memory counter) never dropped,
                // the memory cache kept every cover and nothing confirmed anything. ImageCacheCleaner goes through
                // Coil's own API (memory + disk), also empties the animated covers, and keeps only the covers of
                // downloaded music (offline there is no way to fetch them again).
                coroutineScope.launch {
                    val urlsToPreserve = withContext(Dispatchers.IO) {
                        val downloadedSongs = try {
                            database.downloadedSongsByNameAsc().first()
                        } catch (e: Exception) {
                            emptyList()
                        }
                        downloadedSongs.flatMap { song ->
                            listOfNotNull(song.song.thumbnailUrl, song.album?.thumbnailUrl)
                        }
                    }
                    val freed = ImageCacheCleaner.clearAll(context, urlsToPreserve)
                    // Refresh the label NOW instead of waiting for the next 500 ms tick.
                    imageCacheSize = context.imageLoader.diskCache?.size ?: 0L
                    Toast.makeText(
                        context,
                        context.getString(R.string.image_cache_cleared, formatFileSize(freed)),
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                clearImageCacheDialog = false
            },
            onCancel = { clearImageCacheDialog = false },
            content = {
                Text(text = stringResource(R.string.clear_image_cache_dialog))
            }
        )
    }

    
    if (showCacheWarningDialog) {
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showCacheWarningDialog = false },
            title = { Text(stringResource(R.string.cache_size_warning_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.cache_size_warning_message,
                        formatFileSize(cacheUsage),
                        cacheType
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.STORAGE_CACHE_WARNING_CONTINUE)
                        onConfirmAction()
                        showCacheWarningDialog = false
                    }
                ) {
                    Text(
                        stringResource(R.string.cache_size_warning_confirm),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.STORAGE_CACHE_WARNING_CANCEL); showCacheWarningDialog = false }) {
                    Text(stringResource(id = android.R.string.cancel))
                }
            }
        )
    }

    Column(
        Modifier
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Horizontal
                )
            )
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 16.dp)
    ) {
        Spacer(
            Modifier.windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Top
                )
            )
        )
        Material3SettingsGroup(
            title = stringResource(R.string.storage),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.storage),
                    title = { Text(stringResource(R.string.downloaded_songs)) },
                    description = {
                        Text(text = formatFileSize(downloadCacheSize))
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.clear_all_downloads)) },
                    onClick = {
                        ActionLog.tap(ActionId.STORAGE_CLEAR_ALL_DOWNLOADS)
                        clearDownloads = true
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.folder_managed),
                    title = { Text(stringResource(R.string.export_directory)) },
                    description = {
                        Text(
                            text =
                                if (exportDirectoryUri.isBlank()) {
                                    stringResource(R.string.not_set)
                                } else {
                                    exportDirectoryUri
                                }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.STORAGE_EXPORT_DIRECTORY); openExportPicker() }
                )
            )
        )

        Material3SettingsGroup(
            title = "Descargas",
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.download),
                    title = { Text(stringResource(R.string.auto_download_on_like)) },
                    description = { Text(stringResource(R.string.auto_download_on_like_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoDownloadOnLike,
                            onCheckedChange = onAutoDownloadOnLikeChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoDownloadOnLike) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoDownloadOnLikeChange(!autoDownloadOnLike) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.file_export),
                    title = { Text(stringResource(R.string.export_desc)) },
                    description = { Text("Mostrar 'Exportar como MP3' en los menús") },
                    trailingContent = {
                        Switch(
                            checked = enableExportAsMp3,
                            onCheckedChange = onEnableExportAsMp3Change,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableExportAsMp3) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableExportAsMp3Change(!enableExportAsMp3) }
                )
            )
        )

        Material3SettingsGroup(
            title = stringResource(R.string.song_cache),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.cached),
                    title = { Text(stringResource(R.string.max_song_cache_size)) },
                    description = {
                        val songCacheValues =
                            remember { listOf(0, 128, 256, 512, 1024, 2048, 4096, 8192, -1) }
                        Column {
                            Text(
                                text = when (maxSongCacheSize) {
                                    0 -> stringResource(R.string.disable)
                                    -1 -> stringResource(R.string.unlimited)
                                    else -> formatFileSize(maxSongCacheSize * 1024 * 1024L)
                                }
                            )
                            Slider(
                                value = songCacheValues.indexOf(maxSongCacheSize).toFloat(),
                                onValueChange = {
                                    val newValue = songCacheValues[it.roundToInt()]
                                    val newLimitInBytes = if (newValue == -1) {
                                        Long.MAX_VALUE
                                    } else {
                                        newValue * 1024 * 1024L
                                    }

                                    if (newLimitInBytes < playerCacheSize) {
                                        cacheUsage = playerCacheSize
                                        cacheType = songCacheString
                                        onConfirmAction = { onMaxSongCacheSizeChange(newValue) }
                                        showCacheWarningDialog = true
                                    } else {
                                        onMaxSongCacheSizeChange(newValue)
                                    }
                                },
                                steps = songCacheValues.size - 2,
                                valueRange = 0f..(songCacheValues.size - 1).toFloat()
                            )
                            if (maxSongCacheSize == -1) {
                                // Unlimited has no honest fill level: a percentage bar divided
                                // against an infinite budget always read "0%" while gigabytes were
                                // cached (owner complaint 2026-08-31: "no veo que guarde nada").
                                // Show the REAL usage instead — same formatFileSize scale as the
                                // rest of this screen.
                                Text(
                                    text = "${stringResource(R.string.unlimited)} · ${
                                        formatFileSize(playerCacheSize)
                                    }",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            } else {
                                LinearProgressIndicator(
                                    progress = { playerCacheProgress },
                                    modifier = Modifier.fillMaxWidth(),
                                    strokeCap = StrokeCap.Round
                                )
                                Spacer(modifier = Modifier.padding(2.dp))
                                Text(
                                    text = "${formatFileSize(playerCacheSize)} / ${
                                        formatFileSize(
                                            maxSongCacheSize * 1024 * 1024L
                                        )
                                    }",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                        }
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.clear_song_cache)) },
                    onClick = {
                        ActionLog.tap(ActionId.STORAGE_CLEAR_SONG_CACHE)
                        clearCacheDialog = true
                    }
                )
            )
        )

        Material3SettingsGroup(
            title = stringResource(R.string.image_cache),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.manage_search),
                    title = { Text(stringResource(R.string.max_image_cache_size)) },
                    description = {
                        val imageCacheValues =
                            remember { listOf(0, 128, 256, 512, 1024, 2048, 4096, 8192) }
                        Column {
                            Text(
                                text = when (maxImageCacheSize) {
                                    0 -> stringResource(R.string.disable)
                                    else -> formatFileSize(maxImageCacheSize * 1024 * 1024L)
                                }
                            )
                            Slider(
                                value = imageCacheValues.indexOf(maxImageCacheSize).toFloat(),
                                onValueChange = {
                                    val newValue = imageCacheValues[it.roundToInt()]
                                    val newLimitInBytes = newValue * 1024 * 1024L

                                    if (newLimitInBytes < imageCacheSize) {
                                        cacheUsage = imageCacheSize
                                        cacheType = imageCacheString
                                        onConfirmAction = { onMaxImageCacheSizeChange(newValue) }
                                        showCacheWarningDialog = true
                                    } else {
                                        onMaxImageCacheSizeChange(newValue)
                                    }
                                },
                                steps = imageCacheValues.size - 2,
                                valueRange = 0f..(imageCacheValues.size - 1).toFloat()
                            )
                            LinearProgressIndicator(
                                progress = { imageCacheProgress },
                                modifier = Modifier.fillMaxWidth(),
                                strokeCap = StrokeCap.Round
                            )
                            Spacer(modifier = Modifier.padding(2.dp))
                            Text(
                                text = "${formatFileSize(imageCacheSize)} / ${
                                    formatFileSize(
                                        maxImageCacheSize * 1024 * 1024L
                                    )
                                }",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.clear_all),
                    title = { Text(stringResource(R.string.clear_image_cache)) },
                    onClick = {
                        ActionLog.tap(ActionId.STORAGE_CLEAR_IMAGE_CACHE)
                        clearImageCacheDialog = true
                    }
                )
            )
        )
        Spacer(Modifier.padding(bottom = 30.dp))
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.storage)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.STORAGE_BACK); navController.navigateUp() },
                onLongClick = null,
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null,
                )
            }
        }
    )
}
