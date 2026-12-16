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
        assertTrue(policy.contains("iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals.refusedInPlace(key)"))
        assertFalse(policy.contains("NewPipeRefusals.note(key)"))
        assertTrue(policy.contains("\"DEAD_URL_REFRESH id=%s c=%s itag=%s retry=player_link\""))
        // The refused link's client is read BEFORE the entry is forgotten.
        assertTrue(policy.indexOf("val refusedClient = songUrlCache[key]?.url") in 0 until policy.indexOf("songUrlCache.remove(key)"))
    }

    @Test
    fun `the resolve line says who gave the link`() {
        val utils = read("app/src/main/kotlin/com/music/echo/utils/YTPlayerUtils.kt")
        assertTrue(utils.contains("attempts=\$attempts winner=\${winner ?: \"-\"} src=\${urlSource ?: \"-\"}\""))
        assertTrue(utils.contains("timing?.urlSource = if (nAlreadyDecoded) \"newpipe\" else \"player\""))
        assertTrue(utils.contains("if (!skipNewPipe && !NewPipeRefusals.skip(videoId)) {"))
    }
}
