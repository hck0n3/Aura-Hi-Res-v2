package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry rows 1570-1572 (owner, 2.0.76-beta3: «no en todas las canciones me cambia así … no quiero nada de golpe»).
 * A new song that stops sounding mid fade-in goes back to silence and waits; a client whose fresh link is refused twice in a
 * row is taken out of that song's cascade; a manual change kept on one player says why in the log.
 */
class ManualFadeInHoldGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved: update this test", it.isFile) }.readText()

    @Test
    fun `the fade-in holds at silence while the new song does not sound`() {
        val engine = main("playback/ManualDjTransitionEngine.kt")
        val loop = engine.substring(engine.indexOf("while (isActive && player === p && !isCrossfading && into < ManualDjTransition.FADE_IN_MS)"))
        val hold = loop.indexOf("p.volume = 0f")
        assertTrue(hold in 0 until loop.indexOf("into += ManualDjTransition.STEP_MS"))
        assertTrue(loop.contains("into = 0L"))
        assertTrue(loop.contains("if (!ManualDjTransition.keepsWaitingForSong(waitedMs = stalled, audible = false)) return@launch"))
    }

    @Test
    fun `a client refused twice in a row on fresh links is noted`() {
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("freshLinkRefusals.put(key, refusedClient to nowMs)"))
        assertTrue(service.contains("client == refusedClient && nowMs - at < 60_000L"))
        assertTrue(service.contains("if (!refusedFromNewPipe && refusedClient != null && (refusedAgain ||"))
        assertTrue(service.contains("freshLinkRefusals.clear() // row 1572"))
    }

    @Test
    fun `every manual change while a song sounds overlaps, a running fade is stopped first`() {
        // Row 1582 (owner: «siempre entre mezclada con la anterior sí o sí»).
        assertTrue(ManualDjTransition.overlapsPlayers(audible = true, highPerformance = false))
        val xf = main("playback/ManualCrossfadeEngine.kt")
        val cancel = xf.indexOf("manualFadeInJob?.let { manualFadeInJob = null; it.cancel() }")
        assertTrue(cancel in 0 until xf.indexOf("performCrossfadeSwap()"))
        assertTrue(xf.contains("manualDjJob?.let { manualDjJob = null; it.cancel() }"))
        // Review: the stopped fade's level is where the old song climbs back from, never a jump.
        assertTrue(xf.contains("outRampFrom = rampFrom,"))
        assertTrue(main("playback/CrossfadeEngine.kt").contains("fp?.volume = startVolume * fadeOut * xfHeadroom * sleepFadeGain * outRamp"))
    }

    @Test
    fun `a manual Next at the end of a list mixes into what comes next`() {
        // Row 1583 (owner: «sin importar desde dónde cambie yo la canción»).
        val radio = main("playback/RadioContinuationEngine.kt")
        assertTrue(radio.contains("if (manualNext) manualSongChange({ target in 0 until player.mediaItemCount }, action = jump) else jump()"))
        val service = main("playback/MusicService.kt")
        assertTrue(service.contains("if (manualNext) manualSongChange({ player.hasNextMediaItem() }, action = jump) else jump()"))
    }

    @Test
    fun `extractor links refused on two songs make every song start with its player link`() {
        // Row 1584 (owner: «que empiece con la mejor opción siempre … como Metrolist»).
        val r = iad1tya.echo.music.utils.YTPlayerUtils.NewPipeRefusals
        r.forgetDemotion()
        r.note("aaaaaaaaaaa", nowMs = 1_000_000L)
        r.note("bbbbbbbbbbb", nowMs = 1_060_000L)
        assertTrue(r.demoted(1_060_001L))
        assertTrue(main("utils/YTPlayerUtils.kt").contains("val skipNewPipe = skipNewPipe || NewPipeRefusals.demoted()"))
        assertTrue(!r.demoted(1_060_000L + 10 * 60_000L + 1L))
        r.forgetDemotion()
    }

    @Test
    fun `a client refused on two songs is asked last but never counted as refused`() {
        // Row 1585 (owner: «no dejes nada pendiente», the Metrolist ClientHealthTracker idea for every route).
        val c = iad1tya.echo.music.utils.YTPlayerUtils.ClientRefusals
        c.clearAll()
        c.note("aaaaaaaaaaa", "ANDROID_VR", nowMs = 1_000_000L)
        assertTrue(!c.demoted("ANDROID_VR", 1_000_001L))
        c.note("bbbbbbbbbbb", "ANDROID_VR", nowMs = 1_060_000L)
        assertTrue(c.demoted("ANDROID_VR", 1_060_001L))
        assertTrue(!c.isRefused("ccccccccccc", "ANDROID_VR", 1_060_001L))
        assertTrue(!c.demoted("ANDROID_VR", 1_060_000L + 10 * 60_000L + 1L))
        c.clearAll()
        assertTrue(!c.demoted("ANDROID_VR", 1_060_001L))
        val u = main("utils/YTPlayerUtils.kt")
        assertTrue(u.contains("for ((slot, clientIndex) in orderedSlots.withIndex()) {"))
        assertTrue(u.contains("if (slot > 0 && gateRetrySlots > 0) {"))
        assertTrue(u.contains("healthy + -1 + (clientSlots.drop(1) - healthy.toSet())"))
        // Row 1596: with every SimpMusic client demoted, the first last resort is asked first and the others still follow.
        assertTrue(u.contains("firstResort in clientSlots && !ClientRefusals.demoted(fallbackClients[firstResort].clientName) ->"))
        assertTrue(u.contains("listOf(firstResort) + (clientSlots - firstResort)"))
        assertTrue(u.contains("gateRetrySlots == 0 && usedAgeRestrictedClient == null && clientSlots.firstOrNull() == -1"))
        assertTrue(u.contains("if (mainMovedLast && clientIndex == -1 && verdictBeforeMain != null) simpMusicPlayerResponse = verdictBeforeMain"))
    }

    @Test
    fun `a manual change kept on one player is traced`() {
        assertTrue(main("playback/ManualCrossfadeEngine.kt").contains("\"manual-one-player\""))
    }
}
