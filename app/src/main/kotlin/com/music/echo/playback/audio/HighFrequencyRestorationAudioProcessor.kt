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
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Row 1200 («Recuperar agudos», like Sony's DSEE): one per player. When the user switches it on and the track comes from a
 * lossy codec, it measures the codec's low-pass cutoff and, only if there is a real band missing below
 * [ENGAGE_BELOW_HZ], adds estimated treble above that cutoff. The added content was not in the file.
 * Row 2344: on every known lossy track, full band included, [TrebleAir] also lifts the treble the song has; everything
 * below describes the generator, which is unchanged ([trebleLift] false leaves it alone, for its tests).
 *
 *  - Both sample domains of Aura's chains: 16-bit PCM and 32-bit float (same as [CrossfadeDjFilterAudioProcessor]).
 *    Anything else (24/32-bit integer: hi-res, lossless) leaves it inactive.
 *  - [fidelity] is read once per configure (= per track): under «Modo Fidelidad» it is not in the pipeline at all. It is
 *    read again on every block together with [switchOn], so turning either on mid-song ramps the effect out.
 *  - Which track is playing: the sink's period id at each flush, from its last configure ([onSinkConfigured]) and else
 *    from the flush itself. The configure wins (round 2): a flush of the previous configuration's pipeline that comes after
 *    it (DefaultAudioSink leaving its int16 chain for Aura's float route) does not take the track back. Its codec comes
 *    from the decoder's input format for that same period ([onSourceFormat], main thread). Until that codec is known the
 *    track counts as unknown: passed through. Only a known lossy codec ([LOSSY_MIME_TYPES]) is measured; FLAC, ALAC,
 *    WAV/raw PCM or anything unknown is passed through untouched. Without a period id, the decoder's format event alone
 *    starts a new track (review 1, item 4).
 *  - Outside both effects (switched off, Fidelity, lossless or unknown source) the input is handed on as the
 *    output itself: same buffer, nothing copied, nothing written, bit-exact. Measuring only reads the buffer.
 *  - Cutoff ([CodecCutoffDetector]): measured from [CodecCutoffDetector.ANALYSIS_FRAMES] frames at the start of a track,
 *    and only from frames loud enough to tell a cut from the noise floor. Then, while a cutoff is in use, one frame out of
 *    [WATCH_STRIDE] (~0.7 s) is checked: real content above the cutoff (a quiet intro, or a codec that emptied the top
 *    bands of a quiet passage, measured lower than the track's real cut) raises the cutoff to the highest one seen, or
 *    stops the effect for the track if the band turns out to be complete (review 1, item 1). Never lowered.
 *  - Gapless (review 1, item 5): a new track with the same codec and sample rate as an engaged previous one starts with
 *    the previous cutoff, carried over, while its own is measured; a frame with content above it drops it at once.
 *  - Generator (time domain, per sample): the top octave still present, [fc/2, fc] high-passed (two 2nd-order Butterworth
 *    sections), and low-passed at [SOURCE_TOP_FRACTION] of the sample rate when fc is above that (12th-order
 *    Butterworth), is squared and divided by its own peak envelope. Squaring makes the sums of the band's frequencies (the
 *    octave above the cutoff) and their differences (below fc/2); the envelope division keeps the level proportional to
 *    the input (|s²/env| <= |s|, so it can never blow up). The low-pass keeps the sums under Nyquist, so almost nothing
 *    folds back down as an inharmonic tone (review 1, item 2; measured in the test). An 8th-order high-pass at fc (four
 *    2nd-order Butterworth sections) removes the differences and the DC, a one-pole low-pass at fc gives the new band a
 *    falling slope.
 *  - Level (review 1, item 3): the whole new band together carries [LEVEL_DB] of the power of the real band's last
 *    [LEVEL_WINDOW_HZ], both measured continuously ([LEVEL_SECONDS]), so no part of it can be louder than that. It
 *    follows what is really just below the cutoff, whatever the music: a lone tone further down makes almost nothing.
 *  - Never a jump: on/off crossfades over [RAMP_SECONDS]; a flush (a seek or a track boundary) keeps the mix, so it never
 *    cuts the added treble off. A gapless boundary also keeps the filters' memory; a seek ([onSeek]) clears it, with the
 *    level and the limiter, so nothing of the audio before the seek rings into the audio after it (round 2). Only a new
 *    PCM format (a new output stream, already a discontinuity) restarts it from silence. Never a clip: a lookahead
 *    limiter turns down ONLY the added treble, never the music, so no sample passes the dry signal's own peak (or the
 *    -1 dBTP ceiling, whichever is higher) and nothing reaches full scale. NaN/infinite float input reads as 0 and never
 *    enters a filter.
 *  - No tempo, pitch or length change: one output frame per input frame.
 *
 * Written for Aura (no third-party code). The topology (band-pass the top octave, nonlinearity, high-pass, mix low) is
 * the classic time-domain treble exciter / bandwidth extension.
 */
@UnstableApi
class HighFrequencyRestorationAudioProcessor(
    private val fidelity: () -> Boolean,
    private val switchOn: () -> Boolean,
    private val trebleLift: Boolean = true,
) : BaseAudioProcessor() {

    /** What the processor is doing, for the log and the tests. Written by the audio thread. */
    enum class State { OFF, FIDELITY, NOT_LOSSY, MEASURING, ENGAGED, FULL_BAND, NO_CUTOFF, CUTOFF_TOO_LOW }

    // ---- which track is playing, written by other threads ----

    /** Codec per period id, from the decoder's format events (main thread); a few entries, oldest dropped. */
    private val sourceFormats = object : LinkedHashMap<Any, String>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, String>?) = size > SOURCE_FORMATS_KEPT
    }
    @Volatile private var latestMime: String? = null
    @Volatile private var sourceGeneration = 0
    @Volatile private var sinkPeriodUid: Any? = null

    @Volatile var state: State = State.OFF
        private set

    /** The cutoff in use for the current track in Hz, 0 while unknown. Written by the audio thread. */
    @Volatile var measuredCutoffHz: Int = 0
        private set

    /** True while the current track runs on the previous track's cutoff, before its own is measured. */
    @Volatile var carriedOver: Boolean = false
        private set

    /**
     * Main thread (AnalyticsListener.onAudioInputFormatChanged): the decoder read a new stream's format. [periodUid] is
     * the period it belongs to (null if unknown); the track is matched to it when the sink reaches that period.
     */
    fun onSourceFormat(periodUid: Any?, sampleMimeType: String?) {
        if (periodUid != null) synchronized(sourceFormats) { sourceFormats[periodUid] = sampleMimeType ?: UNKNOWN_MIME }
        latestMime = sampleMimeType
        sourceGeneration++
    }

    /**
     * Playback thread (every sink configure, both routes): the period the next flush starts. It wins over the flush's own
     * period id, because the old pipeline's flush after a configure still carries the previous period (review 2).
     */
    fun onSinkConfigured(periodUid: Any?) {
        sinkPeriodUid = periodUid
    }

    /**
     * Playback thread (the renderer's seek or discontinuity flush of the sink, ForwardingAudioSink.flush, the same thread
     * the audio runs on): what follows is not continuous with what came before. Clears the generator's memory, the level
     * and the limiter; the mix stays, so the added treble goes on without a ramp (round 2, item 1).
     */
    fun onSeek() {
        state0.fill(0.0)
        refPower = 0.0
        genPower = 0.0
        resetLimiter()
        air?.clear()
        balance?.clear()
    }

    // ---- audio thread only ----

    private var air: TrebleAir? = null
    private var balance: BassBalance? = null // row 2347, lives and dies with [air]

    private var passThrough: ByteBuffer? = null

    private var trackUid: Any? = null
    private var trackGeneration = -1
    private var trackKnown = false
    private var trackMime: String? = null
    private var trackRate = 0
    private var prevMime: String? = null
    private var prevRate = 0
    private var prevCutoff = 0 // the previous track's engaged cutoff, 0 = none

    private var detector: CodecCutoffDetector? = null
    private var decision: State? = null // ENGAGED, FULL_BAND, NO_CUTOFF or CUTOFF_TOO_LOW once known for this track
    private var cutoffHz = 0 // the cutoff the generator should use (decision ENGAGED), else 0

    private var running = false
    private var appliedCutoff = 0
    private var designedRate = 0
    private var mix = 0.0 // share of the added treble in the output, 0..1
    private var lastLine: String? = null
    private var lastLoggedState: State? = null
    private var lastLoggedCutoff = -1
    private var lastLoggedMime: String? = null
    private var lastLoggedCarried = false

    private val hpSource = DoubleArray(5)
    private val lpSource = Array(ANTI_ALIAS_SECTIONS) { DoubleArray(5) }
    private var useSourceLowPass = false
    private val hpPost = DoubleArray(5)
    private val refHp = Array(LEVEL_REF_SECTIONS) { DoubleArray(5) }
    private var lpB0 = 0.0
    private var lpA1 = 0.0
    private var envelopeRelease = 0.0
    private var levelDecay = 0.0
    private var refPower = 0.0
    private var genPower = 0.0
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

        // Without a period id the decoder's format event is the only sign of a new track.
        if (trackUid == null && sourceGeneration != trackGeneration) newTrack(null)
        if (!trackKnown) resolveTrack(format.sampleRate)
        val wanted = switchOn()
        val paused = fidelity()
        val lossy = trackKnown && trackMime != null && trackMime in LOSSY_MIME_TYPES
        if (wanted && !paused && lossy && frames > 0 && decision != State.FULL_BAND && decision != State.NO_CUTOFF) {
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

        // Engaged only on a known cutoff, and a new cutoff only after the previous one has ramped out.
        val engage = newState == State.ENGAGED && cutoffHz > 0 && (!running || appliedCutoff == cutoffHz)
        val target = if (engage) 1.0 else 0.0
        val lift = trebleLift && wanted && !paused && lossy && format.sampleRate >= TrebleAir.MIN_SAMPLE_RATE
        if (!lift && air?.mix == 0.0) {
            air = null
            balance = null
        }
        val generate = target != 0.0 || (running && mix > 0.0)
        if (!generate) {
            running = false
            mix = 0.0
        }
        if (!generate && !lift && air == null) {
            passThrough = inputBuffer
            return
        }
        if (frames == 0 || state0.size != channels * STATE_PER_CHANNEL) {
            passThrough = inputBuffer
            return
        }
        if (generate && !running) {
            design(cutoffHz, format.sampleRate)
            appliedCutoff = cutoffHz
            state0.fill(0.0)
            refPower = 0.0
            genPower = 0.0
            resetLimiter()
            running = true
        }
        if (lift && air == null) {
            air = TrebleAir(format.sampleRate, channels)
            balance = BassBalance(format.sampleRate, channels)
        }
        process(inputBuffer, frames, channels, bytesPerSample, isFloat, format.sampleRate, target, lift)
    }

    /** A new track starts: what the previous one leaves is only an engaged cutoff with its source format (item 5). */
    private fun newTrack(uid: Any?) {
        prevMime = trackMime
        prevRate = trackRate
        prevCutoff = if (decision == State.ENGAGED && trackKnown) cutoffHz else 0
        trackUid = uid
        trackGeneration = sourceGeneration
        trackKnown = false
        trackMime = null
        trackRate = 0
        decision = null
        cutoffHz = 0
        measuredCutoffHz = 0
        carriedOver = false
        detector?.let {
            it.restart()
            it.stride = 1
        }
    }

    /** Matches the track to its codec once known; a same-format successor of an engaged track starts on its cutoff. */
    private fun resolveTrack(sampleRate: Int) {
        val uid = trackUid
        val mime: String?
        if (uid != null) {
            val reported = synchronized(sourceFormats) { sourceFormats[uid] } ?: return
            mime = reported.takeIf { it != UNKNOWN_MIME }
        } else {
            mime = latestMime
        }
        trackKnown = true
        trackMime = mime
        trackRate = sampleRate
        if (prevCutoff > 0 && mime != null && mime == prevMime && sampleRate == prevRate) {
            decision = State.ENGAGED
            cutoffHz = prevCutoff
            measuredCutoffHz = prevCutoff
            carriedOver = true
        }
    }

    private fun measure(buffer: ByteBuffer, frames: Int, channels: Int, bytesPerSample: Int, isFloat: Boolean, sampleRate: Int) {
        val d = detector?.takeIf { it.sampleRate == sampleRate } ?: CodecCutoffDetector(sampleRate).also { detector = it }
        if (d.skippable >= frames) {
            d.skip(frames) // the whole block is skipped: no view allocated (round 2, item 4)
            return
        }
        // Read through a view: the buffer itself goes on untouched (position, limit and byte order).
        val view = buffer.duplicate().order(ByteOrder.nativeOrder())
        val start = view.position()
        val frameBytes = bytesPerSample * channels
        val norm = 1.0 / channels
        var f = 0
        while (f < frames) {
            val skip = d.skippable
            if (skip > 0) {
                val n = minOf(skip, frames - f)
                d.skip(n)
                f += n
                continue
            }
            var pos = start + f * frameBytes
            var sum = 0.0
            for (c in 0 until channels) {
                sum += read(view, pos, isFloat)
                pos += bytesPerSample
            }
            f++
            if (d.add(sum * norm)) {
                onFrame(d)
                if (detector !== d) return
            }
        }
    }

    /** One analysed frame: checks the cutoff in use against it (item 1), then decides once enough frames are in. */
    private fun onFrame(d: CodecCutoffDetector) {
        val inUse = measuredCutoffHz
        if ((decision == State.ENGAGED || decision == State.CUTOFF_TOO_LOW) && inUse > 0 &&
            CodecCutoffDetector.contentAbove(d.frameBands, CodecCutoffDetector.BAND_HZ, inUse, d.floor)
        ) {
            if (carriedOver) {
                // This track is not cut where the previous one was: nothing until its own measurement.
                carriedOver = false
                decision = null
                cutoffHz = 0
                measuredCutoffHz = 0
            } else {
                val from = inUse + CodecCutoffDetector.BAND_HZ
                when (val cut = CodecCutoffDetector.search(d.frameBands, CodecCutoffDetector.BAND_HZ, from, d.floor)) {
                    is CodecCutoffDetector.Cut.At -> useCutoff(cut.hz)
                    CodecCutoffDetector.Cut.None -> useCutoff(null)
                    CodecCutoffDetector.Cut.TooQuiet -> Unit
                }
            }
        }
        if ((decision == null || carriedOver) && d.done) {
            when (val cut = d.result()) {
                // Too quiet to tell: measure again, at the watch's pace (a carried-over cutoff stays meanwhile).
                CodecCutoffDetector.Cut.TooQuiet -> {
                    d.restart()
                    d.stride = WATCH_STRIDE
                }
                is CodecCutoffDetector.Cut.At -> {
                    carriedOver = false
                    useCutoff(cut.hz)
                }
                CodecCutoffDetector.Cut.None -> {
                    carriedOver = false
                    useCutoff(null)
                }
            }
            d.stride = WATCH_STRIDE
        }
    }

    /** The track's cutoff is now [hz] (null = none found); a complete band needs no more watching. */
    private fun useCutoff(hz: Int?) {
        val decided = decide(hz)
        decision = decided
        measuredCutoffHz = hz ?: 0
        cutoffHz = if (decided == State.ENGAGED && hz != null) hz else 0
        if (decided == State.FULL_BAND || decided == State.NO_CUTOFF) detector = null
    }

    private fun process(
        inputBuffer: ByteBuffer,
        frames: Int,
        channels: Int,
        bytesPerSample: Int,
        isFloat: Boolean,
        sampleRate: Int,
        target: Double,
        lift: Boolean,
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
        val s0 = state0
        val keep = levelDecay
        val take = 1.0 - levelDecay
        var pos = start
        var i = 0
        if (!running) {
            while (i < samples) {
                dryBlock[i] = read(inputBuffer, pos, isFloat)
                addBlock[i] = 0.0
                i++
                pos += bytesPerSample
            }
            gainBlock.fill(0.0, 0, frames)
        } else for (f in 0 until frames) {
            var peakDry = 0.0
            var refSum = 0.0
            var genSum = 0.0
            val first = i
            for (c in 0 until channels) {
                val x = read(inputBuffer, pos, isFloat)
                dryBlock[i] = x
                val g = generate(c, x)
                addBlock[i] = g
                val base = c * STATE_PER_CHANNEL
                var r = x
                for (k in 0 until LEVEL_REF_SECTIONS) r = biquad(refHp[k], s0, base + REF_STATE + 4 * k, r)
                refSum += r * r
                genSum += g * g
                peakDry = maxOf(peakDry, abs(x))
                i++
                pos += bytesPerSample
            }
            refPower = keep * refPower + take * refSum
            genPower = keep * genPower + take * genSum
            val level = if (genPower > MIN_POWER) minOf(MAX_GAIN, sqrt(LEVEL_RATIO * refPower / genPower)) else 0.0
            for (k in first until i) addBlock[k] *= level
            val threshold = threshold(peakDry, hold, release)
            var gain = 1.0
            for (k in first until i) gain = minOf(gain, requiredGain(dryBlock[k], addBlock[k], threshold))
            gainBlock[f] = gain
        }
        if (running) limit(frames, sampleRate, hold, release)
        val step = 1.0 / (RAMP_SECONDS * sampleRate)
        var m = mix
        i = 0
        for (f in 0 until frames) {
            m = if (m < target) minOf(target, m + step) else maxOf(target, m - step)
            val g = m * gainBlock[f]
            for (c in 0 until channels) {
                dryBlock[i] += g * addBlock[i]
                i++
            }
        }
        balance?.process(dryBlock, frames, lift)
        air?.process(dryBlock, frames, lift, balance?.thin ?: 0.0)
        val out = replaceOutputBuffer(size)
        for (k in 0 until samples) {
            if (isFloat) {
                out.putFloat(dryBlock[k].toFloat())
            } else {
                // In range by construction (the limiters keep it at or under the dry peak or 32767): a guard only.
                out.putShort((dryBlock[k] * PCM16_SCALE).roundToInt().coerceIn(-32768, 32767).toShort())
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
        passThrough = null
        // Which track follows (item 4): the sink's period id, its last configure's first (round 2, item 2); a different one
        // is a new track, measured afresh (and its codec unknown until its format event arrives). Without one, the
        // decoder's format event decides, as before.
        val uid = sinkPeriodUid ?: streamMetadata.periodUid
        val newIdentity = if (uid != null) uid != trackUid else trackUid != null || sourceGeneration != trackGeneration
        if (newIdentity) {
            newTrack(uid)
            balance?.newSong()
        }
        // A seek or a track boundary keeps the added treble running where it was (item 5): no cut, the ramp decides.
        // Only a new PCM format, a new output stream and so already a discontinuity, restarts it from silence.
        val format = inputAudioFormat
        val size = format.channelCount.coerceAtLeast(0) * STATE_PER_CHANNEL
        if (state0.size != size || (running && designedRate != format.sampleRate) || air?.let { it.sampleRate != format.sampleRate } == true) {
            running = false
            mix = 0.0
            state0 = DoubleArray(size)
            resetLimiter()
            air = null
            balance = null
        }
        if (detector?.sampleRate != format.sampleRate) detector = null
        // A frame half filled before the flush would be analysed spliced to what follows: dropped (round 2, item 3).
        detector?.dropPartialFrame()
    }

    override fun onReset() {
        // The track's identity and its cutoff stay: the same track configured again carries on with them.
        passThrough = null
        running = false
        mix = 0.0
        state0 = DoubleArray(0)
        air = null
        balance = null
        dryBlock = DoubleArray(0)
        addBlock = DoubleArray(0)
        gainBlock = DoubleArray(0)
        refPower = 0.0
        genPower = 0.0
        resetLimiter()
    }

    /**
     * One INFO line per change of what the effect does, with the reason. No user data: only Hz and the codec type. The line
     * is only built on a change, so a steady state allocates nothing per block. Measuring, and a cutoff carried over from
     * the previous track, write nothing: the track's own decision that follows is the line.
     */
    private fun log(s: State) {
        val mime = trackMime
        val carried = carriedOver
        if (s == lastLoggedState && measuredCutoffHz == lastLoggedCutoff && mime == lastLoggedMime && carried == lastLoggedCarried) return
        lastLoggedState = s
        lastLoggedCutoff = measuredCutoffHz
        lastLoggedMime = mime
        lastLoggedCarried = carried
        val codec = mime ?: "unknown"
        val line = when (s) {
            State.OFF -> {
                lastLine = null
                return
            }
            State.MEASURING -> return
            State.ENGAGED -> if (carried) return else "engaged: codec cutoff $measuredCutoffHz Hz ($codec)"
            State.FIDELITY -> "bypass: Fidelity mode"
            State.NOT_LOSSY -> if (trackKnown) "bypass: source is not a known lossy codec ($codec)" else "bypass: source codec not known yet"
            State.FULL_BAND -> "treble lift only: full band, cutoff $measuredCutoffHz Hz (>= $ENGAGE_BELOW_HZ Hz), nothing missing ($codec)"
            State.NO_CUTOFF -> "treble lift only: no codec cutoff found, nothing missing ($codec)"
            State.CUTOFF_TOO_LOW -> "treble lift only: codec cutoff $measuredCutoffHz Hz is below $ENGAGE_FROM_HZ Hz ($codec)"
        }
        if (line != lastLine) Timber.tag(TAG).i("%s", line)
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

    /** Designs the generator's and the level's filters for [cutoff] Hz at [sampleRate]. */
    private fun design(cutoff: Int, sampleRate: Int) {
        designedRate = sampleRate
        val nyquist = sampleRate / 2.0
        val fc = cutoff.toDouble().coerceIn(20.0, nyquist - 1.0)
        butterworth(hpSource, highPass = true, fc / 2.0, sampleRate, BUTTERWORTH_Q)
        // The squared band reaches twice its top frequency: kept under SOURCE_TOP_FRACTION of the rate, its sums stay
        // under Nyquist instead of folding back down as inharmonic tones.
        val top = SOURCE_TOP_FRACTION * sampleRate
        useSourceLowPass = fc > top
        if (useSourceLowPass) {
            for (k in 0 until ANTI_ALIAS_SECTIONS) butterworth(lpSource[k], highPass = false, top, sampleRate, sectionQ(k, ANTI_ALIAS_SECTIONS))
        }
        butterworth(hpPost, highPass = true, fc, sampleRate, BUTTERWORTH_Q)
        val k = tan(PI * fc / sampleRate)
        lpB0 = k / (1.0 + k)
        lpA1 = (k - 1.0) / (k + 1.0)
        envelopeRelease = exp(-1.0 / (ENVELOPE_RELEASE_SECONDS * sampleRate))
        // Level: the real band's last LEVEL_WINDOW_HZ (nothing real lies above fc) against the whole new band.
        val refFrom = (fc - LEVEL_WINDOW_HZ).coerceAtLeast(20.0)
        for (s in 0 until LEVEL_REF_SECTIONS) butterworth(refHp[s], highPass = true, refFrom, sampleRate, sectionQ(s, LEVEL_REF_SECTIONS))
        levelDecay = exp(-1.0 / (LEVEL_SECONDS * sampleRate))
    }

    private fun generate(channel: Int, x: Double): Double {
        val s0 = state0
        val base = channel * STATE_PER_CHANNEL
        var s = biquad(hpSource, s0, base, x)
        s = biquad(hpSource, s0, base + 4, s)
        if (useSourceLowPass) {
            for (k in 0 until ANTI_ALIAS_SECTIONS) s = biquad(lpSource[k], s0, base + 8 + 4 * k, s)
        }
        val a = abs(s)
        var env = s0[base + ENV] * envelopeRelease
        if (a > env) env = a
        s0[base + ENV] = env
        var e = if (env > 0.0) s * s / env else 0.0
        e = biquad(hpPost, s0, base + POST_STATE, e)
        e = biquad(hpPost, s0, base + POST_STATE + 4, e)
        e = biquad(hpPost, s0, base + POST_STATE + 8, e)
        e = biquad(hpPost, s0, base + POST_STATE + 12, e)
        val y = lpB0 * (e + s0[base + LP_X]) - lpA1 * s0[base + LP_Y]
        s0[base + LP_X] = e
        s0[base + LP_Y] = y
        return y
    }

    companion object {
        private const val TAG = "HighFreqRestore"
        private const val UNKNOWN_MIME = ""
        private const val SOURCE_FORMATS_KEPT = 8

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
         * Review 1: while a cutoff is in use, one detector frame out of 8 (~0.7 s at 44.1/48 kHz) is checked for real
         * content above it. A wrong cutoff adds treble over real content for at most that long plus [RAMP_SECONDS], at the
         * cost of one 4096-point FFT per ~0.7 s.
         */
        const val WATCH_STRIDE = 8

        /**
         * Release of the generator's peak envelope. The source band starts at 5 kHz or higher ([ENGAGE_FROM_HZ] / 2): its
         * half period is 0.1 ms at most, and over 0.1 ms a 10 ms release falls by exp(-0.01) = 1 %, so the envelope does
         * not ripple inside a cycle (that would be one more modulation); short enough to follow a cymbal's decay.
         */
        const val ENVELOPE_RELEASE_SECONDS = 0.010

        /**
         * Review 1, item 2: the source band is low-passed at 0.23 x the sample rate (10.1 kHz at 44.1, 11.0 kHz at 48)
         * whenever the cutoff is above that, so its sums, at most 0.46 x the rate, stay under Nyquist with a margin for the
         * filter's slope ([ANTI_ALIAS_SECTIONS]). Measured with a multitone whose every product is known
         * (HighFrequencyRestorationAudioProcessorTest): what still folds back is 28 dB or more under the added band at
         * cutoffs of 16 and 18 kHz, 44.1 and 48 kHz (29 to 39 dB); the first version's 4th-order low-pass at a quarter of
         * the rate let through a folded share only 9 to 20 dB under it. A 13 kHz tone, which then made an inharmonic
         * 18.1 kHz at -9 dB, now makes it 40 dB or more under the tone. The new band spans fc to about 0.46 x the rate
         * (20 kHz at 44.1).
         */
        const val SOURCE_TOP_FRACTION = 0.23

        /** Sections of the anti-alias low-pass: 12th-order Butterworth (the 28 dB above; 8th order at a quarter of the rate gave ~22). */
        const val ANTI_ALIAS_SECTIONS = 6

        /**
         * Review 1, item 3: the real band the level follows, the last 2 kHz under the cutoff (an 8th-order Butterworth
         * high-pass at fc - 2 kHz; nothing real lies above fc). Two of the detector's 1 kHz windows, so it is real content
         * even though the cut is only known to one band.
         */
        const val LEVEL_WINDOW_HZ = 2_000.0

        /**
         * The whole new band carries 6 dB less power than the real band's last [LEVEL_WINDOW_HZ]: mixed low, under a
         * straight continuation of the spectrum (the owner wants it subtle), and no slice of it can be louder than the real
         * content just below the cutoff. Measured on noise of every usual slope and on tones
         * (HighFrequencyRestorationAudioProcessorTest). Limit, stated: the 8th-order filter lets part of a strong tone
         * lying within ~1 kHz under that window count as "just below the cutoff".
         */
        const val LEVEL_DB = -6.0

        /**
         * Averaging time of both band powers: follows a note at the top of the spectrum (tens of ms) while averaging
         * hundreds of cycles of the lowest band it measures (8 kHz and up).
         */
        const val LEVEL_SECONDS = 0.05

        /** On/off crossfade, the same 100 ms as row 1180's dry/filtered ramps. */
        const val RAMP_SECONDS = 0.1

        /** The limiter holds a reduction for one period of 20 Hz: the dry peaks it protects ride on bass cycles. */
        const val HOLD_LOWEST_HZ = 20.0

        private val LEVEL_RATIO = 10.0.pow(LEVEL_DB / 10.0)

        /**
         * Ceiling of the level: +18 dB, the fixed level of the first version, measured then to put the first new kHz ~6 dB
         * under the last real one on noise. The tracking only ever turns the effect down from it; without a ceiling a
         * generator with almost nothing to work from (a tone outside its source band) would be amplified, artefacts and all.
         */
        private val MAX_GAIN = 10.0.pow(18.0 / 20.0)
        private const val MIN_POWER = 1e-20

        private const val PCM16_SCALE = 32768.0
        private const val BUTTERWORTH_Q = 0.7071067811865476
        private const val LEVEL_REF_SECTIONS = 4 // 8th-order high-pass at fc - LEVEL_WINDOW_HZ

        // Per channel, each biquad holds x1 x2 y1 y2: source high-pass (2), anti-alias low-pass (6), post high-pass (4),
        // then the envelope and the one-pole's x1/y1, then the level's band filter (4).
        private const val POST_STATE = 8 + 4 * ANTI_ALIAS_SECTIONS
        private const val ENV = POST_STATE + 16
        private const val LP_X = ENV + 1
        private const val LP_Y = ENV + 2
        private const val REF_STATE = ENV + 3
        private const val STATE_PER_CHANNEL = REF_STATE + 4 * LEVEL_REF_SECTIONS

        /** Q of section [k] of an order-2[sections] Butterworth filter. */
        private fun sectionQ(k: Int, sections: Int): Double = 1.0 / (2.0 * cos(PI * (2 * k + 1) / (4.0 * sections)))

        /** RBJ cookbook, quality [q]: b0 b1 b2 a1 a2, normalised by a0. */
        private fun butterworth(into: DoubleArray, highPass: Boolean, fc: Double, sampleRate: Int, q: Double) {
            val omega = 2.0 * PI * fc / sampleRate
            val cosW = cos(omega)
            val alpha = sin(omega) / (2.0 * q)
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
