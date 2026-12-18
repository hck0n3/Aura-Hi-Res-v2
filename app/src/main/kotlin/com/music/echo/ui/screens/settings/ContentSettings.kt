

package iad1tya.echo.music.ui.screens.settings

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavController
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AppLanguageKey
import iad1tya.echo.music.constants.ContentCountryKey
import iad1tya.echo.music.constants.ContentLanguageKey
import iad1tya.echo.music.constants.SuggestionRegionKey
import iad1tya.echo.music.constants.SuggestionRegionSlugToName
import iad1tya.echo.music.ui.screens.search.suggestions.SuggestionRegionSheet
import iad1tya.echo.music.constants.CountryCodeToName
import iad1tya.echo.music.constants.EnableBetterLyricsKey
import iad1tya.echo.music.constants.EnableKugouKey
import iad1tya.echo.music.constants.EnableLrcLibKey
import iad1tya.echo.music.constants.EnableSimpMusicKey
import iad1tya.echo.music.constants.EnableYouLyPlusKey
import iad1tya.echo.music.constants.EnablePaxsenixKey
import iad1tya.echo.music.constants.UnisonLyricsEnabledKey
import iad1tya.echo.music.constants.EnableLimusicKey
import iad1tya.echo.music.constants.EnableLrcRedKey
import iad1tya.echo.music.constants.EnableNeteaseKey
import iad1tya.echo.music.constants.EnableQQMusicKey
import iad1tya.echo.music.constants.EnableYouTubeSubtitleLyricsKey
import iad1tya.echo.music.constants.HideVideoSongsKey
import iad1tya.echo.music.constants.HideYoutubeShortsKey
import iad1tya.echo.music.constants.LocalArtistNameExceptionsKey
import iad1tya.echo.music.constants.LocalArtistSeparatorsKey
import iad1tya.echo.music.localmedia.BuiltInArtistNameExceptions
import iad1tya.echo.music.localmedia.LocalArtistSeparator
import iad1tya.echo.music.localmedia.LocalArtistSplitRules
import iad1tya.echo.music.constants.LanguageCodeToName
import iad1tya.echo.music.constants.LyricsProviderOrderKey
import iad1tya.echo.music.constants.ProxyEnabledKey
import iad1tya.echo.music.constants.ProxyPasswordKey
import iad1tya.echo.music.constants.ProxyTypeKey
import iad1tya.echo.music.constants.ProxyUrlKey
import iad1tya.echo.music.constants.ProxyUsernameKey
import iad1tya.echo.music.constants.QuickPicks
import iad1tya.echo.music.constants.QuickPicksKey
import iad1tya.echo.music.constants.RandomizeHomeOrderKey
import iad1tya.echo.music.constants.SYSTEM_DEFAULT
import iad1tya.echo.music.constants.ShowArtistDescriptionKey
import iad1tya.echo.music.constants.ShowArtistSubscriberCountKey
import iad1tya.echo.music.constants.ShowMonthlyListenersKey
import iad1tya.echo.music.constants.ShowArtistVideoKey
import iad1tya.echo.music.constants.ShowArtistBackgroundVideoKey
import iad1tya.echo.music.constants.ShowSpeedDialKey
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.ui.component.EnumDialog
import iad1tya.echo.music.ui.component.IconButton
import iad1tya.echo.music.ui.component.Material3SettingsGroup
import iad1tya.echo.music.ui.component.Material3SettingsItem
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import androidx.compose.ui.text.font.FontWeight
import racra.compose.smooth_corner_rect_library.AbsoluteSmoothCornerShape
import com.music.innertube.models.IpVersion
import iad1tya.echo.music.constants.IpVersionKey

