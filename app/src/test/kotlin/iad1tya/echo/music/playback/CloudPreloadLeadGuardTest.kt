package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 2230 (owner 2026-12-24: «La transición dj no siempre funciona correctamente en la nube … quedan silencios cuando
 * termina una canción y la otra»): the next cloud song started loading 15 s before the blend but took 21–25 s to be ready
 * (beta12 log: swap via=ready-wait waitedMs=9900 / 6150), so the outgoing fell to silence and waited. A cloud song that is not
 * yet whole on disk now starts loading 45 s before the blend; every other song keeps the 15 s lead.
 */
class CloudPreloadLeadGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }

    @Test
    fun `an uncached cloud song loads 45 s ahead, everything else keeps the 15 s lead`() {
        assertEquals(45_000L, CrossfadePlanning.preloadLeadMs(nextIsUncachedCloud = true))
        assertEquals(15_000L, CrossfadePlanning.preloadLeadMs(nextIsUncachedCloud = false))
        assertEquals(15_000L, CrossfadePlanning.PRELOAD_LEAD_MS)
        // Never shorter than the lead the caller passes.
        assertEquals(60_000L, CrossfadePlanning.preloadLeadMs(nextIsUncachedCloud = true, defaultLeadMs = 60_000L))
        assertEquals(195_000L, CrossfadePlanning.preloadDelayMs(240_000L, CrossfadePlanning.preloadLeadMs(true)))
        assertEquals(0L, CrossfadePlanning.preloadDelayMs(30_000L, CrossfadePlanning.preloadLeadMs(true)))
    }

    @Test
    fun `the automatic blend picks the lead from the next item, a cloud song not complete in either cache`() {
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/CrossfadeEngine.kt").readText()
        val schedule = engine.substringAfter("internal fun MusicService.scheduleCrossfade() {").substringBefore("\n}\n")
        assertTrue(schedule.contains("val nextUncachedCloud = nextIsUncachedCloud()"))
        val pick = engine.substringAfter("internal fun MusicService.nextIsUncachedCloud(): Boolean = ").substringBefore("\n\n")
        assertTrue(pick.contains("player.nextMediaItemIndex"))
        assertTrue(pick.contains("iad1tya.echo.music.cloud.CloudSongIds.isCloud(it)"))
        assertTrue(pick.contains("!iad1tya.echo.music.cloud.CloudPlayback.isComplete(downloadCache, it)"))
        assertTrue(pick.contains("!iad1tya.echo.music.cloud.CloudPlayback.isComplete(playerCache, it)"))
        assertTrue(
            schedule.contains(
                "val preloadDelay = CrossfadePlanning.preloadDelayMs(\n        delayMs,\n" +
                    "        CrossfadePlanning.preloadLeadMs(nextUncachedCloud, CROSSFADE_PRELOAD_LEAD_MS)\n    )"
            )
        )
        // The preload job still waits for that delay.
        assertTrue(schedule.substringAfter("crossfadePreloadJob = scope.launch {").trimStart().startsWith("delay(preloadDelay)"))
        // The instant-video pre-player stops at the same lead, so it is not built only to be torn down by the cloud preload.
        val service = File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(
            service.contains(
                "val preloadAt = dur - crossfadeDuration.toLong() -\n" +
                    "                    CrossfadePlanning.preloadLeadMs(nextIsUncachedCloud(), CROSSFADE_PRELOAD_LEAD_MS)"
            )
        )
    }
}
