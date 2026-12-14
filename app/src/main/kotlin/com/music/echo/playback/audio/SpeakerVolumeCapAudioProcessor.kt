package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/**
 * Row 1229: the phone-speaker volume cap ([SpeakerVolumeCap]), one per player, LAST in both sink routes (after the
 * equalizer and its -1 dBTP limiter), so the cut is exactly the dB the controller measured, whatever the stages before
 * it do with the level.
 *
 *  - Both sample domains Aura plays in: 16-bit PCM (media3's int16 chain) and 32-bit float (the sink's float takeover).
 *    Anything else leaves it inactive. Never «Modo Fidelidad»-gated: the owner wants it always on.
 *  - [targetGain] (a volatile field of the service) is read once per block. At gain 1 the input is handed on as the
 *    output itself (same buffer, nothing copied, nothing computed): bit-identical, zero cost.
 *  - A change of gain ramps per frame, at most 1 / ([RAMP_SECONDS] · sample rate) per frame (full scale in 50 ms), all
 *    channels together: no click, no zipper. A stream that starts after a reset begins at the target itself.
 *  - The gain is never above 1, so it can never clip; one output frame per input frame.
 */
@UnstableApi
class SpeakerVolumeCapAudioProcessor(private val targetGain: () -> Float) : BaseAudioProcessor() {

    // Audio thread only.
    private var passThrough: ByteBuffer? = null
    private var gain = 1.0
    private var primed = false

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val target = SpeakerVolumeCap.sanitize(targetGain()).toDouble()
        if (!primed) {
            gain = target
            primed = true
        }
        if (gain >= 1.0 && target >= 1.0) {
            gain = 1.0
            passThrough = inputBuffer
            return
        }
        val format = inputAudioFormat
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val channels = format.channelCount
        val frameBytes = bytesPerSample * channels
        val frames = if (frameBytes > 0) inputBuffer.remaining() / frameBytes else 0
        if (frames == 0) {
            passThrough = inputBuffer
            return
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        val size = frames * frameBytes
        val step = 1.0 / (RAMP_SECONDS * format.sampleRate)
        val out = replaceOutputBuffer(size)
        var g = gain
        var pos = start
        for (f in 0 until frames) {
            g = if (g < target) minOf(target, g + step) else maxOf(target, g - step)
            for (c in 0 until channels) {
                if (isFloat) {
                    out.putFloat((inputBuffer.getFloat(pos) * g).toFloat())
                } else {
                    // |sample · g| <= 32768 with g <= 1: the clamp is a guard that no sample reaches.
                    out.putShort((inputBuffer.getShort(pos) * g).roundToInt().coerceIn(-32768, 32767).toShort())
                }
                pos += bytesPerSample
            }
        }
        gain = g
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

    // A flush (seek, track change, sink drain) keeps the gain: the level carries on where it was.
    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        passThrough = null
    }

    override fun onReset() {
        passThrough = null
        gain = 1.0
        primed = false
    }

    companion object {
        /** Full-scale gain change takes this long; a 6 dB cut (1 → 0.5) about half of it. */
        const val RAMP_SECONDS = 0.05
    }
}
