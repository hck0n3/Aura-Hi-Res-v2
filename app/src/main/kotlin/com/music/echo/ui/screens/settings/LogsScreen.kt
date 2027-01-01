@file:OptIn(ExperimentalMaterial3Api::class)

package iad1tya.echo.music.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.launch
import iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround
import iad1tya.echo.music.ui.component.auraSettingsBarPlate
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.AuraPanel
import iad1tya.echo.music.ui.newui.AuraType
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.ui.component.dialPlates
import iad1tya.echo.music.playback.lastDjMix
import iad1tya.echo.music.utils.AppLogger
import iad1tya.echo.music.utils.DiagnosticHeader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Which log the screen is showing. [SYSTEM_EXITS] is Android's own record of why previous processes
 * died (low memory / ANR / native crash): those kills never reach CrashHandler, so they are absent
 * from both the app log and the last-crash report and need their own tab.
 */
private enum class LogTab { APP, CRASH, SYSTEM_EXITS }

@Composable
fun LogsScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(LogTab.APP) }
    var reloadTrigger by remember { mutableStateOf(0) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val savedTo = stringResource(R.string.logs_saved_to)
    val saveFailed = stringResource(R.string.logs_save_failed)
    val savedLegacy = stringResource(R.string.logs_saved)
    // Owner 2026-12-23: «guardarlo en el almacenamiento interno del teléfono» — the same bundle Share sends, as a .txt.
    // API 29+ writes straight to Downloads (no permission); older phones pick the place in the system's save dialog.
    val legacySave = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = AppLogger.buildFullShareBundle(context, reason = "saved log")
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                }.getOrDefault(false)
            }
            Toast.makeText(context, if (ok) savedLegacy else saveFailed, Toast.LENGTH_LONG).show()
        }
    }

    val logText by produceState(initialValue = "", tab, reloadTrigger) {
        value = withContext(Dispatchers.IO) {
            val body = when (tab) {
                // Only the most recent part on screen: a ~1 MB log in one Text stalls the UI and is too
                // big for the clipboard. "Compartir" still sends the whole file.
                LogTab.APP -> AppLogger.readRecentLog(context).let { full ->
                    if (full.length <= AppLogger.SCREEN_TAIL_CHARS) full
                    else "[En pantalla solo se muestra lo más reciente. «Compartir» envía el registro completo.]\n" +
                        full.takeLast(AppLogger.SCREEN_TAIL_CHARS).substringAfter('\n')
                }
                LogTab.CRASH -> AppLogger.readLastCrash(context)
                LogTab.SYSTEM_EXITS -> AppLogger.readExitReasons(context)
            }
            // Prepend the diagnostic header HERE, not in each action, so the on-screen text, the copy
            // button and the share button are the same bytes — the user sees exactly what they send,
            // and neither path can be the one that forgot it. Built on IO with the body, never on the
            // main thread. `exit_reasons.txt` in particular carried no header at all before: a
            // LOW_MEMORY kill arrived with no way to tell which build or which device produced it.
            if (body.isBlank()) "" else DiagnosticHeader.build(context, "shared log") + "\n" + body
        }
    }

    // ONE flag read for the whole screen — same seam as AboutScreen (hand-rolled
    // Cards, no Material3SettingsGroup/Items.kt row to inherit the skin from automatically).
    // Row 1137: on «C · Dial» the log's panel is a group's opaque plate.
    val skin = rememberAuraPanelSkin().dialPlates()
    // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): on the Ajustes deep ground the page lets the index's ground show.
    val deepSettings = skin.darkGround && auraOnSettingsDeepGround()
    val ground = if (deepSettings) Color.Transparent else if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.surface

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = ground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            LargeTopAppBar(
                modifier = Modifier.auraSettingsBarPlate(deepSettings),
                title = {
                    Text(
                        text = stringResource(R.string.logs),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = { ActionLog.tap(ActionId.LOGS_BACK); navController.navigateUp() },
                        onLongClick = null,
                    ) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                    }
                },
                actions = {
                    IconButton(onClick = { ActionLog.tap(ActionId.LOGS_COPY); copyToClipboard(context, logText) }, onLongClick = null) {
                        Icon(painterResource(R.drawable.content_copy), contentDescription = stringResource(R.string.copy))
                    }
                    IconButton(onClick = { ActionLog.tap(ActionId.LOGS_SHARE); shareAllLogs(context) }, onLongClick = null) {
                        Icon(painterResource(R.drawable.share), contentDescription = stringResource(R.string.share))
                    }
                    IconButton(onClick = {
                        ActionLog.tap(ActionId.LOGS_SAVE)
                        val name = logFileName()
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            scope.launch {
                                val ok = withContext(Dispatchers.IO) { saveAllLogsToDownloads(context, name) }
                                Toast.makeText(context, if (ok) savedTo.format(name) else saveFailed, Toast.LENGTH_LONG).show()
                            }
                        } else {
                            legacySave.launch(name)
                        }
                    }, onLongClick = null) {
                        Icon(painterResource(R.drawable.download), contentDescription = stringResource(R.string.logs_save_phone))
                    }
                },
                windowInsets = TopAppBarDefaults.windowInsets,
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = ground,
                    scrolledContainerColor = if (skin.darkGround)
                        AuraPalette.GroundRaised
                    else
                        MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = skin.ink,
                    navigationIconContentColor = skin.ink,
                    actionIconContentColor = skin.ink,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(
                        WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom,
                    ),
                )
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Horizontally scrollable: three chips with long Spanish labels overflow a narrow screen.
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AuraChip(
                    text = stringResource(R.string.app_log),
                    selected = tab == LogTab.APP,
                    onClick = { ActionLog.tap(ActionId.LOGS_TAB_APP); tab = LogTab.APP },
                )
                AuraChip(
                    text = stringResource(R.string.last_crash),
                    selected = tab == LogTab.CRASH,
                    onClick = { ActionLog.tap(ActionId.LOGS_TAB_CRASH); tab = LogTab.CRASH },
                )
                AuraChip(
                    text = stringResource(R.string.system_exits),
                    selected = tab == LogTab.SYSTEM_EXITS,
                    onClick = { ActionLog.tap(ActionId.LOGS_TAB_EXITS); tab = LogTab.SYSTEM_EXITS },
                )
            }

            AuraPanel(
                skin = skin,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (logText.isBlank()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                        Text(
                            text = stringResource(R.string.no_logs_yet),
                            style = AuraType.CalloutSubtitle,
                            color = skin.inkMuted,
                        )
                    }
                } else {
                    Text(
                        text = logText,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = skin.ink,
                    )
                }
            }
            // Owner 2026-10-31: the delete icon sat right next to «Compartir» and wiped the tablet's log by mistake. Deleting now lives
            // alone at the bottom, apart from copy and share, and asks first (row 577).
            TextButton(
                onClick = { ActionLog.tap(ActionId.LOGS_DELETE_ALL); showDeleteConfirm = true },
                enabled = logText.isNotBlank(),
                modifier = Modifier.align(androidx.compose.ui.Alignment.CenterHorizontally),
            ) {
                Icon(painterResource(R.drawable.delete), contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.logs_delete_all), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
    if (showDeleteConfirm) {
        AuraAlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(stringResource(R.string.logs_delete_all)) },
            text = { Text(stringResource(R.string.logs_delete_confirm)) },
            confirmButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.LOGS_DELETE_CONFIRM); showDeleteConfirm = false; AppLogger.clear(context); reloadTrigger++ }) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { ActionLog.tap(ActionId.LOGS_DELETE_CANCEL); showDeleteConfirm = false }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

