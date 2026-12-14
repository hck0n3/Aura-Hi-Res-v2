package iad1tya.echo.music.playback.audio

import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import timber.log.Timber
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.tan

/**
 * Row 1200 («Recuperar agudos», like Sony's DSEE): one per player. When the user switches it on and the track comes from a
 * lossy codec, it measures the codec's low-pass cutoff ONCE per track and, only if there is a real band missing below
 * [ENGAGE_BELOW_HZ], adds estimated treble above that cutoff. The added content was not in the file.
 *
 *  - Both sample domains of Aura's chains: 16-bit PCM and 32-bit float (same as [CrossfadeDjFilterAudioProcessor]).
 *    Anything else (24/32-bit integer: hi-res, lossless) leaves it inactive.
 *  - [fidelity] is read once per configure (= per track): under «Modo Fidelidad» it is not in the pipeline at all. It is
 *    read again on every block together with [switchOn], so turning either on mid-song ramps the effect out.
 *  - The source codec comes from the decoder's input format ([onSourceFormat], main thread). Only a known lossy codec
 *    ([LOSSY_MIME_TYPES]) is measured; FLAC, ALAC, WAV/raw PCM or anything unknown is passed through untouched.
 *  - Outside its effect (switched off, lossless or unknown source, measuring, full band) the input is handed on as the
 *    output itself: same buffer, nothing copied, nothing written, bit-exact. Measuring only reads the buffer.
 *  - Cutoff detection: [CodecCutoffDetector], [ANALYSIS_FRAMES] FFT frames of non-silent audio, once per track, cached
 *    until the decoder reports a new source. Never continuous.
 *  - Generator (time domain, per sample): the top octave still present ([fc/2, fc], 4th-order Butterworth high-pass) is
 *    squared and divided by its own peak envelope. Squaring makes exactly the sums of the band's frequencies (the
 *    octave above the cutoff) and their differences (below fc/2); the envelope division keeps the level proportional to
 *    the input (|s²/env| <= |s|, so it can never blow up). An 8th-order high-pass at fc removes the differences and the
 *    DC, a one-pole low-pass at fc gives the new band a falling slope, and it is mixed in at [MIX_GAIN].
 *  - Never a jump: on/off crossfades over [RAMP_SECONDS]. Never a clip: a lookahead limiter turns down ONLY the added
 *    treble, never the music, so no sample passes the dry signal's own peak (or the -1 dBTP ceiling, whichever is higher)
 *    and nothing reaches full scale. NaN/infinite float input reads as 0 and never enters a filter.
 *  - No tempo, pitch or length change: one output frame per input frame.
 *
 * Written for Aura (no third-party code). The topology (band-pass the top octave, nonlinearity, high-pass, mix low) is
 * the classic time-domain treble exciter / bandwidth extension.
 */
