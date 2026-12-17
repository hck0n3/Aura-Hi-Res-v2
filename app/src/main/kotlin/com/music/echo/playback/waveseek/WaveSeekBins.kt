package iad1tya.echo.music.playback.waveseek

import androidx.media3.common.C
import java.nio.ByteBuffer

/**
 * Registry row 1201 («Barra de progreso con la forma de onda»): the raw capture of one song, as peaks on a fixed time grid.
 *
 * One byte per [BIN_US] of audio: 0 = not heard yet, 1..255 = the loudest sample of that slice (0..1, quantized). The grid is
 * in MEDIA time, so it needs no duration (the audio thread never knows it) and a seek simply writes elsewhere; the envelope
 * the bar draws is cut from it later by [WaveSeekRules]. 30 minutes fit in 7 200 bytes; anything past that is not kept.
 *
 * [accumulate] is called on the audio (playback) thread for every buffer while the «Forma de onda» style is selected: it
 * allocates nothing, reads with absolute gets only (the buffer's position, limit and byte order are never touched — the
 * sink still has to play it) and does one abs + max per sample, the same work the silence detector already does.
 * Other threads read [peaks] while it is written: a byte read is atomic, so the worst case is one slice drawn a frame late.
 */
class WaveSeekBins(capacity: Int = MAX_BINS) {

    val peaks = ByteArray(capacity)

    /** Slices heard at least once. Written by the audio thread only. */
    @Volatile var observed: Int = 0
        private set

    /** Highest slice heard, or -1. Lets the main thread reject a capture that runs past the song it is meant for. */
    @Volatile var maxBin: Int = -1
        private set

    /** Media time (µs) of the end of the last buffer, or [C.TIME_UNSET]. Lets the UI tell which capture is playing now. */
    @Volatile var lastPositionUs: Long = C.TIME_UNSET
        private set

    /** Bumped on every newly heard slice (about 4 a second): the UI rebuilds its live envelope only when this moves. */
    @Volatile var revision: Int = 0
        private set

    /** Bumped by [clear]: a reader on another thread compares it before and after copying [peaks]. */
    @Volatile var generation: Int = 0
        private set

    /**
     * The sink stream this capture holds ([WaveSeekTap] numbers every stream the sink is told about, from 1; 0 = none yet).
     * A capture only ever holds ONE stream: every new stream opens a new capture (review 1 of row 1201).
     */
    @Volatile var stream: Long = 0L
        internal set

    fun clear() {
        generation++
        java.util.Arrays.fill(peaks, 0.toByte())
        observed = 0
        maxBin = -1
        lastPositionUs = C.TIME_UNSET
        revision++
    }

    /**
     * Folds the PCM in [buffer] between the absolute indices [from] (inclusive) and [to] (exclusive) into the grid.
     * [startUs] is the media time of the frame at [from]. Little-endian 16-bit, 24-bit, 32-bit and float PCM; any other
     * encoding (encoded passthrough/offload, big-endian) is ignored.
     */
    fun accumulate(buffer: ByteBuffer, from: Int, to: Int, startUs: Long, encoding: Int, sampleRate: Int, channels: Int) {
        val bytesPerSample = bytesPerSample(encoding)
        if (bytesPerSample <= 0 || sampleRate <= 0 || channels <= 0 || to <= from) return
        val frameBytes = bytesPerSample * channels
        val frames = (to - from) / frameBytes
        if (frames <= 0) return
        var frame = 0
        while (frame < frames) {
            val timeUs = startUs + frame * 1_000_000L / sampleRate
            if (timeUs < 0L) {
                // Before the song's start (pre-roll): skip to the first frame at or after 0.
                frame = ((-startUs) * sampleRate / 1_000_000L).toInt().coerceAtLeast(frame + 1)
                continue
            }
            val bin = (timeUs / BIN_US).toInt()
            // Frames up to the end of this slice (at least one, so the loop always moves).
            val binEndUs = (bin + 1L) * BIN_US
            val lastFrame = (((binEndUs - startUs) * sampleRate + 999_999L) / 1_000_000L).toInt()
                .coerceIn(frame + 1, frames)
            var peak = 0f
            var i = from + frame * frameBytes
            val end = from + lastFrame * frameBytes
            when (encoding) {
                C.ENCODING_PCM_16BIT -> {
                    var top = 0
                    while (i < end) {
                        val v = ((buffer.get(i).toInt() and 0xFF) or (buffer.get(i + 1).toInt() shl 8)).toShort().toInt()
                        val a = if (v < 0) -v else v
                        if (a > top) top = a
                        i += 2
                    }
                    peak = top / 32768f
                }
                C.ENCODING_PCM_24BIT -> {
                    var top = 0
                    while (i < end) {
                        val v = (buffer.get(i).toInt() and 0xFF) or
                            ((buffer.get(i + 1).toInt() and 0xFF) shl 8) or
                            (buffer.get(i + 2).toInt() shl 16)
                        val a = if (v < 0) -v else v
                        if (a > top) top = a
                        i += 3
                    }
                    peak = top / 8_388_608f
                }
                C.ENCODING_PCM_32BIT -> {
                    var top = 0L
                    while (i < end) {
                        val a = kotlin.math.abs(littleEndianInt(buffer, i).toLong())
                        if (a > top) top = a
                        i += 4
                    }
                    peak = (top / 2_147_483_648.0).toFloat()
                }
                else -> while (i < end) {
                    val v = java.lang.Float.intBitsToFloat(littleEndianInt(buffer, i))
                    val s = if (v.isNaN()) 0f else kotlin.math.abs(v).coerceAtMost(1f)
                    if (s > peak) peak = s
                    i += 4
                }
            }
            record(bin, peak)
            frame = lastFrame
        }
        lastPositionUs = startUs + frames * 1_000_000L / sampleRate
    }

