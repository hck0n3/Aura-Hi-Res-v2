package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 812 (owner H17, 2026-11-24): crossfade curve 4 is labelled after what CrossfadeMath really does (both songs
 * together, one lowering while the other rises). Only the label changed: the stored values and the key stay as they were,
 * so nobody's saved curve moves on update.
 */
class CrossfadeCurveLabelGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `curve 4 carries the clearer name and the old misleading one is gone`() {
        val settings = main("ui/screens/settings/PlayerSettings.kt")
        assertTrue(settings.contains("4 -> \"Cruce natural (una baja mientras la otra sube)\""))
        assertFalse(settings.contains("Ascenso (entra rápido, sale lento)"))
        // Ajustes ▸ Acerca de names the default curve too: it must match the label the player settings show.
        val about = main("ui/screens/settings/AboutScreen.kt")
        assertTrue(about.contains("8 segundos con la curva Cruce natural,"))
        assertFalse(about.contains("curva Ascenso"))
    }

    @Test
    fun `stored values and key are unchanged`() {
        val settings = main("ui/screens/settings/PlayerSettings.kt")
        // Owner 2026-12-17: curve 1 left the list (same gains as 4); App.kt moves a stored 1 to 4 once.
        assertTrue(settings.contains("values = listOf(0, 2, 3, 4, 5, 6, 7, 8),"))
        assertTrue(main("App.kt").contains("if (p[iad1tya.echo.music.constants.CrossfadeCurveKey] == 1) p[iad1tya.echo.music.constants.CrossfadeCurveKey] = 4"))
        assertTrue(settings.contains("onCrossfadeCurveChange(it)"))
        val keys = main("constants/PreferenceKeys.kt")
        assertTrue(keys.contains("val CrossfadeCurveKey = intPreferencesKey(\"crossfadeCurve\")"))
    }
}
