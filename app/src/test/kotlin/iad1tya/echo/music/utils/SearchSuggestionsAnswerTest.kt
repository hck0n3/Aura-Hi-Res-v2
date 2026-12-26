package iad1tya.echo.music.utils

import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.response.GetSearchSuggestionsResponse
import com.music.innertube.pages.SearchSuggestionPage
import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Aura row 2287: every shape of YouTube Music's answer while typing is read. The fixture is a real one (2026-12-26, hl=es gl=HN),
 * trimmed to what the parser reads, decoded with InnerTube's own JSON settings.
 */
class SearchSuggestionsAnswerTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    private fun rows(body: String) = json.decodeFromString<GetSearchSuggestionsResponse>(body).contents.orEmpty().flatMap { it.rows }

    @Test
    fun `the rows inside a section list are read, playlists too`() {
        val body = checkNotNull(javaClass.classLoader?.getResource("search_suggestions_section_list.json")).readText()
        val rows = rows(body)
        assertEquals(2, rows.count { it.searchSuggestionRenderer != null })
        val items = rows.mapNotNull { it.musicResponsiveListItemRenderer }.map { SearchSuggestionPage.fromMusicResponsiveListItemRenderer(it) }
        assertTrue(items[0] is ArtistItem)
        assertEquals("Hillsong Worship", items[0]?.title)
        val playlist = items[1] as PlaylistItem
        assertEquals("Presenting Hillsong Worship", playlist.title)
        assertEquals("RDCLAK5uy_lGijwrgdF3idIR0G2Ylhg3pVSYzAafxHM", playlist.id)
        assertEquals(playlist.id, playlist.playEndpoint?.playlistId)
        assertEquals("YouTube Music", playlist.author?.name)
        assertEquals(null, playlist.songCountText)
    }

    @Test
    fun `the account's past searches are suggestions, and an unknown section does not lose the rest`() {
        val rows = rows(
            """{"contents":[{"somethingNew":{}},{"searchSuggestionsSectionRenderer":{"contents":[{"historySuggestionRenderer":{
            "suggestion":{"runs":[{"text":"la vie"},{"text":" en rose"}]},
            "navigationEndpoint":{"searchEndpoint":{"query":"la vie en rose"}}}}]}}]}""",
        )
        assertEquals(listOf("la vie", " en rose"), rows.single().historySuggestionRenderer?.suggestion?.runs?.map { it.text })
    }

    @Test
    fun `what is typed is asked with the account, and without it when that gives nothing`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        val source = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
        val body = source.substringAfter("suspend fun searchSuggestions(").substringBefore("\n    }\n")
        assertTrue(body.contains("if (asAccount && cookie != null)"))
        assertTrue(body.trimEnd().endsWith("return suggestions(query, setLogin = false)"))
    }
}
