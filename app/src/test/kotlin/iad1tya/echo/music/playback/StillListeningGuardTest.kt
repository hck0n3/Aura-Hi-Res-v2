package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Guard for docs/REGRESSION_REGISTRY.md row 1735: «¿Sigues escuchando?» (owner 2026-12-21). After 3 hours of continuous
 * playback the music pauses and the question appears (dialog in the app, notification on the lock screen); with no answer
 * within a minute it stays stopped. If one of these pieces is removed, this test fails even when the app still compiles.
 */
class StillListeningGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path se movió: actualiza este test", f.isFile)
        return f.readText()
    }

    private val service by lazy { main("playback/MusicService.kt") }

    private fun fn(name: String) = service.substringAfter("private fun $name(").substringBefore("\n    }\n")

    @Test
    fun `the owner's times - 3 hours, then 1 minute to answer`() {
        assertEquals(3L * 60 * 60 * 1000, StillListeningPolicy.ASK_AFTER_MS)
        assertEquals(60_000L, StillListeningPolicy.ANSWER_WINDOW_MS)
    }

    @Test
    fun `every play or pause re-arms the count, and the user's skips and seeks restart it`() {
        val pwr = service.substringAfter("override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {")
            .substringBefore("\n    }\n")
        assertTrue(pwr.contains("onPlayWhenReadyForStillListening(playWhenReady)"))
        val discontinuity = service.substringAfter("override fun onPositionDiscontinuity(").substringBefore("\n    }\n")
        assertTrue(discontinuity.contains("if (!appWrap && internalSeekDepth == 0) onUserMovedForStillListening()"))
    }

    @Test
    fun `asked only while something sounds, never in a Listen Together room, without polling`() {
        val arm = fn("onPlayWhenReadyForStillListening")
        assertTrue(arm.contains("StillListeningPolicy.ASK_AFTER_MS"))
        assertTrue(arm.contains("player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING"))
        assertTrue(arm.contains("if (player.playWhenReady && sounding && !inListenRoom) askStillListening()"))
        assertTrue("one coroutine that sleeps to the deadline", arm.contains("delay(wait)"))
    }

    @Test
    fun `the music pauses as the question appears, and with no answer it stays stopped`() {
        val ask = fn("askStillListening")
        val raised = ask.indexOf("_stillListeningAsk.value = true")
        assertTrue("the question is raised before the pause", raised in 0 until ask.indexOf("pauseEveryOutput()"))
        assertTrue(ask.contains("postStillListeningNotification()"))
        assertTrue(ask.contains("delay(StillListeningPolicy.ANSWER_WINDOW_MS)"))
        assertTrue(ask.contains("stopPlaybackCompletely()"))
        assertTrue(fn("clearStillListeningAsk").contains("cancel(STILL_LISTENING_NOTIFICATION_ID)"))
    }

    @Test
    fun `the notification shows on the lock screen and its Yes resumes`() {
        val post = fn("postStillListeningNotification")
        assertTrue(post.contains("lockscreenVisibility = Notification.VISIBILITY_PUBLIC"))
        assertTrue(post.contains(".setVisibility(NotificationCompat.VISIBILITY_PUBLIC)"))
        assertTrue(post.contains("NotificationManager.IMPORTANCE_HIGH"))
        assertTrue(post.contains("setAction(ACTION_STILL_LISTENING_YES)"))
        assertTrue(service.contains("ACTION_STILL_LISTENING_YES -> if (_stillListeningAsk.value) confirmStillListening()"))
    }

    @Test
    fun `the app shows the dialog with both answers`() {
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("stillListeningService.stillListeningAsk.collectAsState()"))
        assertTrue(activity.contains("stillListeningService.confirmStillListening()"))
        assertTrue(activity.contains("stillListeningService.declineStillListening()"))
    }
}
