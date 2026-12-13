package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.auraSettingsIndexScrollOwner
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1150 (owner 2026-12-13, two-pane Ajustes: «cada sección que toco hace un destello y se queda seleccionado lo
 * que seleccione pero me desplaza el menú de ajustes al inicio por cada botón que toco»). Every page of the two-pane Ajustes
 * is its own route with its own copy of the index: the copies share one scroll state, and the copy a pick leaves stops
 * drawing as soon as the next one is on screen. No Android SDK in the unit job: the wiring is pinned on the source text.
 */
class SettingsIndexSwapGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val screen by lazy { main("ui/newui/AuraSettingsScreen.kt") }
    private val frame by lazy { main("ui/newui/AuraSettingsTwoPane.kt") }

    @Test
    fun `the index scroll is kept by the entry the picks never replace`() {
        // `settings` under the pages.
        assertEquals(1, auraSettingsIndexScrollOwner(listOf("home", "settings", "settings/sound"), 2))
        assertEquals(1, auraSettingsIndexScrollOwner(listOf("home", "settings"), 1))
        assertEquals(1, auraSettingsIndexScrollOwner(listOf("home", "settings", "settings/backup_restore", "migration", "migration/tidal"), 4))
        assertEquals(1, auraSettingsIndexScrollOwner(listOf("home", "settings", "settings/storage?autoOpenExportPicker=true"), 2))
        // No `settings` (a page opened from the account sheet, the player…): the screen it was opened from.
        assertEquals(0, auraSettingsIndexScrollOwner(listOf("home", "settings/about"), 1))
        assertEquals(0, auraSettingsIndexScrollOwner(listOf("home", "settings/about", "stats"), 2))
        assertEquals(1, auraSettingsIndexScrollOwner(listOf("home", "album/x", "settings/update", "update"), 3))
        // The bottom page is never popped: it keeps the scroll itself.
        assertEquals(0, auraSettingsIndexScrollOwner(listOf("settings/about"), 0))
        assertEquals(-1, auraSettingsIndexScrollOwner(listOf("home", "settings/about"), -1))
        assertEquals(-1, auraSettingsIndexScrollOwner(emptyList(), 0))
    }

    @Test
    fun `every two-pane copy of the index uses one scroll state, a phone its own`() {
        assertTrue(screen.contains(
            "val scrollState = if (twoPanes) {\n        rememberAuraSettingsIndexScroll(navController) { sharedScroll?.get<Int>(INDEX_KEY_SCROLL) ?: 0 }\n    } else {\n        phoneScroll\n    }",
        ))
        val helper = screen.substringAfter("private fun rememberAuraSettingsIndexScroll(").substringBefore("\n}\n")
        assertTrue(helper.contains("val self = LocalViewModelStoreOwner.current as? NavBackStackEntry"))
        assertTrue(helper.contains("auraSettingsIndexScrollOwner(stack.map { it.destination.route }, stack.indexOfFirst { it.id == self?.id })"))
        // Review 2: one state per owner entry, built without reflection and looked up ONCE per copy — a copy still drawing its
        // exit after its owner was popped must never touch the destroyed entry's store.
        assertTrue(helper.contains("val holder = remember(owner) {"))
        assertTrue(helper.contains("override fun <T : ViewModel> create(modelClass: Class<T>): T = AuraSettingsIndexScroll(initial()) as T"))
        assertTrue(helper.contains("ViewModelProvider(owner, factory)[INDEX_KEY_SCROLL, AuraSettingsIndexScroll::class.java]"))
        assertFalse("never read from the store at each recomposition", helper.contains("viewModel("))
        assertTrue(helper.contains("return holder.state"))
        assertTrue(screen.contains("private class AuraSettingsIndexScroll(initial: Int) : ViewModel() {\n    var state = ScrollState(initial)\n        private set"))
        // Review 2: a visit opened from another screen ends with its last copy; the next one starts at the top.
        assertTrue(helper.contains("if (auraSettingsIndexScrollRestarts(stack.map { it.destination.route }, stack.indexOfFirst { it.id == owner.id })) {\n                holder.restart()"))
        // The stored place is still written at the end of a gesture, never per frame (row 873).
        assertTrue(screen.contains("if (!moving) sharedScroll[INDEX_KEY_SCROLL] = scrollState.value"))
        assertFalse(screen.contains("remember(sharedScroll) { ScrollState("))
    }

    @Test
    fun `the copy a pick leaves stops drawing, read when drawing`() {
        assertTrue("every frame knows its own exit", frame.contains("fun AnimatedVisibilityScope.AuraSettingsPaneFrame("))
        assertTrue(frame.contains(
            "val left = remember(entry) { { transition.targetState == EnterExitState.PostExit && navController.leftByInstantSwap(entry) } }",
        ))
        assertTrue(frame.contains("CompositionLocalProvider(LocalAuraSettingsFrameLeft provides left) {"))
        val leftBy = frame.substringAfter("private fun NavController.leftByInstantSwap(entry: NavBackStackEntry): Boolean {").substringBefore("\n}")
        assertTrue(leftBy.contains("if (current.id != entry.id) return auraSettingsInstantSwap(this, entry, current)"))
        // Review 2: during the predictive back gesture the entry is still on top and its exit runs toward the entry below.
        assertTrue("also while the back gesture seeks",
            leftBy.contains("val below = previousBackStackEntry ?: return false\n    return auraSettingsInstantSwap(this, entry, below)"))
        assertTrue(frame.contains("internal val LocalAuraSettingsFrameLeft = staticCompositionLocalOf<() -> Boolean> { { false } }"))
        // Only the two panes; a phone keeps the app's own page motion.
        val twoPanes = screen.substringAfter("// ── Two panes: the index on the left, the page on the right")
        assertTrue(twoPanes.contains("val left = LocalAuraSettingsFrameLeft.current\n    Box(Modifier.fillMaxSize().drawWithContent { if (!left()) drawContent() }) {"))
        assertFalse(screen.substringBefore("// ── Two panes: the index on the left, the page on the right").contains("LocalAuraSettingsFrameLeft"))
        // The four transitions still skip the slide for a change of the right pane (row 873).
        val activity = main("MainActivity.kt")
        assertEquals(4, Regex(Regex.escape("if (iad1tya.echo.music.ui.newui.auraSettingsInstantSwap(navController, initialState, targetState)) {")).findAll(activity).count())
    }

    @Test
    fun `nothing of the shell changes between the index and its pages`() {
        val activity = main("MainActivity.kt")
        // Back to the index, the cover's ground stays while the page is still on screen; and under a screen Ajustes opened in its
        // right pane (the TV too). Review 2: only while `settings` is the screen that stays, and read as one derived boolean.
        assertTrue(activity.contains("val navVisibleEntries = navController.visibleEntries.collectAsState()"))
        assertTrue(activity.contains("navVisibleEntries.value.any { iad1tya.echo.music.ui.newui.auraCoverThemeRoute(it.destination.route) }"))
        assertTrue(activity.contains("val settingsPageOnScreen by remember(navVisibleEntries) {\n                    derivedStateOf {"))
        assertTrue(activity.contains("(currentRoute == \"settings\" && settingsPageOnScreen) || settingsScreenInPane,"))
        assertFalse(activity.contains("settingsScreenInPane && !tvShell"))
        val inPane = frame.substringAfter("fun rememberAuraSettingsScreenInPane(").substringBefore("\n}")
        assertTrue(inPane.contains("auraSettingsRouteBase(route) in AURA_SETTINGS_PANE_FROM_SETTINGS"))
        assertTrue(inPane.contains("!navController.isWelcomeStep(entry)"))
        assertTrue(inPane.contains("auraSettingsPaneSelectionOf(route, navController.openedFromSettings(entry)) != null"))
        assertTrue(frame.contains("SideEffect { auraSettingsTwoPanesShown.value = twoPanes }"))
        // A page leaving back to the index keeps its top inset; the index clears only the status bar itself.
        val top = activity.substringAfter("top = when {").substringBefore("auraOwnsHeader -> 0.dp")
        assertTrue(top.contains("currentRoute == \"settings\" && settingsPageOnScreen -> AppBarHeight"))
        assertFalse(screen.contains("LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Top)"))
        // The cover's scheme follows each screen's own route, not the route on top.
        assertTrue(frame.contains("val coverScheme = auraCoverThemeRoute(route)"))
        assertTrue(frame.contains("AuraCoverThemeEntryScope(enabled = coverScheme) {"))
        val cover = main("ui/newui/AuraCoverTheme.kt")
        assertTrue(cover.contains("fun auraCoverThemeRoute(route: String?): Boolean = route?.startsWith(\"settings/\") == true || route == \"uptime\""))
        assertTrue(cover.contains("val app = LocalAuraAppColorScheme.current ?: MaterialTheme.colorScheme"))
        assertTrue(cover.contains("CompositionLocalProvider(LocalAuraAppColorScheme provides (LocalAuraAppColorScheme.current ?: base)) {"))
    }

    @Test
    fun `the cover's routes are the shell's`() {
        assertTrue(iad1tya.echo.music.ui.newui.auraCoverThemeRoute("settings/sound"))
        assertTrue(iad1tya.echo.music.ui.newui.auraCoverThemeRoute("settings/ytm_sync?onboarding={onboarding}"))
        assertTrue(iad1tya.echo.music.ui.newui.auraCoverThemeRoute("uptime"))
        assertFalse(iad1tya.echo.music.ui.newui.auraCoverThemeRoute("settings"))
        assertFalse(iad1tya.echo.music.ui.newui.auraCoverThemeRoute("stats"))
        assertFalse(iad1tya.echo.music.ui.newui.auraCoverThemeRoute(null))
    }

    @Test
    fun `a visit opened from another screen starts the index at the top`() {
        // `settings` or a page keeps the scroll itself: it never starts again while it is on the stack.
        assertFalse(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home", "settings"), 1))
        assertFalse(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("settings/about"), 0))
        // The opener while a page (or a screen opened over one) is still above it: the same visit.
        assertFalse(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home", "settings/about"), 0))
        assertFalse(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home", "settings/about", "album/x"), 0))
        assertFalse(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home", "stats"), 0))
        // The visit is over.
        assertTrue(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home"), 0))
        assertTrue(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home", "album/x"), 0))
        assertTrue(iad1tya.echo.music.ui.newui.auraSettingsIndexScrollRestarts(listOf("home"), -1))
    }
}
