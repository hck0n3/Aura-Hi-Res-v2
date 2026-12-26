package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «cuando voy al apartado de búsqueda y elijo un género y quiero bajar, no puedo». On the TV the genre's page
 * was the phone's classic grid (`YouTubeBrowseScreen`, no focus restorer, under its own app bar) and Buscar's «Explorar» a
 * LazyColumn nested in a fixed 720 dp box of Buscar's list. Both are now single lists of the TV's own rows and shelves.
 */
class TvBrowseGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `genre rows are full rows of four, the last one shorter`() {
        val rows = tvGenreRows((1..10).toList(), TV_GENRE_COLUMNS)
        assertEquals(listOf(4, 4, 2), rows.map { it.size })
        assertEquals((1..10).toList(), rows.flatten())
        assertEquals(listOf(listOf(1), listOf(2)), tvGenreRows(listOf(1, 2), 0))
    }

    @Test
    fun `the genre page and the moods page are the TV's own on the TV only`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("if (rememberIsTvShell()) TvScaled { TvBrowseScreen(navController) } else YouTubeBrowseScreen(navController)"))
        assertTrue(nav.contains("if (rememberIsTvShell()) TvScaled { TvMoodAndGenresScreen(navController) } else MoodAndGenresScreen(navController, scrollBehavior)"))
        val browse = main("ui/tv/TvBrowseScreens.kt")
        // The same view models (and so the same filters and destinations) as the phone.
        assertTrue(browse.contains("viewModel: YouTubeBrowseViewModel = hiltViewModel(),"))
        assertTrue(browse.contains("viewModel: MoodAndGenresViewModel = hiltViewModel(),"))
        assertTrue(browse.contains("\"youtube_browse/\${entry.endpoint.browseId}?params=\${entry.endpoint.params}\""))
        assertTrue(main("ui/newui/AuraSearchTabs.kt").contains("\"youtube_browse/\${entry.endpoint.browseId}?params=\${entry.endpoint.params}\","))
        // One scroller per page, every card the TV's focusable card in a remembered shelf.
        assertEquals(2, Regex("""LazyColumn\(""").findAll(browse).count())
        assertTrue(browse.contains("TvShelf("))
        assertTrue(browse.contains(".focusRestorer()"))
    }

    @Test
    fun `Buscar's Explorar is rows of Buscar's own list, never a list in a box`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        assertFalse(search.contains("AuraExploreTab("))
        assertTrue(search.contains("tvGenreSections(moods, \"tv_search_moods\", memory, listState) { entry ->"))
        assertTrue(search.contains("val moodsViewModel: MoodAndGenresViewModel = hiltViewModel()"))
    }
}
