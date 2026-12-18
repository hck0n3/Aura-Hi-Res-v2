package iad1tya.echo.music.ui.newui

/*
 * AJUSTES IN TWO PANES ON A WIDE WINDOW (plan, phase 1 item 2; registry row 873).
 *
 * On an unfolded foldable or a tablet the settings index stays on the LEFT and the page the user picked opens on the
 * RIGHT. The pages are the SAME routes and the SAME screens as on a phone: each page route is registered through
 * `auraSettingsPane` (AuraSettingsTwoPane.kt), which, only on a wide window, draws the index beside it. A phone (and a
 * phone on its side) never sees any of this: the page is drawn exactly as before.
 *
 * This file is pure (no Android, no Compose) so the decisions are tested on the JVM.
 */

/** The Ajustes index itself. */
const val AURA_SETTINGS_ROUTE = "settings"

/**
 * Every page the Ajustes index opens straight away. These are the destinations the index rows of AuraSettingsScreen
 * navigate to; on a wide window each one is shown in the right pane with the index on the left.
 * Not here, on purpose: «Estadísticas» (`stats`), «Migrar listas» (`migration`) and «Escuchar juntos» (`listen_together`)
 * are screens of their own; on a two-pane window they open in the right pane too ([AURA_SETTINGS_INDEX_SCREENS], row 1136).
 */
val AURA_SETTINGS_PANE_ROUTES: List<String> = listOf(
    "settings/player",
    "settings/sound",
    "settings/performance",
    "settings/content",
    "settings/ai",
    "settings/accounts",
    "settings/ytm_sync",
    "settings/lastfm",
    "settings/cloud",
    "settings/storage",
    "settings/integrations/listen_together",
    "settings/device_sync",
    "settings/aura_services",
    "settings/backup_restore",
    "settings/privacy",
    "settings/appearance",
    "settings/logs",
    "settings/feedback",
    "settings/playback_rescue",
    "settings/update",
    "settings/about",
)

/**
 * Pages opened FROM one of the pages above, shown in the right pane too, with their parent highlighted in the index.
 * Left out on purpose: the equalizer (`settings/equalizer`, a full screen of its own) and every page that is not under
 * one index page (terms, privacy policy, changelog, playback decryption, Spotify import): they open over the whole window
 * as before.
 */
val AURA_SETTINGS_PANE_CHILDREN: Map<String, String> = mapOf(
    "settings/appearance/theme" to "settings/appearance",
    "settings/appearance/liquidglass" to "settings/appearance",
    "settings/content/romanization" to "settings/content",
    "settings/content/hidden" to "settings/content",
    "settings/content/my_taste" to "settings/content",
    "settings/sound/autoeq" to "settings/sound",
    "settings/accounts/subscription_cleanup" to "settings/accounts",
    "settings/accounts/tv_link_receive" to "settings/accounts",
    "settings/accounts/tv_link_send" to "settings/accounts",
    "settings/device_sync/held" to "settings/device_sync",
    "settings/ai/taste" to "settings/ai",
)

/**
 * Owner 2026-12-02 (Fold unfolded: «no quiero que nada me saque de esa pantalla cuando toque cualquier opción del menú de
 * ajustes o submenú; todo lo quiero ver en pantalla dividida»): the screens Ajustes opens that also open from elsewhere
 * (the equalizer from the player, Estadísticas from Inicio, the updater from the account sheet…). Opened FROM Ajustes they
 * are shown in the right pane, with the page they came from highlighted; opened from anywhere else they keep their own
 * full screen. The «Escuchar juntos» tab stays a tab of its own; Ajustes opens the same screen through
 * [AURA_SETTINGS_LISTEN_TOGETHER_PANE] (row 1136).
 */
val AURA_SETTINGS_PANE_FROM_SETTINGS: Map<String, String> = mapOf(
    "settings/equalizer" to "settings/sound",
    "settings/youtube_decryption" to "settings/player",
    "settings/changelog" to "settings/update",
    "update" to "settings/update",
    "settings/terms" to "settings/about",
    "settings/privacy_policy" to "settings/about",
    "settings/spotify_import" to "settings/accounts",
    "account" to "settings/accounts",
    "migration" to "settings/backup_restore",
    "migration/tidal" to "settings/backup_restore",
    "migration/apple" to "settings/backup_restore",
    "migration/amazon" to "settings/backup_restore",
    "uptime" to "settings/content",
    "onboarding_artists" to "settings/content",
    "onboarding_genres" to "settings/content",
    "stats" to "stats",
    AURA_SETTINGS_LISTEN_TOGETHER_PANE to AURA_SETTINGS_LISTEN_TOGETHER_PANE,
)

