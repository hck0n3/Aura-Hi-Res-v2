package iad1tya.echo.music.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import android.text.format.DateUtils
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.EnableLastFMScrobblingKey
import iad1tya.echo.music.constants.LastFMSessionKey
import iad1tya.echo.music.constants.LastFMUseNowPlaying
import iad1tya.echo.music.constants.LastFMUsernameKey
import iad1tya.echo.music.constants.ListenBrainzEnabledKey
import iad1tya.echo.music.constants.ListenBrainzTokenKey
import iad1tya.echo.music.constants.ScrobbleDelayPercentKey
import iad1tya.echo.music.constants.ScrobbleDelaySecondsKey
import iad1tya.echo.music.constants.ScrobbleMinSongDurationKey
import iad1tya.echo.music.constants.UseListenBrainzTasteKey
import iad1tya.echo.music.reco.ListenBrainzTasteSource
import iad1tya.echo.music.reco.ListenBrainzTasteWorker
import iad1tya.echo.music.ui.component.DefaultDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.InfoLabel
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.ui.component.TextFieldDialog
import iad1tya.echo.music.utils.makeTimeString
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.reportException
import iad1tya.echo.music.utils.lastfm.LastFM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LastFMSettingsScreen(
    navController: NavController
) {
    val coroutineScope = rememberCoroutineScope()

    var lastfmUsername by rememberPreference(LastFMUsernameKey, "")
    var lastfmSession by rememberPreference(LastFMSessionKey, "")

    val isLoggedIn =
        remember(lastfmSession) {
            lastfmSession != ""
        }

    val (useNowPlaying, onUseNowPlayingChange) = rememberPreference(
        key = LastFMUseNowPlaying,
        defaultValue = false
    )


    val (lastfmScrobbling, onlastfmScrobblingChange) = rememberPreference(
        key = EnableLastFMScrobblingKey,
        defaultValue = false
    )

    val (scrobbleDelayPercent, onScrobbleDelayPercentChange) = rememberPreference(
        ScrobbleDelayPercentKey,
        defaultValue = LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT
    )

    val (minTrackDuration, onMinTrackDurationChange) = rememberPreference(
        ScrobbleMinSongDurationKey,
        defaultValue = LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION
    )

    val (scrobbleDelaySeconds, onScrobbleDelaySecondsChange) = rememberPreference(
        ScrobbleDelaySecondsKey,
        defaultValue = LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS
    )

    // SEND PLAYBACK METRICS TO GOOGLE (SimpMusic sendBackToGoogle parity) — default ON since 2026-09-14
    // (owner directive: better recommendations); must match MusicService's own default.
    val (sendPlaybackMetrics, onSendPlaybackMetricsChange) = rememberPreference(
        iad1tya.echo.music.constants.SendPlaybackMetricsKey,
        defaultValue = true
    )

    // ListenBrainz (opt-in, network-only)
    val (listenBrainzEnabled, onListenBrainzEnabledChange) = rememberPreference(ListenBrainzEnabledKey, false)
    val (listenBrainzToken, onListenBrainzTokenChange) = rememberPreference(ListenBrainzTokenKey, "")
    // Data Saver force-disables ListenBrainz submissions in MusicService (the stored preference is kept
    // and resumes when Data Saver goes off), so the row has to say it is paused instead of implying that
    // scrobbles are still being sent.
    val (dataSaverEnabled) = rememberPreference(
        iad1tya.echo.music.constants.DataSaverEnabledKey,
        false,
    )
    var showListenBrainzTokenEditor by rememberSaveable { mutableStateOf(false) }
    // SECONDARY, opt-in taste import from ListenBrainz (top artists + loved recordings). Default OFF.
    val context = LocalContext.current
    val (useListenBrainzTaste, onUseListenBrainzTasteChange) = rememberPreference(UseListenBrainzTasteKey, false)
    // (fetchedAtMillis, artistCount); emits on its own when the worker writes a fresh cache.
    val listenBrainzTasteStatus by remember { ListenBrainzTasteSource.statusFlow(context) }
        .collectAsState(initial = 0L to 0)

    var showLoginDialog by rememberSaveable { mutableStateOf(false) }
    var isLoggingIn by rememberSaveable { mutableStateOf(false) }
    var loginError by rememberSaveable { mutableStateOf<String?>(null) }

    if (showLoginDialog) {
        var tempUsername by rememberSaveable { mutableStateOf("") }
        var tempPassword by rememberSaveable { mutableStateOf("") }

        iad1tya.echo.music.ui.component.AuraAlertDialog(
            properties = DialogProperties(usePlatformDefaultWidth = false),
            onDismissRequest = {
                if (!isLoggingIn) {
                    showLoginDialog = false
                    loginError = null
                }
            },
            title = { Text(stringResource(R.string.login)) },
            text = {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = tempUsername,
                        onValueChange = {
                            tempUsername = it
                            loginError = null
                        },
                        label = { Text(stringResource(R.string.username)) },
                        singleLine = true,
                        enabled = !isLoggingIn,
                    )
                    OutlinedTextField(
                        value = tempPassword,
                        onValueChange = {
                            tempPassword = it
                            loginError = null
                        },
                        label = { Text(stringResource(R.string.password)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        enabled = !isLoggingIn,
                    )

                    loginError?.let { error ->
                        Text(
                            text = error,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    if (isLoggingIn) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text(
                                text = stringResource(R.string.logging_in),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.LASTFM_LOGIN_CONFIRM)
                        if (tempUsername.isBlank() || tempPassword.isBlank()) {
                            loginError = "Please enter both username and password"
                            return@TextButton
                        }

                        isLoggingIn = true
                        loginError = null

                        coroutineScope.launch(Dispatchers.IO) {
                            try {
                                LastFM.getMobileSession(tempUsername, tempPassword)
                                    .onSuccess { auth ->
                                        lastfmUsername = auth.session.name
                                        lastfmSession = auth.session.key
                                        LastFM.sessionKey = auth.session.key

                                        coroutineScope.launch(Dispatchers.Main) {
                                            isLoggingIn = false
                                            showLoginDialog = false
                                            loginError = null
                                        }
                                    }
                                    .onFailure { exception ->
                                        coroutineScope.launch(Dispatchers.Main) {
                                            isLoggingIn = false
                                            loginError = when (exception) {
                                                is LastFM.LastFmException -> {
                                                    when (exception.code) {
                                                        4 -> "Invalid username or password"
                                                        6 -> "Invalid parameters"
                                                        9 -> "Invalid session key"
                                                        10 -> "Invalid API key"
                                                        13 -> "Invalid method signature"
                                                        14 -> "Unauthorized token"
                                                        15 -> "Service temporarily unavailable"
                                                        else -> "Login failed: ${exception.message}"
                                                    }
                                                }
                                                else -> "Network error. Please check your connection."
                                            }
                                        }
                                        reportException(exception)
                                    }
                            } catch (e: Exception) {
                                coroutineScope.launch(Dispatchers.Main) {
                                    isLoggingIn = false
                                    loginError = "Unexpected error occurred"
                                }
                                reportException(e)
                            }
                        }
                    },
                    enabled = !isLoggingIn
                ) {
                    Text(stringResource(R.string.login))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.LASTFM_LOGIN_CANCEL)
                        if (!isLoggingIn) {
                            showLoginDialog = false
                            loginError = null
                        }
                    },
                    enabled = !isLoggingIn
                ) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showListenBrainzTokenEditor) {
        TextFieldDialog(
            initialTextFieldValue = TextFieldValue(listenBrainzToken),
            onDone = { data ->
                onListenBrainzTokenChange(data.trim())
                showListenBrainzTokenEditor = false
                // A new token can be another account: refresh the taste cache now if the import is ON.
                if (useListenBrainzTaste) ListenBrainzTasteWorker.runNow(context)
            },
            onDismiss = { showListenBrainzTokenEditor = false },
            singleLine = true,
            maxLines = 1,
            isInputValid = { it.isNotEmpty() },
            extraContent = {
                InfoLabel(text = stringResource(R.string.listenbrainz_scrobbling_description))
            }
        )
    }

    Column(
        modifier = Modifier
            .windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                )
            )
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        Spacer(
            Modifier.windowInsetsPadding(
                LocalPlayerAwareWindowInsets.current.only(
                    WindowInsetsSides.Top
                )
            )
        )

        // Last.fm account
        Material3SettingsGroup(
            title = stringResource(R.string.account),
            items = listOf(
                Material3SettingsItem(
                    title = {
                        Text(
                            text = if (isLoggedIn) lastfmUsername else stringResource(R.string.not_logged_in),
                            modifier = Modifier.alpha(if (isLoggedIn) 1f else 0.5f),
                        )
                    },
                    trailingContent = {
                        if (isLoggedIn) {
                            iad1tya.echo.music.ui.component.AuraOutlinedButton(onClick = {
                                ActionLog.tap(ActionId.LASTFM_LOGOUT)
                                lastfmSession = ""
                                lastfmUsername = ""
                                // HALLAZGO-020 (FASE 22): also invalidate the session on Last.fm's
                                // servers; logout() clears the local key itself, best-effort offline.
                                coroutineScope.launch { LastFM.logout() }
                            }) {
                                Text(stringResource(R.string.action_logout))
                            }
                        } else {
                            iad1tya.echo.music.ui.component.AuraOutlinedButton(onClick = { ActionLog.tap(ActionId.LASTFM_LOGIN); showLoginDialog = true }) {
                                Text(stringResource(R.string.action_login))
                            }
                        }
                    },
                    icon = painterResource(R.drawable.ic_lastfm)
                ),
            )
        )

        Spacer(Modifier.height(8.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.options),
            items = listOf(
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.enable_scrobbling)) },
                    trailingContent = {
                        Switch(
                            checked = lastfmScrobbling,
                            onCheckedChange = onlastfmScrobblingChange,
                            enabled = isLoggedIn,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (lastfmScrobbling) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize),
                                )
                            }
                        )
                    },
                    enabled = isLoggedIn,
                    icon = painterResource(R.drawable.queue_music)
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.lastfm_now_playing)) },
                    trailingContent = {
                        Switch(
                            checked = useNowPlaying,
                            onCheckedChange = onUseNowPlayingChange,
                            enabled = isLoggedIn && lastfmScrobbling,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (useNowPlaying) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize),
                                )
                            }
                        )
                    },
                    enabled = isLoggedIn && lastfmScrobbling,
                    icon = painterResource(R.drawable.play)
                ),
                // SEND PLAYBACK METRICS TO GOOGLE (SimpMusic v2.0.0 sendBackToGoogle parity — lives
                // in Scrobbling because it is the same class of feature: telling a remote service
                // what was listened to). OFF by default, same as SimpMusic: enabling it is an
                // explicit privacy choice — it tells YouTube's servers what was played, exactly as
                // the official client does.
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.send_playback_metrics_title)) },
                    description = { Text(stringResource(R.string.send_playback_metrics_description)) },
                    icon = painterResource(R.drawable.stats),
                    trailingContent = {
                        Switch(
                            checked = sendPlaybackMetrics,
                            onCheckedChange = onSendPlaybackMetricsChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (sendPlaybackMetrics) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize),
                                )
                            }
                        )
                    },
                    onClick = { onSendPlaybackMetricsChange(!sendPlaybackMetrics) }
                )
                // "Send likes to Last.fm" toggle intentionally omitted for 0.6.92: LastFM.setLoveStatus()
                // has no call site yet, so the switch would do nothing (anti-placebo — don't ship a control
                // that lies). Re-add it here once it's wired to the like action.
            )
        )

        var showMinTrackDurationDialog by rememberSaveable { mutableStateOf(false) }

        if (showMinTrackDurationDialog) {
            var tempMinTrackDuration by remember { mutableIntStateOf(minTrackDuration) }

            DefaultDialog(
                onDismiss = {
                    tempMinTrackDuration = minTrackDuration
                    showMinTrackDurationDialog = false
                },
                buttons = {
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_MIN_DURATION_RESET)
                            tempMinTrackDuration = LastFM.DEFAULT_SCROBBLE_MIN_SONG_DURATION
                        }
                    ) {
                        Text(stringResource(R.string.reset))
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_MIN_DURATION_CANCEL)
                            tempMinTrackDuration = minTrackDuration
                            showMinTrackDurationDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_MIN_DURATION_CONFIRM)
                            onMinTrackDurationChange(tempMinTrackDuration)
                            showMinTrackDurationDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.scrobble_min_track_duration),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Text(
                        text = makeTimeString((tempMinTrackDuration * 1000).toLong()),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Slider(
                        value = tempMinTrackDuration.toFloat(),
                        onValueChange = { tempMinTrackDuration = it.toInt() },
                        valueRange = 10f..60f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        var showScrobbleDelayPercentDialog by rememberSaveable { mutableStateOf(false) }

        if (showScrobbleDelayPercentDialog) {
            var tempScrobbleDelayPercent by remember { mutableFloatStateOf(scrobbleDelayPercent) }

            DefaultDialog(
                onDismiss = {
                    tempScrobbleDelayPercent = scrobbleDelayPercent
                    showScrobbleDelayPercentDialog = false
                },
                buttons = {
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_DELAY_PERCENT_RESET)
                            tempScrobbleDelayPercent = LastFM.DEFAULT_SCROBBLE_DELAY_PERCENT
                        }
                    ) {
                        Text(stringResource(R.string.reset))
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_DELAY_PERCENT_CANCEL)
                            tempScrobbleDelayPercent = scrobbleDelayPercent
                            showScrobbleDelayPercentDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_DELAY_PERCENT_CONFIRM)
                            onScrobbleDelayPercentChange(tempScrobbleDelayPercent)
                            showScrobbleDelayPercentDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.scrobble_delay_percent),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Text(
                        text = stringResource(R.string.sensitivity_percentage, (tempScrobbleDelayPercent * 100).roundToInt()),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Slider(
                        value = tempScrobbleDelayPercent,
                        onValueChange = { tempScrobbleDelayPercent = it },
                        valueRange = 0.3f..0.95f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        var showScrobbleDelaySecondsDialog by rememberSaveable { mutableStateOf(false) }

        if (showScrobbleDelaySecondsDialog) {
            var tempScrobbleDelaySeconds by remember { mutableIntStateOf(scrobbleDelaySeconds) }

            DefaultDialog(
                onDismiss = {
                    tempScrobbleDelaySeconds = scrobbleDelaySeconds
                    showScrobbleDelaySecondsDialog = false
                },
                buttons = {
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_DELAY_SECONDS_RESET)
                            tempScrobbleDelaySeconds = LastFM.DEFAULT_SCROBBLE_DELAY_SECONDS
                        }
                    ) {
                        Text(stringResource(R.string.reset))
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_DELAY_SECONDS_CANCEL)
                            tempScrobbleDelaySeconds = scrobbleDelaySeconds
                            showScrobbleDelaySecondsDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                    TextButton(
                        onClick = {
                            ActionLog.tap(ActionId.LASTFM_DELAY_SECONDS_CONFIRM)
                            onScrobbleDelaySecondsChange(tempScrobbleDelaySeconds)
                            showScrobbleDelaySecondsDialog = false
                        }
                    ) {
                        Text(stringResource(android.R.string.ok))
                    }
                }
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.scrobble_delay_minutes),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Text(
                        text = makeTimeString((tempScrobbleDelaySeconds * 1000).toLong()),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )

                    Slider(
                        value = tempScrobbleDelaySeconds.toFloat(),
                        onValueChange = { tempScrobbleDelaySeconds = it.toInt() },
                        valueRange = 30f..360f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.scrobbling_configuration),
            items = listOf(
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.scrobble_min_track_duration)) },
                    description = { Text(makeTimeString((minTrackDuration * 1000).toLong())) },
                    onClick = { ActionLog.tap(ActionId.LASTFM_MIN_DURATION); showMinTrackDurationDialog = true },
                    icon = painterResource(R.drawable.timer)
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.scrobble_delay_percent)) },
                    description = { Text(stringResource(R.string.sensitivity_percentage, (scrobbleDelayPercent * 100).roundToInt())) },
                    onClick = { ActionLog.tap(ActionId.LASTFM_DELAY_PERCENT); showScrobbleDelayPercentDialog = true },
                    icon = painterResource(R.drawable.timer)
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.scrobble_delay_minutes)) },
                    description = { Text(makeTimeString((scrobbleDelaySeconds * 1000).toLong())) },
                    onClick = { ActionLog.tap(ActionId.LASTFM_DELAY_SECONDS); showScrobbleDelaySecondsDialog = true },
                    icon = painterResource(R.drawable.timer)
                ),
            )
        )

        Spacer(Modifier.height(8.dp))

        // ListenBrainz section
        Material3SettingsGroup(
            title = stringResource(R.string.listenbrainz_scrobbling),
            items = listOf(
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.listenbrainz_scrobbling)) },
                    description = {
                        Text(
                            if (listenBrainzEnabled && dataSaverEnabled) {
                                "Pausado por Ahorro de datos — no se envían scrobbles mientras esté activo"
                            } else {
                                stringResource(R.string.listenbrainz_scrobbling_description)
                            }
                        )
                    },
                    trailingContent = {
                        Switch(
                            checked = listenBrainzEnabled,
                            onCheckedChange = onListenBrainzEnabledChange,
                            enabled = listenBrainzToken.isNotBlank(),
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (listenBrainzEnabled) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize),
                                )
                            }
                        )
                    },
                    enabled = listenBrainzToken.isNotBlank(),
                    icon = painterResource(R.drawable.ic_listenbrainz)
                ),
                Material3SettingsItem(
                    title = {
                        Text(
                            if (listenBrainzToken.isBlank()) {
                                stringResource(R.string.set_listenbrainz_token)
                            } else {
                                stringResource(R.string.listenbrainz_token_set)
                            }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.LASTFM_LISTENBRAINZ_TOKEN); showListenBrainzTokenEditor = true },
                    icon = painterResource(R.drawable.edit)
                ),
                Material3SettingsItem(
                    title = { Text(stringResource(R.string.listenbrainz_taste)) },
                    description = {
                        if (useListenBrainzTaste) {
                            val (syncedAt, artistCount) = listenBrainzTasteStatus
                            Text(
                                if (syncedAt <= 0L) {
                                    stringResource(R.string.listenbrainz_taste_not_synced)
                                } else {
                                    stringResource(
                                        R.string.listenbrainz_taste_synced,
                                        DateUtils.getRelativeTimeSpanString(
                                            syncedAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
                                        ).toString(),
                                        artistCount,
                                    )
                                }
                            )
                        } else {
                            Text(stringResource(R.string.listenbrainz_taste_description))
                        }
                    },
                    trailingContent = {
                        Switch(
                            checked = useListenBrainzTaste,
                            onCheckedChange = { checked ->
                                onUseListenBrainzTasteChange(checked)
                                if (checked) {
                                    // Queue the runs only once ON is stored, or the first run could read it still OFF.
                                    coroutineScope.launch(Dispatchers.IO) {
                                        ListenBrainzTasteSource.enable(context)
                                        ListenBrainzTasteWorker.schedule(context)
                                        ListenBrainzTasteWorker.runNow(context)
                                    }
                                } else {
                                    ListenBrainzTasteWorker.cancel(context)
                                    coroutineScope.launch(Dispatchers.IO) { ListenBrainzTasteSource.disableAndClear(context) }
                                }
                            },
                            enabled = listenBrainzToken.isNotBlank(),
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (useListenBrainzTaste) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize),
                                )
                            }
                        )
                    },
                    enabled = listenBrainzToken.isNotBlank(),
                    icon = painterResource(R.drawable.queue_music)
                )
            )
        )

        Spacer(Modifier.height(24.dp))
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.lastfm_integration)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.LASTFM_BACK); navController.navigateUp() },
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
