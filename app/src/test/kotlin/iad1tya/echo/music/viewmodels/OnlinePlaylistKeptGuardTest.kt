package iad1tya.echo.music.viewmodels

import com.music.innertube.models.Artist
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWND3A (owner 2026-12-06): «que se quede en caché a menos que algo cambie; se reemplaza pero solo lo que cambió». An online
 * playlist's whole list is kept on the phone and shown at once; only YouTube's first page is read, and the other pages only when it
 * no longer matches the kept one. The shown list still goes through [OnlinePlaylistViewModel.playlistSongs] (liked first, row 972).
 */
class OnlinePlaylistKeptGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun header(count: String?) = PlaylistItem("PL1", "t", null, count, null, null, null, null)
    private fun song(id: String) = SongItem(id = id, title = id, artists = listOf(Artist("a", null)), thumbnail = "x")

    private val kept = OnlinePlaylistKept(OnlinePlaylistKept.VERSION, "PL1", header("3 songs"), listOf("a", "b"), false, listOf(song("a"), song("b"), song("c")))

    @Test
    fun `only the same first page, count and setting keep the saved list`() {
        assertTrue(kept.sameAs(header("3 songs"), listOf("a", "b"), false))
        assertFalse(kept.sameAs(header("4 songs"), listOf("a", "b"), false))
        assertFalse(kept.sameAs(header("3 songs"), listOf("b", "a"), false))
        assertFalse(kept.sameAs(header("3 songs"), listOf("a", "b"), true))
    }

    @Test
    fun `a kept list reads back whole, never for another list nor empty`() {
        val text = OnlinePlaylistKept.encode(kept)
        assertEquals(kept, OnlinePlaylistKept.decode("PL1", text))
        assertNull(OnlinePlaylistKept.decode("PL2", text))
        assertNull(OnlinePlaylistKept.decode("PL1", OnlinePlaylistKept.encode(kept.copy(songs = emptyList()))))
        assertNull(OnlinePlaylistKept.decode("PL1", text.dropLast(5)))
        assertNull(OnlinePlaylistKept.decode("PL1", OnlinePlaylistKept.encode(kept.copy(v = OnlinePlaylistKept.VERSION + 1))))
    }

    @Test
    fun `the view model shows the kept list, skips the other pages when unchanged and keeps only whole lists`() {
        val vm = main("viewmodels/OnlinePlaylistViewModel.kt")
        val fetch = vm.substringAfter("private fun fetchInitialPlaylistData()").substringBefore("private fun startProactiveBackgroundLoading()")
        assertTrue(fetch.contains("val kept = if (completedCache[playlistId] == null) readKept(hideVideos) else null"))
        assertTrue(fetch.contains("if (kept != null && playlist.value == null) {"))
        assertTrue(fetch.contains("YouTube.playlist(playlistId)"))
        assertTrue(fetch.contains("val unchanged = kept?.takeIf { it.sameAs(playlistPage.playlist, pageIds, hideVideos) }"))
        assertTrue(fetch.contains("_rawSongs.value = unchanged?.songs ?: pageSongs"))
        // Unchanged: no continuation is read and no repair pass runs.
        val skip = fetch.substringAfter("if (unchanged != null) {").substringBefore("return@onSuccess")
        assertTrue(skip.contains("continuation = null") && skip.contains("reachedEnd = true"))
        assertTrue(fetch.indexOf("if (unchanged != null) {") < fetch.indexOf("startProactiveBackgroundLoading()"))
        // Written only for a list loaded to its end, off the main thread (inside the repair pass), never an empty one.
        val completion = vm.substringAfter("private fun launchPlaylistCompletion()").substringBefore("private fun readKept(")
        assertTrue(completion.contains("viewModelScope.launch(Dispatchers.IO)"))
        assertTrue(completion.contains("if (snapshot.isEmpty()) return@launch"))
        assertEquals(2, Regex("keep\\(repaired\\)").findAll(completion).count())
        assertTrue(completion.contains("if (reachedEnd) {\n                    completedCache[playlistId] = repaired\n                    keep(repaired)"))
        // The store the app already uses for whole lists (size-capped, checksummed, no backup).
        assertTrue(vm.contains("CompletedDataStore.shared(context.noBackupFilesDir).read(OnlinePlaylistKept.nameOf(playlistId))"))
        // Row 972 / liked first: still applied to whatever list is shown.
        assertTrue(vm.contains(".sortedBy { if (it.id in liked) 0 else 1 }\n                .let { list -> iad1tya.echo.music.utils.VideosFirst.order(list) { it.isVideoSong } }"))
    }
}
