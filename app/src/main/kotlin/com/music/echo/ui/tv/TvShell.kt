package iad1tya.echo.music.ui.tv

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.isActive
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.AuraBloomCache
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.NavController
import iad1tya.echo.music.BuildConfig
import iad1tya.echo.music.license.LicenseManager
import iad1tya.echo.music.license.SubscriptionEntryScreen
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.component.GuestModeConfirmDialog
import iad1tya.echo.music.ui.utils.tvModalFocusGroup
import timber.log.Timber
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.graphics.graphicsLayer
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalDatabase
import iad1tya.echo.music.LocalListenTogetherManager
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.constants.TopSize
import iad1tya.echo.music.devicesync.RemotePlayback
import iad1tya.echo.music.listentogether.RoomRole
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.PlayerPlaylistRoute
import iad1tya.echo.music.ui.newui.auraNavTap
import iad1tya.echo.music.ui.newui.navigateOnce
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import iad1tya.echo.music.utils.GuestProfile
import iad1tya.echo.music.utils.rememberPreference
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The two places the remote is sent to when it crosses between the top bar and the open player. */
@Stable
internal class TvShellFocus {
    val player = FocusRequester()
    val topBar = FocusRequester()

    /** The screens' container: the remote comes back here when the player closes. */
    val screens = FocusRequester()

    /** Whether the remote is on a screen. Plain field: nothing is drawn from it. */
    var onScreens = false
}

/**
 * Everything the TV shell draws over the screens' container (`MainActivity`, after the NavHost): the full-screen player, the
 * top bar, the Aura menu behind the avatar and «Suscripción Pro». The screens themselves are laid out below the bar
 * ([TvTopBarHeight]) and never take the remote while the player is open ([tvScreensFocusGate]).
 */
@Composable
internal fun TvShellChrome(
    playerState: BottomSheetState,
    navController: NavController,
    currentRoute: String?,
    showTopBar: Boolean,
    onTabClick: (Screens, Boolean) -> Unit,
    accountImageUrl: String?,
    showHistory: Boolean,
    offlineMode: Boolean,
    onOfflineToggle: () -> Unit,
    onSettings: () -> Unit,
    onAccount: () -> Unit,
    onRecognition: () -> Unit,
    focus: TvShellFocus,
) {
    // On the 960×540 dp design screen, like the TV screens (Spotify's sizes on any TV).
    TvScaled {
        TvShellChromeContent(
            playerState, navController, currentRoute, showTopBar, onTabClick, accountImageUrl, showHistory, offlineMode,
            onOfflineToggle, onSettings, onAccount, onRecognition, focus,
        )
    }
}

