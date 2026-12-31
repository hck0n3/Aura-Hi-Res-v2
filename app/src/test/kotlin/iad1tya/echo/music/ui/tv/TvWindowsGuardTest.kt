package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry 985 (owner 2026-12-06, T18): «los menús flotantes y ventanas flotantes en el TV siempre tienen que tener el mismo
 * estilo de Spotify, porque puse algo aleatorio y la ventana que me salió no me salió en ese estilo». «Aleatorio» on every TV list
 * page and in the TV player asks «¿Continuar o empezar de nuevo?» through the shared dialog, which only took the TV menu's look
 * when opened from a TV menu: from a TV page it was the phone's glass plate. Every shared window opened from a TV page or the TV
 * player now draws as one opened from a TV menu; the smart-mix menu of «Aleatorio»'s long press is the TV menu panel on the TV.
 */
class TvWindowsGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `a window opened from a TV page is a TV window, and only there`() {
        val design = main("ui/tv/TvDesign.kt")
        assertTrue(design.contains("internal fun insideTvScreen(): Boolean = LocalTvScaled.current"))
        val host = main("ui/tv/TvMenuHost.kt")
        assertTrue(host.contains("internal fun needsTvWindowSkin(): Boolean = !LocalTvMenuSkin.current && insideTvScreen()"))
        assertTrue(host.contains("internal fun opensTvWindow(): Boolean = LocalTvMenuSkin.current || insideTvScreen()"))
        val skin = host.substringAfter("internal fun TvWindowSkin(").substringBefore("\n}\n")
        assertTrue(skin.contains("LocalTvMenuSkin provides true"))
        assertTrue(skin.contains("LocalOverlayHazeState provides null"))
        // Settings and the phone never wrap their screens in TvScaled: only the TV pages and the TV shell's chrome do.
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertFalse(Regex("""TvScaled \{ *[A-Za-z]*Settings""").containsMatchIn(nav))
    }

    @Test
    fun `the shared windows take the TV skin before any phone path`() {
        val dialogs = main("ui/component/Dialog.kt")
        for (fn in listOf("fun DefaultDialog(", "fun ListDialog(")) {
            val body = dialogs.substringAfter(fn)
            val tv = body.indexOf("if (needsTvWindowSkin()) {")
            assertTrue("$fn: no TV branch", tv >= 0)
            assertTrue("$fn: the TV branch must come first", tv < body.indexOf("val skin = rememberAuraPanelSkin()"))
            assertTrue(body.substring(tv).startsWith("if (needsTvWindowSkin()) {\n        TvWindowSkin {"))
        }
        // The remote lands on the window's first control, as in the TV menu.
        assertTrue(dialogs.contains(".then(if (LocalTvMenuSkin.current) Modifier.tvInitialFocus().focusGroup() else Modifier)"))

        val material = main("ui/component/AuraMaterialDialogs.kt")
        for (fn in listOf("fun AuraAlertDialog(", "fun AuraModalBottomSheet(")) {
            val body = material.substringAfter(fn)
            val tv = body.indexOf("if (needsTvWindowSkin()) {\n        TvWindowSkin {")
            assertTrue("$fn: no TV branch", tv >= 0)
            assertTrue("$fn: the TV branch must come first", tv < body.indexOf("val skin = rememberAuraPanelSkin()"))
        }

        val download = main("ui/newui/AuraDownloadSheet.kt").substringAfter("fun AuraDownloadSheet(")
        val tv = download.indexOf("if (iad1tya.echo.music.ui.tv.needsTvWindowSkin()) {")
        assertTrue("AuraDownloadSheet: no TV branch", tv >= 0)
        assertTrue(tv < download.indexOf("val inWindowGlass ="))
    }

    @Test
    fun `the shuffle question shows the remote's ring and starts on Continue on the TV`() {
        val prompt = main("ui/component/ShuffleMemoryPrompt.kt")
        assertTrue(prompt.contains("val tvWindow = opensTvWindow() || tvShellPage"))
        // «Gestionar» of a list on the TV is not a TV page (no TvScaled): the question is still the TV window there.
        assertTrue(prompt.contains("val tvShellPage = !opensTvWindow() && rememberIsTvShell()"))
        assertTrue(prompt.contains("if (tvShellPage) TvWindowSkin(dialog) else dialog()"))
        assertTrue(prompt.contains("confirmButton = if (tvWindow) resetButton else continueButton,"))
        assertTrue(prompt.contains("dismissButton = if (tvWindow) continueButton else resetButton,"))
        assertTrue(Regex("""modifier = Modifier\.tvFocusable\(tvOrCar, scaleFocused = 1f\)""").findAll(prompt).count() == 2)
        // The lap restart still awaits the wipe and moves the cycle (rows 232, 577).
        assertTrue(prompt.contains("database.clearEnhancedContext(id)"))
        assertTrue(prompt.contains("database.incrementEnhancedCycle(id, now)"))

        val history = main("ui/tv/TvHistoryScreen.kt")
        assertTrue(Regex("""modifier = Modifier\.tvFocusable\(tvOrCar, scaleFocused = 1f\)""").findAll(history).count() == 2)
    }

    @Test
    fun `the smart mix menu of Aleatorio is the TV menu panel on the TV, the glass dropdown elsewhere`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        val tv = screen.indexOf("if (rememberIsTvShell()) {\n                    // T18")
        assertTrue("no TV branch for the smart mix menu", tv >= 0)
        val branch = screen.substring(tv, screen.indexOf("} else AuraGlassMenu(expanded = smartMixMenu", tv))
        assertTrue(branch.contains("TvMenuPanel("))
        assertTrue(branch.contains("visible = smartMixMenu,"))
        assertTrue(branch.contains("R.string.smart_mix_desc"))
        assertTrue(branch.contains("R.string.shuffle_plain_desc"))
        assertTrue(branch.contains("onClick = pickShuffle,"))
        assertTrue(branch.contains("onClick = pickSmartMix,"))
        assertTrue(screen.contains("} else AuraGlassMenu(expanded = smartMixMenu, onDismissRequest = { smartMixMenu = false }) {"))
    }
}
