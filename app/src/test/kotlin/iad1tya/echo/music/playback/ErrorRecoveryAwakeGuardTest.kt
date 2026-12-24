package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 2270 (owner 2026-12-24: the music stopped with the phone locked until he unlocked it and pressed play). Source-text checks on
 * purpose: a sleeping CPU and a failing AudioTrack need a real device.
 */
class ErrorRecoveryAwakeGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    private val service by lazy { main("playback/MusicService.kt") }
    private val recovery by lazy { main("playback/PlaybackErrorRecovery.kt") }

    private fun body(source: String, signature: String, end: String): String {
        val start = source.indexOf(signature)
        assertTrue("$signature not found", start >= 0)
        return source.substring(start, source.indexOf(end, start))
    }

    private fun constant(name: String): Long =
        Regex("$name = ([0-9_]+)L").find(service)!!.groupValues[1].replace("_", "").toLong()

    @Test
    fun `a song that fails while it should sound keeps the phone awake before any recovery branch`() {
        val onError = body(service, "override fun onPlayerError(error: PlaybackException) {\n        super.onPlayerError(error)", "\n    }\n")
        val hold = onError.indexOf("if (wasPlayWhenReady) holdErrorRecoveryAwake()")
        assertTrue("the hold is gone", hold >= 0)
        assertTrue("the hold must come before the branches", hold < onError.indexOf("logErrorBranch("))
    }

    @Test
    fun `the hold always has a limit, longer than every wait before a retry, and ends when the music is back`() {
        assertTrue(service.contains("errorRecoveryWakeLock?.acquire(ERROR_RECOVERY_AWAKE_MS)"))
        assertEquals("only one place takes it", 1, Regex("errorRecoveryWakeLock\\?\\.acquire\\(").findAll(service).count())
        val limit = constant("ERROR_RECOVERY_AWAKE_MS")
        assertTrue(limit > constant("DEAD_END_RECHECK_MS"))
        assertTrue("retry backoff cap", service.contains("minOf(3000L * (1 shl retryCount), 30000L)") && limit > 30_000L)
        assertTrue("battery: never more than two minutes", limit <= 120_000L)
        assertTrue(body(service, "override fun onIsPlayingChanged(", "\n    }\n").contains("if (isPlaying) releaseErrorRecoveryAwake()"))
        assertTrue(body(service, "override fun onDestroy(", "super.onDestroy()").contains("releaseErrorRecoveryAwake()"))
    }

    @Test
    fun `the AudioTrack recovery never pauses the player nor skips when it is cancelled`() {
        val handler = body(recovery, "fun MusicService.handleAudioRendererError(", "\n}\n")
        assertFalse("a pause of our own needs a resume that READY cancels", handler.contains("player.pause()"))
        assertFalse(handler.contains("player.play()"))
        assertTrue(handler.contains("player.prepare()"))
        val cancelled = handler.indexOf("catch (e: CancellationException) {\n            throw e")
        assertTrue("READY cancels this job: that must not end in a skip", cancelled >= 0)
        assertTrue(cancelled < handler.indexOf("catch (e: Exception)"))
        assertTrue(handler.indexOf("player.currentMediaItem?.mediaId != mediaId") in 0 until handler.indexOf("player.prepare()"))
    }

    @Test
    fun `his own pause lets the phone sleep at once`() {
        assertTrue(body(service, "override fun onPlayWhenReadyChanged(", "\n    }\n").contains("if (deliberatePause) releaseErrorRecoveryAwake()"))
    }

    @Test
    fun `an audio output that keeps failing is not retried forever`() {
        val failures = AudioOutputFailures()
        repeat(AudioOutputFailures.MAX) { assertTrue(failures.mayRetry(it * 4_000L)) }
        assertFalse(failures.mayRetry(AudioOutputFailures.MAX * 4_000L))
        assertTrue("the next play starts from zero", failures.mayRetry(60_000L))
        val spaced = AudioOutputFailures()
        repeat(50) { assertTrue("a failure now and then never stops it", spaced.mayRetry(it * 60_000L)) }
        assertTrue(body(recovery, "fun MusicService.handleAudioRendererError(", "\n}\n").contains("if (!audioOutputFailures.mayRetry("))
    }
}
