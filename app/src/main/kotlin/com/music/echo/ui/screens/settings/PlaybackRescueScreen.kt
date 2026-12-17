@file:OptIn(ExperimentalMaterial3Api::class)

package iad1tya.echo.music.ui.screens.settings

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.playback.PlaybackRescue
import iad1tya.echo.music.playback.PlaybackRescueRunner
import iad1tya.echo.music.ui.component.AuraSettingsDialPlate
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.auraSettingsBarPlate
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround
import iad1tya.echo.music.ui.newui.rememberAuraPanelSkin
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.SupportContact

/**
 * Ajustes ▸ «¿La música dejó de sonar?» (owner 2026-12-17, «botón de pánico»), also the first row of the avatar menu. One
 * button runs every repair the app has ([PlaybackRescueRunner]), the steps are listed as they finish, and the result says in
 * plain words what to do next. Nothing runs until the button is tapped, and nothing here polls or ticks (AGENTS.md rule 7).
 */
@Composable
fun PlaybackRescueScreen(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current
    val skin = rememberAuraPanelSkin()
    val deepSettings = skin.darkGround && auraOnSettingsDeepGround()
    val ground = if (deepSettings) Color.Transparent else if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.surface
    val ink = skin.ink
    val service = LocalPlayerConnection.current?.service
    val state by PlaybackRescueRunner.state.collectAsState()
    val outcome = state.outcome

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
                        text = stringResource(R.string.playback_rescue_title),
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = { ActionLog.tap(ActionId.RESCUE_BACK); navController.navigateUp() },
                        onLongClick = null,
                    ) {
                        Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
                    }
                },
                colors = TopAppBarDefaults.largeTopAppBarColors(
                    containerColor = ground,
                    scrolledContainerColor = if (skin.darkGround)
                        AuraPalette.GroundRaised
                    else
                        MaterialTheme.colorScheme.surfaceContainer,
                    titleContentColor = skin.ink,
                    navigationIconContentColor = skin.ink,
                ),
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal))
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
                .padding(horizontal = 16.dp),
        ) {
            AuraSettingsDialPlate {
                Text(
                    text = stringResource(R.string.playback_rescue_intro),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ink.copy(alpha = 0.85f),
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    enabled = !state.running,
                    onClick = {
                        ActionLog.tap(ActionId.RESCUE_RUN)
                        if (!PlaybackRescueRunner.start(context, service)) {
                            val seconds = ((PlaybackRescueRunner.cooldownLeftMs() + 999L) / 1000L).toInt()
                            Toast.makeText(
                                context,
                                context.getString(R.string.playback_rescue_wait, seconds),
                                Toast.LENGTH_LONG,
                            ).show()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(if (state.running) R.string.playback_rescue_running else R.string.playback_rescue_run))
                }
            }

            if (state.running || outcome != null) {
                Spacer(Modifier.height(16.dp))
                AuraSettingsDialPlate(title = stringResource(R.string.playback_rescue_steps)) {
                    PlaybackRescue.Step.entries.forEach { step ->
                        RescueStepRow(
                            label = stringResource(rescueStepLabel(step)),
                            state = state.steps[step] ?: PlaybackRescue.StepState.PENDING,
                            ink = ink,
                            accent = skin.accent,
                        )
                    }
                }
            }

            if (outcome != null) {
                Spacer(Modifier.height(16.dp))
                AuraSettingsDialPlate {
                    Text(
                        text = stringResource(rescueOutcomeTitle(outcome)),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = ink,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(rescueOutcomeBody(outcome)),
                        style = MaterialTheme.typography.bodyMedium,
                        color = ink.copy(alpha = 0.85f),
                    )
                    if (state.reloaded) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.playback_rescue_reloaded),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ink.copy(alpha = 0.85f),
                        )
                    }
                    if (state.proxyHint) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = stringResource(R.string.playback_rescue_proxy_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = ink.copy(alpha = 0.85f),
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    when (outcome) {
                        PlaybackRescue.Outcome.SESSION_EXPIRED -> Button(
                            onClick = { ActionLog.tap(ActionId.RESCUE_OPEN_ACCOUNTS); navController.navigate("settings/accounts") },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.playback_rescue_open_accounts)) }
                        PlaybackRescue.Outcome.UPDATE_AVAILABLE -> Button(
                            onClick = { ActionLog.tap(ActionId.RESCUE_OPEN_UPDATE); navController.navigate("settings/update") },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.playback_rescue_open_update)) }
                        PlaybackRescue.Outcome.OFFLINE_MODE_ON -> Button(
                            onClick = { ActionLog.tap(ActionId.RESCUE_OPEN_CONTENT); navController.navigate("settings/content") },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.playback_rescue_open_content)) }
                        else -> Unit
                    }
                    if (state.proxyHint) {
                        TextButton(
                            onClick = { ActionLog.tap(ActionId.RESCUE_OPEN_CONTENT); navController.navigate("settings/content") },
                        ) { Text(stringResource(R.string.playback_rescue_open_content)) }
                    }
                    if (outcome != PlaybackRescue.Outcome.FIXED) {
                        val mailBody = stringResource(R.string.playback_rescue_mail_body)
                        TextButton(
                            onClick = {
                                ActionLog.tap(ActionId.RESCUE_EMAIL)
                                val ok = SupportContact.openFeedback(
                                    context = context,
                                    kind = SupportContact.Kind.BUG,
                                    userMessage = "$mailBody\n[rescue: ${outcome.name}]",
                                    attachLogs = true,
                                )
                                if (!ok) {
                                    Toast.makeText(
                                        context,
                                        context.getString(R.string.feedback_no_mail_app),
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                        ) { Text(stringResource(R.string.playback_rescue_email)) }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun RescueStepRow(label: String, state: PlaybackRescue.StepState, ink: Color, accent: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        val stateText = stringResource(
            when (state) {
                PlaybackRescue.StepState.PENDING -> R.string.playback_rescue_state_pending
                PlaybackRescue.StepState.RUNNING -> R.string.playback_rescue_state_running
                PlaybackRescue.StepState.DONE -> R.string.playback_rescue_state_done
                PlaybackRescue.StepState.SKIPPED -> R.string.playback_rescue_state_skipped
                PlaybackRescue.StepState.FAILED -> R.string.playback_rescue_state_failed
            },
        )
        if (state == PlaybackRescue.StepState.RUNNING) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = accent, strokeWidth = 2.dp)
        } else {
            Icon(
                painter = painterResource(
                    when (state) {
                        PlaybackRescue.StepState.DONE -> R.drawable.check
                        PlaybackRescue.StepState.FAILED -> R.drawable.error
                        else -> R.drawable.remove
                    },
                ),
                contentDescription = null,
                tint = when (state) {
                    PlaybackRescue.StepState.DONE -> Color(0xFF4CAF50)
                    PlaybackRescue.StepState.FAILED -> Color(0xFFF44336)
                    else -> ink.copy(alpha = 0.5f)
                },
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge, color = ink)
            Text(text = stateText, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.7f))
        }
    }
}

