package iad1tya.echo.music.localmedia

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 2322: a local file without ReplayGain is measured, and the measure reaches the column playback reads. */
class LocalLoudnessTest {
    // As ffmpeg writes it, with the threshold and the range that must not be taken for the loudness.
    private fun summary(i: String, peak: String = "-20.0") = """
        [Parsed_ebur128_0 @ 0x5581] Summary:

          Integrated loudness:
            I:         $i LUFS
            Threshold: -31.8 LUFS

          Loudness range:
            LRA:         3.1 LU
            Threshold: -41.9 LUFS
            LRA low:   -24.3 LUFS
            LRA high:  -21.2 LUFS

          Sample peak:
            Peak:       $peak dBFS
    """.trimIndent()

    @Test
    fun `the integrated loudness, over the -14 LUFS of every other song`() {
        assertEquals(4.5, measuredLoudnessFrom(summary("-9.5"))!!, 0.001)
        assertEquals(-7.7, measuredLoudnessFrom(summary("-21.7"))!!, 0.001)
    }

    @Test
    fun `a quiet song is raised only as far as its peaks have room`() {
        assertEquals(0.0, measuredLoudnessFrom(summary("-21.7", peak = "-0.1"))!!, 0.001)
        assertEquals(-4.0, measuredLoudnessFrom(summary("-21.7", peak = "-6.0"))!!, 0.001)
        assertEquals(4.5, measuredLoudnessFrom(summary("-9.5", peak = "0.0"))!!, 0.001)
        // No peak in the log: not raised at all.
        assertEquals(0.0, measuredLoudnessFrom("I: -21.7 LUFS")!!, 0.001)
    }

    @Test
    fun `silence and a file that was not read say nothing`() {
        assertNull(measuredLoudnessFrom(summary("-70.0")))
        assertNull(measuredLoudnessFrom("Conversion failed!"))
    }

    @Test
    fun `the same scale as the ReplayGain tags`() {
        // A song at -8 LUFS carries a track gain of -10 dB (its reference is -18 LUFS).
        assertEquals(replayGainToLoudnessDb(-10.0), measuredLoudnessFrom(summary("-8.0"))!!, 0.001)
    }

    @Test
    fun `it is scheduled, only while charging, and never under the music`() {
        val main = generateSequence(File("").absoluteFile) { it.parentFile }.map { File(it, "app/src/main/kotlin/com/music/echo") }.first(File::isDirectory)
        assertTrue(File(main, "App.kt").readText().contains("LocalLoudnessWorker.schedule(this)"))
        val worker = File(main, "localmedia/LocalLoudnessWorker.kt").readText()
        assertTrue(worker.contains("setRequiresCharging(true)"))
        assertTrue(worker.contains("isMusicActive == true) return false"))
        assertTrue(File(main, "localmedia/LocalSongScanner.kt").readText().contains("measuredLoudnessDb = measuredLoudnessDbForId(track.id)"))
    }
}
