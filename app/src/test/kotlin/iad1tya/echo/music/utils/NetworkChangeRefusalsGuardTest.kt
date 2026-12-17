package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1541 — coordinator review of rows 1490/1491 (2026-12-16): googlevideo links name the IP that asked for them, so
 * after a Wi-Fi ↔ mobile or VPN switch every cached link is refused (403) for that reason alone, and each refusal used to mark
 * ANDROID_VR, then IOS, as refused for that song for 30 min. Pinned: a network change forgets the client refusals and the cached
 * links of the songs not loaded now, and a refused link asked on an earlier network marks no client. [NO VERIFICADO] on device.
 */
class NetworkChangeRefusalsGuardTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun read(path: String): String = File(repoRoot, path).readText()
    private val main = "app/src/main/kotlin/com/music/echo"

    @Test
    fun `a network change forgets every client refusal`() {
        val refusals = YTPlayerUtils.ClientRefusals
        val t0 = 90_000_000L
        refusals.note("netA", "ANDROID_VR", t0)
        refusals.note("netB", "IOS", t0)
        assertTrue(refusals.isRefused("netA", "ANDROID_VR", t0 + 1))
        refusals.clearAll()
        assertFalse(refusals.isRefused("netA", "ANDROID_VR", t0 + 1))
        assertFalse(refusals.isRefused("netB", "IOS", t0 + 1))
    }

    @Test
    fun `the service forgets the old network's refusals and links on every network change`() {
        val service = read("$main/playback/MusicService.kt")
        val collector = service.substringAfter("iad1tya.echo.music.utils.NetworkState.epoch.drop(1).collect {").substringBefore("\n            }")
        assertTrue(collector.contains("forgetLinksOfOldNetwork()"))
        val forget = service.substringAfter("private fun forgetLinksOfOldNetwork() {").substringBefore("\n    }\n")
        assertTrue(forget.contains("iad1tya.echo.music.utils.YTPlayerUtils.ClientRefusals.clearAll()"))
        assertTrue("the loaded song keeps its entry (container lock)", forget.contains("songUrlCache.keys.removeAll { it != keep && it != \"yt-video-\$keep\" }"))
        for (polling in listOf("delay(", "while (", "launch")) assertFalse("event-driven: $polling", forget.contains(polling))
    }

    @Test
    fun `a refused link asked on an earlier network marks no client`() {
        val utils = read("$main/utils/YTPlayerUtils.kt")
        assertTrue(utils.contains("val networkEpoch = NetworkState.epoch.value // row 1541"))
        assertTrue(utils.contains("return result.map { it.copy(networkSaver = saverAudio, networkEpoch = networkEpoch) }"))

        val service = read("$main/playback/MusicService.kt")
        val policy = service.substringAfter("StreamLoadErrorPolicy { key ->").substringBefore("\n            },\n")
        val gate = policy.indexOf("songUrlCache[key]?.networkEpoch == iad1tya.echo.music.utils.NetworkState.epoch.value")
        assertTrue(gate in 0 until policy.indexOf("ClientRefusals.note(key, refusedClient)"))
        val branch = service.substringAfter("PlaybackErrorClassifier.isExpiredUrlError(error) -> {").substringBefore("handleExpiredUrlError(mediaId)")
        val epochGate = branch.indexOf("?.takeIf { it.networkEpoch == iad1tya.echo.music.utils.NetworkState.epoch.value }")
        assertTrue(epochGate in 0 until branch.indexOf("ClientRefusals.note(mediaId, it)"))

        // Every fresh link written to the cache carries its network; a link restored from disk has none (marks nothing).
        val resolution = read("$main/playback/StreamResolution.kt")
        assertEquals(2, Regex("""networkEpoch = (playback|nonNullPlayback)\.networkEpoch""").findAll(resolution).count())
        assertTrue(service.contains("networkEpoch = data.networkEpoch,"))
        assertTrue(resolution.contains("songUrlCache.putIfAbsent(k, CachedStream(u, e, delivered = q, requested = rq))"))
    }
}
