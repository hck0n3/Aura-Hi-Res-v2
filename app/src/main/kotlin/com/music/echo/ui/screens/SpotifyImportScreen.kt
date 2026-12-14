@file:OptIn(ExperimentalMaterial3Api::class)

package iad1tya.echo.music.ui.screens

import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround
import iad1tya.echo.music.ui.component.auraSettingsBarPlate
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.spotifyimport.SpotifyImportViewModel
import iad1tya.echo.music.spotifyimport.SpotifyImportUiState
import iad1tya.echo.music.spotifyimport.SpotifyImportSummaryUi
import iad1tya.echo.music.spotifyimport.SpotifyImportSourceUi
import iad1tya.echo.music.spotifyimport.SpotifyImportSourceType
import iad1tya.echo.music.spotifyimport.SpotifyExactImportPolicy
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.spotify.SpotifyAuth
import iad1tya.echo.music.spotifyimport.SpotifyAutoSyncWorker
import iad1tya.echo.music.constants.SpotifyAutoSyncFreqDaysKey
import iad1tya.echo.music.constants.SpotifyAutoSyncSourceIdsKey
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.resetAuthWebViewSession
import timber.log.Timber
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.flow.first
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@Composable
fun SpotifyImportScreen(
    navController: NavController,
    spotifyImportViewModel: SpotifyImportViewModel = hiltViewModel(),
    onboarding: Boolean = false,
    initialLink: String? = null,
) {
    val state by spotifyImportViewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val context = LocalContext.current
    val skin = rememberAuraPanelSkin()
    // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): on the Ajustes deep ground the page lets the index's ground show.
    val deepSettings = skin.darkGround && auraOnSettingsDeepGround()
    val ground = if (deepSettings) Color.Transparent else if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.background

    var showSpotifySources by remember { mutableStateOf(false) }
    var showAddByLinkDialog by remember { mutableStateOf(false) }
    var linkInput by remember { mutableStateOf("") }
    val invalidLinkMessage = stringResource(R.string.spotify_invalid_playlist_link)
    var showScheduleFreqDialog by remember { mutableStateOf(false) }
    var showScheduleSourcesSheet by remember { mutableStateOf(false) }
    val (autoSyncFreq, setAutoSyncFreq) = rememberPreference(SpotifyAutoSyncFreqDaysKey, 0)
    val (autoSyncCsv, setAutoSyncCsv) = rememberPreference(SpotifyAutoSyncSourceIdsKey, "")
    // Row 830: a schedule keeps playlists only; a stored «Artistas que sigues» / «Álbumes guardados» drops on read.
    val autoSyncIds = remember(autoSyncCsv) { SpotifyExactImportPolicy.scheduledIds(autoSyncCsv) }

    // Full-screen login (2026-09-04): the login is a NavHost screen now — coming back from it
    // must refresh the session state (the ViewModel is scoped to this screen's backStackEntry,
    // so its init does not re-run on return; restoreSession is idempotent).
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        spotifyImportViewModel.restoreSession()
        onPauseOrDispose { }
    }
    fun freqLabel(days: Int) = when (days) {
        1 -> "Diaria"
        7 -> "Semanal"
        else -> "Desactivada"
    }

    // Deep-link entry: a Spotify playlist link pasted from the Library "Import from Spotify" dialog.
    // Resolve + add it as a selected source (works for PUBLIC playlists even when logged out) reusing
    // the same addPlaylistByLink flow the in-screen paste dialog uses. Wait for the initial session
    // restore to settle first so it can't be overwritten by the startup source load.
    LaunchedEffect(initialLink) {
        val link = initialLink?.trim().orEmpty()
        if (link.isEmpty()) return@LaunchedEffect
        spotifyImportViewModel.uiState.first { !it.isLoading }
        spotifyImportViewModel.addPlaylistByLink(link, invalidLinkMessage)
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = ground,
        topBar = {
            LargeTopAppBar(
                modifier = Modifier.auraSettingsBarPlate(deepSettings),
                title = { Text(stringResource(R.string.spotify_import_title)) },
                navigationIcon = {
                    IconButton(
                        onClick = { ActionLog.tap(ActionId.SPOTIMP_BACK); navController.navigateUp() },
                        onLongClick = null
                    ) {
                        Icon(painterResource(R.drawable.arrow_back), null)
                    }
                },
                colors = if (skin.darkGround) {
                    TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = ground,
                        scrolledContainerColor = AuraPalette.GroundRaised,
                        titleContentColor = skin.ink,
                        navigationIconContentColor = skin.ink,
                    )
                } else {
                    TopAppBarDefaults.largeTopAppBarColors()
                },
                scrollBehavior = scrollBehavior
            )
        },
        bottomBar = {
            // During first-run onboarding, let the user move forward to the next step from HERE,
            // without having to press back.
            if (onboarding) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Button(
                        // Row 871: back to the welcome's «Conecta tu música», which leads on to «Listo».
                        onClick = {
                            ActionLog.tap(ActionId.SPOTIMP_ONBOARDING_BACK)
                            navController.popBackStack(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE, inclusive = false)
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) { Text(stringResource(R.string.welcome_back_to_connect)) }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal)
                ),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding(),
                bottom = innerPadding.calculateBottomPadding() + 32.dp + LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding(),
                start = 16.dp,
                end = 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                val items = if (!state.isAuthenticated) {
                    listOf(
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.spotify_connect)) },
                            description = { Text(stringResource(R.string.spotify_not_connected)) },
                            icon = painterResource(R.drawable.ic_spotify),
                            enabled = state.progress == null && !state.isLoading,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_CONNECT); navController.navigate("spotify_login") }
                        ),
                        // A PUBLIC playlist link needs no login — offer the paste-link path here too, so
                        // it matches the About promise and works straight from a logged-out state.
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.spotify_add_by_link)) },
                            description = { Text(stringResource(R.string.spotify_add_by_link_desc)) },
                            icon = painterResource(R.drawable.link),
                            enabled = !state.isLoading && state.progress == null,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_ADD_BY_LINK); linkInput = ""; showAddByLinkDialog = true }
                        )
                    )
                } else {
                    listOf(
                        Material3SettingsItem(
                            title = { 
                                Text(
                                    if (state.accountName.isNotBlank()) stringResource(R.string.spotify_connected_as, state.accountName)
                                    else stringResource(R.string.spotify_account)
                                )
                            },
                            description = if (state.isLoading) {
                                { Text(stringResource(R.string.spotify_loading_library)) }
                            } else null,
                            icon = painterResource(R.drawable.ic_spotify),
                            enabled = true,
                            onClick = null
                        ),
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.spotify_select_sources)) },
                            description = { 
                                Text(
                                    if (state.hasSources) stringResource(R.string.spotify_available_count, state.sources.size)
                                    else stringResource(R.string.spotify_no_sources)
                                ) 
                            },
                            icon = painterResource(R.drawable.playlist_play),
                            enabled = state.hasSources && state.progress == null,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_SELECT_SOURCES); showSpotifySources = true }
                        ),
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.spotify_add_by_link)) },
                            description = { Text(stringResource(R.string.spotify_add_by_link_desc)) },
                            icon = painterResource(R.drawable.link),
                            enabled = !state.isLoading && state.progress == null,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_ADD_BY_LINK_CONNECTED); linkInput = ""; showAddByLinkDialog = true }
                        ),
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.spotify_import_selected)) },
                            description = { Text(stringResource(R.string.spotify_selected_count, state.selectedSourceIds.size)) },
                            icon = painterResource(R.drawable.playlist_add),
                            enabled = state.canImport,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_IMPORT_SELECTED); spotifyImportViewModel.importSelectedSources() }
                        ),
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.spotify_refresh)) },
                            description = { Text(stringResource(R.string.spotify_import_desc)) },
                            icon = painterResource(R.drawable.sync),
                            enabled = !state.isLoading && state.progress == null,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_REFRESH); spotifyImportViewModel.loadSources() }
                        ),
                        Material3SettingsItem(
                            title = { Text(stringResource(R.string.action_logout)) },
                            icon = painterResource(R.drawable.logout),
                            enabled = !state.isLoading && state.progress == null,
                            onClick = { ActionLog.tap(ActionId.SPOTIMP_LOGOUT); spotifyImportViewModel.logout() }
                        )
                    )
                }
                
                Material3SettingsGroup(
                    title = "Spotify Import",
                    items = items
                )
            }

            if (state.isAuthenticated) {
                item {
                    Material3SettingsGroup(
                        title = "Sincronización programada",
                        items = listOf(
                            Material3SettingsItem(
                                title = { Text("Frecuencia") },
                                description = { Text("Cada cuánto se re-importan tus listas elegidas: ${freqLabel(autoSyncFreq)}") },
                                icon = painterResource(R.drawable.sync),
                                enabled = true,
                                onClick = { ActionLog.tap(ActionId.SPOTIMP_SYNC_FREQUENCY); showScheduleFreqDialog = true }
                            ),
                            Material3SettingsItem(
                                title = { Text("Listas a sincronizar") },
                                description = {
                                    Text(
                                        if (autoSyncIds.isEmpty()) "Elige qué listas mantener al día"
                                        else "${autoSyncIds.size} seleccionadas"
                                    )
                                },
                                icon = painterResource(R.drawable.playlist_play),
                                enabled = state.hasSources,
                                onClick = { ActionLog.tap(ActionId.SPOTIMP_SYNC_SOURCES); showScheduleSourcesSheet = true }
                            )
                        )
                    )
                }
            }
        }
    }

    if (showAddByLinkDialog) {
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showAddByLinkDialog = false },
            title = { Text(stringResource(R.string.spotify_add_by_link)) },
            text = {
                Column {
                    Text(stringResource(R.string.spotify_add_by_link_hint))
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = linkInput,
                        onValueChange = { linkInput = it },
                        singleLine = true,
                        placeholder = { Text("https://open.spotify.com/playlist/…") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = linkInput.isNotBlank(),
                    onClick = {
                        ActionLog.tap(ActionId.SPOTIMP_ADD_BY_LINK_CONFIRM)
                        spotifyImportViewModel.addPlaylistByLink(linkInput, invalidLinkMessage)
                        showAddByLinkDialog = false
                    },
                ) { Text(stringResource(R.string.spotify_add_by_link_action)) }
            },
            dismissButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_ADD_BY_LINK_CANCEL); showAddByLinkDialog = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    if (showSpotifySources && state.isAuthenticated) {
        SpotifySourcePickerSheet(
            state = state,
            onDismiss = { showSpotifySources = false },
            onToggleSource = spotifyImportViewModel::toggleSource,
            onSelectAll = spotifyImportViewModel::selectAllSources,
            onClearSelection = spotifyImportViewModel::clearSelection,
            onImport = {
                showSpotifySources = false
                spotifyImportViewModel.importSelectedSources()
            },
        )
    }

    if (showScheduleFreqDialog) {
        val options = listOf(0 to "Desactivada", 1 to "Diaria", 7 to "Semanal")
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showScheduleFreqDialog = false },
            title = { Text("Frecuencia de sincronización") },
            text = {
                Column {
                    options.forEach { (days, label) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    ActionLog.tap(ActionId.SPOTIMP_SYNC_FREQUENCY_PICK)
                                    setAutoSyncFreq(days)
                                    SpotifyAutoSyncWorker.schedule(context, days)
                                    showScheduleFreqDialog = false
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = autoSyncFreq == days, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(label)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_SYNC_FREQUENCY_CLOSE); showScheduleFreqDialog = false }) { Text("Cerrar") }
            },
        )
    }

    if (showScheduleSourcesSheet && state.isAuthenticated) {
        SpotifyScheduledSourcesSheet(
            sources = state.sources.filter { SpotifyExactImportPolicy.isSchedulable(it.type) },
            selectedIds = autoSyncIds,
            onToggle = { id ->
                val newSet = if (id in autoSyncIds) autoSyncIds - id else autoSyncIds + id
                setAutoSyncCsv(newSet.joinToString(","))
            },
            onDismiss = { showScheduleSourcesSheet = false },
        )
    }

    state.errorMessage?.let { error ->
        SpotifyErrorDialog(
            message = error,
            onDismiss = { spotifyImportViewModel.dismissError() }
        )
    }

    val saveFailuresCsvLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val file = spotifyImportViewModel.exportFailuresCsv()
        if (file == null) {
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.spotify_import_failures_csv_save_failed),
                android.widget.Toast.LENGTH_SHORT,
            ).show()
            return@rememberLauncherForActivityResult
        }
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { input -> input.copyTo(out) }
            } != null
        }.getOrDefault(false)
        android.widget.Toast.makeText(
            context,
            context.getString(
                if (ok) R.string.spotify_import_failures_csv_saved
                else R.string.spotify_import_failures_csv_save_failed,
            ),
            android.widget.Toast.LENGTH_LONG,
        ).show()
    }

    state.summary?.let { summary ->
        SpotifyImportSummaryDialog(
            summary = summary,
            onDismiss = { spotifyImportViewModel.dismissSummary() },
            onSaveFailuresCsv = {
                val suggested = "spotify_import_failures_${System.currentTimeMillis()}.csv"
                saveFailuresCsvLauncher.launch(suggested)
            },
            onShareFailuresCsv = {
                val file = spotifyImportViewModel.exportFailuresCsv()
                if (file != null) {
                    runCatching {
                        val uri = androidx.core.content.FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.FileProvider",
                            file,
                        )
                        val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(android.content.Intent.EXTRA_STREAM, uri)
                            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(android.content.Intent.createChooser(intent, null))
                    }
                    android.widget.Toast.makeText(
                        context,
                        context.getString(R.string.spotify_import_failures_csv_migrar_hint),
                        android.widget.Toast.LENGTH_LONG,
                    ).show()
                }
            },
            onRetryFailures = { spotifyImportViewModel.retryFailures() },
        )
    }

    val activeProgress = state.progress
    // Resets to "shown" each time a new import starts; the user can send it to the background.
    var progressMinimized by remember(activeProgress != null) { mutableStateOf(false) }
    if (activeProgress != null && !progressMinimized) {
        DefaultDialog(
            // Dismissing keeps the import running in the background (it lives in the manager now).
            onDismiss = { progressMinimized = true },
            title = { Text(stringResource(R.string.spotify_import_in_progress)) },
            buttons = {
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_IMPORT_BACKGROUND); progressMinimized = true }) {
                    Text(stringResource(R.string.spotify_import_background_action))
                }
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_IMPORT_CANCEL); spotifyImportViewModel.cancelImport() }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.spotify_import_background_started))
                Text(stringResource(R.string.spotify_import_progress_step, activeProgress.sourceTitle, activeProgress.completedSources, activeProgress.totalSources, activeProgress.matchedTracks, activeProgress.totalTracks))
                LinearProgressIndicator(
                    progress = { activeProgress.percent.toFloat() / 100f },
                    modifier = Modifier.fillMaxWidth().clip(CircleShape),
                )
            }
        }
    }
}