@Composable
private fun TvShellChromeContent(
    playerState: BottomSheetState,
    navController: NavController,
    currentRoute: String?,
    showTopBar: Boolean,
    onTabClick: (Screens, Boolean) -> Unit,
    accountImageUrl: String?,
    showHistory: Boolean,
    offlineMode: Boolean,
    onOfflineToggle: () -> Unit,
    onSettings: () -> Unit,
    onAccount: () -> Unit,
    onRecognition: () -> Unit,
    focus: TvShellFocus,
) {
    val context = LocalContext.current
    var showMenu by rememberSaveable { mutableStateOf(false) }
    var showSubscribe by rememberSaveable { mutableStateOf(false) }
    // Read-only: the state the licence gate last resolved, re-read when it changes (an activation, also by the phone's QR, hides the pill).
    val licenseChange by LicenseManager.resolvedChanges.collectAsState()
    val showPro = remember(showSubscribe, licenseChange) {
        tvShowsProPill(BuildConfig.REQUIRE_SUBSCRIPTION, LicenseManager.lastResolvedState(context))
    }
    val playerOpen by remember(playerState) { derivedStateOf { !playerState.isCollapsed && !playerState.isDismissed } }
    // Row 995 (owner 2026-12-06): «Reproduciendo desde <lista>» opens the list the queue was started from, yours or not.
    val playerConnection = LocalPlayerConnection.current
    val database = LocalDatabase.current
    val listenTogetherManager = LocalListenTogetherManager.current
    val topSize by rememberPreference(TopSize, "50")
    val sourceScope = rememberCoroutineScope()
    var barFocused by remember { mutableStateOf(false) }
    // Owner 2026-12-08: with «Suscripción Pro» or the Aura menu over the player, a video's chrome never hides (TvVideoChrome).
    SideEffect { TvVideoChrome.shellOverlayOpen = showSubscribe || showMenu }
    // Android TV's Back on a tab (the JetStream sample): from the tab's content, Back first lifts the remote to the selected tab;
    // with the remote on the bar, Back does what it always did (a screen's own Back, then Inicio, then out of the app). Declared
    // before the player's and «Suscripción Pro»'s own Back, which come later and so win while they are up.
    BackHandler(enabled = showTopBar && !barFocused && !playerOpen && TvTopBarTabs.any { it.route == currentRoute }) {
        runCatching { focus.topBar.requestFocus() }
    }

    TvPlayerHost(
        state = playerState,
        navController = navController,
        playerFocus = focus.player,
        topBarFocus = focus.topBar,
        onClosed = {
            // As Down from the bar: the page's songs or cards, on the one the remote left ([tvDownTo]). Not over a screen that
            // already took the remote (the list the chip opens).
            if (!focus.onScreens) runCatching { focus.screens.requestFocus(FocusDirection.Down) }
        },
    )
    if (showTopBar) {
        TvTopBar(
            currentRoute = currentRoute,
            onTabClick = onTabClick,
            playerOpen = playerOpen,
            onNowPlayingClick = {
                if (playerOpen) {
                    // Read on the click, with the phone player's rules: no list (a radio, a mix, a search), no queue title yet, a Listen
                    // Together room or another device's playback → it only closes.
                    val pc = playerConnection?.takeIf {
                        PlayerPlaylistRoute.sourceDoorShown(
                            inRoom = listenTogetherManager?.role?.value.let { it != null && it != RoomRole.NONE },
                            mirroringAnotherDevice = RemotePlayback.target.value != null,
                            queueTitle = it.queueTitle.value,
                        )
                    }
                    val explicitRoute = pc?.sourceRoute
                    val contextId = pc?.sourceContextId
                    playerState.collapseSoft()
                    if (pc != null) {
                        sourceScope.launch {
                            PlayerPlaylistRoute.sourceRoute(explicitRoute, contextId, topSize, PlayerPlaylistRoute.DatabaseLookup(database))
                                ?.let { navController.navigateOnce(it) }
                        }
                    }
                } else {
                    Timber.tag("TvShell").i("PLAYER_EXPAND tvChip route=%s", currentRoute)
                    playerState.expandSoft()
                }
            },
            showPro = showPro,
            onProClick = { showSubscribe = true },
            accountImageUrl = accountImageUrl,
            onAvatarClick = { showMenu = true },
            focus = focus,
            onBarFocusChanged = { barFocused = it },
            // Owner 2026-12-08: a key on the bar brings a hidden video chrome back too (TvVideoChrome).
            modifier = Modifier.tvVideoChromeKeys(),
        )
    }
    if (showMenu) {
        TvAuraMenu(
            showHistory = showHistory,
            offlineMode = offlineMode,
            onDismiss = { showMenu = false },
            onSettings = onSettings,
            onAccount = onAccount,
            onHistory = {
                if (playerOpen) playerState.collapseSoft()
                navController.navigate("history")
            },
            onRecognition = onRecognition,
            onOfflineToggle = onOfflineToggle,
            onTogether = { onTabClick(Screens.ListenTogether, tvTabSelected(currentRoute, Screens.ListenTogether.route)) },
        )
    }
    if (showSubscribe) {
        // The same full-window screen Ajustes opens for «Suscripción Pro»; nothing of the licence logic is touched here.
        Box(
            Modifier
                .fillMaxSize()
                .background(TvColors.Ground)
                // The remote stays on this screen (never on the bar under it) until Back or an activation closes it.
                .tvModalFocusGroup(),
        ) {
            BackHandler { showSubscribe = false }
            SubscriptionEntryScreen(
                onActivated = { showSubscribe = false },
                onBack = { showSubscribe = false },
            )
        }
    }
}

