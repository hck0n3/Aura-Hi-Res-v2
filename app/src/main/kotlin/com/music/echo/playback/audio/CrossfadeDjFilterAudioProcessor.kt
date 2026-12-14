package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import iad1tya.echo.music.playback.CrossfadeMath
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1180 («Transición DJ»): one per player. During a crossfade the fade loop sweeps a low-pass on the outgoing
 * song and a high-pass on the incoming one ([CrossfadeDjSweep]); the rest of the time it does nothing.
 *
 *  - Both sample domains Aura plays in: 16-bit PCM (media3's int16 chain) and 32-bit float (the sink's float
 *    takeover for hi-res and «Procesado en 32 bits»). Anything else leaves it inactive.
 *  - [armed] is read once per configure (= per track): it is false only under «Modo Fidelidad», and then the
 *    processor is not part of the pipeline at all. The «Transición DJ» switch is read by the fade loop.
 *  - Outside a fade the input is handed on as the output itself (same buffer, nothing copied, nothing computed):
 *    the downstream stage consumes it and the upstream one waits for it, as with any output buffer.
 *  - Never a jump between filtered and dry (review of row 1180): switching on or off crossfades dry↔filtered over
 *    [RAMP_SECONDS]; the filter keeps running until the dry side is back at full. A stream that starts (or restarts
 *    after a flush) while the filter is set is filtered from its first sample: the incoming player is armed before it
 *    decodes, and a skip or seek on it releases the filter before that flush (CrossfadeEngine).
 *  - The filtered side goes through a peak limiter ([limiterGain]) toward the app's -1 dBTP ceiling, float and
 *    16-bit alike: the high-pass can overshoot full scale and the EQ's native limiter does not always run after it.
 *    The dry side is never touched; NaN/infinite float input reads as 0.
 *  - No tempo, pitch or length change: one output frame per input frame.
 *
 * Adapted from maxrave-dev/core@a2fcc46f (GPL-3.0), media/media3/.../audio/CrossfadeFilterAudioProcessor.kt and
 * BiquadFilter.kt: two cascaded RBJ Butterworth biquads (24 dB/octave). Changes: float input, any channel count,
 * zero-copy bypass and the dry↔filtered ramps.
 */
@UnstableApi
class CrossfadeDjFilterAudioProcessor(private val armed: () -> Boolean) : BaseAudioProcessor() {

    enum class FilterType { OFF, LOW_PASS, HIGH_PASS }

    @Volatile private var filterType = FilterType.OFF
    @Volatile private var cutoffHz = CrossfadeDjSweep.LOW_PASS_START_HZ

    /**
     * Fade loop and incoming-player setup (main thread): filter this player at [cutoff] Hz. Mid-stream it ramps in
     * from dry; a stream that starts (or restarts after a flush) while it is set is filtered from its first sample.
     */
    fun sweep(type: FilterType, cutoff: Float) {
        cutoffHz = cutoff
        filterType = type
    }

    /** Fade loop (main thread): ramp back to dry, then to the zero-copy bypass. */
    fun stop() {
        filterType = FilterType.OFF
    }

