package iad1tya.echo.music.cloud

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-24: «cuando pongo algo de la nube personal siento que le cuesta bastante en empezar a reproducir» and «desde
 * que le dé reproducir tiene que leer la portada de lo que tenga si no la ha cargado; y si no buscarla en la carpeta, y si no
 * identificar de qué álbum es y, si no, la portada del artista desde YouTube».
 */
class CloudPlayStartTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `a tapped cloud song starts sooner`() {
        val streams = main("cloud/CloudStreams.kt")
        assertTrue("no wait behind the import's index write", streams.contains("CloudLibraryStore.current(context).files.firstOrNull { it.id == songId }"))
        assertTrue(main("cloud/CloudLibraryStore.kt").contains("suspend fun current(context: Context): CloudLibraryState = cached ?: read(context)"))
        val page = main("viewmodels/CloudLibraryViewModel.kt")
        assertTrue("the cloud gets ready while its page shows", page.contains("CloudStreams.prewarm(context)"))
        assertTrue("not offline", page.contains("!context.dataStore.data.first()[OfflineModeKey].let { it == true } && context.isInternetConnected()"))
        assertTrue("where the time goes", main("cloud/CloudPlayLog.kt").contains("\"CLOUD_RESOLVE ms=%d\"") && main("cloud/CloudPlayLog.kt").contains("\"CLOUD_OPEN_OK ms=%d\""))
        assertFalse(main("cloud/CloudPlayback.kt").contains("Timber"))
    }

    @Test
    fun `the song played gets its cover now`() {
        assertTrue("the player's open reports the song", main("cloud/CloudPlayback.kt").contains("dataSpec.key?.let(CloudNowPlaying::opened)"))
        val indexer = main("cloud/CloudLibraryIndexer.kt")
        assertTrue(indexer.contains("appScope.launch { CloudNowPlaying.opened.collect { onPlayed(it) } }"))
        assertTrue("an index running reads it in its next batch", indexer.contains("if (!mutex.tryLock()) {\n            playedFirst += songId"))
        assertTrue(indexer.contains("val batch = first + due"))
        assertTrue("its own cover, then its folder's", indexer.contains("readOne(record, serve, folderArt, java.util.concurrent.ConcurrentHashMap())"))
        assertTrue("its folder listed, that one only", indexer.contains("maxDepth = 0,"))
        assertTrue("then the internet, YouTube Music included, on Wi-Fi", indexer.contains(
            "if (!isMetered() && CloudIndexPolicy.needsWebLook(now, known)) {\n            lookOnline(listOf(now), known, limit = 1, ytmLimit = 1,"))
        assertTrue("the player first", indexer.substringAfter("private suspend fun lookNow").substringBefore("readOne(").contains("CloudStreams.awaitPlayerOpened()"))
        val player = main("playback/PlayerConnection.kt")
        assertTrue("shown on the player as it arrives", player.contains("mediaMetadata.value = meta.copy(thumbnailUrl = cover)"))
        assertTrue("cloud songs only", player.contains("iad1tya.echo.music.cloud.CloudSongIds.isCloud(meta.id)"))
    }
}