@Composable
private fun SpotifySourcePickerSheet(
    state: SpotifyImportUiState,
    onDismiss: () -> Unit,
    onToggleSource: (String) -> Unit,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    onImport: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    iad1tya.echo.music.ui.component.AuraModalBottomSheet(
        modifier = Modifier.fillMaxHeight(0.92f),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // Bound height so weight(1f) LazyColumn actually scrolls; stacked header keeps
        // "Seleccionar todo" reachable on narrow classic phones (side-by-side buttons overflowed).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.spotify_select_sources),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = stringResource(R.string.spotify_selected_count, state.selectedSourceIds.size),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = { ActionLog.tap(ActionId.SPOTIMP_SOURCES_CLEAR); onClearSelection() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.spotify_clear_selection),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Button(
                    onClick = { ActionLog.tap(ActionId.SPOTIMP_SOURCES_ALL); onSelectAll() },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = stringResource(R.string.spotify_select_all),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = true),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 6.dp),
            ) {
                items(
                    items = state.sources,
                    key = { it.id },
                    contentType = { it.type },
                ) { source ->
                    SpotifySourceRow(
                        source = source,
                        selected = source.id in state.selectedSourceIds,
                        onClick = { ActionLog.tap(ActionId.SPOTIMP_SOURCE); onToggleSource(source.id) },
                    )
                }
            }

            Button(
                onClick = { ActionLog.tap(ActionId.SPOTIMP_SOURCES_IMPORT); onImport() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                enabled = state.canImport,
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(stringResource(R.string.spotify_import_selected))
            }
        }
    }
}

