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
    fun `nothing kept is ever removed or swapped for another edition, and another copy of a release shown is not added`() {
        val shown = listOf(album("a", "Uno"), album("b", "Dos"))
        val fresh = listOf(album("a2", "uno"))
        assertEquals(listOf("a", "b"), ids(ArtistDiscographyKept.withNew(shown, fresh, key)))
    }

    @Test
    fun `a partial playlist is not swapped when its release already shows as an album`() {
        val shown = listOf(album("a", "Dos"), playlist("PLdos", "Dos"))
        assertEquals(listOf("a", "PLdos"), ids(ArtistDiscographyKept.withNew(shown, listOf(album("d", "dos")), key)))
    }

    @Test
    fun `review B1 - a run that found less (bare YouTube list, no store answered) keeps everything shown`() {
        val shown = listOf(album("a", "Uno"), album("full", "Dos"), album("c", "Tres"))
        val bare = listOf(album("a", "Uno"), album("trunc", "Dos"))
        assertEquals(listOf("a", "full", "c"), ids(ArtistDiscographyKept.withNew(shown, bare, key)))
        assertEquals(shown, ArtistDiscographyKept.withNew(shown, emptyList(), key))
    }

    @Test
    fun `a new release after a swapped playlist goes in its place, not first`() {
        val shown = listOf(album("a", "Uno"), playlist("PLdos", "Dos"))
        val fresh = listOf(album("a", "Uno"), album("d", "dos"), album("n", "Nuevo"))
        assertEquals(listOf("a", "d", "n"), ids(ArtistDiscographyKept.withNew(shown, fresh, key)))
    }

    @Test
    fun `a kept partial playlist is swapped in place for its real album`() {
        val shown = listOf(album("a", "Uno"), playlist("PLdos", "Dos"), album("c", "Tres"))
        val fresh = listOf(album("d", "dos"))
        assertEquals(listOf("a", "d", "c"), ids(ArtistDiscographyKept.withNew(shown, fresh, key)))
    }

    @Test
    fun `checked only when due - a day old, another setting, or built on a bad network a few times`() {
        assertFalse(kept().due(hideVideoSongs = false, nowMs = now + day - 1))
        assertTrue(kept().due(false, now + day))
        assertTrue(kept().due(hideVideoSongs = true, nowMs = now))
        assertTrue("a clock set back", kept().due(false, now - 1))
        assertTrue(kept(degraded = true, checks = ArtistDiscographyKept.MAX_DEGRADED_CHECKS - 1).due(false, now))
        assertFalse(kept(degraded = true, checks = ArtistDiscographyKept.MAX_DEGRADED_CHECKS).due(false, now))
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
        assertTrue(load.contains("if (kept?.due(hideVideoSongs, System.currentTimeMillis()) == true) {"))
        // The first completion is kept when it is degraded (marked so, to be checked again) or added something; never one cut short.
        assertTrue(load.contains("if (complete.isNotEmpty() && isActive && (completion.degraded || complete != baseItems)) {\n                                    keepDiscography(cacheKey, complete, completion.degraded, 0, completion.builds, hideExplicit, hideVideoSongs)"))
        // Review: never the list opened from the page's buffer (named by the shelf's place, row 14).
        assertTrue(vm.contains("artistId != null && !browseId.startsWith(ArtistSectionBuffer.DISCOGRAPHY_BUFFER_BROWSE_ID)"))
        assertTrue(load.contains("val kept = if (keepsDiscography() && !guestList"))
    }

    @Test
    fun `guard - the check only adds in place, once per process, and its write survives leaving the screen`() {
        val check = vm.substringAfter("private fun checkKeptDiscography(").substringBefore("private suspend fun resolveArtistName(")
        assertTrue(check.contains("if (!repairAttempted.add(cacheKey)) return"))
        assertTrue(check.contains("val items = ArtistDiscographyKept.withNew(shown.items, fresh.items, ::reconKey)"))
        assertTrue(check.contains("val builds = (shown.builds + fresh.builds).distinctBy { it.key.value }"))
        assertTrue(check.contains("val degraded = fresh.degraded || (items == shown.items && shown.degraded)"))
        // Review B1: a run with nothing beyond YouTube's list is no evidence — the kept list stays, before anything is merged.
        val noEvidence = check.indexOf("if (fresh.items.isEmpty() || fresh.items == baseItems) {")
        assertTrue(noEvidence in 0 until check.indexOf("val items = ArtistDiscographyKept.withNew("))
        assertTrue(check.contains("if (!isActive) return@launch"))
        assertTrue(check.contains("baseAlbumCap = REPAIR_BASE_ALBUM_CAP,"))
        assertFalse("never the fresh order", check.contains("mergeDiscography(fresh.items"))
        // The degraded repair heals in place too, and keeps what it healed on the phone.
        val repair = vm.substringAfter("private fun maybeRepairDegradedDiscography(").substringBefore("     * A community playlist")
        assertTrue(repair.contains("val healed = ArtistDiscographyKept.withNew(cached.items, fresh.items, ::reconKey)"))
        assertTrue(repair.contains("cacheKey, healed, fresh.degraded, if (fresh.degraded) ArtistDiscographyKept.MAX_DEGRADED_CHECKS else 0, fresh.builds,"))
        val keep = vm.substringAfter("private suspend fun keepDiscography(").substringBefore("private fun checkKeptDiscography(")
        assertTrue(keep.contains("withContext(Dispatchers.IO + NonCancellable)"))
    }
}
