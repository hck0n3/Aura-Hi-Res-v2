package iad1tya.echo.music.utils

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1450 — owner 2026-12-16 (2.0.76-beta1, Samsung Fold): «en vez de empezar a reproducir las canciones se queda un
 * rato y no las reproduce y se las salta, pero si vuelvo a poner la canción de manera manual sí la reproduce». His log: FETCH 403
 * on a `c=VISIONOS` link of the next song, DEAD_URL_REFRESH, the refresh resolved (`winner=ANDROID_VR`) and the retried load got
 * 403 on a `c=VISIONOS` link again. Aura never asks /player as VISIONOS: that link is the extractor's (NewPipe), and one refusal
 * alone did not move the refresh off it. The in-place retry now takes the player response's link.
 */
class DeadLinkRetryPlayerLinkTest {
    private val repoRoot: File =
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile }
            ?: error("could not locate the repository root from ${File("").absolutePath}")

    private fun read(path: String): String = File(repoRoot, path).readText()

    @Test
    fun `a refusal answered in place skips the extractor for that id during the retry window only`() {
        val refusals = YTPlayerUtils.NewPipeRefusals
        val t0 = 1_000_000L
        assertFalse(refusals.skip("inPlaceA", t0))
        refusals.refusedInPlace("inPlaceA", t0)
        assertTrue("the retry right after the refusal takes the player link", refusals.skip("inPlaceA", t0 + 1_400L))
        assertTrue(refusals.skip("inPlaceA", t0 + YTPlayerUtils.NewPipeRefusals.RETRY_SKIP_MS - 1))
        assertFalse("only for the retry window", refusals.skip("inPlaceA", t0 + YTPlayerUtils.NewPipeRefusals.RETRY_SKIP_MS))
        assertFalse("other ids untouched", refusals.skip("inPlaceB", t0 + 1_400L))
    }

    @Test
    fun `a single plain refusal still changes nothing, a second one still skips for the long window`() {
        val refusals = YTPlayerUtils.NewPipeRefusals
        val t0 = 2_000_000L
        refusals.note("plainA", t0)
        assertFalse(refusals.skip("plainA", t0 + 1L))
        refusals.note("plainA", t0 + 10L)
        assertTrue(refusals.skip("plainA", t0 + 20L * 60_000L))
    }

    @Test
    fun `an in-place refusal never shortens a longer skip already running`() {
        val refusals = YTPlayerUtils.NewPipeRefusals
        val t0 = 3_000_000L
        refusals.note("longA", t0)
        refusals.note("longA", t0 + 10L) // 30 min skip
        refusals.refusedInPlace("longA", t0 + 20L)
        assertTrue(refusals.skip("longA", t0 + 20L * 60_000L))
    }

    @Test
    fun `the dead-link policy wiring uses the in-place refusal and logs the refused client`() {
        val service = read("app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        val policy = service.substringAfter("StreamLoadErrorPolicy { key ->").substringBefore("\n            },\n")
        // Row 1452: only when the refused link was the extractor's (unknown = as row 1450); a refused /player link retries fresh.
        assertTrue(policy.contains("if (refusedFromNewPipe) iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.refusedInPlace(key)"))
        assertFalse(policy.contains("NewPipeRefusals.note(key)"))
        assertTrue(policy.contains("\"DEAD_URL_REFRESH id=%s c=%s itag=%s retry=%s\""))
        assertTrue(policy.contains("if (refusedFromNewPipe) \"player_link\" else \"fresh\""))
        // The refused link's client and source are read BEFORE the entry is forgotten.
        assertTrue(policy.indexOf("val refusedClient = songUrlCache[key]?.url") in 0 until policy.indexOf("songUrlCache.remove(key)"))
        assertTrue(policy.indexOf("val refusedFromNewPipe = songUrlCache[key]?.fromNewPipe != false") in 0 until policy.indexOf("songUrlCache.remove(key)"))
    }

    @Test
    fun `the main player's 403 counts against the extractor only for an extractor link`() {
        val service = read("app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        val branch = service.substringAfter("PlaybackErrorClassifier.isExpiredUrlError(error) -> {").substringBefore("handleExpiredUrlError(mediaId)")
        assertTrue(branch.contains("mediaId?.takeIf { songUrlCache[it]?.fromNewPipe != false }"))
        assertTrue(branch.contains("?.let { iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.note(it) }"))
    }

    @Test
    fun `who gave the link travels from the resolve into every cache entry`() {
        val utils = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
        assertTrue(utils.contains("streamFromNewPipe = urlResult?.nAlreadyDeobfuscated == true"))
        assertTrue(utils.contains("fromNewPipe = streamFromNewPipe,"))
        val rescue = utils.substringAfter("private suspend fun newPipeAudioRescue(").substringBefore("private const val NEWPIPE_RESCUE_TIMEOUT_MS")
        assertTrue(rescue.contains("fromNewPipe = true, // row 1452"))
        val service = read("app/src/main/kotlin/com/music/echo/playback/MusicService.kt")
        assertTrue("preload", service.contains("fromNewPipe = data.fromNewPipe,"))
        val resolution = read("app/src/main/kotlin/com/music/echo/playback/StreamResolution.kt")
        assertTrue("refresh-ahead", resolution.contains("fromNewPipe = playback.fromNewPipe,"))
        assertTrue("resolver", resolution.contains("fromNewPipe = nonNullPlayback.fromNewPipe,"))
    }

    @Test
    fun `while the extractor is skipped for an id, neither the rescue nor the early extraction runs`() {
        val utils = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
        val rescue = utils.substringAfter("private suspend fun newPipeAudioRescue(").substringBefore("private const val NEWPIPE_RESCUE_TIMEOUT_MS")
        val skip = rescue.indexOf("if (NewPipeRefusals.refusedTwice(videoId)) return null")
        assertTrue(skip in 0 until rescue.indexOf("extractNewPipe(videoId)"))
        assertTrue(rescue.contains("timing.urlSource = \"newpipe\" // row 1453"))
        assertTrue(utils.contains("timing.earlyNewPipe = if (NewPipeRefusals.refusedTwice(videoId)) null else startEarlyNewPipe(videoId)"))
    }

    @Test
    fun `the refusal maps forget what can no longer matter once they grow`() {
        val refusals = YTPlayerUtils.NewPipeRefusals
        fun size(name: String): Int {
            val f = refusals.javaClass.getDeclaredField(name)
            f.isAccessible = true
            return (f.get(refusals) as Map<*, *>).size
        }
        val t0 = 50_000_000L
        val n = YTPlayerUtils.NewPipeRefusals.PRUNE_ABOVE + 10
        for (i in 0 until n) refusals.refusedInPlace("prune$i", t0)
        assertTrue(size("lastRefusalAt") >= n)
        // 30 min later every one of those is past its window: the next refusal clears them.
        refusals.note("pruneLater", t0 + 30L * 60_000L)
        assertTrue(size("lastRefusalAt") <= YTPlayerUtils.NewPipeRefusals.PRUNE_ABOVE)
        refusals.note("pruneLater2", t0 + 30L * 60_000L)
        assertTrue(size("skipUntil") <= YTPlayerUtils.NewPipeRefusals.PRUNE_ABOVE)
        assertTrue(size("retrySkipUntil") <= YTPlayerUtils.NewPipeRefusals.PRUNE_ABOVE)
        assertFalse(refusals.skip("prune0", t0 + 30L * 60_000L))
    }

    @Test
    fun `one refusal keeps the rescue, and a second one inside the retry window still starts the long skip`() {
        val refusals = YTPlayerUtils.NewPipeRefusals
        val t0 = 90_000_000L
        refusals.refusedInPlace("twiceA", t0)
        assertTrue(refusals.skip("twiceA", t0 + 1))
        assertFalse("row 1457: rescue still allowed", refusals.refusedTwice("twiceA", t0 + 1))
        refusals.refusedInPlace("twiceA", t0 + 5_000L)
        assertTrue(refusals.refusedTwice("twiceA", t0 + 10L * 60_000L))
    }

    @Test
    fun `the resolve line says who gave the link`() {
        val utils = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
        assertTrue(utils.contains("attempts=\$attempts winner=\${winner ?: \"-\"} src=\${urlSource ?: \"-\"}\""))
        assertTrue(utils.contains("timing?.urlSource = if (nAlreadyDecoded) \"newpipe\" else \"player\""))
        assertTrue(utils.contains("if (!skipNewPipe && !NewPipeRefusals.skip(videoId)) {"))
    }
}
