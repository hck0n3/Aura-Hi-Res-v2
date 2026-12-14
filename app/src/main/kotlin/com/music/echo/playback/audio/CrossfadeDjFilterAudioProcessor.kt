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
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tanh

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
 *    [RAMP_SECONDS]; the filter keeps running until the dry side is back at full. A stream armed with [armForStart]
 *    before it starts (the incoming player, before it decodes) is filtered from its first sample; any other flush
 *    (a skip or seek) starts dry and ramps.
 *  - The high-pass can push a loud song's peaks past full scale (~1.85 on a bass-heavy master), and the EQ's native
 *    limiter does not always run after it (EQ off with no other effect, or the engine unavailable). So, in float and
 *    16-bit alike, the filtered side goes through a soft knee that starts at the app's -1 dBTP ceiling
 *    ([CrossfadeMath.LIMITED_PEAK_LINEAR], row 912) and approaches full scale without reaching it: anything at or
 *    under the ceiling passes unchanged; above it, peaks are shaped toward full scale, never hard-clipped. The dry side
 *    is never touched.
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

    /** Set when the filter is armed for a stream that has not started yet; cleared by its first audio. */
    @Volatile private var armedForStart = false

    /** Fade loop (main thread): filter this player at [cutoff] Hz, ramping in from wherever it is. */
    fun sweep(type: FilterType, cutoff: Float) {
        cutoffHz = cutoff
        filterType = type
    }

    /**
     * Incoming-player setup (main thread), before the player decodes anything: its stream starts already filtered.
     * Only this makes a flush start fully wet; any other flush (a seek, a skip) restarts from dry and ramps.
     */
    fun armForStart(type: FilterType, cutoff: Float) {
        sweep(type, cutoff)
        armedForStart = true
    }

    /** Fade loop (main thread): ramp back to dry, then to the zero-copy bypass. */
    fun stop() {
        armedForStart = false
        filterType = FilterType.OFF
    }

    // Audio thread only.
    private var passThrough: ByteBuffer? = null
    private var running = false
    private var wet = 0.0 // share of the filtered signal in the output, 0..1
    private var appliedType = FilterType.OFF
    private var appliedCutoff = -1f
    private var state = DoubleArray(0) // per channel: s1 x1 x2 y1 y2, s2 x1 x2 y1 y2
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
        if (frames == 0 || state.size != channels * STATE_PER_CHANNEL) {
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
        armedForStart = false // the armed stream has started: later flushes ramp from dry
        inputBuffer.order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        if (!running) {
            for (c in 0 until channels) prime(c, read(inputBuffer, start + c * bytesPerSample, isFloat), type)
            running = true
        }
        val target = if (requested == FilterType.OFF) 0.0 else 1.0
        val step = 1.0 / (RAMP_SECONDS * format.sampleRate)
        var mix = wet
        val size = frames * frameBytes
        val out = replaceOutputBuffer(size)
        var pos = start
        for (f in 0 until frames) {
            mix = if (mix < target) minOf(target, mix + step) else maxOf(target, mix - step)
            for (c in 0 until channels) {
                val x = read(inputBuffer, pos, isFloat)
                val y = x + mix * (softLimit(process(c, x)) - x)
                if (isFloat) {
                    out.putFloat(y.toFloat())
                } else {
                    // Dry (in range) and the soft-limited filtered side (under full scale) mix to an in-range sample:
                    // the clamp is a guard that no sample reaches.
                    out.putShort((y * PCM16_SCALE).roundToInt().coerceIn(-32768, 32767).toShort())
                }
                pos += bytesPerSample
            }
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
        // Only a stream armed before it started begins filtered (nothing dry leaks before it); any other flush, such as
        // a seek or a skip mid-fade, restarts from dry and ramps.
        wet = if (armedForStart && filterType != FilterType.OFF) 1.0 else 0.0
        val size = inputAudioFormat.channelCount.coerceAtLeast(0) * STATE_PER_CHANNEL
        if (state.size != size) state = DoubleArray(size) else state.fill(0.0)
    }

    override fun onReset() {
        passThrough = null
        running = false
        wet = 0.0
        armedForStart = false
        filterType = FilterType.OFF
        state = DoubleArray(0)
    }

    private fun read(buffer: ByteBuffer, index: Int, isFloat: Boolean): Double =
        if (isFloat) buffer.getFloat(index).toDouble() else buffer.getShort(index) / PCM16_SCALE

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

        /** Where the knee starts: the app's -1 dBTP ceiling (row 912). At or under it, nothing changes. */
        internal val KNEE = CrossfadeMath.LIMITED_PEAK_LINEAR.toDouble()

        /** What the knee approaches and never reaches: 16-bit full scale (32767), the same in float. */
        internal const val TOP = 32767.0 / PCM16_SCALE

        private val KNEE_WIDTH = TOP - KNEE

        /**
         * Filtered side, float and 16-bit alike: unchanged up to [KNEE], then a tanh knee (slope 1 where it starts, so
         * no corner) toward [TOP]. Memoryless: no lookahead, no latency, nothing kept between samples.
         */
        internal fun softLimit(v: Double): Double {
            val a = abs(v)
            if (a <= KNEE) return v
            val limited = KNEE + KNEE_WIDTH * tanh((a - KNEE) / KNEE_WIDTH)
            return if (v < 0.0) -limited else limited
        }
    }
}