private fun copyToClipboard(context: Context, text: String) {
    if (text.isBlank()) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Aura Hi-Res Player logs", text))
}

/**
 * Always shares EVERY log type (crash + app + system exits + playback), not just the active tab.
 * Copy still follows the visible tab so the user can grab one section; Share is for support.
 */
private fun shareAllLogs(context: Context) {
    runCatching {
        val dir = File(context.filesDir, "logs").apply { mkdirs() }
        val shareFile = File(dir, "share_all_diagnostics.txt")
        val text = AppLogger.buildFullShareBundle(context, reason = "shared log")
        if (text.isBlank()) return
        shareFile.writeText(text)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", shareFile)
        // Share the .txt as a FILE attachment. Including EXTRA_TEXT made most apps paste the whole log
        // as a message instead of attaching the document, so only the stream (file) is provided.
        // Row 2404: with the last mix of the DJ, in the builds that keep it.
        val mix = lastDjMix(context)?.let { FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", it) }
        val intent = Intent(if (mix == null) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (mix == null) "text/plain" else "*/*"
            if (mix == null) putExtra(Intent.EXTRA_STREAM, uri)
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(uri, mix))
            putExtra(Intent.EXTRA_SUBJECT, shareFile.name)
            clipData = android.content.ClipData.newRawUri(shareFile.name, uri).apply { mix?.let { addItem(android.content.ClipData.Item(it)) } }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, null))
    }
}

/** «Aura-registro-2026-12-23_13-40-05.txt»: a new name each time, so a save never overwrites an older log. */
private fun logFileName(): String =
    "Aura-registro-" + java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", java.util.Locale.US).format(java.util.Date()) + ".txt"

/** Writes EVERY log type (the bundle Share sends) into the public Downloads folder. API 29+, no permission needed. */
@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
private fun saveAllLogsToDownloads(context: Context, name: String): Boolean = runCatching {
    val text = AppLogger.buildFullShareBundle(context, reason = "saved log")
    if (text.isBlank()) return false
    // Row 2404: with the last mix of the DJ beside it, in the builds that keep it.
    lastDjMix(context)?.let { mix ->
        saveToDownloads(context, name.removeSuffix(".txt") + "-mezcla.wav", "audio/x-wav") { out -> mix.inputStream().use { it.copyTo(out) } }
    }
    saveToDownloads(context, name, "text/plain") { it.write(text.toByteArray()) }
}.getOrDefault(false)

@androidx.annotation.RequiresApi(android.os.Build.VERSION_CODES.Q)
private fun saveToDownloads(context: Context, name: String, mime: String, write: (java.io.OutputStream) -> Unit): Boolean = runCatching {
    val resolver = context.contentResolver
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Downloads.MIME_TYPE, mime)
        put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
    val written = runCatching { resolver.openOutputStream(uri)?.use(write) != null }.getOrDefault(false)
    if (!written) {
        resolver.delete(uri, null, null)
        return false
    }
    values.clear()
    values.put(android.provider.MediaStore.Downloads.IS_PENDING, 0)
    val published = runCatching { resolver.update(uri, values, null, null) > 0 }.getOrDefault(false)
    if (!published) runCatching { resolver.delete(uri, null, null) }
    published
}.getOrDefault(false)
