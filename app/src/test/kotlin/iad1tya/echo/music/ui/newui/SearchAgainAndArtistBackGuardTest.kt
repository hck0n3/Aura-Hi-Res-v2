package iad1tya.echo.music.ui.newui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2130 (owner 2026-12-22): «la búsqueda… me gustaba más antes en diseño y respuestas» and «pincho al artista y hace
 * parpadeos y vuelve a cargar la misma página». Typing again on the results page answers like Buscar (row 977), and the artist's
 * own page right below is gone back to instead of loaded a second time.
 */
class SearchAgainAndArtistBackGuardTest {
    private val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root")
    }

    private fun main(path: String) = File(repoRoot, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `typing on the results page shows the live results, the empty field and a link keep the old panel`() {
        val results = main("ui/newui/AuraSearchResultScreen.kt")
        val focused = results.substringAfter("if (isSearchFocused) {").substringBefore("\n            }\n")
        assertTrue(focused.contains("if (query.text.isNotBlank() && YouTubeUrlParser.parse(query.text) == null) {"))
        assertTrue(focused.contains("AuraLiveSearchResults("))
        assertTrue(focused.contains("onSearch(picked)"))
        assertTrue(focused.contains("viewModel = liveSearchViewModel,"))
        assertTrue("row 976: a cleared field stops the old text's work", results.contains("if (query.text.isBlank()) liveSearchViewModel.query.value = \"\""))
        val old = focused.substringAfter("} else {")
        assertTrue("history and links keep their panel", old.contains("AuraOnlineSearchSuggestions("))
    }

    @Test
    fun `the artist page below is the one that opens`() {
        assertTrue(isArtistPage("artist/{artistId}", "UC123", "artist/UC123"))
        assertFalse(isArtistPage("artist/{artistId}", "UC123", "artist/UC999"))
        assertFalse("its songs page is another page", isArtistPage("artist/{artistId}", "UC123", "artist/UC123/songs"))
        assertFalse(isArtistPage("album/{albumId}?asIs={asIs}", "UC123", "artist/UC123"))
        assertFalse(isArtistPage("artist/{artistId}", null, "artist/UC123"))
        assertFalse(isArtistPage("artist/{artistId}", "UC123", "album/UC123"))
        val nav = main("ui/newui/NavigateOnce.kt")
        assertTrue(nav.contains("if (currentBackStackEntry?.destination?.route == ALBUM_ROUTE && below != null &&"))
        assertTrue(nav.contains("isArtistPage(below.destination.route, below.arguments?.getString(\"artistId\"), route)"))
    }
}