/**
 * The screens' container of the TV shell: laid out below the top bar, and closed to the remote while the full-screen player
 * is up (the player sits over it; a D-pad move that would land on a hidden card is refused).
 */
@Composable
internal fun Modifier.tvScreensFocusGate(playerState: BottomSheetState): Modifier {
    val blocked by rememberUpdatedState(playerState)
    return this
        // The bar is drawn on the 960×540 dp design screen ([TvScaled]); this container is not, so its height grows alike.
        .padding(top = TvTopBarHeight * tvScreenScale())
        .focusProperties {
            onEnter = {
                val sheet = blocked
                if (!sheet.isCollapsed && !sheet.isDismissed) cancelFocusChange()
            }
        }
        .focusGroup()
}

/** In front of [tvScreensFocusGate]: closing the player brings the remote back to the screens ([TvShellFocus.screens]). */
internal fun Modifier.tvScreensReturn(focus: TvShellFocus): Modifier =
    this.onFocusChanged { focus.onScreens = it.hasFocus }.focusRequester(focus.screens)

/**
 * The TV top bar (the reference photos): the now-playing chip on the left, the four destinations centred with an icon and a
 * label, and on the right the «Suscripción Pro» pill (demo mode only) and the avatar that opens the Aura menu (Ajustes, the
 * account sheet, Historial, Reconocimiento, Modo sin conexión — what the old TV rail's Ajustes and the header's actions
 * offered). It is drawn over every screen of the TV shell; D-pad Up from the top of any screen lands here.
 */
