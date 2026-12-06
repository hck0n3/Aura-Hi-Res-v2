package iad1tya.echo.music.ui

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row ROWL4B — owner 2026-12-06: «Dentro de Géneros y Estados de ánimo, en el género o estado de ánimo que entre, también
 * mostrar los resultados de las listas que genera Spotify y Apple Music para esos apartados en caso de estar disponible». Pinned as
 * text (no Android SDK here): the phone and TV pages ask once YouTube Music's own content is shown, draw the two shelves below
 * YouTube Music's sections, open a list without playback, and each source is read at most once a day.
 */
class GenrePageEditorialListsGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the phone page draws Spotify's and Apple's lists below YouTube Music's sections`() {
        val page = main("ui/screens/YouTubeBrowseScreen.kt")
        assertTrue("asked once YouTube Music's page is shown", page.contains("if (result != null) discoveryViewModel.loadGenrePage(result.title)"))
        val sections = page.indexOf("sections.forEachIndexed { index, (title, sectionItems) ->")
        val editorial = page.indexOf("item(key = \"ytbrowse_editorial_\$source\", contentType = \"ytbrowse_section\") {")
        assertTrue("below YouTube Music's sections", sections in 0 until editorial)
        assertTrue(page.contains("spotifyLists?.let { Triple(\"spotify\", R.string.discovery_genre_spotify, it) },"))
        assertTrue(page.contains("appleLists?.let { Triple(\"apple\", R.string.discovery_genre_apple, it) },"))
        assertTrue("the same shelves as YouTube Music's sections", page.substring(editorial).contains("AuraGroupedYtItemShelves("))
        val open = page.substringAfter("val openList: (YTItem) -> Unit = { item ->").substringBefore("\n    }\n")
        assertTrue("a list opens its matched songs", open.contains("auraOpenDiscoveryList(navController, key, item.title, item.thumbnail)"))
        assertFalse("never playback", open.contains("playQueue"))
        assertTrue("no YouTube menu on a list tile", page.substring(editorial).contains("onLongClick = {},"))
    }

    @Test
    fun `the TV page draws them too, in its one list, with the TV's cards`() {
        val screen = main("ui/tv/TvBrowseScreens.kt").substringAfter("internal fun TvBrowseScreen(")
        assertTrue(screen.contains("discoveryViewModel: DiscoveryViewModel = hiltViewModel(),"))
        assertTrue(screen.contains("if (result != null) discoveryViewModel.loadGenrePage(result.title)"))
        val sections = screen.indexOf("result.items.forEachIndexed { index, section ->")
        val editorial = screen.indexOf("item(key = \"tv_browse_\$source\") {")
        assertTrue("below YouTube Music's sections", sections in 0 until editorial)
        val shelf = screen.substring(editorial)
        assertTrue(shelf.contains("TvShelf(") && shelf.contains("TvCard("))
        assertTrue(shelf.contains("auraOpenDiscoveryList(navController, key, yt.title, yt.thumbnail)"))
        assertFalse("never playback, no YouTube menu", shelf.contains("playQueue") || shelf.contains("onLongClick"))
    }

    @Test
    fun `each source is asked once per page and read at most once a day`() {
        val load = main("viewmodels/DiscoveryViewModel.kt").substringAfter("fun loadGenrePage(title: String?) {").substringBefore("\n    }\n")
        assertTrue("once per page", load.contains("if (genrePageStarted || title.isNullOrBlank()) return"))
        assertTrue("Spotify: the category of that name", load.contains("DiscoveryRules.categoryForPage(title, grid)"))
        assertTrue("Apple: the page of the image's rule", load.contains("GenreTileArt.appleMatch(title, it)"))
        assertTrue("opened as a list, never played", load.contains("ArtistLists.Kind.APPLE_PLAYLIST") && load.contains("ArtistLists.spotifyKey(card.id)"))
        val repo = main("utils/discovery/DiscoveryRepository.kt")
        assertTrue(repo.contains("readDaily(context, \"category_curators.json\", country, today, serializer)"))
        assertTrue(repo.contains("val file = \"curator_lists_\$curatorId.json\""))
        assertTrue(repo.contains("readDaily(context, file, key, today, serializer)?.let { return@withContext it }"))
        assertTrue("only counts in the log", repo.contains("Timber.tag(TAG).i(\"CURATOR playlists=%d\", playlists.size)"))
    }

    @Test
    fun `Apple's rooms are read once for the tiles and the pages, and a Spotify page with no data is not read again that day`() {
        val repo = main("utils/discovery/DiscoveryRepository.kt")
        assertTrue(
            "one read of the rooms",
            Regex(Regex.escape("appleRoomPage(\"https://music.apple.com/\$country/room/\$room?l=en-US\")")).findAll(repo).count() == 1,
        )
        val art = repo.substringAfter("suspend fun appleCategoryArt(").substringBefore("\n    }\n")
        val curators = repo.substringAfter("suspend fun appleCurators(").substringBefore("\n    }\n")
        assertTrue(art.contains("appleRooms(context, country, today, nowMs)"))
        assertTrue(curators.contains("appleRooms(context, country, today, nowMs).curators"))
        val grid = repo.substringAfter("suspend fun spotifyCategories(").substringBefore("\n        }\n")
        assertTrue("no second download that day", grid.contains("if (categoriesMissing == missing) return@withContext null"))
        assertTrue("only when the page was read", grid.contains("if (page != null) categoriesMissing = missing"))
    }

    @Test
    fun `the two shelf titles exist in English and Spanish`() {
        for (dir in listOf("values", "values-es")) {
            val strings = File(root, "app/src/main/res/$dir/discovery_strings.xml").readText()
            assertTrue(dir, strings.contains("<string name=\"discovery_genre_spotify\">"))
            assertTrue(dir, strings.contains("<string name=\"discovery_genre_apple\">"))
        }
    }
}
