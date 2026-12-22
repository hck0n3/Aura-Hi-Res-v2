package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-12 («quiero todo bonito y premium como la página de inicio»; registry rows 1071-1076): Buscar without
 * glass in its content, Radio as Inicio's page, Biblioteca's covers heading, and the Apple Music library glyph. The look is
 * judged on the phone; what is pinned here is the source that draws it, so a later change (or a merge, as the 2.0.72-beta5
 * one that brought the glass back into Buscar) cannot undo it in silence.
 */
class PremiumRedesignGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `Buscar is solid in the new design only, and only inside its own hosts`() {
        val screen = main("ui/newui/AuraSearchScreen.kt")
        // Never the TV, the car or the previous design: the same gate as the rest of the new design.
        assertTrue(screen.contains("CompositionLocalProvider(LocalAuraSearchSolid provides (rememberAuraNewHomeScale() != null), content = content)"))
        val hosts = main("ui/newui/NewUiHosts.kt")
        assertEquals(2, Regex("AuraSearchSolidScope \\{").findAll(hosts).count())
        // The wide detail card, the history rows, the suggestions' slab and the recent searches follow it.
        assertTrue(main("ui/newui/AuraSearchWide.kt").contains("if (LocalAuraSearchSolid.current) {\n                    // Owner 2026-12-12"))
        val suggestions = main("ui/newui/AuraSearchSuggestions.kt")
        assertTrue(suggestions.contains("if (fromHistory && searchSolid) {"))
        assertTrue(suggestions.contains("Modifier.auraSearchSolidSegment(first = first, last = last,"))
        val chip = suggestions.substringAfter("private fun AuraRecentSearchChip(").substringBefore("\n}\n")
        assertTrue(chip.contains("val crystal = auraBitChordGlass() && !searchSolid"))
    }

    @Test
    fun `row 1995 the player's quick search is solid like Buscar in the new design only`() {
        val host = main("ui/component/BottomSheetPage.kt").substringAfter("private fun AuraSpotlightHost(")
        assertTrue(host.contains("val solid = iad1tya.echo.music.ui.newui.rememberAuraNewHomeScale() != null"))
        assertTrue("the content follows the window", host.contains("LocalAuraSearchSolid provides solid,"))
        assertTrue("an opaque ground, not the translucent plate", host.contains("if (solid) {\n                                    Modifier.auraPlayerGroundFill(smooth = false)"))
        assertTrue("no blur of the player behind it", host.contains(".then(if (solid) Modifier else Modifier.floatingWindowGlass(hazeState))"))
        assertTrue("the field too", main("ui/newui/AuraPlayerQuickSearch.kt").contains("solid = LocalAuraSearchSolid.current,"))
    }

    @Test
    fun `row 1995 copy-to-field is a whole arrow, never a turned chevron`() {
        for (file in listOf("ui/newui/AuraSearchSuggestions.kt", "ui/newui/AuraLiveSearch.kt")) {
            val s = main(file)
            assertTrue(file, s.contains(Regex("icon = AuraIcons\\.ArrowUpLeft,\\s+contentDescription = stringResource\\(R\\.string\\.search_use_suggestion\\),")))
            assertFalse(file, s.contains("rotationZ = -135f"))
        }
    }

    @Test
    fun `a solid genre tile never cuts its longest word`() {
        val tile = main("ui/newui/AuraSearchTabs.kt").substringAfter("internal fun AuraGenreTile(").substringBefore("\n}\n")
        assertTrue(tile.contains("val clearEnd = !constraints.hasBoundedWidth || solidLongestWordDp <= maxWidth.value - 12f - 44f"))
        assertTrue(tile.contains("(roomDp / solidLongestWordDp).coerceIn(0.75f, 1f)"))
        assertTrue(tile.contains("end = if (clearEnd) 44.dp else 12.dp"))
    }

    @Test
    fun `Radio is Inicio's page as a tab, with beta5's covers and country picker, and Inicio's playing marker`() {
        val radio = main("ui/screens/LiveRadioScreen.kt")
        assertTrue(radio.contains("if (rememberAuraNewHomeScale() != null && rememberAuraPanelSkin().darkGround) {\n        AuraLiveRadioPage(navController, viewModel)"))
        val page = radio.substringAfter("private fun AuraLiveRadioPage(").substringBefore("\n}\n")
        assertFalse("a tab has no back", page.contains("navigateUp()"))
        // Row 1151: Inicio alone has the account pill.
        assertFalse(page.contains("AuraBitChordTopActions("))
        assertTrue(page.contains("AuraScrollToTopOnReselect(navController)"))
        assertTrue(page.contains("LiveRadioCountryPickerSheet("))
        assertTrue(page.contains("coverUrl = state.covers[station.uuid],"))
        assertEquals(2, Regex("AuraPlayingBars\\(isPlaying = isPlaying\\)").findAll(radio).count())
    }

    @Test
    fun `Biblioteca opens on its covers only on an upright phone, sized and blurred like Inicio's hero`() {
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(tabs.contains("val heroPhone = heroWindow.widthClass == AuraWidthClass.Compact && !heroWindow.isCompactHeight"))
        assertTrue(tabs.contains("if (bitChordTitle != null && heroPhone) auraLibraryHeroCovers(albums, playlists) else emptyList()"))
        assertTrue(tabs.contains("AuraBitChordPageTitle(bitChordTitle)"))
        assertTrue(main("ui/newui/AuraLibraryHero.kt").contains("private const val AURA_LIBRARY_HERO_SCREEN_SHARE = 0.48f"))
    }

    @Test
    fun `the Biblioteca tab is the stack with a beamed note cut out, tinted like the other tabs`() {
        val icons = main("ui/newui/AuraBitChordBarIcons.kt")
        val library = icons.substringAfter("val Library: ImageVector by lazy {").substringBefore("\n    }\n")
        assertTrue(library.contains("M236 387L236 267L336 246L336 341A40 30 0 1 0 356 367L356 200L216 229L216 361A40 30 0 1 0 236 387Z"))
        assertTrue(library.contains("PathFillType.EvenOdd"))
        // One ink: the bar's tint colours it as it colours Inicio, Novedades and Buscar.
        assertTrue(icons.contains("private val ink = SolidColor(Color.Black)"))
    }
}
