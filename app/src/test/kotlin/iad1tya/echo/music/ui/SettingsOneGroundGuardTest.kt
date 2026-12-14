package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1206 (owner 2026-12-14): «QUE EL MISMO FONDO DEGRADADO LO MUESTRE EN TODOS LOS AJUSTES, PORQUE CUANDO TOCO UNA DE LAS OPCIONES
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
}
