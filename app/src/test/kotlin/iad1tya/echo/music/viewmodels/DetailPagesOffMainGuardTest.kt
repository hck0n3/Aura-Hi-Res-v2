package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1070 (owner, beta8: entering albums, playlists and artists «le cuesta cargar»). InnerTube never changes dispatcher, so a
 * YouTube read called from a view model's main-thread coroutine decodes its whole browse answer on the main thread while the page
 * fades in. The album and artist reads run on IO, and the own-list and YouTube-list song pipelines (sort, liked pin, videos first)
 * on Default.
 */
class DetailPagesOffMainGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the album and artist pages read YouTube off the main thread`() {
        val album = main("viewmodels/AlbumViewModel.kt")
        assertTrue(album.contains("withContext(Dispatchers.IO) { YouTube.album(albumId, withSongs = !hasSongs) }\n                .onSuccess {"))
        assertFalse(album.contains("YouTube\n                .album(albumId, withSongs = !hasSongs)"))
        val artist = main("viewmodels/ArtistViewModel.kt")
        assertTrue(
            artist.contains(
                "withContext(Dispatchers.IO) { (kept?.let { Result.success(it) } ?: YouTube.artist(effectiveArtistId)) }\n                .onSuccess { page ->",
            ),
        )
    }

    @Test
    fun `the list pages order their songs off the main thread`() {
        val local = main("viewmodels/LocalPlaylistViewModel.kt").substringAfter("val playlistSongs: StateFlow<List<PlaylistSong>> =")
            .substringBefore("private val _relatedItems")
        assertTrue(local.contains("}.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())"))
        val online = main("viewmodels/OnlinePlaylistViewModel.kt").substringAfter("val playlistSongs: StateFlow<List<SongItem>> =")
            .substringBefore("val relatedItems")
        assertTrue(online.contains("}.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())"))
    }
}
