package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.ui.layout.ContentScale
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import coil3.compose.AsyncImage
import iad1tya.echo.music.viewmodels.HomeViewModel
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import com.music.innertube.utils.parseCookieString
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.navigateAsTab
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.AccountNameKey
import iad1tya.echo.music.constants.DataSaverEnabledKey
import iad1tya.echo.music.constants.HighPerformanceModeKey
import iad1tya.echo.music.constants.InnerTubeCookieKey
import iad1tya.echo.music.constants.OfflineModeKey
import iad1tya.echo.music.constants.PerformanceClassChoiceKey
import iad1tya.echo.music.constants.YtmLastSyncKey
import iad1tya.echo.music.license.LicenseLogic
import iad1tya.echo.music.license.LicenseManager
import iad1tya.echo.music.license.SubscriptionEntryScreen
import iad1tya.echo.music.playback.NetworkStreamQuality
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.ui.screens.settings.getAllSearchableSettings
import iad1tya.echo.music.ui.screens.settings.getSearchableSettingSubmenus
import iad1tya.echo.music.ui.screens.settings.performanceClassLabel
import iad1tya.echo.music.ui.utils.LocalContentPaneWidth
import iad1tya.echo.music.ui.utils.SettingsSearchJump
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.DeviceCapabilities
import iad1tya.echo.music.utils.PerformanceClassChoice
import iad1tya.echo.music.utils.PerformanceClasses
import iad1tya.echo.music.utils.rememberEnumPreference
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.ui.tv.TvScaled
import iad1tya.echo.music.ui.tv.TvSettingsHome
import iad1tya.echo.music.ui.tv.TvSettingsPick
import iad1tya.echo.music.ui.tv.TvSettingsRow
import iad1tya.echo.music.ui.tv.TvSettingsTheme
import iad1tya.echo.music.ui.tv.TvWholeSpec
import iad1tya.echo.music.ui.tv.tvWholeInView
import iad1tya.echo.music.ui.tv.tvBleedUnderTopBar
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar
import iad1tya.echo.music.ui.utils.rememberIsTvShell
import iad1tya.echo.music.ui.utils.tvInitialFocus
import kotlinx.coroutines.delay

/**
 * # Ajustes — "Interfaz nueva"
 *
 * The grouped settings index of the reference render (`8-DISENO-REAL-con-iconos.html`, the "Ajustes"
 * cell): screen title, a "Buscar un ajuste" field and seven teal-iconed groups with a chevron.
 *
 * ## What this screen is and is not
 * It is **presentation only**. Every row navigates to the SAME route the classic `SettingsScreen`
 * navigates to, every label reuses the SAME string reference or literal the classic screen uses, and
 * the settings-search results come from the SAME [getAllSearchableSettings] index. There is no second
 * copy of anything: the classic sub-screens (Apariencia, Contenido, Reproductor, …) are reused as-is
 * behind this index, so a fix in one is a fix in both.
 *
 * ## Reachability contract
 * The classic index has 17 rows. All 17 are here, plus two destinations the classic index could not
 * reach:
 *  · **Ajustes de Escuchar juntos** (`settings/integrations/listen_together`) — the classic row goes to
 *    the Listen Together *main screen*, while 31 entries of the search index point at the *settings*
 *    screen. That screen had no index row at all. It now has one, inside the "Escuchar juntos" group.
 *  · **Migrar listas** (`migration`) — previously only reachable from the Library "Importar" menu; it is
 *    what the render's "Copias y migración" group is named after.
 *
 * ## «C · Dial» (owner 2026-12-12, registry row 1111)
 * A glass card with the account («Cuentas») and «Suscripción Pro» (same gate and same screen as before), «AJUSTES
 * RÁPIDOS» (offline mode, data saver, high-performance mode and the streaming quality per network — the SAME preference
 * keys the pages write, with the same defaults), then every destination in glass groups under small headings, each with
 * its coloured icon and, where the app already knows it cheaply, its value on the right. Nothing folds any more: the
 * former «MÁS» groups and the six collapsible groups are all open, regrouped as the mock draws them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuraSettingsScreen(
    navController: NavController,
    @Suppress("UNUSED_PARAMETER") scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraSettingsIndexHost(navController = navController, hostRoute = AURA_SETTINGS_ROUTE, page = null)
}

/**
 * The Ajustes index, drawn for [hostRoute].
 *
 * On a phone (and a phone on its side) this is only ever the `settings` route and it is the screen it always was. On a
 * two-pane window (registry row 873, see AuraSettingsPanes.kt) the index is the LEFT pane and the right pane shows [page]
 * — the settings page of [hostRoute], registered through `auraSettingsPane` — or, on `settings` itself, a short hint to
 * pick one. Every row still runs its own navigation; the only addition is that a page picked while another page is in the
 * right pane replaces it there instead of piling up behind it.
 */
