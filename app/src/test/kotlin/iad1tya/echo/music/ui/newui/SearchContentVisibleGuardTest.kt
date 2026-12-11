package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 976 (owner 2026-12-06): «cuando abro la búsqueda se abre el teclado automático y está bien pero se oculta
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

    // Row 976 follow-up (owner 2026-12-06: «haz que el historial se adapte mejor para que… el usuario sepa que allí hay más
    // cosas»): with the field empty the recent searches come back as ONE scrollable row of chips above the tabs.
    private val strip by lazy {
        main("ui/newui/AuraSearchSuggestions.kt").substringAfter("internal fun AuraRecentSearchesStrip(").substringBefore("\n}\n")
    }

    @Test
    fun `the recent searches show only with the field empty, history kept and something in it`() {
        val call = screen.substringAfter("AuraRecentSearchesStrip(").substringBefore("\n            )\n")
        assertTrue(call.contains("visible = query.text.isEmpty() && !pauseSearchHistory,"))
        // The history the old empty panel showed (newest first), from the instance the screen already keeps at "".
        assertTrue(call.contains("viewModel = linkSuggestionViewModel,"))
        assertTrue(strip.contains("visible = visible && history.isNotEmpty(),"))
        assertTrue(strip.contains("val history = viewState.history"))
        // Between the bar and the tabs, outside the tab content that closes the field on touch.
        val bar = screen.indexOf("AuraSearchInputBar(")
        val recents = screen.indexOf("AuraRecentSearchesStrip(")
        val tabs = screen.indexOf("auraSearchTabs()")
        val body = screen.indexOf("CompositionLocalProvider(LocalPlayerAwareWindowInsets provides bodyInsets) {")
        assertTrue("barra < recientes < pestañas < contenido", bar in 0 until recents && recents < tabs && tabs < body)
    }

    @Test
    fun `tapping a recent search runs it`() {
        assertTrue(strip.contains("onClick = { ActionLog.tap(ActionId.SEARCH_HISTORY); onSearch(entry.query) },"))
        val call = screen.substringAfter("AuraRecentSearchesStrip(").substringBefore("\n            )\n")
        // The tab's own search action (history write, results page); offline the field is filled so the offline panel shows it.
        assertTrue(call.contains("query = TextFieldValue(picked, TextRange(picked.length))"))
        assertTrue(call.contains("searchActive = true"))
        assertTrue(call.contains("onSearch(picked)"))
        assertTrue(call.contains("if (!offlineMode) closePanel()"))
    }

    @Test
    fun `a long press removes one entry or clears the whole history, asking first`() {
        assertTrue(strip.contains("onLongClick = {"))
        assertTrue(strip.contains("menuState.show {"))
        assertTrue(strip.contains("database.query { delete(entry) }"))
        assertTrue(strip.contains("confirmClear = true"))
        assertTrue(strip.contains("AuraClearSearchHistoryDialog("))
        assertTrue(strip.contains("database.query { clearSearchHistory() }"))
        val suggestions = main("ui/newui/AuraSearchSuggestions.kt")
        val menu = suggestions.substringAfter("private fun AuraRecentSearchMenu(").substringBefore("\n}\n")
        assertTrue(menu.contains("stringResource(R.string.search_history_remove)"))
        assertTrue(menu.contains("stringResource(R.string.search_history_clear_all)"))
        // The same confirmation as the history header's «Borrar todo» (row 433).
        val dialog = suggestions.substringAfter("private fun AuraClearSearchHistoryDialog(").substringBefore("\n}\n")
        assertTrue(dialog.contains("R.string.clear_search_history_confirm"))
        val header = suggestions.substringAfter("internal fun AuraSearchHistoryHeader(").substringBefore("\n}\n")
        assertTrue(header.contains("AuraClearSearchHistoryDialog("))
    }

    @Test
    fun `the recent searches are a single horizontal row of one-line chips`() {
        assertTrue(strip.contains("LazyRow("))
        assertFalse(strip.contains("LazyColumn("))
        assertFalse(strip.contains("FlowRow("))
        // Never takes the focus from the field: scrolling the row keeps the keyboard up.
        assertTrue(strip.contains(".focusProperties { canFocus = false }"))
        val chip = main("ui/newui/AuraSearchSuggestions.kt").substringAfter("private fun AuraRecentSearchChip(").substringBefore("\n}\n")
        assertTrue(chip.contains("maxLines = 1,"))
        assertTrue(chip.contains(".widthIn(max = 220.dp)"))
        assertTrue(chip.contains("Modifier.auraTopControlGlass(AuraShapes.Pill)"))
    }

    @Test
    fun `the TV keeps its own search`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("if (rememberIsTvShell()) {\n            TvScaled { TvSearchScreen(navController) }\n        } else {\n            SearchScreenHost("))
    }
}
