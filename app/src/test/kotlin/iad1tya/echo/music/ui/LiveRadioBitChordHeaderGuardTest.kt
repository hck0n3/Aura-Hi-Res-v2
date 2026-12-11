package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-11: «en el apartado de radio el estilo de desplegar del avatar tiene que ser el mismo en todas
 * las pantallas». Radio must use the shared BitChord actions pill ([AuraBitChordTopActions]), not the older
 * collapsible [AuraScreenHeader] expand-under-title path, when the new design is on.
 */
class LiveRadioBitChordHeaderGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `Radio new design uses the shared BitChord avatar pill, not AuraScreenHeader collapse`() {
        val radio = main("ui/screens/LiveRadioScreen.kt")
        assertTrue(radio.contains("val bitChord = rememberAuraNewHomeScale() != null"))
        assertTrue(radio.contains("AuraBitChordTopActions(barWidth = paneWidth)"))
        assertTrue(radio.contains("AuraFrostedTopBar("))
        assertTrue(radio.contains("AuraBitChordPageTitle(stringResource(R.string.live_radio), bottom = 14.dp)"))
        // The vertical AuraScreenHeader collapse stays only for the previous design.
        val bitChordBranch = radio.substringAfter("bitChordChrome -> {").substringBefore("auraDark -> {")
        assertFalse(bitChordBranch.contains("AuraScreenHeader("))
        assertFalse(bitChordBranch.contains("collapseTrailing = true"))
        assertTrue(radio.contains("AuraScreenHeader(\n                            title = stringResource(R.string.live_radio),"))
    }
}
