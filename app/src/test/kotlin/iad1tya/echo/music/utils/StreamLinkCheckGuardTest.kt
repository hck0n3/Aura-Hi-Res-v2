package iad1tya.echo.music.utils

import com.music.innertube.models.YouTubeClient
import com.music.innertube.pages.StreamFetchUserAgent
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1491 — owner 2026-12-16 (2.0.76-beta2): «hay cosas que ahora no me reproduce… investiga cómo lo hace YouTube
 * Music», then «la mejor solución a toda costa». His log: for M0JFu58_G4I and npskyndTMVc every resolve passed its check
 * (`ok=true`) and every byte fetch got 403 — `c=VISIONOS` links fetched with the Safari agent of Aura's unused VISIONOS 0.1
 * client, `c=ANDROID_VR` links refused past their first bytes. Three things pinned here:
 *  1. a googlevideo link is fetched (and checked) with the agent of the client that minted it; an extractor VISIONOS link gets
 *     the extractor's own agent, or none of Aura's;
 *  2. the link check is one ranged GET past the first MiB that must bring media bytes, not a HEAD;
 *  3. the last client (IOS) is checked too, and a link YouTube refused is never returned and marks its source.
 * [NO VERIFICADO] on device.
 */
class StreamLinkCheckGuardTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun read(path: String): String = File(repoRoot, path).readText()
    private fun utils() = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")

    @Test
    fun `the fetch agent follows the client that minted the link`() {
        assertEquals(YouTubeClient.IOS.userAgent, StreamFetchUserAgent.forAudio("IOS", "21.03.3"))
        assertEquals(YouTubeClient.ANDROID_VR_NO_AUTH.userAgent, StreamFetchUserAgent.forAudio("ANDROID_VR", "1.65.10"))
        assertEquals(YouTubeClient.USER_AGENT_WEB, StreamFetchUserAgent.forAudio("WEB_REMIX", null))
        assertEquals("unknown c= keeps the old default", YouTubeClient.ANDROID_VR_NO_AUTH.userAgent, StreamFetchUserAgent.forAudio("", null))
        // A VISIONOS link no extractor minted (unknown or missing cver): no agent forced, as SimpMusic's player does.
        assertNull(StreamFetchUserAgent.forAudio("VISIONOS", "0.0.1-none"))
        assertNull(StreamFetchUserAgent.forAudio("VISIONOS", null))
        // Never the Safari agent of Aura's own VISIONOS 0.1 client for an extractor link.
        assertFalse(StreamFetchUserAgent.forAudio("VISIONOS", "0.1") == YouTubeClient.VISIONOS.userAgent)
        // PipePipe (pinned 78e6f0d162, VISIONOS_CLIENT_VERSION still 1.02) mints VISIONOS 1.02 links and asks /player as com.google.visionos.youtube/1.02(…).
        val pipePipe = StreamFetchUserAgent.forAudio("VISIONOS", "1.02")
        assertTrue("the extractor's own agent: $pipePipe", pipePipe?.startsWith("com.google.visionos.youtube/1.02(") == true)
    }

    @Test
    fun `every place that picks an agent by c= uses the extractor's for VISIONOS`() {
        val main = "app/src/main/kotlin/com/music/echo"
        val service = read("$main/playback/MusicService.kt")
        assertTrue(service.contains("val agent = com.music.innertube.pages.StreamFetchUserAgent.forAudio(c, req.url.queryParameter(\"cver\"))"))
        assertTrue(service.contains("c.startsWith(\"VISIONOS\", true) -> com.music.innertube.pages.StreamFetchUserAgent.visionOs(req.url.queryParameter(\"cver\"))"))
        assertTrue(read("$main/utils/RingtoneHelper.kt")
            .contains("c.startsWith(\"VISIONOS\", true) -> com.music.innertube.pages.StreamFetchUserAgent.visionOs(url.queryParameter(\"cver\"))"))
        for (f in listOf("$main/ui/screens/playlist/SongPreviewController.kt", "$main/ui/player/CanvasArtworkPlayer.kt")) {
            val src = read(f)
            assertTrue(f, src.contains("com.music.innertube.pages.StreamFetchUserAgent.visionOs(request.url.queryParameter(\"cver\"))"))
            assertTrue("no agent forced when unknown: $f", src.contains("if (userAgent != null) builder.header(\"User-Agent\", userAgent)"))
        }
        val offenders = File(repoRoot, main).walkTopDown().filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("YouTubeClient.VISIONOS.userAgent") }.map { it.name }.toList()
        assertTrue("the Safari VISIONOS 0.1 agent is never sent for a link: $offenders", offenders.isEmpty())
    }

    @Test
    fun `the link check asks past the first MiB for a short range of media`() {
        val probe = YTPlayerUtils.LinkProbe
        assertEquals(probe.OFFSET until probe.OFFSET + probe.BYTES, probe.range(4_000_000L))
        assertEquals("a short file from its start", 0L until probe.BYTES, probe.range(600_000L))
        assertEquals("no clen: its start", 0L until probe.BYTES, probe.range(null))
        assertEquals("never past the end", 0L..999L, probe.range(1_000L))
        assertTrue(probe.isMedia("audio/webm") && probe.isMedia("video/mp4") && probe.isMedia(null))
        assertFalse("an HTML page is not the song", probe.isMedia("text/html; charset=utf-8"))

        val validate = utils().substringAfter("private fun validateStatus(url: String, userAgent: String): LinkCheck {")
            .substringBefore("\n    }\n")
        assertFalse("no HEAD", validate.contains(".head()"))
        assertTrue(validate.contains("com.music.innertube.pages.StreamFetchUserAgent.forAudio(c, httpUrl.queryParameter(\"cver\"))"))
        assertTrue(validate.contains("val range = LinkProbe.range(httpUrl.queryParameter(\"clen\")?.toLongOrNull())"))
        assertTrue(validate.contains("if (code == 401 || code == 403 || code == 404 || code == 410) {"))
        assertTrue(validate.contains("if (!LinkProbe.isMedia(response.header(\"Content-Type\"))) {"))
        assertFalse("never the URL in the log", validate.contains("\$url") || validate.contains("\${url"))
    }

    @Test
    fun `only a YouTube refusal drops a link, a doubtful check or a non-media page plays it`() {
        // Row 1540: a 5 s timeout on a slow link, or a captive portal / proxy page answering 2xx, is the network's doing.
        val validate = utils().substringAfter("private fun validateStatus(url: String, userAgent: String): LinkCheck {")
            .substringBefore("\n    }\n")
        val notMedia = validate.substringAfter("if (!LinkProbe.isMedia(response.header(\"Content-Type\"))) {").substringBefore("}")
        assertTrue(notMedia.contains("return LinkCheck.UNKNOWN"))
        assertFalse(notMedia.contains("REFUSED"))
        val resolve = utils().substringAfter("private suspend fun resolvePlaybackData(").substringBefore("\n    }.onFailure")
        assertFalse("no last-client special case any more", resolve.contains("val lastClient = clientIndex =="))
        // The client is marked only on REFUSED.
        val failed = resolve.substringAfter("Timber.tag(logTag).d(\"Stream validation failed for client: \${currentClient.clientName}\")")
        assertTrue(failed.indexOf("else noteRefusal(currentClient.clientName)") > failed.indexOf("if (linkCheck == LinkCheck.REFUSED) {"))
    }

    @Test
    fun `the last client is checked and a refused link is never returned`() {
        val resolve = utils().substringAfter("private suspend fun resolvePlaybackData(").substringBefore("\n    }.onFailure")
        assertFalse(resolve.contains("Using last fallback client without validation"))
        assertFalse(resolve.contains("if (clientIndex == STREAM_FALLBACK_CLIENTS.size - 1 || isPrivatelyOwned) {"))
        // Row 1540 (coordinator review of row 1491): every client's link plays unless YouTube refused it.
        assertTrue(resolve.contains("if (linkCheck != LinkCheck.REFUSED) {"))
        val failed = resolve.substringAfter("Timber.tag(logTag).d(\"Stream validation failed for client: \${currentClient.clientName}\")")
        val refused = failed.indexOf("if (linkCheck == LinkCheck.REFUSED) {")
        assertTrue("after the n-transform retry had its chance", refused > failed.indexOf("if (nTransformWorked) {"))
        // Row 1544: through noteRefusal, which keeps the old `!preferVideo` gate and adds this resolve's network.
        assertTrue(failed.contains("if (nAlreadyDecoded) NewPipeRefusals.refusedInPlace(videoId)\n                        else noteRefusal(currentClient.clientName)"))
        assertTrue("a failed link is dropped", failed.indexOf("streamUrl = null") > refused)
    }
}
