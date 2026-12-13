package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1037 — owner 2026-12-09, two requests for the new design:
 * (1) «mientras me desplazo hacia abajo, en la parte de arriba me queda el título visible de donde estoy; eso no me gusta»:
 *     no page title comes into the frosted top bar on scroll. Kept: «N seleccionadas» in selection, the list's name while it
 *     has no header yet, and Biblioteca's full lists, whose fixed bar title is their only title.
 * (2) «el menú desplegable de donde aparece mi avatar también lo quiero en la búsqueda»: Buscar's header wears the same actions
 *     pill as Inicio, Novedades and Biblioteca, only with the new design; the rest of Buscar is unchanged.
 */
class AuraNoScrollTitleGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `release pages never bring their title into the bar on scroll`() {
        val chrome = main("ui/newui/AuraBitChordRelease.kt")
            .substringAfter("internal fun AuraReleaseTopChrome(").substringBefore("\n}\n")
        assertFalse("no scroll read in the release chrome", chrome.contains("rememberAuraTopChromeScroll("))
        assertFalse(chrome.contains("chrome.scrolled()"))
        assertTrue(chrome.contains("scrolled = { inSelectMode || currentShowTitle },"))
        // Selection keeps its count as the bar's title.
        assertTrue(chrome.contains("pluralStringResource(R.plurals.n_selected, selectionCount, selectionCount)"))
    }

    @Test
    fun `Inicio, Novedades and the Biblioteca hub show no bar title and keep their big heading`() {
        val home = main("ui/newui/AuraBitChordHome.kt")
        val homeBar = home.substringAfter("internal fun AuraBitChordHomeTopBar(").substringBefore("\n}\n")
        assertTrue(homeBar.contains("title = null,"))
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("AuraBitChordHomeTitle("))

        val novedades = main("ui/newui/AuraNovedadesScreen.kt")
        val novedadesBar = novedades.substringAfter("// frosted bar with the actions pill (row 1037: no title comes in on scroll).\n        if (bitChord) {").substringBefore("\n        }\n")
        assertTrue(novedadesBar.contains("AuraFrostedTopBar(\n                title = null,"))
        assertTrue(novedades.contains("AuraBitChordPageTitle(stringResource(R.string.tab_novedades), bottom = 14.dp)"))

        val hub = main("ui/newui/AuraLibraryTabs.kt")
        val hubBar = hub.substringAfter("            if (bitChordTitle != null) {\n                // Row 1032: siblings drawn over the list").substringBefore("\n            }\n")
        assertTrue(hubBar.contains("AuraFrostedTopBar(\n                    title = null,"))
        assertTrue(hub.contains("AuraBitChordPageTitle(bitChordTitle)"))

        for ((name, src) in listOf("Inicio" to home, "Novedades" to novedades, "Biblioteca" to hub)) {
            assertFalse("$name: no title in the bar", src.contains("title = auraBitChordBarTitle("))
        }
        // With no bar title, Novedades and the hub no longer read the scroll for it.
        for ((name, src) in listOf("Novedades" to novedades, "Biblioteca" to hub)) {
            assertFalse("$name: unread scroll plumbing", src.contains("rememberAuraTopChromeScroll(listState)"))
        }
        // The artist page already had none.
        val artist = main("ui/newui/AuraArtistScreen.kt")
        assertTrue(artist.contains("AuraFrostedTopBar(\n                title = null,"))
    }

    @Test
    fun `Biblioteca's full lists keep their fixed bar title, their only title`() {
        val library = main("ui/newui/AuraLibraryScreen.kt")
        // Owner 2026-12-12 («Lista como Apple Music»): Listas alone has Inicio's big title in its list instead (it scrolls away).
        assertTrue(library.contains("title = if (filterType == LibraryFilter.PLAYLISTS) null else auraBitChordBarTitle(tabTitle),"))
        assertTrue(library.contains("scrolled = { true },"))
        assertTrue(library.contains("bitChordTitle = if (bitChord) stringResource(R.string.filter_playlists) else null,"))
    }

    @Test
    fun `Buscar wears the shared actions pill in the new design only`() {
        val search = main("ui/newui/AuraSearchScreen.kt")
        assertTrue(search.contains("if (rememberAuraNewHomeScale() != null && auraHasTopActions()) {\n                AuraBitChordSearchHeader(stringResource(R.string.search))"))
        // Off, TV and car: the header as before.
        assertTrue(search.contains("} else {\n            AuraScreenHeader(\n                title = stringResource(R.string.search),\n                trailing = { AuraTopActions() },\n                collapseTrailing = true,"))
        val header = search.substringAfter("private fun AuraBitChordSearchHeader(").substringBefore("\n}\n")
        // The same pill and the same shared actions as the tabs, sized to the row so it never runs past it.
        assertTrue(header.contains("AuraTopBarActionsPill { AuraBitChordTopActions(barWidth = barWidth) }"))
        // Review of row 1037: the same width to open in as the tabs' bar (the full width, the pill on the bar's 14 dp edge),
        // the title still 21 dp in, and the row keeps the title line's height while the title is hidden.
        assertTrue(header.contains("val barWidth = maxWidth"))
        assertTrue(header.contains("modifier = Modifier.padding(horizontal = SearchPillEdge),"))
        // Row 1135: the pill now comes first; the title follows it 8 dp after.
        assertTrue(header.contains(".padding(start = AccessoryTitleGap),"))
        assertTrue(header.contains(".heightIn(min = titleLine)"))
        assertTrue(search.contains("private val SearchPillEdge = 14.dp"))
        // Open, the title gives way, as the tabs' bar title does.
        assertTrue(header.contains("val shown = auraBitChordBarTitle(title)"))
        assertFalse("no copy of the pill's toggle in Buscar", search.contains("HDR_HEADER_TOGGLE"))
        assertTrue(main("ui/newui/AuraFrostedTopBar.kt").contains("internal fun AuraTopBarActionsPill(actions: @Composable RowScope.() -> Unit) {"))
        // Buscar keeps today's face (AuraBitChordStyleGuardTest) and its menus' look (AuraBitChordGlassGuardTest).
        assertTrue(main("ui/newui/NewUiHosts.kt").contains("AuraKeepTodayFace {\n    AuraTvFocusScope { AuraSearchScreen(navController = navController, pureBlack = pureBlack) }"))
    }
}
