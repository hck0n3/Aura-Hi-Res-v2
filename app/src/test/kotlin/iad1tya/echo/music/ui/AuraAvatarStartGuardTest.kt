package iad1tya.echo.music.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1135 (owner 2026-12-13: «en todas las pantallas donde sale el avatar las quiero del lado izquierdo»): in the new design the
 * account pill sits at the leading side of the top bar on every tab, and in Buscar before the title.
 */
class AuraAvatarStartGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .first { File(it, "settings.gradle.kts").isFile }

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `the bar puts the pill at the start when asked`() {
        val bar = main("ui/newui/AuraFrostedTopBar.kt")
        assertTrue(bar.contains("actionsAtStart: Boolean = false,"))
        assertTrue(bar.contains("val pillAtStart = actionsAtStart && accessory == null && actions != null"))
        assertTrue(bar.contains(".align(if (pillAtStart) Alignment.CenterStart else Alignment.CenterEnd)"))
        assertTrue(bar.contains("val startClear = actionsReserve"))
        // Measured outside its start padding, so the reserve reaches the screen edge.
        assertTrue(bar.indexOf("onSizeChanged { actionsWidthPx") < bar.indexOf("Modifier.padding(start = BarGutter - TouchSlack + (if (onBack != null)"))
    }

    @Test
    fun `every bar with the account pill asks for the start`() {
        val sites = mapOf(
            "ui/screens/LiveRadioScreen.kt" to 2,
            "ui/newui/AuraNovedadesScreen.kt" to 2,
            "ui/newui/AuraLibraryTabs.kt" to 1,
            "ui/newui/AuraBitChordHome.kt" to 1,
            "ui/newui/AuraLibraryScreen.kt" to 1,
        )
        for ((path, count) in sites) {
            val src = main(path)
            assertEquals(path, count, Regex("""AuraBitChordTopActions\(""").findAll(src).count())
            assertEquals(path, count, Regex("""actionsAtStart = true,""").findAll(src).count())
        }
    }

    @Test
    fun `the pill opens to the right with the account first`() {
        val lib = main("ui/newui/AuraBitChordLibrary.kt")
        val pill = lib.substringAfter("internal fun AuraBitChordTopActions(").substringBefore("\n}\n")
        val account = pill.indexOf("AuraTopActionsPart.AccountOnly")
        val toggle = pill.indexOf("ActionId.HDR_HEADER_TOGGLE")
        val extras = pill.indexOf("AuraTopActionsPart.WithoutAccount")
        assertTrue(account in 0 until toggle && toggle < extras)
        assertTrue(pill.contains("targetValue = if (expanded) 180f else 0f,"))
    }

    @Test
    fun `Novedades portada title leaves the pill's room at its start`() {
        val nov = main("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(nov.contains(".padding(start = reserve, end = AURA_BITCHORD_GUTTER)"))
    }

    @Test
    fun `Buscar draws the pill before its title`() {
        val search = main("ui/newui/AuraSearchScreen.kt")
        val header = search.substringAfter("private fun AuraBitChordSearchHeader(").substringBefore("\n}\n")
        assertTrue(header.indexOf("AuraTopBarActionsPill { AuraBitChordTopActions(barWidth = barWidth) }") in 0 until header.indexOf("val shown = auraBitChordBarTitle(title)"))
    }
}
