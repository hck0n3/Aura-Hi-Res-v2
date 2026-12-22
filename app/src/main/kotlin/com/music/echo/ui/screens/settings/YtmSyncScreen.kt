package iad1tya.echo.music.ui.screens.settings

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.edit
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.ImportFollowsAwaitingConfirmKey
import iad1tya.echo.music.constants.ImportFollowsLocalOnlyKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.YtmAccountReadsIncompleteKey
import iad1tya.echo.music.constants.YtmAutoSyncFreqDaysKey
import iad1tya.echo.music.constants.YtmLastSyncKey
import iad1tya.echo.music.constants.YtmUploadSyncKey
import iad1tya.echo.music.db.entities.ArtistEntity
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.utils.AccountReadLists
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.UploadCategoryProgress
import iad1tya.echo.music.utils.UploadCategoryStatus
import iad1tya.echo.music.utils.UploadCountDisplay
import iad1tya.echo.music.utils.UploadCountLine
import iad1tya.echo.music.utils.dataStore
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AccountSettingsViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * YouTube Music library sync hub. Reached from Settings ▸ Import, the account sheet, and
 * first-run onboarding. Manual buttons enqueue a WorkManager job that survives closing the app.
 * A periodic worker (default every 3 days) keeps the whole library mirrored in the background.
 * Requires being signed in to YouTube Music; otherwise it offers a sign-in button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmSyncScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: AccountSettingsViewModel = hiltViewModel(),
    onboarding: Boolean = false,
) {
    val context = LocalContext.current
    val (innerTubeCookie, _) = rememberPreference(InnerTubeCookieKey, "")
    val isLoggedIn = remember(innerTubeCookie) { "SAPISID" in parseCookieString(innerTubeCookie) }
    // Login cold-restarts the app; this flag brings the user back here (selection) after the restart.
    val (_, setOpenAfterLogin) = rememberPreference(iad1tya.echo.music.constants.OpenYtmSyncAfterLoginKey, false)

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    Scaffold(
        topBar = {
            iad1tya.echo.music.ui.component.AuraTopAppBar(
                title = { Text("Sincronizar desde tu cuenta de Google") },
                navigationIcon = {
                    IconButton(onClick = { ActionLog.tap(ActionId.YTMSYNC_BACK); navController.navigateUp() }, onLongClick = null) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                    }
                },
            )
        },
        bottomBar = {
            // During onboarding, finish from here without going back — the sync keeps running in the
            // background (WorkManager), so the user can move on to the app immediately.
            if (onboarding) {
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                ) {
                    androidx.compose.material3.Button(
                        onClick = {
                            // Row 871: back to the welcome's «Conecta tu música», which leads on to «Listo».
                            ActionLog.tap(ActionId.YTMSYNC_ONBOARDING_BACK)
                            navController.popBackStack(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE, inclusive = false)
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                    ) { Text(stringResource(R.string.welcome_back_to_connect)) }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp),
        ) {
            if (!isLoggedIn) {
                Spacer(Modifier.height(24.dp))
                Text(
                    "Inicia sesión con tu cuenta de Google para sincronizar tu contenido (me gusta, álbumes, artistas, suscripciones y playlists).",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                )
                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        ActionLog.tap(ActionId.YTMSYNC_LOGIN)
                        setOpenAfterLogin(true)
                        navController.navigate("login")
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                ) { Text(stringResource(R.string.login)) }
                return@Column
            }

            Text(
                "Sincroniza toda tu biblioteca con la cuenta: me gusta, playlists, suscripciones y lo que " +
                    "crees aquí. Puedes hacerlo ahora (sigue en segundo plano aunque cierres la app) o " +
                    "activar que se actualice sola cada día, cada 3 días o cada semana.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )

            val W = iad1tya.echo.music.utils.YtmSyncWorker
            fun start(type: String, msg: String) {
                W.enqueue(context, type)
                toast(msg)
            }

            Material3SettingsGroup(
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.sync),
                        title = { Text("Sincronizar todo") },
                        description = { Text("Me gusta, álbumes, artistas, suscripciones, playlists y biblioteca") },
                        // Playlists are de-starved by running them EARLY in the full sync (SyncUtils) + the
                        // album step no longer re-fetches every album. We deliberately do NOT also enqueue a
                        // separate TYPE_PLAYLISTS worker here: insert(PlaylistEntity) is not a browseId-upsert
                        // (random PK), so two playlist syncs racing outside syncChannel could create duplicate
                        // rows. One ordered full sync is enough and safe.
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_SYNC_ALL); start(W.TYPE_ALL, "Sincronizando todo… (continúa en segundo plano)") },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.favorite),
                        title = { Text("Me gusta (canciones)") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_SYNC_LIKED_SONGS); start(W.TYPE_LIKED_SONGS, "Sincronizando me gusta…") },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.favorite_border),
                        title = { Text("Álbumes favoritos") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_SYNC_LIKED_ALBUMS); start(W.TYPE_LIKED_ALBUMS, "Sincronizando álbumes…") },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.add_circle),
                        title = { Text("Artistas y suscripciones") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_SYNC_ARTISTS); start(W.TYPE_ARTISTS, "Sincronizando artistas…") },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.playlist_add),
                        title = { Text("Playlists guardadas") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_SYNC_PLAYLISTS); start(W.TYPE_PLAYLISTS, "Sincronizando playlists…") },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.cached),
                        title = { Text("Biblioteca (canciones)") },
                        description = { Text("Incluye tus me gusta (favoritos)") },
                        onClick = {
                            ActionLog.tap(ActionId.YTMSYNC_SYNC_LIBRARY)
                            // "Biblioteca" (FEmusic_liked_videos) sólo marca inLibrary, nunca liked; los
                            // favoritos viven en LM. Encolamos ambos para que migrar la biblioteca traiga
                            // también los me gusta. Son trabajos únicos distintos y additivos (upsert),
                            // así que no hay doble ejecución ni bucle.
                            W.enqueue(context, W.TYPE_LIKED_SONGS)
                            start(W.TYPE_LIBRARY, "Sincronizando biblioteca y me gusta…")
                        },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.backup),
                        title = { Text("Subidas (canciones y álbumes)") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_SYNC_UPLOADS); start(W.TYPE_UPLOADS, "Sincronizando subidas…") },
                    ),
                ),
            )

            Spacer(Modifier.height(20.dp))
            Text(
                "Sincronización automática",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
            )

            val (autoFreq, setAutoFreq) = rememberPreference(
                YtmAutoSyncFreqDaysKey,
                iad1tya.echo.music.utils.YtmAutoSyncWorker.DEFAULT_FREQ_DAYS,
            )
            val (lastSyncMs, _) = rememberPreference(YtmLastSyncKey, 0L)
            // Tick once a minute so the "hace X" elapsed time stays current while the screen is open.
            val nowTick by androidx.compose.runtime.produceState(initialValue = System.currentTimeMillis()) {
                while (true) {
                    kotlinx.coroutines.delay(60_000)
                    value = System.currentTimeMillis()
                }
            }

            fun applyFreq(days: Int) {
                setAutoFreq(days)
                iad1tya.echo.music.utils.YtmAutoSyncWorker.schedule(context, days)
                toast(
                    when {
                        days <= 0 -> "Sincronización automática desactivada"
                        days == 1 -> "Se sincronizará cada día"
                        else -> "Se sincronizará cada $days días"
                    },
                )
            }

            // Row 2100: apart from the cadence below, which is the whole library's.
            val (liveSync, setLiveSync) = rememberPreference(iad1tya.echo.music.constants.AccountLiveSyncKey, true)
            Material3SettingsGroup(
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.favorite),
                        title = { Text(stringResource(R.string.account_live_sync_title)) },
                        description = { Text(stringResource(R.string.account_live_sync_desc)) },
                        trailingContent = { Switch(checked = liveSync, onCheckedChange = { setLiveSync(it) }) },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_LIVE); setLiveSync(!liveSync) },
                    ),
                ),
            )
            Spacer(Modifier.height(12.dp))

            Material3SettingsGroup(
                items = listOf(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.sync),
                        title = { Text("Desactivada") },
                        description = { if (autoFreq <= 0) Text("Seleccionada") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_FREQ_OFF); applyFreq(0) },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.sync),
                        title = { Text("Cada 3 días") },
                        description = {
                            Text(
                                if (autoFreq == 3) "Seleccionada — recomendada"
                                else "Recomendada: toda la biblioteca, en segundo plano"
                            )
                        },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_FREQ_3_DAYS); applyFreq(3) },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.sync),
                        title = { Text("Cada día") },
                        description = { if (autoFreq == 1) Text("Seleccionada") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_FREQ_DAILY); applyFreq(1) },
                    ),
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.sync),
                        title = { Text("Cada semana") },
                        description = { if (autoFreq == 7) Text("Seleccionada") },
                        onClick = { ActionLog.tap(ActionId.YTMSYNC_FREQ_WEEKLY); applyFreq(7) },
                    ),
                ),
            )

            Spacer(Modifier.height(12.dp))
            Text(
                text = "Última sincronización: " + when {
                    lastSyncMs <= 0L -> "nunca"
                    else -> {
                        val diff = (nowTick - lastSyncMs).coerceAtLeast(0L)
                        when {
                            diff < 60_000L -> "hace un momento"
                            diff < 3_600_000L -> "hace ${diff / 60_000L} min"
                            diff < 86_400_000L -> "hace ${diff / 3_600_000L} h"
                            else -> "hace ${diff / 86_400_000L} días"
                        }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp),
            )

            Spacer(Modifier.height(24.dp))

            LibraryUploadSection(
                viewModel = viewModel,
                isLoggedIn = isLoggedIn,
                onToast = ::toast,
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * "Copia de seguridad en YouTube Music" — the upward half of the sync, and the answer to
 * *"que informe cuáles ya están sincronizadas y cuáles se están sincronizando, y que también informe
 * cuando termine de sincronizar toda la biblioteca"*.
 *
 * Every number here comes from [iad1tya.echo.music.utils.LibraryUploadSync]'s StateFlow, which is
 * recomputed from the database and persisted to DataStore — so the report is accurate after a cold
 * start, not just within the session that ran the sync.
 */
@Composable
private fun LibraryUploadSection(
    viewModel: AccountSettingsViewModel,
    isLoggedIn: Boolean,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    // FALSE fallback on purpose — the stored value is always explicit (see YtmUploadOptInV1AppliedKey).
    // The switch shown here is the opt-in for anyone the one-time migration defaulted to off.
    val (uploadEnabled, setUploadEnabled) = rememberPreference(YtmUploadSyncKey, false)
    val progress by viewModel.uploadProgress.collectAsState()
    // Row 841: the account lists whose last read did not reach the end; their numbers are a minimum, never exact.
    val (incompleteReads, _) = rememberPreference(YtmAccountReadsIncompleteKey, emptySet())
    val database = iad1tya.echo.music.LocalDatabase.current
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val pendingFollowsToConfirm = remember { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    val (awaitingImportIds, _) = rememberPreference(ImportFollowsAwaitingConfirmKey, emptySet())
    val (localOnlyImportIds, _) = rememberPreference(ImportFollowsLocalOnlyKey, emptySet())
    val awaitingImportArtists by androidx.compose.runtime.produceState(emptyList<ArtistEntity>(), awaitingImportIds) {
        value = if (awaitingImportIds.isEmpty()) emptyList() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                database.artistsPendingSubscribe(Int.MAX_VALUE).filter {
                    iad1tya.echo.music.utils.ArtistSyncPolicy.maySubscribe(it) && it.id in awaitingImportIds
                }.sortedBy { it.name.lowercase() }
            }.getOrDefault(emptyList())
        }
    }
    val awaitingImportCounted = remember(awaitingImportArtists) { awaitingImportArtists.mapTo(HashSet()) { it.id } }
    // Row 831: the artists the user ticked in the «esperan confirmación» list. None is ticked when it opens.
    val checkedImportIds = remember { androidx.compose.runtime.mutableStateOf(emptySet<String>()) }
    val awaitingImportCount = awaitingImportCounted.size
    val localOnlyImportCounted by androidx.compose.runtime.produceState(emptySet<String>(), localOnlyImportIds) {
        value = if (localOnlyImportIds.isEmpty()) emptySet() else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                localOnlyImportIds.filterTo(HashSet()) { database.getArtistById(it)?.followedByUserAt != null }
            }.getOrDefault(emptySet())
        }
    }
    val showImportFollowsConfirm = remember { androidx.compose.runtime.mutableStateOf(false) }

    fun requestUploadEnabled(enabled: Boolean) {
        if (!enabled) {
            setUploadEnabled(false)
            return
        }
        coroutineScope.launch {
            val pending = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                runCatching {
                    val held = context.dataStore.data.first().let {
                        it[ImportFollowsAwaitingConfirmKey].orEmpty() + it[ImportFollowsLocalOnlyKey].orEmpty()
                    }
                    database.artistsPendingSubscribe(Int.MAX_VALUE)
                        .count { iad1tya.echo.music.utils.ArtistSyncPolicy.maySubscribe(it) && it.id !in held }
                }.getOrNull()
            } ?: return@launch
            if (pending > 0) pendingFollowsToConfirm.value = pending else setUploadEnabled(true)
        }
    }

    pendingFollowsToConfirm.value?.let { count ->
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { pendingFollowsToConfirm.value = null },
            title = { Text(stringResource(R.string.ytm_upload_toggle_title)) },
            text = { Text(stringResource(R.string.ytm_upload_enable_confirm_message, count)) },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.YTMSYNC_UPLOAD_CONFIRM)
                        pendingFollowsToConfirm.value = null
                        setUploadEnabled(true)
                    },
                ) { Text(stringResource(R.string.enable)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { ActionLog.tap(ActionId.YTMSYNC_UPLOAD_CANCEL); pendingFollowsToConfirm.value = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showImportFollowsConfirm.value) {
        // Row 831: every held artist by name, with a checkbox, none ticked; each button acts on the ticked ones only.
        val checked = checkedImportIds.value
        val anyChecked = awaitingImportArtists.any { it.id in checked }
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showImportFollowsConfirm.value = false },
            title = { Text(stringResource(R.string.ytm_upload_toggle_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pluralStringResource(R.plurals.ytm_upload_import_awaiting, awaitingImportCount, awaitingImportCount))
                    Text(stringResource(R.string.ytm_upload_import_pick_hint))
                    // Row 831: one tap ticks (or clears) the whole list, so a long hold is not resolved row by row.
                    val allChecked = awaitingImportCounted.isNotEmpty() && awaitingImportCounted.all { it in checked }
                    androidx.compose.material3.TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.YTMSYNC_IMPORT_PICK_ALL)
                            checkedImportIds.value = if (allChecked) emptySet() else awaitingImportCounted
                        },
                    ) {
                        Text(
                            stringResource(
                                if (allChecked) R.string.ytm_upload_import_uncheck_all else R.string.ytm_upload_import_check_all,
                            ),
                        )
                    }
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                        items(awaitingImportArtists, key = { it.id }) { artist ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        ActionLog.tap(ActionId.YTMSYNC_IMPORT_PICK)
                                        checkedImportIds.value = checkedImportIds.value.let { if (artist.id in it) it - artist.id else it + artist.id }
                                    }
                                    .padding(vertical = 2.dp),
                            ) {
                                Checkbox(checked = artist.id in checked, onCheckedChange = null)
                                Text(artist.name, modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = anyChecked,
                    onClick = {
                        ActionLog.tap(ActionId.YTMSYNC_IMPORT_SUBSCRIBE)
                        showImportFollowsConfirm.value = false
                        val confirmed = awaitingImportCounted intersect checkedImportIds.value
                        coroutineScope.launch {
                            runCatching {
                                context.dataStore.edit {
                                    it[ImportFollowsAwaitingConfirmKey] =
                                        it[ImportFollowsAwaitingConfirmKey].orEmpty() - confirmed
                                }
                            }.onSuccess {
                                iad1tya.echo.music.utils.YtmSyncWorker.enqueue(
                                    context,
                                    iad1tya.echo.music.utils.YtmSyncWorker.TYPE_UPLOAD_LIBRARY,
                                )
                                onToast(context.getString(R.string.ytm_upload_started))
                            }
                        }
                    },
                ) { Text(stringResource(R.string.ytm_upload_import_subscribe_checked)) }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    enabled = anyChecked,
                    onClick = {
                        ActionLog.tap(ActionId.YTMSYNC_IMPORT_LOCAL_ONLY)
                        showImportFollowsConfirm.value = false
                        val keptLocal = awaitingImportCounted intersect checkedImportIds.value
                        coroutineScope.launch {
                            runCatching {
                                context.dataStore.edit {
                                    it[ImportFollowsAwaitingConfirmKey] =
                                        it[ImportFollowsAwaitingConfirmKey].orEmpty() - keptLocal
                                    it[ImportFollowsLocalOnlyKey] = it[ImportFollowsLocalOnlyKey].orEmpty() + keptLocal
                                }
                            }
                        }
                    },
                ) { Text(stringResource(R.string.ytm_upload_import_local_only_checked)) }
            },
        )
    }

    // Network-free: reads the persisted snapshot and recounts from the DB. Never uploads anything.
    LaunchedEffect(Unit) { viewModel.refreshUploadProgress() }

    Text(
        text = stringResource(R.string.ytm_upload_section_title),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp, bottom = 8.dp),
    )

    Material3SettingsGroup(
        items = listOf(
            Material3SettingsItem(
                icon = painterResource(R.drawable.backup),
                title = { Text(stringResource(R.string.ytm_upload_toggle_title)) },
                description = {
                    Text(
                        if (uploadEnabled) stringResource(R.string.ytm_upload_toggle_desc)
                        else stringResource(R.string.ytm_upload_disabled_hint),
                    )
                },
                trailingContent = {
                    Switch(
                        checked = uploadEnabled,
                        onCheckedChange = { requestUploadEnabled(it) },
                    )
                },
                onClick = { ActionLog.tap(ActionId.YTMSYNC_UPLOAD_TOGGLE); requestUploadEnabled(!uploadEnabled) },
            ),
        ) + listOfNotNull(
            Material3SettingsItem(
                icon = painterResource(R.drawable.add_circle),
                title = {
                    Text(pluralStringResource(R.plurals.ytm_upload_import_awaiting, awaitingImportCount, awaitingImportCount))
                },
                onClick = {
                    ActionLog.tap(ActionId.YTMSYNC_IMPORT_FOLLOWS)
                    checkedImportIds.value = emptySet()
                    showImportFollowsConfirm.value = true
                },
            ).takeIf { awaitingImportCount > 0 },
            Material3SettingsItem(
                icon = painterResource(R.drawable.replay),
                title = {
                    Text(
                        pluralStringResource(
                            R.plurals.ytm_upload_import_local_only_count,
                            localOnlyImportCounted.size,
                            localOnlyImportCounted.size,
                        ),
                    )
                },
                onClick = {
                    ActionLog.tap(ActionId.YTMSYNC_IMPORT_ASK_AGAIN)
                    val askAgain = localOnlyImportCounted
                    coroutineScope.launch {
                        runCatching {
                            context.dataStore.edit {
                                it[ImportFollowsLocalOnlyKey] = it[ImportFollowsLocalOnlyKey].orEmpty() - askAgain
                                it[ImportFollowsAwaitingConfirmKey] =
                                    it[ImportFollowsAwaitingConfirmKey].orEmpty() + askAgain
                            }
                        }
                    }
                },
            ).takeIf { localOnlyImportCounted.isNotEmpty() },
        ) + listOf(
            Material3SettingsItem(
                icon = painterResource(R.drawable.sync),
                title = { Text(stringResource(R.string.ytm_upload_run_now)) },
                description = { Text(stringResource(R.string.ytm_upload_run_now_desc)) },
                onClick = {
                    ActionLog.tap(ActionId.YTMSYNC_UPLOAD_RUN_NOW)
                    when {
                        !isLoggedIn -> onToast(context.getString(R.string.ytm_upload_needs_login))
                        !uploadEnabled -> onToast(context.getString(R.string.ytm_upload_disabled_hint))
                        else -> {
                            // Explicit request only — an upload NEVER starts by itself on app launch.
                            iad1tya.echo.music.utils.YtmSyncWorker.enqueue(
                                context,
                                iad1tya.echo.music.utils.YtmSyncWorker.TYPE_UPLOAD_LIBRARY,
                            )
                            onToast(context.getString(R.string.ytm_upload_started))
                        }
                    }
                },
            ),
        ),
    )

    Spacer(Modifier.height(12.dp))

    UploadCategoryRow(stringResource(R.string.ytm_upload_cat_playlists), progress.playlists, AccountReadLists.PLAYLISTS in incompleteReads || progress.playlists.readCutShort)
    UploadCategoryRow(stringResource(R.string.ytm_upload_cat_artists), progress.artists, AccountReadLists.ARTISTS in incompleteReads || progress.artists.readCutShort)
    UploadCategoryRow(stringResource(R.string.ytm_upload_cat_liked_songs), progress.likedSongs, AccountReadLists.LIKED_SONGS in incompleteReads || progress.likedSongs.readCutShort)
    UploadCategoryRow(stringResource(R.string.ytm_upload_cat_liked_albums), progress.likedAlbums, AccountReadLists.LIKED_ALBUMS in incompleteReads || progress.likedAlbums.readCutShort)

    Spacer(Modifier.height(12.dp))

    // The completion notice he asked for explicitly, and its honest counterpart while work remains.
    // Nothing is claimed until the counts have actually been computed (`counted`) — an all-zero
    // default would otherwise flash "todo sincronizado" before a single row had been read.
    if (!progress.counted) {
        Text(
            text = stringResource(R.string.ytm_upload_in_progress),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
        )
    } else if (incompleteReads.isNotEmpty() || progress.anyReadCutShort) {
        // Row 841: never «todo sincronizado» while a list was read only in part.
        Text(
            text = stringResource(R.string.ytm_upload_incomplete_summary),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 6.dp),
        )
        if (progress.totalPending > 0) {
            Text(
                text = stringResource(R.string.ytm_upload_pending_summary, progress.totalPending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 2.dp),
            )
        }
    } else if (progress.everythingSynced) {
        Text(
            text = stringResource(R.string.ytm_upload_all_done),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 6.dp),
        )
        Text(
            text = stringResource(R.string.ytm_upload_all_done_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
        )
    } else {
        Text(
            text = stringResource(R.string.ytm_upload_pending_summary, progress.totalPending),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp),
        )
        Text(
            text = stringResource(R.string.ytm_upload_continues_background),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
        )
    }

    // Why a pass stopped early (offline, signed out, switched off) — never a silent no-op.
    progress.stoppedReason?.let { reason ->
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(start = 6.dp, top = 6.dp),
        )
    }

    Spacer(Modifier.height(8.dp))
    Text(
        text = if (progress.lastCompletedEpochMs > 0L) {
            stringResource(
                R.string.ytm_upload_last_completed,
                android.text.format.DateUtils.getRelativeTimeSpanString(
                    progress.lastCompletedEpochMs,
                    System.currentTimeMillis(),
                    android.text.format.DateUtils.MINUTE_IN_MILLIS,
                ).toString(),
            )
        } else {
            stringResource(R.string.ytm_upload_never_completed)
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp),
    )
    if (progress.requestsLastRun > 0) {
        Text(
            text = stringResource(R.string.ytm_upload_requests_last_run, progress.requestsLastRun),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, top = 2.dp),
        )
    }

    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.ytm_upload_only_followed_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 6.dp),
    )
}

