package iad1tya.echo.music.reco

import iad1tya.echo.music.reco.SuggestionMemory.Kind
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Registry row 2080: a list remembers the suggestions turned down for it, and shows others on another day. */
class SuggestionMemoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private fun file() = File(tmp.root, SuggestionMemory.FILE_NAME)

    @Test
    fun `a turned-down song stays out of its list only, across sessions, until undone`() {
        SuggestionMemory.reject(file(), "p1", "a", today = 100)
        SuggestionMemory.reject(file(), "p1", "b", today = 100)
        val later = SuggestionMemory.read(file())
        assertEquals(setOf("a", "b"), SuggestionMemory.rejected(later, "p1"))
        assertEquals(emptySet<String>(), SuggestionMemory.rejected(later, "p2"))
        SuggestionMemory.forgive(file(), "p1", "a")
        assertEquals(setOf("b"), SuggestionMemory.rejected(SuggestionMemory.read(file()), "p1"))
        // It does not expire with what was only shown.
        SuggestionMemory.shown(file(), "p1", listOf("z"), today = 900)
        assertEquals(setOf("b"), SuggestionMemory.rejected(SuggestionMemory.read(file()), "p1"))
        assertFalse(File(tmp.root, SuggestionMemory.FILE_NAME + ".tmp").exists())
    }

    @Test
    fun `what was shown today stays today, gives way on the next days and may return after a month`() {
        SuggestionMemory.shown(file(), "p1", listOf("a", "b"), today = 100)
        val entries = SuggestionMemory.read(file())
        assertEquals(emptySet<String>(), SuggestionMemory.shownBefore(entries, "p1", today = 100))
        assertEquals(setOf("a", "b"), SuggestionMemory.shownBefore(entries, "p1", today = 101))
        assertEquals(emptySet<String>(), SuggestionMemory.shownBefore(entries, "p2", today = 101))
        assertEquals(emptySet<String>(), SuggestionMemory.shownBefore(entries, "p1", today = 100 + SuggestionMemory.SHOWN_DAYS))
        assertEquals("a clock gone back", emptySet<String>(), SuggestionMemory.shownBefore(entries, "p1", today = 99))
    }

    @Test
    fun `it is bounded, and what was only shown goes before what the user decided`() {
        var all = SuggestionMemory.added(emptyList(), "p", Kind.REJECTED, listOf("no"), 1)
        all = SuggestionMemory.added(all, "p", Kind.SHOWN, (1..SuggestionMemory.SHOWN_CAP + 50).map { "s$it" }, 1)
        assertEquals(SuggestionMemory.SHOWN_CAP, all.count { it.kind == Kind.SHOWN })
        assertTrue("the newest stay", all.any { it.songId == "s${SuggestionMemory.SHOWN_CAP + 50}" })
        for (p in 1..40) all = SuggestionMemory.added(all, "p$p", Kind.SHOWN, (1..200).map { "x$it" }, 1)
        assertTrue(all.size <= SuggestionMemory.TOTAL_CAP)
        assertEquals(setOf("no"), SuggestionMemory.rejected(all, "p"))
        // A damaged line is skipped, not fatal.
        file().writeText("garbage\np1\tREJECTED\ta\t3\np1\tOTHER\tb\t3\n")
        assertEquals(setOf("a"), SuggestionMemory.rejected(SuggestionMemory.read(file()), "p1"))
    }

    @Test
    fun `seen songs go behind their equals, never behind a worse fit`() {
        val ids = listOf("a", "b", "c", "x", "y")
        assertEquals(listOf("b", "c", "y", "a", "x"), SuggestionMemory.seenLast(ids, setOf("a", "x")))
        assertEquals(ids, SuggestionMemory.seenLast(ids, emptySet()))
        // It runs before the fit, whose sort is stable: the fit still decides first.
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        assertTrue(vm.indexOf("seenLast(fresh, shownOnEarlierDays)") in 1 until vm.indexOf("SuggestionFit.order("))
    }

    @Test
    fun `only what came on screen is remembered, it costs no lookups, and a cross keeps the other rows`() {
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        assertEquals(1, Regex(Regex.escape("SuggestionMemory.shown(")).findAll(vm).count())
        assertTrue(vm.substringAfter("fun onSuggestionsSeen(").substringBefore("\n    }\n").contains("SuggestionMemory.shown(context, playlistId, ids)"))
        assertTrue(main("ui/newui/AuraLocalPlaylistScreen.kt").contains("viewModel.onSuggestionsSeen(listOf(suggestion.id))"))
        val footer = main("ui/screens/playlist/AddMusicComponents.kt")
        assertFalse("the whole section at once", footer.contains("onSuggestionsSeen(suggestions"))
        assertTrue(footer.contains("row.boundsInWindow().height >= row.size.height / 2f"))
        // Earlier days never enter the set that decides about the network (row 996).
        assertFalse(vm.contains("shownSuggestionIds += iad1tya"))
        val compute = vm.substringAfter("private suspend fun computeSuggestions(").substringBefore("private fun recordBatchShown(")
        assertTrue(compute.contains("val keptBatch: Set<String> = if (isRefresh) emptySet() else {"))
        // The kept rows skip the fit, sure-only and artist passes and come first; only the gaps go through them.
        assertTrue(compute.contains("seenLast(ranked.filter { it !in keptBatch }, shownOnEarlierDays)"))
        assertTrue(compute.indexOf("for (id in keptBatch) {") in 0 until compute.indexOf("for (id in fittedForPicking) {"))
        assertTrue(compute.contains("if (isRefresh) currentBatch = LinkedHashMap()"))
    }

    @Test
    fun `the suggestions read it before every pass, the mix reads it again, and the player's remove writes it`() {
        val vm = main("viewmodels/LocalPlaylistViewModel.kt")
        val flow = vm.substringAfter("val sheetSuggestedSongs: StateFlow<List<Song>> =").substringBefore("val featuredArtists:")
        assertTrue(flow.indexOf("loadSuggestionMemory()") in 0 until flow.indexOf("computeSuggestions("))
        assertEquals("both the list and the mix", 2, Regex(Regex.escape("dismissedSuggestions.value + rejectedBefore")).findAll(vm).count())
        val mix = vm.substringAfter("private suspend fun smartMixSuggestions(").substringBefore("private suspend fun onlineRelatedItems(")
        assertTrue(mix.indexOf("SuggestionMemory.rejected(") in 0 until mix.indexOf("+ rejectedBefore"))
        assertTrue(vm.substringAfter("fun dismissSuggestion(").substringBefore("\n    }\n").contains("SuggestionMemory.reject(context, playlistId, songId)"))
        // «Ahorro de datos»: no rotation, so no extra lookups.
        val load = vm.substringAfter("private suspend fun loadSuggestionMemory()").substringBefore("\n    }\n")
        assertTrue(load.indexOf("DataSaverEnabledKey] == true) return") in 0 until load.indexOf("daySeedOffset ="))
        // Every «Quitar sugerencia» (player chip, player menu, TV) goes through the one that remembers.
        assertTrue(main("ui/newui/AuraSmartMix.kt").contains("SuggestionMemory.reject(context, source.playlistId, item.mediaId)"))
        assertTrue(main("ui/newui/AuraPlayer.kt").contains("removeSmartMixSuggestion(coroutineScope, context, playerConnection.player, mixSource)"))
        assertFalse(main("ui/newui/AuraPlayer.kt").contains("if (SmartMix.isSuggestion(player.currentMediaItem)) player.removeMediaItem"))
    }

    @Test
    fun `«Mejorar» can be refreshed, says why, previews without touching the queue and undoes the cross`() {
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(screen.substringAfter("if (enhancedNow) {\n                                    AuraDrawableIconButton(").substringBefore("if (editable)").contains("viewModel.refreshSuggestions()"))
        assertTrue(screen.contains("reasonTitle = suggestionReasons[suggestion.id],"))
        assertTrue(screen.contains("onPreview = { previewController.toggle(suggestion.id) },"))
        assertTrue(screen.contains("viewModel.undoDismissSuggestion(suggestion.id)"))
        // Tapping the row still plays it.
        assertTrue(screen.substringAfter("private fun AuraEnhanceSuggestionRow(").contains("onClick = onPlay,"))
        // The reason is a real relation to a song of the list.
        assertTrue(main("viewmodels/LocalPlaylistViewModel.kt").contains("seedHits[id]?.firstOrNull { it in ownIds }"))
        for (dir in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$dir/strings.xml").readText()
            for (name in listOf("suggestion_reason", "suggestion_hidden", "suggestion_preview")) {
                assertTrue("$dir lacks $name", strings.contains("<string name=\"$name\">"))
            }
        }
    }
}
