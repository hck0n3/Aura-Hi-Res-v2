package iad1tya.echo.music.utils

import com.music.innertube.models.YouTubeClient
import com.music.innertube.pages.StreamFetchUserAgent
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1543 — owner 2026-12-16, asked twice and answering «Sí, como último recurso» both times: VISIONOS (and
 * TVHTML5_SAMSUNG, left out: its media waits for the pre-roll ads) and the YouTube Music web route with the PO token YouTube's
 * own page code makes, «solo cuando fallen todas las demás vías». Pinned: the SimpMusic clients keep going first; the last
 * resorts come only after them, for audio only; WEB_REMIX's link carries a video-bound `pot=` and a `cpn`, its /player carries
 * no token, its `n` must be solved, a refusal gets one re-mint and one re-check, then the route rests 30 min; nothing of it is
 * prewarmed at startup. [NO VERIFICADO] on device.
 */
class LastResortAudioTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun read(path: String): String = File(repoRoot, path).readText()
    private fun utils() = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
    private fun resolve() = utils().substringAfter("private suspend fun resolvePlaybackData(").substringBefore("\n    }.onFailure")

    private val base = "https://rr1---sn-x.googlevideo.com/videoplayback?expire=1&c=WEB_REMIX&n=abc&itag=251"

    @Test
    fun `the media URL gets the token and the nonce once each, and no token on a SABR URL`() {
        val cpn = LastResortAudio.newCpn(Random(7))
        assertEquals(16, cpn.length)
        val url = LastResortAudio.mediaUrl(base, "tok+/=", cpn)
        assertTrue(url.startsWith("$base&pot=tok%2B%2F%3D&cpn=$cpn"))
        assertEquals("never twice", url, LastResortAudio.mediaUrl(url, "other", LastResortAudio.newCpn(Random(8))))
        assertFalse("no pot on SABR", LastResortAudio.mediaUrl("$base&sabr=1", "tok", cpn).contains("pot="))
        assertEquals("no token (VISIONOS): only the nonce", "$base&cpn=$cpn", LastResortAudio.mediaUrl(base, null, cpn))
        assertEquals("a bad nonce is not sent", base, LastResortAudio.mediaUrl(base, null, "short"))
        assertEquals("fragment stays last", "$base&cpn=$cpn#f", LastResortAudio.mediaUrl("$base#f", null, cpn))
    }

    @Test
    fun `an n the solver handed back unchanged counts as unsolved`() {
        assertTrue(LastResortAudio.nUnsolved(base, base))
        assertFalse(LastResortAudio.nUnsolved(base, base.replace("n=abc", "n=xyz")))
        assertFalse("no n, nothing to solve", LastResortAudio.nUnsolved(base.replace("&n=abc", ""), base.replace("&n=abc", "")))
    }

    @Test
    fun `VISIONOS 0_1 is InnerTubeX's profile and its links are fetched with no agent of Aura's`() {
        val v = YouTubeClient.VISIONOS_0_1
        assertEquals("VISIONOS", v.clientName)
        assertEquals("0.1", v.clientVersion)
        assertEquals("101", v.clientId)
        assertEquals("VISION_OS", v.osName)
        assertEquals("1.3", v.osVersion)
        assertEquals("Apple", v.deviceMake)
        assertEquals("RealityDevice14,1", v.deviceModel)
        assertEquals("MOBILE", v.platform)
        assertEquals("Mozilla/5.0 (Macintosh; Intel Mac OS X 14_6) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Safari/605.1.15", v.userAgent)
        assertFalse(v.loginSupported || v.useWebPoTokens || v.useSignatureTimestamp)
        assertEquals("MOBILE", v.toContext(com.music.innertube.models.YouTubeLocale("US", "en"), "vd", null).client.platform)
        assertNull("other clients send no platform", YouTubeClient.IOS.toContext(com.music.innertube.models.YouTubeLocale("US", "en"), "vd", null).client.platform)
        // cver=0.1 is no extractor's: never dressed as PipePipe's 1.02 agent.
        assertNull(StreamFetchUserAgent.forAudio("VISIONOS", "0.1"))
        assertEquals(YouTubeClient.WEB_REMIX.userAgent, StreamFetchUserAgent.forAudio("WEB_REMIX", "1.20260213.01.00"))
    }

    @Test
    fun `the SimpMusic clients go first and the last resorts only after them, audio only`() {
        val src = utils()
        assertTrue(src.contains("private val STREAM_FALLBACK_CLIENTS: Array<YouTubeClient> = arrayOf(\n        IOS\n    )"))
        assertTrue(src.contains("private val LAST_RESORT_AUDIO_CLIENTS: Array<YouTubeClient> = arrayOf(\n        VISIONOS_0_1,\n        WEB_REMIX,\n    )"))
        assertFalse("TVHTML5_SAMSUNG stays out of audio", src.substringAfter("LAST_RESORT_AUDIO_CLIENTS: Array").substringBefore(")").contains("SAMSUNG"))
        val r = resolve()
        // Row 1544: private uploads keep their old slots (no last resort).
        assertTrue(r.contains("val fallbackClients = if (preferVideo || isPrivateTrack) STREAM_FALLBACK_CLIENTS else STREAM_FALLBACK_CLIENTS + LAST_RESORT_AUDIO_CLIENTS"))
        // The main slot (-1) runs before every fallback slot; a slot breaks out on the first usable link.
        assertTrue(r.contains("repeat(1 + gateRetrySlots) { if (startIndex == -1) add(-1) }\n            for (i in maxOf(startIndex, 0) until fallbackClients.size) add(i)"))
        // A last resort is still skipped while refused, like every client, before any token or /player request.
        val fallback = r.substringAfter("client = fallbackClients[clientIndex]")
        val refusedSkip = fallback.indexOf("if (!preferVideo && ClientRefusals.isRefused(videoId, client.clientName)) {")
        assertTrue(refusedSkip in 0 until fallback.indexOf("if (clientIndex >= STREAM_FALLBACK_CLIENTS.size) {"))
        assertTrue(fallback.indexOf("if (clientIndex >= STREAM_FALLBACK_CLIENTS.size) {") < fallback.indexOf("if (client.useWebPoTokens && poToken == null && sessionId != null) {"))
        // Startup prewarm never mints for them.
        val prewarm = src.substringAfter("fun prewarmPoToken() {").substringBefore("\n    }\n")
        assertFalse(prewarm.contains("LAST_RESORT_AUDIO_CLIENTS"))
        // Every refused audio client, last resorts included, ends the resolve before /player.
        val obj = src.substringAfter("internal object ClientRefusals {").substringBefore("\n    }\n")
        assertTrue(obj.contains("LAST_RESORT_AUDIO_CLIENTS.all {"))
        assertTrue(obj.contains("isRefused(videoId, it.clientName, nowMs) ||"))
        assertTrue(obj.contains("(it.useWebPoTokens && webTokensRejected(nowMs)) ||"))
        assertTrue(obj.contains("(!it.useWebPoTokens && YouTube.visitorData.isNullOrBlank())"))
    }

    @Test
    fun `WEB_REMIX sends no player token, plays its own link, needs a solved n and carries the video-bound pot`() {
        val r = resolve()
        assertTrue(r.contains("val clientPoToken = if (client.useWebPoTokens && !lastResortWeb) poToken?.playerRequestPoToken else null"))
        assertTrue(r.contains("skipNewPipe = wasOriginallyAgeRestricted || lastResort"))
        val unsolved = r.indexOf("if (lastResort && LastResortAudio.nUnsolved(beforeNTransform!!, streamUrl!!)) {")
        assertTrue(unsolved in 0 until r.indexOf("streamUrl = LastResortAudio.mediaUrl(streamUrl!!, if (currentClient.useWebPoTokens) poToken?.playerRequestPoToken else null, lastResortCpn)"))
        assertTrue("the dropped link is not returned", r.substring(unsolved).substringBefore("continue").contains("streamUrl = null"))
        // The session-bound streaming token stays for the other web clients (age gate), never for the last resort.
        assertTrue(r.contains("} else if (currentClient.useWebPoTokens && poToken?.streamingDataPoToken != null) {"))
        assertTrue("the probe still runs on it", r.indexOf("var linkCheck = validateStatus(streamUrl!!, currentClient.userAgent)") > unsolved)
    }

    @Test
    fun `a refused WEB_REMIX link gets one re-mint and one re-check, then the route rests`() {
        val r = resolve()
        val remint = r.substringAfter("if (linkCheck == LinkCheck.REFUSED && lastResort && currentClient.useWebPoTokens && sessionId != null) {")
            .substringBefore("// Row 1540: only YouTube's refusal drops a link")
        assertEquals("one mint", 1, Regex("""getWebClientPoToken\(""").findAll(remint).count())
        assertEquals("one re-check", 1, Regex("""validateStatus\(""").findAll(remint).count())
        assertFalse("no loop", remint.contains("while (") || remint.contains("repeat("))
        assertTrue(remint.contains("if (linkCheck == LinkCheck.REFUSED && fresh != null && NetworkState.epoch.value == resolveNetworkEpoch) {"))
        assertTrue(remint.contains("ClientRefusals.noteWebTokensRejected(videoId)"))
        assertTrue("the old n-transform retry is not run on it", r.contains("val needsNTransformFallback = !nAlreadyDecoded && !lastResort && "))

        val refusals = YTPlayerUtils.ClientRefusals
        val t0 = 300_000_000L
        refusals.clearAll()
        assertFalse(refusals.webTokensRejected(t0))
        // Row 1544: one song's refusal (even twice) stays that song's; a second song within the window rests the route.
        refusals.noteWebTokensRejected("webA", t0)
        refusals.noteWebTokensRejected("webA", t0 + 1)
        assertFalse("one song only", refusals.webTokensRejected(t0 + 2))
        refusals.noteWebTokensRejected("webB", t0 + 2)
        assertTrue(refusals.webTokensRejected(t0 + 2 + YTPlayerUtils.ClientRefusals.WEB_TOKENS_SKIP_MS - 1))
        assertFalse(refusals.webTokensRejected(t0 + 2 + YTPlayerUtils.ClientRefusals.WEB_TOKENS_SKIP_MS))
        refusals.clearAll()
        refusals.noteWebTokensRejected("webC", t0)
        refusals.noteWebTokensRejected("webD", t0 + YTPlayerUtils.ClientRefusals.WEB_TOKENS_SKIP_MS)
        assertFalse("outside the window they do not add up", refusals.webTokensRejected(t0 + YTPlayerUtils.ClientRefusals.WEB_TOKENS_SKIP_MS + 1))
        refusals.noteWebTokensRejected("webE", t0 + YTPlayerUtils.ClientRefusals.WEB_TOKENS_SKIP_MS + 2)
        assertTrue(refusals.webTokensRejected(t0 + YTPlayerUtils.ClientRefusals.WEB_TOKENS_SKIP_MS + 3))
        refusals.clearAll()
        assertFalse("a network change forgets it", refusals.webTokensRejected(t0 + 1))
    }

    @Test
    fun `the last resort logs carry the id and the client only`() {
        val logs = resolve().lines().filter { it.contains("LAST_RESORT") && it.contains("Timber") }
        assertTrue(logs.size >= 3)
        for (line in logs) {
            for (secret in listOf("streamUrl", "poToken", "visitorData", "cookie", "lastResortCpn")) assertFalse("$secret in: $line", line.contains(secret))
        }
    }
}
