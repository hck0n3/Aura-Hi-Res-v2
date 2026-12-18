package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1213 (owner 2026-12-14): «QUE EL MISMO FONDO DEGRADADO LO MUESTRE EN TODOS LOS AJUSTES, PORQUE CUANDO TOCO UNA DE LAS OPCIONES
 * QUE MUESTRA LOS AJUSTES EN EL LADO DERECHO NO COINCIDE CON EL MISMO COLOR; TODO TIENE QUE COINCIDIR».
 *  (1) Twelve screens Ajustes shows painted the flat cover tone over the whole screen (no fade to black): on the new design's
 *      deep ground, standing on the Ajustes ground, they are transparent and their bar wears the depth plate.
 *  (2) On the two-pane Ajustes every deep ground and bar plate lights the ONE ground under both panes (the shell's / the index's),
 *      not a second centre on the right pane.
 * Source guards (no Android SDK in the unit job).
 */
class SettingsOneGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the frame says when a screen stands on the Ajustes ground, as the shell paints it`() {
        val frame = main("ui/newui/AuraSettingsTwoPane.kt")
        assertTrue(frame.contains("internal val LocalAuraOnSettingsGround = staticCompositionLocalOf { false }"))
        assertTrue(frame.contains("val onSettingsGround = coverScheme || (selection != null && twoPanes && !welcome)"))
        assertTrue(frame.contains("CompositionLocalProvider(LocalAuraOnSettingsGround provides onSettingsGround) {"))
        // Only the new design's deep ground: never the TV, the car, AMOLED or a custom Fondo.
        assertTrue(frame.contains("internal fun auraOnSettingsDeepGround(): Boolean = LocalAuraOnSettingsGround.current && AuraPalette.FlatGround"))
        // The shell paints the Ajustes ground under the same screens (settings/…, uptime, a screen in the right pane).
        val shell = main("MainActivity.kt")
        assertTrue(shell.contains("enabled = currentRoute?.startsWith(\"settings/\") == true || currentRoute == \"uptime\" ||\n"))
        assertTrue(shell.contains("(currentRoute == \"settings\" && settingsPageOnScreen) || settingsScreenInPane,"))
        assertTrue(main("ui/newui/AuraCoverTheme.kt").contains("fun auraCoverThemeRoute(route: String?): Boolean = route?.startsWith(\"settings/\") == true || route == \"uptime\""))
    }

    @Test
    fun `the screens that painted the flat tone let the Ajustes deep ground show`() {
        val pages = listOf(
            "ui/screens/settings/AboutScreen.kt", "ui/screens/settings/LogsScreen.kt", "ui/screens/settings/FeedbackScreen.kt",
            "ui/screens/settings/UptimeScreen.kt", "ui/screens/settings/integrations/HeldRemovalsScreen.kt",
            "ui/screens/settings/integrations/DeviceSyncSettings.kt", "ui/screens/settings/integrations/ListenTogetherSettings.kt",
        )
        for (page in pages) {
            val src = main(page)
            assertTrue(page, src.contains("val deepSettings = skin.darkGround && auraOnSettingsDeepGround()"))
            assertTrue(page, src.contains("val ground = if (deepSettings) Color.Transparent else if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.surface"))
        }
        // Their Material bars: transparent container over AuraTopAppBar's plate; AuraTopAppBar ones: its depth.
        for (page in listOf("ui/screens/settings/AboutScreen.kt", "ui/screens/settings/LogsScreen.kt", "ui/screens/settings/FeedbackScreen.kt", "ui/screens/SpotifyImportScreen.kt", "echomusic/updater/echomusicupdater.kt")) {
            assertTrue(page, main(page).contains("LargeTopAppBar(\n                modifier = Modifier.auraSettingsBarPlate(deepSettings),"))
        }
        for (page in listOf("ui/screens/settings/UptimeScreen.kt", "ui/screens/settings/integrations/HeldRemovalsScreen.kt", "ui/screens/settings/integrations/DeviceSyncSettings.kt", "ui/screens/settings/integrations/ListenTogetherSettings.kt", "ui/screens/ListenTogetherScreen.kt")) {
            assertTrue(page, main(page).contains("deepGround = deepSettings,"))
        }
        val spotify = main("ui/screens/SpotifyImportScreen.kt")
        assertTrue(spotify.contains("val ground = if (deepSettings) Color.Transparent else if (skin.darkGround) AuraPalette.Ground else MaterialTheme.colorScheme.background"))
        val terms = main("legal/TermsScreens.kt")
        assertTrue(terms.contains("val ground = if (deepSettings) Color.Transparent else AuraPalette.Ground"))
        assertTrue(terms.contains("LargeTopAppBar(\n                    modifier = Modifier.auraSettingsBarPlate(deepSettings),"))
        // The blocking terms gate (first run) keeps its own ground.
        assertTrue(terms.contains(".fillMaxSize()\n                .background(AuraPalette.Ground)\n                .systemBarsPadding()"))
        val update = main("echomusic/updater/echomusicupdater.kt")
        assertTrue(update.contains("val deepSettings = premium && iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()"))
        assertTrue("the foot with the buttons too", update.contains("color = ground,\n                modifier = Modifier.fillMaxWidth().auraSettingsBarPlate(deepSettings)"))
        val together = main("ui/screens/ListenTogetherScreen.kt")
        assertTrue(together.contains(".background(if (deepSettings) Color.Transparent else if (auraDark) AuraPalette.Ground else MaterialTheme.colorScheme.background)"))
        // The plate is AuraTopAppBar's own, on the same gate.
        val chrome = main("ui/component/AuraMaterialChrome.kt")
        assertTrue(chrome.contains("if (on) drawBehind { drawRect(AuraPalette.GroundDrawn.copy(alpha = 0.94f)) }.auraGroundDepthPlate { AuraPalette.GroundDrawn } else this"))
    }

    @Test
    fun `the two panes light one ground`() {
        val bloom = main("ui/newui/AuraBloom.kt")
        assertTrue(bloom.contains("internal val LocalAuraSharedGroundWidth = staticCompositionLocalOf<androidx.compose.ui.unit.Dp?> { null }"))
        val node = bloom.substringAfter("internal class AuraDeepGroundNode(").substringBefore("\n}\n")
        assertTrue(node.contains("val shared = currentValueOf(LocalAuraSharedGroundWidth)?.toPx() ?: Float.NaN"))
        assertTrue("its own width elsewhere, as before", node.contains("groundWidth = if (shared.isNaN()) size.width else shared, offsetX = offsetX"))
        assertTrue("rule 7: no redraw for a slide off the shared ground", node.contains("if (currentValueOf(LocalAuraSharedGroundWidth) != null) invalidateDraw()"))
        assertEquals(1, Regex("""depth\.draw\(""").findAll(node).count())
        val plate = bloom.substringAfter("internal fun Modifier.auraGroundDepthPlate(").substringBefore("\n}\n")
        assertTrue(plate.contains("depth.draw(this, tone(), groundHeight = groundHeight, offsetY = top[0], groundWidth = sharedWidth, offsetX = left[0])"))
        assertFalse(plate.contains("auraPaneWidthDp()"))
        // Provided by the two-pane index around both panes, with the content pane's width (before the right pane overrides it).
        val screen = main("ui/newui/AuraSettingsScreen.kt")
        assertTrue(screen.contains("CompositionLocalProvider(LocalAuraSharedGroundWidth provides paneWidthDp.dp) {\n        Row("))
        assertTrue(screen.contains("val paneWidthDp = auraPaneWidthDp()\n    val indexWidth = auraSettingsIndexWidthDp(paneWidthDp).dp"))
        assertEquals("only Ajustes provides it", 1, Regex("""LocalAuraSharedGroundWidth provides""").findAll(screen).count())
    }

    /**
     * Review of row 1213: every screen the Ajustes right pane can show, by route. A new pane route fails here until its screen is
     * listed (and checked), so no page can slip back to a flat block next to the index's gradient.
     */
    private val paneScreens: Map<String, List<String>> = mapOf(
        "settings/player" to listOf("ui/screens/settings/PlayerSettings.kt"),
        "settings/sound" to listOf("ui/screens/settings/SoundSettings.kt"),
        "settings/performance" to listOf("ui/screens/settings/PerformanceSettings.kt"),
        "settings/content" to listOf("ui/screens/settings/ContentSettings.kt"),
        "settings/ai" to listOf("ui/screens/settings/AiSettings.kt"),
        "settings/accounts" to listOf("ui/screens/settings/AccountsScreen.kt"),
        "settings/ytm_sync" to listOf("ui/screens/settings/YtmSyncScreen.kt"),
        "settings/lastfm" to listOf("ui/screens/settings/LastFMSettingsScreen.kt"),
        "settings/cloud" to listOf("ui/screens/settings/CloudAccountsScreen.kt"),
        "settings/storage" to listOf("ui/screens/settings/StorageSettings.kt"),
        "settings/integrations/listen_together" to listOf("ui/screens/settings/integrations/ListenTogetherSettings.kt"),
        "settings/device_sync" to listOf("ui/screens/settings/integrations/DeviceSyncSettings.kt"),
        "settings/aura_services" to listOf("ui/screens/settings/integrations/AuraServicesSettings.kt"),
        "settings/backup_restore" to listOf("ui/screens/settings/BackupAndRestore.kt"),
        "settings/privacy" to listOf("ui/screens/settings/PrivacySettings.kt"),
        "settings/appearance" to listOf("ui/screens/settings/AppearanceSettings.kt"),
        "settings/logs" to listOf("ui/screens/settings/LogsScreen.kt"),
        "settings/feedback" to listOf("ui/screens/settings/FeedbackScreen.kt"),
        "settings/playback_rescue" to listOf("ui/screens/settings/PlaybackRescueScreen.kt"),
        "settings/update" to listOf("ui/screens/settings/UpdateSettings.kt"),
        "settings/about" to listOf("ui/screens/settings/AboutScreen.kt"),
        "settings/appearance/theme" to listOf("ui/screens/settings/ThemeScreen.kt"),
        "settings/appearance/liquidglass" to listOf("ui/screens/settings/GlassEffectSettings.kt"),
        "settings/content/romanization" to listOf("ui/screens/settings/RomanizationSettings.kt"),
        "settings/content/hidden" to listOf("ui/screens/settings/HiddenItemsScreen.kt"),
        "settings/content/my_taste" to listOf("ui/screens/settings/MyTasteScreen.kt"),
        "settings/sound/autoeq" to emptyList(), // the equalizer (AGENTS.md rule 6): not touched here
        "settings/accounts/subscription_cleanup" to listOf("ui/screens/settings/SubscriptionCleanupScreen.kt"),
        "settings/accounts/tv_link_receive" to listOf("ui/screens/settings/TvLinkScreens.kt"),
        "settings/accounts/tv_link_send" to listOf("ui/screens/settings/TvLinkScreens.kt"),
        "settings/device_sync/held" to listOf("ui/screens/settings/integrations/HeldRemovalsScreen.kt"),
        "settings/ai/taste" to listOf("ui/screens/settings/TasteScreen.kt"),
        "settings/equalizer" to emptyList(), // the equalizer (AGENTS.md rule 6): not touched here
        "settings/youtube_decryption" to listOf("ui/screens/settings/YoutubeDecryptionSettings.kt"),
        "settings/changelog" to listOf("echomusic/changelog/changelogscreen.kt"),
        "update" to listOf("echomusic/updater/echomusicupdater.kt"),
        "settings/terms" to listOf("legal/TermsScreens.kt"),
        "settings/privacy_policy" to listOf("legal/TermsScreens.kt"),
        "settings/spotify_import" to listOf("ui/screens/SpotifyImportScreen.kt"),
        "account" to listOf("ui/screens/AccountScreen.kt"),
        "migration" to listOf("ui/newui/AuraMigrationScreen.kt"),
        "migration/tidal" to listOf("ui/newui/AuraMigrationScreen.kt"),
        "migration/apple" to listOf("ui/newui/AuraMigrationScreen.kt"),
        "migration/amazon" to listOf("ui/newui/AuraMigrationScreen.kt"),
        "uptime" to listOf("ui/screens/settings/UptimeScreen.kt"),
        "onboarding_artists" to listOf("ui/screens/OnboardingArtistsScreen.kt"),
        "onboarding_genres" to listOf("ui/screens/OnboardingGenresScreen.kt"),
        "stats" to listOf("ui/newui/AuraStatsScreen.kt"),
        "listen_together_from_topbar" to listOf("ui/screens/ListenTogetherScreen.kt"),
    )

    /** The pane routes as AuraSettingsPanes.kt lists them (the three lists, by their string keys). */
    private fun paneRoutes(): Set<String> {
        val panes = main("ui/newui/AuraSettingsPanes.kt")
        fun block(start: String) = panes.substringAfter(start).substringBefore("\n)")
        val quoted = Regex("""^\s*"([^"]+)"""", RegexOption.MULTILINE)
        val routes = quoted.findAll(block("val AURA_SETTINGS_PANE_ROUTES: List<String> = listOf(")).map { it.groupValues[1] }.toMutableSet()
        routes += quoted.findAll(block("val AURA_SETTINGS_PANE_CHILDREN: Map<String, String> = mapOf(")).map { it.groupValues[1] }
        routes += quoted.findAll(block("val AURA_SETTINGS_PANE_FROM_SETTINGS: Map<String, String> = mapOf(")).map { it.groupValues[1] }
        assertTrue(panes.contains("    AURA_SETTINGS_LISTEN_TOGETHER_PANE to AURA_SETTINGS_LISTEN_TOGETHER_PANE,"))
        assertTrue(panes.contains("const val AURA_SETTINGS_LISTEN_TOGETHER_PANE = \"listen_together_from_topbar\""))
        routes += "listen_together_from_topbar"
        return routes
    }

    @Test
    fun `every screen the right pane can show lets the Ajustes deep ground through`() {
        assertEquals("a new Ajustes pane route needs its screen listed here (and checked)", paneRoutes(), paneScreens.keys)
        val flatGround = Regex("""AuraPalette\.Ground\b(?![A-Za-z])""")
        // The blocking terms gate (first run, never a pane) and the terms reader's dark scheme are the only flat tones allowed.
        val allowed = setOf(
            "                .background(AuraPalette.Ground)",
            "    background = AuraPalette.Ground,",
            "    surface = AuraPalette.Ground,",
        )
        for ((route, files) in paneScreens) {
            for (file in files.distinct()) {
                val src = main(file)
                for (line in src.lines()) {
                    val code = line.substringBefore("//").trimEnd()
                    if (code.trimStart().startsWith("*") || !flatGround.containsMatchIn(code) || code in allowed) continue
                    assertTrue("$route ($file): a flat tone not gated on the Ajustes deep ground: ${line.trim()}", code.contains("if (deepSettings) Color.Transparent"))
                }
                // Outside the cover scheme (settings/…, uptime) the app scheme's background is OPAQUE: a Scaffold there must set its
                // own container (gated), never take the default.
                if (!(route.startsWith("settings/") || route == "uptime")) {
                    var at = src.indexOf("Scaffold(")
                    while (at >= 0) {
                        var depth = 0
                        var end = at + "Scaffold".length
                        do {
                            when (src[end]) { '(' -> depth++; ')' -> depth-- }
                            end++
                        } while (depth > 0)
                        assertTrue("$route ($file): a Scaffold with the default opaque container", src.substring(at, end).contains("containerColor ="))
                        at = src.indexOf("Scaffold(", end)
                    }
                }
            }
        }
        // Row 1296 (review): a pane screen that paints the drawn flat ground (the split player's darkened tone) does it only off the
        // Ajustes deep ground, so the right pane keeps the index's one gradient.
        for (file in paneScreens.values.flatten().distinct()) {
            val src = main(file)
            for (line in src.lines()) {
                val code = line.substringBefore("//")
                if (code.contains("auraDrawnGroundOn()")) {
                    assertTrue("$file: ${line.trim()}", code.contains("&& !iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()") ||
                        (code.contains("&& !deepSettings") && src.contains("val deepSettings = auraDark && iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()")))
                } else if (code.contains("auraDrawnGround(")) {
                    assertTrue("$file: ${line.trim()}", code.contains("drawnGround"))
                }
            }
        }
        assertTrue(main("ui/screens/AccountScreen.kt").contains("val drawnGround = auraDrawnGroundOn() && !iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()"))
        assertTrue(main("ui/screens/ListenTogetherScreen.kt").contains("val drawnGround = iad1tya.echo.music.ui.component.auraDrawnGroundOn() && !deepSettings"))
        // The ones this review added: Servicios Aura (no bar of its own) and the two onboarding pickers from Contenido.
        val services = main("ui/screens/settings/integrations/AuraServicesSettings.kt")
        assertTrue(services.contains("val deepSettings = skin.darkGround && auraOnSettingsDeepGround()"))
        assertTrue(services.contains("Box(Modifier.fillMaxSize().background(ground)) {"))
        for (page in listOf("ui/screens/OnboardingArtistsScreen.kt", "ui/screens/OnboardingGenresScreen.kt")) {
            val src = main(page)
            assertTrue(page, src.contains("val deepSettings = iad1tya.echo.music.ui.newui.auraOnSettingsDeepGround()\n    Scaffold(\n        containerColor = if (deepSettings) androidx.compose.ui.graphics.Color.Transparent else MaterialTheme.colorScheme.background,"))
        }
    }
}
