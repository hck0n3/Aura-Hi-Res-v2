package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1282 (owner 2026-12-14, «verifica que la app está bien optimizada en batería, temperatura…»): with the battery saver
 * or «Quitar animaciones» on, the app-wide ambient clock kept waking at 15 fps (7.5 under the glass) only to hold the colours still.
 */
class AmbientClockReducedMotionGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun ticker(): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraAmbientMotion.kt")
        assertTrue("AuraAmbientMotion.kt se movió — actualiza este test", f.isFile)
        return f.readText().substringAfter("internal fun Ticker(behindGlass: Boolean) {")
    }

    @Test
    fun `reduced motion leaves the clock out of the composition before its effect`() {
        val t = ticker()
        val gate = t.indexOf("if (rememberReducedMotion()) return")
        assertTrue("event-driven gate (row 771 helper)", gate >= 0)
        assertTrue("before the clock's effect", gate < t.indexOf("LaunchedEffect(highPerformanceMode, deviceHot, lowTier, playing, lifecycle, behindGlass)"))
        assertTrue("before the delay loop", gate < t.indexOf("delay(tick)"))
    }
}
