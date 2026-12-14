package iad1tya.echo.music.ui.newui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import iad1tya.echo.music.ui.component.AuraSettingsDialScope
import iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE
import iad1tya.echo.music.ui.utils.rememberIsTvOrCar

/*
 * The Compose side of the two-pane Ajustes (registry row 873). The decisions are pure, in AuraSettingsPanes.kt; the index
 * itself is AuraSettingsScreen.kt (`AuraSettingsIndexHost`).
 *
 * Every Ajustes route keeps its own `composable("…")` registration in NavigationBuilder.kt; its body is wrapped in
 * [AuraSettingsPaneFrame], and the NavHost's four transitions in MainActivity ask [auraSettingsInstantSwap] first.
 */

/** Does Ajustes use two panes in the current window (and content pane)? Read from the window layer, event-driven. */
@Composable
fun rememberAuraSettingsTwoPanes(): Boolean {
    val heightDp = auraWindowInfo().heightDp
    val paneWidthDp = auraPaneWidthDp()
    return remember(paneWidthDp, heightDp) { auraSettingsUsesTwoPanes(paneWidthDp, heightDp) }
}

/** A page opened in its welcome mode (`?onboarding=true`) is a step of the welcome, never a pane of Ajustes. */
private fun NavBackStackEntry.isOnboarding(): Boolean = arguments?.getBoolean("onboarding") == true

/**
 * A step of the welcome: a page in its welcome mode, or a page «Conecta tu música» opened (it sits right above
 * [WELCOME_CONNECT_ROUTE], e.g. «Restaurar copia» → `settings/backup_restore`). The same test as MainActivity's
 * `inOnboarding` (row 871). An entry no longer on the back stack (being popped) is not one: the move it is part of always
 * involves the entry below it, which is the welcome itself or a page that is not a step of it.
 */
/**
 * Owner 2026-12-02: was [entry] opened from Ajustes? True when the entries right below it, through any screens Ajustes opens
 * in its pane, reach Ajustes itself or one of its pages.
 */
private fun NavController.openedFromSettings(entry: NavBackStackEntry): Boolean {
    val stack = currentBackStack.value
    var index = stack.indexOfFirst { it.id == entry.id } - 1
    while (index >= 0) {
        val route = stack[index].destination.route
        if (auraSettingsIsPaneRoute(route)) return true
        if (auraSettingsRouteBase(route) !in AURA_SETTINGS_PANE_FROM_SETTINGS) return false
        index--
    }
    return false
}

/**
 * Row 1136: was [entry] opened by the Ajustes index itself (the entry right below it is `settings`)? Review: or is it a
 * sub-screen of a screen the index opened (Migrar listas ▸ Tidal)? Then that screen's route; else null.
 */
private fun NavController.indexScreenOf(entry: NavBackStackEntry): String? {
    val stack = currentBackStack.value
    // Second review: an entry the index marked itself (opened beside a page from outside Ajustes) counts as well.
    val marked = stack.map { below ->
        runCatching { below.savedStateHandle.get<Boolean>(AURA_SETTINGS_FROM_INDEX_KEY) == true }.getOrDefault(false)
    }
    return auraSettingsIndexScreenBelow(stack.map { it.destination.route }, stack.indexOfFirst { it.id == entry.id }, marked)
}

private fun NavController.isWelcomeStep(entry: NavBackStackEntry): Boolean {
    if (entry.isOnboarding()) return true
    val stack = currentBackStack.value
    val index = stack.indexOfFirst { it.id == entry.id }
    return index > 0 && stack[index - 1].destination.route == WELCOME_CONNECT_ROUTE
}

/**
 * Row 958: does the TV form draw its own page for [entry]? Not when Ajustes opened it (row 925: a pane of Ajustes, which
 * stays as it is on the TV) nor when it is a step of the welcome (row 871): those keep the page they always drew.
 */
fun NavController.tvDrawsOwnPage(entry: NavBackStackEntry): Boolean = !openedFromSettings(entry) && !isWelcomeStep(entry)