@Composable
internal fun AuraSettingsIndexHost(
    navController: NavController,
    hostRoute: String,
    page: (@Composable () -> Unit)?,
    /** The index row the page in the right pane highlights (owner 2026-12-02: also a screen Ajustes opened, see the frame). */
    selection: String? = auraSettingsPaneSelectionOf(hostRoute),
) {
    val context = LocalContext.current
    val windowTwoPanes = rememberAuraSettingsTwoPanes()
    val twoPanes = page != null || windowTwoPanes
    // The page in the right pane, and the index row it highlights (null on `settings` itself and on a phone).
    val shownPage = if (twoPanes) auraSettingsRouteBase(hostRoute)?.takeIf { it != AURA_SETTINGS_ROUTE } else null
    // Row 1136 (owner 2026-12-13, «como las MacBook»): with two panes every row opens in the right pane — «Suscripción Pro»,
    // «Escuchar juntos», «Estadísticas» and «Migrar listas» included. The TV and the car keep what they did.
    val tvOrCar = rememberIsTvOrCar()
    val screensInPane = twoPanes && !tvOrCar
    // Owner 2026-12-29: on the TV `settings` is its own page (the themes and what each holds), and a page's left pane lists only its own theme.
    val tvShell = rememberIsTvShell()
    val tvHome = tvShell && page == null

    // ── Suscripción Pro ───────────────────────────────────────────────────────────────────────────
    // Identical to the classic screen: an inline sub-screen (not a route) that presents the existing,
    // already-audited subscription entry flow. Nothing about the licence/grace/subscription logic is
    // touched here — this only shows it.
    var showSubscribe by rememberSaveable { mutableStateOf(false) }
    // Owner 2026-12-21: «Suscribirme» opens the payment at once, ONCE per tap: the key screen moves between the phone layout
    // and the right pane when a foldable opens or closes, and a new copy must not open the payment again.
    var checkoutPending by rememberSaveable { mutableStateOf(false) }
    // Each tap is a fresh key screen in the right pane, so a second tap with the pane already open opens the payment again.
    var subscribeTap by rememberSaveable { mutableStateOf(0) }
    val licenseChange by LicenseManager.resolvedChanges.collectAsState()
    val subState = remember(licenseChange) { LicenseManager.lastResolvedState(context) }
    val showSubscribeEntry = BuildConfig.REQUIRE_SUBSCRIPTION &&
        subState != LicenseLogic.AppState.SUBSCRIPTION_ACTIVE && subState != LicenseLogic.AppState.NEEDS_CONNECTION
    BackHandler(showSubscribe) { showSubscribe = false }
    // Review of row 1136: «Suscripción Pro» open in the right pane lights its own row, not the page underneath it.
    val subscribeInPane = showSubscribe && screensInPane
    val selectedPage = if (twoPanes && !subscribeInPane) selection else null
    // The phone's index scroll is created BEFORE the sub-screen's early return below: it stays in composition while
    // «Suscripción Pro» is open, so closing it brings the index back where it was (owner 2026-12-02).
    val phoneScroll = rememberScrollState()
    // Two panes: shown in the right pane instead (at the end; row 1136), or on the TV and in the car beside a page over the
    // panes, so the page is not thrown away.
    if (showSubscribe && page == null && !screensInPane) {
        SubscriptionEntryScreen(
            onActivated = { showSubscribe = false },
            onBack = { showSubscribe = false },
            openCheckoutOnStart = checkoutPending,
        )
        SideEffect { checkoutPending = false }
        return
    }

    // The search text belongs to Ajustes, not to one route: with two panes every page has its own copy of the index, so it
    // lives in the `settings` entry's saved state and each copy starts from there (see the helper).
    val sharedIndexState = remember(navController) {
        runCatching { navController.getBackStackEntry(AURA_SETTINGS_ROUTE).savedStateHandle }.getOrNull()
    }
    var searchQuery by rememberAuraSettingsIndexValue(sharedIndexState, INDEX_KEY_QUERY, "")
    // Owner 2026-12-02 («que al buscar aparezca todo»): accents and case never decide a match («proteccion» finds «Protección»).
    val searchLower = settingsSearchFold(searchQuery)

    // ── Labels ────────────────────────────────────────────────────────────────────────────────────
    // Reused verbatim from the classic screen. Where the classic screen hardcodes Spanish in Kotlin the
    // literal is copied character for character; where it uses a string resource the same resource is
    // used. Retyping a label would silently change the Spanish.
    val accountsText = "Cuentas"
    val scrobblingText = stringResource(R.string.scrobbling)
    val cloudText = stringResource(R.string.cloud_title)
    val cloudDescText = stringResource(R.string.cloud_entry_desc)
    val appearanceText = stringResource(R.string.appearance)
    val playerText = "Ajustes del reproductor"
    val soundText = "Sonido y ecualización"
    val performanceText = "Rendimiento"
    val listenTogetherText = stringResource(R.string.listen_together)
    val deviceSyncText = stringResource(R.string.device_sync_title)
    val auraServicesText = stringResource(R.string.aura_services_title)
    val contentText = stringResource(R.string.content)
    val aiLyricsText = stringResource(R.string.ai_lyrics_translation)
    val privacyText = stringResource(R.string.privacy)
    val storageText = stringResource(R.string.storage)
    val backupText = stringResource(R.string.backup_restore)
    val migrateText = stringResource(R.string.migrate_playlist)
    val statsText = stringResource(R.string.stats)
    val logsText = stringResource(R.string.logs)
    val logsDescText = stringResource(R.string.logs_desc)
    val aboutText = stringResource(R.string.about)
    val subscribeText = "Suscripción Pro"
    val settingsWordText = stringResource(R.string.settings)

    // Group headers. "Reproductor y sonido", "Almacenamiento", "Escuchar juntos" and "Privacidad"
    // already exist as string resources with exactly the render's wording — reuse them. The other three
    // are new group names introduced by the render and have no classic equivalent.
    val groupPlayerSound = stringResource(R.string.player_and_audio)
    val groupContentLyrics = "Contenido y letras"
    val groupAccounts = "Cuentas y sincronización"
    // «C · Dial» (row 1111): the mock's group names for what was «Copias y migración», Privacidad and «MÁS».
    val groupStorageBackup = "Almacenamiento y copias"
    val groupLookPrivacy = "Aspecto y privacidad"
    val groupHelp = "Ayuda e información"

    // ── «C · Dial» values (row 1111): only what the app already holds, read once or from its preference flow ──────────
    // The account card: the session, the stored account name and the last completed sync (the same three preferences
    // Ajustes ▸ Cuentas and the sync screen read). Row 1600: the Google photo the account button already shows (the
    // activity's HomeViewModel, no new request); the initial until it is known.
    val (innerTubeCookie) = rememberPreference(InnerTubeCookieKey, "")
    val signedIn = remember(innerTubeCookie) { !iad1tya.echo.music.utils.GuestProfile.active && "SAPISID" in parseCookieString(innerTubeCookie) }
    val (accountName) = rememberPreference(AccountNameKey, "")
    val (lastSyncMs) = rememberPreference(YtmLastSyncKey, 0L)
    val activityOwner = LocalActivity.current as? ViewModelStoreOwner
    val accountImageUrl = activityOwner?.let { hiltViewModel<HomeViewModel>(it).accountImageUrl.collectAsState().value }
    val accountTitle = if (signedIn) accountName.ifBlank { accountsText } else accountsText
    val accountLine = if (signedIn) {
        if (lastSyncMs > 0L) {
            "Cuenta de Google · sincronizado ${settingsSyncAgo(System.currentTimeMillis() - lastSyncMs)}"
        } else {
            "Cuenta de Google"
        }
    } else {
        stringResource(R.string.sync_login_required)
    }
    // «Suscripción Pro»'s line: the demo's days left, read-only from the licence's own public reading (nothing in
    // `license/` changes); any other state shows the renewal terms (row 1921).
    val demoDaysLeft = remember(subState) {
        if (subState == LicenseLogic.AppState.DEMO) LicenseManager.demoDaysLeft(context) else 0
    }
    val subscribeLine = when {
        demoDaysLeft == 1 -> "Prueba gratis · queda 1 día"
        demoDaysLeft > 1 -> "Prueba gratis · quedan $demoDaysLeft días"
        // Owner 2026-12-21: the tap goes straight to the payment (which shows the price), so the terms are said here first
        // (rows 794/822), short enough for the card's two lines beside the crown and the pill.
        else -> "Se renueva sola · sin reembolsos"
    }
    // Rendimiento's value: the class in use, as Ajustes ▸ Rendimiento computes it (cached hardware tier + the pick).
    val performanceChoice by rememberEnumPreference(PerformanceClassChoiceKey, PerformanceClassChoice.AUTO)
    val detectedClass = remember { PerformanceClasses.fromTier(DeviceCapabilities.tier(context)) }
    val performanceValue = performanceClassLabel(PerformanceClasses.effective(detectedClass, performanceChoice))
    // «AJUSTES RÁPIDOS»: the same keys, defaults and setters as Contenido (offline), Reproductor (data saver, quality per
    // network) and Rendimiento (high-performance mode). Each switch stays on its page too.
    val (offlineMode, onOfflineModeChange) = rememberPreference(OfflineModeKey, false)
    val (dataSaverEnabled, onDataSaverEnabledChange) = rememberPreference(DataSaverEnabledKey, false)
    val (highPerfMode, onHighPerfModeChange) = rememberPreference(HighPerformanceModeKey, false)
    val (wifiStreamQuality, onWifiStreamQualityChange) =
        rememberEnumPreference(NetworkStreamQuality.WifiKey, NetworkStreamQuality.Level.HIGH)
    val (mobileStreamQuality, onMobileStreamQualityChange) =
        rememberEnumPreference(NetworkStreamQuality.MobileKey, NetworkStreamQuality.Level.HIGH)

    val noResultsText = stringResource(R.string.settings_search_no_results, searchQuery)
    val view = LocalView.current

    // ── Two panes (row 873) ───────────────────────────────────────────────────────────────────────
    // A page picked while another page is in the right pane REPLACES it: the pages above `settings` are popped first, so
    // back leaves the page instead of walking through every page visited. With no `settings` below (a page opened straight
    // from elsewhere) only the shown page is popped. Off a two-pane page — a phone, or `settings` itself — nothing happens
    // here and the row navigates exactly as it always did. Pages that keep their own full screen are never replaced.
    fun replaceShownPage(target: String) {
        if (shownPage == null || (auraSettingsPaneSelectionOf(target) == null && target !in AURA_SETTINGS_INDEX_SCREENS)) return
        // Review of row 1136: with no `settings` below (a page opened from the player, Biblioteca, Descargas…) a screen of
        // the index stacks on the page it is opened over, which keeps it in the right pane; nothing is popped down to
        // `settings` there.
        if (!navController.hasSettingsBelow()) {
            // Second review: never a copy or a growing chain — see auraSettingsOutsidePops.
            val routes = navController.currentBackStack.value.map { it.destination.route }
            repeat(auraSettingsOutsidePops(routes, target)) { navController.popBackStack() }
            return
        }
        if (!navController.popBackStack(AURA_SETTINGS_ROUTE, inclusive = false)) navController.popBackStack()
    }

    // Marks an entry as opening the settings page [route] (it is highlighted while that page is shown), and makes it
    // replace the page in the right pane. The entry's own lambda is still what navigates. Picking the page that is already
    // shown does nothing.
    fun AuraSettingsEntry.opensPage(route: String): AuraSettingsEntry {
        val open = onClick
        return AuraSettingsEntry(title, description, route) {
            // Review of row 1136: «Suscripción Pro» in the right pane gives way to the row picked — the page under it
            // included, which it then shows — and is not brought back when coming back to this page.
            if (subscribeInPane) showSubscribe = false
            if (shownPage != route) {
                replaceShownPage(route)
                open()
                // Second review of row 1136: a screen of the index marks itself as opened by the index, so it lights its
                // own row even with no `settings` under it.
                if (route in AURA_SETTINGS_INDEX_SCREENS) {
                    navController.currentBackStackEntry
                        ?.takeIf { auraSettingsRouteBase(it.destination.route) == route }
                        ?.savedStateHandle?.set(AURA_SETTINGS_FROM_INDEX_KEY, true)
                }
            }
        }
    }

    // Row 1136: a row that opens a screen of its own (AURA_SETTINGS_INDEX_SCREENS) behaves as a page on a two-pane window;
    // elsewhere it is left exactly as it was.
    fun AuraSettingsEntry.opensScreen(route: String): AuraSettingsEntry = if (screensInPane) opensPage(route) else this

    // ── The index ─────────────────────────────────────────────────────────────────────────────────
    // «C · Dial» (row 1111): every destination open under its heading, each with its own icon in a coloured square — the
    // same entries, labels, routes and lambdas as before; only the grouping follows the mock.
    val groups = buildList {
        add(
            AuraSettingsGroup(
                title = groupPlayerSound,
                entries = listOf(
                    AuraSettingsEntry(playerText) { navController.navigate("settings/player") }.opensPage("settings/player")
                        .dial(R.drawable.play, AuraDialRed),
                    AuraSettingsEntry(soundText) { navController.navigate("settings/sound") }.opensPage("settings/sound")
                        .dial(R.drawable.equalizer, AuraDialOrange),
                    AuraSettingsEntry(performanceText) { navController.navigate("settings/performance") }
                        .opensPage("settings/performance")
                        .dial(R.drawable.speed, AuraDialYellow, value = performanceValue),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                title = groupContentLyrics,
                entries = listOf(
                    AuraSettingsEntry(contentText) { navController.navigate("settings/content") }.opensPage("settings/content")
                        .dial(R.drawable.language, AuraDialBlue),
                    AuraSettingsEntry(aiLyricsText) { navController.navigate("settings/ai") }.opensPage("settings/ai")
                        .dial(R.drawable.auto_awesome, AuraDialPurple),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                title = groupAccounts,
                entries = buildList {
                    // «Cuentas» and «Suscripción Pro» are the glass card at the top (see `header`).
                    // Row 858: the sync status/schedule screen had no row in Ajustes (only the account sheet).
                    // Shown signed out too: that screen explains the sign-in and offers it.
                    add(
                        AuraSettingsEntry(
                            title = "Estado y programación de la sincronización",
                            description = "Elige si se sincroniza y cada cuánto",
                        ) { navController.navigate("settings/ytm_sync") }
                            .opensPage("settings/ytm_sync")
                            .dial(R.drawable.sync, AuraDialGreen)
                    )
                    add(
                        AuraSettingsEntry(scrobblingText, description = "Last.fm & ListenBrainz") {
                            navController.navigate("settings/lastfm")
                        }.opensPage("settings/lastfm")
                            .dial(R.drawable.graphic_eq, AuraDialRed)
                    )
                    // Row 890: the private cloud (OneDrive and Dropbox).
                    add(
                        AuraSettingsEntry(cloudText, description = cloudDescText) {
                            navController.navigate("settings/cloud")
                        }.opensPage("settings/cloud")
                            .dial(R.drawable.cloud, AuraDialCyan)
                    )
                },
            )
        )
        add(
            AuraSettingsGroup(
                title = listenTogetherText,
                entries = listOf(
                    // The classic row: opens the Listen Together MAIN screen.
                    // navigateAsTab, NOT navigate: "listen_together" is a TOP-LEVEL destination, and under
                    // the new shell so is "settings". Pushing one raw on top of the other stacks two
                    // top-level entries, and the next tab tap pops BOTH as one saved deque keyed by the
                    // deepest — after which tapping Ajustes restores that deque and lands on Escuchar
                    // juntos instead, for the rest of the session.
                    // Row 1136: with two panes the same screen opens in the right pane instead (not a top-level route).
                    AuraSettingsEntry(listenTogetherText) {
                        if (screensInPane) navController.navigate(AURA_SETTINGS_LISTEN_TOGETHER_PANE)
                        else navController.navigateAsTab(Screens.ListenTogether.route)
                    }.opensScreen(AURA_SETTINGS_LISTEN_TOGETHER_PANE)
                        .dial(R.drawable.group, AuraDialPink),
                    // The gap this beta closes: the SETTINGS screen of Listen Together, which 31 entries
                    // of the search index already point at but which had no index row anywhere. «C · Dial»: no longer
                    // under a group row of its own, so it says whose settings it is, as the mock writes it.
                    AuraSettingsEntry("Ajustes de Escuchar juntos") {
                        navController.navigate("settings/integrations/listen_together")
                    }.opensPage("settings/integrations/listen_together")
                        .dial(R.drawable.settings, AuraDialPink),
                    // Row 528: pairs the user's own devices (shuffle, hand-off, lists) through their Worker.
                    AuraSettingsEntry(deviceSyncText) {
                        navController.navigate("settings/device_sync")
                    }.opensPage("settings/device_sync")
                        .dial(R.drawable.network_node, AuraDialCyan),
                    // Phase A/B of the Worker plan: remote switches, notices and one-tap diagnostics (off until an address is set).
                    AuraSettingsEntry(auraServicesText) {
                        navController.navigate("settings/aura_services")
                    }.opensPage("settings/aura_services")
                        .dial(R.drawable.integration, AuraDialTeal),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                title = groupStorageBackup,
                formerTitles = listOf("Copias y migración"),
                entries = listOf(
                    AuraSettingsEntry(storageText) { navController.navigate("settings/storage") }.opensPage("settings/storage")
                        .dial(R.drawable.storage, AuraDialGrey),
                    AuraSettingsEntry(backupText) { navController.navigate("settings/backup_restore") }
                        .opensPage("settings/backup_restore")
                        .dial(R.drawable.backup, AuraDialGreen),
                    AuraSettingsEntry(migrateText) { navController.navigate("migration") }.opensScreen("migration")
                        .dial(R.drawable.file_export, AuraDialIndigo),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                title = groupLookPrivacy,
                entries = listOf(
                    AuraSettingsEntry(appearanceText) { navController.navigate("settings/appearance") }
                        .opensPage("settings/appearance")
                        .dial(R.drawable.palette, AuraDialIndigo),
                    AuraSettingsEntry(privacyText) { navController.navigate("settings/privacy") }.opensPage("settings/privacy")
                        .dial(R.drawable.security, AuraDialBlue),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                title = groupHelp,
                formerTitles = listOf(aboutText, "Más"),
                entries = listOf(
                    // Owner 2026-12-17 («botón de pánico»): every repair the app has, one tap away.
                    AuraSettingsEntry(
                        title = stringResource(R.string.playback_rescue_row_title),
                        description = stringResource(R.string.playback_rescue_row_desc),
                    ) { navController.navigate("settings/playback_rescue") }.opensPage("settings/playback_rescue")
                        .dial(R.drawable.volume_off, AuraDialRed),
                    AuraSettingsEntry(statsText) { navController.navigate("stats") }.opensScreen("stats")
                        .dial(R.drawable.stats, AuraDialOrange),
                    AuraSettingsEntry(logsText, description = logsDescText) {
                        navController.navigate("settings/logs")
                    }.opensPage("settings/logs")
                        .dial(R.drawable.list, AuraDialGrey),
                    AuraSettingsEntry(
                        title = stringResource(R.string.feedback_title),
                        description = stringResource(
                            R.string.feedback_settings_desc,
                            iad1tya.echo.music.utils.SupportContact.EMAIL,
                        ),
                    ) { navController.navigate("settings/feedback") }.opensPage("settings/feedback")
                        .dial(R.drawable.chat_msg, AuraDialGreen),
                    // Row 348 (C2 audit): «Actualizaciones» was reachable only from the account sheet (avatar);
                    // the settings index — classic and Aura — had no row for it.
                    AuraSettingsEntry(
                        title = "Actualizaciones",
                        description = "Cambios de esta versión y nuevas actualizaciones",
                    ) { navController.navigate("settings/update") }.opensPage("settings/update")
                        .dial(R.drawable.update, AuraDialBlue),
                    AuraSettingsEntry(aboutText) { navController.navigate("settings/about") }.opensPage("settings/about")
                        .dial(R.drawable.info, AuraDialGrey),
                ),
            )
        )
    }

    // The glass card at the top: the account («Cuentas», drawn with the account's name) and, behind the same gate as
    // always (row 24), «Suscripción Pro». A group only for the search, which lists these two under «Cuentas y sincronización»
    // as before.
    val accountEntry = AuraSettingsEntry(accountsText) { navController.navigate("settings/accounts") }.opensPage("settings/accounts")
    val subscribeEntry = if (showSubscribeEntry) {
        AuraSettingsEntry(
            title = subscribeText,
            description = "Paga tu suscripción (vas directo al pago) o ingresa tu clave de licencia",
        ) { checkoutPending = true; subscribeTap++; showSubscribe = true }
    } else {
        null
    }
    val header = AuraSettingsGroup(title = groupAccounts, entries = listOfNotNull(accountEntry, subscribeEntry))
    // The TV's themes: the groups above, with «Cuentas» (the account card's page elsewhere) first in its own.
    // «Estadísticas» and «Migrar listas» carry their route here too, so beside their screen the theme's list lights their row.
    val tvGroups = if (!tvShell) emptyList() else groups.map { group ->
        val entries = group.entries.map { entry ->
            val route = when (entry.title) {
                statsText -> "stats"
                migrateText -> "migration"
                else -> return@map entry
            }
            AuraSettingsEntry(entry.title, entry.description, route, entry.icon, entry.iconFill, entry.value) {
                if (shownPage != route) entry.onClick()
            }
        }
        AuraSettingsGroup(group.title, if (group.title == groupAccounts) listOf(accountEntry.dial(R.drawable.person, AuraDialBlue)) + entries else entries)
    }
    val tvSelection = shownPage?.takeIf { route -> tvGroups.any { group -> group.entries.any { it.route == route } } } ?: selection
    val tvGroup = if (page == null || tvSelection == null) null else tvGroups.firstOrNull { group -> group.entries.any { it.route == tvSelection } }
    // Only as the page opens, not when Back returns to it from a screen of its own.
    var tvLanded by rememberSaveable { mutableStateOf(false) }
    if (tvGroup != null) LaunchedEffect(Unit) { delay(TV_SETTINGS_LANDING_MS); tvLanded = true }

    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    // Two panes: every page has its own copy of the index, so the index's scroll is shared like the search text — each copy
    // starts where the last one was left and stores where it stops (at the end of each gesture or fling, not per frame).
    // A phone keeps its one plain scroll state.
    val sharedScroll = sharedIndexState?.takeIf { twoPanes }
    // Two panes: not the entry's own saveable scroll, so going back to a page shows the shared place instead of the one that
    // copy had before (registry row 873). Row 1150 (owner 2026-12-13: «me desplaza el menú de ajustes al inicio por cada botón
    // que toco»): every copy uses the SAME scroll state, held by the entry the picks never replace (see the helper), so the
    // next page's copy opens exactly where this one is, also when no `settings` is under the pages. It starts from the place
    // stored below, which survives the app being closed by the system.
    val scrollState = if (twoPanes) {
        rememberAuraSettingsIndexScroll(navController) { sharedScroll?.get<Int>(INDEX_KEY_SCROLL) ?: 0 }
    } else {
        phoneScroll
    }
    if (sharedScroll != null) {
        LaunchedEffect(scrollState, sharedScroll) {
            snapshotFlow { scrollState.isScrollInProgress }.collect { moving ->
                if (!moving) sharedScroll[INDEX_KEY_SCROLL] = scrollState.value
            }
        }
    }
    // Registry row 196: freeze the shell chrome's haze sampling while any list is mid-gesture/fling.
    ScrollStateBusReporter { scrollState.isScrollInProgress }
    // Two panes: scrolling the index must not collapse the top bar of the page on the right (see indexScrolling).
    if (twoPanes) {
        DisposableEffect(scrollState) {
            val probe: () -> Boolean = { scrollState.isScrollInProgress }
            AuraSettingsPanes.indexScrolling = probe
            onDispose {
                if (AuraSettingsPanes.indexScrolling === probe) AuraSettingsPanes.indexScrolling = AuraSettingsPanes.NotScrolling
            }
        }
    }

    // The index column: the whole screen on a phone, the left pane with two panes. In the left pane its top clears only
    // the status bar: a settings page reserves the height of its own top bar in the shared insets, and the index must sit
    // at the same height on `settings` and on every page, or it would jump at each pick.
    val indexColumn: @Composable (Modifier) -> Unit = { columnModifier ->
        Column(
            columnModifier
                .windowInsetsPadding(
                    LocalPlayerAwareWindowInsets.current.only(
                        if (twoPanes) WindowInsetsSides.Start
                        else WindowInsetsSides.Horizontal
                    )
                )
                // Row 897: coming back from the page on the right, the remote lands on the row it left. BEFORE the
                // scroll: a focus restorer only configures the next focus target down the chain (the scroll's group).
                .tvFocusRestorer()
                .verticalScroll(scrollState)
                // Row 1106 (owner 2026-12-12: «ni en los ajustes»): the bar + mini gap is inside the scroll, so the rows pass
                // under their glass; the last row still ends above them. Row 1136: the two-pane index too (its last rows
                // were cut off above the floating bar).
                .windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))
        ) {
            // Row 1150 (review): only the status bar on a phone too — the same height it always had, since `settings` reserves
            // no top bar in the shared insets. Reading them, this index jumped down by a top bar while it faded out under a page
            // (they are the page's from the first frame of the move), and `settings` keeps the pages' height while a page leaves.
            Spacer(Modifier.windowInsetsPadding(WindowInsets.systemBars.only(WindowInsetsSides.Top)))

            // Back arrow and the big title on one line («C · Dial»). The back arrow is carried over as the constant control
            // the inventory records (no long press: see AuraBackButton). Row 1037: the title stays in the content and leaves
            // with the scroll; no bar with the title appears at the top.
            if (!tvHome) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER, end = AURA_BITCHORD_GUTTER, top = 4.dp),
            ) {
                AuraBackButton(
                    onClick = { ActionLog.tap(ActionId.SETIDX_BACK); navController.navigateUp() },
                )
                Text(
                    text = tvGroup?.title ?: settingsWordText,
                    style = AuraType.ScreenTitle,
                    color = AuraPalette.OnGround,
                    modifier = Modifier.weight(1f),
                )
            }

            if (!tvHome && tvGroup == null) AuraSettingsSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                modifier = Modifier.padding(
                    start = AURA_BITCHORD_GUTTER,
                    end = AURA_BITCHORD_GUTTER,
                    top = 12.dp,
                ),
            )

            Spacer(Modifier.height(12.dp))

            if (tvGroup != null) {
                Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                    tvGroup.entries.forEachIndexed { index, entry ->
                        val selected = entry.route == tvSelection
                        AuraSettingsDialRow(
                            entry = entry,
                            first = index == 0,
                            last = index == tvGroup.entries.lastIndex,
                            selected = selected,
                            modifier = if (selected && !tvLanded && shownPage == entry.route) Modifier.tvInitialFocus() else Modifier,
                        )
                    }
                }
            } else if (searchQuery.isEmpty()) {
                // ── «C · Dial» (row 1111) ─────────────────────────────────────────────────────────
                AuraSettingsAccountCard(
                    title = accountTitle,
                    line = accountLine,
                    initial = if (signedIn) accountName.trim().firstOrNull()?.uppercaseChar()?.toString() else null,
                    imageUrl = if (signedIn) accountImageUrl else null,
                    accountLabel = accountsText,
                    selected = selectedPage != null && accountEntry.route == selectedPage,
                    onAccount = { ActionLog.tap(ActionId.SETIDX_GROUP); accountEntry.onClick() },
                    subscribeTitle = subscribeText,
                    subscribeLine = subscribeLine,
                    onSubscribe = subscribeEntry?.let { entry -> { ActionLog.tap(ActionId.SETIDX_GROUP); entry.onClick() } },
                    subscribeSelected = subscribeInPane,
                    modifier = Modifier.padding(horizontal = AURA_BITCHORD_GUTTER),
                )

                AuraSettingsDialLabel("Ajustes rápidos")
                // Three tiles side by side only while each keeps room for «Alto rendimiento» at the user's font size;
                // otherwise one under another (a narrow pane, a large font), the same for the two quality pickers.
                BoxWithConstraints(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                val fontScale = LocalDensity.current.fontScale
                val tilesSideBySide = (maxWidth - 16.dp) / 3 >= 88.dp * fontScale
                val pickersSideBySide = (maxWidth - 8.dp) / 2 >= 128.dp * fontScale
                Column {
                AuraSettingsQuickFlow(sideBySide = tilesSideBySide) { tileModifier ->
                    AuraSettingsQuickTile(
                        icon = R.drawable.offline,
                        label = "Sin conexión",
                        on = offlineMode,
                        onChange = onOfflineModeChange,
                        modifier = tileModifier,
                    )
                    AuraSettingsQuickTile(
                        icon = R.drawable.automation_slow_connecttion,
                        label = "Ahorro de datos",
                        on = dataSaverEnabled,
                        onChange = onDataSaverEnabledChange,
                        modifier = tileModifier,
                    )
                    AuraSettingsQuickTile(
                        icon = R.drawable.speed,
                        label = "Alto rendimiento",
                        on = highPerfMode,
                        onChange = onHighPerfModeChange,
                        modifier = tileModifier,
                    )
                }
                Spacer(Modifier.height(8.dp))
                AuraSettingsQuickFlow(sideBySide = pickersSideBySide) { pickerModifier ->
                    AuraSettingsQualityPicker(
                        label = stringResource(R.string.stream_quality_wifi),
                        level = wifiStreamQuality,
                        onLevel = onWifiStreamQualityChange,
                        modifier = pickerModifier,
                    )
                    AuraSettingsQualityPicker(
                        label = stringResource(R.string.stream_quality_mobile),
                        level = mobileStreamQuality,
                        onLevel = onMobileStreamQualityChange,
                        modifier = pickerModifier,
                    )
                }
                }
                }
                // The same note as Ajustes ▸ Reproductor: with data saver on, both networks get the saver pick whatever
                // is chosen here, so the choice is not a placebo without saying so.
                if (dataSaverEnabled) {
                    Text(
                        text = stringResource(R.string.stream_quality_forced_by_data_saver),
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                        modifier = Modifier.padding(start = AURA_BITCHORD_GUTTER + 6.dp, end = AURA_BITCHORD_GUTTER, top = 6.dp),
                    )
                }

                // ── The grouped index, all open ───────────────────────────────────────────────────
                groups.forEach { group ->
                    AuraSettingsDialLabel(group.title)
                    Column(Modifier.padding(horizontal = AURA_BITCHORD_GUTTER)) {
                        group.entries.forEachIndexed { index, entry ->
                            AuraSettingsDialRow(
                                entry = entry,
                                first = index == 0,
                                last = index == group.entries.lastIndex,
                                selected = selectedPage != null && entry.route == selectedPage,
                            )
                        }
                    }
                }
            } else {
                // ── Search ────────────────────────────────────────────────────────────────────────
                // Same two-tier behaviour as the classic screen: the index rows themselves, then every
                // individual sub-setting from the SHARED index. `getAllSearchableSettings()` is the one
                // and only source — this screen does not keep a second copy.
                val topMatches = (listOf(header) + groups).flatMap { group ->
                    group.entries
                        .filter {
                            settingsSearchFold(it.title).contains(searchLower) ||
                                settingsSearchFold(group.title).contains(searchLower) ||
                                group.formerTitles.any { former -> settingsSearchFold(former).contains(searchLower) }
                        }
                        .map { entry -> group.title to entry }
                }
                // Owner 2026-12-02: a search for a submenu («ecualizador», «sonido») lists everything inside it too — the
                // rows whose own title matches first, then the rest of that submenu's rows.
                // Row 1161: a choice of a picker (or a row of an inner sub-screen) is reached through the row that opens it, and a
                // search for that row lists its choices too.
                val searchIndex = getAllSearchableSettings()
                val openers = auraSettingsSearchOpeners(getSearchableSettingSubmenus())
                fun openerOf(entry: Triple<String, String, String>): String? =
                    auraSettingsSearchOpener(openers, entry.first, entry.second, entry.third)
                val subMatches = searchIndex.let { all ->
                    val byTitle = all.filter { settingsSearchFold(it.first).contains(searchLower) }
                    byTitle + all.filter {
                        it !in byTitle && (
                            settingsSearchFold(it.second).contains(searchLower) ||
                                openerOf(it)?.let { opener -> settingsSearchFold(opener).contains(searchLower) } == true
                            )
                    }
                }
                // Row 1161: each result says where it is, «Ajustes ▸ <row of this index> ▸ …».
                val indexLabels = (listOf(header) + groups).flatMap { it.entries }
                    .mapNotNull { entry -> auraSettingsRouteBase(entry.route)?.let { route -> route to entry.title } }
                    .toMap()
                val pageNames = auraSettingsSearchPageNames(searchIndex)

                if (topMatches.isEmpty() && subMatches.isEmpty()) {
                    Spacer(Modifier.height(32.dp))
                    Text(
                        text = noResultsText,
                        style = AuraType.MenuLabel,
                        color = AuraPalette.OnGroundMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AuraSpacing.Gutter),
                    )
                } else {
                    topMatches.forEach { (section, entry) ->
                        AuraSettingsIndexRow(
                            icon = AuraIcons.Search,
                            title = entry.title,
                            description = entry.description ?: section,
                            onClick = entry.onClick,
                        )
                    }
                    subMatches.forEach { entry ->
                        val (title, parentTitle, route) = entry
                        val opener = openerOf(entry)
                        // Row 1161: the row the jump looks for — the opener of a choice's submenu, else the result itself.
                        val jumpKey = opener ?: title
                        AuraSettingsIndexRow(
                            icon = AuraIcons.Search,
                            title = title,
                            description = auraSettingsSearchPath(route, parentTitle, opener, indexLabels, pageNames),
                            // P22D: open the screen scrolled to this exact row, and flash it.
                            // Two panes: the result's page replaces the page in the right pane (see replaceShownPage).
                            onClick = {
                                ActionLog.tap(ActionId.SETIDX_SEARCH_RESULT)
                                if (subscribeInPane) showSubscribe = false
                                replaceShownPage(route)
                                SettingsSearchJump.navigate(navController, view, route, jumpKey)
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(64.dp))
        }
    }

    if (tvHome) {
        // The ground reaches the top of the screen, under the bar (it stopped below it: the owner's black band).
        TvScaled {
            Box(Modifier.fillMaxSize().hiddenOnceLeft()) {
                Box(Modifier.tvBleedUnderTopBar().fillMaxSize().auraScreenBackground(bloom, intensity = 0.32f))
                AuraTvFocusScope {
                    TvSettingsHome(
                        title = settingsWordText,
                        searchField = { AuraSettingsSearchField(query = searchQuery, onQueryChange = { searchQuery = it }, modifier = it) },
                        results = if (searchQuery.isEmpty()) null else indexColumn,
                        onLeaveSearch = { searchQuery = "" },
                        themes = listOf(
                            TvSettingsTheme(
                                title = "Tu cuenta y ajustes rápidos",
                                icon = R.drawable.person,
                                color = AuraDialBlue,
                                imageUrl = if (signedIn) accountImageUrl else null,
                                rows = listOfNotNull(
                                    TvSettingsRow(accountTitle, accountLine, R.drawable.person, AuraDialBlue) {
                                        ActionLog.tap(ActionId.SETIDX_GROUP)
                                        accountEntry.onClick()
                                    },
                                    subscribeEntry?.let { entry ->
                                        TvSettingsRow(subscribeText, subscribeLine, R.drawable.crown, AuraDialOrange) {
                                            ActionLog.tap(ActionId.SETIDX_GROUP)
                                            entry.onClick()
                                        }
                                    },
                                    TvSettingsRow("Sin conexión", null, R.drawable.offline, AuraDialTeal, offlineMode) { onOfflineModeChange(!offlineMode) },
                                    TvSettingsRow("Ahorro de datos", null, R.drawable.automation_slow_connecttion, AuraDialGreen, dataSaverEnabled) {
                                        onDataSaverEnabledChange(!dataSaverEnabled)
                                    },
                                    TvSettingsRow("Alto rendimiento", null, R.drawable.speed, AuraDialYellow, highPerfMode) { onHighPerfModeChange(!highPerfMode) },
                                ),
                            ),
                        ) + tvGroups.map { group ->
                            val (icon, color) = when (group.title) {
                                groupPlayerSound -> R.drawable.graphic_eq to AuraDialRed
                                groupContentLyrics -> R.drawable.language to AuraDialBlue
                                groupAccounts -> R.drawable.sync to AuraDialGreen
                                listenTogetherText -> R.drawable.group to AuraDialPink
                                groupStorageBackup -> R.drawable.storage to AuraDialGrey
                                groupLookPrivacy -> R.drawable.palette to AuraDialIndigo
                                else -> R.drawable.info to AuraDialOrange
                            }
                            TvSettingsTheme(
                                title = group.title,
                                icon = icon,
                                color = color,
                                rows = group.entries.map { entry ->
                                    TvSettingsRow(entry.title, entry.description ?: entry.value, entry.icon, entry.iconFill) {
                                        ActionLog.tap(ActionId.SETIDX_GROUP)
                                        entry.onClick()
                                    }
                                },
                                picks = if (group.title != groupPlayerSound) emptyList() else listOf(
                                    Triple(R.string.stream_quality_wifi, wifiStreamQuality, onWifiStreamQualityChange),
                                    Triple(R.string.stream_quality_mobile, mobileStreamQuality, onMobileStreamQualityChange),
                                ).map { (label, level, onLevel) ->
                                    TvSettingsPick(
                                        label = stringResource(label),
                                        note = if (dataSaverEnabled) stringResource(R.string.stream_quality_forced_by_data_saver) else null,
                                        first = stringResource(R.string.stream_quality_high_short),
                                        second = stringResource(R.string.stream_quality_saver_short),
                                        firstChosen = level == NetworkStreamQuality.Level.HIGH,
                                        onPick = { high -> onLevel(if (high) NetworkStreamQuality.Level.HIGH else NetworkStreamQuality.Level.SAVER) },
                                    )
                                },
                            )
                        },
                    )
                }
            }
        }
        return
    }

    if (!twoPanes) {
        Box(
            Modifier
                .fillMaxSize()
                .auraScreenBackground(bloom, intensity = 0.32f) // render: `.bl { opacity:.32 }` on Ajustes
        ) {
            // Row 897: the index's rows draw the TV remote's ring (here and in the two-pane frame of every page).
            AuraTvFocusScope { indexColumn(Modifier.fillMaxSize()) }
        }
        return
    }

    // ── Two panes: the index on the left, the page on the right ──────────────────────────────────────
    // «Suscripción Pro» beside the index: the same screen, in the right pane (row 1136) or, on the TV and in the car, over
    // the whole window. The empty pointerInput takes every touch, so nothing underneath can be tapped; the BackHandler here
    // is composed after the page, so back closes this screen first even if the page has a back handler of its own.
    val subscribeScreen: @Composable () -> Unit = {
        Box(
            Modifier
                .fillMaxSize()
                .auraGroundFill()
                .pointerInput(Unit) {}
        ) {
            BackHandler { showSubscribe = false }
            androidx.compose.runtime.key(subscribeTap) {
                SubscriptionEntryScreen(
                    onActivated = { showSubscribe = false },
                    onBack = { showSubscribe = false },
                    openCheckoutOnStart = checkoutPending,
                )
            }
            SideEffect { checkoutPending = false }
        }
    }
    val paneWidthDp = auraPaneWidthDp()
    val indexWidth = auraSettingsIndexWidthDp(paneWidthDp).dp
    // Row 1150: the copy a pick leaves stops drawing as soon as the next one is on screen (see LocalAuraSettingsFrameLeft), so
    // only the right pane changes. Read when drawing: nothing recomposes for it.
    val left = LocalAuraSettingsFrameLeft.current
    Box(Modifier.fillMaxSize().drawWithContent { if (!left()) drawContent() }) {
        // Row 1213 (owner 2026-12-14, «todo tiene que coincidir»): one ground under both panes — every deep ground and bar plate
        // drawn here lights the ground the shell paints across the content pane (from the window's left edge), not its own pane.
        CompositionLocalProvider(LocalAuraSharedGroundWidth provides paneWidthDp.dp) {
        Row(
            Modifier
                .fillMaxSize()
                // `settings` paints its own ground, as it always did. A page already stands on the cover ground the shell
                // paints behind every settings page, so nothing is painted twice.
                .then(if (page == null) Modifier.auraScreenBackground(bloom, intensity = 0.32f) else Modifier)
                // Under «Suscripción Pro» over the window (below): still composed, out of TalkBack's reach.
                .then(if (showSubscribe && !screensInPane) Modifier.clearAndSetSemantics {} else Modifier)
        ) {
            // On the TV the list moves only when a row is cut: the TV's own pivot scrolled its title half off the screen.
            val bringIntoView = LocalBringIntoViewSpec.current
            CompositionLocalProvider(LocalBringIntoViewSpec provides if (tvShell) remember { TvWholeSpec(0f) } else bringIntoView) {
            AuraTvFocusScope {
                indexColumn(
                    Modifier
                        .width(indexWidth)
                        .fillMaxHeight()
                )
            }
            }
            Box(
                Modifier
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(AuraPalette.SurfaceLine)
            )
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                // The page lays itself out for the pane it is in, not for the whole window.
                CompositionLocalProvider(LocalContentPaneWidth provides (paneWidthDp.dp - indexWidth - 1.dp)) {
                    // Row 1136: under «Suscripción Pro» in this pane, the page stays composed, out of TalkBack's reach.
                    Box(Modifier.fillMaxSize().then(if (showSubscribe && screensInPane) Modifier.clearAndSetSemantics {} else Modifier)) {
                        if (page != null) page() else AuraSettingsPanePlaceholder()
                    }
                    if (showSubscribe && screensInPane) subscribeScreen()
                }
            }
        }
        // «Suscripción Pro» picked beside a page on the TV or in the car: the same full-window screen, drawn OVER the two
        // panes so the page on the right stays composed and keeps its scroll and state for when the user comes back.
        if (showSubscribe && !screensInPane) subscribeScreen()
        }
    }
}

/** Row 1150 on the TV's Ajustes: the copy a pick leaves stops drawing under the page that replaces it. Read when drawing. */
@Composable
private fun Modifier.hiddenOnceLeft(): Modifier {
    val left = LocalAuraSettingsFrameLeft.current
    return this.drawWithContent { if (!left()) drawContent() }
}

/** Review of row 1136: is the Ajustes index (`settings`) on the back stack? */
private fun NavController.hasSettingsBelow(): Boolean =
    currentBackStack.value.any { it.destination.route == AURA_SETTINGS_ROUTE }

/** Lower case without accents, so a search typed without tildes finds the row that has them. */
internal fun settingsSearchFold(text: String): String =
    java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD).replace(SETTINGS_SEARCH_MARKS, "").trim()