@Composable
internal fun TvTopBar(
    currentRoute: String?,
    onTabClick: (Screens, Boolean) -> Unit,
    playerOpen: Boolean,
    onNowPlayingClick: () -> Unit,
    showPro: Boolean,
    onProClick: () -> Unit,
    accountImageUrl: String?,
    onAvatarClick: () -> Unit,
    focus: TvShellFocus,
    modifier: Modifier = Modifier,
    onBarFocusChanged: (Boolean) -> Unit = {},
) {
    // The tab of the screen on show: entering the tabs from anywhere lands on it (Android TV's tab row).
    val selectedTab = remember { FocusRequester() }
    val signedIn = rememberTvSignedIn()
    val shownTabs = remember(signedIn) { tvTopBarTabs(signedIn) }
    // Owner 2026-12-08: over a playing video the bar fades out with the player's chrome (TvVideoChrome). Owner 2026-12-24: the chip
    // too, the title is then at the bottom left ([TvVideoTitleCard]). Only drawn transparent: the focus and the layout never move.
    val chromeHidden = TvVideoChrome.hidden
    val chromeAlpha = animateFloatAsState(if (chromeHidden) 0f else 1f, tween(TV_TOP_BAR_CHROME_FADE_MS), label = "tvBarChrome")
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TvTopBarHeight)
            // No plate of its own: the bar floats over the page's ground, whose artwork fades out under it (TvBackdrop's top
            // scrim). Its content sits [TvTopBarTopInset] lower, so the chip and the tabs keep a TV's safe margin from the edge.
            .padding(start = TvSpacing.Edge, end = TvSpacing.Edge, top = TvTopBarTopInset)
            .onFocusChanged { onBarFocusChanged(it.hasFocus) }
            // With the player open, Down from the bar goes into the player (never onto the screen hidden under it).
            .focusProperties {
                onExit = {
                    if (playerOpen && requestedFocusDirection == FocusDirection.Down) {
                        cancelFocusChange()
                        runCatching { focus.player.requestFocus() }
                    }
                }
            }
            .focusGroup(),
    ) {
        // Three zones that never overlap (a 960 dp TV is the design target): the tabs keep their full width, the right zone
        // («Suscripción Pro» in demo mode and the avatar) its own, and the chip gets what is left (up to [TvNowPlayingChipMaxWidth];
        // its title ellipsizes). Owner 2026-12-24 («del mismo lado que lo tiene Spotify»): the chip sits at the top LEFT, as in Spotify
        // on TV. The tabs sit centred on the screen when that leaves room, else between the chip and the right zone.
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.graphicsLayer { alpha = chromeAlpha.value }) {
                    TvNowPlayingChip(onClick = onNowPlayingClick)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    // Entering the tabs lands on the selected one (else on the one the remote left from).
                    modifier = Modifier
                        .graphicsLayer { alpha = chromeAlpha.value }
                        .tvGlass(TvShapes.Pill)
                        .padding(4.dp)
                        .focusRequester(focus.topBar)
                        .focusProperties {
                            onEnter = {
                                if (shownTabs.any { tvTabSelected(currentRoute, it.route) }) {
                                    runCatching { selectedTab.requestFocus() }
                                }
                            }
                        }
                        .focusGroup(),
                ) {
                    shownTabs.forEach { screen ->
                        // By destination, not by position: Novedades coming or going never moves the remote or another tab's state.
                        key(screen.route) {
                            val selected = tvTabSelected(currentRoute, screen.route)
                            TvTopBarTab(
                                icon = tvTabIcon(screen),
                                label = stringResource(if (screen == Screens.Library) R.string.your_library else screen.titleId),
                                selected = selected,
                                modifier = if (selected) Modifier.focusRequester(selectedTab) else Modifier,
                                onClick = {
                                    auraNavTap(screen)
                                    onTabClick(screen, selected)
                                },
                            )
                        }
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.graphicsLayer { alpha = chromeAlpha.value },
                ) {
                    // Row 2357: as on the phone, «Invitado» says whose Aura this is and offers the way out.
                    if (GuestProfile.active) {
                        var askLeave by remember { mutableStateOf(false) }
                        if (askLeave) TvWindowSkin { GuestModeConfirmDialog(onDismiss = { askLeave = false }) }
                        TvBarPill(R.string.guest_badge, onClick = { ActionLog.tap(ActionId.TV_TOPBAR_GUEST); askLeave = true })
                    }
                    if (showPro) {
                        TvBarPill(R.string.tv_subscription_pro, onClick = { ActionLog.tap(ActionId.TV_TOPBAR_PRO); onProClick() })
                    }
                    TvAvatar(
                        imageUrl = accountImageUrl,
                        onClick = { ActionLog.tap(ActionId.TV_TOPBAR_AVATAR); onAvatarClick() },
                    )
                }
            },
        ) { measurables, constraints ->
            val width = constraints.maxWidth
            val height = constraints.maxHeight
            val gap = TvTopBarZoneGap.roundToPx()
            val loose = Constraints(maxWidth = width, maxHeight = height)
            val right = measurables[2].measure(loose)
            val tabs = measurables[1].measure(loose.copy(maxWidth = (width - right.width - 2 * gap).coerceAtLeast(0)))
            val chipMax = tvTopBarChipMaxWidth(width, tabs.width, right.width, gap, TvNowPlayingChipMaxWidth.roundToPx())
            // Owner 2026-12-17: one fixed size, so the chip never moves or resizes with the title or an open player.
            val chip = measurables[0].measure(loose.copy(minWidth = chipMax, maxWidth = chipMax))
            val tabsX = tvTopBarTabsX(width, tabs.width, chip.width, width - right.width, gap)
            layout(width, height) {
                chip.placeRelative(0, (height - chip.height) / 2)
                tabs.placeRelative(tabsX, (height - tabs.height) / 2)
                right.placeRelative(width - right.width, (height - right.height) / 2)
            }
        }
    }
}

/** How long the bar's tabs and right zone take to fade with the video's chrome (the player's own fade). */
private const val TV_TOP_BAR_CHROME_FADE_MS = 400

/** The bar's content starts this far below the screen's edge (Android TV's safe area: the chip ≥ 24 dp from the top). */
internal val TvTopBarTopInset: Dp = 10.dp

