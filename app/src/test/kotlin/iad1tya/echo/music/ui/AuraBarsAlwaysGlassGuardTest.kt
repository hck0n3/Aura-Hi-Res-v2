package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1051 — owner 2026-12-09: «Que la barra y el mini reproductor nunca pierdan el cristal, sin importar en dónde o en qué
 * pantalla estemos, y las animaciones sí o sí, y su comportamiento en todas las pantallas es igual que la de BitChord».
 *
 * Pinned as source text: on the new design's phone (not wide, not TV / car) the bar and the mini always draw BitChord's liquid
 * glass and the bar is always its GlassNavBar (folds on scroll, Buscar included), whatever «Activar Liquid Glass», «Cristal
 * interactivo», «Barra de navegación de cristal» or «Mini reproductor de cristal» say — but the Modo alto rendimiento still
 * turns both glass and fold off (owner: «salvo si tú enciendes el Modo rendimiento: entonces barra opaca para ahorrar
 * batería»); the page layer they sample is recorded for them; below API 31 they keep their plate; the wide capsule and the previous design still follow
 * the user's switches.
 */
class AuraBarsAlwaysGlassGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the new design's phone bar and mini ignore the Liquid Glass switches, and only they do`() {
        val fixed = main("ui/newui/AuraFixedGlass.kt")
        assertTrue(fixed.contains("fun GlassEffectConfig.auraBarsGlass(): GlassEffectConfig =\n    if (AuraNavFold.glassBar) copy(globalEnabled = true, interactive = true, navBarEnabled = true, miniPlayerEnabled = true) else this"))
        assertTrue("API < 31 keeps the plate", fixed.contains("if (!isGlassSupported()) return this"))

        val bars = main("ui/newui/AuraNewDesignBars.kt")
        val expanded = bars.substringAfter("private fun AuraNewDesignExpandedBar(").substringBefore("internal fun RowScope.AuraNewDesignTab(")
        assertTrue(expanded.contains("val glassConfig = LocalGlassEffectConfig.current.auraBarsGlass()"))
        assertTrue(expanded.contains("val liquid = glassConfig.interactive && glassConfig.globalEnabled && isGlassSupported() && glassConfig.navBarEnabled"))
        assertTrue("the plate below API 31", expanded.contains("else -> Modifier.background(AuraFixedGlass.Container)"))
        // The wide capsule (not a phone) keeps the user's switches.
        val capsule = bars.substringAfter("internal fun AuraNewDesignWideCapsule(")
        assertTrue(capsule.contains("val glass = LocalGlassEffectConfig.current\n"))
        assertFalse(capsule.contains("auraBarsGlass()"))

        val shell = main("ui/newui/AuraShell.kt")
        val mini = shell.substringAfter("fun AuraMiniPlayer(").substringBefore("private fun Modifier.pointerInputSwipe(")
        assertTrue(mini.contains("val bitChordTransport = fixedGlass && widePillMode == null"))
        assertTrue(mini.contains("val pillGlassConfig = LocalGlassEffectConfig.current.let { if (bitChordTransport) it.auraBarsGlass() else it }"))
        assertTrue(mini.contains("pillGlassConfig.interactive && pillGlassConfig.globalEnabled && isGlassSupported() &&"))
        assertTrue("the plate below API 31", mini.contains("Modifier.background(AuraFixedGlass.Container)"))
        // The previous design's bar keeps the user's switches.
        val oldBar = shell.substringAfter("fun AuraNavigationBar(").substringBefore("private fun AuraNavIndicator(")
        assertTrue(oldBar.contains("val glassConfig = LocalGlassEffectConfig.current\n"))

        val callers = File(root, "app/src/main/kotlin/com/music/echo").walkTopDown()
            .filter { it.isFile && it.extension == "kt" && it.name != "AuraFixedGlass.kt" && it.readText().contains(".auraBarsGlass()") }
            .map { it.name }.sorted().toList()
        assertEquals(listOf("AuraNewDesignBars.kt", "AuraShell.kt"), callers)
    }

    @Test
    fun `MainActivity makes the bar BitChord's GlassNavBar everywhere and records the layer the glass samples`() {
        val main = main("MainActivity.kt")
        assertTrue(main.contains("val navGlassBar = newDesignPhone && !auraWideBottom && !tvShell && !highPerfMode &&\n                    iad1tya.echo.music.ui.component.isGlassSupported()"))
        // The Modo alto rendimiento vetoes the glass bar (and with it the forced glass and the fold), and the user's own config
        // under it has no glass either: glassEffectConfig's globalEnabled carries the same veto.
        assertTrue(main.contains("globalEnabled = liquidGlassGlobalEnabled && glassRuntimeAllowed,"))
        assertTrue(main.contains("val glassRuntimeAllowed = !highPerfMode"))
        // The Liquid Glass switches stay out of the glass bar.
        val glassBar = main.substringAfter("val navGlassBar =").substringBefore("\n                if (")
        assertFalse(glassBar.contains("LiquidGlass"))
        assertFalse(glassBar.contains("navGlass"))
        val allowed = main.substringAfter("val navFoldAllowed =").substringBefore("\n                val ")
        assertFalse("Buscar folds too, as BitChord's bar does on every page", allowed.contains("inAuraSearchRoute"))
        // The NavHost's layer is recorded for the bar and the mini (never on the WebView logins).
        val navHost = main.substringAfter("NavHost(").substringBefore("navigationBuilder(")
        assertTrue(navHost.contains("(navGlassBar && currentRoute != \"login\" && currentRoute != \"spotify_login\")"))
        assertEquals(1, Regex("""Modifier\.layerBackdrop\(appBackdrop\)""").findAll(main).count())
        // Battery: the cover colours' clock steps at the glass rate under the always-on bar glass too.
        val ticker = main.substringAfter("AuraAmbientMotionTicker(").substringBefore("\n                    )")
        assertTrue(ticker.contains("navGlassBar"))
        assertTrue(ticker.contains("!playerBottomSheetState.isExpanded"))
    }
}