@UnstableApi
class HighFrequencyRestorationAudioProcessor(
    private val fidelity: () -> Boolean,
    private val switchOn: () -> Boolean,
) : BaseAudioProcessor() {

    /** What the processor is doing, for the log and the tests. Written by the audio thread. */
    enum class State { OFF, FIDELITY, NOT_LOSSY, MEASURING, ENGAGED, FULL_BAND, NO_CUTOFF, CUTOFF_TOO_LOW }

    @Volatile private var sourceMime: String? = null
    @Volatile private var sourceGeneration = 0

    @Volatile var state: State = State.OFF
        private set

    /** The cutoff measured for the current track in Hz, 0 while unknown. Written by the audio thread. */
    @Volatile var measuredCutoffHz: Int = 0
        private set

    /**
     * Main thread (AnalyticsListener.onAudioInputFormatChanged): the decoder started a new stream. The cutoff is measured
     * again for it; until then the effect ramps out.
     */
    fun onSourceFormat(sampleMimeType: String?) {
        sourceMime = sampleMimeType
        sourceGeneration++
    }

    // Audio thread only.
    private var passThrough: ByteBuffer? = null
    private var seenGeneration = -1
    private var detector: CodecCutoffDetector? = null
    private var decision: State? = null // ENGAGED, FULL_BAND, NO_CUTOFF or CUTOFF_TOO_LOW once measured for this source
    private var cutoffHz = 0 // the decided cutoff when engaged, else 0
    private var running = false
    private var appliedCutoff = 0
    private var mix = 0.0 // share of the added treble in the output, 0..1
    private var lastLoggedState: State? = null
    private var lastLoggedCutoff = -1
    private var lastLoggedMime: String? = null
    private var lastLine: String? = null

    private val hpSource = DoubleArray(5)
    private val lpSource = DoubleArray(5)
    private var useSourceLowPass = false
    private val hpPost = DoubleArray(5)
    private var lpB0 = 0.0
    private var lpA1 = 0.0
    private var envelopeRelease = 0.0
    private var state0 = DoubleArray(0) // per channel, see STATE_PER_CHANNEL

    private var dryBlock = DoubleArray(0)
    private var addBlock = DoubleArray(0)
    private var gainBlock = DoubleArray(0)
    private var dryPeak = 0.0
    private var dryPeakHold = 0
    private var limiterGain = 1.0
    private var limiterGainHold = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        if (inputAudioFormat.channelCount <= 0 || inputAudioFormat.sampleRate <= 0) return AudioProcessor.AudioFormat.NOT_SET
        if (fidelity()) return AudioProcessor.AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val format = inputAudioFormat
        val isFloat = format.encoding == C.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val channels = format.channelCount
        val frameBytes = bytesPerSample * channels
        val frames = if (frameBytes > 0) inputBuffer.remaining() / frameBytes else 0

        val generation = sourceGeneration
        if (generation != seenGeneration) {
            seenGeneration = generation
            detector = null
            decision = null
            cutoffHz = 0
            measuredCutoffHz = 0
        }
        val wanted = switchOn()
        val paused = fidelity()
        val mime = sourceMime
        val lossy = mime != null && mime in LOSSY_MIME_TYPES
        if (wanted && !paused && lossy && decision == null && frames > 0) {
            measure(inputBuffer, frames, channels, bytesPerSample, isFloat, format.sampleRate)
        }
        val newState = when {
            !wanted -> State.OFF
            paused -> State.FIDELITY
            !lossy -> State.NOT_LOSSY
            else -> decision ?: State.MEASURING
        }
        state = newState
        log(newState)

        // Engaged only on a decided cutoff, and a new cutoff only after the previous one has ramped out.
        val engage = newState == State.ENGAGED && cutoffHz > 0 && (!running || appliedCutoff == cutoffHz)
        val target = if (engage) 1.0 else 0.0
        if (target == 0.0 && (!running || mix <= 0.0)) {
            running = false
            mix = 0.0
            passThrough = inputBuffer
            return
        }
        if (frames == 0 || state0.size != channels * STATE_PER_CHANNEL) {
            passThrough = inputBuffer
            return
        }
        if (!running) {
            design(cutoffHz, format.sampleRate)
            appliedCutoff = cutoffHz
            state0.fill(0.0)
            resetLimiter()
            running = true
        }
        process(inputBuffer, frames, channels, bytesPerSample, isFloat, format.sampleRate, target)
    }

    private fun measure(buffer: ByteBuffer, frames: Int, channels: Int, bytesPerSample: Int, isFloat: Boolean, sampleRate: Int) {
        val d = detector?.takeIf { it.sampleRate == sampleRate } ?: CodecCutoffDetector(sampleRate).also { detector = it }
        // Read through a view: the buffer itself goes on untouched (position, limit and byte order).
        val view = buffer.duplicate().order(ByteOrder.nativeOrder())
        var pos = view.position()
        val norm = 1.0 / channels
        for (f in 0 until frames) {
            var sum = 0.0
            for (c in 0 until channels) {
                sum += read(view, pos, isFloat)
                pos += bytesPerSample
            }
            if (d.add(sum * norm)) break
        }
        if (!d.done) return
        val cutoff = d.cutoffHz()
        detector = null
        measuredCutoffHz = cutoff ?: 0
        val decided = decide(cutoff)
        decision = decided
        cutoffHz = if (decided == State.ENGAGED && cutoff != null) cutoff else 0
    }

    private fun process(
        inputBuffer: ByteBuffer,
        frames: Int,
        channels: Int,
        bytesPerSample: Int,
        isFloat: Boolean,
        sampleRate: Int,
        target: Double,
    ) {
        inputBuffer.order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        val size = frames * bytesPerSample * channels
        val samples = frames * channels
        if (dryBlock.size < samples) {
            dryBlock = DoubleArray(samples)
            addBlock = DoubleArray(samples)
        }
        if (gainBlock.size < frames) gainBlock = DoubleArray(frames)
        val hold = (sampleRate / HOLD_LOWEST_HZ).roundToInt()
        val release = exp(-1.0 / (RAMP_SECONDS * sampleRate))
        var pos = start
        var i = 0
        for (f in 0 until frames) {
            var peakDry = 0.0
            val first = i
            for (c in 0 until channels) {
                val x = read(inputBuffer, pos, isFloat)
                dryBlock[i] = x
                addBlock[i] = MIX_GAIN * generate(c, x)
                peakDry = maxOf(peakDry, abs(x))
                i++
                pos += bytesPerSample
            }
            val threshold = threshold(peakDry, hold, release)
            var gain = 1.0
            for (k in first until i) gain = minOf(gain, requiredGain(dryBlock[k], addBlock[k], threshold))
            gainBlock[f] = gain
        }
        limit(frames, sampleRate, hold, release)
        val step = 1.0 / (RAMP_SECONDS * sampleRate)
        var m = mix
        val out = replaceOutputBuffer(size)
        i = 0
        for (f in 0 until frames) {
            m = if (m < target) minOf(target, m + step) else maxOf(target, m - step)
            val g = m * gainBlock[f]
            for (c in 0 until channels) {
                val y = dryBlock[i] + g * addBlock[i]
                i++
                if (isFloat) {
                    out.putFloat(y.toFloat())
                } else {
                    // In range by construction (the limiter keeps |y| at or under the dry peak or 32767): a guard only.
                    out.putShort((y * PCM16_SCALE).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        mix = m
        if (target == 0.0 && m <= 0.0) running = false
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
        // A seek keeps the track's measured cutoff (same file); the added treble ramps back in from silence.
        passThrough = null
        running = false
        mix = 0.0
        val size = inputAudioFormat.channelCount.coerceAtLeast(0) * STATE_PER_CHANNEL
        if (state0.size != size) state0 = DoubleArray(size) else state0.fill(0.0)
        resetLimiter()
        if (detector?.sampleRate != inputAudioFormat.sampleRate) detector = null
    }

    override fun onReset() {
        passThrough = null
        running = false
        mix = 0.0
        seenGeneration = -1
        detector = null
        decision = null
        cutoffHz = 0
        measuredCutoffHz = 0
        state = State.OFF
        lastLoggedState = null
        lastLoggedCutoff = -1
        lastLoggedMime = null
        lastLine = null
        state0 = DoubleArray(0)
        dryBlock = DoubleArray(0)
        addBlock = DoubleArray(0)
        gainBlock = DoubleArray(0)
        resetLimiter()
    }

    /**
     * One INFO line per change of what the effect does, with the reason. No user data: only Hz and the codec type. The line
     * is only built on a change, so a steady state allocates nothing per block.
     */
    private fun log(s: State) {
        val mime = sourceMime
        if (s == lastLoggedState && measuredCutoffHz == lastLoggedCutoff && mime == lastLoggedMime) return
        lastLoggedState = s
        lastLoggedCutoff = measuredCutoffHz
        lastLoggedMime = mime
        val line = when (s) {
            State.OFF -> null
            State.FIDELITY -> "bypass: Fidelity mode"
            State.NOT_LOSSY -> "bypass: source is not a known lossy codec (${mime ?: "unknown"})"
            State.MEASURING -> null // ~1.4 s; the decision that follows is the one line per track
            State.ENGAGED -> "engaged: codec cutoff $measuredCutoffHz Hz (${mime ?: "unknown"})"
            State.FULL_BAND -> "bypass: full band, cutoff $measuredCutoffHz Hz (>= $ENGAGE_BELOW_HZ Hz), nothing missing (${mime ?: "unknown"})"
            State.NO_CUTOFF -> "bypass: no codec cutoff found, nothing missing (${mime ?: "unknown"})"
            State.CUTOFF_TOO_LOW -> "bypass: codec cutoff $measuredCutoffHz Hz is below $ENGAGE_FROM_HZ Hz (${mime ?: "unknown"})"
        }
        if (line != null && line != lastLine) Timber.tag(TAG).i("%s", line)
        lastLine = line
    }

    /** A NaN or infinite float sample reads as 0, so it can never latch into a filter or the detector. */
    private fun read(buffer: ByteBuffer, index: Int, isFloat: Boolean): Double {
        if (!isFloat) return buffer.getShort(index) / PCM16_SCALE
        val v = buffer.getFloat(index)
        return if (v.isFinite()) v.toDouble() else 0.0
    }

    /**
     * Largest share (0..1) of the added treble [add] that keeps the output of this sample at or under [threshold]. The dry
     * sample [x] is never scaled: when the threshold is at or above |x| (always, unless a float input is already past
     * full scale) some share, at worst 0, fits.
     */
    private fun requiredGain(x: Double, add: Double, threshold: Double): Double {
        if (abs(x + add) <= threshold) return 1.0
        val room = if (add > 0.0) threshold - x else threshold + x
        return if (room <= 0.0) 0.0 else minOf(1.0, room / abs(add))
    }

    private fun resetLimiter() {
        dryPeak = 0.0
        dryPeakHold = 0
        limiterGain = 1.0
        limiterGainHold = 0
    }

    /**
     * The limiter's threshold for this frame: the dry signal's own held peak, never below the app's -1 dBTP ceiling
     * ([CrossfadeDjFilterAudioProcessor.CEILING], row 912) and never past 16-bit full scale
     * ([CrossfadeDjFilterAudioProcessor.TOP]); same rule as row 1180 (review 4): only what the effect ADDS is taken back.
     */
    private fun threshold(peakDry: Double, hold: Int, release: Double): Double {
        if (peakDry >= dryPeak) {
            dryPeak = peakDry
            dryPeakHold = hold
        } else if (dryPeakHold > 0) {
            dryPeakHold--
        } else {
            dryPeak = maxOf(peakDry, dryPeak * release)
        }
        return minOf(CrossfadeDjFilterAudioProcessor.TOP, maxOf(CrossfadeDjFilterAudioProcessor.CEILING, dryPeak))
    }

    /**
     * Run of the limiter's per-frame gains in [gainBlock], in place: the same lookahead-inside-the-block, hold and release
     * as row 1180 ([CrossfadeDjFilterAudioProcessor.ATTACK_SECONDS] before each peak, [HOLD_LOWEST_HZ] hold, [RAMP_SECONDS]
     * release). Here the gain scales only the added treble, so the music itself is never turned down.
     */
    private fun limit(frames: Int, sampleRate: Int, hold: Int, release: Double) {
        val attackFrames = (CrossfadeDjFilterAudioProcessor.ATTACK_SECONDS * sampleRate).roundToInt().coerceAtLeast(1)
        val attackStep = 1.0 / attackFrames
        var ahead = 1.0
        var aheadHold = 0
        for (f in frames - 1 downTo 0) {
            val need = gainBlock[f]
            if (need <= ahead) {
                ahead = need
                aheadHold = attackFrames
            } else if (aheadHold > 0) {
                aheadHold--
            } else {
                ahead = minOf(need, ahead + attackStep)
            }
            gainBlock[f] = ahead
        }
        for (f in 0 until frames) {
            val allowed = gainBlock[f]
            if (allowed <= limiterGain) {
                limiterGain = allowed
                limiterGainHold = hold
            } else if (limiterGainHold > 0) {
                limiterGainHold--
            } else {
                limiterGain = minOf(allowed, 1.0 - (1.0 - limiterGain) * release)
            }
            gainBlock[f] = limiterGain
        }
    }

    /** Designs the generator's filters for [cutoff] Hz at [sampleRate]. */
    private fun design(cutoff: Int, sampleRate: Int) {
        val nyquist = sampleRate / 2.0
        val fc = cutoff.toDouble().coerceIn(20.0, nyquist - 1.0)
        butterworth(hpSource, highPass = true, fc / 2.0, sampleRate)
        // The squared band reaches twice its top frequency: kept at or under a quarter of the sample rate, nothing it
        // makes can land above Nyquist and fold back down as an inharmonic tone.
        useSourceLowPass = sampleRate / 4.0 < fc
        if (useSourceLowPass) butterworth(lpSource, highPass = false, sampleRate / 4.0, sampleRate)
        butterworth(hpPost, highPass = true, fc, sampleRate)
        val k = tan(PI * fc / sampleRate)
        lpB0 = k / (1.0 + k)
        lpA1 = (k - 1.0) / (k + 1.0)
        envelopeRelease = exp(-1.0 / (ENVELOPE_RELEASE_SECONDS * sampleRate))
    }

    private fun generate(channel: Int, x: Double): Double {
        val s0 = state0
        val base = channel * STATE_PER_CHANNEL
        var s = biquad(hpSource, s0, base, x)
        s = biquad(hpSource, s0, base + 4, s)
        if (useSourceLowPass) {
            s = biquad(lpSource, s0, base + 8, s)
            s = biquad(lpSource, s0, base + 12, s)
        }
        val a = abs(s)
        var env = s0[base + ENV] * envelopeRelease
        if (a > env) env = a
        s0[base + ENV] = env
        var e = if (env > 0.0) s * s / env else 0.0
        e = biquad(hpPost, s0, base + 16, e)
        e = biquad(hpPost, s0, base + 20, e)
        e = biquad(hpPost, s0, base + 24, e)
        e = biquad(hpPost, s0, base + 28, e)
        val y = lpB0 * (e + s0[base + LP_X]) - lpA1 * s0[base + LP_Y]
        s0[base + LP_X] = e
        s0[base + LP_Y] = y
        return y
    }

    companion object {
        private const val TAG = "HighFreqRestore"

        /**
         * Decoder input formats this effect may act on: the lossy codecs Aura plays (YouTube Opus and AAC, local MP3 and
         * Ogg Vorbis). Everything else, lossless or unknown, is passed through untouched.
         */
        val LOSSY_MIME_TYPES: Set<String> = setOf(MimeTypes.AUDIO_OPUS, MimeTypes.AUDIO_AAC, MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_VORBIS)

        /**
         * Engaged only for a cutoff under 19 kHz. libopus codes YouTube's Opus in full band, whose top CELT band ends at
         * 20 kHz (celt/modes.c eband5ms, last edge 100 x 200 Hz; opus_encoder.c switches to full band above 12 kb/s for
         * stereo music): such a track measures ~20 kHz and is left alone. AAC at 128 kb/s stereo is cut near 16 kHz
         * (FFmpeg libavcodec/psymodel.h AAC_CUTOFF_FROM_BITRATE gives 16 000 Hz). 1 kHz below Opus's edge leaves room for
         * the detector's band resolution ([CodecCutoffDetector.BAND_HZ]).
         */
        const val ENGAGE_BELOW_HZ = 19_000

        /**
         * Engaged only for a cutoff at or above 10 kHz: the octave it is built from, [fc/2, fc], then starts at 5 kHz or
         * higher, the lower edge of the sibilance band Aura's own de-esser treats (cpp/superpowered/AuraDeEsser.h), so voice
         * formants below it never feed the generator.
         */
        const val ENGAGE_FROM_HZ = 10_000

        /**
         * Release of the generator's peak envelope. The source band starts at 5 kHz or higher ([ENGAGE_FROM_HZ] / 2): its
         * half period is 0.1 ms at most, and over 0.1 ms a 10 ms release falls by exp(-0.01) = 1 %, so the envelope does
         * not ripple inside a cycle (that would be one more modulation); short enough to follow a cymbal's decay.
         */
        const val ENVELOPE_RELEASE_SECONDS = 0.010

        /**
         * Level of the added band: +18 dB on the generator's output. Measured (HighFrequencyRestorationAudioProcessorTest,
         * noise falling 6 dB per octave, cut at 16 kHz, 44.1 and 48 kHz): the first synthetic kHz above the cutoff lands
         * about 6 dB under the last real kHz below it, i.e. mixed low, a little under a straight continuation of the
         * spectrum (the 6 dB margin is a choice: the owner wants it subtle). Never louder than the real content just below
         * the cutoff for slopes from -3 to -12 dB per octave (same test).
         */
        val MIX_GAIN = 10.0.pow(18.0 / 20.0)

        /** On/off crossfade, the same 100 ms as row 1180's dry/filtered ramps. */
        const val RAMP_SECONDS = 0.1

        /** The limiter holds a reduction for one period of 20 Hz: the dry peaks it protects ride on bass cycles. */
        const val HOLD_LOWEST_HZ = 20.0

        private const val PCM16_SCALE = 32768.0
        private const val BUTTERWORTH_Q = 0.7071067811865476

        // Per channel: 8 biquads x (x1 x2 y1 y2) = 32, then the envelope and the one-pole's x1/y1.
        private const val ENV = 32
        private const val LP_X = 33
        private const val LP_Y = 34
        private const val STATE_PER_CHANNEL = 35

        /** RBJ cookbook, Q = Butterworth: b0 b1 b2 a1 a2, normalised by a0. */
        private fun butterworth(into: DoubleArray, highPass: Boolean, fc: Double, sampleRate: Int) {
            val omega = 2.0 * PI * fc / sampleRate
            val cosW = cos(omega)
            val alpha = sin(omega) / (2.0 * BUTTERWORTH_Q)
            val a0 = 1.0 + alpha
            if (highPass) {
                into[0] = (1.0 + cosW) / 2.0 / a0
                into[1] = -(1.0 + cosW) / a0
            } else {
                into[0] = (1.0 - cosW) / 2.0 / a0
                into[1] = (1.0 - cosW) / a0
            }
            into[2] = into[0]
            into[3] = -2.0 * cosW / a0
            into[4] = (1.0 - alpha) / a0
        }

        /** Direct form I; [at] holds x1 x2 y1 y2. */
        private fun biquad(co: DoubleArray, st: DoubleArray, at: Int, x: Double): Double {
            val y = co[0] * x + co[1] * st[at] + co[2] * st[at + 1] - co[3] * st[at + 2] - co[4] * st[at + 3]
            st[at + 1] = st[at]
            st[at] = x
            st[at + 3] = st[at + 2]
            st[at + 2] = y
            return y
        }

        /** What a measured cutoff means: null = no codec cutoff found. */
        internal fun decide(cutoffHz: Int?): State = when {
            cutoffHz == null -> State.NO_CUTOFF
            cutoffHz >= ENGAGE_BELOW_HZ -> State.FULL_BAND
            cutoffHz < ENGAGE_FROM_HZ -> State.CUTOFF_TOO_LOW
            else -> State.ENGAGED
        }
    }
}
