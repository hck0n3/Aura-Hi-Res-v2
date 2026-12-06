package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import iad1tya.echo.music.utils.CompletedDataStore
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWND3A (owner 2026-12-06): «que se quede en caché a menos que algo cambie; se reemplaza pero solo lo que cambió». An online
 * playlist's whole list is kept on the phone (per account) and shown at once; only YouTube's first page is read, and the other pages
 * only when it no longer matches the kept one or the kept one is a day old. A repair pass that did not get every answer runs again on
 * the kept list (at most [OnlinePlaylistKept.MAX_REPAIR_ATTEMPTS] such passes until the next full reload); a song no longer marked
 * unavailable shows again; the memory copy is per account too, and forgetting the account removes every kept list — a pass still running
 * then keeps nothing (its account is no longer the signed-in one). The shown list still
 * goes through [OnlinePlaylistViewModel.playlistSongs] (liked first, row 972).
 */
class OnlinePlaylistKeptGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun header(count: String?) = PlaylistItem("PL1", "t", null, count, null, null, null, null)
    private fun song(id: String) = SongItem(id = id, title = id, artists = listOf(Artist("a", null)), thumbnail = "x")

    private val savedAt = 1_000_000_000L
    private val kept = OnlinePlaylistKept(
        OnlinePlaylistKept.VERSION, "PL1", header("3 songs"), listOf("a", "b"), false, listOf(song("a"), song("b"), song("c")), savedAt,
    )

    @Test
    fun `only the same first page, count and setting, under a day old, keep the saved list`() {
        val now = savedAt + 1
        assertTrue(kept.sameAs(header("3 songs"), listOf("a", "b"), false, now))
        assertFalse(kept.sameAs(header("4 songs"), listOf("a", "b"), false, now))
        assertFalse(kept.sameAs(header("3 songs"), listOf("b", "a"), false, now))
        assertFalse(kept.sameAs(header("3 songs"), listOf("a", "b"), true, now))
        assertTrue(kept.sameAs(header("3 songs"), listOf("a", "b"), false, savedAt + ArtistCompletedData.CHECK_EVERY_MS - 1))
        assertFalse("a day old: full reload", kept.sameAs(header("3 songs"), listOf("a", "b"), false, savedAt + ArtistCompletedData.CHECK_EVERY_MS))
        assertFalse("a clock gone back", kept.sameAs(header("3 songs"), listOf("a", "b"), false, savedAt - 1))
    }

    @Test
    fun `a kept list reads back whole, never for another list nor empty, and is named per account`() {
        val text = OnlinePlaylistKept.encode(kept)
        assertEquals(kept, OnlinePlaylistKept.decode("PL1", text))
        assertTrue(OnlinePlaylistKept.decode("PL1", OnlinePlaylistKept.encode(kept.copy(repairPending = true)))!!.repairPending)
        assertNull(OnlinePlaylistKept.decode("PL2", text))
        assertNull(OnlinePlaylistKept.decode("PL1", OnlinePlaylistKept.encode(kept.copy(songs = emptyList()))))
        assertNull(OnlinePlaylistKept.decode("PL1", text.dropLast(5)))
        assertNull(OnlinePlaylistKept.decode("PL1", OnlinePlaylistKept.encode(kept.copy(v = OnlinePlaylistKept.VERSION + 1))))
        assertNotEquals(OnlinePlaylistKept.nameOf("aa11", "LM"), OnlinePlaylistKept.nameOf("bb22", "LM"))
        assertNotEquals(OnlinePlaylistKept.nameOf(null, "LM"), OnlinePlaylistKept.nameOf("aa11", "LM"))
        assertTrue(OnlinePlaylistKept.nameOf("aa11", "LM").startsWith(OnlinePlaylistKept.PREFIX))
    }

    @Test
    fun `forgetting the account removes every kept list and nothing else`() {
        val dir = Files.createTempDirectory("kept").toFile()
        try {
            val store = CompletedDataStore(dir)
            assertTrue(store.write(OnlinePlaylistKept.nameOf("aa11", "LM"), "x"))
            assertTrue(store.write(OnlinePlaylistKept.nameOf(null, "PL1"), "y"))
            assertTrue(store.write("list~other", "z"))
            store.removeAll(OnlinePlaylistKept.PREFIX)
            assertNull(store.read(OnlinePlaylistKept.nameOf("aa11", "LM")))
            assertNull(store.read(OnlinePlaylistKept.nameOf(null, "PL1")))
            assertEquals("z", store.read("list~other"))
        } finally {
            dir.deleteRecursively()
        }
        val forget = main("App.kt").substringAfter("suspend fun forgetAccount(context: Context) {")
        val removal = forget.indexOf(".removeAll(iad1tya.echo.music.viewmodels.OnlinePlaylistKept.PREFIX)")
        assertTrue("before the session goes", removal in 0 until forget.indexOf("YouTube.cookie = null"))
        assertTrue("after the email (the account tag) is gone", forget.indexOf("settings.remove(AccountEmailKey)") in 0 until removal)
        assertTrue(forget.indexOf("Timber.d(\"forgetAccount: DataStore preferences cleared\")") in 0 until removal)
        assertTrue(forget.indexOf("iad1tya.echo.music.viewmodels.OnlinePlaylistViewModel.trimMemory()") in 0 until removal)
    }

    @Test
    fun `the view model shows the kept list, skips the other pages when unchanged and keeps only whole lists`() {
        val vm = main("viewmodels/OnlinePlaylistViewModel.kt")
        val fetch = vm.substringAfter("private fun fetchInitialPlaylistData()").substringBefore("private fun startProactiveBackgroundLoading()")
        assertTrue(vm.contains("OnlinePlaylistKept.nameOf(ImportFollowsAccounts.tagOf(context.dataStore.get(AccountEmailKey, \"\")), playlistId)"))
        assertTrue(fetch.contains("val name = currentKeptName()\n            keptName = name"))
        assertTrue(fetch.contains("val kept = if (completedCache[name] == null) readKept(hideVideos) else null"))
        assertTrue(fetch.contains("val cached = completedCache[name]"))
        assertFalse("the memory copy is per account", vm.contains("completedCache[playlistId]"))
        assertTrue(fetch.contains("if (kept != null && playlist.value == null) {"))
        assertTrue(fetch.contains("YouTube.playlist(playlistId)"))
        assertTrue(fetch.contains("val unchanged = kept?.takeIf { it.sameAs(playlistPage.playlist, pageIds, hideVideos, System.currentTimeMillis()) }"))
        assertTrue(fetch.contains("_rawSongs.value = unchanged?.songs ?: pageSongs"))
        // Unchanged: no continuation is read; the repair pass only reruns, on the kept list and keeping its age, when it was pending.
        val skip = fetch.substringAfter("if (unchanged != null) {").substringBefore("return@onSuccess")
        assertTrue(skip.contains("continuation = null") && skip.contains("reachedEnd = true"))
        assertTrue(skip.contains("if (unchanged.repairPending && unchanged.repairAttempts < OnlinePlaylistKept.MAX_REPAIR_ATTEMPTS) {\n                            keptTemplate = keptTemplate?.copy(savedAt = unchanged.savedAt, repairAttempts = unchanged.repairAttempts)\n                            launchPlaylistCompletion()"))
        assertFalse(skip.contains("startProactiveBackgroundLoading()"))
        assertTrue(fetch.indexOf("if (unchanged != null) {") < fetch.indexOf("startProactiveBackgroundLoading()"))
        // Written only for a list loaded to its end, off the main thread, never empty; leaving mid-repair writes nothing, and a pass
        // with a failed or timed-out lookup is kept as pending (and not as this session's final list).
        val completion = vm.substringAfter("private fun launchPlaylistCompletion()").substringBefore("private fun readKept(")
        assertTrue(completion.contains("viewModelScope.launch(Dispatchers.IO)"))
        assertTrue(completion.contains("if (snapshot.isEmpty()) return@launch"))
        assertTrue(completion.contains("} catch (e: CancellationException) {\n                throw e"))
        assertFalse(completion.contains("runCatching { PlaylistCompletion"))
        assertTrue(completion.contains("val answered = pass?.answered == true"))
        assertEquals(2, Regex("keep\\(repaired, answered\\)").findAll(completion).count())
        assertFalse(completion.contains("completedCache["))
        val keep = vm.substringAfter("private fun keep(songs: List<SongItem>, answered: Boolean) {").substringBefore("\n    }\n")
        assertTrue(keep.indexOf("if (name != currentKeptName()) return") in 0 until keep.indexOf("if (answered) completedCache[name] = songs"))
        assertTrue(keep.contains("val attempts = if (answered) 0 else template.repairAttempts + 1"))
        assertTrue(keep.contains("template.copy(songs = songs, repairPending = !answered, repairAttempts = attempts)"))
        assertTrue("signed out while writing", keep.contains("if (name != currentKeptName()) {\n                store.remove(name)\n                completedCache.remove(name)"))
        val pass = main("utils/PlaylistCompletion.kt")
        assertTrue(pass.contains("Repair(result, answered = repairs.all { it.second?.isSuccess == true })"))
        // Availability as the unavailable marks say now, not as when the list was kept.
        assertTrue(vm.contains("if (it.unavailable && !UnavailableSongs.isUnavailable(it.id)) it.copy(unavailable = false) else it"))
        // Row 972 / liked first: still applied to whatever list is shown.
        assertTrue(vm.contains(".sortedBy { if (it.id in liked) 0 else 1 }\n                .let { list -> iad1tya.echo.music.utils.VideosFirst.order(list) { it.isVideoSong } }"))
    }
}