/** Room between two zones of the top bar. */
internal val TvTopBarZoneGap: Dp = 12.dp

/** How much of the cover's colour the now-playing chip's glass takes. */
private const val TV_CHIP_TINT_ALPHA = 0.4f

/** The widest the now-playing chip gets when the bar has room to spare (7a284efa: 203 dp · 8bb8c7a7: 207). */
internal val TvNowPlayingChipMaxWidth: Dp = 230.dp

/** Width left to the now-playing chip: what the tabs, the right zone and the two gaps leave, at most [cap]. Pure, for test. */
internal fun tvTopBarChipMaxWidth(width: Int, tabsWidth: Int, rightWidth: Int, gap: Int, cap: Int): Int =
    (width - tabsWidth - rightWidth - 2 * gap).coerceIn(0, cap)

/**
 * Start of the tabs: centred on the bar, unless that would run into the chip ([chipEnd]) or the right zone ([rightStart]);
 * then as close to the centre as the gaps allow. Pure, for test.
 */
internal fun tvTopBarTabsX(width: Int, tabsWidth: Int, chipEnd: Int, rightStart: Int, gap: Int): Int {
    val lowest = chipEnd + gap
    val highest = rightStart - gap - tabsWidth
    return ((width - tabsWidth) / 2).coerceIn(lowest, maxOf(lowest, highest))
}

private fun tvTabIcon(screen: Screens): ImageVector = when (screen) {
    Screens.Home -> AuraIcons.Home
    Screens.Search -> AuraIcons.Search
    Screens.Novedades -> AuraIcons.Novedades
    Screens.Radio -> AuraIcons.Radio
    Screens.Library -> AuraIcons.Library
    Screens.ListenTogether -> AuraIcons.People
}