/**
 * For the NavHost's transitions: is the move from [from] to [to] only a change of the right pane of the two-pane Ajustes?
 * Then it has no transition (the full-width slide would carry the unchanged index out and back in). False on a phone,
 * when leaving Ajustes, and for a step of the welcome: the app's own transition runs as before.
 */
fun auraSettingsInstantSwap(navController: NavController, from: NavBackStackEntry, to: NavBackStackEntry): Boolean =
    auraSettingsSwapIsInstant(
        twoPanes = AuraSettingsPanes.twoPanesNow,
        fromRoute = from.destination.route,
        fromOnboarding = navController.isWelcomeStep(from),
        toRoute = to.destination.route,
        toOnboarding = navController.isWelcomeStep(to),
    )

/**
 * Row 1150 (owner 2026-12-13: «cada sección que toco hace un destello»): is [entry], whose exit is running, being left by a change
 * of the right pane only (the instant swap above)? Its successor is the entry now on top. Review 2: while the predictive back
 * gesture runs, [entry] is still on top and its exit already runs toward the entry below it (the pop transitions of an instant
 * swap are none too, so both copies of the index were drawn over each other while the finger was down): that entry is its
 * successor then. Cancelling the gesture ends the exit, and the copy draws again.
 */
private fun NavController.leftByInstantSwap(entry: NavBackStackEntry): Boolean {
    val current = currentBackStackEntry ?: return false
    if (current.id != entry.id) return auraSettingsInstantSwap(this, entry, current)
    val below = previousBackStackEntry ?: return false
    return auraSettingsInstantSwap(this, entry, below)
}

/**
 * Row 1150: true while the Ajustes route drawing this two-pane index is being left by an instant swap. Read only when
 * drawing (AuraSettingsScreen.kt): the instant swap has no exit transition, so the NavHost keeps the copy it leaves on
 * screen until the swap ends, under the new copy; both copies are drawn on the same ground, so their glass groups and
 * their pages showed through each other — the flash. Defaults to never left.
 */
internal val LocalAuraSettingsFrameLeft = staticCompositionLocalOf<() -> Boolean> { { false } }

/**
 * Wraps the screen of an Ajustes route ([AURA_SETTINGS_ROUTE], or a page of [AURA_SETTINGS_PANE_ROUTES] /
 * [AURA_SETTINGS_PANE_CHILDREN]). The page as it always was — or, on a two-pane window with the new interface and not
 * in welcome mode, the same page in the right pane of the Ajustes index. `settings` itself draws its own two panes.
 *
 * The page is movable content, so folding or unfolding the device while it is open keeps its scroll and its state
 * instead of building it again.
 */