/**
 * Owner 2026-12-13 (row 1136, «como las MacBook»): on a two-pane window (never the TV or the car) the «Escuchar juntos» row
 * of the index opens the Listen Together screen in the right pane through this route (the same screen, with its own top
 * bar and back), instead of switching to its tab. A phone still switches to the tab.
 */
const val AURA_SETTINGS_LISTEN_TOGETHER_PANE = "listen_together_from_topbar"

/**
 * Row 1136: index rows that open a screen of their own, not a settings page. On a two-pane window (never the TV or the car)
 * they behave like a page: picked from the index they replace the page in the right pane, and their own row is highlighted.
 */
val AURA_SETTINGS_INDEX_SCREENS: List<String> = listOf("stats", "migration", AURA_SETTINGS_LISTEN_TOGETHER_PANE)

/**
 * Pure (review of row 1136): the screen of [AURA_SETTINGS_INDEX_SCREENS] the index itself opened that the entry at
 * [position] of [routes] (the back stack's routes, bottom first) belongs to — the entry itself, or the screen its chain of
 * sub-screens started from (Migrar listas ▸ Tidal) — or null: then the entry keeps the row it highlights anyway (Migrar
 * listas opened from Copias de seguridad keeps Copias de seguridad). The index opened it when `settings` is right below it,
 * or (second review: a page opened from outside Ajustes, with no `settings` on the stack) when the index marked the entry
 * ([openedByIndex], same positions as [routes]; see [AURA_SETTINGS_FROM_INDEX_KEY]).
 */
fun auraSettingsIndexScreenBelow(
    routes: List<String?>,
    position: Int,
    openedByIndex: List<Boolean> = emptyList(),
): String? {
    var index = position
    while (index > 0) {
        val base = auraSettingsRouteBase(routes[index]) ?: return null
        if (base in AURA_SETTINGS_INDEX_SCREENS) {
            return base.takeIf { routes[index - 1] == AURA_SETTINGS_ROUTE || openedByIndex.getOrElse(index) { false } }
        }
        if (auraSettingsIsPaneRoute(base) || base !in AURA_SETTINGS_PANE_FROM_SETTINGS) return null
        index--
    }
    return null
}

/**
 * Second review of row 1136: the saved-state key the index sets on an entry of [AURA_SETTINGS_INDEX_SCREENS] it opened
 * itself, so the entry lights its own row even with no `settings` below it (see [auraSettingsIndexScreenBelow]).
 */
const val AURA_SETTINGS_FROM_INDEX_KEY = "aura_settings_from_index"

/**
 * Pure (second review of row 1136): with no `settings` on the back stack (a settings page opened from the player,
 * Biblioteca, Descargas…), how many entries a pick of [target] in the index pops before it navigates. A screen of the
 * index on top — with its sub-screens (Migrar listas ▸ Tidal) — goes first, so alternating Estadísticas and Migrar listas
 * never grows the stack; a screen of the index then stacks on the page under it (that page keeps it in the right pane),
 * while a page also replaces the page under it, as before row 1136 — so picking the page that is under the screen builds it
 * again instead of piling a copy on top of it. The bottom entry is never popped.
 */
fun auraSettingsOutsidePops(routes: List<String?>, target: String): Int {
    var top = routes.lastIndex
    var index = routes.lastIndex
    while (index > 0) {
        val base = auraSettingsRouteBase(routes[index]) ?: break
        if (base in AURA_SETTINGS_INDEX_SCREENS) {
            top = index - 1
            break
        }
        if (auraSettingsIsPaneRoute(base) || base !in AURA_SETTINGS_PANE_FROM_SETTINGS) break
        index--
    }
    var pops = routes.lastIndex - top
    if (auraSettingsRouteBase(target) !in AURA_SETTINGS_INDEX_SCREENS && top > 0) pops++
    return pops
}