private val SETTINGS_SEARCH_MARKS = Regex("""\p{Mn}+""")

/** Two panes, on `settings` itself: the right pane says what it is for until a page is picked. */
@Composable
private fun AuraSettingsPanePlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(AuraSpacing.Gutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = AuraIcons.Settings,
            contentDescription = null,
            tint = AuraPalette.OnGroundFaint,
            modifier = Modifier.size(40.dp),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.settings_pane_pick),
            style = AuraType.MenuLabel,
            color = AuraPalette.OnGroundMuted,
            textAlign = TextAlign.Center,
        )
    }
}

/**
 * Row 1150: the two-pane index's one scroll state, kept in the view-model store of its owner entry. Review 2: the screen the
 * pages were opened from keeps it for the whole session, so when that visit ends the next one starts at the top ([restart]).
 */
private class AuraSettingsIndexScroll(initial: Int) : ViewModel() {
    var state = ScrollState(initial)
        private set

    fun restart() {
        state = ScrollState(0)
    }
}

/**
 * Row 1150: the scroll state every two-pane copy of the index shares — the one kept by the entry that
 * [auraSettingsIndexScrollOwner] names for this copy's entry, created from [initial] the first time. Off a back stack entry
 * (never in the app) this copy's own.
 *
 * Review 2: the owner's store is looked up ONCE per copy. A copy still drawing its exit while its owner is popped (two panes,
 * Inicio tapped on a page with `settings` under it) recomposes after the owner is destroyed, and reading a destroyed entry's
 * view models throws. When the last copy of a visit opened from another screen leaves ([auraSettingsIndexScrollRestarts]),
 * that screen's kept scroll starts again from the top.
 */
