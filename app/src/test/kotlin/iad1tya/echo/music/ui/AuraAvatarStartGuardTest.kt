package iad1tya.echo.music.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1135 (owner 2026-12-13: «en todas las pantallas donde sale el avatar las quiero del lado izquierdo»): in the new design the
 * account pill sits at the leading side of the top bar. Row 1151 (owner 2026-12-13: «el botón donde sale mi avatar … solo lo quiero
 * en la pantalla de Inicio; ya en las demás pantallas que no aparezca»): Inicio alone keeps it.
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
    fun `Inicio's bar carries the account pill at the start and no other tab does`() {
        val sites = mapOf(
            "ui/newui/AuraBitChordHome.kt" to 1,
            // Row 1151: Radio, Novedades, Biblioteca (hub and full lists) and Buscar no longer show it.
            "ui/screens/LiveRadioScreen.kt" to 0,
            "ui/newui/AuraNovedadesScreen.kt" to 0,
            "ui/newui/AuraLibraryTabs.kt" to 0,
            "ui/newui/AuraLibraryScreen.kt" to 0,
            "ui/newui/AuraSearchScreen.kt" to 0,
        )
        for ((path, count) in sites) {
            val src = main(path)
            assertEquals(path, count, Regex("""AuraBitChordTopActions\(""").findAll(src).count())
            assertEquals(path, count, Regex("""actionsAtStart = true,""").findAll(src).count())
        }
    }

    @Test
    fun `only Inicio calls the account pill`() {
        // Row 1151: every call of the pill in the app lives in Inicio's bar (AuraBitChordHome.kt) or Inicio's photo (AuraHomeHero.kt).
        val callers = File(root, "app/src/main/kotlin").walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { f -> f.readText().replace("internal fun AuraBitChordTopActions(", "").contains("AuraBitChordTopActions(") }
            .map { it.name }
            .toSortedSet()
        // Review: the offline Inicio (DownloadedOnlyView, asked only by AuraHomeScreen) keeps it — the phone's only door to
        // Ajustes and Historial.
        assertEquals(sortedSetOf("AuraBitChordHome.kt", "AuraHomeHero.kt", "OfflineHome.kt"), callers)
        val offline = main("ui/screens/OfflineHome.kt")
        assertTrue(offline.contains("val showAccountPill = accountPill && rememberAuraNewHomeScale() != null && iad1tya.echo.music.ui.newui.auraHasTopActions()"))
        assertTrue(offline.contains("if (showAccountPill) {"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("DownloadedOnlyView(navController = navController, automatic = offlineState.automatic, accountPill = true)"))
        assertTrue(!main("ui/newui/AuraLibraryScreen.kt").contains("accountPill = true"))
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
    fun `Novedades portada title sits at the gutter, with no room kept for a pill`() {
        // Row 1151: no pill on Novedades, so the title takes the page's gutter on both sides and never fades for it.
        val nov = main("ui/newui/AuraNovedadesScreen.kt")
        val title = nov.substringAfter("private fun NovedadesPortadaTitle(").substringBefore("\n}\n")
        assertTrue(title.contains(".padding(horizontal = AURA_BITCHORD_GUTTER)"))
        assertFalse(title.contains("AuraHeaderActions.expanded"))
        assertFalse(nov.contains("NOVEDADES_PORTADA_PILL_RESERVE"))
    }

    @Test
    fun `Buscar shows its title alone, never hidden by the pill's toggle`() {
        val search = main("ui/newui/AuraSearchScreen.kt")
        val header = search.substringAfter("private fun AuraBitChordSearchHeader(").substringBefore("\n}\n")
        assertFalse(header.contains("AuraTopBarActionsPill"))
        assertFalse(header.contains("auraBitChordBarTitle("))
        assertTrue(header.contains(".padding(start = AuraSpacing.Gutter - SearchPillEdge),"))
    }
}
