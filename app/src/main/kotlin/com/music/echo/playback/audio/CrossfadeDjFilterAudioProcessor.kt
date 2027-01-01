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
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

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
 *  - The filtered side goes through a lookahead peak limiter ([limitThreshold], [limit]), float and 16-bit alike: the
 *    high-pass can overshoot full scale and the EQ's native limiter does not always run after it. It only takes back
 *    what the filter adds above the dry peak (never below the app's -1 dBTP ceiling), with no added latency.
 *    The dry side is never touched; NaN/infinite float input reads as 0.
 *  - No tempo, pitch or length change: one output frame per input frame.
 *
 * Adapted from maxrave-dev/core@a2fcc46f (GPL-3.0), media/media3/.../audio/CrossfadeFilterAudioProcessor.kt and
 * BiquadFilter.kt: two cascaded RBJ Butterworth biquads (24 dB/octave). Changes: float input, any channel count,
 * zero-copy bypass and the dry↔filtered ramps.
 */
@UnstableApi
class CrossfadeDjFilterAudioProcessor(private val armed: () -> Boolean) : BaseAudioProcessor() {

    enum class FilterType { OFF, LOW_PASS, HIGH_PASS, SOFT_LOW_PASS } // SOFT_LOW_PASS, row 2360: without the resonance

    @Volatile private var filterType = FilterType.OFF
    @Volatile private var cutoffHz = CrossfadeDjSweep.LOW_PASS_START_HZ

    /**
     * Fade loop and incoming-player setup (main thread): filter this player at [cutoff] Hz. Mid-stream it ramps in
     * from dry; a stream that starts (or restarts after a flush) while it is set is filtered from its first sample.
     */
    fun sweep(type: FilterType, cutoff: Float) {
        if (filterType == FilterType.OFF) {
            bassShelfDb = 0f // row 1471: a new sweep never inherits an old bass cut
            voiceDb = 0f // row 2343
            liftGain = 1f // row 2358
            echoAmount = 0f // row 1473: nor an old echo
            reverbAmount = 0f // row 1588: nor an old reverb or replay
            varispeed = null
            outFx = null // row 2312
            liveFx = null // row 2391
            spinUp = null // row 2317
            sourceCut = 0f
        }
        cutoffHz = cutoff
        filterType = type
    }

    /**
     * Row 1471 (bass swap): the filtered side's low shelf at [DjMixCurves.BASS_SHELF_HZ], [db] from 0 (transparent) to
     * [DjMixCurves.BASS_CUT_DB]. Set after [sweep] (a sweep that starts from off resets it to 0); kept while ramping out.
     */
    fun bassShelf(db: Float) {
        bassShelfDb = db.coerceIn(DjMixCurves.BASS_CUT_DB, 0f)
    }

    @Volatile private var bassShelfDb = 0f

    /** Row 2343: the filtered side's voice band ([DjMixShape.VOICE_HZ]), [db] from 0 (transparent) down. Set after [sweep], as [bassShelf]. */
    fun voice(db: Float) {
        voiceDb = db.coerceIn(DjMixShape.VOICE_CUT_DB, 0f)
    }

    @Volatile private var voiceDb = 0f

    /** Row 2358: the filtered side [gain] times louder, from 1 to [DjMixShape.LIFT], under the limiter. Set after [sweep], as [voice]. */
    fun lift(gain: Float) {
        liftGain = gain.coerceIn(1f, DjMixShape.LIFT)
    }

    @Volatile private var liftGain = 1f

    /**
     * Row 1473 (echo-out): a feedback echo on the filtered side, [amount] from 0 (none) to 1 (full repeats, the song
     * itself stepped back by [DjMixCurves.ECHO_DUCK]), [delayMs] between the repeats. Set after [sweep] (a sweep that
     * starts from off resets it to 0). The delay is taken when the echo starts and kept until it has died out, so the
     * repeats never change pitch; the amount glides over [RAMP_SECONDS].
     */
    fun echo(amount: Float, delayMs: Int) {
        echoDelayMs = delayMs.coerceIn(DjMixCurves.ECHO_MIN_MS, DjMixCurves.ECHO_MAX_MS)
        echoAmount = amount.coerceIn(0f, 1f)
    }

    @Volatile private var echoAmount = 0f

    /**
     * Row 2100: this transition's flavour of its effect (echo repeats, reverb room, tape-stop length), set by the fade loop on
     * the outgoing side before the effects; back to [DjFlavor.STANDARD] on [stop] and reset.
     */
    fun flavor(f: DjFlavor) {
        flavor = f
        reverbFx?.feedback = f.reverbFeedback
    }

    @Volatile private var flavor = DjFlavor.STANDARD
    @Volatile private var echoDelayMs = DjMixCurves.ECHO_MIN_MS

    /**
     * Row 1588 (reverb wash): a reverb on the filtered side, [amount] from 0 to 1 (the song stepped back by
     * [DjMixCurves.REVERB_DUCK] under it). The reverb's lines are built here, on the main thread, the first time a fade
     * asks for it — never on the audio path — and dropped by [stop]. Set after [sweep].
     */
    fun reverb(amount: Float) {
        val f = inputAudioFormat
        if (amount > 0f && reverbFx?.matches(f.sampleRate, f.channelCount) != true && f.sampleRate > 0 && f.channelCount > 0) {
            reverbFx = DjReverb(f.sampleRate, f.channelCount)
            reverbFx?.feedback = flavor.reverbFeedback // row 2100
        }
        reverbAmount = amount.coerceIn(0f, 1f)
    }

    /** Row 1588 (tape stop): the song from now on slows to a stop over [durationMs], then silence ([DjVarispeed.brake]);
     * [speed]: how fast the song is played after this filter, so that it lasts that long as heard. */
    fun brake(durationMs: Int, speed: Float = 1f) {
        val f = inputAudioFormat
        // Row 2100: the flavour's length (the call passes the row-1588 length).
        val ms = if (durationMs == DjMixCurves.TAPE_STOP_MS) DjFlavor.tapeStopMs(flavor) else durationMs
        if (f.sampleRate > 0 && f.channelCount > 0) varispeed = DjVarispeed.brake(f.sampleRate, f.channelCount, (ms * speed).toInt()) // row 2313
    }

    /**
     * Row 1588 (loop roll): a roll on the beat at [startMediaUs] of the stream, [beatMs] long ([DjVarispeed.roll]);
     * [heardMediaUs] = the song's position the player reports now (checked against the chain's own clock).
     */
    fun roll(startMediaUs: Long, beatMs: Double, heardMediaUs: Long) {
        val f = inputAudioFormat
        if (f.sampleRate > 0 && f.channelCount > 0) {
            varispeed = DjVarispeed.roll(f.sampleRate, f.channelCount, beatMs, startMediaUs, heardMediaUs)
        }
    }

    /**
     * Row 2312: [style] played by [DjOutFx] on this song from now on, over a mix of [fadeMs] that is [atMs] along where the
     * audio enters the chain, [latencyMs] ahead of what is heard. Built here, on the main thread. Set after [sweep].
     */
    fun outFx(
        style: DjOutStyle, fadeMs: Long, atMs: Long, latencyMs: Long, beatMs: Double, beatMediaMs: Double, heardMediaMs: Long, speed: Float,
        tapeMs: Double, gentle: Boolean = false,
    ) {
        val f = inputAudioFormat
        if (f.sampleRate > 0 && f.channelCount > 0) {
            outFx = DjOutFx(
                style, f.sampleRate, f.channelCount, fadeMs, leadMs = atMs, beatMs = beatMs, beatMediaMs = beatMediaMs,
                heardMediaMs = heardMediaMs.toDouble(), speed = speed, latencyMs = latencyMs,
                tapeMs = tapeMs, gentle = gentle,
            )
        }
    }

    /** Row 2317: this song's turntable is started ([DjSpinUp]) in a mix that is [atMs] along where the audio enters the chain. */
    fun spinUp(fadeMs: Long, atMs: Long, beatMs: Double, speed: Float) {
        val f = inputAudioFormat
        if (f.sampleRate > 0 && f.channelCount > 0) spinUp = DjSpinUp(f.sampleRate, f.channelCount, fadeMs, atMs, beatMs, speed)
    }

    /** Row 2317: the mix is being hurried: the turntable gives way to the song itself, softly. */
    fun letSpinGo() {
        spinUp?.letGo = true
    }

    /**
     * Row 2391: this song goes into the mix [live] of «DJ Pro», which does all there is to do to its sound: what [sweep] and the
     * others set is not heard. In its own media ms: the mix starts at [startMediaMs] and a bar of it lasts [barMediaMs]; the song is
     * heard at [heardMediaMs] and its audio enters the chain [aheadMs] further on. Built here, on the main thread. Set after [sweep].
     * Row 2412: [echoMs], how often its echo comes back. False when this filter is not in the chain: nothing is done to the song.
     */
    fun live(live: DjLive, style: DjOutStyle, leaves: Boolean, startMediaMs: Double, barMediaMs: Double, heardMediaMs: Long, aheadMs: Double, echoMs: Double = 0.0): Boolean {
        val f = inputAudioFormat
        if (!isActive || f.sampleRate <= 0 || f.channelCount <= 0) return false
        liveFx = DjLiveFx(live, style, leaves, f.sampleRate, f.channelCount, startMediaMs, barMediaMs, heardMediaMs.toDouble(), aheadMs, echoMs)
        return true
    }

    @Volatile private var liveFx: DjLiveFx? = null // kept by [stop] until the filtered side is gone

    /** Row 2312: what the picker needs to know of this song's audio: an effect it cannot play is not chosen. */
    val stereo: Boolean get() = inputAudioFormat.channelCount == 2
    val knowsStreamTime: Boolean get() = streamTimeKnown

    /** Row 2406: on a float route: to move its speed would start the audio track again, with a gap. */
    val onFloat: Boolean get() = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT

    /** Row 2406, from the sink: the float this song comes in as is made of its 16 bits («Procesado en 32 bits»): it is no hi-res. */
    @Volatile var from16Bit = false

    /** Row 2312: the song itself taken away (0 to 1) from under its echo or reverb, which go on with what they hold. */
    fun cutSource(share: Float) {
        sourceCut = share.coerceIn(0f, 1f)
    }

    @Volatile private var outFx: DjOutFx? = null
    @Volatile private var spinUp: DjSpinUp? = null
    @Volatile private var sourceCut = 0f
    @Volatile private var reverbAmount = 0f
    @Volatile private var reverbFx: DjReverb? = null
    @Volatile private var varispeed: DjVarispeed? = null

    /** Fade loop (main thread): ramp back to dry, then to the zero-copy bypass. Row 1588: the reverb and replay go. */
    fun stop() {
        filterType = FilterType.OFF
        reverbFx = null
        varispeed = null
        outFx = null // row 2312
        spinUp = null // row 2317
        sourceCut = 0f
        flavor = DjFlavor.STANDARD
    }

    /** Row 1470: once-per-song measures of this player's audio (read in place, before any filtering). */
    val probe = DjAudioProbe()

    /** Row 2396: what this player just decoded. */
    val ear = DjEar()

    // Audio thread only.
    private var passThrough: ByteBuffer? = null
    private var running = false
    private var wet = 0.0 // share of the filtered signal in the output, 0..1
    private var appliedType = FilterType.OFF
    private var appliedCutoff = -1f
    private var state = DoubleArray(0) // per channel: s1 x1 x2 y1 y2, s2 x1 x2 y1 y2, shelf x1 x2 y1 y2, voice x1 x2 y1 y2
    private var dryBlock = DoubleArray(0) // one block, interleaved, grown on demand (only while filtering)
    private var wetBlock = DoubleArray(0)
    private var gainBlock = DoubleArray(0) // per frame
    private var thresholdBlock = DoubleArray(0) // per frame: the most the filtered side may put out
    private var dryPeak = 0.0 // held/decaying dry peak, all channels linked: the limiter's threshold floor
    private var dryPeakHold = 0
    private var limiterGain = 1.0 // gain applied to the filtered side, carried across blocks
    private var limiterGainHold = 0
    private var b0 = 1.0
    private var b1 = 0.0
    private var b2 = 0.0
    private var a1 = 0.0
    private var a2 = 0.0
    private var appliedShelfDb = 0f // row 1471: the low shelf after the sweep filter (identity at 0 dB)
    private var sb0 = 1.0
    private var sb1 = 0.0
    private var sb2 = 0.0
    private var sa1 = 0.0
    private var sa2 = 0.0
    private var appliedVoiceDb = 0f // row 2343: the voice band after the shelf (identity at 0 dB)
    private var vb0 = 1.0
    private var vb1 = 0.0
    private var vb2 = 0.0
    private var va1 = 0.0
    private var va2 = 0.0
    private var echoLine = FloatArray(0) // row 1473: interleaved delay line; row 1484: sized at the flush, per format
    private var echoDamp = DoubleArray(0) // per channel: the repeats' one-pole low-pass
    private var echoMix = 0.0 // the applied echo amount, 0..1
    private var echoFrames = 0 // the applied delay, frames
    private var echoIndex = 0 // write position, frames
    private var reverbMix = 0.0 // row 1588: the applied reverb amount, 0..1
    private var cutMix = 0.0 // row 2312: the applied [sourceCut]
    private var liveMix = 0.0 // row 2395: how much of [liveFx] is heard, over what was set before it came
    private var liftMix = 1.0 // row 2358: the applied [liftGain]
    private var echoFeedback = DjMixCurves.ECHO_FEEDBACK.toDouble() // row 2100: this block's echo repeats
    private var streamStartUs = 0L // row 1588: the media time of the first frame after the last flush
    @Volatile private var streamTimeKnown = false // row 1588: that flush carried the player's timeline (not the float route's DEFAULT)
    private var framesSinceFlush = 0L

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
        if (probe.wants()) probe.feed(inputBuffer, isFloat, channels, format.sampleRate, floatSource = isFloat && !from16Bit) // row 2406
        if (ear.on && streamTimeKnown) ear.feed(inputBuffer, isFloat, channels, format.sampleRate, streamStartUs + framesSinceFlush * 1_000_000L / format.sampleRate)
        val firstFrame = framesSinceFlush
        framesSinceFlush += frames // row 1588: where the stream is, for a loop roll on the song's beat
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
        val shelf = if (requested == FilterType.OFF) appliedShelfDb else bassShelfDb
        if (!running || shelf != appliedShelfDb) {
            designShelf(shelf, format.sampleRate)
            appliedShelfDb = shelf
        }
        val voice = if (requested == FilterType.OFF) appliedVoiceDb else voiceDb
        if (!running || voice != appliedVoiceDb) {
            designVoice(voice, format.sampleRate)
            appliedVoiceDb = voice
        }
        inputBuffer.order(ByteOrder.nativeOrder())
        val start = inputBuffer.position()
        if (!running) {
            if (wet >= 1.0 && liveFx != null) liveMix = 1.0 // row 2395: a flush in the middle of its mix
            for (c in 0 until channels) prime(c, read(inputBuffer, start + c * bytesPerSample, isFloat), type)
            resetLimiter()
            liftMix = liftGain.toDouble() // row 2358
            running = true
            runningRate = format.sampleRate
            runningEncoding = format.encoding
        }
        val target = if (requested == FilterType.OFF) 0.0 else 1.0
        val step = 1.0 / (RAMP_SECONDS * format.sampleRate)
        val size = frames * frameBytes
        // The whole block is filtered first so the limiter can look ahead inside it (no added latency).
        val samples = frames * channels
        if (wetBlock.size < samples) {
            dryBlock = DoubleArray(samples)
            wetBlock = DoubleArray(samples)
        }
        if (gainBlock.size < frames) {
            gainBlock = DoubleArray(frames)
            thresholdBlock = DoubleArray(frames)
        }
        val echoTarget = echoAmount.toDouble()
        // Row 1484: a line the flush did not size for this format means no echo, never an allocation here.
        val echoOn = (echoTarget > 0.0 || echoMix > 0.0) && (echoMix > 0.0 || startEcho(channels, format.sampleRate))
        val echoDampK = 1.0 - exp(-2.0 * PI * DjMixCurves.ECHO_DAMP_HZ / format.sampleRate)
        echoFeedback = flavor.echoFeedback.toDouble() // row 2100: read once per block
        // Row 1588: the reverb and the replay built for this format, if a fade asked for them (one read each per block).
        val rv = reverbFx?.takeIf { it.matches(format.sampleRate, channels) }
        rv?.latch() // row 2100: the reverb's room, once per block
        val reverbTarget = if (rv != null) reverbAmount.toDouble() else 0.0
        if (rv == null) reverbMix = 0.0
        val reverbOn = rv != null && (reverbTarget > 0.0 || reverbMix > 0.0)
        val vs = varispeed?.takeIf { it.matches(format.sampleRate, channels) }
        if (vs != null && vs.needsPlacing) vs.place(if (streamTimeKnown) streamStartUs + firstFrame * 1_000_000L / format.sampleRate else null)
        // Row 2312: the effect that follows the mix by itself, and the song leaving its echo or reverb alone.
        val fx = outFx?.takeIf { it.matches(format.sampleRate, channels) }
        if (fx != null && fx.needsPlacing) fx.place(if (streamTimeKnown) (streamStartUs + firstFrame * 1_000_000L / format.sampleRate) / 1_000.0 else null)
        val live = liveFx?.takeIf { it.matches(format.sampleRate, channels) } // row 2391
        if (live != null && live.needsPlacing) live.place(if (streamTimeKnown) (streamStartUs + firstFrame * 1_000_000L / format.sampleRate) / 1_000.0 else null)
        if (live == null) liveMix = 0.0 // row 2395
        val liveStep = 1.0 / (LIVE_SECONDS * format.sampleRate)
        val spin = fx?.takeIf { it.style == DjOutStyle.BACKSPIN } // before the filters, like the tape stop
        val turntable = spinUp?.takeIf { it.matches(format.sampleRate, channels) }
        val cutTarget = if (echoOn || reverbOn) sourceCut.toDouble() else 0.0
        val cutStep = 1.0 / (CUT_SECONDS * format.sampleRate)
        val liftTarget = liftGain.toDouble() // row 2358
        val liftStep = (DjMixShape.LIFT - 1.0) / (LIFT_SECONDS * format.sampleRate)
        val hold = holdFrames(format.sampleRate)
        val release = releaseCoefficient(format.sampleRate)
        var pos = start
        var i = 0
        for (f in 0 until frames) {
            var peakDry = 0.0
            var peakWet = 0.0
            if (echoOn) echoMix = if (echoMix < echoTarget) minOf(echoTarget, echoMix + step) else maxOf(echoTarget, echoMix - step)
            if (reverbOn) reverbMix = if (reverbMix < reverbTarget) minOf(reverbTarget, reverbMix + step) else maxOf(reverbTarget, reverbMix - step)
            liftMix = if (liftMix < liftTarget) minOf(liftTarget, liftMix + liftStep) else maxOf(liftTarget, liftMix - liftStep)
            cutMix = if (cutMix < cutTarget) minOf(cutTarget, cutMix + cutStep) else maxOf(cutTarget, cutMix - cutStep)
            if (live != null) { // row 2391
                for (c in 0 until channels) {
                    dryBlock[i + c] = read(inputBuffer, pos, isFloat)
                    wetBlock[i + c] = dryBlock[i + c]
                    pos += bytesPerSample
                }
                live.process(wetBlock, i)
                // Row 2395: what the audio track held when the mix began was heard without it: it takes over little by little.
                val share = DjLive.between(0.0, 1.0, liveMix)
                if (liveMix < 1.0) liveMix += liveStep
                for (c in 0 until channels) {
                    if (share < 1.0) wetBlock[i] = process(c, dryBlock[i]).let { it + share * (wetBlock[i] - it) }
                    peakDry = maxOf(peakDry, abs(dryBlock[i]))
                    peakWet = maxOf(peakWet, abs(wetBlock[i]))
                    i++
                }
            } else for (c in 0 until channels) {
                val sample = read(inputBuffer, pos, isFloat)
                val replayed = if (vs != null) vs.process(c, sample.toFloat()).toDouble() else sample // row 1588: tape stop / loop roll
                val x = if (spin != null) spin.process(c, replayed.toFloat()).toDouble() else replayed
                var w = if (echoOn) echo(c, process(c, x), channels, echoDampK) else process(c, x)
                if (reverbOn && rv != null) {
                    val wet = rv.process(c, (w * (1.0 - cutMix)).toFloat()).toDouble()
                    w = w * (1.0 - DjMixCurves.REVERB_DUCK * reverbMix) * (1.0 - cutMix) + wet * DjMixCurves.REVERB_RETURN * reverbMix
                }
                if (fx != null && spin == null) w = fx.process(c, w.toFloat(), x.toFloat()).toDouble()
                if (turntable != null) w = turntable.process(c, w.toFloat()).toDouble() // row 2317
                w *= liftMix
                dryBlock[i] = x
                wetBlock[i] = w
                peakDry = maxOf(peakDry, abs(x))
                peakWet = maxOf(peakWet, abs(w))
                i++
                pos += bytesPerSample
            }
            val threshold = limitThreshold(peakDry, hold, release)
            if (echoOn && ++echoIndex >= echoFrames) echoIndex = 0
            thresholdBlock[f] = threshold
            gainBlock[f] = if (peakWet > threshold) threshold / peakWet else 1.0
        }
        limit(frames, format.sampleRate, hold, release)
        var mix = wet
        val out = replaceOutputBuffer(size)
        i = 0
        for (f in 0 until frames) {
            mix = if (mix < target) minOf(target, mix + step) else maxOf(target, mix - step)
            val gain = gainBlock[f]
            val threshold = thresholdBlock[f]
            for (c in 0 until channels) {
                val x = dryBlock[i]
                // The cap only acts on the few frames where the gain could not fall fast enough (see [limit]).
                val limited = (wetBlock[i] * gain).coerceIn(-threshold, threshold)
                val y = x + mix * (limited - x)
                i++
                if (isFloat) {
                    out.putFloat(y.toFloat())
                } else {
                    // Dry (in range) and the limited filtered side (at most the dry peak or the ceiling, never past
                    // 32767) mix to an in-range sample: the clamp is a guard that no sample reaches.
                    out.putShort((y * PCM16_SCALE).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        wet = mix
        if (requested == FilterType.OFF && mix <= 0.0) {
            running = false
            echoMix = 0.0 // row 1473: the next echo starts from a clean line
            cutMix = 0.0 // row 2312
            if (liveFx === live) liveFx = null // row 2391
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

    override fun onQueueEndOfStream() {
        probe.onEndOfStream()
        drained = true
    }

    private var drained = false // row 1474: an end of stream was queued since the last flush
    private var runningRate = 0
    private var runningEncoding = C.ENCODING_INVALID

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        probe.onFlush()
        passThrough = null
        // Row 1588: the media time the stream restarts at. DefaultAudioSink flushes with the player's timeline; the float
        // route's own pipeline flushes with StreamMetadata.DEFAULT (empty timeline, offset 0): no clock there, no roll.
        streamStartUs = streamMetadata.positionOffsetUs
        streamTimeKnown = !streamMetadata.timeline.isEmpty
        framesSinceFlush = 0L
        // Row 1474: a flush right after a drain is media3 applying a new speed (DefaultAudioSink drains the chain to
        // the end of the stream, then flushes it): the audio goes on from the very next sample, so a running filter
        // keeps its memory, ramp, limiter and echo instead of restarting (a restart mid-sweep is a click).
        val format = inputAudioFormat
        val continues = drained && running && filterType != FilterType.OFF &&
            format.sampleRate == runningRate && format.encoding == runningEncoding &&
            state.size == format.channelCount.coerceAtLeast(0) * STATE_PER_CHANNEL
        drained = false
        if (continues) return
        running = false
        // A flush while the filter is set keeps it filtered: the incoming stream armed before it starts, and a flush
        // mid-sweep that is not a song change (a speed change drains the sink, an output-device switch) would
        // otherwise drop to dry and ramp back (a bass thump / treble burst). A skip or seek on the incoming player
        // releases the filter first (CrossfadeEngine), so that flush finds it OFF. The biquads restart from the
        // signal level (prime) on the next block.
        wet = if (filterType != FilterType.OFF) 1.0 else 0.0
        if (filterType == FilterType.OFF) liveFx = null // row 2391: a seek mid-mix let go of it
        echoMix = 0.0 // row 1473: no repeat of the audio before the flush
        cutMix = 0.0 // row 2312
        resetLimiter()
        val size = inputAudioFormat.channelCount.coerceAtLeast(0) * STATE_PER_CHANNEL
        if (state.size != size) state = DoubleArray(size) else state.fill(0.0)
        // Row 1484: the echo's delay line is sized here, where the format is known and nothing is being rendered —
        // never in the middle of a fade on the audio path. Same format: nothing is allocated again.
        val channels = format.channelCount
        if (channels > 0 && format.sampleRate > 0) {
            val line = echoMaxFrames(format.sampleRate) * channels
            if (echoLine.size != line) echoLine = FloatArray(line)
            if (echoDamp.size != channels) echoDamp = DoubleArray(channels)
        }
    }

    private fun echoMaxFrames(sampleRate: Int): Int = (DjMixCurves.ECHO_MAX_MS.toLong() * sampleRate / 1_000L).toInt() + 1

    override fun onReset() {
        probe.reset()
        drained = false
        passThrough = null
        running = false
        wet = 0.0
        filterType = FilterType.OFF
        state = DoubleArray(0)
        dryBlock = DoubleArray(0)
        wetBlock = DoubleArray(0)
        gainBlock = DoubleArray(0)
        thresholdBlock = DoubleArray(0)
        echoLine = FloatArray(0)
        echoDamp = DoubleArray(0)
        echoMix = 0.0
        reverbFx = null // row 1588
        varispeed = null
        outFx = null // row 2312
        liveFx = null // row 2391
        spinUp = null // row 2317
        sourceCut = 0f
        cutMix = 0.0
        flavor = DjFlavor.STANDARD
        reverbMix = 0.0
        resetLimiter()
    }

    /**
     * Row 1473: a fresh echo — the line (sized at the flush for [DjMixCurves.ECHO_MAX_MS], row 1484) cleared and the
     * delay taken from [echoDelayMs]. Once per echo, never per frame; false (no echo) when the line does not fit.
     */
    private fun startEcho(channels: Int, sampleRate: Int): Boolean {
        val maxFrames = echoMaxFrames(sampleRate)
        if (echoLine.size != maxFrames * channels || echoDamp.size != channels) return false
        echoLine.fill(0f)
        echoDamp.fill(0.0)
        echoFrames = (echoDelayMs.toLong() * sampleRate / 1_000L).toInt().coerceIn(1, maxFrames)
        echoIndex = 0
        return true
    }

    /**
     * Row 1473: one sample of the echo on channel [c]: the repeat [echoFrames] ago comes back at [DjMixCurves.ECHO_RETURN]
     * (both scaled by the applied amount, so nothing steps when it glides) over the song stepped back by up to [DjMixCurves.ECHO_DUCK]; the line takes the song plus the darkened repeat
     * times [DjMixCurves.ECHO_FEEDBACK] (row 2100: the transition's [DjFlavor.echoFeedback]), so each repeat is quieter than the one before. The limiter after it keeps the
     * sum within the song's own peak.
     */
    private fun echo(c: Int, song: Double, channels: Int, dampK: Double): Double {
        val at = echoIndex * channels + c
        val repeat = echoLine[at].toDouble()
        val damped = echoDamp[c] + dampK * (repeat - echoDamp[c])
        echoDamp[c] = damped
        val w = song * (1.0 - cutMix) // row 2312: gone, the repeats go on alone, and louder
        echoLine[at] = (echoMix * w + echoFeedback * damped).toFloat()
        return w * (1.0 - DjMixCurves.ECHO_DUCK * echoMix) + (DjMixCurves.ECHO_RETURN + ECHO_CUT_LIFT * cutMix) * echoMix * repeat
    }

    /** A NaN or infinite float sample reads as 0, so it can never latch into the biquad memory. */
    private fun read(buffer: ByteBuffer, index: Int, isFloat: Boolean): Double {
        if (!isFloat) return buffer.getShort(index) / PCM16_SCALE
        val v = buffer.getFloat(index)
        return if (v.isFinite()) v.toDouble() else 0.0
    }

    private fun resetLimiter() {
        dryPeak = 0.0
        dryPeakHold = 0
        limiterGain = 1.0
        limiterGainHold = 0
    }

    /** Frames a peak (dry or gain reduction) is held: one period of the lowest frequency the sweep lets through. */
    private fun holdFrames(sampleRate: Int): Int = (sampleRate / CrossfadeDjSweep.HIGH_PASS_END_HZ).roundToInt()

    private fun releaseCoefficient(sampleRate: Int): Double = exp(-1.0 / (RAMP_SECONDS * sampleRate))

    /**
     * The most one frame of the filtered side may put out (reviews 3 and 4 of row 1180). The limiter only takes back
     * what the filter ADDS: the threshold is the dry signal's own held peak, never below the app's -1 dBTP ceiling
     * ([CEILING], row 912) and never past 16-bit full scale ([TOP]). A master peaking at -0.2 dBFS keeps its -0.2 dBFS
     * through a transparent filter; only an overshoot above both is turned down. The dry peak is held and released
     * like the gain (see [limit]), so it does not ripple inside a bass cycle.
     */
    private fun limitThreshold(peakDry: Double, hold: Int, release: Double): Double {
        if (peakDry >= dryPeak) {
            dryPeak = peakDry
            dryPeakHold = hold
        } else if (dryPeakHold > 0) {
            dryPeakHold--
        } else {
            dryPeak = maxOf(peakDry, dryPeak * release)
        }
        return minOf(TOP, maxOf(CEILING, dryPeak))
    }

    /**
     * Turns the per-frame required gains in [gainBlock] into the gain applied, in place. The whole frame is scaled
     * (channels linked), so the waveform keeps its shape instead of being clipped:
     *  - Lookahead inside the block, no added latency: going backwards, each reduction is held for
     *    [ATTACK_SECONDS] before its peak and then eased off over another [ATTACK_SECONDS] at most, so the gain is already
     *    down when the peak arrives and the rising edge is not flattened at the threshold. 2 ms: long enough to cover
     *    the part of a bass wave above the threshold before its peak (about 1 ms at 80 Hz) and to spread the gain
     *    change so it does not click; short enough to fit many times in one decoder buffer (~20 ms for AAC/Opus).
     *  - The gain never falls faster than that ramp (1/[ATTACK_SECONDS] of full scale per second), also across a block
     *    boundary (review 5): a peak in the first few ms of a block, which the previous block could not see, used to
     *    drop the carried gain in one sample (0.67 -> 0.48, a tick at decoder block edges). Carrying the lookahead
     *    into the next block would need a delay line, i.e. latency on the live player, so instead the frames the ramp
     *    cannot reach in time are capped sample by sample at the threshold, at the start of a block only. That cap is
     *    a hard clip, and it is the unavoidable residual of zero latency (review 6). It is worst when the gain had
     *    fully recovered (after silence, or a bass gap over ~300 ms) and an overshooting peak lands in the first 1-2 ms
     *    of a decoder block: the worst measured case, 45-65 Hz square bursts at 0.85 under a 25-30 Hz high-pass, clips
     *    up to ~5.5 dB over about 27 samples (0.56 ms) at 960-frame blocks, a little more at other block sizes (5.7 dB,
     *    28 samples, 480-2048 frames). On realistic material it is far smaller: at most 0.2 dB on a saturated 808,
     *    and about 2 dB on at most 2 samples on a mixed master peaking at 0.98.
     *  - Going forwards, a reduction is held for one period of 20 Hz ([CrossfadeDjSweep.HIGH_PASS_END_HZ], the lowest
     *    frequency the sweep lets through) so the gain does not ripple inside a bass cycle (that would be distortion),
     *    then released with the 100 ms time constant of the dry/filtered ramps ([RAMP_SECONDS]): slow enough not to
     *    pump on bass, fast enough to give the level back within the fade. Hold and release carry across blocks.
     * No sample passes the threshold (the gain, or the cap above); with nothing to take back the gain is exactly 1.
     */
    private fun limit(frames: Int, sampleRate: Int, hold: Int, release: Double) {
        val attackFrames = (ATTACK_SECONDS * sampleRate).roundToInt().coerceAtLeast(1)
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
                limiterGain = maxOf(allowed, limiterGain - attackStep) // never a one-sample drop (review 5)
                limiterGainHold = hold
            } else if (limiterGainHold > 0) {
                limiterGainHold--
            } else {
                limiterGain = minOf(allowed, 1.0 - (1.0 - limiterGain) * release)
            }
            gainBlock[f] = limiterGain
        }
    }

    /** RBJ cookbook; both cascaded stages share the coefficients. Q: Butterworth, resonant low-pass (row 1355). */
    private fun design(type: FilterType, cutoff: Float, sampleRate: Int) {
        val fc = cutoff.coerceIn(20f, sampleRate / 2f - 1f)
        val omega = 2.0 * PI * fc / sampleRate
        val cosW = cos(omega)
        val q = if (type == FilterType.LOW_PASS) CrossfadeDjSweep.lowPassQ(fc) else BUTTERWORTH_Q
        val alpha = sin(omega) / (2.0 * q)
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

    /**
     * Row 1471: RBJ cookbook low shelf (slope 1) at [DjMixCurves.BASS_SHELF_HZ]; [db] 0 gives the identity (b = a).
     */
    private fun designShelf(db: Float, sampleRate: Int) {
        val a = 10.0.pow(db / 40.0)
        val omega = 2.0 * PI * DjMixCurves.BASS_SHELF_HZ / sampleRate
        val cosW = cos(omega)
        val twoSqrtAAlpha = 2.0 * sqrt(a) * sin(omega) / 2.0 * sqrt(2.0)
        val a0 = (a + 1) + (a - 1) * cosW + twoSqrtAAlpha
        sb0 = a * ((a + 1) - (a - 1) * cosW + twoSqrtAAlpha) / a0
        sb1 = 2 * a * ((a - 1) - (a + 1) * cosW) / a0
        sb2 = a * ((a + 1) - (a - 1) * cosW - twoSqrtAAlpha) / a0
        sa1 = -2 * ((a - 1) + (a + 1) * cosW) / a0
        sa2 = ((a + 1) + (a - 1) * cosW - twoSqrtAAlpha) / a0
    }

    /** Row 2343: RBJ cookbook peaking EQ (a bell) at [DjMixShape.VOICE_HZ]; [db] 0 gives the identity (b = a). */
    private fun designVoice(db: Float, sampleRate: Int) {
        val a = 10.0.pow(db / 40.0)
        val omega = 2.0 * PI * DjMixShape.VOICE_HZ / sampleRate
        val alpha = sin(omega) / (2.0 * DjMixShape.VOICE_Q)
        val a0 = 1.0 + alpha / a
        vb0 = (1.0 + alpha * a) / a0
        vb1 = -2.0 * cos(omega) / a0
        vb2 = (1.0 - alpha * a) / a0
        va1 = vb1
        va2 = (1.0 - alpha / a) / a0
    }

    /** Start in steady state for a constant [x] (the filtered side begins where a held sample would settle). */
    private fun prime(channel: Int, x: Double, type: FilterType) {
        val i = channel * STATE_PER_CHANNEL
        val y = if (type != FilterType.HIGH_PASS) x else 0.0
        state[i] = x; state[i + 1] = x; state[i + 2] = y; state[i + 3] = y
        state[i + 4] = y; state[i + 5] = y; state[i + 6] = y; state[i + 7] = y
        // Row 1471: the shelf's steady state for that constant: its DC gain is the shelf gain itself.
        val z = y * 10.0.pow(appliedShelfDb / 20.0)
        state[i + 8] = y; state[i + 9] = y; state[i + 10] = z; state[i + 11] = z
        state[i + 12] = z; state[i + 13] = z; state[i + 14] = z; state[i + 15] = z // row 2343: a bell leaves a constant as it is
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
        val shelved = sb0 * out + sb1 * s[i + 8] + sb2 * s[i + 9] - sa1 * s[i + 10] - sa2 * s[i + 11]
        s[i + 9] = s[i + 8]; s[i + 8] = out
        s[i + 11] = s[i + 10]; s[i + 10] = shelved
        val voiced = vb0 * shelved + vb1 * s[i + 12] + vb2 * s[i + 13] - va1 * s[i + 14] - va2 * s[i + 15]
        s[i + 13] = s[i + 12]; s[i + 12] = shelved
        s[i + 15] = s[i + 14]; s[i + 14] = voiced
        return voiced
    }

    companion object {
        /** Dry↔filtered crossfade when the filter is switched on or off (review of row 1180: 50-100 ms). */
        const val RAMP_SECONDS = 0.1

        /** Row 2312: how fast the song leaves its echo or reverb alone, and how much louder the repeats are then. */
        const val CUT_SECONDS = 0.1

        /** Row 2395: how long [live] takes to take over. */
        const val LIVE_SECONDS = 1.0

        /** Row 2358: the lift moves over its whole range in this. */
        const val LIFT_SECONDS = 0.1
        const val ECHO_CUT_LIFT = 0.35
        private const val STATE_PER_CHANNEL = 16 // two sweep stages + the row-1471 bass shelf + the row-2343 voice band
        private const val BUTTERWORTH_Q = 0.7071067811865476
        private const val PCM16_SCALE = 32768.0

        /** The limiter's lowest threshold: the app's -1 dBTP ceiling (row 912). */
        internal val CEILING = CrossfadeMath.LIMITED_PEAK_LINEAR.toDouble()

        /** The limiter's highest threshold: 16-bit full scale (32767), the same in float. */
        internal const val TOP = 32767.0 / PCM16_SCALE

        /** Limiter lookahead inside a block (see [limit] for why 2 ms). */
        const val ATTACK_SECONDS = 0.002
    }
}