@Composable
private fun TvTopBarTab(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (selected) TvColors.OnFocus else TvColors.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .tvFocusScale(focused, 1.05f)
            .clip(TvShapes.Pill)
            // The selected tab is the white pill; focused, a ring with a gap around it.
            .drawBehind {
                if (!selected) return@drawBehind
                val gap = if (focused) 4.dp.toPx() else 0f
                val pill = Size(size.width - gap * 2, size.height - gap * 2)
                drawRoundRect(TvColors.OnGround, Offset(gap, gap), pill, CornerRadius(pill.height / 2f))
            }
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Text(text = label, style = TvType.Tab, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Top-left chip (row 2260): what is playing (cover, title, artist, a small level glyph) and the way into the full-screen
 * player — on the TV there is no mini player at the bottom. Owner 2026-12-17 («siempre lo quiero allí y que solo cambie
 * cuando uno cambie a vídeo»): it always reads the same, player open or not, at one fixed size; its tap still closes an
 * open player and opens the list the queue was started from (row 995). Hidden while nothing is loaded.
 */
@Composable
private fun TvNowPlayingChip(onClick: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val metadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val meta = metadata ?: return
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = TvShapes.Pill
    // Spotify's chip takes the cover's colour (the shared bloom cache: one extraction per track, never per frame).
    rememberAuraBloom(meta.id)
    val tint = AuraBloomCache.accentSeed(meta.id)
    val plate = animateColorAsState(
        targetValue = tint?.copy(alpha = TV_CHIP_TINT_ALPHA) ?: TvGlass.Clear,
        animationSpec = tween(TV_BACKDROP_FADE_MS),
        label = "tvChipPlate",
    )
    val appInForeground = rememberIsAppInForeground()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .tvFocusScale(focused, 1.04f)
            .tvGlass(shape)
            // The plate's colour animates: read in the draw phase only, never a recomposition per frame.
            .drawBehind { drawRect(if (focused) TvColors.OnGround else plate.value) }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = { ActionLog.tap(ActionId.TV_TOPBAR_NOW_PLAYING); onClick() },
            )
            .padding(start = 4.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
    ) {
        AuraCover(
            thumbnailUrl = iad1tya.echo.music.ui.player.PlayingSongCover.of(meta),
            size = TvAvatarSize,
            seed = meta.id,
            shape = CircleShape,
            decodeTo = 160,
        )
        Spacer(Modifier.width(10.dp))
        val ink = if (focused) TvColors.OnFocus else TvColors.OnGround
        val muted = if (focused) TvColors.OnFocus.copy(alpha = 0.7f) else TvColors.OnGroundMuted
        Column(Modifier.weight(1f)) {
            TvFitText(meta.title, TvType.Label, Modifier.heightIn(max = 24.dp), color = ink, min = 8.sp, lines = 2)
            TvFitText(meta.artists.joinToString { it.name }, TvType.CardSubtitle, color = muted, min = 8.sp)
        }
        Spacer(Modifier.width(10.dp))
        TvLevelGlyph(
            color = if (focused) TvColors.OnFocus else AuraPalette.Teal,
            // Moves only while music plays and the app is on screen (rule 7); paused, the bars rest.
            animate = isPlaying && appInForeground,
        )
    }
}

/**
 * Spotify's level bars beside the now-playing chip (owner 2026-12-03: «el mini reproductor de arriba se anima mientras reproduce
 * y en Aura no»). [animate]: each bar rises and falls on its own period ([TV_LEVEL_BAR_PERIODS_MS]); otherwise they rest at
 * their resting heights. The heights are read in the DRAW phase only (one small redraw per frame of the chip while playing,
 * never a recomposition or a re-layout), and the loop ends as soon as the music stops or the app leaves the screen.
 */
@Composable
internal fun TvLevelGlyph(color: Color, animate: Boolean, modifier: Modifier = Modifier) {
    // One step every TV_LEVEL_BAR_TICK_MS while playing (about six redraws a second of this small box, nothing else).
    val phase = remember { mutableIntStateOf(0) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        while (isActive) {
            delay(TV_LEVEL_BAR_TICK_MS)
            phase.intValue++
        }
    }
    Box(
        modifier
            .width(TV_LEVEL_BAR_WIDTH * TV_LEVEL_BAR_COUNT + TV_LEVEL_BAR_GAP * (TV_LEVEL_BAR_COUNT - 1))
            .height(14.dp)
            .drawBehind {
                val w = TV_LEVEL_BAR_WIDTH.toPx()
                val gap = TV_LEVEL_BAR_GAP.toPx()
                val step = phase.intValue
                repeat(TV_LEVEL_BAR_COUNT) { i ->
                    val h = size.height * tvLevelBarHeight(i, step, animate)
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(i * (w + gap), size.height - h),
                        size = Size(w, h),
                        cornerRadius = CornerRadius(w / 3f),
                    )
                }
            },
    )
}

/**
 * Height (0..1) of bar [bar] at [step]: paused, the resting heights; playing, each bar walks [TV_LEVEL_BAR_STEPS] from its own
 * offset, so the three never move in step (a cycle of ~0.5–0.8 s). Pure, for test.
 */
internal fun tvLevelBarHeight(bar: Int, step: Int, playing: Boolean): Float {
    if (!playing) return TV_LEVEL_BAR_REST[bar % TV_LEVEL_BAR_REST.size]
    val walk = TV_LEVEL_BAR_STEPS
    return walk[(step + bar * 2).mod(walk.size)]
}

internal const val TV_LEVEL_BAR_COUNT = 3
internal const val TV_LEVEL_BAR_TICK_MS = 160L
internal val TV_LEVEL_BAR_REST = listOf(0.55f, 1f, 0.75f)
internal val TV_LEVEL_BAR_STEPS = listOf(0.35f, 0.7f, 1f, 0.6f, 0.3f)
private val TV_LEVEL_BAR_WIDTH = 3.dp
private val TV_LEVEL_BAR_GAP = 2.dp