@Composable
private fun SpotifyScheduledSourcesSheet(
    sources: List<SpotifyImportSourceUi>,
    selectedIds: Set<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    iad1tya.echo.music.ui.component.AuraModalBottomSheet(
        modifier = Modifier.fillMaxHeight(0.92f),
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "Listas a sincronizar",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Se mantendrán al día automáticamente según la frecuencia elegida.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 6.dp),
            ) {
                items(items = sources, key = { it.id }, contentType = { it.type }) { source ->
                    SpotifySourceRow(
                        source = source,
                        selected = source.id in selectedIds,
                        onClick = { ActionLog.tap(ActionId.SPOTIMP_SYNC_SOURCE); onToggle(source.id) },
                    )
                }
            }
            Button(
                onClick = { ActionLog.tap(ActionId.SPOTIMP_SYNC_SOURCES_DONE); onDismiss() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text("Listo")
            }
        }
    }
}

@Composable
private fun SpotifySourceRow(
    source: SpotifyImportSourceUi,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val subtitle = when {
        source.subtitle.isNotBlank() -> source.subtitle
        source.type == SpotifyImportSourceType.LIKED_SONGS -> stringResource(R.string.spotify_liked_songs_desc)
        source.type == SpotifyImportSourceType.ARTISTS -> stringResource(R.string.spotify_followed_artists_desc)
        else -> stringResource(R.string.spotify_account)
    }
    val countLabel = source.trackCount?.let { count ->
        if (source.type == SpotifyImportSourceType.ARTISTS) {
            stringResource(R.string.spotify_artist_count, count)
        } else {
            stringResource(R.string.spotify_track_count, count)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 76.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SpotifySourceThumbnail(source)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = source.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countLabel ?: subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Checkbox(
                checked = selected,
                onCheckedChange = { onClick() },
            )
        }
    }
}

