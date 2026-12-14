package iad1tya.echo.music.playback.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Row 1200: finds a lossy codec's low-pass cutoff (audio thread, see [HighFrequencyRestorationAudioProcessor]). Fed mono
 * samples. Each analysed frame of [FFT_SIZE] samples leaves its band powers in [frameBands] (the processor checks each
 * one against the cutoff it is using, review 1); after [ANALYSIS_FRAMES] of them [done] is true and [result] reads the
 * cut from their median.
 *
 * Cost: one 4096-point FFT per analysed frame. While a track is first measured every frame is analysed (~1.4 s of music);
 * after that, or when [stride] is raised, one frame out of [stride], the rest skipped without reading them
 * ([skippable]). Memory: ~170 KB (five 4096-double arrays) while the detector exists.
 *
 * How: each frame's power spectrum (Hann window) is summed into [BAND_HZ]-wide bands; the per-band MEDIAN over the frames
 * (robust to a transient, a fade or a few milliseconds of the previous track) is searched for the lowest band edge
 * above which EVERY band is at least [CLIFF_DB] under the mean of the [WINDOW_HZ] just below the edge. A codec cut is a
 * cliff (the encoder codes nothing above it); music rolls off gently, so its next bands are never that far down, and a
 * notch that comes back up is not a cut. A cliff whose kHz below is too quiet to tell from the 16-bit noise floor
 * ([quietFloor]) decides nothing ([Cut.TooQuiet]): the processor measures again instead of trusting it.
 */
internal class CodecCutoffDetector(val sampleRate: Int) {

    /** What a spectrum says about the codec's cutoff. */
    sealed interface Cut {
        /** A cliff at [hz] (a band edge), on a level loud enough to trust. */
        data class At(val hz: Int) : Cut

        /** No cliff: the spectrum continues to the top. */
        data object None : Cut

        /** The lowest cliff sits on too quiet a band to tell it from the noise floor: decide nothing. */
        data object TooQuiet : Cut
    }

    private val bandCount = (sampleRate / 2.0 / BAND_HZ).toInt()
    private val window = DoubleArray(FFT_SIZE) { 0.5 - 0.5 * cos(2.0 * PI * it / FFT_SIZE) }
    private val cosTable = DoubleArray(FFT_SIZE / 2) { cos(2.0 * PI * it / FFT_SIZE) }
    private val sinTable = DoubleArray(FFT_SIZE / 2) { sin(2.0 * PI * it / FFT_SIZE) }
    private val frame = DoubleArray(FFT_SIZE)
    private val re = DoubleArray(FFT_SIZE)
    private val im = DoubleArray(FFT_SIZE)
    private val bands = Array(ANALYSIS_FRAMES) { DoubleArray(bandCount) }
    private var filled = 0
    private var framePeak = 0.0
    private var frames = 0
    private var skipLeft = 0

    /** Band powers of the last analysed frame. */
    val frameBands = DoubleArray(bandCount)

    /** [quietFloor] for this sample rate. */
    val floor = quietFloor(sampleRate)

    /** One frame out of [stride] is analysed (1 = every frame). The others are skipped. */
    var stride = 1

    /** True once [ANALYSIS_FRAMES] non-silent frames have been collected for the median. */
    val done: Boolean get() = frames >= ANALYSIS_FRAMES

    /** Samples the detector will ignore next: the caller may [skip] them without reading them. */
    val skippable: Int get() = skipLeft

    fun skip(samples: Int) {
        skipLeft -= samples.coerceAtMost(skipLeft)
    }

    /**
     * Feeds one mono sample; returns true when it completed a non-silent frame, now analysed into [frameBands] (and, until
     * [done], kept for the median). A silent frame (peak under [SILENCE_PEAK]) is dropped.
     */
    fun add(sample: Double): Boolean {
        frame[filled++] = sample
        val a = if (sample < 0) -sample else sample
        if (a > framePeak) framePeak = a
        if (filled < FFT_SIZE) return false
        filled = 0
        val loud = framePeak >= SILENCE_PEAK
        framePeak = 0.0
        skipLeft = (stride - 1).coerceAtLeast(0) * FFT_SIZE
        if (!loud) return false
        analyse(frameBands)
        if (frames < ANALYSIS_FRAMES) frameBands.copyInto(bands[frames++])
        return true
    }