@Composable
private fun TvBarPill(@StringRes label: Int, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .tvFocusScale(focused, 1.05f)
            .clip(TvShapes.Pill)
            .background(if (focused) TvColors.OnGround else AuraPalette.Teal)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text = stringResource(label),
            style = TvType.Label,
            color = if (focused) TvColors.OnFocus else AuraPalette.OnAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun TvAvatar(imageUrl: String?, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val label = stringResource(R.string.account)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .tvFocusScale(focused)
            .size(TvAvatarSize + 8.dp)
            .tvGlass(CircleShape)
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            ),
    ) {
        if (imageUrl != null) {
            AsyncImage(model = imageUrl, contentDescription = label, modifier = Modifier.size(TvAvatarSize).clip(CircleShape))
        } else {
            Icon(AuraIcons.Settings, contentDescription = label, tint = TvColors.OnGround, modifier = Modifier.size(21.dp))
        }
    }
}

/**
 * The Aura menu behind the avatar: every entry the old TV rail's «Ajustes» and the screens' header actions offered on the TV
 * (UI_INVENTORY §1.5, §1.7, §1.8). «Cuenta» opens the same account sheet as on the phone (`SettingDialoge`), which keeps
 * sign-in, sync, «Ajustes» and «Acerca de». A dialog window: the remote cannot wander onto the screen behind it.
 */
@Composable
internal fun TvAuraMenu(
    showHistory: Boolean,
    offlineMode: Boolean,
    onDismiss: () -> Unit,
    onSettings: () -> Unit,
    onAccount: () -> Unit,
    onHistory: () -> Unit,
    onRecognition: () -> Unit,
    onOfflineToggle: () -> Unit,
    onTogether: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) {
            // Bounded: the dialog window may attach a frame late.
            repeat(10) {
                if (tvRequestFocus(first)) return@LaunchedEffect
                delay(50)
            }
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .width(TvMenuPanelWidth)
                .tvGlass(TvMenuShape, TvGlass.Menu)
                .padding(14.dp),
        ) {
            TvMenuRow(
                icon = AuraIcons.Settings,
                label = stringResource(R.string.settings),
                modifier = Modifier.focusRequester(first),
                onClick = { ActionLog.tap(ActionId.TV_MENU_SETTINGS); onDismiss(); onSettings() },
            )
            TvMenuRow(
                icon = AuraIcons.Artist,
                label = stringResource(R.string.account),
                onClick = { ActionLog.tap(ActionId.TV_MENU_ACCOUNT); onDismiss(); onAccount() },
            )
            // «Escuchar juntos», out of the top bar: the same destination and tab handling as the bar's tab had.
            TvMenuRow(
                icon = AuraIcons.People,
                label = stringResource(Screens.ListenTogether.titleId),
                onClick = { ActionLog.tap(ActionId.TV_MENU_TOGETHER); onDismiss(); onTogether() },
            )
            if (showHistory) {
                TvMenuRow(
                    icon = AuraIcons.History,
                    label = stringResource(R.string.history),
                    onClick = { ActionLog.tap(ActionId.TV_MENU_HISTORY); onDismiss(); onHistory() },
                )
            }
            TvMenuRow(
                icon = AuraIcons.Mic,
                label = stringResource(R.string.recognition),
                onClick = { ActionLog.tap(ActionId.TV_MENU_RECOGNITION); onDismiss(); onRecognition() },
            )
            TvMenuRow(
                icon = if (offlineMode) AuraIcons.CloudOff else AuraIcons.Cloud,
                label = stringResource(R.string.offline_mode),
                trailing = stringResource(if (offlineMode) R.string.tv_state_on else R.string.tv_state_off),
                onClick = { ActionLog.tap(ActionId.TV_MENU_OFFLINE); onOfflineToggle() },
            )
        }
    }
}

@Composable
private fun TvMenuRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: String? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) TvColors.OnFocus else TvColors.OnGround
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .clip(TvMenuRowShape)
            .background(if (focused) TvColors.OnGround else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = TvType.Label.copy(fontSize = 16.sp, lineHeight = 20.sp), color = ink, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = TvType.CardSubtitle, color = if (focused) TvColors.OnFocus else TvColors.OnGroundMuted)
        }
    }
}
