package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1560 — owner 2026-12-16 (2.0.76-beta3, Ajustes ▸ «Actualización de Aura Hi-Res»): «El mini reproductor en esta pantalla sigue
 * saliendo igual sin cristal».
 *
 * Measured on both captures: the pill is one flat colour, the cover's ground tone under a light tint, while the bar beside it reads
 * as the page behind plus the glass tint. What showed was the pill's own opaque ground (`AuraGroundLayer` on `GroundRaised`) under
 * the glass. In the new design, with the liquid glass on the pill, there is no ground under it (like the bar), and the glass tint
 * sits at the user's «Opacidad», the bar's own tint, so the title stays legible.
 */
class MiniPillGlassOnlyGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private val shell: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraShell.kt")
            .also { assertTrue("AuraShell.kt se movió", it.isFile) }.readText()
    }

    @Test
    fun `the new design's glass pill draws no opaque ground under the glass`() {
        assertTrue(shell.contains("val pillGlassOnly = fixedGlass && pillInteractiveGlass\n"))
        val ground = shell.substringAfter("val pillGlassOnly = fixedGlass && pillInteractiveGlass\n").substringBefore("Row(")
        assertTrue("the ground is gated", ground.contains("if (!pillGlassOnly) Box("))
        assertTrue(ground.contains("base = AuraPalette.GroundRaised,"))
    }

    @Test
    fun `the glass-only pill wears the bar's tint at the user's opacity`() {
        val glass = shell.substringAfter("val pillGlassOnly = fixedGlass && pillInteractiveGlass\n")
            .substringAfter("Modifier.liquidGlassInteractive(").substringBefore(")\n")
        assertTrue(glass.contains("minScrim = if (pillGlassOnly) pillGlassConfig.surfaceOpacity else 0.12f,"))
        val recipe = File(root, "app/src/main/kotlin/com/music/echo/ui/component/GlassEffect.kt").readText()
        assertTrue("the floor is capped by the opacity", recipe.contains("val floor = minScrim.coerceAtMost(maxScrim)"))
    }
}
