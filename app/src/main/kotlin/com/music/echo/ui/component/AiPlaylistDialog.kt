package iad1tya.echo.music.ui.component

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import iad1tya.echo.music.R
import iad1tya.echo.music.api.AiPlaylistService
import iad1tya.echo.music.constants.AiProviderKey
import iad1tya.echo.music.constants.DefaultOpenRouterModel
import iad1tya.echo.music.constants.OpenRouterApiKey
import iad1tya.echo.music.constants.OpenRouterBaseUrlKey
import iad1tya.echo.music.constants.OpenRouterModelKey
import iad1tya.echo.music.playlistimport.AiPlaylistGenerator
import iad1tya.echo.music.ui.newui.AuraChip
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.viewmodels.AiPlaylistUiState
import iad1tya.echo.music.viewmodels.AiPlaylistViewModel
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

/**
 * Dialog for the "Lista AI" feature: the user types an idea and picks how many songs; the AI builds
 * a track list which is resolved against the catalog into a new local playlist. Works without any
 * setup (Aura's built-in keyless AI); a user-configured provider/key (shared with lyric
 * translation) acts as an override.
 */
@Composable
fun AiPlaylistDialog(
    onDismiss: () -> Unit,
    onPlaylistCreated: (String) -> Unit,
    onOpenAiSettings: () -> Unit,
    viewModel: AiPlaylistViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()

    val provider by rememberPreference(AiProviderKey, "OpenRouter")
    val apiKey by rememberPreference(OpenRouterApiKey, "")
    val baseUrl by rememberPreference(
        OpenRouterBaseUrlKey,
        "https://openrouter.ai/api/v1/chat/completions",
    )
    val model by rememberPreference(OpenRouterModelKey, DefaultOpenRouterModel)

    var prompt by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableStateOf(20) }

    LaunchedEffect(state) {
        val current = state
        if (current is AiPlaylistUiState.Success) {
            val baseMsg = context.getString(
                R.string.ai_playlist_resolved_count,
                current.resolved,
                current.total,
            )
            // When the AI chain was unavailable we still built a playlist from search/radio — tell the
            // user honestly (subtle note) instead of ever showing "IA ocupada / no disponible".
            val msg = if (current.generatedWithoutAi) {
                baseMsg + "\n" + context.getString(R.string.ai_playlist_generated_without_ai)
            } else {
                baseMsg
            }
            Toast.makeText(
                context,
                msg,
                if (current.generatedWithoutAi) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
            ).show()
            val playlistId = current.playlistId
            viewModel.reset()
            onPlaylistCreated(playlistId)
        }
    }

    val busy = state is AiPlaylistUiState.Generating || state is AiPlaylistUiState.Resolving
    // OWNER REPORT (2026-09-04): "después de Generar, si toco la ventana flotante SE CIERRA y
    // eso es un error — no se tiene que cerrar a menos que yo la cierre". While the generation
    // runs the dialog is NOT closable by outside tap (dismissOnOutsideTap = !busy) and Cancel
    // becomes the explicit way out — enabled during busy with a REAL network cancellation
    // (viewModel.reset() cancels the OkHttp call in flight; the classic-window branch already
    // had this guard, the in-window glass branch ran a stale closure and died silently).
    val close = {
        if (!busy) {
            viewModel.reset()
            onDismiss()
        }
    }
    val cancel = {
        viewModel.reset()
        onDismiss()
    }

    DefaultDialog(
        onDismiss = close,
        dismissOnOutsideTap = !busy,
        icon = { Icon(painterResource(R.drawable.auto_awesome), contentDescription = null) },
        title = { Text(stringResource(R.string.ai_playlist_title)) },
        buttons = {
            TextButton(
                onClick = { ActionLog.tap(ActionId.AIPL_CANCEL); cancel() },
            ) {
                Text(stringResource(android.R.string.cancel))
            }
            TextButton(
                onClick = {
                    ActionLog.tap(ActionId.AIPL_GENERATE)
                    viewModel.generate(prompt.trim(), count, provider, apiKey, baseUrl, model)
                },
                enabled = !busy && prompt.isNotBlank(),
            ) {
                Text(stringResource(R.string.ai_playlist_generate))
            }
        },
    ) {
        OutlinedTextField(
            value = prompt,
            onValueChange = { prompt = it },
            label = { Text(stringResource(R.string.ai_playlist_prompt_hint)) },
            enabled = !busy,
            minLines = 2,
            maxLines = 4,
            colors = if (iad1tya.echo.music.ui.newui.rememberAuraPanelSkin().darkGround) {
                iad1tya.echo.music.ui.newui.auraFloatingTextFieldColors()
            } else {
                androidx.compose.material3.OutlinedTextFieldDefaults.colors()
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.ai_playlist_count_label),
            style = MaterialTheme.typography.labelLarge,
        )
        Spacer(Modifier.height(8.dp))
        // The Aura chip on the Aura (dark) ground; a light-themed dialog keeps Material's chip, whose colours read there.
        val darkGround = iad1tya.echo.music.ui.newui.rememberAuraPanelSkin().darkGround
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(10, 20, 30, 50).forEach { option ->
                if (darkGround) {
                    AuraChip(
                        text = option.toString(),
                        selected = count == option,
                        onClick = { ActionLog.tap(ActionId.AIPL_COUNT); count = option },
                        enabled = !busy,
                    )
                } else {
                    androidx.compose.material3.FilterChip(
                        selected = count == option,
                        onClick = { ActionLog.tap(ActionId.AIPL_COUNT); count = option },
                        label = { Text(option.toString()) },
                        enabled = !busy,
                    )
                }
            }
        }

        when (val current = state) {
            AiPlaylistUiState.Generating ->
                BusyRow(stringResource(R.string.ai_playlist_generating))

            is AiPlaylistUiState.Resolving ->
                BusyRow(
                    stringResource(
                        R.string.ai_playlist_resolving,
                        current.done,
                        current.total,
                    ),
                )

            is AiPlaylistUiState.Error -> {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = errorMessage(context, current.cause),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (showsSettingsAction(current.cause)) {
                    TextButton(onClick = { ActionLog.tap(ActionId.AIPL_OPEN_SETTINGS); onOpenAiSettings() }) {
                        Text(stringResource(R.string.ai_playlist_open_ai_settings))
                    }
                }
            }

            else -> {}
        }
    }
}

@Composable
private fun BusyRow(text: String) {
    Spacer(Modifier.height(16.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun showsSettingsAction(cause: Throwable): Boolean =
    // Unavailable still offers AI settings subtly: power users can set their own key as an override.
    cause is AiPlaylistService.AiServiceUnavailableException ||
        cause is AiPlaylistService.UnsupportedProviderException

private fun errorMessage(context: Context, cause: Throwable): String = when (cause) {
    is AiPlaylistService.AiServiceUnavailableException ->
        context.getString(R.string.ai_playlist_error_unavailable)

    is AiPlaylistService.UnsupportedProviderException ->
        context.getString(R.string.ai_playlist_error_unsupported_provider)

    is AiPlaylistGenerator.EmptyResultException ->
        context.getString(R.string.ai_playlist_error_no_tracks)

    else -> context.getString(R.string.ai_playlist_error_generic)
}