@Composable
fun AnimatedVisibilityScope.AuraSettingsPaneFrame(
    navController: NavController,
    entry: NavBackStackEntry,
    content: @Composable () -> Unit,
) {
    val twoPanes = rememberAuraSettingsTwoPanes()
    SideEffect { AuraSettingsPanes.twoPanesNow = twoPanes }
    SideEffect { auraSettingsTwoPanesShown.value = twoPanes }
    val route = entry.destination.route
    val currentContent by rememberUpdatedState(content)
    val page = remember { movableContentOf { currentContent() } }
    // Decided once per entry: what sits below an entry never changes while it is on the stack, and while it is being
    // popped it is no longer there to be looked up.
    val welcome = remember(entry) { navController.isWelcomeStep(entry) }
    val selection = remember(entry) { auraSettingsPaneSelectionOf(route, navController.openedFromSettings(entry)) }
    // Row 1113 («C · Dial»): the Ajustes pages wear the Dial template, never on the TV or the car nor in welcome mode; the jump
    // dial only on an upright phone with the page alone on screen.
    val dialRoute = remember(entry) { auraSettingsDialRoute(route) }
    val tvOrCar = rememberIsTvOrCar()
    // Row 1136: a screen the index itself opened in the right pane highlights its own row (never on the TV or the car).
    val indexSelection = remember(entry, tvOrCar) {
        if (tvOrCar) selection else navController.indexScreenOf(entry) ?: selection
    }
    val window = auraWindowInfo()
    val uprightPhone = window.widthClass == AuraWidthClass.Compact && !window.isCompactHeight
    // Row 1137 (owner 2026-12-13): the template wherever the new design is on — phone, landscape, fold and tablet (the
    // right pane too); the old design, the TV and the car as before. The jump dial stays on the upright phone only.
    val newDesign = rememberAuraNewHomeScale() != null
    // Row 1150: this route's exit (EnterExitState.PostExit, set in the same pass that composes the next route) read when drawing.
    val left = remember(entry) { { transition.targetState == EnterExitState.PostExit && navController.leftByInstantSwap(entry) } }
    // Row 1150 (review): the cover's scheme by this route's own, so it never changes while this route is on screen.
    val coverScheme = auraCoverThemeRoute(route)
    // Row 1213: the screen stands on the Ajustes ground — the shell's under every `settings/…` page and `uptime`, and under any
    // screen in the right pane, as the index beside it (MainActivity's `auraShellScreenBackground` gate).
    val onSettingsGround = coverScheme || (selection != null && twoPanes && !welcome)
    CompositionLocalProvider(LocalAuraSettingsFrameLeft provides left) {
    CompositionLocalProvider(LocalAuraOnSettingsGround provides onSettingsGround) {
    AuraCoverThemeEntryScope(enabled = coverScheme) {
    AuraSettingsDialScope(enabled = dialRoute && !welcome && !tvOrCar && newDesign, jumpAllowed = uprightPhone && !twoPanes) {
    if (selection == null || !twoPanes || welcome) {
        page()
    } else {
        AuraSettingsIndexHost(navController = navController, hostRoute = route.orEmpty(), page = page, selection = indexSelection)
    }
    }
    }
    }
    }
}

/**
 * Row 1213 (owner 2026-12-14, «que el mismo fondo degradado lo muestre en todos los ajustes… todo tiene que coincidir»): does the
 * screen stand on the ground the shell paints for Ajustes (the index's own)? Set by [AuraSettingsPaneFrame]. A page that paints
 * its own flat ground there leaves it out on the new design's deep ground ([auraOnSettingsDeepGround]).
 */
internal val LocalAuraOnSettingsGround = staticCompositionLocalOf { false }

/**
 * Row 1213: true where a page that painted the flat [AuraPalette.Ground] over the whole screen must let the Ajustes deep ground
 * (the index's, the song's tone fading to black) show instead — the new design's deep ground only (never the TV, the car,
 * AMOLED or a custom Fondo: [AuraPalette.FlatGround]); its bar then wears [AuraTopAppBar]'s plate.
 */
@Composable
internal fun auraOnSettingsDeepGround(): Boolean = LocalAuraOnSettingsGround.current && AuraPalette.FlatGround

/**
 * Row 1150 (review): [AuraSettingsPanes.twoPanesNow] as snapshot state, for the shell to read ([rememberAuraSettingsScreenInPane]).
 * Written by every Ajustes frame after it composes, only when the window changes between one pane and two.
 */
private val auraSettingsTwoPanesShown = mutableStateOf(false)

/**
 * Row 1150 (review; owner 2026-12-13: «cada sección que toco hace un destello»): is [entry] a screen Ajustes opened in its right
 * pane that is not a `settings/…` page (Estadísticas, Cuenta, Migrar listas, Escuchar juntos…)? The frame then draws the index
 * beside it, and the index stands on the ground the shell paints for the Ajustes pages: the shell keeps painting it under these
 * screens too, or every pick between one of them and a page turned the whole index from the cover's ground to the flat theme
 * ground and back. Decided once per entry on top (what sits below an entry never changes while it is on top).
 */
@Composable
fun rememberAuraSettingsScreenInPane(navController: NavController, entry: NavBackStackEntry?): Boolean {
    val twoPanes = auraSettingsTwoPanesShown.value
    return remember(navController, entry, twoPanes) {
        if (entry == null || !twoPanes) return@remember false
        val route = entry.destination.route
        auraSettingsRouteBase(route) in AURA_SETTINGS_PANE_FROM_SETTINGS &&
            !navController.isWelcomeStep(entry) &&
            auraSettingsPaneSelectionOf(route, navController.openedFromSettings(entry)) != null
    }
}
