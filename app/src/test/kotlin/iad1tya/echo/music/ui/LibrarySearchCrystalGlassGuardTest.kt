package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-11: Biblioteca controls under the filter chips, and Buscar (including genre tiles), wear the same
 * BitChord crystal as the filter chips — even inside Buscar's [AuraKeepTodayFace] (typography stays today's).
 */
class LibrarySearchCrystalGlassGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `crystal glass is on for the new design including Buscar, chrome still skips KeepTodayFace`() {
        val chrome = main("ui/newui/AuraBitChordChrome.kt")
        assertTrue(chrome.contains("internal fun auraBitChordGlass(): Boolean = LocalAuraInterFace.current"))
        assertTrue(chrome.contains("internal fun auraBitChordChrome(): Boolean = LocalAuraInterFace.current && !LocalAuraKeepTodayFace.current"))
        val chip = main("ui/newui/AuraPrimitives.kt").substringAfter("fun AuraChip(").substringBefore("\n}\n")
        // Owner 2026-12-12 («en búsqueda hay mucho cristal», «Todo el contenido»): Buscar's chips are solid, crystal elsewhere.
        assertTrue(chip.contains("val crystal = auraBitChordGlass() && !searchSolid"))
        assertTrue(chip.contains("else if (searchSolid) AuraSearchSolidFill"))
        val hosts = main("ui/newui/NewUiHosts.kt")
        for (screen in listOf("AuraSearchScreen", "AuraSearchResultScreen")) {
            assertTrue(hosts.contains("AuraSearchSolidScope {\n    AuraKeepTodayFace {\n    AuraTvFocusScope { $screen("))
        }
        assertTrue(chip.contains("Modifier.auraTopControlGlass(AuraShapes.Pill, alpha = { glassAlpha })"))
    }

    @Test
    fun `Biblioteca sort shortcuts edit jump and view toggle use crystal`() {
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(tabs.contains("if (crystal) {\n                            Modifier.auraTopControlGlass(AuraShapes.Pill)"))
        assertTrue(tabs.contains("Modifier.auraTopControlGlass(AuraShapes.Card)"))
        val pins = main("ui/newui/AuraLibraryPins.kt")
        assertTrue(pins.contains("Modifier.auraTopControlGlass(shortcutShape)"))
        assertTrue(pins.contains("auraBitChordGlass() -> Modifier.auraTopControlGlass(AuraShapes.Pill)"))
        assertTrue(pins.contains("glass = true,\n            text = stringResource(R.string.library_pins_filter_playlists),"))
        assertTrue(main("ui/newui/AuraLibraryViewType.kt").contains("if (auraBitChordGlass()) Modifier.auraTopControlGlass(CircleShape)"))
    }

    @Test
    fun `Buscar genre tiles input bar and pills use crystal`() {
        val explore = main("ui/newui/AuraSearchTabs.kt")
        val genre = explore.substringAfter("internal fun AuraGenreTile(").substringBefore("\n}\n")
        assertTrue(genre.contains("Modifier.auraTopControlGlass(AuraShapes.Card)"))
        assertTrue(explore.contains("Modifier.auraTopControlGlass(AuraShapes.Pill)"))
        assertTrue(main("ui/newui/AuraSearchScreen.kt").contains("Modifier.auraTopControlGlass(AuraShapes.Card)"))
    }
}
