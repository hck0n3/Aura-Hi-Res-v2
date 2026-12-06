package iad1tya.echo.music.ui.tv

import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.SearchSummary
import iad1tya.echo.music.db.entities.SearchHistory
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ROWN7A (owner 2026-12-06, T16): «En el historial de búsqueda en modo TV no se ven las miniaturas de lo que busqué». Row 954
 * only saved a cover when a search's results arrived on the TV, so the searches saved before it (or on the phone, offline, or
 * whose results never came) kept the history glyph forever. TV Buscar now looks those up once, and the phone and tablet
 * results save the cover with the same rule.
 */
class TvRecentSearchCoverLookupGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `ROWN7A only the first cards without a cover are looked up, once`() {
        val rows = listOf(
            SearchHistory(id = 20, query = "a"),
            SearchHistory(id = 19, query = "b", thumbnailUrl = "https://example.invalid/b"),
            SearchHistory(id = 18, query = "c", thumbnailUrl = ""),
            SearchHistory(id = 17, query = "d"),
            SearchHistory(id = 16, query = "e"),
            SearchHistory(id = 15, query = "f"),
            SearchHistory(id = 14, query = "g"),
            SearchHistory(id = 13, query = "h"),
            SearchHistory(id = 12, query = "i"),
        )
        assertEquals(8, TV_RECENT_COVER_LOOKUPS)
        // With a cover: skipped. Blank: looked up. Tried before in this process: skipped. Past the first 8 cards: skipped.
        assertEquals(listOf("a", "c", "e", "f", "g", "h"), tvRecentSearchesWithoutCover(rows, setOf(17L)).map { it.query })
        assertEquals(emptyList<SearchHistory>(), tvRecentSearchesWithoutCover(emptyList(), emptySet()))
    }

    @Test
    fun `ROWN7A a head without a thumbnail is not a cover`() {
        // The parser turns a missing artist/album/list thumbnail into "": saved, it hid the history glyph and blocked the lookup.
        val blank = SearchSummary(
            "Resultado principal",
            listOf(ArtistItem(id = "a", title = "A", thumbnail = "", shuffleEndpoint = null, radioEndpoint = null)),
        )
        val songs = SearchSummary("Canciones", listOf(SongItem(id = "s", title = "S", artists = listOf(Artist("A", "a")), thumbnail = "song")))
        assertEquals("song", tvRecentSearchCover(listOf(blank, songs)))
        assertNull(tvRecentSearchCover(listOf(blank)))
    }

    @Test
    fun `ROWN7A TV Buscar looks the missing covers up once, in the background, and stops with the page`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        val screen = search.substringAfter("internal fun TvSearchScreen(").substringBefore("internal fun TvSearchField(")
        // Only online; LaunchedEffect: cancelled when Buscar leaves the screen.
        assertTrue(screen.contains("LaunchedEffect(offlineMode) { if (!offlineMode) tvLookUpRecentSearchCovers(context, database) }"))
        val lookup = search.substringAfter("internal suspend fun tvLookUpRecentSearchCovers(").substringBefore("\n}\n")
        assertTrue(lookup.contains("withContext(Dispatchers.IO)"))
        // Never with «Pausar historial de búsquedas», never without a network.
        assertTrue(lookup.contains("if (prefs[PauseSearchHistoryKey] == true) return@withContext"))
        assertTrue(lookup.contains("if (!NetworkState.online.value) break"))
        // The suggestions call the app already makes for a text's cover, for what pressing the card would search.
        assertTrue(lookup.contains("YouTube.searchSuggestions(tvSearchedAs(entry.query))"))
        assertTrue(lookup.contains("?.filterExplicit(hideExplicit)?.filterVideoSongs(hideVideoSongs)?.firstOrNull()"))
        // runCatching swallows a cancellation: the page left before the answer never counts as tried.
        val active = lookup.indexOf("ensureActive()")
        assertTrue(active >= 0 && active < lookup.indexOf("tvRecentCoverTried += entry.id"))
        // A failed call (no Wi-Fi yet after standby) is not marked as tried: the next visit asks again.
        val failed = lookup.indexOf("if (answer.isFailure) continue")
        assertTrue(failed >= 0 && failed < lookup.indexOf("tvRecentCoverTried += entry.id"))
        // A cover saved as "" keeps the history glyph on the card, not a blank tile.
        assertTrue(screen.contains("if (it.thumbnailUrl?.isBlank() == true) it.copy(thumbnailUrl = null) else it"))
        // Row 954's UPDATE, nothing else written.
        assertTrue(lookup.contains("database.query { setSearchHistoryThumbnail(entry.query, cover) }"))
        // Nothing periodic, nothing logged (battery rule 7, app.log rule 4).
        for (forbidden in listOf("delay(", "while (", "Timber", "AppLogger", "insert(", "android.util.Log")) {
            assertFalse(forbidden, lookup.contains(forbidden))
        }
        assertTrue(search.contains("private val tvRecentCoverTried: MutableSet<Long> = ConcurrentHashMap.newKeySet()"))
    }

    @Test
    fun `ROWN7A the phone and tablet results save the cover with the TV's rule`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        // One effect for both (row 954's lines, guarded by TvRecentSearchCoverGuardTest), called by the TV results...
        val tvResults = search.substringAfter("internal fun TvSearchResultScreen(").substringBefore("internal fun SaveSearchHistoryCover(")
        assertTrue(tvResults.contains("SaveSearchHistoryCover(viewModel)"))
        // ...and by the phone/tablet results route (the TV draws TvSearchResultScreen instead, so never twice).
        val host = main("ui/newui/NewUiHosts.kt").substringAfter("fun SearchResultHost(").substringBefore("\n}\n")
        assertTrue(host.contains("SaveSearchHistoryCover(hiltViewModel<OnlineSearchViewModel>())"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("TvScaled { TvSearchResultScreen(navController) }\n        } else {\n            SearchResultHost("))
        // The player's quick search saves its row's cover too, never with the history paused.
        val player = main("viewmodels/PlayerOnlineSearchViewModel.kt")
        assertTrue(player.contains("val cover = summaryPage?.let { tvRecentSearchCover(it.summaries) }"))
        assertTrue(player.contains("if (cover != null && prefs[PauseSearchHistoryKey] != true) database.query { setSearchHistoryThumbnail(q, cover) }"))
    }
}
