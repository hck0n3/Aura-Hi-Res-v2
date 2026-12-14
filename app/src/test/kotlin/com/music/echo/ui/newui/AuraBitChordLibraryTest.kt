package iad1tya.echo.music.ui.newui

import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1032 (owner 2026-12-09, beta6 «Aura = BitChord»): Biblioteca and Novedades as BitChord's Library and Explore in the new
 * design. The grid numbers (BitChord's `libraryGrid`), and source guards for the gate: off, TV and car keep today's screens.
 */
class AuraBitChordLibraryTest {

    @Test
    fun `the grid is BitChord's - as many 140 dp cards as fit 12 dp apart, never fewer than 2 nor more than 5`() {
        // A 393 dp phone less two 16 dp gutters: two cards.
        val (phoneColumns, phoneWidth) = auraBitChordLibraryGrid(361.dp)
        assertEquals(2, phoneColumns)
        assertEquals(174.5f, phoneWidth.value, 0.01f)
        // Exactly three 140 dp cards and two gaps.
        val (three, threeWidth) = auraBitChordLibraryGrid(444.dp)
        assertEquals(3, three)
        assertEquals(140f, threeWidth.value, 0.01f)
        assertEquals(2, auraBitChordLibraryGrid(443.dp).first)
        assertEquals(2, auraBitChordLibraryGrid(200.dp).first)
        assertEquals(5, auraBitChordLibraryGrid(1400.dp).first)
        var previous = 0
        for (w in 200..1600 step 8) {
            val (columns, width) = auraBitChordLibraryGrid(w.dp)
            assertTrue("at $w dp: $columns columns", columns in 2..5)
            assertTrue("columns never shrink as the pane grows (at $w dp)", columns >= previous)
            // The cards and their gaps fill the row exactly.
            assertEquals(w.toFloat(), width.value * columns + 12f * (columns - 1), 0.05f)
            previous = columns
        }
    }

    @Test
    fun `the open actions pill never reaches the back circle`() {
        // 360 dp with «Atrás»: 360 - (14 + 48 + 8) - 14 - 2 × (48 + 6) = 168 dp of sideways-scrolling buttons.
        assertEquals(168f, auraBitChordTopActionsScrollWidth(360.dp, withBack = true).value, 0.01f)
        assertEquals(224f, auraBitChordTopActionsScrollWidth(360.dp, withBack = false).value, 0.01f)
        // Never below one button on a tiny bar.
        assertEquals(48f, auraBitChordTopActionsScrollWidth(150.dp, withBack = true).value, 0.01f)
        // Row 1151: the full lists' bar no longer carries the pill (Inicio alone has it).
        val screen = main("ui/newui/AuraLibraryScreen.kt")
        assertFalse(screen.contains("AuraBitChordTopActions("))
    }

    @Test
    fun `the centred bar title keeps clear of the actions pill's real width`() {
        val bar = main("ui/newui/AuraFrostedTopBar.kt")
        assertTrue(bar.contains("Modifier.onSizeChanged { actionsWidthPx = it.width }"))
        assertTrue(bar.contains(".padding(horizontal = max(max(if (onBack != null) BackInset else WordmarkInset, ActionsInset), actionsReserve))"))
        // Measured outside the pill's end padding, so the reserve reaches the screen edge.
        // Row 1135: the end padding now sits in a branch (the pill can go to the start).
        assertTrue(bar.indexOf("onSizeChanged { actionsWidthPx") < bar.indexOf("Modifier.padding(end = BarGutter - TouchSlack)"))
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `only the new design on a phone wears it, and the previous header stays for off, TV and car`() {
        val library = main("ui/newui/AuraLibraryScreen.kt")
        assertTrue(library.contains("val bitChord = rememberAuraNewHomeScale() != null"))
        assertTrue(library.contains("if (!bitChord) {"))
        assertTrue(library.contains("bitChordTitle = if (bitChord) stringResource(R.string.filter_library) else null,"))
        val novedades = main("ui/newui/AuraNovedadesScreen.kt")
        assertTrue(novedades.contains("val newHomeScale = rememberAuraNewHomeScale()"))
        assertTrue(novedades.contains("val bitChord = newHomeScale != null"))
        // Off: the same header as before, on the list and on the offline page.
        assertEquals(2, Regex("collapseTrailing = true,").findAll(novedades).count())
        assertTrue(library.contains("collapseTrailing = true,"))
    }

    @Test
    fun `the top chrome is drawn over the list it blurs, and the list starts under the status bar`() {
        for (path in listOf("ui/newui/AuraLibraryTabs.kt", "ui/newui/AuraNovedadesScreen.kt")) {
            val src = main(path)
            assertTrue(path, src.contains(".auraTopFadeSource(topFadeHaze, noBar = true)"))
            if (path.endsWith("AuraLibraryTabs.kt")) {
                // Owner 2026-12-12 («arregla todo»): full blur everywhere but over the covers' heading, as over Inicio's hero.
                assertTrue(path, src.contains("topFadeAlpha = hubTopFade,"))
                assertTrue(path, src.contains("rememberAuraHomeHeroTopFade(listState, heroCovers.isNotEmpty(), heroTopFadeChrome) { 1f }"))
            } else {
                // Row 1130 (owner 2026-12-13, Novedades «A · Portada y negro»): none over the cover photo at rest, as over Inicio's hero.
                assertTrue(path, src.contains("topFadeAlpha = novedadesTopFade,"))
                assertTrue(path, src.contains("rememberAuraHomeHeroTopFade(listState, portadaTop, portadaChrome) { 1f }"))
            }
            // Row 1151 (review): no frosted bar any more — the list starts right under the status bar.
            assertTrue(path, src.contains("auraTabContentTop()"))
            // The blur comes after the list in the same box: drawn over it, never under.
            assertTrue(path, src.indexOf("AuraTopFadeBlur(") > src.indexOf(".auraTopFadeSource(topFadeHaze, noBar = true)"))
        }
    }

    @Test
    fun `music playing never makes the top blur redo itself every frame (rule 7)`() {
        val bar = main("ui/newui/AuraFrostedTopBar.kt")
        assertTrue(bar.contains("this.then(AuraTopFadeSourceElement)"))
        val quiet = main("ui/newui/AuraTopFadeQuiet.kt")
        assertTrue(quiet.contains("findNearestAncestor(AuraTopFadeSourceKey)"))
        assertTrue("only on a flip, not per frame", quiet.contains("if (now != covered) {"))
        assertTrue(quiet.contains("GlobalPositionAwareModifierNode"))
        val content = main("ui/newui/AuraContent.kt")
        val bars = content.substringAfter("fun AuraPlayingBars(").substringBefore("\n}\n")
        assertTrue(bars.contains("&& !underTopFade"))
        assertTrue(bars.contains(".auraTopFadeCoverWatch(onUnderTopFade)"))
        // The only animated indicator is the one that watches.
        assertEquals(1, Regex("""PlayingIndicator\(""").findAll(content).count())
    }

    @Test
    fun `the shelf heading's text action keeps a 48 dp touch target`() {
        val parts = main("ui/newui/AuraBitChordLibrary.kt")
        val header = parts.substringAfter("fun AuraBitChordShelfHeader(").substringBefore("\n}\n")
        assertTrue(header.contains(".sizeIn(minHeight = AuraSpacing.MinTouchTarget)"))
        assertTrue(header.indexOf(".sizeIn(minHeight = AuraSpacing.MinTouchTarget)") < header.indexOf(".clickable("))
    }

    @Test
    fun `every Biblioteca shortcut and the pins' edit action survive in BitChord's layout`() {
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(Regex("""AuraBitChordLinkList\(\s*links = shortcuts,""").containsMatchIn(tabs))
        assertTrue(tabs.contains("onAction = { ActionLog.tap(ActionId.LIBPIN_PINS_EDIT); toggleEdit() },"))
        assertTrue(tabs.contains("onToggleEdit = toggleEdit,"))
        // Dragging a pin up scrolls from the list's top edge, not once the row is hidden there (row 1151: under the status bar).
        assertTrue(tabs.contains("auraBitChordContentPadding(reorderInsets, reorderInsets.calculateTopPadding() + auraTabContentTop())"))
    }
}
