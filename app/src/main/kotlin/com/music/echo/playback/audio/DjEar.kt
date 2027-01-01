package iad1tya.echo.music.playback.audio

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt

/**
 * Row 2396: the last [SECONDS] s of what a player decodes, as levels every 10 ms (the whole song, its bass and its highs, as
 * [DjAudioProbe] measures them), so that a song left anywhere in it is left on its beat. A few operations per frame, nothing
 * allocated and no lock: the audio thread writes ([feed]), anyone reads ([last]).
 */
class DjEar {
    /** [endMs]: where in the song, in its own ms, the last level ends. [hiRes]: it came as float or over 48 kHz (row 1479). */
    class Heard(val allDb: FloatArray, val bassDb: FloatArray, val highDb: FloatArray, val hopMs: Double, val endMs: Double, val hiRes: Boolean) {
        /** Row 2401: the last of it as sound, at [soundRate] Hz, which starts [soundMs] after the levels. */
        var sound = ShortArray(0)
            internal set
        var soundRate = 0.0
            internal set
        var soundMs = 0.0
            internal set
    }

    @Volatile var on = false
        set(value) {
            if (value && sound.isEmpty()) sound = ShortArray(SOUND_SLOTS)
            field = value
        }

    /** Row 2401: the last of it in one channel at about 11 kHz, for [DjTrainedEar]. */
    @Volatile private var sound = ShortArray(0)
    @Volatile private var sounds = 0L
    @Volatile private var soundStep = 1
    private var soundSum = 0.0
    private var soundHeld = 0

    private val all = FloatArray(SLOTS)
    private val bass = FloatArray(SLOTS)
    private val high = FloatArray(SLOTS)
    @Volatile private var hops = 0
    @Volatile private var stretch = 0 // one more each time the song jumps
    @Volatile private var fromUs = 0L
    @Volatile private var hopUs = 0.0
    @Volatile private var hiRes = false

    @Volatile private var rate = 0

    // Audio thread only.
    private var hopSize = 0
    private var frames = 0L // since [fromUs]
    private var hopFrames = 0
    private var bassLp = 0.0
    private var highLp = 0.0
    private var allSum = 0.0
    private var bassSum = 0.0
    private var highSum = 0.0

    /** Audio thread: the input block, read in place, whose first frame is at [atUs] of the song. */
    fun feed(buffer: ByteBuffer, isFloat: Boolean, channels: Int, sampleRate: Int, atUs: Long) {
        if (channels <= 0 || sampleRate <= 0) return
        if (sampleRate != rate || abs(atUs - (fromUs + frames * 1_000_000L / sampleRate)) > JUMP_US) restart(sampleRate, atUs)
        hiRes = isFloat || sampleRate > 48_000
        val bassK = 1.0 - exp(-2.0 * PI * DjAudioProbe.BEAT_BAND_HZ / sampleRate)
        val highK = 1.0 - exp(-2.0 * PI * DjAudioProbe.HIGH_BAND_HZ / sampleRate)
        val sampleBytes = if (isFloat) 4 else 2
        val frameBytes = sampleBytes * channels
        val step = soundStep
        val ring = sound
        var at = buffer.position()
        val end = buffer.limit()
        while (at + frameBytes <= end) {
            var m = 0.0
            for (c in 0 until channels) {
                val i = at + c * sampleBytes
                m += if (isFloat) buffer.getFloat(i).let { if (it.isFinite()) it.toDouble() else 0.0 } else buffer.getShort(i) / 32768.0
            }
            m /= channels
            at += frameBytes
            soundSum += m
            if (++soundHeld == step) {
                if (ring.isNotEmpty()) ring[(sounds % ring.size).toInt()] = (soundSum / step * 32_767.0).toInt().coerceIn(-32_768, 32_767).toShort()
                sounds++
                soundSum = 0.0
                soundHeld = 0
            }
            bassLp += bassK * (m - bassLp)
            highLp += highK * (m - highLp)
            allSum += m * m
            bassSum += bassLp * bassLp
            highSum += (m - highLp) * (m - highLp)
            frames++
            if (++hopFrames == hopSize) push()
        }
    }

    private fun restart(sampleRate: Int, atUs: Long) {
        stretch++
        hops = 0
        rate = sampleRate
        hopSize = (sampleRate * DjAudioProbe.HOP_SECONDS).toInt().coerceAtLeast(1)
        hopUs = hopSize * 1_000_000.0 / sampleRate
        fromUs = atUs
        soundStep = (sampleRate / SOUND_RATE).roundToInt().coerceAtLeast(1)
        sounds = 0L
        soundSum = 0.0
        soundHeld = 0
        frames = 0L
        hopFrames = 0
        bassLp = 0.0
        highLp = 0.0
        allSum = 0.0
        bassSum = 0.0
        highSum = 0.0
    }

    private fun push() {
        val i = hops % SLOTS
        all[i] = level(allSum)
        bass[i] = level(bassSum)
        high[i] = level(highSum)
        hops++
        hopFrames = 0
        allSum = 0.0
        bassSum = 0.0
        highSum = 0.0
    }

    private fun level(sum: Double): Float = (sum / hopSize).let { if (it > 1e-10) (10.0 * log10(it)).toFloat() else DjEdgeAnalysis.FLOOR_DB }

    /** What was heard up to now of the song without a jump, or null when it is too little to tell a beat. */
    fun last(): Heard? {
        val s = stretch
        val until = hops
        val n = minOf(until, HOPS)
        if (n < DjBeatAnalysis.MIN_HOPS) return null
        fun copy(ring: FloatArray) = FloatArray(n) { ring[(until - n + it) % SLOTS] }
        val heard = Heard(copy(all), copy(bass), copy(high), hopUs / 1_000.0, (fromUs + until * hopUs) / 1_000.0, hiRes)
        val ring = sound
        val end = sounds
        val perSecond = rate.toDouble() / soundStep
        val size = minOf(end, (SOUND_SECONDS * perSecond).toLong(), ring.size - perSecond.toLong()).toInt()
        if (size > 0) {
            heard.sound = ShortArray(size) { ring[((end - size + it) % ring.size).toInt()] }
            heard.soundRate = perSecond
            heard.soundMs = fromUs / 1_000.0 + (end - size) * 1_000.0 / perSecond - (heard.endMs - n * heard.hopMs)
        }
        return heard.takeIf { stretch == s && hops - until in 0 until SLOTS - HOPS }
    }

    private companion object {
        /** What [DjTrainedEar] hears at once, and a second more for who writes meanwhile. */
        const val SOUND_SECONDS = 15
        const val SOUND_RATE = 11_025.0
        const val SOUND_SLOTS = (SOUND_SECONDS + 1) * 12_000

        const val SECONDS = 30
        const val HOPS = SECONDS * 100
        const val SLOTS = HOPS + 200

        /** A new speed restarts the chain, and the song goes on from there: only more than this is a jump. */
        const val JUMP_US = 30_000L
    }
}
