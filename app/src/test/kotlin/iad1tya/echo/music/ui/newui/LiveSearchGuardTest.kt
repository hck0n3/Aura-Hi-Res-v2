package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWN1B (owner 2026-12-06): «Búsqueda: mientras escribo debe comportarse como la búsqueda de la app
 * Levyra-deepsound». Buscar (phone and tablet) shows results while typing: suggestion chips above the type chips, a top result
 * card, the library matches and the sections, with the previous results kept while new ones load. The pure rules are pinned by
 * `LiveSearchRulesTest`; this pins the wiring that compiling alone would not catch.
 */
class LiveSearchGuardTest {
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

    private val screen by lazy { main("ui/newui/AuraSearchScreen.kt") }
    private val panel by lazy { main("ui/newui/AuraLiveSearch.kt") }
    private val vm by lazy { main("viewmodels/LiveSearchViewModel.kt") }

    @Test
    fun `typed text gets the live results, a pasted link keeps the panel that opens it`() {
        val online = screen.substringAfter("SearchSource.ONLINE -> if (pastedLink) {").substringBefore("\n                        }\n")
        assertTrue(screen.contains("val pastedLink = remember(query.text) { YouTubeUrlParser.parse(query.text) != null }"))
        assertTrue(online.contains("AuraOnlineSearchSuggestions("))
        val live = online.substringAfter("} else {")
        assertTrue(live.contains("AuraLiveSearchResults("))
        // Enter-like commit from a chip or a history row: the field shows it, the history is written, the results page opens.
        assertTrue(live.contains("query = TextFieldValue(picked, TextRange(picked.length))"))
        assertTrue(live.contains("onSearch(picked)"))
        assertTrue(live.contains("if (!offlineMode) closePanel()"))
        // The search action is still the one that writes the history and parses links.
        assertTrue(screen.contains("auraRunSearch("))
    }

    @Test
    fun `the view model cancels stale work and keeps the owner's timing`() {
        assertTrue(vm.contains(".collectLatest { text -> search(text) }"))
        assertTrue(vm.contains("delay(LiveSearchRules.SUGGESTION_DEBOUNCE_MS)"))
        assertTrue(vm.contains("withTimeoutOrNull(LiveSearchRules.FULL_SEARCH_CAP_MS) { suggestions.join() }"))
        // innertube's runCatching swallows the cancellation: every network answer is checked before it is used.
        val calls = Regex("""YouTube\.(searchSuggestions|searchSummary|search)\(""").findAll(vm).count()
        val checks = Regex("""currentCoroutineContext\(\)\.ensureActive\(\)""").findAll(vm).count()
        assertTrue("una llamada de red sin ensureActive detrás", checks >= calls)
        // An answer for another query never lands.
        assertTrue(vm.contains("if (now.key != key) return"))
        // Memory caches only, per query and per filter flags.
        assertTrue(vm.contains("LiveSearchRules.MemoCache<LiveSuggestions>(LiveSearchRules.SUGGESTION_MEMO, LiveSearchRules.MEMO_TTL_MS)"))
        assertTrue(vm.contains("LiveSearchRules.MemoCache<SearchSummaryPage>(LiveSearchRules.RESULT_MEMO, LiveSearchRules.MEMO_TTL_MS)"))
    }

    @Test
    fun `the query text never reaches the shared log`() {
        for (src in listOf(vm, main("viewmodels/LiveSearchRules.kt"), panel)) {
            Regex("""Timber\.[a-z]\(([^\n]*)""").findAll(src).forEach { m ->
                val args = m.groupValues[1]
                assertFalse("Timber con el texto buscado: ${m.value}", Regex("""\b(text|query|key|memoKey)\b""").containsMatchIn(args.substringAfter("\",")))
            }
        }
        assertTrue(vm.contains("privacySafeSummary(it)"))
    }

