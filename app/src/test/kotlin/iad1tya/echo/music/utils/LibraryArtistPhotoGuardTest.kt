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
 * algunos artistas.» An artist shown in Search with no photo gets one asked for, once: a library artist by its artist page for a
 * real channel or an uploads artist, else by name (row 1003); a YouTube Music result only by its real channel. At most 2 at a time,
 * «Ahorro de datos» respected, the kept artist page and the kept answer first, nothing written when none came back (row 61).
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
    fun `a library artist goes by its artist page for a real channel or an uploads artist, every other one by name`() {
        assertEquals(Route.Channel, LibraryArtistPhotoRules.route("UCGexNm_Kw4rdQjLxmpb2EKw", null))
        assertEquals(Route.Channel, LibraryArtistPhotoRules.route("UCGexNm_Kw4rdQjLxmpb2EKw", " "))
        assertEquals("the Library tab's rule", Route.Channel, LibraryArtistPhotoRules.route("FEmusic_library_privately_owned_artist_x", null))
        assertNull(LibraryArtistPhotoRules.route("UCGexNm_Kw4rdQjLxmpb2EKw", "https://yt3.googleusercontent.com/x=w544-h544-p-l90-rj"))
        assertNull(LibraryArtistPhotoRules.route("LAabcdefgh", "https://lh3.googleusercontent.com/x"))
        for (id in listOf("LAabcdefgh", "UC", "UCshort", "UCGexNm_Kw4rdQjLxmpb2EKwX", "MPREb_x", "")) {
            assertFalse(id, LibraryArtistPhotoRules.isChannelId(id))
            assertEquals(id, Route.Name, LibraryArtistPhotoRules.route(id, null))
        }
        assertFalse(LibraryArtistPhotoRules.isChannelId("FEmusic_library_privately_owned_artist_x"))
    }

    @Test
    fun `a YouTube Music result is asked only when it is an artist without a photo and a real channel, never by name`() {
        assertTrue(LibraryArtistPhotoRules.asksResult(isArtist = true, id = "UCGexNm_Kw4rdQjLxmpb2EKw", thumbnail = ""))
        assertTrue(LibraryArtistPhotoRules.asksResult(isArtist = true, id = "UCGexNm_Kw4rdQjLxmpb2EKw", thumbnail = null))
        assertFalse(LibraryArtistPhotoRules.asksResult(isArtist = true, id = "UCGexNm_Kw4rdQjLxmpb2EKw", thumbnail = "https://x"))
        assertFalse(LibraryArtistPhotoRules.asksResult(isArtist = false, id = "UCGexNm_Kw4rdQjLxmpb2EKw", thumbnail = ""))
        for (id in listOf("LAabcdefgh", "FEmusic_library_privately_owned_artist_x", "UCshort", "")) {
            assertFalse(id, LibraryArtistPhotoRules.asksResult(isArtist = true, id = id, thumbnail = ""))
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
    fun `a channel's kept answer lasts 7 days, and a first failure alone is no answer`() {
        val day = 24 * 60 * 60 * 1000L
        assertEquals(7 * day, LibraryArtistPhotoRules.TTL_MS)
        assertEquals(LibraryArtistPhotoRules.Kept.Photo("u"), LibraryArtistPhotoRules.kept("u", savedAtMs = 0, failedOnce = false, nowMs = day))
        assertEquals(LibraryArtistPhotoRules.Kept.None, LibraryArtistPhotoRules.kept(null, savedAtMs = 0, failedOnce = false, nowMs = day))
        assertNull("a first failure is asked again", LibraryArtistPhotoRules.kept(null, savedAtMs = 0, failedOnce = true, nowMs = day))
        assertNull("too old", LibraryArtistPhotoRules.kept("u", savedAtMs = 0, failedOnce = false, nowMs = 7 * day))
        assertNull("from the future (clock moved)", LibraryArtistPhotoRules.kept("u", savedAtMs = day, failedOnce = false, nowMs = 0))
    }

    @Test
    fun `the lookup keeps its limits and writes only a real photo on a row that still has none`() {
        val src = main("utils/LibraryArtistPhoto.kt")
        assertTrue(src.contains("private const val CONCURRENT = 2"))
        assertTrue(src.contains("Semaphore(CONCURRENT)"))
        assertTrue(src.contains("PhotoRetryGate()"))
        assertTrue("row 992: «Ahorro de datos» on mobile data", src.contains("ArtistPhotoByName.searchAllowed(dataSaver, dataSaver && ArtistPhotoByName.onMobileData(context))"))
        assertTrue("offline asks nothing", src.contains("!NetworkState.online.value"))
        assertTrue("row 1003: no channel = by name", src.contains("asks.withPermit { ArtistPhotoByName.fill(context, database, artist) }"))
        assertTrue(src.contains("LibraryArtistPhotoRules.photo(page.artist.thumbnail)"))
        assertTrue(src.contains("?.takeIf { it.thumbnailUrl.isNullOrBlank() }"))
        assertTrue("asked only while shown, again on a network change", src.contains("NetworkState.epoch.collect"))
        assertTrue(src.contains("if (own == null && photo == null) {"))
        assertTrue(src.contains("if (asks && photo == null) {"))
        for (log in listOf("Timber", "AppLogger", "Log.")) assertFalse("nothing is logged: $log", src.contains(log))
    }

    @Test
    fun `only the request itself runs to the end, never the wait for a turn`() {
        val src = main("utils/LibraryArtistPhoto.kt")
        assertEquals(1, Regex("withContext\\(NonCancellable\\)").findAll(src).count())
        assertTrue(src.contains("val result = withContext(NonCancellable) { YouTube.artist(id) }"))
        val byName = main("utils/ArtistPhotoByName.kt")
        assertTrue(byName.contains("return searches.withPermit {"))
        assertEquals(1, Regex("NonCancellable\\)").findAll(byName).count())
        assertTrue(byName.contains("val found = withContext(NonCancellable) {\n            YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST, anonymous = true).getOrNull()"))
    }

    @Test
    fun `row 997 - a name lookup the user did not type never goes with their account`() {
        val byName = main("utils/ArtistPhotoByName.kt")
        val searches = Regex("YouTube\\.search\\([^)]*\\)").findAll(byName).map { it.value }.toList()
        assertEquals(listOf("YouTube.search(name, YouTube.SearchFilter.FILTER_ARTIST, anonymous = true)"), searches)
    }

    @Test
    fun `by channel the kept artist page and the kept answer come before any request`() {
        val src = main("utils/LibraryArtistPhoto.kt")
        val channel = src.substringAfter("suspend fun askChannel(").substringBefore("private fun settle(")
        val kept = channel.indexOf("when (val kept = kept(context, id))")
        val page = channel.indexOf("ArtistPageCache.load(context, id)")
        val online = channel.indexOf("if (!NetworkState.online.value)")
        val request = channel.indexOf("YouTube.artist(id)")
        assertTrue(kept in 0 until page && page < online && online < request)
        assertTrue(src.contains("private const val FILE = \"artist_photo_by_channel.json\""))
        // Kept even when the row scrolls away mid-request: not on the row's coroutine.
        assertTrue(src.contains("writer.launch { ArtistPageCache.save(app, id, page) }"))
        // The file copy is taken holding the write lock: an older copy never overwrites a newer one.
        assertTrue(src.contains("writeLock.withLock {\n                // Copied holding the write lock, so a later write never loses to an older copy.\n                val copy = synchronized(this@LibraryArtistPhoto) { answers.toMap() }"))
    }

    @Test
    fun `row 61 - a failed request is never kept as «no photo», only a page that came back without one`() {
        val src = main("utils/LibraryArtistPhoto.kt")
        val failure = src.substringAfter("val page = result.getOrElse {").substringBefore("}")
        assertEquals("gate.failed(id, epoch, SystemClock.elapsedRealtime())\n                return@withPermit null", failure.trim())
        assertFalse(src.contains("noArtistSettles"))
        assertFalse(src.contains("failedOnce = true"))
        assertTrue(src.contains("store(context, id, Stored(photo, System.currentTimeMillis()))"))
    }

    @Test
    fun `every Search row of a library artist draws the photo it finds`() {
        for (path in listOf("ui/newui/AuraLiveSearch.kt", "ui/newui/AuraSearchSuggestions.kt", "ui/newui/AuraSearchWide.kt")) {
            val src = main(path)
            assertTrue(path, src.contains("thumbnailUrl = iad1tya.echo.music.utils.rememberLibraryArtistPhoto(item.artist),"))
            assertFalse(path, src.contains("thumbnailUrl = item.artist.thumbnailUrl,"))
        }
    }

    @Test
    fun `every Search row of a YouTube Music result draws the photo its channel gives an artist without one`() {
        val row = main("ui/newui/AuraSearchSuggestions.kt").substringAfter("internal fun AuraYtItemRow(").substringBefore("internal fun auraYtTypeLabel(")
        assertTrue(row.contains("thumbnailUrl = iad1tya.echo.music.utils.rememberSearchArtistPhoto(item),"))
        val top = main("ui/newui/AuraLiveSearch.kt").substringAfter("private fun AuraLiveTopResult(").substringBefore("Spacer(Modifier.width(14.dp))")
        assertTrue(top.contains("thumbnailUrl = iad1tya.echo.music.utils.rememberSearchArtistPhoto(item),"))
        val wide = main("ui/newui/AuraSearchWide.kt").substringAfter("internal fun AuraYtWideRow(").substringBefore("internal fun AuraSearchGridCard(")
        assertTrue(wide.contains("entry = remember(item, photo) { auraSearchEntry(item).copy(thumbnailUrl = photo) },"))
        val grid = main("ui/newui/AuraSearchResultScreen.kt")
        assertTrue(grid.contains("entry = remember(item, photo) { auraSearchEntry(item).copy(thumbnailUrl = photo) },"))
        assertFalse(grid.contains("entry = remember(item) { auraSearchEntry(item) },"))
    }
}