/**
 * One "X de Y sincronizadas / faltan N / Sincronizando…" line, plus a progress bar. Row 841: when the account list was not
 * read to its end ([readIncomplete]) it says «Al menos N sincronizadas · lista incompleta» instead of an exact-looking count.
 */
@Composable
private fun UploadCategoryRow(label: String, state: UploadCategoryProgress, readIncomplete: Boolean) {
    val status = UploadCountDisplay.status(state.running, state.total, state.isComplete, readIncomplete)
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = when (status) {
                    UploadCategoryStatus.RUNNING -> stringResource(R.string.ytm_upload_in_progress)
                    UploadCategoryStatus.INCOMPLETE -> stringResource(R.string.ytm_upload_list_incomplete)
                    UploadCategoryStatus.NOTHING -> stringResource(R.string.ytm_upload_nothing_to_sync)
                    UploadCategoryStatus.DONE -> stringResource(R.string.ytm_upload_category_done)
                    UploadCategoryStatus.PENDING -> stringResource(R.string.ytm_upload_count_pending, state.pending)
                },
                style = MaterialTheme.typography.bodySmall,
                color = when (status) {
                    UploadCategoryStatus.DONE -> MaterialTheme.colorScheme.primary
                    UploadCategoryStatus.INCOMPLETE -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
        when (val line = UploadCountDisplay.line(state.synced, state.total, readIncomplete)) {
            is UploadCountLine.Exact -> {
                Text(
                    text = stringResource(R.string.ytm_upload_count_synced, line.synced, line.total),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { line.synced.toFloat() / line.total.toFloat() },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            is UploadCountLine.AtLeast -> Text(
                text = stringResource(R.string.ytm_upload_count_at_least, line.synced),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            UploadCountLine.Hidden -> Unit
        }
    }
}
