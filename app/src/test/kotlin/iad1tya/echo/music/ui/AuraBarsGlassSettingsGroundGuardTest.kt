package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1228 — owner 2026-12-14 (screenshot of Ajustes ▸ «Actualización de Aura Hi-Res»): «En ninguna pantalla debe perder el liquid
 * glass de las barras de abajo eso no me gusta».
 *
 * The Ajustes pages are transparent: the shell paints their ground (`auraShellScreenBackground`, rows 379 / 1213) on the box
 * AROUND the NavHost, outside the layer the bar and mini glass sample (`Modifier.layerBackdrop(appBackdrop)` on the NavHost). So
 * there the glass refracted only the layer's flat `baseBg` and read as an opaque pill. Pinned as source text: the recorded layer
 * carries the same ground under the same screens (only while it is recorded), and the shell keeps painting it on screen as before.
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

    @Test
    fun `the layer the bottom bars' glass samples carries the Ajustes ground`() {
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
    fun `the shell still paints the same ground on screen, under the same screens`() {
        val main = main("MainActivity.kt")
        val box = main.substringAfter(".padding(end = splitContentEnd)").substringBefore("Modifier.shellHazeSource(shellHazeState)")
        assertTrue(box.contains(".auraShellScreenBackground(\n"))
        assertTrue(box.contains(groundGate))
        assertTrue(box.contains(groundGateTail))
        // The two gates are the same expression: the copy in the layer never paints a screen the shell does not.
        assertEquals(2, Regex(Regex.escape(groundGate)).findAll(main).count())
        assertEquals(2, Regex(Regex.escape(groundGateTail)).findAll(main).count())
    }
}
