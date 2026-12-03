package iad1tya.echo.music.ui.tv

import androidx.activity.compose.BackHandler
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import iad1tya.echo.music.ui.utils.rememberIsAppInForeground
import iad1tya.echo.music.ui.newui.rememberAuraBloom
import iad1tya.echo.music.ui.newui.AuraBloomCache
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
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
import coil3.compose.AsyncImage
import iad1tya.echo.music.LocalPlayerConnection
import iad1tya.echo.music.R
import iad1tya.echo.music.ui.newui.AuraCover
import iad1tya.echo.music.ui.newui.AuraIcons
import iad1tya.echo.music.ui.newui.AuraPalette
import iad1tya.echo.music.ui.newui.auraNavTap
import iad1tya.echo.music.ui.screens.Screens
import iad1tya.echo.music.utils.ActionId
import iad1tya.echo.music.utils.ActionLog
import kotlinx.coroutines.delay

/** The two places the remote is sent to when it crosses between the top bar and the open player. */
@Stable
internal class TvShellFocus {
    val player = FocusRequester()
    val topBar = FocusRequester()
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
    // Read-only: the state the licence gate last resolved, re-read when «Suscripción Pro» closes (an activation hides the pill).
    val showPro = remember(showSubscribe) {
        tvShowsProPill(BuildConfig.REQUIRE_SUBSCRIPTION, LicenseManager.lastResolvedState(context))
    }
    val playerOpen by remember(playerState) { derivedStateOf { !playerState.isCollapsed && !playerState.isDismissed } }

