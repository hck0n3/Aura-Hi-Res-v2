package iad1tya.echo.music.playback.audio

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.log10

/**
 * Row 1470 («Transición DJ» profesional): what one player's audio says about its song, measured ONCE per song (the
 * caller arms it only for a song it has not measured yet, and keeps the result on disk).
 *
 *  - [Mode.INTRO], armed on the crossfade's incoming player before it decodes (punto 1): the length of the song's
 *    leading DIGITAL silence — every sample at or under [DIGITAL_SILENCE] (about -72 dBFS, inaudible at any volume).
 *    It is not the -42 dBFS intro measure the owner had switched off on 2026-08-18 («La Isla Bonita»: a quiet but real
 *    intro was skipped): any fade-in from silence passes -72 dBFS in its first instants. It stops at the first sound.
 *  - [Mode.TAIL], armed on the playing song some seconds before its fade (punto 1): its level every [HOP_SECONDS]
 *    until the end of the stream; there [DjEdgeAnalysis] finds where its music really ends.
 *
 * Threads: the main thread arms ([arm]) and reads the published [result]; the audio thread feeds ([feed]), flushes and
 * ends it. [feed] reads the buffer with absolute gets (its position is untouched) and does a handful of operations per
 * frame; nothing is allocated on the audio thread except one small result per measured song. Unarmed, [wants] is one
 * volatile read per buffer.
 */
class DjAudioProbe(private val capacityHops: Int = CAPACITY_HOPS) {

    enum class Mode { OFF, INTRO, TAIL }

    /** One measured song: [generation] is the arm it belongs to, so a late result of an older arm is never taken. */
    class Result(val generation: Int, val leadSilenceMs: Long, val relativeTailMs: Long, val hardEnding: Int = -1)

    // Main thread -> audio thread: a new arm takes effect at the next buffer.
    @Volatile private var requestedMode = Mode.OFF
    @Volatile private var armGeneration = 0

    /** The latest measurement, or null. Check [Result.generation] against [generation] before use. */
    @Volatile var result: Result? = null
        private set

    /** The current arm's number (main thread). */
    val generation: Int get() = armGeneration

    // Audio thread only.
    private var seenGeneration = 0
    private var mode = Mode.OFF
    private var leadFrames = 0L
    private var hopSize = 0
    private var hopFrames = 0
    private var hopEnergy = 0.0
    private var hops = 0 // hops written; the ring holds the last [capacityHops]
    private var sampleRate = 0
    private val levels = FloatArray(capacityHops)
    private val ordered = FloatArray(capacityHops)
    private val histogram = IntArray(HISTOGRAM_BINS)

    /** Main thread: measure the next stream in [newMode] ([Mode.OFF] disarms). */
    fun arm(newMode: Mode) {
        requestedMode = newMode
        armGeneration++
    }

    /** Audio thread: one volatile read; true while measuring or while an arm/disarm is still to be applied. */
    fun wants(): Boolean = mode != Mode.OFF || armGeneration != seenGeneration

    /** Audio thread: the input block, read in place (its position and limit are left as they are). */
    fun feed(buffer: ByteBuffer, isFloat: Boolean, channels: Int, rate: Int) {
        if (armGeneration != seenGeneration) start(rate)
        if (mode == Mode.OFF || channels <= 0 || rate <= 0) return
        if (rate != sampleRate) {
            mode = Mode.OFF // a format change mid-measure: this song stays unmeasured
            return
        }
        val bytesPerSample = if (isFloat) 4 else 2
        val frameBytes = bytesPerSample * channels
        var pos = buffer.position()
        val end = buffer.limit()
        while (pos + frameBytes <= end) {
            var sum = 0.0
            var peak = 0.0
            for (c in 0 until channels) {
                val x = read(buffer, pos + c * bytesPerSample, isFloat)
                sum += x
                val a = abs(x)
                if (a > peak) peak = a
            }
            pos += frameBytes
            if (mode == Mode.INTRO) {
                if (peak > DIGITAL_SILENCE) {
                    publish(leadSilenceMs = leadFrames * 1_000L / sampleRate, relativeTailMs = -1L)
                    mode = Mode.OFF
                    return
                }
                leadFrames++
                if (leadFrames >= MAX_LEAD_SECONDS * sampleRate) {
                    mode = Mode.OFF // no sound for that long: not a lead silence worth skipping
                    return
                }
            } else {
                val m = sum / channels
                hopEnergy += m * m
                if (++hopFrames == hopSize) pushHop()
            }
        }
    }

    /** Audio thread: a flush after the measure began is a seek (or a stream switch): that song stays unmeasured. */
    fun onFlush() {
        if (mode == Mode.INTRO && leadFrames > 0L) mode = Mode.OFF
        if (mode == Mode.TAIL && (hops > 0 || hopFrames > 0)) mode = Mode.OFF
    }

    /** Audio thread: the stream ended — a tail measure is complete. */
    fun onEndOfStream() {
        if (mode != Mode.TAIL) return
        mode = Mode.OFF
        val n = minOf(hops, capacityHops)
        val first = hops - n
        for (i in 0 until n) ordered[i] = levels[(first + i) % capacityHops]
        val tailHops = DjEdgeAnalysis.relativeTailHops(ordered, n, histogram)
        val hard = DjEdgeAnalysis.hardEnding(ordered, n, histogram) // row 1473
        if (tailHops >= 0) publish(leadSilenceMs = -1L, relativeTailMs = tailHops * HOP_MS + hopFrames * 1_000L / sampleRate, hardEnding = hard)
    }

    /** Audio thread: the processor was reset (player released or rebuilt). */
    fun reset() {
        mode = Mode.OFF
        seenGeneration = armGeneration
    }

    private fun start(rate: Int) {
        seenGeneration = armGeneration
        mode = requestedMode
        sampleRate = rate
        hopSize = (rate * HOP_SECONDS).toInt().coerceAtLeast(1)
        hopFrames = 0
        hopEnergy = 0.0
        hops = 0
        leadFrames = 0L
    }

    private fun pushHop() {
        val meanSquare = hopEnergy / hopFrames
        levels[hops % capacityHops] = if (meanSquare > 1e-10) (10.0 * log10(meanSquare)).toFloat() else DjEdgeAnalysis.FLOOR_DB
        hops++
        hopFrames = 0
        hopEnergy = 0.0
    }

    private fun publish(leadSilenceMs: Long, relativeTailMs: Long, hardEnding: Int = -1) {
        result = Result(seenGeneration, leadSilenceMs, relativeTailMs, hardEnding)
    }

    private fun read(buffer: ByteBuffer, index: Int, isFloat: Boolean): Double {
        if (!isFloat) return buffer.getShort(index) / 32768.0
        val v = buffer.getFloat(index)
        return if (v.isFinite()) v.toDouble() else 0.0
    }

    companion object {
        const val HOP_SECONDS = 0.01
        const val HOP_MS = 10L

        /** 90 s of hops: the tail measure is armed about 40 s before the fade and runs to the end of the song. */
        const val CAPACITY_HOPS = 9_000

        /** About -72 dBFS (8 steps of 16-bit): under it a sample is digital silence or dither, never music. */
        const val DIGITAL_SILENCE = 8.0 / 32768.0

        /** A lead silence longer than this is not skipped (and not measured further). */
        const val MAX_LEAD_SECONDS = 10L

        private const val HISTOGRAM_BINS = 100
    }
}
