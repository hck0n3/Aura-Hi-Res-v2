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
        val waits = generateSequence { retry.nextWaitMs(7)?.also { retry.spend() } }.toList()
        assertEquals(EndedQueueRetry.WAITS_MS.toList(), waits)
        assertEquals(waits.sorted(), waits)
        assertNull(retry.nextWaitMs(7))
        assertTrue(retry.stopped(7))
        assertFalse(retry.stopped(8))
        assertEquals(waits.first(), retry.nextWaitMs(8))
        retry.reset()
        assertFalse(retry.stopped(8))
    }

    @Test
    fun `the engine asks for it, the connection resumes it, and a pause or a new queue is respected`() {
        val engine = source("RadioContinuationEngine.kt")
        assertTrue(engine.contains("if (!artistLockExhausted && queueGeneration == seedGeneration) retryEndedQueue(seedGeneration)"))
        val service = source("MusicService.kt")
        assertTrue(service.contains("if (isConnected && endedQueueRetry.stopped(queueGeneration)) resumeEndedQueue(queueGeneration)"))
        val resume = service.substringAfter("private fun resumeEndedQueue(").substringBefore("\n    }\n")
        assertTrue(resume.contains("queueGeneration != generation || !player.playWhenReady || player.playbackState != Player.STATE_ENDED"))
        assertTrue(resume.contains("resumeAfterSeed = true") && resume.contains("startRadioSeamlessly()"))
        assertTrue(service.contains("endedQueueRetry.reset()"))
    }
}
