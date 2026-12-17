package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rows 1230 / 1231 — owner 2026-12-14 (screenshot of Ajustes ▸ «Actualización de Aura Hi-Res»): «En ninguna pantalla debe perder el
 * liquid glass de las barras de abajo eso no me gusta».
 *
 * What the bottom bars' glass samples must be what the user sees behind them, on every screen:
 * - Row 1230: the Ajustes pages are transparent and the shell paints their ground (`auraShellScreenBackground`, rows 379 / 1213) on
 *   the box AROUND the NavHost, outside the layer the liquid glass samples (`Modifier.layerBackdrop(appBackdrop)` on the NavHost):
 *   the recorded layer carries the same ground under the same screens (only while it is recorded).
 * - Row 1231: (a) the basic blur (haze) source sat BEFORE that ground in the box, so it recorded no ground either: the source now
 *   comes first. (b) Behind any transparent page the Scaffold shows its default container colour
 *   (`MaterialTheme.colorScheme.background`), while the liquid layer filled `surfaceContainer` and the haze source nothing: both now
 *   start from that same colour.
 */
class AuraBarsGlassSettingsGroundGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val groundGate =
        "enabled = currentRoute?.startsWith(\"settings/\") == true || currentRoute == \"uptime\" ||\n"
    private val groundGateTail = "(currentRoute == \"settings\" && settingsPageOnScreen) || settingsScreenInPane,"
    // The layer's recording condition (row 1051), as the NavHost writes it and as the shell's copy of the ground reads it.
    private val recordedInNavHost = "if ((glassEffectConfig.interactive &&\n" +
        "                                                glassEffectConfig.globalEnabled &&\n" +
        "                                                glassEffectConfig.anyComponentEnabled) ||\n" +
        "                                                (navGlassBar && currentRoute != \"login\" && currentRoute != \"spotify_login\")\n" +
        "                                            ) {\n" +
        "                                                // Row 1230"
    private val shellLobesOff = "intensity = if ((glassEffectConfig.interactive &&\n" +
        "                                                glassEffectConfig.globalEnabled &&\n" +
        "                                                glassEffectConfig.anyComponentEnabled) ||\n" +
        "                                            (navGlassBar && currentRoute != \"login\" && currentRoute != \"spotify_login\")\n" +
        "                                        ) 0f else 0.32f,"
    private val cutoutPad = ".windowInsetsPadding(cutoutInsets.only(WindowInsetsSides.Horizontal))"

    @Test
    fun `the layer the bottom bars' liquid glass samples carries the Ajustes ground`() {
        val main = main("MainActivity.kt")
        val navHost = main.substringAfter("NavHost(").substringBefore("navigationBuilder(")
        // Recorded together with the page, right inside the layer, only while the layer is recorded (row 1051's condition).
        assertTrue(navHost.contains("(navGlassBar && currentRoute != \"login\" && currentRoute != \"spotify_login\")"))
        assertTrue(navHost.contains("Modifier.layerBackdrop(appBackdrop).auraShellScreenBackground(\n"))
        assertTrue(navHost.contains(groundGate))
        assertTrue(navHost.contains(groundGateTail))
        // Still ONE recorded layer (row 1051), never moved off the NavHost.
        assertEquals(1, Regex("""Modifier\.layerBackdrop\(appBackdrop\)""").findAll(main).count())
    }

    @Test
    fun `the shell paints the same ground on screen, inside the basic blur's source`() {
        val main = main("MainActivity.kt")
        val box = main.substringAfter(".padding(end = splitContentEnd)").substringBefore(cutoutPad)
        val source = box.indexOf("Modifier.shellHazeSource(shellHazeState).background(baseBg)")
        val ground = box.indexOf(".auraShellScreenBackground(\n")
        assertTrue("the haze source records the Scaffold's colour", source >= 0)
        assertTrue("the Ajustes ground comes after the source, so the source records it", ground > source)
        assertTrue(box.substring(ground).contains(groundGate))
        assertTrue(box.substring(ground).contains(groundGateTail))
        // The two gates are the same expression: the copy in the layer never paints a screen the shell does not.
        assertEquals(2, Regex(Regex.escape(groundGate)).findAll(main).count())
        assertEquals(2, Regex(Regex.escape(groundGateTail)).findAll(main).count())
        // Review (rule 7): while the layer is recorded the NavHost's opaque copy covers the shell's, so the shell's draws no
        // lobes (no redraw on each ambient tick under it), on the same condition as the layer's recording.
        assertTrue(box.substring(ground).contains(shellLobesOff))
        assertTrue(main.substringAfter("NavHost(").substringBefore("navigationBuilder(").contains(recordedInNavHost))
    }

    @Test
    fun `both glass sources start from the colour the Scaffold shows behind a transparent page`() {
        val main = main("MainActivity.kt")
        assertTrue(main.contains("val baseBg = MaterialTheme.colorScheme.background\n"))
        // Row 1520: the same colour, read through a State so the backdrop is never rebuilt (AppBackdropStableGuardTest).
        assertTrue(main.contains("val baseBgNow = androidx.compose.runtime.rememberUpdatedState(baseBg)\n"))
        assertTrue(main.contains("val appBackdrop = rememberLayerBackdrop {\n                    drawRect(baseBgNow.value)\n                    drawContent()"))
        // The shell's Scaffold keeps Material's default container colour (colorScheme.background): no containerColor of its own.
        val scaffold = main.substringAfter("\n                    Scaffold(").substringBefore("Row(Modifier.fillMaxSize()) {")
        assertFalse(scaffold.contains("\n                        containerColor ="))
    }
}