@Composable
private fun rememberAuraSettingsIndexScroll(navController: NavController, initial: () -> Int): ScrollState {
    val self = LocalViewModelStoreOwner.current as? NavBackStackEntry
    val owner = remember(navController, self) {
        val stack = navController.currentBackStack.value
        stack.getOrNull(auraSettingsIndexScrollOwner(stack.map { it.destination.route }, stack.indexOfFirst { it.id == self?.id }))
    } ?: return remember { ScrollState(initial()) }
    val holder = remember(owner) {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AuraSettingsIndexScroll(initial()) as T
        }
        ViewModelProvider(owner, factory)[INDEX_KEY_SCROLL, AuraSettingsIndexScroll::class.java]
    }
    DisposableEffect(holder) {
        onDispose {
            val stack = navController.currentBackStack.value
            if (auraSettingsIndexScrollRestarts(stack.map { it.destination.route }, stack.indexOfFirst { it.id == owner.id })) {
                holder.restart()
            }
        }
    }
    return holder.state
}

/** How long the picked row of a theme may take the remote as its page opens on the TV (`tvInitialFocus` tries for one second). */
private const val TV_SETTINGS_LANDING_MS = 1_100L

private const val INDEX_KEY_QUERY = "aura_settings_index_query"
private const val INDEX_KEY_SCROLL = "aura_settings_index_scroll"