@Composable
private fun SpotifySourceThumbnail(source: SpotifyImportSourceUi) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        if (!source.thumbnailUrl.isNullOrBlank()) {
            AsyncImage(
                // Row 1236 (owner: «Sí, en todas»): Spotify's grid of a list is its first cover.
                model = iad1tya.echo.music.ui.newui.auraSpotifyMosaicFirst(source.thumbnailUrl.orEmpty()),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                painter = painterResource(
                    when (source.type) {
                        SpotifyImportSourceType.LIKED_SONGS -> R.drawable.favorite
                        SpotifyImportSourceType.ARTISTS -> R.drawable.artist
                        else -> R.drawable.playlist_play
                    },
                ),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
    }
}

@Composable
private fun SpotifyErrorDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    DefaultDialog(
        onDismiss = onDismiss,
        title = { Text("Error al importar") },
        buttons = {
            TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_ERROR_OK); onDismiss() }) {
                Text(stringResource(android.R.string.ok))
            }
        },
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SpotifyImportSummaryDialog(
    summary: SpotifyImportSummaryUi,
    onDismiss: () -> Unit,
    onSaveFailuresCsv: () -> Unit = {},
    onShareFailuresCsv: () -> Unit = {},
    onRetryFailures: () -> Unit = {},
) {
    val hasFailures = summary.allFailures.isNotEmpty()
    DefaultDialog(
        onDismiss = onDismiss,
        title = { Text(stringResource(R.string.spotify_import_complete)) },
        buttons = {
            if (hasFailures) {
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_SAVE_FAILURES); onSaveFailuresCsv() }) {
                    Text(stringResource(R.string.spotify_import_save_failures_csv))
                }
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_SHARE_FAILURES); onShareFailuresCsv() }) {
                    Text(stringResource(R.string.spotify_import_share_failures_csv))
                }
                TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_RETRY_FAILURES); onRetryFailures() }) {
                    Text(stringResource(R.string.spotify_import_retry_failures))
                }
            }
            TextButton(onClick = { ActionLog.tap(ActionId.SPOTIMP_DONE_OK); onDismiss() }) {
                Text(stringResource(android.R.string.ok))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(
                    R.string.spotify_import_summary,
                    summary.sourceCount,
                    summary.importedTracks,
                    summary.failedTracks,
                ),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (!summary.isComplete) {
                Text(
                    text = stringResource(R.string.spotify_import_incomplete_warning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            summary.sources.forEach { source ->
                // Show the REAL account total (not the fetched count) as the denominator so a shortfall is
                // visible; tint it as an error when fewer tracks were imported than the account actually holds.
                val realTotal = source.accountTotalTracks ?: source.totalTracks
                val incomplete = source.importedTracks < realTotal
                Text(
                    text = stringResource(
                        R.string.spotify_source_summary,
                        source.title,
                        source.importedTracks,
                        realTotal,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (incomplete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
