package iad1tya.echo.music.recognition

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Loudness of one recognition window (16-bit little-endian PCM), measured once per window for the shared log: with it a
 * «never recognises anything» report tells a silent microphone apart from music Shazam does not know.
 */
internal object RecognitionAudioLevel {

    class Level(val rmsDbfs: Double, val peakDbfs: Double)

    fun measure(pcm16le: ByteArray): Level {
        val samples = pcm16le.size / 2
        if (samples == 0) return Level(Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY)
        var sumSquares = 0.0
        var peak = 0
        for (i in 0 until samples) {
            val sample = (pcm16le[2 * i + 1].toInt() shl 8) or (pcm16le[2 * i].toInt() and 0xFF)
            sumSquares += sample.toDouble() * sample
            val magnitude = abs(sample)
            if (magnitude > peak) peak = magnitude
        }
        return Level(rmsDbfs = dbfs(sqrt(sumSquares / samples)), peakDbfs = dbfs(peak.toDouble()))
    }

    /**
     * The loudest sample of the window stays under [SILENT_PEAK_DBFS]: digital silence, nothing a fingerprint can use.
     *
     * Why −80 dBFS: one step of 16-bit PCM is 20·log10(1/32768) ≈ −90.3 dBFS, so −80 dBFS is a peak of 3 steps over the
     * whole window (≥ 3 s). That is what a muted mic (the privacy toggle, a blocked input) hands over — zeros or ±1–3 of
     * rounding noise. A working microphone, even in a quiet room, has an analogue noise floor far above 3 steps, and
     * music loud enough to recognise peaks tens of dB higher; the per-window log of row 1126 shows the real values.
     */
    fun isSilent(level: Level): Boolean = level.peakDbfs < SILENT_PEAK_DBFS

    const val SILENT_PEAK_DBFS = -80.0

    /**
     * Quiet enough to try another capture source after the first window (review 2026-12-13), but still sent: −60 dBFS is
     * a peak of ~33 steps (20·log10(33/32768) ≈ −60). UNPROCESSED applies no gain at all, and on some phones its whole
     * window peaks around −70 dBFS — far below what the gained VOICE_RECOGNITION path delivers for the same music
     * (row 8 picked it for having no AGC, not for its level). A window that quiet carries few usable spectral peaks, so
     * the rest of the 12 s goes to the next source.
     */
    fun isTooQuiet(level: Level): Boolean = level.peakDbfs < QUIET_PEAK_DBFS

    const val QUIET_PEAK_DBFS = -60.0

    fun format(dbfs: Double): String =
        if (dbfs == Double.NEGATIVE_INFINITY) "-inf" else String.format(Locale.US, "%.1f", dbfs)

    private fun dbfs(amplitude: Double): Double =
        if (amplitude <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(amplitude / FULL_SCALE)

    private const val FULL_SCALE = 32768.0
}
