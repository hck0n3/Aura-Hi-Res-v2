package iad1tya.echo.music.ui.tv

import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.SearchSummary
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWL1A (owner 2026-12-05): «Modo TV: las búsquedas recientes tienen que tener las portadas de lo que he buscado». Each
 * typed search keeps its card and its text and gets the cover of its main result, saved on its own history row
 * (`search_history.thumbnailUrl`, database v47) when its results arrive on the TV. Only an UPDATE of a row that is still there:
 * paused history saves nothing, and deleting an entry or the whole history takes the cover with it.
 */
class TvRecentSearchCoverGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the cover is the main result's in YouTube's order, not the artists-first one`() {
        val song = SearchSummary("Resultado principal", listOf(SongItem(id = "s", title = "S", artists = listOf(Artist("A", "a")), thumbnail = "song")))
        val artists = SearchSummary(
            "Artistas",
            listOf(ArtistItem(id = "a", title = "A", thumbnail = "artist", shuffleEndpoint = null, radioEndpoint = null)),
        )
        // The TV draws the artists first (row 934); the saved cover still follows YouTube's main result.
        assertEquals("Artistas", tvArtistsFirst(listOf(song, artists)).first().title)
        assertEquals("song", tvRecentSearchCover(listOf(song, artists)))
        // An empty shelf or a head without a cover gives way to the next shelf; nothing at all means the glyph stays.
        val empty = SearchSummary("Vacío", emptyList())
        val noCover = SearchSummary(
            "Listas",
            listOf(PlaylistItem(id = "p", title = "P", author = null, songCountText = null, thumbnail = null, playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null)),
        )
        assertEquals("artist", tvRecentSearchCover(listOf(empty, noCover, artists)))
        assertNull(tvRecentSearchCover(listOf(empty, noCover)))
        assertNull(tvRecentSearchCover(emptyList()))
    }

    @Test
    fun `the TV results save the cover once, on the history row only, and the shelf draws it`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        val results = search.substringAfter("internal fun TvSearchResultScreen(")
        assertTrue(results.contains("LaunchedEffect(summary) {"))
        assertTrue(results.contains("val cover = tvRecentSearchCover(summary?.summaries.orEmpty()) ?: return@LaunchedEffect"))
        assertTrue(results.contains("database.query { setSearchHistoryThumbnail(viewModel.query, cover) }"))
        // The recent-search card: the saved cover, and the history glyph (never the pastel placeholder) while there is none.
        assertTrue(search.contains("artworkUrl = entry.thumbnailUrl, icon = AuraIcons.History)"))
        // An UPDATE, never an insert: with «Pausar historial de búsquedas» there is no row and nothing is written.
        val dao = main("db/DatabaseDao.kt")
        assertTrue(dao.contains("@Query(\"UPDATE search_history SET thumbnailUrl = :thumbnailUrl WHERE `query` = :query\")"))
        assertTrue(dao.contains("fun setSearchHistoryThumbnail(query: String, thumbnailUrl: String)"))
        // Clearing the history still deletes the rows, covers included (row 433).
        assertTrue(dao.contains("@Query(\"DELETE FROM search_history\")"))
        // The phone's own writes are untouched: they save the text alone.
        assertTrue(main("ui/newui/AuraSearchScreen.kt").contains("database.query { insert(SearchHistory(query = rawQuery)) }"))
    }

    @Test
    fun `the column ships with its migration and exported schema`() {
        assertTrue(main("db/entities/SearchHistory.kt").contains("    val query: String,\n    val thumbnailUrl: String? = null,\n)"))
        val database = main("db/MusicDatabase.kt")
        assertTrue(database.contains("AutoMigration(from = 46, to = 47),"))
        val schema = JSONObject(File(root, "app/schemas/iad1tya.echo.music.db.InternalDatabase/47.json").readText())
            .getJSONObject("database")
        assertEquals(47, schema.getInt("version"))
        val entities = schema.getJSONArray("entities")
        val history = (0 until entities.length()).map { entities.getJSONObject(it) }.first { it.getString("tableName") == "search_history" }
        val fields = history.getJSONArray("fields")
        val column = (0 until fields.length()).map { fields.getJSONObject(it) }.firstOrNull { it.getString("columnName") == "thumbnailUrl" }
        assertNotNull(column)
        assertEquals("TEXT", column!!.getString("affinity"))
        assertFalse("nullable: an AutoMigration adds it without a default", column.optBoolean("notNull", false))
        assertTrue(history.getString("createSql").contains("`query` TEXT NOT NULL, `thumbnailUrl` TEXT)"))
    }
}
