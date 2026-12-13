package iad1tya.echo.music.ui

import iad1tya.echo.music.ui.newui.AURA_SETTINGS_DIAL_SCREENS
import iad1tya.echo.music.ui.newui.AURA_SETTINGS_INDEX_SCREENS
import iad1tya.echo.music.ui.newui.AURA_SETTINGS_LISTEN_TOGETHER_PANE
import iad1tya.echo.music.ui.newui.AURA_SETTINGS_PANE_FROM_SETTINGS
import iad1tya.echo.music.ui.newui.auraSettingsDialRoute
import iad1tya.echo.music.ui.newui.AURA_SETTINGS_FROM_INDEX_KEY
import iad1tya.echo.music.ui.newui.auraSettingsIndexScreenBelow
import iad1tya.echo.music.ui.newui.auraSettingsOutsidePops
import iad1tya.echo.music.ui.newui.auraSettingsIsPaneRoute
import iad1tya.echo.music.ui.newui.auraSettingsSwapIsInstant
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1136 and 1137 (owner 2026-12-13, tablet / fold: «Quiero la exploración de los ajustes como lo hacen las
 * MacBook… sin la necesidad de abrir otras pantallas» and «El CONTENIDO que muestra del lado derecho tiene que tener el
 * mismo estilo de los ajustes»). No Android SDK in the unit job: the wiring is pinned on the source text.
 */
class SettingsMasterDetailGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val screen by lazy { main("ui/newui/AuraSettingsScreen.kt") }
    private val frame by lazy { main("ui/newui/AuraSettingsTwoPane.kt") }

    @Test
    fun `the two-pane index scrolls under the floating bar and its last row clears it`() {
        val index = screen.substringAfter("val indexColumn: @Composable (Modifier) -> Unit = { columnModifier ->")
            .substringBefore(") {\n            Spacer(")
        assertTrue("only the start side outside the scroll with two panes", index.contains("if (twoPanes) WindowInsetsSides.Start\n"))
        assertFalse(index.contains("WindowInsetsSides.Start + WindowInsetsSides.Bottom"))
        val afterScroll = index.substringAfter(".verticalScroll(scrollState)")
        assertTrue("the bar + mini gap is inside the scroll, phone and two panes alike",
            afterScroll.contains(".windowInsetsPadding(LocalPlayerAwareWindowInsets.current.only(WindowInsetsSides.Bottom))"))
        assertFalse("no two-pane exception any more", afterScroll.contains("if (twoPanes) Modifier"))
    }

    @Test
    fun `the index's own screens open in the right pane on a two-pane window, never on the TV or the car`() {
        assertEquals(listOf("stats", "migration", "listen_together_from_topbar"), AURA_SETTINGS_INDEX_SCREENS)
        AURA_SETTINGS_INDEX_SCREENS.forEach { assertTrue("$it is drawn beside the index", it in AURA_SETTINGS_PANE_FROM_SETTINGS) }
        assertTrue(screen.contains("val screensInPane = twoPanes && !tvOrCar"))
        assertTrue(screen.contains("fun AuraSettingsEntry.opensScreen(route: String): AuraSettingsEntry = if (screensInPane) opensPage(route) else this"))
        assertTrue(screen.contains("AuraSettingsEntry(statsText) { navController.navigate(\"stats\") }.opensScreen(\"stats\")"))
        assertTrue(screen.contains("AuraSettingsEntry(migrateText) { navController.navigate(\"migration\") }.opensScreen(\"migration\")"))
        // «Escuchar juntos»: the right pane with two panes, its tab on a phone, the TV and the car (as before).
        assertTrue(screen.contains(
            "if (screensInPane) navController.navigate(AURA_SETTINGS_LISTEN_TOGETHER_PANE)\n" +
                "                        else navController.navigateAsTab(Screens.ListenTogether.route)\n" +
                "                    }.opensScreen(AURA_SETTINGS_LISTEN_TOGETHER_PANE)",
        ))
        assertEquals("listen_together_from_topbar", AURA_SETTINGS_LISTEN_TOGETHER_PANE)
        val nav = main("ui/screens/NavigationBuilder.kt")
        val reg = nav.substringAfter("route = \"listen_together_from_topbar\",").substringBefore("\n    composable(")
        assertTrue(reg.contains("AuraSettingsPaneFrame(navController, it) {"))
        assertTrue(reg.contains("ListenTogetherScreen(navController, showTopBar = true)"))
        // Its own top bar is drawn over the page, so the shell reserves its height there as on every settings page.
        assertTrue(main("MainActivity.kt").contains(
            "currentRoute == iad1tya.echo.music.ui.newui.AURA_SETTINGS_LISTEN_TOGETHER_PANE -> AppBarHeight",
        ))
        // Moving to and from them is a change of the right pane only (no full-width slide).
        AURA_SETTINGS_INDEX_SCREENS.forEach {
            assertTrue(auraSettingsSwapIsInstant(true, "settings", false, it, false))
            assertTrue(auraSettingsSwapIsInstant(true, it, false, "settings/sound", false))
            assertFalse("a phone keeps its slide", auraSettingsSwapIsInstant(false, "settings", false, it, false))
            assertFalse(auraSettingsIsPaneRoute(it))
        }
    }

    @Test
    fun `picked from the index they replace the page on the right and highlight their own row`() {
        val replace = screen.substringAfter("fun replaceShownPage(target: String) {").substringBefore("\n    }")
        assertTrue(replace.contains("target !in AURA_SETTINGS_INDEX_SCREENS"))
        // Review of 924f6b48: with no `settings` on the stack (a page opened from the player, Biblioteca, Descargas…) a
        // screen of its own stacks on the shown page, as before, instead of popping it and opening over the whole window.
        assertTrue(replace.contains("if (!navController.hasSettingsBelow()) {"))
        assertTrue(replace.contains("repeat(auraSettingsOutsidePops(routes, target)) { navController.popBackStack() }"))
        // Second review: and never a copy or a growing chain there. A screen of the index stacks on the page…
        assertEquals(0, auraSettingsOutsidePops(listOf("home", "settings/sound"), "stats"))
        // …alternating screens of the index replaces the one on top (and its sub-screens)…
        assertEquals(1, auraSettingsOutsidePops(listOf("home", "settings/sound", "stats"), "migration"))
        assertEquals(2, auraSettingsOutsidePops(listOf("home", "settings/sound", "migration", "migration/tidal"), "stats"))
        // …and a page replaces the page under them too, so picking «Sonido» again builds it once: [home, sound].
        assertEquals(2, auraSettingsOutsidePops(listOf("home", "settings/sound", "stats"), "settings/sound"))
        assertEquals("as before row 1136", 1, auraSettingsOutsidePops(listOf("home", "settings/sound"), "settings/performance"))
        assertEquals("a page's own sub-screen is not a screen of the index", 0,
            auraSettingsOutsidePops(listOf("home", "settings/sound", "settings/equalizer"), "stats"))
        assertEquals("never the bottom entry", 0, auraSettingsOutsidePops(listOf("settings/sound"), "settings/performance"))
        assertTrue(replace.indexOf("hasSettingsBelow()") < replace.indexOf("navController.popBackStack(AURA_SETTINGS_ROUTE"))
        assertTrue(screen.contains("currentBackStack.value.any { it.destination.route == AURA_SETTINGS_ROUTE }"))
        // Their own row is lit when the index opened them, and stays lit on their sub-screens (Migrar listas ▸ Tidal).
        assertEquals("migration", auraSettingsIndexScreenBelow(listOf("home", "settings", "migration"), 2))
        assertEquals("migration", auraSettingsIndexScreenBelow(listOf("home", "settings", "migration", "migration/tidal"), 3))
        assertEquals("migration", auraSettingsIndexScreenBelow(listOf("settings", "migration", "migration/amazon"), 2))
        assertEquals("stats", auraSettingsIndexScreenBelow(listOf("settings", "stats"), 1))
        assertEquals(AURA_SETTINGS_LISTEN_TOGETHER_PANE, auraSettingsIndexScreenBelow(listOf("settings", AURA_SETTINGS_LISTEN_TOGETHER_PANE), 1))
        // Opened from Copias de seguridad it keeps that row (null: the frame's own selection stays).
        assertEquals(null, auraSettingsIndexScreenBelow(listOf("settings", "settings/backup_restore", "migration", "migration/tidal"), 3))
        assertEquals(null, auraSettingsIndexScreenBelow(listOf("settings", "settings/backup_restore", "migration"), 2))
        // Opened from outside Ajustes, or a page: nothing of its own.
        assertEquals(null, auraSettingsIndexScreenBelow(listOf("home", "settings/sound", "stats"), 2))
        assertEquals(null, auraSettingsIndexScreenBelow(listOf("home", "migration", "migration/tidal"), 2))
        assertEquals(null, auraSettingsIndexScreenBelow(listOf("settings", "settings/sound"), 1))
        assertEquals(null, auraSettingsIndexScreenBelow(listOf("settings", "migration"), -1))
        assertTrue(frame.contains("if (tvOrCar) selection else navController.indexScreenOf(entry) ?: selection"))
        assertTrue(frame.contains("return auraSettingsIndexScreenBelow(stack.map { it.destination.route }, stack.indexOfFirst { it.id == entry.id }, marked)"))
        // Second review: opened by the index beside a page from outside Ajustes, the entry marks itself and lights its row.
        assertEquals("migration", auraSettingsIndexScreenBelow(listOf("home", "settings/sound", "migration"), 2, listOf(false, false, true)))
        assertEquals("migration",
            auraSettingsIndexScreenBelow(listOf("home", "settings/sound", "migration", "migration/apple"), 3, listOf(false, false, true, false)))
        assertEquals("unmarked (Copias de seguridad's own row) it keeps Copias",
            null, auraSettingsIndexScreenBelow(listOf("home", "settings/backup_restore", "migration"), 2, listOf(false, false, false)))
        assertTrue(screen.contains("?.savedStateHandle?.set(AURA_SETTINGS_FROM_INDEX_KEY, true)"))
        assertTrue(frame.contains("below.savedStateHandle.get<Boolean>(AURA_SETTINGS_FROM_INDEX_KEY) == true"))
        assertEquals("aura_settings_from_index", AURA_SETTINGS_FROM_INDEX_KEY)
        assertTrue(frame.contains("AuraSettingsIndexHost(navController = navController, hostRoute = route.orEmpty(), page = page, selection = indexSelection)"))
    }

    @Test
    fun `Suscripcion Pro opens in the right pane with two panes, over the window only on the TV and in the car`() {
        assertTrue(screen.contains("if (showSubscribe && screensInPane) subscribeScreen()"))
        assertTrue(screen.contains("if (showSubscribe && !screensInPane) subscribeScreen()"))
        // Still the licence's own screen, untouched (AGENTS.md rule 6).
        assertEquals(2, Regex("""SubscriptionEntryScreen\(""").findAll(screen).count())
        val licence = main("license/LicenseScreens.kt")
        assertTrue(licence.contains("fun SubscriptionEntryScreen(\n    onActivated: () -> Unit,\n    onBack: () -> Unit,"))
        // Review of 924f6b48: while it is in the right pane its own row is lit (not the page under it)…
        assertTrue(screen.contains("val subscribeInPane = showSubscribe && screensInPane\n    val selectedPage = if (twoPanes && !subscribeInPane) selection else null"))
        assertTrue(screen.contains("subscribeSelected = subscribeInPane,"))
        assertTrue(screen.contains("Modifier.clip(auraSettingsSegmentShape(first = false, last = true)).auraSettingsSelected(true)"))
        // …and any row picked — the lit one under it included — closes it and shows its page; it is not saved for later.
        val opens = screen.substringAfter("fun AuraSettingsEntry.opensPage(route: String): AuraSettingsEntry {").substringBefore("\n    }")
        assertTrue(opens.indexOf("if (subscribeInPane) showSubscribe = false") in 0 until opens.indexOf("if (shownPage != route) {"))
        assertTrue(screen.contains("if (subscribeInPane) showSubscribe = false\n                                replaceShownPage(route)"))
    }

    @Test
    fun `row 1137 - every settings page wears the group style wherever the new design is on`() {
        assertTrue(frame.contains("val newDesign = rememberAuraNewHomeScale() != null"))
        assertTrue(frame.contains(
            "AuraSettingsDialScope(enabled = dialRoute && !welcome && !tvOrCar && newDesign, jumpAllowed = uprightPhone && !twoPanes) {",
        ))
        assertFalse("no longer the upright phone only", frame.contains("&& dialPhone"))
        // The new design's gate already leaves the TV, the car and the old design out.
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains(
            "return if (newDesignOn && !isTvOrCar) auraNewHomeUserScale(homeRichLayout, gridItemSize) else null",
        ))
        // One seam: every page's groups (and IntegrationCard, an adapter onto it) take the group branch inside the scope.
        val group = main("ui/component/Material3SettingsGroup.kt")
        assertTrue(group.contains("if (dialPage != null && skin.darkGround && !glass) {"))
        assertTrue(main("ui/component/IntegrationCard.kt").contains("    Material3SettingsGroup(\n        title = title,"))
        // The equalizer's two screens stay out (AGENTS.md rule 6).
        val panes = main("ui/newui/AuraSettingsPanes.kt")
        assertTrue(panes.contains("return base.startsWith(\"settings/\") && base != \"settings/equalizer\" && base != \"settings/sound/autoeq\""))
    }

    @Test
    fun `row 1137 - the pages that draw their own blocks wear the Dial plates too, the equalizer and the own designs stay out`() {
        assertEquals(
            listOf("update", "uptime", "account", "migration", "migration/tidal", "migration/apple", "migration/amazon"),
            AURA_SETTINGS_DIAL_SCREENS,
        )
        (AURA_SETTINGS_DIAL_SCREENS + listOf("settings/about", "settings/changelog", "settings/terms", "settings/privacy_policy"))
            .forEach { assertTrue(it, auraSettingsDialRoute(it)) }
        // AGENTS.md rule 6 and their own approved designs.
        listOf("settings/equalizer", "settings/sound/autoeq", "stats", "listen_together_from_topbar", "settings")
            .forEach { assertFalse(it, auraSettingsDialRoute(it)) }
        // The shared pieces: off «C · Dial» each one hands back exactly what the page drew before.
        val group = main("ui/component/Material3SettingsGroup.kt")
        assertTrue(group.contains("internal val AuraSettingsDialPlateFill: Color = AuraSearchSolidFill"))
        assertTrue(group.contains("    if (!auraSettingsDialOn()) {\n        content()\n        return\n    }"))
        assertTrue(group.contains("if (auraSettingsDialOn()) copy(fill = AuraSettingsDialPlateFill, line = Color.Transparent) else this"))
        assertTrue(group.contains("if (auraSettingsDialOn()) clip(AuraSettingsDialPlateShape).background(AuraSettingsDialPlateFill) else this"))
        assertTrue("AuraCard is a plate there", main("ui/component/AuraMaterialChrome.kt").contains("val dialPlate = auraSettingsDialOn()"))
        // Page by page.
        val pages = mapOf(
            "ui/screens/settings/AboutScreen.kt" to "AuraSettingsDialIconSquare(",
            "ui/screens/settings/FeedbackScreen.kt" to "AuraSettingsDialPlate {",
            "ui/screens/settings/LogsScreen.kt" to "rememberAuraPanelSkin().dialPlates()",
            "ui/screens/settings/ThemeScreen.kt" to "AuraSettingsDialPlateLabel(",
            "ui/screens/settings/TasteScreen.kt" to "AuraSettingsDialPlate(title = stringResource(R.string.taste_local_title))",
            "ui/screens/settings/UptimeScreen.kt" to "AuraSettingsDialPlateLabel(",
            "ui/screens/settings/SubscriptionCleanupScreen.kt" to ".auraSettingsDialRowPlate()",
            "ui/screens/settings/TvLinkScreens.kt" to "auraSettingsDialOn()",
            "echomusic/changelog/changelogscreen.kt" to "AuraSettingsDialPlate(title = section.title.takeIf { dialPlates && it.isNotBlank() }) {",
            "echomusic/updater/echomusicupdater.kt" to "iad1tya.echo.music.ui.component.AuraSettingsDialPlateLabel(section.title)",
            "ui/component/UpdaterComponents.kt" to "auraSettingsDialOn() -> AuraSettingsDialPlateFill",
            "legal/TermsScreens.kt" to "auraSettingsDialOn()",
            "ui/newui/AuraMigrationScreen.kt" to "if (dial) AuraSettingsDialPlateFill else AuraPalette.CardFill",
            "ui/screens/AccountScreen.kt" to "modifier = dialTile\n",
        )
        pages.forEach { (path, pin) -> assertTrue("$path: $pin", main(path).contains(pin)) }
        // Second review: no empty plate for a changelog section with no items, the candidates' text clear of the plate's
        // rounded end, and the About dividers start with the text after the square.
        assertTrue(main("echomusic/changelog/changelogscreen.kt").contains(
            "if (dialPlates && section.items.isEmpty()) {\n                                            if (section.title.isNotBlank()) AuraSettingsDialPlateLabel(section.title)",
        ))
        assertEquals(2, Regex("""\.auraSettingsDialRowInset\(\),""").findAll(main("ui/screens/settings/SubscriptionCleanupScreen.kt")).count())
        assertTrue(main("ui/component/Material3SettingsGroup.kt").contains("if (auraSettingsDialOn()) padding(start = 4.dp, end = 14.dp) else this"))
        assertTrue(main("ui/screens/settings/AboutScreen.kt").contains("Modifier.padding(start = if (auraSettingsDialOn()) 64.dp else 78.dp, end = 20.dp)"))
        // Nothing is dropped from them: the texts and actions are the same calls as before.
        val feedback = main("ui/screens/settings/FeedbackScreen.kt")
        assertEquals(3, Regex("""AuraSettingsDialPlate \{""").findAll(feedback).count())
        assertEquals(3, Regex("""modifier = dialTile""").findAll(main("ui/screens/AccountScreen.kt")).count())
    }
}
