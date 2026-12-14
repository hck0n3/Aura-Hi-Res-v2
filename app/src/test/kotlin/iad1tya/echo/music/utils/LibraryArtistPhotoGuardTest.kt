package iad1tya.echo.music.utils

import iad1tya.echo.music.utils.LibraryArtistPhotoRules.Route
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1241 — owner (beta 19): «Cuando le di a buscar algo en el apartado de búsqueda, casi a todo le puso portada menos
 * algunos artistas.» A library artist shown in Search with no photo gets one asked for, once: by channel only for a real channel id,
 * else by name (row 1003); at most 2 at a time, «Ahorro de datos» respected, nothing written when none came back (row 61).
 */
class LibraryArtistPhotoGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    @Test
    fun `only a real channel id is asked by channel, every other artist by name, and one with a photo not at all`() {
        assertEquals(Route.Channel, LibraryArtistPhotoRules.route("UCGexNm_Kw4rdQjLxmpb2EKw", null))
        assertEquals(Route.Channel, LibraryArtistPhotoRules.route("UCGexNm_Kw4rdQjLxmpb2EKw", " "))
        assertNull(LibraryArtistPhotoRules.route("UCGexNm_Kw4rdQjLxmpb2EKw", "https://yt3.googleusercontent.com/x=w544-h544-p-l90-rj"))
        assertNull(LibraryArtistPhotoRules.route("LAabcdefgh", "https://lh3.googleusercontent.com/x"))
        for (id in listOf("LAabcdefgh", "UC", "UCshort", "UCGexNm_Kw4rdQjLxmpb2EKwX", "FEmusic_library_privately_owned_artist_x", "MPREb_x", "")) {
            assertFalse(id, LibraryArtistPhotoRules.isChannelId(id))
            assertEquals(id, Route.Name, LibraryArtistPhotoRules.route(id, null))
        }
    }

    @Test
    fun `no photo from the artist page is no photo, never a stand-in`() {
        assertNull(LibraryArtistPhotoRules.photo(null) { "resized:$it" })
        assertNull(LibraryArtistPhotoRules.photo("") { "resized:$it" })
        assertNull(LibraryArtistPhotoRules.photo("  ") { "resized:$it" })
        assertEquals("resized:u", LibraryArtistPhotoRules.photo("u") { "resized:$it" })
    }

    @Test
    fun `the lookup keeps its limits and writes only a real photo on a row that still has none`() {
        val src = main("utils/LibraryArtistPhoto.kt")
        assertTrue(src.contains("private const val CONCURRENT = 2"))
        assertTrue(src.contains("Semaphore(CONCURRENT)"))
        assertTrue("a request that started is finished, not counted as a failure", src.contains("withContext(NonCancellable)"))
        assertTrue(src.contains("PhotoRetryGate()"))
        assertTrue("row 992: «Ahorro de datos» on mobile data", src.contains("ArtistPhotoByName.searchAllowed(dataSaver, dataSaver && ArtistPhotoByName.onMobileData(context))"))
        assertTrue("offline asks nothing", src.contains("!NetworkState.online.value"))
        assertTrue("row 1003: no channel = by name", src.contains("ArtistPhotoByName.fill(context, database, artist)"))
        assertTrue(src.contains("LibraryArtistPhotoRules.photo(page.artist.thumbnail)"))
        assertTrue(src.contains("?.takeIf { it.thumbnailUrl.isNullOrBlank() }"))
        assertTrue("asked only while shown, again on a network change", src.contains("NetworkState.epoch.collect"))
        assertTrue(src.contains("if (own == null && photo == null) {"))
        for (log in listOf("Timber", "AppLogger", "Log.")) assertFalse("nothing is logged: $log", src.contains(log))
    }

    @Test
    fun `every Search row of a library artist draws the photo it finds`() {
        for (path in listOf("ui/newui/AuraLiveSearch.kt", "ui/newui/AuraSearchSuggestions.kt", "ui/newui/AuraSearchWide.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("thumbnailUrl = iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist),"))
            assertFalse(path, src.contains("thumbnailUrl = item.artist.thumbnailUrl,"))
        }
    }
}