    @Test
    fun `suggestion chips sit above the type chips and the results`() {
        val body = panel.substringAfter("Column(Modifier.fillMaxSize()) {")
        val chips = body.indexOf("AuraLiveSuggestionChip(")
        val types = body.indexOf("items(filters,")
        val results = body.indexOf("list()")
        assertTrue(chips in 0 until types)
        assertTrue(types < results)
        // Tap = commit; ↖ (visible, and on a long press) = copy into the field.
        assertTrue(panel.contains("onClick = { ActionLog.tap(ActionId.SEARCH_LIVE_SUGGESTION); onSearch(suggestion) },"))
        assertTrue(panel.contains("contentDescription = stringResource(R.string.search_use_suggestion),"))
        // «Todo» always; a type chip only when the answer has that type.
        assertTrue(panel.contains("f == null || f == filter || auraLiveFilterType(f)?.let { it in view.types } == true"))
    }

    @Test
    fun `Todo lays out the top result, the library and then artists, albums, playlists, songs and videos`() {
        val todo = panel.substringAfter("if (filter == null || !searchable) {").substringBefore("\n                } else {\n")
        val order = listOf(
            "AuraSearchHistoryHeader(",
            "AuraLiveTopResult(",
            "items(sections.topSongs",
            "R.string.from_your_library",
            "auraLiveSection(\"artists\"",
            "auraLiveSection(\"albums\"",
            "auraLiveSection(\"playlists\"",
            "auraLiveSection(\"songs\"",
            "auraLiveSection(\"videos\"",
        ).map { todo.indexOf(it) }
        assertTrue("falta una sección: $order", order.none { it < 0 })
        assertEquals(order.sorted(), order)
        // The artist card reuses the artist page's own shuffle and radio, hidden for a Listen Together guest like there.
        assertTrue(todo.contains("artist?.shuffleEndpoint?.takeIf { !isGuest }"))
        assertTrue(todo.contains("artist?.radioEndpoint?.takeIf { !isGuest }"))
        assertTrue(todo.contains("ArtistRadioShaper.queue("))
        // The skeleton only when there is nothing at all; otherwise the previous results stay with the small indicator.
        assertTrue(todo.contains("} else if (nothing && (state.loading || view.stale)) {"))
        assertTrue(panel.contains("if (busy) {\n                        CircularProgressIndicator("))
        // A failed full search always offers «Reintentar», even under this query's suggestion items or library matches.
        assertTrue(todo.contains("if (state.failed) {\n                            item(key = \"aura_live_error\""))
        // A history row's key can never be the header's (a saved search «header» crashed the list).
        assertTrue(todo.contains("key = { _, h -> \"aura_live_history_row_\${h.query}\" },"))
    }

    @Test
    fun `a type chip that fails drops the earlier query's page and offers Reintentar`() {
        val filtered = vm.substringAfter("private suspend fun loadFiltered(").substringBefore("\n    }\n")
        assertTrue(filtered.contains("LiveFilteredPage(key = key, filter = filter, failed = true)"))
        assertTrue(panel.contains("if (page == null && filtered.failed) {"))
    }

    @Test
    fun `results keep the results page's rows, menus and wide split, and a tap hides the keyboard`() {
        for (piece in listOf(
            "AuraYtItemRow(", "AuraYtWideRow(", "AuraSearchWideRow(", "AuraSearchSplit(", "AuraSearchDetailPane(",
            "YouTubeSongMenu(", "YouTubeAlbumMenu(", "YouTubeArtistMenu(", "YouTubePlaylistMenu(", "SongMenu(",
            "AuraQueryRow(", "AuraSwipeSongBox(", ".focusProperties { canFocus = false }",
        )) {
            assertTrue(piece, panel.contains(piece))
        }
        val open = panel.substringAfter("val openItem: (YTItem) -> Unit = { item ->").substringBefore("\n    }\n")
        assertTrue(open.trimStart().startsWith("keyboardController?.hide()"))
        assertTrue(panel.substringAfter("val pick: (AuraSearchPick) -> Unit = {").substringBefore("}").contains("keyboardController?.hide()"))
    }

    @Test
    fun `the TV keeps its own search`() {
        val tv = main("ui/tv/TvSearchScreens.kt")
        assertTrue(tv.contains("fun TvSearchScreen"))
        assertFalse(tv.contains("AuraLiveSearchResults("))
        assertFalse(tv.contains("LiveSearchViewModel"))
    }
}
