package iad1tya.echo.music.playback.queues

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-20 («Más de 20 minutos»): the infinite queue's own batches drop mixes and compilations over 20 min. */
class LongMixFilterTest {
    @Test
    fun overTwentyMinutesIsAMix() {
        assertTrue(QueueFilters.isLongMix(4990))
        assertTrue(QueueFilters.isLongMix(20 * 60 + 1))
        assertFalse(QueueFilters.isLongMix(20 * 60))
        assertFalse(QueueFilters.isLongMix(251))
        assertFalse("unknown duration", QueueFilters.isLongMix(-1))
        assertFalse(QueueFilters.isLongMix(0))
    }

    @Test
    fun onlyTheSmartQueueDropsThem() {
        val src = java.io.File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        assertTrue(src.contains("if (strictNoRepeat && iad1tya.echo.music.playback.queues.QueueFilters.isLongMix(m.duration)) {"))
    }
}
