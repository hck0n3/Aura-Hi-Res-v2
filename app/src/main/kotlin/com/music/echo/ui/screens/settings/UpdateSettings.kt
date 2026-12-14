package iad1tya.echo.music.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.content.Intent
import android.net.Uri
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.echomusic.component.UpdateInfoDialog
import iad1tya.echo.music.echomusic.updater.getAutoUpdateCheckSetting
import iad1tya.echo.music.echomusic.updater.saveAutoUpdateCheckSetting
import iad1tya.echo.music.echomusic.updater.getUpdateAvailableState
import iad1tya.echo.music.echomusic.updater.saveUpdateAvailableState
import iad1tya.echo.music.echomusic.updater.getUpdateNotificationsSetting
import iad1tya.echo.music.echomusic.updater.saveUpdateNotificationsSetting
import android.widget.Toast
import androidx.compose.ui.res.pluralStringResource
import iad1tya.echo.music.echomusic.updater.getDownloadedApkCount
import iad1tya.echo.music.echomusic.updater.clearDownloadedApksDetailed
import iad1tya.echo.music.echomusic.updater.getDownloadedApkBytes
import iad1tya.echo.music.ui.utils.formatFileSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import iad1tya.echo.music.echomusic.updater.getBetaUpdatesSetting
import iad1tya.echo.music.echomusic.updater.saveBetaUpdatesSetting
import iad1tya.echo.music.echomusic.updater.autoClearOldApks
import androidx.compose.material3.MaterialTheme
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog








@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var autoUpdateEnabled by remember { mutableStateOf(getAutoUpdateCheckSetting(context)) }
    var updateNotificationsEnabled by remember { mutableStateOf(getUpdateNotificationsSetting(context)) }
    var betaUpdatesEnabled by remember { mutableStateOf(getBetaUpdatesSetting(context)) }
    val isUpdateAvailable = getUpdateAvailableState(context) && autoUpdateEnabled
    var apkCount by remember { mutableStateOf(0) }
    var apkBytes by remember { mutableStateOf(0L) }
    var showInfoDialog by remember { mutableStateOf(false) }

    // Counting now includes the copies in the user's Downloads folder (a MediaStore query), so it is
    // done off the main thread rather than inline in composition.
    suspend fun refreshApkStats() {
        withContext(Dispatchers.IO) {
            apkCount = getDownloadedApkCount(context)
            apkBytes = getDownloadedApkBytes(context)
        }
    }

    // The copies in Downloads that another app owns need the system's own consent dialog to be deleted (API 30+); when it
    // comes back, count again so the screen shows what is really left.
    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        scope.launch { refreshApkStats() }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { autoClearOldApks(context) }
        refreshApkStats()
    }

    if (showInfoDialog) {
        UpdateInfoDialog(onDismiss = { showInfoDialog = false })
    }

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 16.dp),
    ) {
        Material3SettingsGroup(
            // Title omitted: TopAppBar already shows the same string. With New UI insets wrong, the
            // duplicate group title was painting under the bar as garbled white (owner screenshot).
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.update),
                    title = { Text(stringResource(R.string.system_update)) },
                    description = {
                        if (isUpdateAvailable) {
                            Text(
                                text = stringResource(R.string.update_available),
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            Text(stringResource(R.string.app_update_uptodate))
                        }
                    },
                    onClick = { ActionLog.tap(ActionId.SETUPD_SYSTEM_UPDATE); navController.navigate("update") }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.info),
                    title = {
                        Text(stringResource(R.string.version, BuildConfig.VERSION_NAME))
                    },
                    description = {
                        val arch = BuildConfig.ARCHITECTURE
                        val variant = if (BuildConfig.CAST_AVAILABLE) "GMS" else "FOSS"
                        Text("$arch - $variant · Ver cambios de esta versión")
                    },
                    onClick = { ActionLog.tap(ActionId.SETUPD_CHANGELOG); navController.navigate("settings/changelog") }
                ),
                
                Material3SettingsItem(
                    icon = painterResource(R.drawable.update),
                    title = { Text(stringResource(R.string.auto_update_check)) },
                    description = { Text(stringResource(R.string.auto_update_check_subtitle)) },
                    trailingContent = {
                        Switch(
                            checked = autoUpdateEnabled,
                            onCheckedChange = { enabled ->
                                autoUpdateEnabled = enabled
                                saveAutoUpdateCheckSetting(context, enabled)
                                if (!enabled) {
                                    saveUpdateAvailableState(context, false)
                                }
                            },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoUpdateEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = {
                        ActionLog.tap(ActionId.SETUPD_AUTO_CHECK)
                        autoUpdateEnabled = !autoUpdateEnabled
                        saveAutoUpdateCheckSetting(context, autoUpdateEnabled)
                        if (!autoUpdateEnabled) {
                            saveUpdateAvailableState(context, false)
                        }
                    }
                ),

                Material3SettingsItem(
                    icon = painterResource(R.drawable.notification),
                    title = { Text(stringResource(R.string.update_notifications)) },
                    description = { Text(stringResource(R.string.update_notifications_subtitle)) },
                    trailingContent = {
                        Switch(
                            checked = updateNotificationsEnabled,
                            onCheckedChange = { enabled ->
                                updateNotificationsEnabled = enabled
                                saveUpdateNotificationsSetting(context, enabled)
                            },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (updateNotificationsEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = {
                        ActionLog.tap(ActionId.SETUPD_NOTIFICATIONS)
                        updateNotificationsEnabled = !updateNotificationsEnabled
                        saveUpdateNotificationsSetting(context, updateNotificationsEnabled)
                    }
                ),
                // Beta channel (owner directive 2026-09-13): the preference existed but had no switch
                // and no reader. ON → the updater also offers prereleases (private betas).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.bug_report),
                    title = { Text("Recibir versiones beta") },
                    description = { Text("El actualizador también ofrece las betas privadas (pueden tener fallos)") },
                    trailingContent = {
                        Switch(
                            checked = betaUpdatesEnabled,
                            onCheckedChange = { enabled ->
                                betaUpdatesEnabled = enabled
                                saveBetaUpdatesSetting(context, enabled)
                            },
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (betaUpdatesEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = {
                        ActionLog.tap(ActionId.SETUPD_BETA)
                        betaUpdatesEnabled = !betaUpdatesEnabled
                        saveBetaUpdatesSetting(context, betaUpdatesEnabled)
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.delete),
                    title = { Text(stringResource(R.string.clear_downloaded_updates)) },
                    description = {
                        if (apkCount == 0) {
                            Text(
                                text = stringResource(R.string.clear_downloaded_updates_desc),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Text(
                                text = stringResource(
                                    R.string.update_files_found,
                                    pluralStringResource(R.plurals.n_apk_found, apkCount, apkCount),
                                    formatFileSize(apkBytes),
                                ),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    },
                    trailingContent = {
                        IconButton(
                            onClick = { ActionLog.tap(ActionId.SETUPD_BETA_INFO); showInfoDialog = true },
                            onLongClick = null
                        ) {
                            Icon(
                                painterResource(R.drawable.info),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    onClick = {
                        ActionLog.tap(ActionId.SETUPD_CLEAR_DOWNLOADS)
                        if (apkCount > 0) {
                            scope.launch {
                                val result = withContext(Dispatchers.IO) { clearDownloadedApksDetailed(context) }
                                refreshApkStats()
                                val consent = result.consent
                                if (consent != null) {
                                    // Files another app put in Downloads: the system asks the user, then we recount.
                                    Toast.makeText(context, context.getString(R.string.update_files_need_consent), Toast.LENGTH_LONG).show()
                                    consentLauncher.launch(IntentSenderRequest.Builder(consent).build())
                                } else {
                                    Toast.makeText(
                                        context,
                                        when {
                                            result.allDeleted -> context.getString(R.string.update_files_freed, formatFileSize(result.removedBytes))
                                            else -> context.getString(R.string.update_files_left_behind)
                                        },
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            }
                        }
                    }
                )







            )
        )
        
        Spacer(modifier = Modifier.height(16.dp))
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.update_settings_title)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.SETUPD_BACK); navController.navigateUp() },
                onLongClick = null
            ) {
                Icon(
                    painterResource(R.drawable.arrow_back),
                    contentDescription = null
                )
            }
        }
    )
}