/**
 * One value of the index (search text, open group). With the `settings` entry's saved state ([shared]) every copy of the
 * index — `settings` and each page of the two-pane Ajustes — starts from the latest value and writes back after each
 * composition, so picking a page keeps the search and the open group; the entry's saved state also survives the app being
 * closed by the system. With no `settings` entry (a page opened straight from elsewhere) it is this copy's own saved value,
 * starting at [initial].
 */
@Composable
private fun <T> rememberAuraSettingsIndexValue(
    shared: androidx.lifecycle.SavedStateHandle?,
    key: String,
    initial: T,
    /** When set, the value this copy starts from whatever the shared state says (see the open group). */
    prefer: T? = null,
): androidx.compose.runtime.MutableState<T> {
    val state = if (shared != null) {
        remember(shared) { mutableStateOf(prefer ?: if (shared.contains(key)) shared.get<T>(key) as T else initial) }
    } else {
        rememberSaveable { mutableStateOf(initial) }
    }
    SideEffect { shared?.set(key, state.value) }
    return state
}

// ── Model ─────────────────────────────────────────────────────────────────────────────────────────

/**
 * One navigable destination. [onClick] is the classic screen's own lambda — never a reimplementation. [route] is set (by
 * `opensPage`) when the entry opens a settings page: the two-pane index highlights the entry while that page is shown.
 * [icon], [iconFill] and [value] are how «C · Dial» draws it (set by [dial]).
 */
