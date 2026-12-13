package iad1tya.echo.music.recognition

import com.music.shazamkit.ShazamCascadeRules
import com.music.shazamkit.ShazamConfig
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-13 (row 1126): «Cuando se pone a escuchar nunca reconoce nada». A silent microphone must not read as «no
 * match», a 404 from Shazam must not end the cascade before the other providers, and cdn.shazam.com is a second route.
 */
class RecognitionRobustnessGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun pcm(vararg samples: Int): ByteArray {
        val out = ByteArray(samples.size * 2)
        samples.forEachIndexed { i, s ->
            out[2 * i] = (s and 0xFF).toByte()
            out[2 * i + 1] = (s shr 8).toByte()
        }
        return out
    }

    @Test
    fun `digital silence is silent, a real signal is not`() {
        assertTrue(RecognitionAudioLevel.isSilent(RecognitionAudioLevel.measure(pcm(0, 0, 0, 0))))
        assertTrue(RecognitionAudioLevel.isSilent(RecognitionAudioLevel.measure(pcm(1, -2, 3, -3))))
        assertFalse(RecognitionAudioLevel.isSilent(RecognitionAudioLevel.measure(pcm(0, 40, -40, 0))))
        val full = RecognitionAudioLevel.measure(pcm(32767, -32768))
        assertTrue(full.peakDbfs > -0.01 && full.peakDbfs <= 0.0)
        assertEquals("-inf", RecognitionAudioLevel.format(RecognitionAudioLevel.measure(pcm(0, 0)).peakDbfs))
    }

    @Test
    fun `a very quiet window is not silent but is too quiet (review 2026-12-13)`() {
        // ~-70 dBFS: a peak of 10 steps, what an UNPROCESSED capture can deliver with no gain.
        val quiet = RecognitionAudioLevel.measure(pcm(0, 10, -10, 0))
        assertFalse(RecognitionAudioLevel.isSilent(quiet))
        assertTrue(RecognitionAudioLevel.isTooQuiet(quiet))
        assertFalse(RecognitionAudioLevel.isTooQuiet(RecognitionAudioLevel.measure(pcm(0, 2000, -2000, 0))))
    }

    @Test
    fun `a silent first window hands the rest of the same 12 s to the next source`() {
        // Silent at 3 s on UNPROCESSED (session clock): the next source gets [3, 5, 9] on its own clock.
        val afterUnprocessed = ProgressiveRecognition.rebase(listOf(5_000L, 8_000L, 12_000L), elapsedMs = 3_000L)
        assertEquals(listOf(3_000L, 5_000L, 9_000L), afterUnprocessed)
        // Silent again at its 3 s (session 6 s): MIC gets [3, 6].
        val afterVoiceRecognition = ProgressiveRecognition.rebase(listOf(8_000L, 12_000L), elapsedMs = 6_000L)
        assertEquals(listOf(3_000L, 6_000L), afterVoiceRecognition)
        assertEquals(ProgressiveRecognition.MAX_RECORDING_MS, 3_000L + afterUnprocessed.last())
    }

    /** Review 2: a slow query on the too-quiet window is counted, so the microphone never stays open past 12 s. */
    @Test
    fun `the switched source only gets what is left of the 12 s`() {
        val afterSlowQuery = ProgressiveRecognition.rebase(listOf(5_000L, 8_000L, 12_000L), elapsedMs = 4_500L)
        assertEquals(12_000L - 4_500L, afterSlowQuery.last())
        afterSlowQuery.zipWithNext { a, b -> assertTrue("$a/$b", b - a >= ProgressiveRecognition.MIN_WINDOW_GAP_MS) }
        assertTrue(afterSlowQuery.all { it >= ProgressiveRecognition.CHECKPOINTS_MS.first() })
        // Less than one first window left: no switch.
        assertTrue(ProgressiveRecognition.rebase(listOf(12_000L), elapsedMs = 9_500L).isEmpty())
    }

    @Test
    fun `cascade rules - 429 on a direct route skips the other direct route, not the relay`() {
        assertTrue(ShazamCascadeRules.skipsOtherDirectRoutes("direct", 429))
        assertTrue(ShazamCascadeRules.skipsOtherDirectRoutes("direct-cdn", 429))
        assertFalse(ShazamCascadeRules.skipsOtherDirectRoutes("relay", 429))
        assertFalse(ShazamCascadeRules.skipsOtherDirectRoutes("direct", 404))
        assertFalse(ShazamCascadeRules.skipsOtherDirectRoutes("direct", null))
    }

    @Test
    fun `cascade rules - a 200 body with neither matches nor track is not a tag answer`() {
        assertFalse(ShazamCascadeRules.isTagAnswer(hasTrack = false, hasMatches = false))
        assertTrue(ShazamCascadeRules.isTagAnswer(hasTrack = false, hasMatches = true))
        assertTrue(ShazamCascadeRules.isTagAnswer(hasTrack = true, hasMatches = false))
    }

    @Test
    fun `the capture tries the next source on silence and reports a silent microphone`() {
        val s = File(root, "app/src/main/kotlin/com/music/echo/recognition/MusicRecognitionService.kt").readText()
        assertTrue(s.contains("RecognitionAudioLevel.isSilent(level)"))
        assertTrue(s.contains("recorder = launchRecorder(capture, sources.drop(next), checkpoints.last())"))
        assertTrue(s.contains("RecognitionStatus.Error(context.getString(R.string.recognition_mic_silent))"))
        // row 8: the cascade keeps VOICE_RECOGNITION and MIC after UNPROCESSED
        assertTrue(s.contains("add(MediaRecorder.AudioSource.VOICE_RECOGNITION)"))
        assertTrue(s.contains("add(MediaRecorder.AudioSource.MIC)"))
    }

    @Test
    fun `a 404 moves on to the next provider instead of reading as no match`() {
        val s = File(root, "shazamkit/src/main/kotlin/com/music/shazamkit/Shazam.kt").readText()
        val line = s.lines().first { it.trim().startsWith("404 ->") }
        assertFalse(line, line.contains("No match", ignoreCase = true))
        assertTrue(s.contains("\"direct-cdn\", \"cdn\" -> if (rateLimited) continue else recognize(signature, sampleDurationMs, cdnHost())"))
    }

    @Test
    fun `after a 429 the other direct route is skipped and a body without matches is unreadable`() {
        val s = File(root, "shazamkit/src/main/kotlin/com/music/shazamkit/Shazam.kt").readText()
        assertTrue(s.contains("\"direct\", \"shazam\" -> if (rateLimited) continue else recognize(signature, sampleDurationMs)"))
        assertTrue(s.contains("ShazamCascadeRules.skipsOtherDirectRoutes(route, (lastError as? HttpStatusException)?.status)"))
        assertTrue(s.contains("ShazamCascadeRules.isTagAnswer(hasTrack = parsed.track != null, hasMatches = parsed.matches != null)"))
    }

    @Test
    fun `only UNPROCESSED moves on when too quiet, any source when silent`() {
        val s = File(root, "app/src/main/kotlin/com/music/echo/recognition/MusicRecognitionService.kt").readText()
        assertTrue(s.contains("silent || (capture.source == MediaRecorder.AudioSource.UNPROCESSED && RecognitionAudioLevel.isTooQuiet(level))"))
    }

    @Test
    fun `cdn is tried between direct and relay, and an old published order still works`() {
        try {
            ShazamConfig.resetToDefaults()
            assertEquals(listOf("direct", "direct-cdn", "relay"), ShazamConfig.providerOrder)
            assertEquals("cdn.shazam.com", ShazamConfig.cdnHost)
            // A config published before "direct-cdn" existed replaces the order and simply leaves it out.
            ShazamConfig.applyRemote(providerOrder = listOf("direct", "relay"))
            assertEquals(listOf("direct", "relay"), ShazamConfig.providerOrder)
            ShazamConfig.applyRemote(cdnHost = "  ")
            assertEquals("cdn.shazam.com", ShazamConfig.cdnHost)
        } finally {
            ShazamConfig.resetToDefaults()
        }
    }
}