import iad1tya.echo.music.lyrics.LyricsProviderRegistry
import iad1tya.echo.music.ui.component.DraggableLyricsProviderItem
import iad1tya.echo.music.ui.component.DraggableLyricsProviderList
import androidx.compose.runtime.mutableStateListOf
import iad1tya.echo.music.utils.PlaybackLogManager
import iad1tya.echo.music.ui.component.PlaybackLogsDialog
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import iad1tya.echo.music.playback.LocalNetworkAccess
import timber.log.Timber
import iad1tya.echo.music.utils.dataStore
import java.net.Proxy
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContentSettings(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    val context = LocalContext.current

    
    val (appLanguage, onAppLanguageChange) = rememberPreference(key = AppLanguageKey, defaultValue = SYSTEM_DEFAULT)

    val (contentLanguage, onContentLanguageChange) = rememberPreference(key = ContentLanguageKey, defaultValue = "system")
    val (contentCountry, onContentCountryChange) = rememberPreference(key = ContentCountryKey, defaultValue = "system")
    val (suggestionRegion, onSuggestionRegionChange) = rememberPreference(key = SuggestionRegionKey, defaultValue = "system")
    val (hideVideoSongs, onHideVideoSongsChange) = rememberPreference(key = HideVideoSongsKey, defaultValue = false)

    val (hideYoutubeShorts, onHideYoutubeShortsChange) = rememberPreference(key = HideYoutubeShortsKey, defaultValue = false)
    val (showArtistDescription, onShowArtistDescriptionChange) = rememberPreference(key = ShowArtistDescriptionKey, defaultValue = true)
    val (showArtistSubscriberCount, onShowArtistSubscriberCountChange) = rememberPreference(key = ShowArtistSubscriberCountKey, defaultValue = true)
    val (showMonthlyListeners, onShowMonthlyListenersChange) = rememberPreference(key = ShowMonthlyListenersKey, defaultValue = true)
    val (showArtistVideo, onShowArtistVideoChange) = rememberPreference(key = ShowArtistVideoKey, defaultValue = true)
    val (showArtistBackgroundVideo, onShowArtistBackgroundVideoChange) = rememberPreference(key = ShowArtistBackgroundVideoKey, defaultValue = true)
    val (proxyEnabled, onProxyEnabledChange) = rememberPreference(key = ProxyEnabledKey, defaultValue = false)
    // Row 880: what splits a local file's artist tag into several artists, and the names never split.
    val (artistSeparatorKeys, onArtistSeparatorKeysChange) =
        rememberPreference(key = LocalArtistSeparatorsKey, defaultValue = LocalArtistSplitRules.DefaultSeparatorKeys)
    val (artistNameExceptions, onArtistNameExceptionsChange) =
        rememberPreference(key = LocalArtistNameExceptionsKey, defaultValue = emptySet<String>())
    var showArtistSeparatorsDialog by rememberSaveable { mutableStateOf(false) }
    var showArtistExceptionsDialog by rememberSaveable { mutableStateOf(false) }
    val (proxyType, onProxyTypeChange) = rememberEnumPreference(key = ProxyTypeKey, defaultValue = Proxy.Type.HTTP)
    val (proxyUrl, onProxyUrlChange) = rememberPreference(key = ProxyUrlKey, defaultValue = "host:port")
    val (proxyUsername, onProxyUsernameChange) = rememberPreference(key = ProxyUsernameKey, defaultValue = "username")
    val (proxyPassword, onProxyPasswordChange) = rememberPreference(key = ProxyPasswordKey, defaultValue = "password")
    // Registry row 864: on Android 17 a proxy on the LAN needs local network access («Dispositivos cercanos»), or every
    // request through it fails. Asked when such a proxy is saved or switched on; the setting is kept whatever the answer.
    val localNetworkLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Timber.i("PROXY_LOCAL_NETWORK granted=%b", granted)
    }
    val proxyPermissionScope = rememberCoroutineScope()
    val askLocalNetworkForProxy: (String) -> Unit = { hostPort ->
        proxyPermissionScope.launch {
            if (withContext(Dispatchers.IO) { LocalNetworkAccess.proxyNeedsPermission(context, hostPort) }) {
                // launch() throws once this screen has left composition; saving must not depend on it.
                runCatching { localNetworkLauncher.launch(LocalNetworkAccess.PERMISSION) }
            }
        }
    }
    // Registry row 864: a LAN proxy saved before the update, or a denied request, would fail silently. Re-checked when
    // the proxy changes and when this screen resumes (back from the system settings page); nothing polled.
    var proxyLanRecheck by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) proxyLanRecheck++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val proxyNeedsLocalNetwork by produceState(false, proxyEnabled, proxyUrl, proxyLanRecheck) {
        value = proxyEnabled && withContext(Dispatchers.IO) { LocalNetworkAccess.proxyNeedsPermission(context, proxyUrl) }
    }
    val activity = remember(context) {
        generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
    }
    var lanRationaleBeforeAsk by remember { mutableStateOf(false) }
    val proxyLanTapLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val rationaleNow = activity != null &&
            ActivityCompat.shouldShowRequestPermissionRationale(activity, LocalNetworkAccess.PERMISSION)
        // No rationale before or after a denial: the system did not show the dialog, so open the app's settings page.
        if (!granted && !lanRationaleBeforeAsk && !rationaleNow) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
                )
            }
        }
        proxyLanRecheck++
    }
    val (enableKugou, onEnableKugouChange) = rememberPreference(key = EnableKugouKey, defaultValue = true)
    val (enableLrclib, onEnableLrclibChange) = rememberPreference(key = EnableLrcLibKey, defaultValue = true)
    val (enableBetterLyrics, onEnableBetterLyricsChange) = rememberPreference(key = EnableBetterLyricsKey, defaultValue = true)
    val (enableSimpMusic, onEnableSimpMusicChange) = rememberPreference(key = EnableSimpMusicKey, defaultValue = true)
    val (enableYouLyPlus, onEnableYouLyPlusChange) = rememberPreference(key = EnableYouLyPlusKey, defaultValue = true)
    val (enablePaxsenix, onEnablePaxsenixChange) = rememberPreference(key = EnablePaxsenixKey, defaultValue = true)
    val (enableUnison, onEnableUnisonChange) = rememberPreference(key = UnisonLyricsEnabledKey, defaultValue = true)
    val (enableLimusic, onEnableLimusicChange) = rememberPreference(key = EnableLimusicKey, defaultValue = true)
    val (enableNetease, onEnableNeteaseChange) = rememberPreference(key = EnableNeteaseKey, defaultValue = true)
    val (enableQQMusic, onEnableQQMusicChange) = rememberPreference(key = EnableQQMusicKey, defaultValue = true)
    val (enableLrcRed, onEnableLrcRedChange) = rememberPreference(key = EnableLrcRedKey, defaultValue = true)
    val (enableYouTubeSubtitle, onEnableYouTubeSubtitleChange) = rememberPreference(key = EnableYouTubeSubtitleLyricsKey, defaultValue = false)
    // SPOTIFY LYRICS (SimpMusic parity): opt-in, default OFF, login-gated.
    val (enableSpotifyLyrics, onEnableSpotifyLyricsChange) = rememberPreference(
        key = iad1tya.echo.music.constants.EnableSpotifyLyricsKey,
        defaultValue = false,
    )
    // Live sp_dc session flag — the row stays dead (and the provider disabled) until the user logs
    // into Spotify from Ajustes▸Cuenta▸Importar de Spotify.
    val spotifySession by remember {
        context.dataStore.data
            .map { it[iad1tya.echo.music.constants.SpotifySpDcKey].orEmpty().isNotBlank() }
    }.collectAsState(initial = false)
    val (lyricsProviderOrder, onLyricsProviderOrderChange) = rememberPreference(
        key = LyricsProviderOrderKey,
        defaultValue = "",
    )
    val (lengthTop, onLengthTopChange) = rememberPreference(key = TopSize, defaultValue = "50")
    val (quickPicks, onQuickPicksChange) = rememberEnumPreference(key = QuickPicksKey, defaultValue = QuickPicks.QUICK_PICKS)
    // OFF by default (owner's call). Keep in sync with HomeScreen's default for the same key.
    val (showSpeedDial, onShowSpeedDialChange) = rememberPreference(key = ShowSpeedDialKey, defaultValue = true)
    val (shareUseSongLink, onShareUseSongLinkChange) = rememberPreference(key = iad1tya.echo.music.constants.ShareUseSongLinkKey, defaultValue = true)
    val (randomizeHomeOrder, onRandomizeHomeOrderChange) = rememberPreference(
        RandomizeHomeOrderKey,
        defaultValue = false
    )
    val (tasteOnlyHome, onTasteOnlyHomeChange) = rememberPreference(
        iad1tya.echo.music.constants.HomeTasteOnlyKey,
        defaultValue = true
    )
    val (homeHybrid, onHomeHybridChange) = rememberPreference(
        iad1tya.echo.music.constants.HomeHybridKey,
        defaultValue = iad1tya.echo.music.constants.HomeHybridDefault
    )
    val homeMode = iad1tya.echo.music.ui.newui.AuraHomeMode.of(tasteOnlyHome, homeHybrid)
    var showHomeModeDialog by rememberSaveable { mutableStateOf(false) }
    val (homeRichLayout, onHomeRichLayoutChange) = rememberPreference(
        iad1tya.echo.music.constants.HomeRichLayoutKey,
        defaultValue = true
    )
    val (keepGenreLane, onKeepGenreLaneChange) = rememberPreference(
        iad1tya.echo.music.constants.KeepGenreLaneKey,
        defaultValue = true
    )
    // «Descubrimiento semanal», default ON (WeeklyDiscoveryWorker reads it as `!= false`).
    val (weeklyDiscovery, onWeeklyDiscoveryChange) = rememberPreference(
        iad1tya.echo.music.constants.WeeklyDiscoveryKey,
        defaultValue = true
    )
    val weeklyScope = rememberCoroutineScope()
    // Off also takes the list out of the Library (not only the Inicio shelf); on brings it back and builds it if stale.
    val onWeeklyToggle: (Boolean) -> Unit = { checked ->
        onWeeklyDiscoveryChange(checked)
        val app = context.applicationContext
        weeklyScope.launch(Dispatchers.IO) {
            runCatching { iad1tya.echo.music.reco.WeeklyDiscoveryWorker.showInLibrary(app, checked) }
        }
        if (checked) iad1tya.echo.music.reco.WeeklyDiscoveryWorker.runNow(context, force = false)
    }
    // Row 1268 (owner 2026-12-14): «Guardar en mi Biblioteca los estrenos de los artistas que sigo», OFF by default. The key holds when it
    // was turned on (0 = off): only the releases the radar stores from then on are saved (ReleaseRadarWorker.Pass.saveFollowedReleases).
    val (saveFollowedReleasesSince, onSaveFollowedReleasesSinceChange) = rememberPreference(
        iad1tya.echo.music.constants.SaveFollowedReleasesSinceKey,
        defaultValue = 0L
    )
    val saveFollowedReleases = saveFollowedReleasesSince > 0L
    val onSaveFollowedReleasesToggle: (Boolean) -> Unit = { checked ->
        onSaveFollowedReleasesSinceChange(if (checked) System.currentTimeMillis() else 0L)
    }
    // Row 1686 (owner 2026-12-18): «Avisos de lanzamientos», ON by default (ReleaseAlertWorker reads it as `!= false`).
    val (releaseAlerts, onReleaseAlertsChange) = rememberPreference(
        iad1tya.echo.music.constants.ReleaseAlertsKey,
        defaultValue = true
    )
    // Row 1687 (owner 2026-12-18): «Resumen semanal», ON by default (WeeklySummaryWorker reads it as `!= false`).
    val (weeklySummary, onWeeklySummaryChange) = rememberPreference(
        iad1tya.echo.music.constants.WeeklySummaryKey,
        defaultValue = true
    )
    // Default ON: WiFi-only genre learning made GenreCache dead in the car (mobile data), which is where
    // the infinite queue runs — so the genre steer had nothing to steer with. MUST stay in sync with the
    // read-time default in GenreCache.enrich, or the switch would draw OFF while the feature runs.
    val (genreEnrichOnMobile, onGenreEnrichOnMobileChange) = rememberPreference(
        iad1tya.echo.music.constants.GenreEnrichOnMobileKey,
        defaultValue = true
    )
    val (queueExternalSources, onQueueExternalSourcesChange) = rememberPreference(
        iad1tya.echo.music.constants.QueueExternalSourcesKey,
        defaultValue = true
    )
    val (offlineMode, onOfflineModeChange) = rememberPreference(
        iad1tya.echo.music.constants.OfflineModeKey,
        defaultValue = false
    )
    val (autoOfflineMode, onAutoOfflineModeChange) = rememberPreference(
        iad1tya.echo.music.constants.AutoOfflineModeKey,
        defaultValue = true,
    )
    val (ipVersion, onIpVersionChange) = rememberEnumPreference(
        IpVersionKey,
        defaultValue = IpVersion.AUTO
    )
    var showPlaybackLogsDialog by rememberSaveable { mutableStateOf(false) }
    var showSuggestionSheet by rememberSaveable { mutableStateOf(false) }
    var youtubeSettingsExpanded by rememberSaveable { mutableStateOf(false) }
    val playbackLogs by PlaybackLogManager.logs.collectAsState()

    var showProxyConfigurationDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showArtistSeparatorsDialog) {
        var chosen by remember { mutableStateOf(artistSeparatorKeys) }
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showArtistSeparatorsDialog = false },
            title = { Text(stringResource(R.string.local_artist_separators)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    LocalArtistSeparator.entries.forEach { separator ->
                        val checked = separator.key in chosen
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { chosen = if (checked) chosen - separator.key else chosen + separator.key },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null)
                            Text("«${separator.label}»")
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(stringResource(R.string.local_artist_separators_note), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.SETCONT_ARTIST_SEPARATORS_SAVE)
                    onArtistSeparatorKeysChange(chosen)
                    showArtistSeparatorsDialog = false
                }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.SETCONT_ARTIST_SEPARATORS_CANCEL)
                    showArtistSeparatorsDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showArtistExceptionsDialog) {
        var exceptionsText by rememberSaveable { mutableStateOf(artistNameExceptions.joinToString("\n")) }
        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showArtistExceptionsDialog = false },
            title = { Text(stringResource(R.string.local_artist_exceptions)) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = exceptionsText,
                        onValueChange = { exceptionsText = it },
                        label = { Text(stringResource(R.string.local_artist_exceptions_hint)) },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.local_artist_exceptions_builtin, BuiltInArtistNameExceptions.joinToString(" · ")),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.SETCONT_ARTIST_EXCEPTIONS_SAVE)
                    onArtistNameExceptionsChange(LocalArtistSplitRules.exceptionsFromText(exceptionsText))
                    showArtistExceptionsDialog = false
                }) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.SETCONT_ARTIST_EXCEPTIONS_CANCEL)
                    showArtistExceptionsDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    if (showProxyConfigurationDialog) {
        var expandedDropdown by remember { mutableStateOf(false) }

        var tempProxyUrl by rememberSaveable { mutableStateOf(proxyUrl) }
        var tempProxyUsername by rememberSaveable { mutableStateOf(proxyUsername) }
        var tempProxyPassword by rememberSaveable { mutableStateOf(proxyPassword) }
        var authEnabled by rememberSaveable { mutableStateOf(proxyUsername.isNotBlank() || proxyPassword.isNotBlank()) }

        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showProxyConfigurationDialog = false },
            title = {
                Text(stringResource(R.string.config_proxy))
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ExposedDropdownMenuBox(
                        expanded = expandedDropdown,
                        onExpandedChange = { expandedDropdown = !expandedDropdown },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = proxyType.name,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text(stringResource(R.string.proxy_type)) },
                            trailingIcon = {
                                ExposedDropdownMenuDefaults.TrailingIcon(expanded = expandedDropdown)
                            },
                            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
                            modifier = Modifier
                                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                                .fillMaxWidth()
                        )
                        // Owner 2026-12-02: the menu's glass shows what is behind (in-window, not a popup window).
                        iad1tya.echo.music.ui.newui.AuraGlassMenu(
                            expanded = expandedDropdown,
                            onDismissRequest = { expandedDropdown = false },
                            matchAnchorWidth = true,
                        ) {
                            listOf(Proxy.Type.HTTP, Proxy.Type.SOCKS).forEach { type ->
                                DropdownMenuItem(
                                    text = { Text(type.name) },
                                    onClick = {
                                        onProxyTypeChange(type)
                                        expandedDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = tempProxyUrl,
                        onValueChange = { tempProxyUrl = it },
                        label = { Text(stringResource(R.string.proxy_url)) },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(stringResource(R.string.enable_authentication))
                        Switch(
                            checked = authEnabled,
                            onCheckedChange = {
                                authEnabled = it
                                if (!it) {
                                    tempProxyUsername = ""
                                    tempProxyPassword = ""
                                }
                            }
                        )
                    }

                    AnimatedVisibility(visible = authEnabled) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = tempProxyUsername,
                                onValueChange = { tempProxyUsername = it },
                                label = { Text(stringResource(R.string.proxy_username)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tempProxyPassword,
                                onValueChange = { tempProxyPassword = it },
                                label = { Text(stringResource(R.string.proxy_password)) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.SETCONT_PROXY_SAVE)
                        onProxyUrlChange(tempProxyUrl)
                        askLocalNetworkForProxy(tempProxyUrl)
                        onProxyUsernameChange(if (authEnabled) tempProxyUsername else "")
                        onProxyPasswordChange(if (authEnabled) tempProxyPassword else "")
                        showProxyConfigurationDialog = false
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    ActionLog.tap(ActionId.SETCONT_PROXY_CANCEL)
                    showProxyConfigurationDialog = false
                }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    var showContentLanguageDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showContentLanguageDialog) {
        EnumDialog(
            onDismiss = { showContentLanguageDialog = false },
            onSelect = {
                onContentLanguageChange(it)
                showContentLanguageDialog = false
            },
            title = stringResource(R.string.content_language),
            current = contentLanguage,
            values = (listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys.toList()),
            valueText = {
                LanguageCodeToName.getOrElse(it) { stringResource(R.string.system_default) }
            }
        )
    }

    var showContentCountryDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showContentCountryDialog) {
        EnumDialog(
            onDismiss = { showContentCountryDialog = false },
            onSelect = {
                onContentCountryChange(it)
                showContentCountryDialog = false
            },
            title = stringResource(R.string.content_country),
            current = contentCountry,
            values = (listOf(SYSTEM_DEFAULT) + CountryCodeToName.keys.toList()),
            valueText = {
                CountryCodeToName.getOrElse(it) { stringResource(R.string.system_default) }
            }
        )
    }

    var showAppLanguageDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showAppLanguageDialog) {
        EnumDialog(
            onDismiss = { showAppLanguageDialog = false },
            onSelect = {
                onAppLanguageChange(it)
                showAppLanguageDialog = false
                // The language is applied when a screen is created (attachBaseContext reads the app_prefs mirror App.kt keeps):
                // write the mirror now, synchronously, then recreate this screen so it shows at once.
                context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE).edit()
                    .putString(iad1tya.echo.music.utils.appLanguageMirrorKey(), it).commit()
                (context as? android.app.Activity ?: (context as? android.content.ContextWrapper)?.baseContext as? android.app.Activity)
                    ?.recreate()
            },
            title = stringResource(R.string.app_language),
            current = appLanguage,
            values = (listOf(SYSTEM_DEFAULT) + LanguageCodeToName.keys.toList()),
            valueText = {
                LanguageCodeToName.getOrElse(it) { stringResource(R.string.system_default) }
            }
        )
    }

    var showProviderPriorityDialog by rememberSaveable { mutableStateOf(false) }

    if (showProviderPriorityDialog) {
        val defaultOrder = LyricsProviderRegistry.getDefaultProviderOrder()
        
        val enabledProviders = setOfNotNull(
            "LrcLib".takeIf { enableLrclib },
            "Kugou".takeIf { enableKugou },
            "BetterLyrics".takeIf { enableBetterLyrics },
            "SimpMusic".takeIf { enableSimpMusic },
            "YouLyPlus".takeIf { enableYouLyPlus },
            "Paxsenix".takeIf { enablePaxsenix },
            "Unison".takeIf { enableUnison },
            "Limusic".takeIf { enableLimusic },
            "Netease".takeIf { enableNetease },
            "QQMusic".takeIf { enableQQMusic },
            "LrcRed".takeIf { enableLrcRed },
            // Login-gated provider: only draggable when both the toggle and the sp_dc session exist.
            "Spotify".takeIf { enableSpotifyLyrics && spotifySession },
        )

        
        val savedOrder = LyricsProviderRegistry.deserializeProviderOrder(lyricsProviderOrder) { it in enabledProviders }
        val normalizedOrder = savedOrder + defaultOrder.filter { it !in savedOrder }

        val lyricsIcon = painterResource(R.drawable.lyrics)
        val draggableItems = remember { mutableStateListOf<DraggableLyricsProviderItem>() }

        LaunchedEffect(normalizedOrder, enabledProviders) {
            val orderedEnabled = normalizedOrder.filter { it in enabledProviders }
            draggableItems.clear()
            draggableItems.addAll(
                orderedEnabled.map { name ->
                    DraggableLyricsProviderItem(
                        id = name,
                        name = LyricsProviderRegistry.getDisplayName(name),
                        icon = lyricsIcon,
                    )
                }
            )
        }

        val cardShape = AbsoluteSmoothCornerShape(30.dp, 60)
        val blockShape = AbsoluteSmoothCornerShape(22.dp, 60)
        val actionShape = AbsoluteSmoothCornerShape(18.dp, 60)

        BasicAlertDialog(onDismissRequest = { showProviderPriorityDialog = false }) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 360.dp),
                shape = cardShape,
                color = iad1tya.echo.music.ui.newui.auraFloatingContainerColor(),
                contentColor = iad1tya.echo.music.ui.newui.auraFloatingContentColor(),
                tonalElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 18.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    
                    Surface(
                        shape = blockShape,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = AbsoluteSmoothCornerShape(12.dp, 60),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.lyrics),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = stringResource(R.string.lyrics_provider_priority),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }

                            Text(
                                text = stringResource(R.string.lyrics_provider_priority_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    
                    Surface(
                        shape = blockShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(300.dp),
                    ) {
                        DraggableLyricsProviderList(
                            items = draggableItems,
                            onItemsReordered = { reordered ->
                                val enabledOrder = reordered.map { it.id }
                                
                                val rest = normalizedOrder.filter { it !in enabledProviders }
                                onLyricsProviderOrderChange(
                                    LyricsProviderRegistry.serializeProviderOrder(enabledOrder + rest)
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                        )
                    }

                    
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(
                            onClick = { ActionLog.tap(ActionId.SETCONT_PROVIDERS_CLOSE); showProviderPriorityDialog = false },
                            shape = actionShape,
                        ) {
                            Text(text = stringResource(R.string.close))
                        }
                    }
                }
            }
        }
    }

    var showQuickPicksDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showQuickPicksDialog) {
        EnumDialog(
            onDismiss = { showQuickPicksDialog = false },
            onSelect = {
                onQuickPicksChange(it)
                showQuickPicksDialog = false
            },
            title = stringResource(R.string.set_quick_picks),
            current = quickPicks,
            values = QuickPicks.values().toList(),
            valueText = {
                when (it) {
                    QuickPicks.QUICK_PICKS -> stringResource(R.string.quick_picks)
                    QuickPicks.LAST_LISTEN -> stringResource(R.string.last_song_listened)
                }
            }
        )
    }

    var showTopLengthDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showTopLengthDialog) {
        var tempLength by rememberSaveable { mutableFloatStateOf(lengthTop.toFloat()) }

        iad1tya.echo.music.ui.component.AuraAlertDialog(
            onDismissRequest = { showTopLengthDialog = false },
            title = { Text(stringResource(R.string.top_length)) },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(tempLength.toInt().toString())
                    Slider(
                        value = tempLength,
                        onValueChange = { tempLength = it },
                        valueRange = 1f..100f,
                        steps = 98
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ActionLog.tap(ActionId.SETCONT_TOP_LENGTH_SAVE)
                        onLengthTopChange(tempLength.toInt().toString())
                        showTopLengthDialog = false
                    }
                ) {
                    Text(stringResource(R.string.save))
                }
            }
        )
    }

    var showIpVersionDialog by rememberSaveable {
        mutableStateOf(false)
    }

    if (showIpVersionDialog) {
        EnumDialog(
            onDismiss = { showIpVersionDialog = false },
            onSelect = {
                onIpVersionChange(it)
                showIpVersionDialog = false
            },
            title = stringResource(R.string.network_ip_version),
            current = ipVersion,
            values = IpVersion.entries,
            valueText = {
                when (it) {
                    IpVersion.AUTO -> stringResource(R.string.ip_version_auto)
                    IpVersion.IPV4 -> stringResource(R.string.ip_version_ipv4)
                    IpVersion.IPV6 -> stringResource(R.string.ip_version_ipv6)
                }
            }
        )
    }

    if (showHomeModeDialog) {
        EnumDialog(
            onDismiss = { showHomeModeDialog = false },
            onSelect = { mode ->
                when (mode) {
                    iad1tya.echo.music.ui.newui.AuraHomeMode.TASTE -> ActionLog.tap(ActionId.SETCONT_HOME_MODE_TASTE)
                    iad1tya.echo.music.ui.newui.AuraHomeMode.HYBRID -> ActionLog.tap(ActionId.SETCONT_HOME_MODE_HYBRID)
                    iad1tya.echo.music.ui.newui.AuraHomeMode.ALL -> ActionLog.tap(ActionId.SETCONT_HOME_MODE_ALL)
                }
                onTasteOnlyHomeChange(mode.tasteOnly)
                onHomeHybridChange(mode.hybrid(homeHybrid))
                showHomeModeDialog = false
            },
            title = stringResource(R.string.home_mode_title),
            current = homeMode,
            values = iad1tya.echo.music.ui.newui.AuraHomeMode.entries,
            valueText = {
                when (it) {
                    iad1tya.echo.music.ui.newui.AuraHomeMode.TASTE -> stringResource(R.string.home_mode_taste)
                    iad1tya.echo.music.ui.newui.AuraHomeMode.HYBRID -> stringResource(R.string.home_mode_hybrid)
                    iad1tya.echo.music.ui.newui.AuraHomeMode.ALL -> stringResource(R.string.home_mode_all)
                }
            },
            valueDescription = {
                when (it) {
                    iad1tya.echo.music.ui.newui.AuraHomeMode.TASTE -> stringResource(R.string.home_mode_taste_desc)
                    iad1tya.echo.music.ui.newui.AuraHomeMode.HYBRID -> stringResource(R.string.home_mode_hybrid_desc)
                    iad1tya.echo.music.ui.newui.AuraHomeMode.ALL -> stringResource(R.string.home_mode_all_desc)
                }
            },
        )
    }

    if (showPlaybackLogsDialog) {
        PlaybackLogsDialog(
            logs = playbackLogs,
            onClear = { PlaybackLogManager.clearLogs() },
            onDismiss = { showPlaybackLogsDialog = false }
        )
    }

    if (showSuggestionSheet) {
        SuggestionRegionSheet(
            currentRegionSlug = suggestionRegion,
            onRegionSelected = { onSuggestionRegionChange(it) },
            onDismiss = { showSuggestionSheet = false }
        )
    }

    Column(
        Modifier
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 16.dp),
    ) {
        Material3SettingsGroup(
            title = stringResource(R.string.general),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.language),
                    title = { Text(stringResource(R.string.content_language)) },
                    description = {
                        Text(
                            LanguageCodeToName.getOrElse(contentLanguage) { stringResource(R.string.system_default) }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_CONTENT_LANGUAGE); showContentLanguageDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.location_on),
                    title = { Text(stringResource(R.string.content_country)) },
                    description = {
                        Text(
                            CountryCodeToName.getOrElse(contentCountry) { stringResource(R.string.system_default) }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_CONTENT_COUNTRY); showContentCountryDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.globe_location_pin),
                    title = { Text("Región de sugerencias") },
                    description = {
                        Text(
                            SuggestionRegionSlugToName.getOrElse(suggestionRegion) { "Global Charts" }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_SUGGESTION_REGION); showSuggestionSheet = true }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = "Configuración del catálogo en línea",
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.slow_motion_video),
                    title = { Text("Opciones del catálogo en línea") },
                    description = { Text("Filtros, videos cortos y detalles de artista") },
                    trailingContent = {
                        Icon(
                            imageVector = if (youtubeSettingsExpanded) iad1tya.echo.music.ui.newui.AuraIcons.ChevronDown else iad1tya.echo.music.ui.newui.AuraIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(24.dp)
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_YOUTUBE_OPTIONS); youtubeSettingsExpanded = !youtubeSettingsExpanded }
                )
            )
        )

        AnimatedVisibility(visible = youtubeSettingsExpanded) {
            Column {
                Spacer(modifier = Modifier.height(8.dp))
                Material3SettingsGroup(
                    title = null,
                    items = listOf(
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.slow_motion_video),
                            title = { Text(stringResource(R.string.hide_video_songs)) },
                            trailingContent = {
                                Switch(
                                    checked = hideVideoSongs,
                                    onCheckedChange = onHideVideoSongsChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (hideVideoSongs) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onHideVideoSongsChange(!hideVideoSongs) }
                        ),
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.hide_image),
                            title = { Text(stringResource(R.string.hide_youtube_shorts)) },
                            trailingContent = {
                                Switch(
                                    checked = hideYoutubeShorts,
                                    onCheckedChange = onHideYoutubeShortsChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (hideYoutubeShorts) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onHideYoutubeShortsChange(!hideYoutubeShorts) }
                        ),
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.info),
                            title = { Text(stringResource(R.string.show_artist_description)) },
                            trailingContent = {
                                Switch(
                                    checked = showArtistDescription,
                                    onCheckedChange = onShowArtistDescriptionChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (showArtistDescription) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onShowArtistDescriptionChange(!showArtistDescription) }
                        ),
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.person),
                            title = { Text(stringResource(R.string.show_artist_subscriber_count)) },
                            trailingContent = {
                                Switch(
                                    checked = showArtistSubscriberCount,
                                    onCheckedChange = onShowArtistSubscriberCountChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (showArtistSubscriberCount) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onShowArtistSubscriberCountChange(!showArtistSubscriberCount) }
                        ),
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.person),
                            title = { Text(stringResource(R.string.show_artist_monthly_listeners)) },
                            trailingContent = {
                                Switch(
                                    checked = showMonthlyListeners,
                                    onCheckedChange = onShowMonthlyListenersChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (showMonthlyListeners) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onShowMonthlyListenersChange(!showMonthlyListeners) }
                        ),
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.slow_motion_video),
                            title = { Text(stringResource(R.string.show_artist_video)) },
                            description = { Text(stringResource(R.string.show_artist_video_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = showArtistVideo,
                                    onCheckedChange = onShowArtistVideoChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (showArtistVideo) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onShowArtistVideoChange(!showArtistVideo) }
                        ),
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.slow_motion_video),
                            title = { Text(stringResource(R.string.show_artist_background_video)) },
                            description = { Text(stringResource(R.string.show_artist_background_video_desc)) },
                            trailingContent = {
                                Switch(
                                    checked = showArtistBackgroundVideo,
                                    onCheckedChange = onShowArtistBackgroundVideoChange,
                                    thumbContent = {
                                        Icon(
                                            painter = painterResource(
                                                id = if (showArtistBackgroundVideo) R.drawable.check else R.drawable.close
                                            ),
                                            contentDescription = null,
                                            modifier = Modifier.size(SwitchDefaults.IconSize)
                                        )
                                    }
                                )
                            },
                            onClick = { onShowArtistBackgroundVideoChange(!showArtistBackgroundVideo) }
                        )
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(27.dp))

        // Row 880: how the artist tags of the phone's own files are read (Biblioteca ▸ Local, its artists and albums).
        Material3SettingsGroup(
            title = stringResource(R.string.local_music_settings),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.artist),
                    title = { Text(stringResource(R.string.local_artist_separators)) },
                    description = { Text(stringResource(R.string.local_artist_separators_desc)) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_ARTIST_SEPARATORS); showArtistSeparatorsDialog = true },
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.person),
                    title = { Text(stringResource(R.string.local_artist_exceptions)) },
                    description = { Text(stringResource(R.string.local_artist_exceptions_desc)) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_ARTIST_EXCEPTIONS); showArtistExceptionsDialog = true },
                ),
            ),
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.app_language),
            items = listOf(
                // Owner 2026-12-02 («los ajustes que no hacen nada, elimínalos»): on Android 13+ this row opened the system's
                // per-app language screen, but every component forces the stored language (utils localeAwareContext), so the
                // system choice never applied. The app's own picker is used on every version now.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.language),
                    title = { Text(stringResource(R.string.app_language)) },
                    description = {
                        Text(
                            LanguageCodeToName.getOrElse(appLanguage) { stringResource(R.string.system_default) }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_APP_LANGUAGE); showAppLanguageDialog = true }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.proxy),
            items = buildList {
                add(Material3SettingsItem(
                    icon = painterResource(R.drawable.network_node),
                    title = { Text(stringResource(R.string.network_ip_version)) },
                    description = {
                        Text(
                            when (ipVersion) {
                                IpVersion.AUTO -> stringResource(R.string.ip_version_auto)
                                IpVersion.IPV4 -> stringResource(R.string.ip_version_ipv4)
                                IpVersion.IPV6 -> stringResource(R.string.ip_version_ipv6)
                            }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_NETWORK_IP_VERSION); showIpVersionDialog = true }
                ))
                add(
                    Material3SettingsItem(
                        icon = painterResource(R.drawable.wifi_proxy),
                        title = { Text(stringResource(R.string.enable_proxy)) },
                        // Phase 0 cleanup (owner 2026-12-17): the proxy is read once, at start-up (App.kt).
                        description = { Text(stringResource(R.string.applies_next_launch)) },
                        trailingContent = {
                            Switch(
                                checked = proxyEnabled,
                                onCheckedChange = { onProxyEnabledChange(it); if (it) askLocalNetworkForProxy(proxyUrl) },
                                thumbContent = {
                                    Icon(
                                        painter = painterResource(
                                            id = if (proxyEnabled) R.drawable.check else R.drawable.close
                                        ),
                                        contentDescription = null,
                                        modifier = Modifier.size(SwitchDefaults.IconSize)
                                    )
                                }
                            )
                        },
                        onClick = { onProxyEnabledChange(!proxyEnabled); if (!proxyEnabled) askLocalNetworkForProxy(proxyUrl) }
                    )
                )
                if (proxyEnabled && proxyNeedsLocalNetwork) {
                    add(
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.warning),
                            title = { Text(stringResource(R.string.proxy_local_network_needed)) },
                            onClick = {
                                lanRationaleBeforeAsk = activity != null &&
                                    ActivityCompat.shouldShowRequestPermissionRationale(activity, LocalNetworkAccess.PERMISSION)
                                runCatching { proxyLanTapLauncher.launch(LocalNetworkAccess.PERMISSION) }
                            }
                        )
                    )
                }
                if (proxyEnabled) {
                    add(
                        Material3SettingsItem(
                            icon = painterResource(R.drawable.settings),
                            title = { Text(stringResource(R.string.config_proxy)) },
                            onClick = { ActionLog.tap(ActionId.SETCONT_CONFIG_PROXY); showProxyConfigurationDialog = true }
                        )
                    )
                }
            }
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.lyrics),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.enable_lrclib)) },
                    trailingContent = {
                        Switch(
                            checked = enableLrclib,
                            onCheckedChange = onEnableLrclibChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableLrclib) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableLrclibChange(!enableLrclib) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.enable_kugou)) },
                    trailingContent = {
                        Switch(
                            checked = enableKugou,
                            onCheckedChange = onEnableKugouChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableKugou) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableKugouChange(!enableKugou) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.enable_better_lyrics)) },
                    description = { Text(stringResource(R.string.enable_better_lyrics_desc)) },
                    trailingContent = {
                        Switch(
                            checked = enableBetterLyrics,
                            onCheckedChange = onEnableBetterLyricsChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableBetterLyrics) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableBetterLyricsChange(!enableBetterLyrics) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.enable_simpmusic)) },
                    description = { Text(stringResource(R.string.enable_simpmusic_desc)) },
                    trailingContent = {
                        Switch(
                            checked = enableSimpMusic,
                            onCheckedChange = onEnableSimpMusicChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableSimpMusic) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableSimpMusicChange(!enableSimpMusic) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("YouLyPlus") },
                    description = { Text("Proveedor multiservidor LyricsPlus (backend de la extensión YouLy+)") },
                    trailingContent = {
                        Switch(
                            checked = enableYouLyPlus,
                            onCheckedChange = onEnableYouLyPlusChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableYouLyPlus) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableYouLyPlusChange(!enableYouLyPlus) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("PaxSenix") },
                    description = { Text("Letras sincronizadas con calidad Apple Music y precisión por sílaba") },
                    trailingContent = {
                        Switch(
                            checked = enablePaxsenix,
                            onCheckedChange = onEnablePaxsenixChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enablePaxsenix) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnablePaxsenixChange(!enablePaxsenix) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("Unison") },
                    description = { Text("Base de letras colaborativa (unison.boidu.dev); ultimo recurso, su catalogo aun es escaso") },
                    trailingContent = {
                        Switch(
                            checked = enableUnison,
                            onCheckedChange = onEnableUnisonChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableUnison) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableUnisonChange(!enableUnison) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("Limusic") },
                    description = { Text("Letras palabra por palabra de Limusic (lyrics.limusic.app), buscadas por el vídeo") },
                    trailingContent = {
                        Switch(
                            checked = enableLimusic,
                            onCheckedChange = onEnableLimusicChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableLimusic) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableLimusicChange(!enableLimusic) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("Netease Cloud Music") },
                    description = { Text("Letras sincronizadas de Netease Cloud Music (music.163.com)") },
                    trailingContent = {
                        Switch(
                            checked = enableNetease,
                            onCheckedChange = onEnableNeteaseChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableNetease) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableNeteaseChange(!enableNetease) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("QQ Music") },
                    description = { Text("Letras sincronizadas de QQ Music (y.qq.com)") },
                    trailingContent = {
                        Switch(
                            checked = enableQQMusic,
                            onCheckedChange = onEnableQQMusicChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableQQMusic) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableQQMusicChange(!enableQQMusic) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("lrc.red") },
                    description = { Text("Letras sincronizadas de lrc.red, muchas palabra por palabra") },
                    trailingContent = {
                        Switch(
                            checked = enableLrcRed,
                            onCheckedChange = onEnableLrcRedChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableLrcRed) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableLrcRedChange(!enableLrcRed) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text("Aura Hi-Res (subtítulos)") },
                    description = { Text("Subtítulos del vídeo como letra. Apagado por defecto: ahora mismo no se están entregando") },
                    trailingContent = {
                        Switch(
                            checked = enableYouTubeSubtitle,
                            onCheckedChange = onEnableYouTubeSubtitleChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableYouTubeSubtitle) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onEnableYouTubeSubtitleChange(!enableYouTubeSubtitle) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.lyrics_provider_priority)) },
                    description = { Text(stringResource(R.string.lyrics_provider_priority_desc)) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_LYRICS_PROVIDER_PRIORITY); showProviderPriorityDialog = true },
                ),
                // SPOTIFY LYRICS (SimpMusic "Enable Spotify Lyrics" parity): opt-in and LOGIN-GATED —
                // SimpMusic disables the row until the user is logged into Spotify, and so do we:
                // the Spotify login lives in Ajustes▸Cuenta▸Importar de Spotify. color-lyrics needs
                // a real sp_dc session token, so the toggle is dead until then (anti-placebo).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.lyrics),
                    title = { Text(stringResource(R.string.enable_spotify_lyrics)) },
                    description = { Text(stringResource(R.string.enable_spotify_lyrics_desc)) },
                    enabled = spotifySession,
                    trailingContent = {
                        Switch(
                            checked = enableSpotifyLyrics,
                            onCheckedChange = onEnableSpotifyLyricsChange,
                            enabled = spotifySession,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (enableSpotifyLyrics) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { if (spotifySession) onEnableSpotifyLyricsChange(!enableSpotifyLyrics) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.language_korean_latin),
                    title = { Text(stringResource(R.string.lyrics_romanization)) },
                    onClick = { navController.navigate("settings/content/romanization") }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        // P22D: links to the other three places lyrics settings live (nothing moved).
        LyricsSettingsLinks(navController, LyricsSettingsPlace.SOURCES)




























        Spacer(modifier = Modifier.height(27.dp))

        // ── Inicio y descubrimiento (IA grouping) ── moved here from "Varios"; PreferenceKeys unchanged.
        Material3SettingsGroup(
            title = "Inicio y descubrimiento",
            items = listOf(
                // Owner 2026-12-03: «Solo recomendaciones por mis gustos» (a switch) became a choice of three, «Híbrido» added
                // between them; same HomeTasteOnlyKey plus HomeHybridKey (AuraHomeMode).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.home_outlined),
                    title = { Text(stringResource(R.string.home_mode_title)) },
                    description = {
                        Text(
                            when (homeMode) {
                                iad1tya.echo.music.ui.newui.AuraHomeMode.TASTE -> stringResource(R.string.home_mode_taste)
                                iad1tya.echo.music.ui.newui.AuraHomeMode.HYBRID -> stringResource(R.string.home_mode_hybrid)
                                iad1tya.echo.music.ui.newui.AuraHomeMode.ALL -> stringResource(R.string.home_mode_all)
                            }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_HOME_MODE); showHomeModeDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.home_outlined),
                    title = { Text("Inicio enriquecido") },
                    description = { Text("Carátulas más grandes y presentación editorial en el inicio. Desactívalo para volver al estilo compacto de cuadritos.") },
                    trailingContent = {
                        Switch(
                            checked = homeRichLayout,
                            onCheckedChange = onHomeRichLayoutChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (homeRichLayout) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onHomeRichLayoutChange(!homeRichLayout) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.radio),
                    title = { Text("Mantener el estilo en autoplay") },
                    description = { Text("El reproductor automático intenta seguir en la misma línea (p. ej. música cristiana sigue cristiana). Detección por palabras clave; tus 'No me gusta' la afinan.") },
                    trailingContent = {
                        Switch(
                            checked = keepGenreLane,
                            onCheckedChange = onKeepGenreLaneChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (keepGenreLane) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onKeepGenreLaneChange(!keepGenreLane) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.network_node),
                    title = { Text(stringResource(R.string.genre_enrich_on_mobile)) },
                    description = { Text(stringResource(R.string.genre_enrich_on_mobile_desc)) },
                    trailingContent = {
                        Switch(
                            checked = genreEnrichOnMobile,
                            onCheckedChange = onGenreEnrichOnMobileChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (genreEnrichOnMobile) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onGenreEnrichOnMobileChange(!genreEnrichOnMobile) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.wifi_proxy),
                    title = { Text(stringResource(R.string.queue_external_sources)) },
                    description = { Text(stringResource(R.string.queue_external_sources_desc)) },
                    trailingContent = {
                        Switch(
                            checked = queueExternalSources,
                            onCheckedChange = onQueueExternalSourcesChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (queueExternalSources) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onQueueExternalSourcesChange(!queueExternalSources) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.shuffle),
                    title = { Text(stringResource(R.string.randomize_home_order)) },
                    description = { Text(stringResource(R.string.randomize_home_order_desc)) },
                    trailingContent = {
                        Switch(
                            checked = randomizeHomeOrder,
                            onCheckedChange = onRandomizeHomeOrderChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (randomizeHomeOrder) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onRandomizeHomeOrderChange(!randomizeHomeOrder) }
                ),
                // Owner 2026-12-03: «Descubrimiento semanal» — songs you do not know yet, new every Monday.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.explore_outlined),
                    title = { Text(stringResource(R.string.weekly_discovery_title)) },
                    description = { Text(stringResource(R.string.weekly_discovery_setting_desc)) },
                    trailingContent = {
                        Switch(
                            checked = weeklyDiscovery,
                            onCheckedChange = onWeeklyToggle,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (weeklyDiscovery) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onWeeklyToggle(!weeklyDiscovery) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.refresh),
                    title = { Text(stringResource(R.string.weekly_discovery_refresh)) },
                    description = { Text(stringResource(R.string.weekly_discovery_refresh_desc)) },
                    enabled = weeklyDiscovery,
                    onClick = {
                        ActionLog.tap(ActionId.SETCONT_WEEKLY_REFRESH)
                        iad1tya.echo.music.reco.WeeklyDiscoveryWorker.runNow(context, force = true)
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.weekly_discovery_refreshing),
                            android.widget.Toast.LENGTH_SHORT,
                        ).show()
                    }
                ),
                // Row 1268: the followed artists' new releases saved to the library by the radar pass (OFF by default).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.library_add),
                    title = { Text(stringResource(R.string.save_followed_releases_title)) },
                    description = { Text(stringResource(R.string.save_followed_releases_desc)) },
                    trailingContent = {
                        Switch(
                            checked = saveFollowedReleases,
                            onCheckedChange = onSaveFollowedReleasesToggle,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (saveFollowedReleases) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onSaveFollowedReleasesToggle(!saveFollowedReleases) }
                ),
                // Row 1686: one notice a day about the followed artists' new releases (no notification permission: nothing is posted).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.new_release),
                    title = { Text(stringResource(R.string.release_alerts_title)) },
                    description = { Text(stringResource(R.string.release_alerts_desc)) },
                    trailingContent = {
                        Switch(
                            checked = releaseAlerts,
                            onCheckedChange = onReleaseAlertsChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (releaseAlerts) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onReleaseAlertsChange(!releaseAlerts) }
                ),
                // Row 1687: one notice on Sunday evening with the week's hours and artists (local data; no permission: nothing is posted).
                Material3SettingsItem(
                    icon = painterResource(R.drawable.stats),
                    title = { Text(stringResource(R.string.weekly_summary_setting_title)) },
                    description = { Text(stringResource(R.string.weekly_summary_setting_desc)) },
                    trailingContent = {
                        Switch(
                            checked = weeklySummary,
                            onCheckedChange = onWeeklySummaryChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (weeklySummary) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onWeeklySummaryChange(!weeklySummary) }
                ),
                // Row 1684: what Aura learned (artists, styles, hours, outputs), with «Fijar» / «Poner menos» / «Olvidar».
                Material3SettingsItem(
                    icon = painterResource(R.drawable.tune),
                    title = { Text(stringResource(R.string.my_taste_title)) },
                    description = { Text(stringResource(R.string.my_taste_entry_desc)) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_MY_TASTE); navController.navigate("settings/content/my_taste") }
                ),
                // Registry 811 (owner H6a): everything hidden from recommendations, with an undo per row.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.thumb_down),
                    title = { Text(stringResource(R.string.hidden_items_title)) },
                    description = { Text(stringResource(R.string.hidden_items_desc)) },
                    onClick = { navController.navigate("settings/content/hidden") }
                ),
                // Registry row 871: the old welcome's artists and genres steps, now reachable only from here.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.artist),
                    title = { Text(stringResource(R.string.content_favorite_artists)) },
                    description = { Text(stringResource(R.string.content_favorite_artists_desc)) },
                    onClick = { navController.navigate("onboarding_artists") }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.tune),
                    title = { Text(stringResource(R.string.content_favorite_genres)) },
                    description = { Text(stringResource(R.string.content_favorite_genres_desc)) },
                    onClick = { navController.navigate("onboarding_genres") }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.misc),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.offline),
                    title = { Text("Modo sin conexión") },
                    description = { Text("Solo canciones descargadas. La reproducción no usa internet. Puedes desactivarlo desde el banner de la pantalla offline o aquí.") },
                    trailingContent = {
                        Switch(
                            checked = offlineMode,
                            onCheckedChange = onOfflineModeChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (offlineMode) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onOfflineModeChange(!offlineMode) }
                ),
                // Punto 4 del dueño (2026-09-17): "modo offline automático". Va justo debajo del
                // manual porque es su automatización, y NO lo escribe: mientras no haya red la
                // interfaz se pone en local y vuelve sola. Ver `AutoOfflinePolicy`.
                Material3SettingsItem(
                    icon = painterResource(R.drawable.offline),
                    title = { Text(stringResource(R.string.offline_auto_setting_title)) },
                    description = { Text(stringResource(R.string.offline_auto_setting_desc)) },
                    trailingContent = {
                        Switch(
                            checked = autoOfflineMode,
                            onCheckedChange = onAutoOfflineModeChange,
                            thumbContent = {
                                Icon(
                                    painter = painterResource(
                                        id = if (autoOfflineMode) R.drawable.check else R.drawable.close
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(SwitchDefaults.IconSize)
                                )
                            }
                        )
                    },
                    onClick = { onAutoOfflineModeChange(!autoOfflineMode) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.battery_charging),
                    title = { Text("Evitar que el sistema cierre la app") },
                    description = { Text("Quita la app de la optimización de batería para que la música no se corte con la pantalla apagada ni en segundo plano (todas las marcas; especialmente Xiaomi, Samsung, Oppo, Vivo…).") },
                    onClick = {
                        ActionLog.tap(ActionId.SETCONT_BATTERY_OPTIMIZATION)
                        iad1tya.echo.music.utils.BackgroundReliability.requestIgnoreBatteryOptimizations(context)
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.settings),
                    title = { Text("Ajustes del sistema de la app") },
                    description = { Text("Abre la ficha de la app para activar 'Inicio automático/Autostart' (necesario en algunas capas para que no la maten).") },
                    onClick = {
                        ActionLog.tap(ActionId.SETCONT_APP_DETAILS)
                        iad1tya.echo.music.utils.BackgroundReliability.openAppDetails(context)
                    }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.trending_up),
                    title = { Text(stringResource(R.string.top_length)) },
                    description = { Text(lengthTop) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_TOP_LENGTH); showTopLengthDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.home_outlined),
                    title = { Text(stringResource(R.string.set_quick_picks)) },
                    description = {
                        Text(
                            when (quickPicks) {
                                QuickPicks.QUICK_PICKS -> stringResource(R.string.quick_picks)
                                QuickPicks.LAST_LISTEN -> stringResource(R.string.last_song_listened)
                            }
                        )
                    },
                    onClick = { ActionLog.tap(ActionId.SETCONT_QUICK_PICKS); showQuickPicksDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.grid_view),
                    title = { Text(stringResource(R.string.show_speed_dial)) },
                    description = { Text(stringResource(R.string.show_speed_dial_desc)) },
                    trailingContent = {
                        Switch(
                            checked = showSpeedDial,
                            onCheckedChange = { onShowSpeedDialChange(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    },
                    onClick = { onShowSpeedDialChange(!showSpeedDial) }
                )
            )
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            title = stringResource(R.string.open_links_title),
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.share),
                    title = { Text(stringResource(R.string.share_song_link_title)) },
                    description = { Text(stringResource(R.string.share_song_link_summary)) },
                    trailingContent = {
                        Switch(
                            checked = shareUseSongLink,
                            onCheckedChange = { onShareUseSongLinkChange(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    },
                    onClick = { onShareUseSongLinkChange(!shareUseSongLink) }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.web_link),
                    title = { Text(stringResource(R.string.open_links_title)) },
                    description = { Text(stringResource(R.string.open_links_summary)) },
                    onClick = {
                        ActionLog.tap(ActionId.SETCONT_OPEN_LINKS)
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            Intent(
                                Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        } else {
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:${context.packageName}")
                            )
                        }
                        try {
                            context.startActivity(intent)
                        } catch (e: ActivityNotFoundException) {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.parse("package:${context.packageName}")
                                    )
                                )
                            }
                        }
                    }
                )
            ) + openLinkServiceItems()
        )

        Spacer(modifier = Modifier.height(27.dp))

        Material3SettingsGroup(
            // Renamed from R.string.logs_heading ("Logs"/"Registros") to avoid a duplicate "Logs" label:
            // the canonical Logs entry is the top-level Settings > Logs (LogsScreen). These are diagnostics.
            title = "Diagnóstico",
            items = listOf(
                Material3SettingsItem(
                    icon = painterResource(R.drawable.bug_report),
                    title = { Text(stringResource(R.string.playback_logs)) },
                    description = { Text(stringResource(R.string.playback_logs_desc)) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_PLAYBACK_LOGS); showPlaybackLogsDialog = true }
                ),
                Material3SettingsItem(
                    icon = painterResource(R.drawable.sync),
                    title = { Text(stringResource(R.string.service_uptime)) },
                    description = { Text(stringResource(R.string.service_uptime_desc)) },
                    onClick = { ActionLog.tap(ActionId.SETCONT_SERVICE_UPTIME); navController.navigate("uptime") }
                )
            )
        )
        Spacer(modifier = Modifier.height(16.dp))
    }

    iad1tya.echo.music.ui.component.AuraTopAppBar(
        title = { Text(stringResource(R.string.content)) },
        navigationIcon = {
            IconButton(
                onClick = { ActionLog.tap(ActionId.SETCONT_BACK); navController.navigateUp() },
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
