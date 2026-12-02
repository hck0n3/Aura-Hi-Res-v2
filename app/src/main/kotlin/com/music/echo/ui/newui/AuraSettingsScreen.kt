package iad1tya.echo.music.ui.newui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.LocalPlayerAwareWindowInsets
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.navigateAsTab
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.NewUiEnabledKey
import iad1tya.echo.music.license.LicenseLogic
import iad1tya.echo.music.license.LicenseManager
import iad1tya.echo.music.license.SubscriptionEntryScreen
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.ui.screens.settings.getAllSearchableSettings
import iad1tya.echo.music.ui.utils.LocalContentPaneWidth
import iad1tya.echo.music.ui.utils.SettingsSearchJump
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.ui.utils.auraTvRing
import iad1tya.echo.music.ui.utils.tvFocusRestorer
import iad1tya.echo.music.ui.utils.AuraTvFocusScope

/**
 * # Ajustes — "Interfaz nueva"
 *
 * The grouped settings index of the reference render (`8-DISENO-REAL-con-iconos.html`, the "Ajustes"
 * cell): screen title, a "Buscar un ajuste" field, seven teal-iconed groups with a chevron, and the
 * violet "Interfaz nueva" callout that switches the whole beta back off.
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
 * ## The one deviation from the render, stated out loud
 * The render draws seven groups. Four classic destinations — Apariencia, Estadísticas, Registros and
 * Acerca de — belong to none of those seven, and burying them under an unrelated header would be worse
 * than showing them. They sit in a trailing **MÁS** section, using the render's own section-label
 * vocabulary (the merged player menu groups its leftovers under "MÁS" too). Seven groups, then MÁS.
 *
 * ## Escape hatch
 * The "Interfaz nueva" switch is duplicated here on purpose — the identical switch also lives in the
 * classic screen. Whichever UI is showing, the way back is on screen. It writes ONE boolean
 * ([NewUiEnabledKey]) and touches nothing else.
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
    val selectedPage = if (twoPanes) selection else null

    // ── Suscripción Pro ───────────────────────────────────────────────────────────────────────────
    // Identical to the classic screen: an inline sub-screen (not a route) that presents the existing,
    // already-audited subscription entry flow. Nothing about the licence/grace/subscription logic is
    // touched here — this only shows it.
    var showSubscribe by rememberSaveable { mutableStateOf(false) }
    val subState = remember { LicenseManager.lastResolvedState(context) }
    val showSubscribeEntry = BuildConfig.REQUIRE_SUBSCRIPTION &&
        subState != LicenseLogic.AppState.SUBSCRIPTION_ACTIVE
    BackHandler(showSubscribe) { showSubscribe = false }
    // Two panes with a page on the right: shown over the panes instead (at the end), so the page is not thrown away.
    if (showSubscribe && page == null) {
        SubscriptionEntryScreen(
            onActivated = { showSubscribe = false },
            onBack = { showSubscribe = false },
        )
        return
    }

    // The search text and the open group belong to Ajustes, not to one route: with two panes every page has its own copy of
    // the index, so they live in the `settings` entry's saved state and each copy starts from there (see the helper).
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
    val groupBackupMigration = "Copias y migración"

    val noResultsText = stringResource(R.string.settings_search_no_results, searchQuery)
    val view = LocalView.current

    // Wording taken verbatim from the reference render — do not paraphrase.
    val newUiText = "Interfaz nueva"
    val newUiSubtitle = "Apágala y vuelve a la clásica"
    val (newUiEnabled, onNewUiEnabledChange) = rememberPreference(NewUiEnabledKey, defaultValue = true)

    // ── Two panes (row 873) ───────────────────────────────────────────────────────────────────────
    // A page picked while another page is in the right pane REPLACES it: the pages above `settings` are popped first, so
    // back leaves the page instead of walking through every page visited. With no `settings` below (a page opened straight
    // from elsewhere) only the shown page is popped. Off a two-pane page — a phone, or `settings` itself — nothing happens
    // here and the row navigates exactly as it always did. Pages that keep their own full screen are never replaced.
    fun replaceShownPage(target: String) {
        if (shownPage == null || auraSettingsPaneSelectionOf(target) == null) return
        if (!navController.popBackStack(AURA_SETTINGS_ROUTE, inclusive = false)) navController.popBackStack()
    }

    // Marks an entry as opening the settings page [route] (it is highlighted while that page is shown), and makes it
    // replace the page in the right pane. The entry's own lambda is still what navigates. Picking the page that is already
    // shown does nothing.
    fun AuraSettingsEntry.opensPage(route: String): AuraSettingsEntry {
        val open = onClick
        return AuraSettingsEntry(title, description, route) {
            if (shownPage != route) {
                replaceShownPage(route)
                open()
            }
        }
    }

    // ── The index ─────────────────────────────────────────────────────────────────────────────────
    val groups = buildList {
        add(
            AuraSettingsGroup(
                icon = AuraIcons.Equalizer,
                title = groupPlayerSound,
                entries = listOf(
                    AuraSettingsEntry(playerText) { navController.navigate("settings/player") }.opensPage("settings/player"),
                    AuraSettingsEntry(soundText) { navController.navigate("settings/sound") }.opensPage("settings/sound"),
                    AuraSettingsEntry(performanceText) { navController.navigate("settings/performance") }
                        .opensPage("settings/performance"),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                icon = AuraIcons.Lyrics,
                title = groupContentLyrics,
                entries = listOf(
                    AuraSettingsEntry(contentText) { navController.navigate("settings/content") }.opensPage("settings/content"),
                    AuraSettingsEntry(aiLyricsText) { navController.navigate("settings/ai") }.opensPage("settings/ai"),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                icon = AuraIcons.Artist,
                title = groupAccounts,
                entries = buildList {
                    if (showSubscribeEntry) {
                        add(
                            AuraSettingsEntry(
                                title = subscribeText,
                                description = "Suscríbete o ingresa tu clave de licencia",
                            ) { showSubscribe = true }
                        )
                    }
                    add(AuraSettingsEntry(accountsText) { navController.navigate("settings/accounts") }.opensPage("settings/accounts"))
                    // Row 858: the sync status/schedule screen had no row in Ajustes (only the account sheet).
                    // Shown signed out too: that screen explains the sign-in and offers it.
                    add(
                        AuraSettingsEntry(
                            title = "Estado y programación de la sincronización",
                            description = "Cada 3 días por defecto, o elige cuándo",
                        ) { navController.navigate("settings/ytm_sync") }
                            .opensPage("settings/ytm_sync")
                    )
                    add(
                        AuraSettingsEntry(scrobblingText, description = "Last.fm & ListenBrainz") {
                            navController.navigate("settings/lastfm")
                        }.opensPage("settings/lastfm")
                    )
                    // Row 890: the private cloud (OneDrive and Dropbox).
                    add(
                        AuraSettingsEntry(cloudText, description = cloudDescText) {
                            navController.navigate("settings/cloud")
                        }.opensPage("settings/cloud")
                    )
                },
            )
        )
        add(
            AuraSettingsGroup(
                icon = AuraIcons.Download,
                title = storageText,
                entries = listOf(
                    AuraSettingsEntry(storageText) { navController.navigate("settings/storage") }.opensPage("settings/storage"),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                icon = AuraIcons.People,
                title = listenTogetherText,
                entries = listOf(
                    // The classic row: opens the Listen Together MAIN screen.
                    // navigateAsTab, NOT navigate: "listen_together" is a TOP-LEVEL destination, and under
                    // the new shell so is "settings". Pushing one raw on top of the other stacks two
                    // top-level entries, and the next tab tap pops BOTH as one saved deque keyed by the
                    // deepest — after which tapping Ajustes restores that deque and lands on Escuchar
                    // juntos instead, for the rest of the session. That matters more here than anywhere:
                    // Ajustes is where the "Interfaz nueva" switch lives, so poisoning that cell takes the
                    // only door back to the classic app with it.
                    AuraSettingsEntry(listenTogetherText) {
                        navController.navigateAsTab(Screens.ListenTogether.route)
                    },
                    // The gap this beta closes: the SETTINGS screen of Listen Together, which 31 entries
                    // of the search index already point at but which had no index row anywhere.
                    AuraSettingsEntry(settingsWordText) {
                        navController.navigate("settings/integrations/listen_together")
                    }.opensPage("settings/integrations/listen_together"),
                    // Row 528: pairs the user's own devices (shuffle, hand-off, lists) through their Worker.
                    AuraSettingsEntry(deviceSyncText) {
                        navController.navigate("settings/device_sync")
                    }.opensPage("settings/device_sync"),
                    // Phase A/B of the Worker plan: remote switches, notices and one-tap diagnostics (off until an address is set).
                    AuraSettingsEntry(auraServicesText) {
                        navController.navigate("settings/aura_services")
                    }.opensPage("settings/aura_services"),
                ),
            )
        )
        add(
            AuraSettingsGroup(
                icon = AuraIcons.Album,
                title = groupBackupMigration,
                entries = listOf(
                    AuraSettingsEntry(backupText) { navController.navigate("settings/backup_restore") }
                        .opensPage("settings/backup_restore"),
                    AuraSettingsEntry(migrateText) { navController.navigate("migration") },
                ),
            )
        )
        add(
            AuraSettingsGroup(
                icon = AuraIcons.Settings,
                title = privacyText,
                entries = listOf(
                    AuraSettingsEntry(privacyText) { navController.navigate("settings/privacy") }.opensPage("settings/privacy"),
                ),
            )
        )
    }

    // Destinations that belong to none of the render's seven groups. See the KDoc.
    val more = listOf(
        AuraSettingsGroup(
            icon = AuraIcons.Settings,
            title = appearanceText,
            entries = listOf(
                AuraSettingsEntry(appearanceText) { navController.navigate("settings/appearance") }
                    .opensPage("settings/appearance"),
            ),
        ),
        AuraSettingsGroup(
            icon = AuraIcons.Equalizer,
            title = statsText,
            entries = listOf(AuraSettingsEntry(statsText) { navController.navigate("stats") }),
        ),
        AuraSettingsGroup(
            icon = AuraIcons.Lyrics,
            title = logsText,
            entries = listOf(
                AuraSettingsEntry(logsText, description = logsDescText) {
                    navController.navigate("settings/logs")
                }.opensPage("settings/logs")
            ),
        ),
        AuraSettingsGroup(
            icon = AuraIcons.Share,
            title = stringResource(R.string.feedback_title),
            entries = listOf(
                AuraSettingsEntry(
                    title = stringResource(R.string.feedback_title),
                    description = stringResource(
                        R.string.feedback_settings_desc,
                        iad1tya.echo.music.utils.SupportContact.EMAIL,
                    ),
                ) { navController.navigate("settings/feedback") }.opensPage("settings/feedback"),
            ),
        ),
        AuraSettingsGroup(
            icon = AuraIcons.Album,
            title = aboutText,
            entries = listOf(
                // Row 348 (C2 audit): «Actualizaciones» was reachable only from the account sheet (avatar);
                // the settings index — classic and Aura — had no row for it.
                AuraSettingsEntry(
                    title = "Actualizaciones",
                    description = "Cambios de esta versión y nuevas actualizaciones",
                ) { navController.navigate("settings/update") }.opensPage("settings/update"),
                AuraSettingsEntry(aboutText) { navController.navigate("settings/about") }.opensPage("settings/about"),
            ),
        ),
    )

    // Only one group is open at a time — a settings index that can be fully unfolded is a wall of rows.
    // Two panes: a page opened straight from elsewhere starts with its own group open, so its row is visible.
    val selectedGroup = selectedPage?.let { selected ->
        (groups + more).firstOrNull { group -> group.entries.any { it.route == selected } }?.title
    }
    // Owner 2026-12-02 (Fold unfolded: «al tocar el contenido del submenú desplegable se cierra todo el submenú y me abre lo
    // que toqué»): with two panes, the index next to a page always starts with THAT page's group open and its row marked, so
    // picking a row of an open submenu never closes it.
    var expandedGroup by rememberAuraSettingsIndexValue(
        sharedIndexState, INDEX_KEY_EXPANDED, selectedGroup, prefer = selectedGroup.takeIf { twoPanes },
    )

    val playerConnection = LocalPlayerConnection.current
    val mediaMetadata by playerConnection?.mediaMetadata?.collectAsState()
        ?: remember { mutableStateOf(null) }
    val bloom = rememberAuraBloom(mediaMetadata?.id)
    // Two panes: every page has its own copy of the index, so the index's scroll is shared like the search text — each copy
    // starts where the last one was left and stores where it stops (at the end of each gesture or fling, not per frame).
    // A phone keeps its one plain scroll state.
    val sharedScroll = sharedIndexState?.takeIf { twoPanes }
    // Two panes: plain remember, not the entry's own saveable scroll, so going back to a page restores the shared place
    // instead of the one that copy had before (registry row 873).
    val scrollState = if (sharedScroll != null) {
        remember(sharedScroll) { ScrollState(sharedScroll.get<Int>(INDEX_KEY_SCROLL) ?: 0) }
    } else {
        rememberScrollState()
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
                        if (twoPanes) WindowInsetsSides.Start + WindowInsetsSides.Bottom
                        else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                    )
                )
                // Row 897: coming back from the page on the right, the remote lands on the row it left. BEFORE the
                // scroll: a focus restorer only configures the next focus target down the chain (the scroll's group).
                .tvFocusRestorer()
                .verticalScroll(scrollState)
        ) {
            Spacer(
                Modifier.windowInsetsPadding(
                    if (twoPanes) WindowInsets.systemBars.only(WindowInsetsSides.Top)
                    else LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)
                )
            )

            // Back arrow. The render does not draw one (it draws the app-wide bottom bar instead, which
            // this screen does not own), but the inventory records it as a constant control WITH a
            // long-press that jumps home — so it is carried over rather than dropped.
            AuraBackButton(
                onClick = { ActionLog.tap(ActionId.SETIDX_BACK); navController.navigateUp() },
                modifier = Modifier.padding(start = AuraSpacing.Gutter - 14.dp, top = 4.dp),
            )

            Text(
                text = settingsWordText,
                style = AuraType.ScreenTitle,
                color = AuraPalette.OnGround,
                modifier = Modifier.padding(
                    start = AuraSpacing.Gutter,
                    end = AuraSpacing.Gutter,
                    top = 6.dp,
                ),
            )

            AuraSettingsSearchField(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                modifier = Modifier.padding(
                    start = AuraSpacing.Gutter,
                    end = AuraSpacing.Gutter,
                    top = 15.dp,
                ),
            )

            Spacer(Modifier.height(18.dp))

            if (searchQuery.isEmpty()) {
                // ── The grouped index ─────────────────────────────────────────────────────────────
                groups.forEach { group ->
                    AuraSettingsGroupRow(
                        group = group,
                        expanded = expandedGroup == group.title,
                        onToggle = {
                            expandedGroup = if (expandedGroup == group.title) null else group.title
                        },
                        selectedRoute = selectedPage,
                    )
                }

                AuraMenuGroupLabel("MÁS")
                // Row 857: «Acerca de» holds two rows, so it is not `single` — a no-op toggle here left it shut.
                more.forEach { group ->
                    AuraSettingsGroupRow(
                        group = group,
                        expanded = expandedGroup == group.title,
                        onToggle = {
                            expandedGroup = if (expandedGroup == group.title) null else group.title
                        },
                        selectedRoute = selectedPage,
                    )
                }
            } else {
                // ── Search ────────────────────────────────────────────────────────────────────────
                // Same two-tier behaviour as the classic screen: the index rows themselves, then every
                // individual sub-setting from the SHARED index. `getAllSearchableSettings()` is the one
                // and only source — this screen does not keep a second copy.
                val topMatches = (groups + more).flatMap { group ->
                    group.entries
                        .filter {
                            settingsSearchFold(it.title).contains(searchLower) ||
                                settingsSearchFold(group.title).contains(searchLower)
                        }
                        .map { entry -> group.title to entry }
                }
                // Owner 2026-12-02: a search for a submenu («ecualizador», «sonido») lists everything inside it too — the
                // rows whose own title matches first, then the rest of that submenu's rows.
                val subMatches = getAllSearchableSettings().let { all ->
                    val byTitle = all.filter { settingsSearchFold(it.first).contains(searchLower) }
                    byTitle + all.filter { it !in byTitle && settingsSearchFold(it.second).contains(searchLower) }
                }

                val newUiMatches = settingsSearchFold(newUiText).contains(searchLower) ||
                    settingsSearchFold(newUiSubtitle).contains(searchLower)

                if (topMatches.isEmpty() && subMatches.isEmpty() && !newUiMatches) {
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
                    subMatches.forEach { (title, parentTitle, route) ->
                        AuraSettingsIndexRow(
                            icon = AuraIcons.Search,
                            title = title,
                            description = parentTitle,
                            // P22D: open the screen scrolled to this exact row, and flash it.
                            // Two panes: the result's page replaces the page in the right pane (see replaceShownPage).
                            onClick = {
                                ActionLog.tap(ActionId.SETIDX_SEARCH_RESULT)
                                replaceShownPage(route)
                                SettingsSearchJump.navigate(navController, view, route, title)
                            },
                        )
                    }
                }
            }

            // ── "Interfaz nueva" ──────────────────────────────────────────────────────────────────
            // Guarded by the same beta gate as the classic copy. In practice this screen is only
            // reachable when the flag is already on — which cannot happen in a stable build — but the
            // guard stays so the two copies of the switch can never disagree about when it exists.
            if (NEW_UI_SWITCH_SHOWN &&
                (searchQuery.isEmpty() ||
                    settingsSearchFold(newUiText).contains(searchLower) ||
                    settingsSearchFold(newUiSubtitle).contains(searchLower))
            ) {
                AuraBetaCallout(
                    title = newUiText,
                    subtitle = newUiSubtitle,
                    checked = newUiEnabled,
                    onCheckedChange = onNewUiEnabledChange,
                    modifier = Modifier.padding(
                        start = AuraSpacing.Gutter - 4.dp,
                        end = AuraSpacing.Gutter - 4.dp,
                        top = 18.dp,
                    ),
                )
            }

            Spacer(Modifier.height(64.dp))
        }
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
    val paneWidthDp = auraPaneWidthDp()
    val indexWidth = auraSettingsIndexWidthDp(paneWidthDp).dp
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxSize()
                // `settings` paints its own ground, as it always did. A page already stands on the cover ground the shell
                // paints behind every settings page, so nothing is painted twice.
                .then(if (page == null) Modifier.auraScreenBackground(bloom, intensity = 0.32f) else Modifier)
                // Under «Suscripción Pro» (below): still composed, out of TalkBack's reach.
                .then(if (showSubscribe) Modifier.clearAndSetSemantics {} else Modifier)
        ) {
            AuraTvFocusScope {
                indexColumn(
                    Modifier
                        .width(indexWidth)
                        .fillMaxHeight()
                )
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
                    if (page != null) page() else AuraSettingsPanePlaceholder()
                }
            }
        }
        // «Suscripción Pro» picked beside a page: the same full-window screen, drawn OVER the two panes so the page on the
        // right stays composed and keeps its scroll and state for when the user comes back. The empty pointerInput takes
        // every touch, so nothing underneath can be tapped; the BackHandler here is composed after the page, so back closes
        // this screen first even if the page has a back handler of its own.
        if (showSubscribe) {
            Box(
                Modifier
                    .fillMaxSize()
                    .auraGroundFill()
                    .pointerInput(Unit) {}
            ) {
                BackHandler { showSubscribe = false }
                SubscriptionEntryScreen(
                    onActivated = { showSubscribe = false },
                    onBack = { showSubscribe = false },
                )
            }
        }
    }
}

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

private const val INDEX_KEY_QUERY = "aura_settings_index_query"
private const val INDEX_KEY_EXPANDED = "aura_settings_index_expanded"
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
 */
