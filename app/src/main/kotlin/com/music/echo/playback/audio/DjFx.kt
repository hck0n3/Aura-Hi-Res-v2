package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1588 (reverb wash): a small Schroeder/Freeverb-style reverb — four damped feedback combs in parallel, then two
 * allpasses, per channel (the right channel's lines are a little longer, for width). Built on the main thread only when a
 * reverb transition starts ([CrossfadeDjFilterAudioProcessor.reverb]) and dropped when the filter stops: outside that
 * fade it does not exist, costs nothing and holds no buffer. The delays are Freeverb's (Jezar, public domain) scaled to
 * the sample rate; the room size, damping and gain are design choices for a large, dark room.
 */
class DjReverb(val sampleRate: Int, val channels: Int) {
    /** Row 2100: this transition's room ([DjFlavor.reverbFeedback]); set on the main thread, taken by [latch] once per block. */
    @Volatile var feedback: Float = FEEDBACK

    private var roomFeedback = FEEDBACK // audio thread: the room this block uses

    /** Row 2100 (fresh review): audio thread, once per block: the room [feedback] asks for, so no volatile read per sample. */
    fun latch() {
        roomFeedback = feedback
    }

    private val combs = channels * COMB_MS.size
    private val allpasses = channels * ALLPASS_TUNING.size
    private val len = IntArray(combs + allpasses)
    private val off = IntArray(combs + allpasses)
    private val pos = IntArray(combs + allpasses)
    private val store = FloatArray(combs)
    private val line: FloatArray

    init {
        val scale = sampleRate / 44_100.0
        var total = 0
        for (c in 0 until channels) {
            val spread = if (c % 2 == 1) STEREO_SPREAD else 0
            for (k in COMB_MS.indices) {
                val i = c * COMB_MS.size + k
                len[i] = ((COMB_MS[k] + spread) * scale).roundToInt().coerceAtLeast(1)
            }
            for (k in ALLPASS_TUNING.indices) {
                val i = combs + c * ALLPASS_TUNING.size + k
                len[i] = ((ALLPASS_TUNING[k] + spread) * scale).roundToInt().coerceAtLeast(1)
            }
        }
        for (i in len.indices) {
            off[i] = total
            total += len[i]
        }
        line = FloatArray(total)
    }

    fun matches(rate: Int, channelCount: Int): Boolean = rate == sampleRate && channelCount == channels

    /** The reverb's wet output for one sample [x] of channel [c] (audio thread, channels in frame order). */
    fun process(c: Int, x: Float): Float {
        val input = x * INPUT_GAIN
        var sum = 0f
        for (k in COMB_MS.indices) {
            val i = c * COMB_MS.size + k
            val at = off[i] + pos[i]
            val y = line[at]
            var s = y * (1f - DAMP) + store[i] * DAMP
            if (abs(s) < DENORMAL) s = 0f
            store[i] = s
            line[at] = input + s * roomFeedback
            if (++pos[i] >= len[i]) pos[i] = 0
            sum += y
        }
        var out = sum
        for (k in ALLPASS_TUNING.indices) {
            val i = combs + c * ALLPASS_TUNING.size + k
            val at = off[i] + pos[i]
            val b = line[at]
            line[at] = out + b * ALLPASS_FEEDBACK
            out = b - out
            if (++pos[i] >= len[i]) pos[i] = 0
        }
        return out
    }

    companion object {
        /** Freeverb's comb and allpass tunings at 44.1 kHz, in samples, and its stereo spread. */
        val COMB_MS = intArrayOf(1116, 1188, 1277, 1356)
        val ALLPASS_TUNING = intArrayOf(556, 441)
        const val STEREO_SPREAD = 23
        const val FEEDBACK = 0.86f
        const val DAMP = 0.3f
        const val ALLPASS_FEEDBACK = 0.5f
        const val INPUT_GAIN = 0.05f
        private const val DENORMAL = 1e-15f
    }
}

/**
 * Row 1588: the two effects that replay the leaving song from a short capture instead of passing it on — always one output
 * sample per input sample, so nothing downstream changes length or timing.
 *  - [brake] (tape stop): from the moment it starts, the song is captured and read back at a speed that falls linearly
 *    from 1 to 0 over [lengthFrames] (pitch falls with it, like a turntable stopped by hand), then silence. Done in the DJ
 *    filter, not with the player's speed: a speed change drains media3's chain (row 1474), moves a hi-res or float song
 *    to the 16-bit chain (row 1479) and leaves a false end of stream in the tail memory (row 1475).
 *  - [roll] (loop roll): from a beat of the song's own grid, one beat is captured (heard as it is), then its start repeats
 *    at 1/2, 1/2, 1/4, 1/4 and eight 1/8 beats, the last four fading out, then silence. Each repeat has [EDGE_MS] edges
 *    (no click); the first one crossfades from the live song.
 * Built on the main thread when the transition reaches it, dropped when the filter stops.
 */
class DjVarispeed private constructor(
    val sampleRate: Int,
    val channels: Int,
    private val lengthFrames: Int,
    private val roll: Boolean,
    /** Roll only: the media time of the beat it starts on, µs. */
    val startMediaUs: Long,
    /** Roll only: the song's position the player reported when the roll was asked for, µs (a check on the stream clock). */
    private val heardMediaUs: Long = 0L,
) {
    private val buf = FloatArray(lengthFrames * channels)
    private var waiting = roll
    private var placed = !roll
    private var waitFrames = 0L
    private var t = 0 // frames since the effect started
    private var phase = 0.0 // brake: read position, frames
    private val platter = DjPlatter // row 2345: made ready here, not on the audio thread
    private var done = false
    private var skipped = false // roll only: its beat was already past (or too far): the song passes untouched
    private val slices: IntArray = if (roll) rollSlices(lengthFrames) else IntArray(0)
    private val edge = (EDGE_MS * sampleRate / 1_000).coerceAtLeast(1)
    private var frameActive = false

    fun matches(rate: Int, channelCount: Int): Boolean = rate == sampleRate && channelCount == channels

    /**
     * Roll only, once, on the audio thread: where the stream is now (media µs), or null when the stream's clock is not
     * known (a chain flushed without the player's timeline: the hi-res/float route). Skipped — the song passes untouched —
     * when the clock is unknown, disagrees with what the player reported ([heardMediaUs]: the chain runs at most
     * [CLOCK_AHEAD_US] ahead of what is heard, never behind it by more than [CLOCK_BEHIND_US]) or the beat already passed.
     */
    fun place(nowMediaUs: Long?) {
        if (placed) return
        placed = true
        if (nowMediaUs == null || nowMediaUs - heardMediaUs !in -CLOCK_BEHIND_US..CLOCK_AHEAD_US) {
            skipped = true
            return
        }
        val wait = (startMediaUs - nowMediaUs) * sampleRate / 1_000_000L
        if (wait < 0L || wait > MAX_WAIT_SECONDS * sampleRate) skipped = true else waitFrames = wait
    }

    val needsPlacing: Boolean get() = !placed

    /** One sample of channel [c] (channels in frame order): the effect's output, or [x] itself while it is not running. */
    fun process(c: Int, x: Float): Float {
        if (skipped) return x
        if (c == 0) {
            frameActive = false
            if (!placed) return x
            if (waiting) {
                if (waitFrames > 0L) {
                    waitFrames--
                    return x
                }
                waiting = false
            }
            if (done) return 0f
            t++
            frameActive = true
        }
        if (done) return 0f
        if (!frameActive) return x
        return if (roll) rollSample(c, x) else brakeSample(c, x)
    }

    private fun brakeSample(c: Int, x: Float): Float {
        val n = t - 1 // this frame's index since the start
        if (n >= lengthFrames) {
            if (c == channels - 1) done = true
            return 0f
        }
        buf[n * channels + c] = x
        val y = platter.read(buf, channels, c, phase, n)
        if (c == channels - 1) phase += 1.0 - n.toDouble() / lengthFrames
        val tailFrames = (lengthFrames * BRAKE_FADE_SHARE).toInt().coerceAtLeast(1)
        val gain = ((lengthFrames - n).toFloat() / tailFrames).coerceAtMost(1f)
        return y * gain
    }

    private fun rollSample(c: Int, x: Float): Float {
        val n = t - 1
        if (n < lengthFrames) { // capturing the beat, heard as it is
            buf[n * channels + c] = x
            return x
        }
        var u = n - lengthFrames
        for (s in slices.indices) {
            val l = slices[s]
            if (u < l) {
                val e = minOf(edge, l / 4).coerceAtLeast(1)
                val window = minOf(1f, u.toFloat() / e, (l - 1 - u).toFloat() / e).coerceAtLeast(0f)
                var y = buf[u * channels + c] * window * ROLL_GAINS[s]
                if (s == 0 && u < e) y += x * (1f - u.toFloat() / e) // from the live song into the first repeat
                return y
            }
            u -= l
        }
        if (c == channels - 1) done = true
        return 0f
    }

    companion object {
        const val EDGE_MS = 3
        const val BRAKE_FADE_SHARE = 0.15
        const val MAX_WAIT_SECONDS = 30L

        /** The stream clock check (design margins: media3 buffers well under 5 s of audio past the chain). */
        const val CLOCK_AHEAD_US = 5_000_000L
        const val CLOCK_BEHIND_US = 1_000_000L

        /** Repeats: two halves, two quarters, eight eighths of the beat; the last four eighths fade out. */
        val ROLL_GAINS = floatArrayOf(1f, 1f, 1f, 1f, 1f, 1f, 1f, 1f, 0.8f, 0.6f, 0.4f, 0.2f)

        fun rollSlices(beatFrames: Int): IntArray {
            val half = (beatFrames / 2).coerceAtLeast(1)
            val quarter = (beatFrames / 4).coerceAtLeast(1)
            val eighth = (beatFrames / 8).coerceAtLeast(1)
            return intArrayOf(half, half, quarter, quarter) + IntArray(8) { eighth }
        }

        fun brake(sampleRate: Int, channels: Int, durationMs: Int): DjVarispeed =
            DjVarispeed(sampleRate, channels, (durationMs.toLong() * sampleRate / 1_000L).toInt().coerceAtLeast(1), roll = false, startMediaUs = 0L)

        fun roll(sampleRate: Int, channels: Int, beatMs: Double, startMediaUs: Long, heardMediaUs: Long): DjVarispeed =
            DjVarispeed(
                sampleRate, channels, (beatMs * sampleRate / 1_000.0).toInt().coerceAtLeast(8),
                roll = true, startMediaUs = startMediaUs, heardMediaUs = heardMediaUs,
            )
    }
}

/**
 * Row 2345 (owner 2026-12-29: «las transiciones DJ las hace mejor en el reproductor de Windows que en Android»): a song read at the
 * speed of a turntable that stops or starts. Between two samples it used to draw a straight line, which left a harsh copy of its highs
 * only 25 dB under them; now it draws the wave itself (a windowed sinc), as Aura for PC does. Never faster than 1, so nothing folds.
 */
internal object DjPlatter {
    /** Samples on each side, and steps between two of them. */
    private const val HALF = 8
    private const val STEPS = 512

    private val kernel = FloatArray(HALF * STEPS + 2) { i ->
        val x = i.toDouble() / STEPS
        val w = (x / HALF).coerceAtMost(1.0)
        val window = 0.42 + 0.5 * cos(PI * w) + 0.08 * cos(2 * PI * w)
        (if (i == 0) 1.0 else sin(PI * x) / (PI * x) * window).toFloat()
    }

    /** Channel [c] of [buf], interleaved, at frame [at]; [last]: the newest frame there is. */
    fun read(buf: FloatArray, channels: Int, c: Int, at: Double, last: Int): Float {
        val i = at.toInt().coerceAtMost(last)
        val f = (at - i).toFloat()
        // The wave needs what comes after it: until the turntable is that far behind, the straight line, and then little by little.
        val share = ((last - i - HALF).toFloat() / HALF).coerceIn(0f, 1f)
        val line = if (share < 1f) buf[i * channels + c] * (1f - f) + buf[(i + 1).coerceAtMost(last) * channels + c] * f else 0f
        if (share == 0f) return line
        var wave = 0f
        for (k in 1 - HALF..HALF) {
            if (i + k < 0) continue
            val x = abs(k - f) * STEPS
            val t = x.toInt()
            wave += buf[(i + k) * channels + c] * (kernel[t] + (kernel[t + 1] - kernel[t]) * (x - t))
        }
        return line * (1f - share) + wave * share
    }
}