/**
 * Pure (row 1150): which entry of [routes] (the back stack's routes, bottom first) keeps the scroll of the two-pane index
 * drawn by the entry at [position]. Every pick in the index replaces the page above that entry, never the entry itself:
 * `settings` when it is on the stack under the page, else the screen the pages were opened from (or the bottom page,
 * which is never popped). So every copy of the index, one per page, reads the same scroll. -1 when [position] is not on
 * the stack.
 */
fun auraSettingsIndexScrollOwner(routes: List<String?>, position: Int): Int {
    if (position !in routes.indices) return -1
    var index = position
    while (index > 0) {
        val base = auraSettingsRouteBase(routes[index])
        if (base == AURA_SETTINGS_ROUTE) return index
        if (!auraSettingsIsPaneRoute(base) && base !in AURA_SETTINGS_PANE_FROM_SETTINGS) return index
        index--
    }
    return 0
}

/**
 * Pure (row 1150, review 2): does the index scroll kept by the entry at [ownerIndex] of [routes] start again from the top? Only
 * when that entry is the screen the pages were opened from (not `settings`, not a page of Ajustes) and no Ajustes route is right
 * above it any more: that visit is over, so the next one (from the account sheet, the player…) opens the index at the top, as
 * `settings` itself does. A page or a screen of its own opened over one (an album) keeps the visit alive.
 */
fun auraSettingsIndexScrollRestarts(routes: List<String?>, ownerIndex: Int): Boolean {
    if (ownerIndex !in routes.indices) return true
    if (auraSettingsIsIndexRoute(routes[ownerIndex])) return false
    val above = routes.getOrNull(ownerIndex + 1) ?: return true
    return !auraSettingsIsIndexRoute(above)
}

/** Pure: a route that draws or keeps the two-pane index — `settings`, one of its pages, or a screen it opens in its pane. */
private fun auraSettingsIsIndexRoute(route: String?): Boolean {
    val base = auraSettingsRouteBase(route) ?: return false
    return auraSettingsIsPaneRoute(base) || base in AURA_SETTINGS_PANE_FROM_SETTINGS
}

/** Pure: the pane selection of [route] when it was opened FROM Ajustes ([fromSettings]): the static one, or the owner's list. */
fun auraSettingsPaneSelectionOf(route: String?, fromSettings: Boolean): String? =
    auraSettingsPaneSelectionOf(route)
        ?: if (fromSettings) auraSettingsRouteBase(route)?.let { AURA_SETTINGS_PANE_FROM_SETTINGS[it] } else null

/** Index pane width bounds (dp) and the share of the pane it takes between them. */
const val AURA_SETTINGS_INDEX_MIN_WIDTH_DP = 300f
const val AURA_SETTINGS_INDEX_MAX_WIDTH_DP = 360f
const val AURA_SETTINGS_INDEX_WIDTH_FRACTION = 0.4f

/** A route pattern or a concrete route without its query: `settings/storage?autoOpenExportPicker=…` → `settings/storage`. */
fun auraSettingsRouteBase(route: String?): String? = route?.substringBefore('?')

/**
 * Pure: which index row a route highlights — the page itself, or the index page it was opened from. `null` = the route
 * is not shown in the right pane (it is not a settings page, or it keeps its own full screen).
 */
fun auraSettingsPaneSelectionOf(route: String?): String? {
    val base = auraSettingsRouteBase(route) ?: return null
    return when {
        base in AURA_SETTINGS_PANE_ROUTES -> base
        else -> AURA_SETTINGS_PANE_CHILDREN[base]
    }
}

/**
 * Pure (row 1113, «C · Dial» for the Ajustes pages): is this route a page that wears the Dial template? Every `settings/…`
 * page except the equalizer's two screens (AGENTS.md rule 6: the equalizer is only touched when the owner asks). The index
 * itself (`settings`) draws its own Dial (row 1111).
 */
fun auraSettingsDialRoute(route: String?): Boolean {
    val base = auraSettingsRouteBase(route) ?: return false
    return base.startsWith("settings/") && base != "settings/equalizer" && base != "settings/sound/autoeq" ||
        base in AURA_SETTINGS_DIAL_SCREENS
}

