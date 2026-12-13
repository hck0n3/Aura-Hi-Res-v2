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

    fun format(dbfs: Double): String =
        if (dbfs == Double.NEGATIVE_INFINITY) "-inf" else String.format(Locale.US, "%.1f", dbfs)

    private fun dbfs(amplitude: Double): Double =
        if (amplitude <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(amplitude / FULL_SCALE)

    private const val FULL_SCALE = 32768.0
}
