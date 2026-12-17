package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1490 — owner 2026-12-16 (2.0.76-beta2, Samsung Fold): «estaba reproduciendo una canción y de la nada se quitó y
 * puso la otra, y hay cosas que ahora no me reproduce». His log: for two ids every `c=ANDROID_VR` link answered 403 (at byte 0,
 * and mid-song for the one that had started from its prefetched head), yet every resolve picked ANDROID_VR again (`clients=1`)
 * until the retry limit skipped the song, and the whole cycle repeated on every tap. A refused /player link now takes its
 * client out of that id's audio cascade for a while, so the next resolve asks the next client; once all are refused the
 * resolve fails at once. [NO VERIFICADO] on device.
 */
class ClientRefusalCascadeTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun read(path: String): String = File(repoRoot, path).readText()

    @Test
    fun `a refused client is out for that id only, during its window only`() {
        val refusals = YTPlayerUtils.ClientRefusals
        val t0 = 7_000_000L
        assertFalse(refusals.isRefused("refA", "ANDROID_VR", t0))
        refusals.note("refA", "ANDROID_VR", t0)
        assertTrue(refusals.isRefused("refA", "ANDROID_VR", t0 + 1))
        assertTrue("case of the c= value does not matter", refusals.isRefused("refA", "android_vr", t0 + 1))
        assertFalse("other clients keep their turn", refusals.isRefused("refA", "IOS", t0 + 1))
        assertFalse("other ids untouched", refusals.isRefused("refB", "ANDROID_VR", t0 + 1))
        assertTrue(refusals.isRefused("refA", "ANDROID_VR", t0 + YTPlayerUtils.ClientRefusals.SKIP_MS - 1))
        assertFalse("bounded window", refusals.isRefused("refA", "ANDROID_VR", t0 + YTPlayerUtils.ClientRefusals.SKIP_MS))
        refusals.note("refC", "", t0)
        assertFalse("a link without c= marks nothing", refusals.isRefused("refC", "", t0 + 1))
    }

    @Test
    fun `the refusal map forgets expired entries once it grows`() {
        val refusals = YTPlayerUtils.ClientRefusals
        val f = refusals.javaClass.getDeclaredField("refusedUntil").apply { isAccessible = true }
        val t0 = 80_000_000L
        for (i in 0 until YTPlayerUtils.NewPipeRefusals.PRUNE_ABOVE + 10) refusals.note("prune$i", "IOS", t0)
        refusals.note("pruneLater", "IOS", t0 + YTPlayerUtils.ClientRefusals.SKIP_MS)
        assertTrue((f.get(refusals) as Map<*, *>).size <= YTPlayerUtils.NewPipeRefusals.PRUNE_ABOVE)
    }

    @Test
    fun `the cascade skips a refused client and fails at once when all are refused`() {
        val utils = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
        val resolve = utils.substringAfter("private suspend fun resolvePlaybackData(").substringBefore("\n    }.onFailure")
        val skip = "if (!preferVideo && ClientRefusals.isRefused(videoId, client.clientName)) {"
        // Main slot: before its response is taken as the stream response.
        val mainSlot = resolve.substringAfter("client = if (preferVideo) VIDEO_CLIENT else (usedAgeRestrictedClient ?: MAIN_CLIENT)")
        assertTrue(mainSlot.indexOf(skip) in 0 until mainSlot.indexOf("streamPlayerResponse = retryMainPlayerResponse ?: mainPlayerResponse"))
        // Fallback slots: before any PO token or /player request is spent on them.
        // Row 1543: the fallback list is STREAM_FALLBACK_CLIENTS plus, for audio, the owner's last resorts.
        val fallback = resolve.substringAfter("client = fallbackClients[clientIndex]")
        assertTrue(fallback.indexOf(skip) in 0 until fallback.indexOf("YouTube.player(videoId, playlistId, client, clientSigTimestamp, clientPoToken, noLogin = noLogin)"))
        assertTrue(fallback.indexOf(skip) < fallback.indexOf("if (client.useWebPoTokens && poToken == null && sessionId != null) {"))

        val playback = utils.substringAfter("suspend fun playerResponseForPlayback(").substringBefore("\n    }\n")
        val allRefused = playback.indexOf("val inner = if (ClientRefusals.allAudioClientsRefused(videoId)) {")
        assertTrue("checked before any /player request", allRefused in 0 until playback.indexOf("playerResponseForPlaybackImpl("))
        // The extractor rescue keeps its own rule (rows 1453/1457) and still runs after that failure.
        assertTrue(playback.contains("if (inner.isFailure) newPipeAudioRescue(videoId, inner, preferSmallestAudio, timing) ?: inner else inner"))

        val obj = utils.substringAfter("internal object ClientRefusals {").substringBefore("\n    }\n")
        assertTrue(obj.contains("isRefused(videoId, MAIN_CLIENT.clientName, nowMs) &&"))
        assertTrue(obj.contains("STREAM_FALLBACK_CLIENTS.all { isRefused(videoId, it.clientName, nowMs) }"))
    }

    @Test
    fun `a refused unexpired player link marks its client, in the in-place retry and in the error handler`() {
        val service = read("app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        val policy = service.substringAfter("StreamLoadErrorPolicy { key ->").substringBefore("\n            },\n")
        val mark = policy.indexOf("ClientRefusals.note(key, refusedClient)")
        assertTrue("read before the entry is forgotten", mark in 0 until policy.indexOf("songUrlCache.remove(key)"))
        assertTrue(policy.contains("if (!refusedFromNewPipe && refusedClient != null &&"))
        assertTrue(policy.contains("(songUrlCache[key]?.expiresAt ?: 0L) > System.currentTimeMillis()"))

        val branch = service.substringAfter("PlaybackErrorClassifier.isExpiredUrlError(error) -> {").substringBefore("handleExpiredUrlError(mediaId)")
        assertTrue(branch.contains("songUrlCache[mediaId]?.takeIf { it.fromNewPipe == false && it.expiresAt > System.currentTimeMillis() }"))
        assertTrue(branch.contains("?.let { iad1tya.echo.music.utils.YTPlayerUtils.ClientRefusals.note(mediaId, it) }"))
    }
}
