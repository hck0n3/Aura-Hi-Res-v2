package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Registry row 2136 (owner 2026-12-23): «¿o sea que la cola inteligente se apaga en algún momento? Eso tampoco me gusta». */
class EndedQueueRetryTest {
    private fun source(name: String): String {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("could not locate the repository root")
        return File(root, "app/src/main/kotlin/com/music/echo/playback/$name").readText()
    }

    @Test
    fun `an empty end is looked at again a few times, further apart, and afresh for each queue`() {
        val retry = EndedQueueRetry()
        retry.noteStopped(7, 1_000L)
        val waits = generateSequence { retry.nextWaitMs()?.also { retry.spend() } }.toList()
        assertEquals(EndedQueueRetry.WAITS_MS.toList(), waits)
        assertEquals(waits.sorted(), waits)
        retry.noteStopped(7, 200_000L)
        assertNull("the same stop never starts over", retry.nextWaitMs())
        assertTrue(retry.stopped(7))
        assertFalse(retry.stopped(8))
        assertTrue(retry.resumesOnReturn(7, 301_000L, 300_000L))
        assertFalse("never by surprise hours later", retry.resumesOnReturn(7, 301_001L, 300_000L))
        retry.noteStopped(8, 500_000L)
        assertEquals(waits.first(), retry.nextWaitMs())
        retry.reset()
        assertFalse(retry.stopped(8))
    }

    @Test
    fun `the engine asks for it, the connection resumes it, and a pause or a new queue is respected`() {
        val engine = source("RadioContinuationEngine.kt")
        assertTrue(engine.contains("if (!artistLockExhausted && queueGeneration == seedGeneration) retryEndedQueue()"))
        val service = source("MusicService.kt")
        assertTrue(service.contains("if (isConnected) resumeEndedQueueOnReturn()"))
        // A queue that ends with the connection already down never reaches the search: the offline session is on.
        assertTrue(engine.contains("if (resumeAfterSeed) noteQueueEndedEmpty()"))
        for (end in listOf("private fun onOfflineSessionExited(", "private fun leaveParkedOfflineQueue(")) {
            val body = service.substringAfter(end).substringBefore("\n    }\n")
            assertTrue(end, body.indexOf("resumeEndedQueueOnReturn()") > body.indexOf("finishOfflineQueue("))
        }
        val resume = service.substringAfter("private fun resumeEndedQueue(").substringBefore("\n    }\n")
        assertTrue(resume.contains("queueGeneration != generation || !player.playWhenReady || player.playbackState != Player.STATE_ENDED"))
        assertTrue(resume.contains("resumeAfterSeed = true") && resume.contains("startRadioSeamlessly()"))
        assertTrue(resume.contains("offlineQueueModeNow()") && resume.contains("shouldBlockPlaybackChanges()"))
        assertTrue("songs already ahead play", resume.contains("player.seekToNextMediaItem()"))
        assertTrue(service.contains("endedQueueRetry.reset()"))
        val pause = service.substringAfter("if (deliberatePause && player.playbackState == Player.STATE_ENDED) {").substringBefore("\n            }\n")
        assertTrue("songs landing after a pause stay silent", pause.contains("resumeAfterSeed = false") && pause.contains("endedQueueRetryJob?.cancel()"))
        assertFalse("the wake lock always has a limit", service.contains("endedQueueWakeLock?.acquire()"))
    }
}