@StringRes
private fun rescueStepLabel(step: PlaybackRescue.Step): Int = when (step) {
    PlaybackRescue.Step.CONNECTION -> R.string.playback_rescue_step_connection
    PlaybackRescue.Step.LIVE_FIX -> R.string.playback_rescue_step_live_fix
    PlaybackRescue.Step.DECODER -> R.string.playback_rescue_step_decoder
    PlaybackRescue.Step.SESSION -> R.string.playback_rescue_step_session
    PlaybackRescue.Step.LINKS -> R.string.playback_rescue_step_links
    PlaybackRescue.Step.TEST_SONG -> R.string.playback_rescue_step_test
    PlaybackRescue.Step.RELOAD -> R.string.playback_rescue_step_reload
    PlaybackRescue.Step.UPDATE -> R.string.playback_rescue_step_update
}

@StringRes
private fun rescueOutcomeTitle(outcome: PlaybackRescue.Outcome): Int = when (outcome) {
    PlaybackRescue.Outcome.FIXED -> R.string.playback_rescue_fixed_title
    PlaybackRescue.Outcome.NO_INTERNET -> R.string.playback_rescue_no_internet_title
    PlaybackRescue.Outcome.OFFLINE_MODE_ON -> R.string.playback_rescue_offline_title
    PlaybackRescue.Outcome.SESSION_EXPIRED -> R.string.playback_rescue_session_title
    PlaybackRescue.Outcome.WEBVIEW_NEEDS_RESTART -> R.string.playback_rescue_restart_title
    PlaybackRescue.Outcome.UPDATE_AVAILABLE -> R.string.playback_rescue_update_title
    PlaybackRescue.Outcome.WAIT_FOR_FIX -> R.string.playback_rescue_wait_fix_title
}

@StringRes
private fun rescueOutcomeBody(outcome: PlaybackRescue.Outcome): Int = when (outcome) {
    PlaybackRescue.Outcome.FIXED -> R.string.playback_rescue_fixed_body
    PlaybackRescue.Outcome.NO_INTERNET -> R.string.playback_rescue_no_internet_body
    PlaybackRescue.Outcome.OFFLINE_MODE_ON -> R.string.playback_rescue_offline_body
    PlaybackRescue.Outcome.SESSION_EXPIRED -> R.string.playback_rescue_session_body
    PlaybackRescue.Outcome.WEBVIEW_NEEDS_RESTART -> R.string.playback_rescue_restart_body
    PlaybackRescue.Outcome.UPDATE_AVAILABLE -> R.string.playback_rescue_update_body
    PlaybackRescue.Outcome.WAIT_FOR_FIX -> R.string.playback_rescue_wait_fix_body
}