    private fun record(bin: Int, peak: Float) {
        if (bin < 0 || bin >= peaks.size) return
        val q = quantize(peak)
        val old = peaks[bin].toInt() and 0xFF
        if (old == 0) {
            peaks[bin] = q.toByte()
            observed++
            if (bin > maxBin) maxBin = bin
            revision++
        } else if (q > old) {
            peaks[bin] = q.toByte()
        }
    }

    companion object {
        /** A quarter of a second per slice: ~720 slices for a 3-minute song, far more than a bar can draw. */
        const val BIN_US = 250_000L
        /** 30 minutes. */
        const val MAX_BINS = 7_200

        fun bytesPerSample(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> 0
        }

        /** 0 is "not heard", so a heard slice is 1..255 even when it is silent. */
        fun quantize(peak: Float): Int {
            val p = if (peak.isNaN()) 0f else peak.coerceIn(0f, 1f)
            return 1 + (p * 254f + 0.5f).toInt()
        }

        /** The stored byte back to 0..1, or -1 for a slice not heard. */
        fun level(stored: Byte): Float {
            val q = stored.toInt() and 0xFF
            return if (q == 0) -1f else (q - 1) / 254f
        }

        /** |sample| in 0..1 at absolute byte [index], little-endian, without touching the buffer's position or order. */
        internal fun sampleAbs(buffer: ByteBuffer, index: Int, encoding: Int): Float = when (encoding) {
            C.ENCODING_PCM_16BIT -> {
                val v = ((buffer.get(index).toInt() and 0xFF) or (buffer.get(index + 1).toInt() shl 8)).toShort().toInt()
                kotlin.math.abs(v) / 32768f
            }
            C.ENCODING_PCM_24BIT -> {
                val v = (buffer.get(index).toInt() and 0xFF) or
                    ((buffer.get(index + 1).toInt() and 0xFF) shl 8) or
                    (buffer.get(index + 2).toInt() shl 16)
                kotlin.math.abs(v) / 8_388_608f
            }
            C.ENCODING_PCM_32BIT -> {
                val v = littleEndianInt(buffer, index)
                (kotlin.math.abs(v.toLong()) / 2_147_483_648.0).toFloat()
            }
            C.ENCODING_PCM_FLOAT -> {
                val v = java.lang.Float.intBitsToFloat(littleEndianInt(buffer, index))
                if (v.isNaN()) 0f else kotlin.math.abs(v).coerceAtMost(1f)
            }
            else -> 0f
        }

        private fun littleEndianInt(buffer: ByteBuffer, index: Int): Int =
            (buffer.get(index).toInt() and 0xFF) or
                ((buffer.get(index + 1).toInt() and 0xFF) shl 8) or
                ((buffer.get(index + 2).toInt() and 0xFF) shl 16) or
                (buffer.get(index + 3).toInt() shl 24)
    }
}
