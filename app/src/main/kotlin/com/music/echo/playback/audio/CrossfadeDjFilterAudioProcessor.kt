package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1180 («Transición DJ»): one per player. During a crossfade the fade loop sweeps a low-pass on the outgoing
 * song and a high-pass on the incoming one ([CrossfadeDjSweep]); the rest of the time it does nothing.
 *
 *  - Both sample domains Aura plays in: 16-bit PCM (media3's int16 chain) and 32-bit float (the sink's float
 *    takeover for hi-res and «Procesado en 32 bits»). Anything else leaves it inactive.
 *  - [armed] is read once per configure (= per track): with «Transición DJ», crossfade or «Modo Fidelidad» saying
 *    no, the processor is not part of the pipeline at all.
 *  - Armed but outside a fade, the input is handed on as the output itself (same buffer, nothing copied, nothing
 *    computed): the downstream stage consumes it and the upstream one waits for it, as with any output buffer.
 *  - No tempo, pitch or length change: one output frame per input frame.
 *
 * Adapted from maxrave-dev/core@a2fcc46f (GPL-3.0), media/media3/.../audio/CrossfadeFilterAudioProcessor.kt and
 * BiquadFilter.kt: two cascaded RBJ Butterworth biquads (24 dB/octave). Changes: float input, any channel count,
 * zero-copy bypass, and the filter starts from the signal's own level so switching it on does not click.
 */
@UnstableApi
class CrossfadeDjFilterAudioProcessor(private val armed: () -> Boolean) : BaseAudioProcessor() {

    enum class FilterType { OFF, LOW_PASS, HIGH_PASS }

    @Volatile private var filterType = FilterType.OFF
    @Volatile private var cutoffHz = CrossfadeDjSweep.LOW_PASS_START_HZ

    /** Fade loop (main thread): filter this player at [cutoff] Hz. */
    fun sweep(type: FilterType, cutoff: Float) {
        cutoffHz = cutoff
        filterType = type
    }

    /** Fade loop (main thread): back to the zero-copy bypass. */
    fun stop() {
        filterType = FilterType.OFF
    }

    // Audio thread only.
    private var passThrough: ByteBuffer? = null
    private var running = false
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
        val type = filterType
        val format = inputAudioFormat
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val channels = format.channelCount
        val frameBytes = bytesPerSample * channels
        val frames = if (frameBytes > 0) inputBuffer.remaining() / frameBytes else 0
        if (type == FilterType.OFF || frames == 0 || state.size != channels * STATE_PER_CHANNEL) {
            running = false
            passThrough = inputBuffer
            return
        }
        val cutoff = cutoffHz
        if (!running || type != appliedType || cutoff != appliedCutoff) {
            design(type, cutoff, format.sampleRate)
            appliedType = type
            appliedCutoff = cutoff
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        if (!running) {
            for (c in 0 until channels) prime(c, read(inputBuffer, start + c * bytesPerSample, isFloat), type)
            running = true
        }
        val size = frames * frameBytes
        val out = replaceOutputBuffer(size)
        var pos = start
        for (f in 0 until frames) {
            for (c in 0 until channels) {
                val y = process(c, read(inputBuffer, pos, isFloat))
                if (isFloat) {
                    out.putFloat(y.toFloat())
                } else {
                    out.putShort((y * PCM16_SCALE).roundToInt().coerceIn(-32768, 32767).toShort())
                }
                pos += bytesPerSample
            }
        }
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
        val size = inputAudioFormat.channelCount.coerceAtLeast(0) * STATE_PER_CHANNEL
        if (state.size != size) state = DoubleArray(size) else state.fill(0.0)
    }

    override fun onReset() {
        passThrough = null
        running = false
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

    /** Start in steady state for a constant [x] so the first filtered sample continues the unfiltered ones. */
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

    private companion object {
        const val STATE_PER_CHANNEL = 8
        const val BUTTERWORTH_Q = 0.7071067811865476
        const val PCM16_SCALE = 32768.0
    }
}