private class AuraSettingsEntry(
    val title: String,
    val description: String? = null,
    val route: String? = null,
    val onClick: () -> Unit,
)

/**
 * One row of the render's grouped index. A group with a single [entries] element navigates straight
 * there (its chevron keeps pointing right, which is what the render draws); a group with several
 * unfolds in place and its chevron rotates down.
 */
private class AuraSettingsGroup(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    val title: String,
    val entries: List<AuraSettingsEntry>,
)

// ── Rows ──────────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun AuraSettingsGroupRow(
    group: AuraSettingsGroup,
    expanded: Boolean,
    onToggle: () -> Unit,
    selectedRoute: String? = null,
) {
    val single = group.entries.size == 1
    val rotation by animateFloatAsState(
        targetValue = if (!single && expanded) 90f else 0f,
        animationSpec = AuraMotion.float,
        label = "aura-settings-chevron",
    )
    Column {
        AuraSettingsIndexRow(
            icon = group.icon,
            title = group.title,
            description = if (single) group.entries.first().description else null,
            iconTint = AuraPalette.Teal,
            chevronRotation = rotation,
            selected = single && selectedRoute != null && group.entries.first().route == selectedRoute,
            onClick = { ActionLog.tap(ActionId.SETIDX_GROUP); if (single) group.entries.first().onClick() else onToggle() },
        )
        AnimatedVisibility(
            visible = !single && expanded,
            enter = expandVertically(animationSpec = AuraMotion.intSize) +
                fadeIn(animationSpec = AuraMotion.float),
            exit = shrinkVertically(animationSpec = AuraMotion.intSize) +
                fadeOut(animationSpec = AuraMotion.float),
        ) {
            Column {
                group.entries.forEach { entry ->
                    AuraSettingsSubRow(
                        title = entry.title,
                        description = entry.description,
                        selected = selectedRoute != null && entry.route == selectedRoute,
                        onClick = entry.onClick,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/**
 * The render's `.mrow`: a 17 px icon at full opacity in teal, an 11.5 px label, a ghost chevron on the
 * right, 8×15 px padding — scaled ×1.4, with the touch target lifted to the mandatory 48 dp.
 */
@Composable
private fun AuraSettingsIndexRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String? = null,
    iconTint: androidx.compose.ui.graphics.Color = AuraPalette.OnGround.copy(alpha = 0.75f),
    chevronRotation: Float = 0f,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(15.dp),
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .auraSettingsSelected(selected)
            .auraTvRing(AuraShapes.Highlight)
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .padding(horizontal = AuraSpacing.Gutter, vertical = 11.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(24.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.MenuLabel,
                color = AuraPalette.OnGround,
                maxLines = 1,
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
            modifier = Modifier
                .size(20.dp)
                .rotate(chevronRotation),
        )
    }
}

/** A destination inside an unfolded group: no icon, indented to the group label's text column. */
@Composable
private fun AuraSettingsSubRow(
    title: String,
    description: String?,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = AuraSpacing.MinTouchTarget)
            .auraSettingsSelected(selected)
            .auraTvRing(AuraShapes.Highlight)
            .clickable(onClickLabel = title, role = Role.Button, onClick = onClick)
            .padding(
                start = AuraSpacing.Gutter + 24.dp + 15.dp,
                end = AuraSpacing.Gutter,
                top = 9.dp,
                bottom = 9.dp,
            ),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            style = AuraType.MenuLabel,
            color = AuraPalette.OnGround.copy(alpha = 0.86f),
            // Row 858: «Estado y programación de la sincronización» does not fit one line on a ~360 dp cover screen.
            maxLines = 2,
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
}

/**
 * Two panes: the index row of the page shown on the right wears a teal wash and says it is the selected one (TalkBack).
 * Every other row — and every row on a phone, where nothing is ever selected — is untouched.
 */
@Composable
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

// ── The escape hatch ──────────────────────────────────────────────────────────────────────────────

/**
 * The violet callout of the render: `background:rgba(122,92,255,.12); border:1px solid
 * rgba(122,92,255,.3); border-radius:12px`, title + subtitle on the left, the switch on the right.
 *
 * It writes ONE boolean and nothing else. Toggling it must not touch the database, playback, the queue
 * or any other preference — turning it off puts every screen straight back on the classic path.
 */
@Composable
private fun AuraBetaCallout(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(AuraShapes.Card)
            .background(AuraPalette.BetaFill, AuraShapes.Card)
            .border(1.dp, AuraPalette.BetaLine, AuraShapes.Card)
            .padding(start = 15.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = AuraType.CalloutTitle,
                color = AuraPalette.OnGround,
                maxLines = 1,
                overflow = AuraDefaultOverflow,
            )
            Text(
                text = subtitle,
                style = AuraType.CalloutSubtitle,
                color = AuraPalette.OnGroundMuted,
                maxLines = 2,
                overflow = AuraDefaultOverflow,
            )
        }
        AuraSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = title,
        )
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
