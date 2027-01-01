package iad1tya.echo.music.playback.audio

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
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
 *  - Row 1474 (punto 4, beat matching): with `beats` both modes also keep the BASS level (a one-pole low-pass at
 *    [BEAT_BAND_HZ], kick and bass) of every hop — INTRO for the first [INTRO_BEAT_HOPS] of the stream, TAIL to the end
 *    — and hand a copy of it over in the result, for [DjBeatAnalysis] off the audio thread.
 *
 * Threads: the main thread arms ([arm]) and reads the published [result]; the audio thread feeds ([feed]), flushes and
 * ends it. [feed] reads the buffer with absolute gets (its position is untouched) and does a handful of operations per
 * frame; nothing is allocated on the audio thread except one small result per measured song. Unarmed, [wants] is one
 * volatile read per buffer.
 */
class DjAudioProbe(
    private val capacityHops: Int = CAPACITY_HOPS,
    /** Row 2370: how much of a start and of an end is kept. */
    private val introHops: Int = INTRO_BEAT_HOPS,
    private val tailHops: Int = TAIL_BEAT_HOPS,
) {

    enum class Mode { OFF, INTRO, TAIL }

    /** One measured song: [generation] is the arm it belongs to, so a late result of an older arm is never taken. */
    class Result(
        val generation: Int,
        val leadSilenceMs: Long,
        val relativeTailMs: Long,
        val hardEnding: Int = -1,
        /** Row 2392: how long before the end the music was last whole, 0 = it does not go down by itself, -1 = not measured. */
        val fallsMs: Long = -1L,
        /** Row 1474: the bass level (dBFS) per hop, in time order, or null. INTRO: from the stream's first frame. */
        val bassDb: FloatArray? = null,
        /** Row 1474: the exact hop length (ms) of [bassDb]. */
        val hopMs: Double = HOP_MS.toDouble(),
        /** Row 1474 (TAIL): the stream's end comes this long after the last hop of [bassDb]. */
        val endAfterLastHopMs: Double = 0.0,
        /** Row 1474 (TAIL): how much audio the measure saw, to tell a real end from a drain mid-song. */
        val measuredMs: Long = 0L,
        /** False while an INTRO measure is still recording beats (its lead silence is already final). */
        val final: Boolean = true,
        /** Row 1479: the measured stream's rate and whether it reached this processor as float (a float route). */
        val sampleRate: Int = 0,
        val floatInput: Boolean = false,
        /** Row 2338: the level of the whole song and of its highs, hop by hop like [bassDb], or null. */
        val allDb: FloatArray? = null,
        val highDb: FloatArray? = null,
    )

    // Main thread -> audio thread: a new arm takes effect at the next buffer.
    @Volatile private var requestedMode = Mode.OFF
    @Volatile private var armGeneration = 0
    @Volatile private var requestedBeats = false

    /** The latest measurement, or null. Check [Result.generation] against [generation] before use. */
    @Volatile var result: Result? = null
        private set

    /** The current arm's number (main thread). */
    val generation: Int get() = armGeneration

    // Audio thread only.
    private var seenGeneration = 0
    private var mode = Mode.OFF
    private var beats = false // row 1474: also keep the bass level per hop
    private var leadMs = -1L // INTRO: the lead silence once found
    private var bassLp = 0.0
    private var bassK = 0.0
    private var bassEnergy = 0.0
    private var highLp = 0.0 // row 2338
    private var highK = 0.0
    private var highEnergy = 0.0
    private var leadFrames = 0L
    private var hopSize = 0
    private var hopFrames = 0
    private var hopEnergy = 0.0
    private var hops = 0 // hops written; the ring holds the last [capacityHops]
    private var sampleRate = 0
    private var floatInput = false // row 1479
    private val levels = FloatArray(capacityHops)
    private val bassLevels = FloatArray(capacityHops)
    private val highLevels = FloatArray(capacityHops) // row 2338
    private val ordered = FloatArray(capacityHops)
    private val histogram = IntArray(HISTOGRAM_BINS)

    /** Main thread: measure the next stream in [newMode] ([Mode.OFF] disarms); [withBeats]: row 1474. */
    fun arm(newMode: Mode, withBeats: Boolean = false) {
        requestedMode = newMode
        requestedBeats = withBeats
        armGeneration++
    }

    /** Audio thread: one volatile read; true while measuring or while an arm/disarm is still to be applied. */
    fun wants(): Boolean = mode != Mode.OFF || armGeneration != seenGeneration

    /** Audio thread: the input block, read in place (its position and limit are left as they are). */
    fun feed(buffer: ByteBuffer, isFloat: Boolean, channels: Int, rate: Int, floatSource: Boolean = isFloat) {
        if (armGeneration != seenGeneration) {
            start(rate)
            floatInput = floatSource
        }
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
            val m = sum / channels
            if (mode == Mode.INTRO) {
                if (leadMs < 0L) {
                    if (peak > DIGITAL_SILENCE) {
                        leadMs = leadFrames * 1_000L / sampleRate
                        publish(leadSilenceMs = leadMs, relativeTailMs = -1L, final = !beats)
                        if (!beats) {
                            mode = Mode.OFF
                            return
                        }
                    } else {
                        leadFrames++
                        if (leadFrames >= MAX_LEAD_SECONDS * sampleRate) {
                            mode = Mode.OFF // no sound for that long: not a lead silence worth skipping
                            return
                        }
                    }
                }
                if (beats) {
                    hopEnergy += m * m
                    feedBands(m)
                    if (++hopFrames == hopSize) {
                        pushHop()
                        if (hops >= introHops && leadMs >= 0L) {
                            endIntro()
                            return
                        }
                    }
                }
            } else {
                hopEnergy += m * m
                if (beats) feedBands(m)
                if (++hopFrames == hopSize) pushHop()
            }
        }
    }

    private fun feedBands(m: Double) {
        bassLp += bassK * (m - bassLp)
        bassEnergy += bassLp * bassLp
        highLp += highK * (m - highLp)
        highEnergy += (m - highLp) * (m - highLp)
    }

    /** Row 2338: an intro measure ends here with the beats it has: all it wants, or all that is on the phone (DjAheadMeasure.kt). */
    fun endIntro() {
        if (mode != Mode.INTRO) return
        mode = Mode.OFF
        if (leadMs < 0L) return
        val n = minOf(hops, capacityHops)
        publish(
            leadSilenceMs = leadMs, relativeTailMs = -1L, bassDb = bassLevels.copyOf(n),
            allDb = levels.copyOf(n), highDb = highLevels.copyOf(n),
        )
    }

    /** Audio thread: a flush after the measure began is a seek (or a stream switch): that song stays unmeasured. */
    fun onFlush() {
        if (mode == Mode.INTRO && (leadFrames > 0L || leadMs >= 0L || hops > 0 || hopFrames > 0)) mode = Mode.OFF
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
        val falls = DjEdgeAnalysis.fallsHop(ordered, n, histogram) // row 2392
        // Row 1474: the bass levels of the last [TAIL_BEAT_HOPS], once per measured song.
        val b = minOf(n, this.tailHops)
        fun last(ring: FloatArray) = if (beats) FloatArray(b) { ring[(hops - b + it) % capacityHops] } else null
        val bass = last(bassLevels)
        if (tailHops >= 0) {
            publish(
                leadSilenceMs = -1L,
                relativeTailMs = tailHops * HOP_MS + hopFrames * 1_000L / sampleRate,
                hardEnding = hard,
                fallsMs = if (falls < 0) 0L else (n - falls) * HOP_MS + hopFrames * 1_000L / sampleRate,
                bassDb = bass,
                allDb = last(levels),
                highDb = last(highLevels),
                endAfterLastHopMs = hopFrames * 1_000.0 / sampleRate,
                measuredMs = (hops.toLong() * hopSize + hopFrames) * 1_000L / sampleRate,
            )
        }
    }

    /** Audio thread: the processor was reset (player released or rebuilt). */
    fun reset() {
        mode = Mode.OFF
        seenGeneration = armGeneration
    }

    private fun start(rate: Int) {
        seenGeneration = armGeneration
        mode = requestedMode
        beats = requestedBeats
        leadMs = -1L
        bassLp = 0.0
        bassEnergy = 0.0
        bassK = 1.0 - exp(-2.0 * PI * BEAT_BAND_HZ / rate)
        highLp = 0.0
        highEnergy = 0.0
        highK = 1.0 - exp(-2.0 * PI * HIGH_BAND_HZ / rate)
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
        if (beats) {
            val bass = bassEnergy / hopFrames
            bassLevels[hops % capacityHops] = if (bass > 1e-10) (10.0 * log10(bass)).toFloat() else DjEdgeAnalysis.FLOOR_DB
            bassEnergy = 0.0
            val high = highEnergy / hopFrames
            highLevels[hops % capacityHops] = if (high > 1e-10) (10.0 * log10(high)).toFloat() else DjEdgeAnalysis.FLOOR_DB
            highEnergy = 0.0
        }
        hops++
        hopFrames = 0
        hopEnergy = 0.0
    }

    private fun publish(
        leadSilenceMs: Long,
        relativeTailMs: Long,
        hardEnding: Int = -1,
        fallsMs: Long = -1L,
        bassDb: FloatArray? = null,
        endAfterLastHopMs: Double = 0.0,
        measuredMs: Long = 0L,
        final: Boolean = true,
        allDb: FloatArray? = null,
        highDb: FloatArray? = null,
    ) {
        val hopMs = hopSize * 1_000.0 / sampleRate
        result = Result(
            seenGeneration, leadSilenceMs, relativeTailMs, hardEnding, fallsMs, bassDb, hopMs, endAfterLastHopMs, measuredMs, final,
            sampleRate, floatInput, allDb, highDb,
        )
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

        /** Row 1474: the bass band the beat is read from (kick and bass line). */
        const val BEAT_BAND_HZ = 150.0

        /** Row 2338: above this are the highs: hi-hats, shakers, the snap of a snare. */
        const val HIGH_BAND_HZ = 2_000.0

        /** Row 1474: 30 s of the incoming song's start, 60 s of the outgoing song's end. */
        const val INTRO_BEAT_HOPS = 3_000
        const val TAIL_BEAT_HOPS = 6_000
    }
}
