package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1544 — fresh-eyes review of rows 1540-1543 (2026-12-16). Pinned:
 *  1. a last resort's /player answer never becomes the song's verdict (a content verdict hides the song for good) and never
 *     counts as a session rejection;
 *  2. a last resort that was asked and gave no playable link, or was skipped for a lasting reason, is noted for that song, so
 *     the all-refused guard keeps a dead song's next taps cheap;
 *  3. private uploads get no last-resort slot;
 *  4. refusals and the web-token rest are learnt only on the network the resolve started on, and a speculative link asked on a
 *     network that is gone is not cached;
 *  5. the cached links are forgotten only on a real change of default network, not on the first callback.
 * [NO VERIFICADO] on device.
 */
class LastResortVerdictGuardTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun read(path: String): String = File(repoRoot, path).readText()
    private val main = "app/src/main/kotlin/com/music/echo"
    private fun resolve() = read("$main/utils/YTPlayerUtils.kt").substringAfter("private suspend fun resolvePlaybackData(")
        .substringBefore("\n    }.onFailure")

    @Test
    fun `a last resort never decides the song's verdict nor counts against the session`() {
        val r = resolve()
        assertTrue(r.contains("if (!lastResortSlot) simpMusicPlayerResponse = streamPlayerResponse"))
        val notOk = r.substringAfter("if (lastResortSlot) {\n                    if (streamPlayerResponse != null) noteRefusal(client.clientName)\n                } else {")
            .substringBefore("Timber.tag(logTag).d(\"Player response status not OK: \$status")
        assertTrue("verdict only in the SimpMusic branch", notOk.contains("onlyContentRefusals = (onlyContentRefusals ?: true) && contentVerdict"))
        assertTrue(notOk.contains("identityRejections.recordRejection(videoId)"))
        assertTrue(notOk.contains("streamPlayerResponse?.playabilityStatus?.reason?.let { lastPlayabilityReason = it }"))
        val swap = r.indexOf("streamPlayerResponse = simpMusicPlayerResponse")
        assertTrue("swapped before the dead ends read it", swap in 0 until r.indexOf("if (streamPlayerResponse == null) {"))
        assertTrue(r.contains("if (lastSlotWasLastResort &&"))
    }

    @Test
    fun `a last resort that gives nothing playable is noted for the song`() {
        val r = resolve()
        assertTrue(r.contains("if (lastResortSlot) noteRefusal(resolvedClientName) // row 1544"))
        assertTrue(r.contains("noteRefusal(currentClient.clientName) // row 1544"))
        assertFalse("row 1545: a transient skip is not a 30-min refusal", r.contains("if (skipWhy == \"no_visitor\" || skipWhy == \"no_session\") noteRefusal(client.clientName)"))
        assertTrue(r.contains("noteRefusal(client.clientName) // row 1544"))
        val note = r.substringAfter("fun noteRefusal(clientName: String) {").substringBefore("\n        }\n")
        assertTrue("never for video", note.contains("if (preferVideo) return"))
        assertTrue("only on this resolve's network", note.contains("if (NetworkState.epoch.value != resolveNetworkEpoch) {"))
        assertTrue(note.contains("ClientRefusals.note(videoId, clientName)"))
        assertFalse("every refusal goes through it", r.contains("else if (!preferVideo) ClientRefusals.note(videoId, currentClient.clientName)"))
    }

    @Test
    fun `private uploads get no last resort`() {
        assertTrue(resolve().contains("val fallbackClients = if (preferVideo || isPrivateTrack) STREAM_FALLBACK_CLIENTS else"))
    }

    @Test
    fun `a link of a network that is gone is not cached by the preload nor the refresh-ahead`() {
        val service = read("$main/playback/MusicService.kt")
        assertTrue(service.contains("playbackData.getOrNull()?.takeIf { it.networkEpoch == null || it.networkEpoch == iad1tya.echo.music.utils.NetworkState.epoch.value }?.let { data ->"))
        val resolution = read("$main/playback/StreamResolution.kt")
        val refresh = resolution.indexOf("Refresh-ahead discarded: network changed")
        assertTrue(refresh in 0 until resolution.indexOf("networkEpoch = playback.networkEpoch,"))
    }

    @Test
    fun `cached links are forgotten only on a real change of default network`() {
        val service = read("$main/playback/MusicService.kt")
        val collector = service.substringBefore("iad1tya.echo.music.utils.NetworkState.epoch.drop(1).collect {").takeLast(300)
        assertTrue("the starting network is read first", collector.contains("linksNetwork = runCatching { connectivityManager.activeNetwork }.getOrNull()"))
        val forget = service.substringAfter("private fun forgetLinksOfOldNetwork() {").substringBefore("\n    }\n")
        val same = forget.indexOf("if (prevNetwork == null || prevNetwork == now) return")
        assertTrue(same in 0 until forget.indexOf("ClientRefusals.clearAll()"))
        assertTrue(same < forget.indexOf("songUrlCache.keys.removeAll"))
    }
}