/**
 * Row 1137 (owner 2026-12-13, «todo lo quiero en ese estilo»): the screens Ajustes opens outside `settings/…` that wear the
 * Dial template too — «Actualización del sistema», «Estado de servicios», the account page and «Migrar listas» with its
 * three sources. Estadísticas, the artist and genre pickers and the Juntos screen keep their own approved designs.
 */
val AURA_SETTINGS_DIAL_SCREENS: List<String> =
    listOf("update", "uptime", "account", "migration", "migration/tidal", "migration/apple", "migration/amazon")

/** Pure: is this route drawn as part of the two-pane Ajustes (the index itself, or a page in the right pane)? */
fun auraSettingsIsPaneRoute(route: String?): Boolean =
    auraSettingsRouteBase(route) == AURA_SETTINGS_ROUTE || auraSettingsPaneSelectionOf(route) != null

/**
 * Pure: does Ajustes use two panes? The same rule as every other wide layout of the app (registry row 869): the pane the
 * screen is laid out in is medium or expanded (600 dp or more) and the window is not a phone on its side. [paneWidthDp] is
 * the CONTENT pane (narrower than the window while the split player is open), so the two panes never squeeze into it.
 */
fun auraSettingsUsesTwoPanes(paneWidthDp: Float, windowHeightDp: Float): Boolean =
    auraWidthClassOf(paneWidthDp) != AuraWidthClass.Compact && !isAuraCompactHeight(windowHeightDp)

/** Pure: width (dp) of the index pane: 40 % of the pane, never under 300 dp nor over 360 dp. */
fun auraSettingsIndexWidthDp(paneWidthDp: Float): Float =
    (paneWidthDp * AURA_SETTINGS_INDEX_WIDTH_FRACTION)
        .coerceIn(AURA_SETTINGS_INDEX_MIN_WIDTH_DP, AURA_SETTINGS_INDEX_MAX_WIDTH_DP)

/**
 * Pure: a move between two routes of the two-pane Ajustes, on a two-pane window, is a change of the RIGHT pane only, so it
 * has no screen transition (the full-width slide would carry the unchanged index out and back in). Every other move — a
 * phone, leaving Ajustes, a page shown in its welcome (onboarding) mode — keeps the app's usual transition.
 */
fun auraSettingsSwapIsInstant(
    twoPanes: Boolean,
    fromRoute: String?,
    fromOnboarding: Boolean,
    toRoute: String?,
    toOnboarding: Boolean,
): Boolean =
    twoPanes && !fromOnboarding && !toOnboarding && (
        (auraSettingsIsPaneRoute(fromRoute) && auraSettingsIsPaneRoute(toRoute)) ||
            // Owner 2026-12-02: a screen Ajustes opens in its right pane, and back from it (AURA_SETTINGS_PANE_FROM_SETTINGS).
            (auraSettingsIsPaneRoute(fromRoute) && auraSettingsRouteBase(toRoute) in AURA_SETTINGS_PANE_FROM_SETTINGS) ||
            (auraSettingsRouteBase(fromRoute) in AURA_SETTINGS_PANE_FROM_SETTINGS && auraSettingsIsPaneRoute(toRoute))
        )

/**
 * The last two-pane decision a composed Ajustes route made. Navigation's transition lambdas are not composable, so they
 * cannot measure the window: they read this. Written (a plain assignment, no state, nothing per frame) each time an Ajustes
 * route composes, which is always before a navigation away from it can start.
 */
object AuraSettingsPanes {
    @Volatile
    var twoPanesNow: Boolean = false

    /** The answer when no two-pane index is on screen. */
    val NotScrolling: () -> Boolean = { false }

    /**
     * Two panes: is the INDEX on the left being scrolled (dragged or flung) right now? The shell's app-bar scroll behavior
     * asks this in its `canScroll`: the index sits inside the same nested-scroll parent as the page on the right, so without
     * it scrolling the index would collapse or expand the page's top bar (e.g. the large title of «Acerca de»). The page's
     * own scroll still drives its bar. Registered by the composed two-pane index (AuraSettingsScreen.kt) and cleared when it
     * leaves; a phone never registers one. Read only when a scroll is dispatched: nothing per frame.
     */
    @Volatile
    var indexScrolling: () -> Boolean = NotScrolling
}