    /** Drops a half-filled frame, whose audio is not continuous with what follows (a flush); the collected frames stay. */
    fun dropPartialFrame() {
        filled = 0
        framePeak = 0.0
    }

    /** Drops the collected frames to measure again (the buffers are kept). */
    fun restart() {
        frames = 0
        filled = 0
        framePeak = 0.0
        skipLeft = 0
    }

    /** The cut read from the median of the collected frames. Only meaningful once [done]. */
    fun result(): Cut {
        val median = DoubleArray(bandCount)
        val column = DoubleArray(ANALYSIS_FRAMES)
        for (j in 0 until bandCount) {
            for (k in 0 until ANALYSIS_FRAMES) column[k] = bands[k][j]
            column.sort()
            median[j] = (column[ANALYSIS_FRAMES / 2 - 1] + column[ANALYSIS_FRAMES / 2]) / 2.0
        }
        return search(median, BAND_HZ, SEARCH_FROM_HZ, floor)
    }

    private fun analyse(into: DoubleArray) {
        into.fill(0.0)
        for (i in 0 until FFT_SIZE) {
            re[i] = frame[i] * window[i]
            im[i] = 0.0
        }
        fft(re, im, cosTable, sinTable)
        for (k in 1 until FFT_SIZE / 2) {
            val band = (k.toDouble() * sampleRate / FFT_SIZE / BAND_HZ).toInt()
            if (band < bandCount) into[band] += re[k] * re[k] + im[k] * im[k]
        }
    }