    // Audio thread only.
    private var passThrough: ByteBuffer? = null
    private var running = false
    private var wet = 0.0 // share of the filtered signal in the output, 0..1
    private var appliedType = FilterType.OFF
    private var appliedCutoff = -1f
    private var state = DoubleArray(0) // per channel: s1 x1 x2 y1 y2, s2 x1 x2 y1 y2
    private var dryFrame = DoubleArray(0)
    private var wetFrame = DoubleArray(0)
    private var limiterPeak = 0.0 // held/decaying peak of the filtered side, all channels linked
    private var limiterHold = 0 // frames left before limiterPeak may decay
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) return AudioProcessor.AudioFormat.NOT_SET
        if (!armed()) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val requested = filterType
        val format = inputAudioFormat
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val channels = format.channelCount
        val frameBytes = bytesPerSample * channels
        val frames = if (frameBytes > 0) inputBuffer.remaining() / frameBytes else 0
        val idle = requested == FilterType.OFF && (!running || wet <= 0.0)
        if (idle) {
            running = false
            wet = 0.0
            passThrough = inputBuffer
            return
        }
        if (frames == 0 || state.size != channels * STATE_PER_CHANNEL || wetFrame.size != channels) {
            passThrough = inputBuffer
            return
        }
        // While ramping out, the last filter keeps running so the filtered side fades instead of stopping.
        val type = if (requested == FilterType.OFF) appliedType else requested
        val cutoff = if (requested == FilterType.OFF) appliedCutoff else cutoffHz
        if (!running || type != appliedType || cutoff != appliedCutoff) {
            design(type, cutoff, format.sampleRate)
            appliedType = type
            appliedCutoff = cutoff
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        if (!running) {
            for (c in 0 until channels) prime(c, read(inputBuffer, start + c * bytesPerSample, isFloat), type)
            limiterPeak = 0.0
            limiterHold = 0
            running = true
        }
        val target = if (requested == FilterType.OFF) 0.0 else 1.0
        val step = 1.0 / (RAMP_SECONDS * format.sampleRate)
        val holdFrames = (format.sampleRate / CrossfadeDjSweep.HIGH_PASS_END_HZ).roundToInt()
        val release = exp(-1.0 / (RAMP_SECONDS * format.sampleRate))
        var mix = wet
        val size = frames * frameBytes
        val out = replaceOutputBuffer(size)
        var pos = start
        for (f in 0 until frames) {
            mix = if (mix < target) minOf(target, mix + step) else maxOf(target, mix - step)
            var peak = 0.0
            for (c in 0 until channels) {
                val x = read(inputBuffer, pos + c * bytesPerSample, isFloat)
                val w = process(c, x)
                dryFrame[c] = x
                wetFrame[c] = w
                peak = maxOf(peak, abs(w))
            }
            val gain = limiterGain(peak, holdFrames, release)
            for (c in 0 until channels) {
                val x = dryFrame[c]
                val y = x + mix * (wetFrame[c] * gain - x)
                if (isFloat) {
                    out.putFloat(y.toFloat())
                } else {
                    // Dry (in range) and the limited filtered side (at most the ceiling) mix to an in-range sample:
                    // the clamp is a guard that no sample reaches.
                    out.putShort((y * PCM16_SCALE).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
            pos += frameBytes
        }
        wet = mix
        if (requested == FilterType.OFF && mix <= 0.0) running = false
        inputBuffer.position(start + size)
        out.flip()
    }

    override fun getOutput(): ByteBuffer {
        val alias = passThrough
        if (alias != null) {
            passThrough = null
            return alias
        }
        return super.getOutput()
    }

    override fun isEnded(): Boolean = passThrough == null && super.isEnded()

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        passThrough = null
        running = false
        // A flush while the filter is set keeps it filtered: the incoming stream armed before it starts, and a flush
        // mid-sweep that is not a song change (a speed change drains the sink, an output-device switch) would
        // otherwise drop to dry and ramp back (a bass thump / treble burst). A skip or seek on the incoming player
        // releases the filter first (CrossfadeEngine), so that flush finds it OFF. The biquads restart from the
        // signal level (prime) on the next block.
        wet = if (filterType != FilterType.OFF) 1.0 else 0.0
        limiterPeak = 0.0
        limiterHold = 0
        val channels = inputAudioFormat.channelCount.coerceAtLeast(0)
        val size = channels * STATE_PER_CHANNEL
        if (state.size != size) state = DoubleArray(size) else state.fill(0.0)
        if (wetFrame.size != channels) {
            dryFrame = DoubleArray(channels)
            wetFrame = DoubleArray(channels)
        }
    }

    override fun onReset() {
        passThrough = null
        running = false
        wet = 0.0
        filterType = FilterType.OFF
        state = DoubleArray(0)
        dryFrame = DoubleArray(0)
        wetFrame = DoubleArray(0)
        limiterPeak = 0.0
        limiterHold = 0
    }

    /** A NaN or infinite float sample reads as 0, so it can never latch into the biquad memory. */
    private fun read(buffer: ByteBuffer, index: Int, isFloat: Boolean): Double {
        if (!isFloat) return buffer.getShort(index) / PCM16_SCALE
        val v = buffer.getFloat(index)
        return if (v.isFinite()) v.toDouble() else 0.0
    }

    /**
     * Peak limiter on the filtered side, float and 16-bit alike (review 3 of row 1180). The high-pass can push a loud
     * song's peaks past full scale (~1.85 on a bass-heavy master), and the EQ's native limiter does not always run
     * after this filter. Instead of shaping each sample (soft clipping, which distorts), the whole frame is turned
     * down by `ceiling / peak`, so the waveform keeps its shape:
     *  - attack is instant (no lookahead): the frame that peaks is already scaled to at most the ceiling, so no sample
     *    ever reaches full scale;
     *  - the peak is held for [holdFrames] = one period of 20 Hz ([CrossfadeDjSweep.HIGH_PASS_END_HZ], the lowest
     *    frequency the sweep lets through), so the gain does not ripple inside a bass cycle (that would be distortion
     *    again);
     *  - then it releases with the same 100 ms time constant as the dry/filtered ramps ([RAMP_SECONDS]): slow enough
     *    not to pump on bass, fast enough to give the level back within the fade.
     * While the held peak is at or under the app's -1 dBTP ceiling ([CEILING], row 912) the gain is exactly 1: a song
     * that never overshoots passes unchanged.
     */
    private fun limiterGain(peak: Double, holdFrames: Int, release: Double): Double {
        if (peak >= limiterPeak) {
            limiterPeak = peak
            limiterHold = holdFrames
        } else if (limiterHold > 0) {
            limiterHold--
        } else {
            limiterPeak = maxOf(peak, limiterPeak * release)
        }
        return if (limiterPeak > CEILING) CEILING / limiterPeak else 1.0
    }

    /** RBJ cookbook, Q = Butterworth; both cascaded stages share the coefficients. */
    private fun design(type: FilterType, cutoff: Float, sampleRate: Int) {
        val fc = cutoff.coerceIn(20f, sampleRate / 2f - 1f)
        val omega = 2.0 * PI * fc / sampleRate
        val cosW = cos(omega)
        val alpha = sin(omega) / (2.0 * BUTTERWORTH_Q)
        val a0 = 1.0 + alpha
        if (type == FilterType.HIGH_PASS) {
            b0 = (1.0 + cosW) / 2.0 / a0
            b1 = -(1.0 + cosW) / a0
        } else {
            b0 = (1.0 - cosW) / 2.0 / a0
            b1 = (1.0 - cosW) / a0
        }
        b2 = b0
        a1 = -2.0 * cosW / a0
        a2 = (1.0 - alpha) / a0
    }

    /** Start in steady state for a constant [x] (the filtered side begins where a held sample would settle). */
    private fun prime(channel: Int, x: Double, type: FilterType) {
        val i = channel * STATE_PER_CHANNEL
        val y = if (type == FilterType.LOW_PASS) x else 0.0
        state[i] = x; state[i + 1] = x; state[i + 2] = y; state[i + 3] = y
        state[i + 4] = y; state[i + 5] = y; state[i + 6] = y; state[i + 7] = y
    }

    private fun process(channel: Int, x: Double): Double {
        val s = state
        val i = channel * STATE_PER_CHANNEL
        val mid = b0 * x + b1 * s[i] + b2 * s[i + 1] - a1 * s[i + 2] - a2 * s[i + 3]
        s[i + 1] = s[i]; s[i] = x
        s[i + 3] = s[i + 2]; s[i + 2] = mid
        val out = b0 * mid + b1 * s[i + 4] + b2 * s[i + 5] - a1 * s[i + 6] - a2 * s[i + 7]
        s[i + 5] = s[i + 4]; s[i + 4] = mid
        s[i + 7] = s[i + 6]; s[i + 6] = out
        return out
    }

    companion object {
        /** Dry↔filtered crossfade when the filter is switched on or off (review of row 1180: 50-100 ms). */
        const val RAMP_SECONDS = 0.1
        private const val STATE_PER_CHANNEL = 8
        private const val BUTTERWORTH_Q = 0.7071067811865476
        private const val PCM16_SCALE = 32768.0

        /** The most the filtered side puts out: the app's -1 dBTP ceiling (row 912). */
        internal val CEILING = CrossfadeMath.LIMITED_PEAK_LINEAR.toDouble()
    }
}
