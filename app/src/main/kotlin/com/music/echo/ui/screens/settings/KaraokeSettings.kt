package iad1tya.echo.music.ui.screens.settings

import android.app.ActivityManager
import android.content.Context
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import iad1tya.echo.music.R
import iad1tya.echo.music.karaoke.KaraokeCache
import iad1tya.echo.music.karaoke.KaraokeModel
import iad1tya.echo.music.karaoke.KaraokeModelKey
import iad1tya.echo.music.karaoke.KaraokePower
import iad1tya.echo.music.karaoke.KaraokePowerKey
import iad1tya.echo.music.karaoke.KaraokeModelStore
import iad1tya.echo.music.karaoke.fitsMemory
import iad1tya.echo.music.ui.component.AuraAlertDialog
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.launch
import androidx.datastore.preferences.core.edit
import iad1tya.echo.music.utils.dataStore
import java.util.Locale

/**
 * Ajustes ▸ Reproductor ▸ Karaoke (owner 2026-12-02: «añádelos, los que el usuario elija, y advierte al usuario de sus
 * exigencias»). Each model says what it costs before anything is downloaded; picking one that is not on the phone asks
 * first, with the memory it needs against this phone's, then downloads and verifies it.
 */
@Composable
fun KaraokeSettingsSection() {
    val context = LocalContext.current
    var selectedKey by rememberPreference(KaraokeModelKey, defaultValue = "")
    var powerKey by rememberPreference(KaraokePowerKey, defaultValue = KaraokePower.MAX.key)
    var asking by remember { mutableStateOf<KaraokeModel?>(null) }
    val download by KaraokeModelStore.downloading.collectAsState()
    val downloading = download?.first
    val percent = download?.second ?: 0
    var refresh by remember { mutableStateOf(0) }
    val totalRamMb = remember { totalRamMb(context) }
    val failedText = stringResource(R.string.karaoke_download_failed)

    val items = buildList {
        add(
            Material3SettingsItem(
                icon = painterResource(R.drawable.lyrics),
                title = { Text(stringResource(R.string.karaoke_title)) },
                description = { Text(stringResource(R.string.karaoke_intro) + "\n\n" + stringResource(R.string.karaoke_requirements)) },
            ),
        )
        KaraokeModel.entries.forEach { model ->
            val ready = remember(refresh, downloading) { KaraokeModelStore.isReady(context, model) }
            val state = when {
                downloading == model -> stringResource(R.string.karaoke_model_downloading, percent)
                ready && selectedKey == model.key -> stringResource(R.string.karaoke_model_in_use)
                ready -> stringResource(R.string.karaoke_model_downloaded)
                else -> null
            }
            add(
                Material3SettingsItem(
                    icon = painterResource(if (selectedKey == model.key && ready) R.drawable.check else R.drawable.download),
                    title = { Text(modelName(model)) },
                    description = { Text(listOfNotNull(modelDescription(model), state).joinToString("\n")) },
                    onClick = {
                        ActionLog.tap(ActionId.KARAOKE_MODEL_PICK)
                        if (downloading != null) return@Material3SettingsItem
                        if (KaraokeModelStore.isReady(context, model)) selectedKey = model.key else asking = model
                    },
                ),
            )
        }
        // Owner 2026-12-02 («que aproveche todos los recursos», with a setting to choose): «Máxima» by default.
        val powerMax = KaraokePower.fromKey(powerKey) == KaraokePower.MAX
        val setPower = { on: Boolean ->
            ActionLog.tap(ActionId.KARAOKE_POWER)
            powerKey = if (on) KaraokePower.MAX.key else KaraokePower.SAVER.key
        }
        add(
            Material3SettingsItem(
                icon = painterResource(R.drawable.speed),
                title = { Text(stringResource(R.string.karaoke_power)) },
                description = { Text(stringResource(if (powerMax) R.string.karaoke_power_max_desc else R.string.karaoke_power_saver_desc)) },
                trailingContent = {
                    Switch(
                        checked = powerMax,
                        onCheckedChange = { setPower(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = androidx.compose.material3.MaterialTheme.colorScheme.primary,
                            checkedTrackColor = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer,
                            uncheckedThumbColor = androidx.compose.material3.MaterialTheme.colorScheme.outline,
                            uncheckedTrackColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                },
                onClick = { setPower(!powerMax) },
            ),
        )
        val used = remember(refresh, downloading) {
            KaraokeModel.entries.sumOf { m -> KaraokeModelStore.file(context, m).length() } + KaraokeCache.sizeBytes(context)
        }
        add(
            Material3SettingsItem(
                icon = painterResource(R.drawable.delete),
                title = { Text(stringResource(R.string.karaoke_clear)) },
                description = { Text(stringResource(R.string.karaoke_clear_desc, Formatter.formatShortFileSize(context, used))) },
                enabled = used > 0 && downloading == null,
                onClick = {
                    ActionLog.tap(ActionId.KARAOKE_CLEAR)
                    KaraokeModel.entries.forEach { KaraokeModelStore.delete(context, it) }
                    KaraokeCache.clear(context)
                    selectedKey = ""
                    refresh++
                },
            ),
        )
    }
    Material3SettingsGroup(title = stringResource(R.string.karaoke_title), items = items)

    asking?.let { model ->
        val gb = gigabytes(model.ramMb.toLong())
        AuraAlertDialog(
            onDismissRequest = { asking = null },
            title = { Text(stringResource(R.string.karaoke_download_title, modelName(model))) },
            text = {
                val body = stringResource(R.string.karaoke_download_body, (model.sizeBytes / 1_000_000L).toInt(), gb)
                val low = if (!model.fitsMemory(totalRamMb)) {
                    "\n\n" + stringResource(R.string.karaoke_download_low_ram, gigabytes(totalRamMb))
                } else ""
                Text(body + "\n\n" + stringResource(R.string.karaoke_requirements) + low)
            },
            confirmButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.KARAOKE_MODEL_DOWNLOAD)
                    asking = null
                    val app = context.applicationContext
                    KaraokeModelStore.startDownload(context, model) { ok ->
                        refresh++
                        if (ok) {
                            // Stored app-wide (the screen may be gone by now): the player picks the model up at once.
                            kotlinx.coroutines.MainScope().launch {
                                app.dataStore.edit { it[KaraokeModelKey] = model.key }
                            }
                        } else {
                            Toast.makeText(app, failedText, Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text(stringResource(R.string.karaoke_download)) }
            },
            dismissButton = {
                TextButton(onClick = { ActionLog.tap(ActionId.KARAOKE_MODEL_CANCEL); asking = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun modelName(model: KaraokeModel): String = stringResource(
    when (model) {
        KaraokeModel.LIGHT -> R.string.karaoke_model_light
        KaraokeModel.BALANCED -> R.string.karaoke_model_balanced
        KaraokeModel.BEST -> R.string.karaoke_model_best
    },
)

@Composable
private fun modelDescription(model: KaraokeModel): String = stringResource(
    when (model) {
        KaraokeModel.LIGHT -> R.string.karaoke_model_light_desc
        KaraokeModel.BALANCED -> R.string.karaoke_model_balanced_desc
        KaraokeModel.BEST -> R.string.karaoke_model_best_desc
    },
    (model.sizeBytes / 1_000_000L).toInt(),
    gigabytes(model.ramMb.toLong()),
)

private fun gigabytes(mb: Long): String = String.format(Locale.getDefault(), "%.1f", mb / 1024f)

private fun totalRamMb(context: Context): Long {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    return info.totalMem / (1024L * 1024L)
}
