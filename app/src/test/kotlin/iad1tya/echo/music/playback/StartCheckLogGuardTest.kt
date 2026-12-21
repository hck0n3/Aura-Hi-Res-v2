package iad1tya.echo.music.playback

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Owner 2026-12-20 («no se oía nada»): a few seconds after each song starts, the log says whether something still keeps it silent. */
class StartCheckLogGuardTest {
    private val service = File("src/main/kotlin/com/music/echo/playback/MusicService.kt").readText()

    @Test
    fun everySongStartSchedulesOneCheck() {
        val start = service.substringAfter("private fun logStartState(id: String, via: String) {").substringBefore("\n    }\n")
        assertTrue(start.contains("scheduleStartCheck(id)"))
        val check = service.substringAfter("private fun scheduleStartCheck(id: String) {").substringBefore("\n    }\n")
        assertTrue("one pending check at a time", check.contains("startCheckJob?.cancel()"))
        assertTrue("only for the song that is still playing", check.contains("if (player !== p || p.currentMediaItem?.mediaId != id) return@launch"))
        assertTrue(check.contains("\"START_CHECK id=%s vol=%d user=%d muted=%b dj=%b xf=%b supp=%d playing=%b state=%d movedMs=%d\""))
        assertTrue("only the video id, never a title", check.contains("iad1tya.echo.music.utils.LogRedaction.forLog(id)"))
    }
}
