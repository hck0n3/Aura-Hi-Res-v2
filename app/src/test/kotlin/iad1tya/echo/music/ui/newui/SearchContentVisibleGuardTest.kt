package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWN1A (owner 2026-12-06): «cuando abro la búsqueda se abre el teclado automático y está bien pero se oculta
 * el contenido que tiene la búsqueda como sus géneros». Buscar keeps opening with the keyboard up (row 204), but the chips and
 * the tab content stay visible under it until something is typed.
 */
class SearchContentVisibleGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root")
    }

    private fun main(path: String): String {
        val f = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió — actualiza este test", f.isFile)
        return f.readText()
    }

    /** The `else` of the panel itself (the offline/library `if` inside the panel is indented deeper). */
    private val PANEL_ELSE = "\n                    } else {\n"

    private val search by lazy { main("ui/newui/AuraSearchScreen.kt") }
    private val screen by lazy { search.substringAfter("fun AuraSearchScreen(").substringBefore("\n}\n") }

    @Test
    fun `the keyboard still opens by itself on entering Buscar`() {
        // Row 204: the false→true path of the magnifier, re-armed on every entry, and the focus request it triggers.
        assertTrue(screen.contains("LaunchedEffect(Unit) {\n        searchActive = true\n    }"))
        assertTrue(screen.contains("LaunchedEffect(searchActive) {\n        if (searchActive) runCatching { focusRequester.requestFocus() }"))
    }

    @Test
    fun `only a typed query replaces the chips and the tab content`() {
        assertTrue(screen.contains("val showSearchPanel = searchActive && query.text.isNotEmpty()"))
        val chips = screen.substringAfter("AnimatedVisibility(").substringBefore("auraSearchTabs()")
        assertTrue("las pestañas siguen a la vista con el campo vacío", chips.contains("visible = !showSearchPanel,"))
        assertFalse(chips.contains("visible = !searchActive,"))

        val body = screen.substringAfter("CompositionLocalProvider(LocalPlayerAwareWindowInsets provides bodyInsets) {")
        assertTrue(body.contains("if (showSearchPanel) {\n                        when (effectiveSource) {"))
        assertFalse(body.contains("if (searchActive) {"))
        // The panel of every source is behind the typed query: offline, library and online.
        val panel = body.substringAfter("if (showSearchPanel) {").substringBefore(PANEL_ELSE)
        for (source in listOf("AuraOfflineSearchResults(", "AuraLocalSearchResults(", "AuraOnlineSearchSuggestions(")) {
            assertTrue("$source solo con texto escrito", panel.contains(source))
        }
        val tabs = body.substringAfter(PANEL_ELSE)
        for (tab in listOf("0 -> AuraExploreTab(navController)", "1 -> AuraTrendingTab(navController)", "else -> AuraNewAlbumsTab(navController)")) {
            assertTrue(tab, tabs.contains(tab))
        }
    }

    @Test
    fun `touching the content closes the empty field without eating the tap`() {
        val tabs = screen.substringAfter("if (showSearchPanel) {").substringAfter(PANEL_ELSE)
            .substringBefore("0 -> AuraExploreTab(navController)")
        assertTrue(tabs.contains(".pointerInput(keyboardController) {"))
        assertTrue("observado en Initial, sin consumir: el mismo toque abre el género", tabs.contains("awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)"))
        // Hides the keyboard AND drops the focus: otherwise the next Atrás only drops the focus and looks dead.
        assertTrue(tabs.contains("closePanel()"))
        assertTrue(screen.contains("val closePanel = {\n        searchActive = false\n        keyboardController?.hide()\n        focusManager.clearFocus()\n    }"))
        assertFalse(tabs.contains("consume()"))
    }

    @Test
    fun `clearing the query resets the panels' view models`() {
        // The panel leaves the screen with the empty query before it can hand "" over: the screen does it, on the same
        // instances the panels draw, so the next text never opens on the old query's results and its work stops.
        assertTrue(screen.contains("val liveSearchViewModel: LiveSearchViewModel = hiltViewModel()"))
        assertTrue(screen.contains("val linkSuggestionViewModel: OnlineSearchSuggestionViewModel = hiltViewModel()"))
        val reset = screen.substringAfter("LaunchedEffect(query.text.isEmpty()) {").substringBefore("\n    }\n")
        assertTrue(reset.contains("liveSearchViewModel.query.value = \"\""))
        assertTrue(reset.contains("linkSuggestionViewModel.query.value = \"\""))
        assertTrue(screen.contains("viewModel = liveSearchViewModel,"))
        assertTrue(screen.contains("viewModel = linkSuggestionViewModel,"))
        // The next search after a clear starts on «Todo», as any other new search.
        val vm = main("viewmodels/LiveSearchViewModel.kt")
        val cleared = vm.substringAfter("if (key.isEmpty() || YouTubeUrlParser.parse(text) != null) {").substringBefore("return\n")
        assertTrue(cleared.contains("if (previous.key.isNotEmpty()) filter.value = null"))
    }

    @Test
    fun `back clears a typed query first and closes the empty field as before`() {
        val back = screen.substringAfter("BackHandler(enabled = searchActive) {").substringBefore("\n    }\n")
        assertTrue(back.contains("if (query.text.isNotEmpty()) query = TextFieldValue(\"\") else closePanel()"))
        // The clear button empties the field, which brings the tab content back.
        assertTrue(screen.contains("onClear = { query = TextFieldValue(\"\") },"))
    }

    @Test
    fun `the TV keeps its own search`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("if (rememberIsTvShell()) {\n            TvScaled { TvSearchScreen(navController) }\n        } else {\n            SearchScreenHost("))
    }
}
