package iad1tya.echo.music.ui.newui

import com.music.innertube.models.Artist
import com.music.innertube.models.SongItem
import iad1tya.echo.music.extensions.move
import iad1tya.echo.music.ui.screens.artist.ArtistLists
import iad1tya.echo.music.utils.VideosFirst
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row ROWN4B (owner 2026-12-06): «En las listas de reproducción cuando hay videos y canciones mezcladas me gustaría que se viera
 * así como la otra captura que se distinguen los vídeos por su estilo de miniatura más grande y las canciones por su estilo de
 * miniaturas más pequeños y que siempre los vídeos en la lista los ordene arriba y las canciones abajo para que no se vea en
 * desorden». The rows keep row 957's shapes (AppleVideoListRowsGuardTest); a mixed playlist lists — and plays — its videos
 * first, each group in its own order, and a drag in an own list moves the stored order exactly as the row moved.
 */
class MixedListVideosFirstGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private data class Row(val id: String, val video: Boolean, val position: Int)

    @Test
    fun `videos first, each group in the order it had, and an unmixed list is left as it is`() {
        val list = listOf("s1", "v1", "s2", "v2", "v3", "s3")
        assertEquals(listOf("v1", "v2", "v3", "s1", "s2", "s3"), VideosFirst.order(list) { it.startsWith("v") })
        val songs = listOf("s1", "s2")
        assertSame(songs, VideosFirst.order(songs) { it.startsWith("v") })
        val videos = listOf("v2", "v1")
        assertSame(videos, VideosFirst.order(videos) { it.startsWith("v") })
        assertEquals(emptyList<String>(), VideosFirst.order(emptyList<String>()) { true })
    }

    @Test
    fun `a drag inside a group moves the stored order exactly as the row moved`() {
        // Stored (custom) order: V S V S S V S. Shown: the videos first.
        val stored = listOf(true, false, true, false, false, true, false).mapIndexed { i, v -> Row((if (v) "v" else "s") + i, v, i) }
        val shown = VideosFirst.order(stored) { it.video }
        // Already in stored order (no videos first): the shown index IS the stored one, as before this change.
        stored.indices.forEach { assertEquals(it, VideosFirst.storedIndex(stored, it) { r -> r.position }) }
        // A row the list no longer has (it changed mid-drag) is no index: the screen then commits nothing.
        assertEquals(-1, VideosFirst.storedIndex(shown, shown.size) { it.position })
        for (from in shown.indices) for (to in shown.indices) {
            if (shown[from].video != shown[to].video) continue
            // What the screen shows after the drag…
            val dragged = shown.toMutableList().move(from, to).map { it.id }
            // …and what DatabaseDao.move does with the stored indices (the same «remove at, insert at» on positions).
            val storedFrom = VideosFirst.storedIndex(shown, from) { it.position }
            val storedTo = VideosFirst.storedIndex(shown, to) { it.position }
            val newStored = stored.toMutableList().move(storedFrom, storedTo)
            assertEquals("$from → $to", dragged, VideosFirst.order(newStored) { it.video }.map { it.id })
            // The songs keep their order among themselves when a video moves, and the other way round.
            val group = shown[from].video
            assertEquals(stored.filter { it.video != group }, newStored.filter { it.video != group })
        }
    }

    @Test
    fun `a later page's videos go above the songs without changing which song each row key shows`() {
        // A YouTube playlist arrives page by page; each page's videos are placed above the songs already shown.
        val page1 = listOf("s1", "v1", "s2", "s1", "v2")
        val page2 = listOf("v3", "s3", "s1", "v1")
        fun keyed(items: List<String>): Map<String, String> {
            val shown = VideosFirst.order(items) { it.startsWith("v") }
            val keys = VideosFirst.rowKeys(shown) { it }
            assertEquals("unique keys", keys.size, keys.toSet().size)
            return keys.zip(shown).toMap()
        }
        val before = keyed(page1)
        val after = keyed(page1 + page2)
        // Every row already on screen keeps its key and its song (the list then keeps it in place, and the TV its focus).
        before.forEach { (key, id) -> assertEquals(key, id, after[key]) }
        // The source of the rows: the phone and the TV key them by the song, never by the place in the list.
        val phone = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(phone.contains("val rowKeys = remember(songs) { iad1tya.echo.music.utils.VideosFirst.rowKeys(songs) { it.id } }"))
        assertTrue(phone.contains("key = { _, entry -> \"aura_op_song_\${rowKeys[entry.first]}\" },"))
        val tv = main("ui/tv/TvCollectionScreens.kt")
        assertTrue(tv.contains("val rowKeys = remember(allSongs) { iad1tya.echo.music.utils.VideosFirst.rowKeys(allSongs) { it.id } }"))
        assertTrue(tv.contains("itemsIndexed(allSongs, key = { index, _ -> rowKeys[index] }) { index, song ->"))
    }

    @Test
    fun `a playlist of another platform lists its videos first, an album keeps its track order`() {
        fun song(id: String, video: Boolean) = SongItem(
            id = id, title = id, artists = listOf(Artist("A", "a")), thumbnail = "t",
            musicVideoType = if (video) "MUSIC_VIDEO_TYPE_OMV" else "MUSIC_VIDEO_TYPE_ATV",
        )
        val items = listOf(song("s1", false), song("v1", true), song("s2", false))
        for (kind in listOf(ArtistLists.Kind.SPOTIFY_PLAYLIST, ArtistLists.Kind.APPLE_PLAYLIST, null)) {
            assertEquals("$kind", listOf("v1", "s1", "s2"), auraExternalListVideosFirst(kind, items).map { it.id })
        }
        for (kind in listOf(ArtistLists.Kind.APPLE_RELEASE, ArtistLists.Kind.SPOTIFY_RELEASE)) {
            assertSame("$kind", items, auraExternalListVideosFirst(kind, items))
        }
    }

    @Test
    fun `the playlists order their rows and their queue the same way, and the collections are not touched`() {
        // YouTube playlist (phone and TV): in the view model, after the liked songs pin, so rows, Play, Shuffle and the
        // tapped index agree, and every later page is placed the same way.
        val online = main("viewmodels/OnlinePlaylistViewModel.kt").substringAfter("val playlistSongs: StateFlow<List<SongItem>> =")
            .substringBefore("val relatedItems")
        assertTrue(online.contains(".sortedBy { if (it.id in liked) 0 else 1 }\n                .let { list -> iad1tya.echo.music.utils.VideosFirst.order(list) { it.isVideoSong } }"))
        // Own lists (phone and TV): after the chosen sort and the liked pin, in every sort.
        val local = main("viewmodels/LocalPlaylistViewModel.kt").substringAfter("val playlistSongs: StateFlow<List<PlaylistSong>> =")
            .substringBefore("private val _relatedItems")
        assertTrue(local.contains("else list.sortedBy { if (it.song.song.liked) 0 else 1 }"))
        assertTrue(local.contains(".let { list -> iad1tya.echo.music.utils.VideosFirst.order(list) { it.song.song.isVideo } }"))
        // The own list's drag: a row stays in its group, and the move is committed in the stored order (and so to YouTube).
        val screen = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(screen.contains("mutableSongs[safeFrom].song.song.isVideo == mutableSongs[safeTo].song.song.isVideo"))
        assertTrue(screen.contains("val from = iad1tya.echo.music.utils.VideosFirst.storedIndex(songs, shownFrom) { it.map.position }"))
        assertTrue(screen.contains("val to = iad1tya.echo.music.utils.VideosFirst.storedIndex(songs, shownTo) { it.map.position }"))
        assertTrue(screen.contains("if (from < 0 || to < 0) {"))
        assertTrue(screen.contains("move(viewModel.playlistId, from, to)"))
        assertTrue(screen.contains("startIndex = songs.indexOfFirst { it.map.id == song.map.id },"))
        // Another platform's playlist: the Aura page and the TV one.
        assertTrue(main("ui/newui/AuraExternalListScreen.kt").contains(".let { auraExternalListVideosFirst(viewModel.listKind, it) }"))
        assertTrue(main("ui/tv/TvArtistItemsScreen.kt").contains(".let { if (viewModel.isSongPlaylist) auraExternalListVideosFirst(viewModel.listKind, it) else it }"))
        // Me gusta, Descargado, Mi top, En caché, Historial: their order means date or plays.
        assertFalse(main("ui/newui/AuraCollectionScreens.kt").contains("VideosFirst"))
    }
}