private class AuraSettingsEntry(
    val title: String,
    val description: String? = null,
    val route: String? = null,
    @DrawableRes val icon: Int = R.drawable.settings,
    val iconFill: Color = AuraDialGrey,
    val value: String? = null,
    val onClick: () -> Unit,
)

/** «C · Dial»: the entry's icon, the colour of its square and its value on the right. Called after `opensPage`. */
private fun AuraSettingsEntry.dial(@DrawableRes icon: Int, fill: Color, value: String? = null): AuraSettingsEntry =
    AuraSettingsEntry(title, description, route, icon, fill, value, onClick)

/** One heading of the index and every destination under it (all shown: nothing folds in «C · Dial»). */
private class AuraSettingsGroup(
    val title: String,
    val entries: List<AuraSettingsEntry>,
    /** The names this group had before «C · Dial», so a search for them still lists its rows. */
    val formerTitles: List<String> = emptyList(),
)

/** The icon squares' colours, the mock's (fixed: they name a destination, never the cover). */
internal val AuraDialRed = Color(0xFFE5484D)
internal val AuraDialOrange = Color(0xFFFF9F1C)
private val AuraDialYellow = Color(0xFFE8A800)
internal val AuraDialGreen = Color(0xFF22A55B)
internal val AuraDialTeal = Color(0xFF14B8A6)
internal val AuraDialCyan = Color(0xFF0EA5E9)
internal val AuraDialBlue = Color(0xFF2563EB)
internal val AuraDialIndigo = Color(0xFF5B5BD6)
private val AuraDialPurple = Color(0xFF7C3AED)
private val AuraDialPink = Color(0xFFE0245E)
internal val AuraDialGrey = Color(0xFF8E8E93)

