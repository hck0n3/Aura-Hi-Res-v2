package iad1tya.echo.music.cloud

import iad1tya.echo.music.playback.HeadPrefetchPlanning
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2334: a cloud song starts sooner, with what streaming songs and Aura PC already had. Nothing here touches the sound. */
class CloudFastStartTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    @Test
    fun `the folder all the songs share is reached, or an album's own`() {
        val paths = listOf("Musica/Ana/Uno/1.flac", "Musica/Ana/Dos/2.flac", "Musica/Luis/Tres/3.flac")
        assertEquals(listOf("Musica"), CloudStreams.foldersToWarm(paths, each = false))
        assertEquals(listOf("Musica/Ana"), CloudStreams.foldersToWarm(paths.take(2), each = false))
        assertEquals(listOf("Musica/Ana/Uno"), CloudStreams.foldersToWarm(paths.take(1), each = false))
        assertEquals("nothing for songs in the root", emptyList<String>(), CloudStreams.foldersToWarm(paths + "suelta.mp3", each = false))
        assertEquals(emptyList<String>(), CloudStreams.foldersToWarm(emptyList(), each = false))
        assertEquals(listOf("Musica/Ana/Uno", "Musica/Ana/Dos", "Musica/Luis/Tres"), CloudStreams.foldersToWarm(paths + "x/4.mp3", each = true))
    }

    @Test
    fun `the daemon waits for the next song with the folders it knows`() {
        assertEquals(5 * 60_000L, RcloneDaemon.IDLE_STOP_MS)
        val album = main("viewmodels/AlbumViewModel.kt")
        assertTrue("an album of the cloud, not offline", album.contains("context.dataStore.data.first()[OfflineModeKey] != true && context.isInternetConnected()"))
        assertTrue(album.contains("CloudStreams.prewarm(context, cloudIds)"))
    }

    @Test
    fun `the start of the next cloud song waits in the player's cache, with its length`() {
        val head = main("playback/CloudHeadPrefetch.kt")
        assertTrue("never over what the player cached", head.contains("playerCache.getCachedSpans(id).isNotEmpty() || !stillAhead(id) || !rangeFree(id, 0L, bytes)"))
        assertTrue("never a whole song", head.contains("head.total <= bytes"))
        assertTrue("media3 knows how long it is", head.contains("ContentMetadataMutations.setContentLength(ContentMetadataMutations(), head.total)"))
        assertTrue("the loopback address is not kept", head.contains("commit(id.toUri(), id, 0L, head.data, false)"))
        val heads = main("playback/MusicService.kt").substringAfter("private suspend fun prefetchUpcomingHeads(").substringBefore("\n    }\n")
        assertTrue("under the same gates", heads.indexOf("if (!allowed) return") in 0 until heads.indexOf("prefetchCloudHead("))
        assertTrue("the song playing goes first", main("cloud/CloudPlayback.kt").substringAfter("suspend fun head(").contains("CloudStreams.awaitPlayerOpened()"))
    }

    @Test
    fun `a cloud head alone is not a cached song`() {
        val most = HeadPrefetchPlanning.CLOUD_HEAD_BYTES
        assertTrue(HeadPrefetchPlanning.headOnly(marked = true, contentLengthKnown = false, most = most) { most })
        assertFalse(HeadPrefetchPlanning.headOnly(marked = true, contentLengthKnown = false, most = most) { most + 1 })
        assertTrue(main("viewmodels/CachePlaylistViewModel.kt").contains("contentLengthKnown = length > 0 && (!cloud || playerCache.isCached(key, 0, length))"))
    }

    @Test
    fun `only the player asks twice`() {
        assertTrue(main("cloud/CloudPlayback.kt").contains("if (forPlayer) CloudHedgedCalls(CloudLoopbackHttp.client) else CloudLoopbackHttp.client"))
    }
}