    TvPlayerHost(
        state = playerState,
        navController = navController,
        playerFocus = focus.player,
        topBarFocus = focus.topBar,
    )
    if (showTopBar) {
        TvTopBar(
            currentRoute = currentRoute,
            onTabClick = onTabClick,
            playerOpen = playerOpen,
            onNowPlayingClick = {
                if (playerOpen) {
                    playerState.collapseSoft()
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
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(TvTopBarHeight)
            // Legibility over a backdrop that runs under the bar; a flat gradient, no blur.
            .background(Brush.verticalGradient(listOf(TvColors.Ground.copy(alpha = 0.9f), Color.Transparent)))
            .padding(horizontal = TvSpacing.Edge)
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
        // its title ellipsizes). The tabs sit centred on the screen when that leaves room, else between the chip and the right zone.
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
                Box(contentAlignment = Alignment.CenterStart) {
                    TvNowPlayingChip(playerOpen = playerOpen, onClick = onNowPlayingClick)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    // The remote comes back to the tab it left from.
                    modifier = Modifier
                        .focusRequester(focus.topBar)
                        .focusRestorer(),
                ) {
                    TvTopBarTabs.forEach { screen ->
                        val selected = tvTabSelected(currentRoute, screen.route)
                        TvTopBarTab(
                            icon = tvTabIcon(screen),
                            label = stringResource(if (screen == Screens.Library) R.string.your_library else screen.titleId),
                            selected = selected,
                            onClick = {
                                auraNavTap(screen)
                                onTabClick(screen, selected)
                            },
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showPro) {
                        TvProPill(onClick = { ActionLog.tap(ActionId.TV_TOPBAR_PRO); onProClick() })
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
            val chip = measurables[0].measure(loose.copy(maxWidth = chipMax))
            val tabsX = tvTopBarTabsX(width, tabs.width, chip.width, width - right.width, gap)
            layout(width, height) {
                chip.placeRelative(0, (height - chip.height) / 2)
                tabs.placeRelative(tabsX, (height - tabs.height) / 2)
                right.placeRelative(width - right.width, (height - right.height) / 2)
            }
        }
    }
}

/** Room between two zones of the top bar. */
internal val TvTopBarZoneGap: Dp = 12.dp

/** The widest the now-playing chip gets when the bar has room to spare (7a284efa: 203 dp · 8bb8c7a7: 207). */
internal val TvNowPlayingChipMaxWidth: Dp = 210.dp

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
    Screens.Library -> AuraIcons.Library
    Screens.ListenTogether -> AuraIcons.People
}

@Composable
private fun TvTopBarTab(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (selected || focused) TvColors.OnGround else TvColors.OnGroundMuted
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .tvFocusScale(focused, 1.05f)
            .clip(TvShapes.Pill)
            // The reference: the focused tab gets an outlined pill.
            .then(if (focused) Modifier.border(2.dp, TvColors.FocusOutline, TvShapes.Pill) else Modifier)
            .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(18.dp))
        Text(text = label, style = TvType.Tab, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Top-left chip: what is playing (cover, title, artist, a small level glyph) and the way into the full-screen player — on
 * the TV there is no mini player at the bottom. With the player open it reads «Reproduciendo desde <cola>» and closes it.
 * Hidden while nothing is loaded.
 */
@Composable
private fun TvNowPlayingChip(playerOpen: Boolean, onClick: () -> Unit) {
    val playerConnection = LocalPlayerConnection.current ?: return
    val metadata by playerConnection.mediaMetadata.collectAsState()
    val isPlaying by playerConnection.isEffectivelyPlaying.collectAsState(initial = false)
    val queueTitle by playerConnection.queueTitle.collectAsState()
    val meta = metadata ?: return
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = RoundedCornerShape(6.dp)
    // Spotify's chip takes the cover's colour (the shared bloom cache: one extraction per track, never per frame).
    rememberAuraBloom(meta.id)
    val tint = AuraBloomCache.accentSeed(meta.id)
    val plate by animateColorAsState(
        targetValue = tint?.let { lerp(TvColors.GroundRaised, it.copy(alpha = 1f), 0.45f) } ?: TvColors.GroundRaised,
        animationSpec = tween(TV_BACKDROP_FADE_MS),
        label = "tvChipPlate",
    )
    val appInForeground = rememberIsAppInForeground()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .tvFocusScale(focused, 1.04f)
            .clip(shape)
            .background(if (focused) TvColors.OnGround else plate)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = { ActionLog.tap(ActionId.TV_TOPBAR_NOW_PLAYING); onClick() },
            )
            .padding(end = 12.dp),
    ) {
        AuraCover(
            thumbnailUrl = meta.thumbnailUrl,
            size = TvAvatarSize,
            seed = meta.id,
            shape = shape,
            decodeTo = 96,
        )
        Spacer(Modifier.width(10.dp))
        val ink = if (focused) TvColors.OnFocus else TvColors.OnGround
        val muted = if (focused) TvColors.OnFocus.copy(alpha = 0.7f) else TvColors.OnGroundMuted
        Column(Modifier.weight(1f, fill = false)) {
            if (playerOpen) {
                Text(stringResource(R.string.tv_playing_from), style = TvType.CardSubtitle, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = queueTitle ?: meta.title,
                    style = TvType.CardTitle,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(meta.title, style = TvType.CardTitle, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text = meta.artists.joinToString { it.name },
                    style = TvType.CardSubtitle,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!playerOpen) {
            Spacer(Modifier.width(10.dp))
            TvLevelGlyph(
                color = if (focused) TvColors.OnFocus else AuraPalette.Teal,
                // Moves only while music plays and the app is on screen (rule 7); paused, the bars rest.
                animate = isPlaying && appInForeground,
            )
        }
    }
}

/**
 * Spotify's level bars beside the now-playing chip (owner 2026-12-03: «el mini reproductor de arriba se anima mientras reproduce
 * y en Aura no»). [animate]: each bar rises and falls on its own period ([TV_LEVEL_BAR_PERIODS_MS]); otherwise they rest at
 * their resting heights. The heights are read in the DRAW phase only (one small redraw per frame of the chip while playing,
 * never a recomposition or a re-layout), and the loop ends as soon as the music stops or the app leaves the screen.
 */
@Composable
private fun TvLevelGlyph(color: Color, animate: Boolean) {
    val bars = remember { TV_LEVEL_BAR_REST.map { Animatable(it) } }
    LaunchedEffect(animate) {
        if (!animate) {
            bars.forEachIndexed { i, bar -> bar.animateTo(TV_LEVEL_BAR_REST[i], tween(TV_FOCUS_ANIM_MS)) }
            return@LaunchedEffect
        }
        bars.forEachIndexed { i, bar ->
            launch {
                val half = TV_LEVEL_BAR_PERIODS_MS[i] / 2
                while (isActive) {
                    bar.animateTo(1f, tween(half, easing = FastOutSlowInEasing))
                    bar.animateTo(TV_LEVEL_BAR_LOW, tween(half, easing = FastOutSlowInEasing))
                }
            }
        }
    }
    Box(
        Modifier
            .width(TV_LEVEL_BAR_WIDTH * bars.size + TV_LEVEL_BAR_GAP * (bars.size - 1))
            .height(14.dp)
            .drawBehind {
                val w = TV_LEVEL_BAR_WIDTH.toPx()
                val gap = TV_LEVEL_BAR_GAP.toPx()
                bars.forEachIndexed { i, bar ->
                    val h = size.height * bar.value.coerceIn(0.1f, 1f)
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

/** The bars' resting heights (paused), their low point and their periods while playing (~0.4–0.8 s, never in step). */
internal val TV_LEVEL_BAR_REST = listOf(0.55f, 1f, 0.75f, 0.4f)
internal const val TV_LEVEL_BAR_LOW = 0.25f
internal val TV_LEVEL_BAR_PERIODS_MS = listOf(460, 720, 560, 640)
private val TV_LEVEL_BAR_WIDTH = 3.dp
private val TV_LEVEL_BAR_GAP = 2.dp

@Composable
private fun TvProPill(onClick: () -> Unit) {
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
            text = stringResource(R.string.tv_subscription_pro),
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
            .then(if (focused) Modifier.border(3.dp, TvColors.FocusOutline, CircleShape) else Modifier)
            .padding(4.dp)
            .clip(CircleShape)
            .background(TvColors.GroundRaised)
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
            Icon(AuraIcons.Settings, contentDescription = label, tint = TvColors.OnGround, modifier = Modifier.size(18.dp))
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
                .width(380.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(TvColors.GroundRaised)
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
            .clip(RoundedCornerShape(10.dp))
            .background(if (focused) TvColors.OnGround else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(label, style = TvType.Label, color = ink, modifier = Modifier.weight(1f))
        if (trailing != null) {
            Text(trailing, style = TvType.CardSubtitle, color = if (focused) TvColors.OnFocus else TvColors.OnGroundMuted)
        }
    }
}