/** Row 1113: the squares of the Ajustes pages' rows (`Material3SettingsGroup.kt`), the same colours, grey left out. */
internal val AuraDialSquareColors: List<Color> = listOf(
    AuraDialRed, AuraDialOrange, AuraDialYellow, AuraDialGreen, AuraDialTeal,
    AuraDialCyan, AuraDialBlue, AuraDialIndigo, AuraDialPurple, AuraDialPink,
)

/** The chosen quality: a white pill with dark ink, as the Historial dial. */
internal val AuraDialOnFill = Color.White.copy(alpha = 0.92f)
internal val AuraDialOnInk = Color(0xFF111111)

/** The account's initial and «Suscripción Pro»'s crown, the mock's gradients. */
private val AuraDialAvatarBrush = Brush.linearGradient(listOf(Color(0xFFF59E7A), Color(0xFFB4456A)))
private val AuraDialCrownBrush = Brush.linearGradient(listOf(Color(0xFFFFD76A), Color(0xFFD99A1E)))
private val AuraDialCrownInk = Color(0xFF1B1405)

/** Where a row's hairline starts: after the icon square (12 + 30 + 12). */
internal val AuraDialDividerInset = 54.dp

/** «Hace un momento / 5 min / 3 h / 2 días», as the sync screen writes the last sync (no ticking here: read when drawn). */
private fun settingsSyncAgo(elapsedMs: Long): String {
    val diff = elapsedMs.coerceAtLeast(0L)
    return when {
        diff < 60_000L -> "hace un momento"
        diff < 3_600_000L -> "hace ${diff / 60_000L} min"
        diff < 86_400_000L -> "hace ${diff / 3_600_000L} h"
        diff < 2 * 86_400_000L -> "hace 1 día"
        else -> "hace ${diff / 86_400_000L} días"
    }
}

// ── Rows ──────────────────────────────────────────────────────────────────────────────────────────

/** A group's heading in «C · Dial»: small capitals in grey over its glass group, as Radio, Historial and Sin conexión. */
@Composable
internal fun AuraSettingsDialLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = AuraType.RowSubtitle.copy(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp),
        color = AuraPalette.OnGroundMuted,
        maxLines = 2,
        overflow = AuraDefaultOverflow,
        modifier = Modifier
            .padding(start = AURA_BITCHORD_GUTTER + 6.dp, end = AURA_BITCHORD_GUTTER + 6.dp, top = 16.dp, bottom = 7.dp)
            .semantics { heading() },
    )
}