    companion object {
        /** 10.8 Hz (44.1 kHz) / 11.7 Hz (48 kHz) per bin: about 21 bins in each [BAND_HZ] band to average. */
        const val FFT_SIZE = 4096

        /**
         * Band width of the search: 4 bands per [WINDOW_HZ]. The measured cutoff of a synthetic cut lands within one band
         * of the true one (HighFrequencyRestorationAudioProcessorTest).
         */
        const val BAND_HZ = 250.0

        /** Width compared below and above a candidate edge. */
        const val WINDOW_HZ = 1_000.0

        /**
         * 16 frames, ~1.4 s of music at 44.1/48 kHz. The per-band median of 16 frames ignores up to 7 odd frames (a hit, a
         * fade, the previous track's last milliseconds before the new track's identity reaches the processor).
         */
        const val ANALYSIS_FRAMES = 16

        /** A frame quieter than the app's own silence threshold (SilenceDetectorAudioProcessor: 256/32768, ~-42 dBFS). */
        const val SILENCE_PEAK = 256.0 / 32768.0

        /**
         * Smallest drop, the kHz below an edge vs every band above it, that counts as a codec cut. Measured on synthetic
         * noise, 44.1 and 48 kHz, quantised to 16 bits (HighFrequencyRestorationAudioProcessorTest; a prototype of the same
         * search gave the numbers): a full-band spectrum falling 3 to 12 dB per octave never drops more than ~3 dB, while a
         * cut at 11, 16 or 17 kHz drops 43-78 dB at -6 dBFS and 32-53 dB at -30 dBFS (-3 to -9 dB per octave; the 16-bit
         * noise floor fills the empty band). 20 dB keeps 17 dB of margin over full band. Only a steep -12 dB/octave track at
         * -30 dBFS comes near it (~20 dB): it may be left alone, which is the safe side.
         */
        const val CLIFF_DB = 20.0

        /**
         * How far over the 16-bit noise floor the kHz below a cliff must sit for the cliff to count (review 1): [CLIFF_DB]
         * to see the drop at all, plus 10 dB for the spread of one band's power from frame to frame (the max of ~40 noise
         * bands of ~23 bins each). Below that a "cliff" may only be a quiet passage, and nothing is decided from it.
         */
        const val QUIET_MARGIN_DB = CLIFF_DB + 10.0

        /**
         * Lowest edge searched. FFmpeg's AAC encoder cuts stereo music at 48 kb/s at 5.75 kHz
         * (libavcodec/psymodel.h AAC_CUTOFF_FROM_BITRATE); starting at 5 kHz such a low cut is found (and then left alone,
         * HighFrequencyRestorationAudioProcessor.ENGAGE_FROM_HZ) instead of being mistaken for a higher edge.
         */
        const val SEARCH_FROM_HZ = 5_000.0

        private val CLIFF_RATIO = 10.0.pow(CLIFF_DB / 10.0)

        /**
         * Power of one [BAND_HZ] band of 16-bit quantisation noise in [analyse]'s units, times [QUIET_MARGIN_DB]. The noise
         * is white with variance q^2/12 (q = 1/32768); a Hann-windowed bin of white noise carries variance x sum(w^2)
         * = variance x 3N/8, and a band holds BAND_HZ x N / sampleRate bins.
         */
        fun quietFloor(sampleRate: Int): Double {
            val q = 1.0 / 32768.0
            val binsPerBand = BAND_HZ * FFT_SIZE / sampleRate
            val noiseBand = q * q / 12.0 * (3.0 * FFT_SIZE / 8.0) * binsPerBand
            return noiseBand * 10.0.pow(QUIET_MARGIN_DB / 10.0)
        }

        /**
         * The search itself, on per-band powers [bands] of width [bandHz] starting at 0 Hz: the lowest edge at or above
         * [fromHz] (with at least two bands above it) above which every band is [CLIFF_DB] or more under the [WINDOW_HZ]
         * below it. That edge counts only if the window below is at least [floor]. Pure, for the tests. A cut inside a band
         * lands on the next edge up (the partly filled band is not under the cliff).
         */
        fun search(bands: DoubleArray, bandHz: Double, fromHz: Double, floor: Double): Cut {
            val w = (WINDOW_HZ / bandHz).roundToInt()
            val from = maxOf(w, (fromHz / bandHz).roundToInt())
            // Highest band above each edge, computed once from the top.
            val maxAbove = DoubleArray(bands.size + 1)
            for (j in bands.size - 1 downTo 0) maxAbove[j] = maxOf(bands[j], maxAbove[j + 1])
            for (e in from..bands.size - 2) {
                val below = mean(bands, e - w, e)
                if (below > 0.0 && maxAbove[e] * CLIFF_RATIO <= below) {
                    return if (below >= floor) Cut.At((e * bandHz).roundToInt()) else Cut.TooQuiet
                }
            }
            return Cut.None
        }

        /**
         * Review 1: true when [bands] (one frame) show real content above [cutoffHz]: the [WINDOW_HZ] below it is at least
         * [floor] and some band from one band above the edge up is within [CLIFF_DB] of it. The band right at the edge is
         * skipped: the cut is only known to one band.
         */
        fun contentAbove(bands: DoubleArray, bandHz: Double, cutoffHz: Int, floor: Double): Boolean {
            val w = (WINDOW_HZ / bandHz).roundToInt()
            val e = (cutoffHz / bandHz).roundToInt()
            if (e - w < 0 || e + 1 >= bands.size) return false
            val below = mean(bands, e - w, e)
            if (below < floor) return false
            var top = 0.0
            for (j in e + 1 until bands.size) if (bands[j] > top) top = bands[j]
            return top * CLIFF_RATIO > below
        }

        private fun mean(a: DoubleArray, from: Int, to: Int): Double {
            var sum = 0.0
            for (i in from until to) sum += a[i]
            return sum / (to - from)
        }

        /** In-place iterative radix-2 FFT (n = re.size, a power of two); tables hold cos/sin(2*pi*j/n) for j < n/2. */
        fun fft(re: DoubleArray, im: DoubleArray, cosTable: DoubleArray, sinTable: DoubleArray) {
            val n = re.size
            var j = 0
            for (i in 1 until n) {
                var bit = n shr 1
                while (j and bit != 0) {
                    j = j xor bit
                    bit = bit shr 1
                }
                j = j xor bit
                if (i < j) {
                    var t = re[i]; re[i] = re[j]; re[j] = t
                    t = im[i]; im[i] = im[j]; im[j] = t
                }
            }
            var len = 2
            while (len <= n) {
                val half = len / 2
                val step = n / len
                var i = 0
                while (i < n) {
                    for (k in 0 until half) {
                        val wr = cosTable[k * step]
                        val wi = -sinTable[k * step]
                        val a = i + k
                        val b = a + half
                        val tr = re[b] * wr - im[b] * wi
                        val ti = re[b] * wi + im[b] * wr
                        re[b] = re[a] - tr
                        im[b] = im[a] - ti
                        re[a] += tr
                        im[a] += ti
                    }
                    i += len
                }
                len = len shl 1
            }
        }
    }
}
