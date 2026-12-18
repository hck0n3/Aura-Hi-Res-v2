package iad1tya.echo.music.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

/**
 * Row 1662 (owner 2026-12-18, «No dejes nada pendiente… en toda la parte inteligente»; rule of row 1617): the last 600 plays
 * (`recentlyPlayedIds`) no longer keep a song out of the smart queue once it was last heard more than 90 days ago.
 */
class RecentPlaysWindowTest {
    private val now = LocalDateTime.of(2026, 12, 18, 12, 0)
    private val since = NoRepeatKey.historySince(now)

    @Test
    fun `a play inside the 90 days still counts, an older one does not`() {
        assertTrue(NoRepeatKey.heardSince(now.minusDays(1), since))
        assertTrue(NoRepeatKey.heardSince(now.minusDays(89), since))
        assertFalse(NoRepeatKey.heardSince(now.minusDays(91), since))
        assertFalse(NoRepeatKey.heardSince(now.minusDays(400), since))
        // The edge reads like the queries' `timestamp > :since`.
        assertFalse(NoRepeatKey.heardSince(now.minusDays(NoRepeatKey.HISTORY_WINDOW_DAYS), since))
    }

    @Test
    fun `the last 600 plays are filtered by the window off the main thread`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "settings.gradle.kts").isFile }
        val service = java.io.File(root, "app/src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()
        val body = service.substringAfter("private suspend fun recentlyPlayedIds(): Set<String> {").substringBefore("private fun noRepeatHistorySince()")
        assertTrue(body.contains("val since = noRepeatHistorySince()"))
        assertTrue(
            body.contains(
                "withContext(Dispatchers.IO) {\n                database.recentEventsWithSong(600).first()\n" +
                    "                    .filter { NoRepeatKey.heardSince(it.event.timestamp, since) }",
            ),
        )
    }
}
