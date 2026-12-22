package iad1tya.echo.music.viewmodels

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.YTItem
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1785 (owner 2026-12-22): «cada vez que entro a la discografía del artista… la vuelve a recompletar… una vez que termine, a menos que
 * haya algo nuevo, solo pone lo nuevo; no vuelve a hacer todo desde el inicio». An artist's «Ver todo» Albums / Singles list, once
 * completed, is kept on the phone and shown as it was on the next open, also after the app was closed; its check (a day later, another
 * setting, or a list built on a bad network) only adds what is new, in place, and never moves or removes what is shown.
 */
class ArtistDiscographyKeptTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private val vm: String by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/viewmodels/ArtistItemsViewModel.kt").readText()
    }

    private fun album(id: String, title: String = id) =
        AlbumItem(browseId = id, playlistId = "OLAK$id", title = title, artists = listOf(Artist("A", "UCa")), year = 2020, thumbnail = "x")

    private fun playlist(id: String, title: String) = PlaylistItem(id, title, Artist("A", null), null, "x", null, null, null)

    private val key: (String) -> String = { it.lowercase() }

    private fun ids(items: List<YTItem>) = items.map { it.id }

    private val day = ArtistCompletedData.CHECK_EVERY_MS
    private val now = 10 * day

    private fun kept(degraded: Boolean = false, savedAt: Long = now, checks: Int = 0) =
        ArtistDiscographyKept(ArtistDiscographyKept.VERSION, "UCa:MPAD" + "p", listOf(album("a")), false, false, degraded, savedAt, checks)

    @Test
    fun `nothing new - the kept list stands exactly as it was`() {
        val shown = listOf(album("c"), album("a"), album("b"))
        assertEquals(shown, ArtistDiscographyKept.withNew(shown, listOf(album("a"), album("b"), album("c")), key))
    }

    @Test
    fun `a new release goes in after the one the fresh list puts before it, nothing shown moves`() {
        val shown = listOf(album("c"), album("a"), album("b"))
        val fresh = listOf(album("new0"), album("a"), album("x"), album("b"), album("c"))
        assertEquals(listOf("new0", "c", "a", "x", "b"), ids(ArtistDiscographyKept.withNew(shown, fresh, key)))
    }

    @Test
    fun `nothing kept is ever removed, and another copy of a release shown is not added`() {
        val shown = listOf(album("a", "Uno"), album("b", "Dos"))
        val fresh = listOf(album("a2", "uno"))
        assertEquals(listOf("a", "b"), ids(ArtistDiscographyKept.withNew(shown, fresh, key)))
    }

    @Test
    fun `a kept partial playlist is swapped in place for its real album`() {
        val shown = listOf(album("a", "Uno"), playlist("PLdos", "Dos"), album("c", "Tres"))
        val fresh = listOf(album("d", "dos"))
        assertEquals(listOf("a", "d", "c"), ids(ArtistDiscographyKept.withNew(shown, fresh, key)))
    }

    @Test
    fun `checked only when due - a day old, another setting, or built on a bad network a few times`() {
        assertFalse(kept().due(hideExplicit = false, hideVideoSongs = false, nowMs = now + day - 1))
        assertTrue(kept().due(false, false, now + day))
        assertTrue(kept().due(hideExplicit = true, hideVideoSongs = false, nowMs = now))
        assertTrue(kept().due(hideExplicit = false, hideVideoSongs = true, nowMs = now))
        assertTrue("a clock set back", kept().due(false, false, now - 1))
        assertTrue(kept(degraded = true, checks = ArtistDiscographyKept.MAX_DEGRADED_CHECKS - 1).due(false, false, now))
        assertFalse(kept(degraded = true, checks = ArtistDiscographyKept.MAX_DEGRADED_CHECKS).due(false, false, now))
    }

    @Test
    fun `the kept text reads back whole, and only as its own list and version`() {
        val build = ArtistReleaseBuilds.Candidate(ArtistLists.Key(ArtistLists.Kind.APPLE_RELEASE, "us", "123"), "Single", "A", null, 2021)
        val original = kept().copy(items = listOf(album("a"), playlist("PLb", "B")), builds = ArtistDiscographyKept.buildsOf(listOf(build)))
        val text = ArtistDiscographyKept.encode(original)
        val back = ArtistDiscographyKept.decode(original.key, text)
        assertEquals(original, back)
        assertEquals(listOf(build), back!!.candidates())
        assertNull(ArtistDiscographyKept.decode("UCb:MPAD", text))
        assertNull(ArtistDiscographyKept.decode(original.key, ArtistDiscographyKept.encode(original.copy(v = ArtistDiscographyKept.VERSION + 1))))
        assertNull(ArtistDiscographyKept.decode(original.key, ArtistDiscographyKept.encode(original.copy(items = emptyList()))))
        assertNull(ArtistDiscographyKept.decode(original.key, "{"))
    }

    @Test
    fun `the file name is one the store takes, and differs per list`() {
        val albums = ArtistDiscographyKept.nameOf("UCa:MPADUCa" + "ggMIegYIARoCAQI%3D")
        val singles = ArtistDiscographyKept.nameOf("UCa:MPADUCa" + "ggMIegYIAhoCAQI%3D")
        assertTrue(Regex("[A-Za-z0-9._~-]{1,200}").matches(albums))
        assertTrue(albums != singles)
    }

    @Test
    fun `guard - the list is read from the phone before anything is shown, under today's settings, checked only when due`() {
        val load = vm.substringAfter("private suspend fun onItemsLoaded(").substringBefore("private suspend fun readKeptDiscography(")
        val read = load.indexOf("readKeptDiscography(keptKey)")
        assertTrue(read in 0 until load.indexOf("itemsPage.value = ItemsPage(items = withoutLive(baseItems), continuation = continuation)"))
        assertTrue(load.contains("val cached = completedCache[cacheKey] ?: kept?.let { k ->"))
        assertTrue(load.contains("k.items.filterExplicit(hideExplicit).filterVideoSongs(hideVideoSongs),"))
        assertTrue(load.contains("if (kept?.due(hideExplicit, hideVideoSongs, System.currentTimeMillis()) == true) {"))
        // The first completion is kept whenever it has items (a degraded one marked so, to be checked again).
        assertTrue(load.contains("keepDiscography(cacheKey, complete, completion.degraded, if (completion.degraded) 1 else 0, completion.builds, hideExplicit, hideVideoSongs)"))
    }

    @Test
    fun `guard - the check only adds in place, once per process, and its write survives leaving the screen`() {
        val check = vm.substringAfter("private fun checkKeptDiscography(").substringBefore("private suspend fun resolveArtistName(")
        assertTrue(check.contains("if (!repairAttempted.add(cacheKey)) return"))
        assertTrue(check.contains("val items = ArtistDiscographyKept.withNew(shown.items, fresh.items, ::reconKey)"))
        assertFalse("never the fresh order", check.contains("mergeDiscography(fresh.items"))
        val keep = vm.substringAfter("private suspend fun keepDiscography(").substringBefore("private fun checkKeptDiscography(")
        assertTrue(keep.contains("withContext(Dispatchers.IO + NonCancellable)"))
    }
}
