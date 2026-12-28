package iad1tya.echo.music.cloud

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2331 (owner 2026-12-28): the cloud and the phone are never completed with streaming; the whole album or artist is one tap away. */
class OwnFilesOnlyGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `an own album shows no streaming and offers the whole one`() {
        val own = main("viewmodels/AlbumViewModel.kt").substringAfter("if (album?.album?.isLocal == true) {").substringBefore("return@launch")
        assertTrue(own.contains("fullAlbumId.value = CloudStreamingLink.albumId(album.album.title, album.artists.map { it.name })"))
        assertFalse(own.contains("Shelves"))
        val screen = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue(screen.contains("withOnline = !album.album.isLocal &&"))
        assertTrue(screen.contains("navController.navigateOnce(\"album/\$full\")"))
        assertTrue(main("ui/tv/TvCollectionScreens.kt").contains("navController.navigateOnce(\"album/\$full\")"))
    }

    @Test
    fun `an own artist lists only the user's files and offers the whole one`() {
        val vm = main("viewmodels/ArtistViewModel.kt")
        val songs = vm.substringAfter("val allLibrarySongs = ").substringBefore(".stateIn(")
        assertTrue(songs.contains("isLocalArtistId(artistId)) songs.filter { it.song.isLocal } else songs"))
        assertTrue(main("viewmodels/LibraryViewModels.kt").contains("isLocalArtistId(artistId)) all.filter { it.song.isLocal } else all"))
        for (path in listOf("ui/newui/AuraArtistScreen.kt", "ui/tv/TvArtistScreen.kt")) {
            assertTrue(path, main(path).contains("navController.navigateOnce(\"artist/\$full\")"))
        }
        assertTrue(main("ui/tv/TvArtistScreen.kt").contains("if (ownFiles) {"))
        // Its menu plays the same songs, and «Ver todo» lists every album.
        assertEquals(3, main("ui/menu/ArtistMenu.kt").split(".filter { it.song.isLocal || !isLocalArtistId(artist.id) }").size)
        assertTrue(main("viewmodels/ArtistAlbumsViewModel.kt").contains("artistAlbumsPreview(artistId, Int.MAX_VALUE)"))
    }

    @Test
    fun `the cloud opens its own artist and suggests no streaming`() {
        val cloud = main("ui/newui/AuraCloudLibraryScreen.kt")
        assertFalse(cloud.contains("rememberOpenArtist("))
        assertTrue(cloud.contains("withOnline = false,\n            ofCloud = true,"))
    }

    @Test
    fun `a queue of own files goes on with own files before YouTube Music`() {
        val engine = main("playback/RadioContinuationEngine.kt")
        val library = engine.substringAfter("suspend fun tryOwnLibrary()").substringBefore("}.getOrElse")
        assertTrue(library.contains(".all { it.id.isLocalMediaId() }"))
        assertTrue("through the gate", library.contains(".any { appendSeed(it, fill = false) }"))
        val wait = library.indexOf("if (!landed && own.isNotEmpty() && onlyReserve()) throw")
        assertTrue("row 2071: nothing is loosened with songs still ahead", wait in 0 until library.indexOf("relaxLevel = level"))
        assertTrue("the files refused before do not stop an early batch", library.contains("val skipped = if (onlyReserve()) refused else emptySet()"))
        val files = main("playback/OwnFileSeeds.kt")
        assertTrue("no phone video", files.contains("read.filter { !it.song.isVideo }"))
        assertTrue("reads on until enough can play", files.contains("if (size >= OWN_LIBRARY_SAMPLE) break"))
        assertTrue("also once streaming fed the queue", engine.contains("var appended = exactStyle.fallbackLanded && !artistLockExhausted && tryOwnLibrary()"))
        val singer = engine.substringAfter("suspend fun tryOwnFileSinger(").substringBefore("}.getOrElse")
        assertTrue(singer.indexOf("tryOwnLibrary()") in singer.indexOf("var landed = land(own)")..singer.indexOf("ownFileSingerSongs("))
        assertEquals(3, engine.split("tryOwnLibrary()) return@runCatching true").size)
    }
}
