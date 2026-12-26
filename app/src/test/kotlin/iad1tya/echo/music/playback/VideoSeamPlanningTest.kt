package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2284 (owner 2026-12-26): «cuando cambia de canción a video hay un corte… no me gusta en ninguno, ni el de
 * TV ni el de PC ni el de Android». The video player gets in step with the song in silence and the sound passes from one
 * to the other. The numbers are tested as pure functions; the wiring by source text, because players need a device.
 */
class VideoSeamPlanningTest {
    @Test
    fun `the video player starts early by what it takes to sound`() {
        assertEquals(340L, VideoSeamPlanning.waitMs(meetMs = 10_400, songMs = 10_000, speed = 1f, startupMs = 60))
        assertEquals(140L, VideoSeamPlanning.waitMs(meetMs = 10_400, songMs = 10_000, speed = 2f, startupMs = 60))
        assertTrue(VideoSeamPlanning.waitMs(meetMs = 10_400, songMs = 10_400, speed = 1f, startupMs = 60) < 0)
    }

    @Test
    fun `a try that missed corrects the next one`() {
        assertEquals("30 ms late: start 30 ms sooner", 90L, VideoSeamPlanning.startupMs(60, -30, 1f))
        assertEquals("30 ms ahead: start 30 ms later", 30L, VideoSeamPlanning.startupMs(60, 30, 1f))
        assertEquals("at double speed 30 ms of song are 15 ms", 75L, VideoSeamPlanning.startupMs(60, -30, 2f))
        assertEquals(0L, VideoSeamPlanning.startupMs(60, 500, 1f))
        assertTrue(VideoSeamPlanning.startupMs(60, -5_000, 1f) < VideoSeamPlanning.leadMs(1))
    }

    @Test
    fun `one bad reading does not count`() {
        assertEquals(4L, VideoSeamPlanning.median(listOf(3, 180, 4, 5, 2)))
        assertTrue(VideoSeamPlanning.inStep(-15))
        assertFalse(VideoSeamPlanning.inStep(16))
        assertFalse("a seek in between", VideoSeamPlanning.sameMoment(3_000))
    }

    @Test
    fun `the new player takes the whole volume step by step`() {
        for (step in 1..VideoSeamPlanning.FADE_STEPS) {
            assertTrue(VideoSeamPlanning.share(step) > VideoSeamPlanning.share(step - 1))
        }
        assertEquals(1f, VideoSeamPlanning.share(VideoSeamPlanning.FADE_STEPS), 0f)
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun playback(name: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/playback/$name")
        assertTrue("$name moved: update this test", f.isFile)
        return f.readText()
    }

    private val service by lazy { playback("MusicService.kt") }

    private fun body(signature: String): String {
        assertTrue("not found: $signature", service.contains(signature))
        return service.substringAfter(signature).substringBefore("\n    }\n")
    }

    @Test
    fun `both entries into video align before they publish`() {
        val toggle = body("internal fun beginInstantVideoSwap(onFallback: () -> Unit): Boolean {")
        val align = toggle.indexOf("alignInstantVideoPlayer(id)")
        assertTrue(align >= 0 && toggle.indexOf("tryInstantVideoSwap()", align) > align)
        val first = body("internal fun beginSeamlessVideoSwap(")
        val alignFirst = first.indexOf("alignInstantVideoPlayer(id)")
        assertTrue(alignFirst >= 0 && first.indexOf("tryInstantVideoSwap()", alignFirst) > alignFirst)
        val enter = playback("VideoModeCoordinator.kt")
            .substringAfter("private fun enterVideoModeInternal(").substringBefore("// NOTE (historical)")
        assertTrue(enter.contains("service.beginInstantVideoSwap {"))
        assertFalse("never published out of step", enter.contains("service.tryInstantVideoSwap()"))
        val disarm = playback("VideoModeCoordinator.kt")
            .substringAfter("private fun disarmVideoModeKeepAudio() {").substringBefore("\n    }\n")
        assertTrue("back on the song, its crossfade is armed again", disarm.contains("service.scheduleCrossfade()"))
    }

    @Test
    fun `the song sounds until the video player does`() {
        val align = body("private suspend fun alignInstantVideoPlayer(id: String) {")
        assertTrue(
            "the crossfade's preload would drop the video player and leave video mode with no picture",
            align.indexOf("scheduleCrossfade()") in 0 until align.indexOf("pre.seekTo("),
        )
        assertTrue("a seek that loads again waits instead of ending in the rebuild", align.contains("!instantVideoPlayerFilled(pre)"))
        assertFalse("the song is never touched while aligning", Regex("""old\.(volume|pause|stop|playWhenReady|seekTo)\b *[=(]""").containsMatchIn(align))
        val swap = body("internal fun tryInstantVideoSwap(): Boolean {")
        assertTrue(swap.contains("if (inStep) changeOverToInstantVideo(old, pre, retireOld) else retireOld()"))
        val change = body("private fun changeOverToInstantVideo(")
        val fade = change.indexOf("old.volume = level * (1f - share)")
        val end = change.indexOf("} finally {", fade)
        assertTrue(fade >= 0 && end > fade && change.indexOf("retireOld()", end) > end)
        assertTrue("its play event came before the service listened", change.contains("scheduleCrossfade()"))
    }

    @Test
    fun `a video player dropped before it was heard is not a play of the song`() {
        assertTrue(body("private fun releaseInstantVideoPlayer(reason: String) {").contains("unheardVideoUrl = "))
        val stats = service.substringAfter("override fun onPlaybackStatsReady(")
        assertTrue(stats.indexOf("unheardVideoUrl = null") in 0 until stats.indexOf("recordPlayOutcome("))
    }

    @Test
    fun `shuffle keeps its order instead of reloading the song`() {
        val swap = body("internal fun tryInstantVideoSwap(): Boolean {")
        val items = swap.lastIndexOf("pre.addMediaItems(")
        assertTrue(swap.indexOf("pre.setShuffleOrder(DefaultShuffleOrder(it, System.currentTimeMillis()))") > items)
        assertFalse(service.contains("if (old.shuffleModeEnabled) return false"))
    }
}