/** A destination's coloured square with its white icon. */
@Composable
internal fun AuraSettingsDialSquare(@DrawableRes icon: Int, fill: Color) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(30.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(fill),
    ) {
        Icon(painter = painterResource(icon), contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

/**
 * One destination in its glass group: the coloured square, the label (two lines at most, row 858) with its description,
 * the value on the right when there is one, and a chevron. The whole row is the 48 dp touch target.
 */
@Composable
private fun AuraSettingsDialRow(
    entry: AuraSettingsEntry,
    first: Boolean,
    last: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val tvShell = rememberIsTvShell()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .auraGlassSegment(first = first, last = last, dividerInset = AuraDialDividerInset)
            .auraTvRing(AuraShapes.Highlight)
            .clip(auraSettingsSegmentShape(first, last))
            .auraSettingsSelected(selected)
            .clickable(onClickLabel = entry.title, role = Role.Button) {
                ActionLog.tap(ActionId.SETIDX_GROUP)
                entry.onClick()
            }
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
    ) {
        AuraSettingsDialSquare(entry.icon, entry.iconFill)
        Spacer(Modifier.width(12.dp))
        // With a large font the value goes under the title: on the right it would leave the title a few letters wide.
        val valueBelow = LocalDensity.current.fontScale >= 1.3f
        Column(Modifier.weight(1f)) {
            Text(
                text = entry.title,
                style = AuraType.RowTitle,
                color = AuraPalette.OnGround,
                // Row 858: «Estado y programación de la sincronización» does not fit one line on a ~360 dp cover screen.
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
            if (entry.value != null && valueBelow) {
                Text(
                    text = entry.value,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
            if (entry.description != null) {
                Text(
                    text = entry.description,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    // Never cut on the TV.
                    maxLines = if (tvShell) Int.MAX_VALUE else 2,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        if (entry.value != null && !valueBelow) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = entry.value,
                style = AuraType.RowSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
                modifier = Modifier.widthIn(max = 120.dp),
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = AuraIcons.ChevronRight,
            contentDescription = null,
            tint = AuraPalette.OnGroundDisabled,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * The glass card at the top of «C · Dial»: the account row (it opens Ajustes ▸ Cuentas, as the «Cuentas» row did) and,
 * when [onSubscribe] is set — the same gate as always, row 24 —, «Suscripción Pro» with its «Suscribirme» pill. The pill
 * is drawn inside the row: the whole row opens the same subscription screen, one touch target and one TalkBack stop.
 */
@Composable
private fun AuraSettingsAccountCard(
    title: String,
    line: String,
    initial: String?,
    imageUrl: String?,
    accountLabel: String,
    selected: Boolean,
    onAccount: () -> Unit,
    subscribeTitle: String,
    subscribeLine: String,
    onSubscribe: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** Review of row 1136: «Suscripción Pro» is open in the right pane. */
    subscribeSelected: Boolean = false,
) {
    Column(modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .auraGlassSegment(first = true, last = onSubscribe == null, dividerInset = 76.dp)
                .auraTvRing(AuraShapes.Highlight)
                .clip(auraSettingsSegmentShape(first = true, last = onSubscribe == null))
                .auraSettingsSelected(selected)
                .clickable(onClickLabel = accountLabel, role = Role.Button, onClick = onAccount)
                .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .then(if (initial != null) Modifier.background(AuraDialAvatarBrush) else Modifier.background(AuraDialGrey))
                    .clearAndSetSemantics {},
            ) {
                if (initial != null) {
                    Text(
                        text = initial,
                        style = AuraType.RowTitle.copy(fontSize = 22.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                } else {
                    Icon(
                        painter = painterResource(R.drawable.person),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
                if (imageUrl != null) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = AuraType.RowTitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraPalette.OnGround,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
                Text(
                    text = line,
                    style = AuraType.RowSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = AuraIcons.ChevronRight,
                contentDescription = null,
                tint = AuraPalette.OnGroundDisabled,
                modifier = Modifier.size(18.dp),
            )
        }
        if (onSubscribe != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .auraGlassSegment(first = false, last = true)
                    .auraTvRing(AuraShapes.Highlight)
                    .then(
                        if (subscribeSelected) {
                            Modifier.clip(auraSettingsSegmentShape(first = false, last = true)).auraSettingsSelected(true)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(onClickLabel = subscribeTitle, role = Role.Button, onClick = onSubscribe)
                    .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
                    .padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(30.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(AuraDialCrownBrush),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.crown),
                        contentDescription = null,
                        tint = AuraDialCrownInk,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = subscribeTitle,
                        style = AuraType.RowTitle,
                        color = AuraPalette.OnGround,
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                    )
                    Text(
                        text = subscribeLine,
                        style = AuraType.RowSubtitle,
                        color = AuraPalette.OnGroundMuted,
                        maxLines = 2,
                        overflow = AuraDefaultOverflow,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Suscribirme",
                    style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.Bold),
                    color = AuraDialOnInk,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(Color.White)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/**
 * One tile of «AJUSTES RÁPIDOS»: a switch (TalkBack reads it as one) over an existing preference; lit with the accent while
 * on. Two lines and a shrinking label keep «Alto rendimiento» whole on a narrow pane or with a large font.
 */
/** The quick tiles or pickers side by side (equal widths) or, when they would cut their words, one under another. */
@Composable
internal fun AuraSettingsQuickFlow(sideBySide: Boolean, content: @Composable (Modifier) -> Unit) {
    if (sideBySide) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.weight(1f)) }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { content(Modifier.fillMaxWidth()) }
    }
}

@Composable
internal fun AuraSettingsQuickTile(
    @DrawableRes icon: Int,
    label: String,
    on: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(3.dp),
        modifier = modifier
            .heightIn(min = 76.dp)
            .auraTvRing(shape)
            .clip(shape)
            .background(if (on) AuraPalette.Teal.copy(alpha = 0.22f) else AuraPalette.CardFill)
            .border(1.dp, if (on) AuraPalette.Teal.copy(alpha = 0.55f) else AuraPalette.SurfaceLine, shape)
            .toggleable(value = on, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 9.dp, vertical = 8.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.14f)),
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (on) AuraPalette.Teal else AuraPalette.OnGround,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.Bold),
            color = AuraPalette.OnGround,
            // Two lines always, so the three tiles keep one height whichever label wraps.
            minLines = 2,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = AuraType.RowSubtitle.fontSize),
        )
        Text(
            text = if (on) "Activado" else "Desactivado",
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            maxLines = 1,
            overflow = AuraDefaultOverflow,
            autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = AuraType.RowSubtitle.fontSize),
        )
    }
}

/**
 * «Calidad con Wi-Fi» / «… datos móviles»: the two levels the app has ([NetworkStreamQuality.Level], registry row 811) as a
 * segmented control of radio buttons; the chosen one is the white pill. Each option is a 48 dp target.
 */
@Composable
private fun AuraSettingsQualityPicker(
    label: String,
    level: NetworkStreamQuality.Level,
    onLevel: (NetworkStreamQuality.Level) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val trackShape = RoundedCornerShape(10.dp)
    val cellShape = RoundedCornerShape(8.dp)
    val options = listOf(
        NetworkStreamQuality.Level.HIGH to stringResource(R.string.stream_quality_high_short),
        NetworkStreamQuality.Level.SAVER to stringResource(R.string.stream_quality_saver_short),
    )
    Column(
        modifier = modifier
            .clip(shape)
            .background(AuraPalette.CardFill)
            .border(1.dp, AuraPalette.SurfaceLine, shape)
            .padding(7.dp),
    ) {
        Text(
            text = label,
            style = AuraType.RowSubtitle,
            color = AuraPalette.OnGroundMuted,
            // Two lines always, so both pickers put their control at the same height («… datos móviles» wraps).
            minLines = 2,
            maxLines = 2,
            overflow = AuraDefaultOverflow,
            modifier = Modifier.padding(start = 3.dp, end = 3.dp, bottom = 5.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .clip(trackShape)
                .background(Color.Black.copy(alpha = 0.22f))
                .padding(2.dp)
                .selectableGroup(),
        ) {
            options.forEach { (option, text) ->
                val chosen = option == level
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .auraTvRing(cellShape)
                        .clip(cellShape)
                        .then(if (chosen) Modifier.background(AuraDialOnFill) else Modifier)
                        .selectable(selected = chosen, role = Role.RadioButton, onClick = { onLevel(option) })
                        .semantics { contentDescription = "$text, $label" }
                        .heightIn(min = AuraSpacing.MinTouchTarget)
                        .padding(horizontal = 2.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = text,
                        style = AuraType.RowSubtitle.copy(fontWeight = FontWeight.SemiBold),
                        color = if (chosen) AuraDialOnInk else AuraPalette.OnGround.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = AuraDefaultOverflow,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = AuraType.RowSubtitle.fontSize),
                    )
                }
            }
        }
    }
}

/** A search result: the index row the search lists (an index entry or a sub-setting of the shared index). */
@Composable
private fun AuraSettingsIndexRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String? = null,
    onClick: () -> Unit,
) {
    val tvShell = rememberIsTvShell()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .then(if (tvShell) Modifier.tvWholeInView() else Modifier)
            .auraTvRing(AuraShapes.Highlight)
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .padding(horizontal = AuraSpacing.Gutter, vertical = 11.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = AuraPalette.OnGround.copy(alpha = 0.75f),
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.MenuLabel,
                color = AuraPalette.OnGround,
                // Names are whole on the TV; only a result that is a whole paragraph ends in «…».
                maxLines = if (tvShell) 3 else 1,
                overflow = AuraDefaultOverflow,
            )
            if (description != null) {
                Text(
                    text = description,
                    style = AuraType.CalloutSubtitle,
                    color = AuraPalette.OnGroundMuted,
                    maxLines = 2,
                    overflow = AuraDefaultOverflow,
                )
            }
        }
        Icon(
            imageVector = AuraIcons.ChevronRight,
            contentDescription = null,
            tint = AuraPalette.OnGroundDisabled,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Two panes: the index row of the page shown on the right wears a teal wash and says it is the selected one (TalkBack).
 * Every other row — and every row on a phone, where nothing is ever selected — is untouched.
 */
@Composable
/** The corners of a row inside a glass group ([auraGlassSegment]): the selected wash and the ripple stay inside them. */
internal fun auraSettingsSegmentShape(first: Boolean, last: Boolean): RoundedCornerShape = RoundedCornerShape(
    topStart = if (first) AuraGlassCorner else 0.dp,
    topEnd = if (first) AuraGlassCorner else 0.dp,
    bottomStart = if (last) AuraGlassCorner else 0.dp,
    bottomEnd = if (last) AuraGlassCorner else 0.dp,
)

private fun Modifier.auraSettingsSelected(selected: Boolean): Modifier =
    if (!selected) this else this
        .background(AuraPalette.Teal.copy(alpha = 0.14f))
        .semantics { this.selected = true }

// ── Search field ──────────────────────────────────────────────────────────────────────────────────

/**
 * Render: `padding:8px 11px; border-radius:11px; background:rgba(255,255,255,.07);
 * border:1px solid rgba(255,255,255,.1)`, a 14 px search glyph at opacity .5 and the placeholder
 * "Buscar un ajuste" at opacity .42.
 */
@Composable
private fun AuraSettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(15.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(AuraPalette.SurfaceFill, shape)
            .border(1.dp, AuraPalette.SurfaceLine, shape)
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .padding(start = 15.dp, end = 4.dp),
    ) {
        Icon(
            imageVector = AuraIcons.Search,
            contentDescription = null,
            tint = AuraPalette.OnGroundFaint,
            modifier = Modifier.size(20.dp),
        )
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = "Buscar un ajuste",
                    style = AuraType.MenuLabel,
                    color = AuraPalette.OnGroundGhost,
                    maxLines = 1,
                    overflow = AuraDefaultOverflow,
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = AuraType.MenuLabel.copy(color = AuraPalette.OnGround),
                cursorBrush = SolidColor(AuraPalette.Teal),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().auraTvRing(AuraShapes.Highlight),
            )
        }
        if (query.isNotEmpty()) {
            AuraIconButton(
                icon = AuraIcons.Plus,
                contentDescription = stringResource(R.string.search_clear_query),
                onClick = { ActionLog.tap(ActionId.SETIDX_SEARCH_CLEAR); onQueryChange("") },
                size = 18.dp,
                tint = AuraPalette.OnGroundMuted,
                modifier = Modifier.rotate(45f), // the render has no × glyph; a rotated + is one
            )
        }
    }
}

// ── Back ──────────────────────────────────────────────────────────────────────────────────────────

/**
 * Back. Deliberately NO long-press handler: it used to mirror the classic top bar's hidden
 * long-press-to-home, which silently popped the user's whole chain to a tab root and has been
 * removed everywhere. With no handler the long press falls through to [onClick], so a slow tap
 * behaves like a normal tap instead of teleporting the user to Home.
 */
@Composable
private fun AuraBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(AuraSpacing.MinTouchTarget)
            .auraTvRing(AuraShapes.Pill, scaleFocused = 1.06f)
            .clip(AuraShapes.Pill)
            // «C · Dial»: the glass circle of the mock.
            .background(AuraPalette.SurfaceFill)
            .border(1.dp, AuraPalette.SurfaceLine, AuraShapes.Pill)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.cd_back),
                onClick = onClick,
            )
            .auraButtonName(stringResource(R.string.cd_back)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = AuraIcons.ChevronRight,
            contentDescription = null,
            tint = AuraPalette.OnGroundMuted,
            modifier = Modifier
                .size(22.dp)
                .rotate(180f),
        )
    }
}
