package iad1tya.echo.music.sound

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Row 1691 («Similitud por sonido»): the audio front ends of the two on-device models, pure Kotlin (no Android) so they are
 * unit-tested against the golden vectors the models were validated with (`app/src/test/resources/sound/`).
 *
 * - [Musicnn]: 16 kHz, librosa `melspectrogram(n_fft=512, hop=256, periodic Hann, center reflect, Slaney mel 96 bands, fmax 8000)`
 *   then `log10(10000·x + 1)`; patches of [Musicnn.PATCH_FRAMES] frames, time-major (musicnn, ISC, MTG-UPF).
 * - [EfficientAt]: 32 kHz, pre-emphasis `y[n] = x[n+1] − 0.97·x[n]`, STFT n_fft 1024 / hop 320 / symmetric Hann 800 centred in
 *   1024 / center reflect, Kaldi mel 128 bands 0–15000 Hz plus a zero Nyquist column, `(ln(x + 1e-5) + 4.5) / 5`, mel-major
 *   (EfficientAT mn05_as, MIT, Florian Schmid).
 * - [Resampler]: a windowed-sinc polyphase resampler for the decoded clip (48 / 44.1 kHz) to the models' rates.
 */
object SoundFrontend {

    /** In-place iterative radix-2 complex FFT; [re]/[im] length must be a power of two. */
    fun fft(re: DoubleArray, im: DoubleArray) {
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
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val wr = cos(ang)
            val wi = sin(ang)
            var i = 0
            while (i < n) {
                var cr = 1.0
                var ci = 0.0
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr
                    im[b] = im[a] - xi
                    re[a] += xr
                    im[a] += xi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }

    /** numpy/torch `reflect` padding (the edge sample is not repeated). */
    internal fun reflectPad(x: FloatArray, pad: Int): DoubleArray {
        val n = x.size
        val out = DoubleArray(n + 2 * pad)
        for (i in out.indices) {
            var k = i - pad
            // Reflect until inside [0, n): works for pads longer than the signal too.
            while (k < 0 || k >= n) {
                if (n == 1) { k = 0; break }
                if (k < 0) k = -k
                if (k >= n) k = 2 * (n - 1) - k
            }
            out[i] = x[k].toDouble()
        }
        return out
    }

    /** A triangular filterbank stored sparsely: filter b covers bins [start[b], start[b] + weights[b].size). */
    class FilterBank(val start: IntArray, val weights: Array<DoubleArray>) {
        val bands: Int get() = start.size

        fun apply(power: DoubleArray, band: Int): Double {
            val s = start[band]
            val w = weights[band]
            var acc = 0.0
            for (i in w.indices) acc += w[i] * power[s + i]
            return acc
        }

        companion object {
            fun ofDense(dense: Array<DoubleArray>): FilterBank {
                val starts = IntArray(dense.size)
                val ws = Array(dense.size) { b ->
                    val row = dense[b]
                    val first = row.indexOfFirst { it != 0.0 }
                    if (first < 0) { starts[b] = 0; DoubleArray(0) } else {
                        val last = row.indexOfLast { it != 0.0 }
                        starts[b] = first
                        row.copyOfRange(first, last + 1)
                    }
                }
                return FilterBank(starts, ws)
            }
        }
    }

    object Musicnn {
        const val SAMPLE_RATE = 16_000
        const val N_FFT = 512
        const val HOP = 256
        const val N_MELS = 96
        const val PATCH_FRAMES = 187

        private const val F_SP = 200.0 / 3.0
        private const val MIN_LOG_HZ = 1000.0
        private const val MIN_LOG_MEL = MIN_LOG_HZ / F_SP
        private val LOGSTEP = ln(6.4) / 27.0

        fun hzToMel(f: Double): Double = if (f >= MIN_LOG_HZ) MIN_LOG_MEL + ln(f / MIN_LOG_HZ) / LOGSTEP else f / F_SP

        fun melToHz(m: Double): Double = if (m >= MIN_LOG_MEL) MIN_LOG_HZ * exp(LOGSTEP * (m - MIN_LOG_MEL)) else F_SP * m

        /** librosa.filters.mel(sr=16000, n_fft=512, n_mels=96, fmin=0, fmax=8000, htk=False, norm='slaney'), 96 × 257. */
        fun melBank(): Array<DoubleArray> {
            val bins = N_FFT / 2 + 1
            val lo = hzToMel(0.0)
            val hi = hzToMel(SAMPLE_RATE / 2.0)
            val melF = DoubleArray(N_MELS + 2) { melToHz(lo + (hi - lo) * it / (N_MELS + 1)) }
            return Array(N_MELS) { i ->
                val lower = melF[i]
                val center = melF[i + 1]
                val upper = melF[i + 2]
                val enorm = 2.0 / (upper - lower)
                DoubleArray(bins) { k ->
                    val f = k.toDouble() * SAMPLE_RATE / N_FFT
                    max(0.0, min((f - lower) / (center - lower), (upper - f) / (upper - center))) * enorm
                }
            }
        }

        private val bank by lazy { FilterBank.ofDense(melBank()) }
        private val window by lazy { DoubleArray(N_FFT) { 0.5 - 0.5 * cos(2.0 * PI * it / N_FFT) } }

        fun frameCount(samples: Int): Int = 1 + samples / HOP

        /** Log-mel of the whole [x] (16 kHz mono): `[frame][band]`, frames = 1 + N / 256. */
        fun logMel(x: FloatArray): Array<FloatArray> {
            val padded = reflectPad(x, N_FFT / 2)
            val frames = frameCount(x.size)
            val re = DoubleArray(N_FFT)
            val im = DoubleArray(N_FFT)
            val power = DoubleArray(N_FFT / 2 + 1)
            return Array(frames) { t ->
                val off = t * HOP
                for (i in 0 until N_FFT) {
                    re[i] = padded[off + i] * window[i]
                    im[i] = 0.0
                }
                fft(re, im)
                for (k in power.indices) power[k] = re[k] * re[k] + im[k] * im[k]
                FloatArray(N_MELS) { b -> log10(10000.0 * bank.apply(power, b) + 1.0).toFloat() }
            }
        }

        /** The model input `[1, 187, 96]` flattened time-major, from [startFrame]; null when the log-mel is too short. */
        fun patch(logMel: Array<FloatArray>, startFrame: Int): FloatArray? {
            if (startFrame < 0 || startFrame + PATCH_FRAMES > logMel.size) return null
            val out = FloatArray(PATCH_FRAMES * N_MELS)
            for (t in 0 until PATCH_FRAMES) System.arraycopy(logMel[startFrame + t], 0, out, t * N_MELS, N_MELS)
            return out
        }
    }

    object EfficientAt {
        const val SAMPLE_RATE = 32_000
        const val N_FFT = 1024
        const val HOP = 320
        const val WIN = 800
        const val N_MELS = 128
        const val F_MAX = 15_000.0

        fun kaldiMel(f: Double): Double = 1127.0 * ln(1.0 + f / 700.0)

        /** torchaudio.compliance.kaldi.get_mel_banks(128, 1024, 32000, 0, 15000, 100, -500, 1.0) + a zero Nyquist column: 128 × 513. */
        fun melBank(): Array<DoubleArray> {
            val lo = kaldiMel(0.0)
            val hi = kaldiMel(F_MAX)
            val delta = (hi - lo) / (N_MELS + 1)
            val binWidth = SAMPLE_RATE.toDouble() / N_FFT
            return Array(N_MELS) { b ->
                val left = lo + b * delta
                val center = lo + (b + 1) * delta
                val right = lo + (b + 2) * delta
                DoubleArray(N_FFT / 2 + 1) { k ->
                    if (k == N_FFT / 2) 0.0 else {
                        val m = kaldiMel(binWidth * k)
                        max(0.0, min((m - left) / (center - left), (right - m) / (right - center)))
                    }
                }
            }
        }

        private val bank by lazy { FilterBank.ofDense(melBank()) }

        /** Symmetric Hann(800) zero-padded to 1024, centred (112 zeros each side). */
        private val window by lazy {
            val off = (N_FFT - WIN) / 2
            DoubleArray(N_FFT) { i ->
                val n = i - off
                if (n < 0 || n >= WIN) 0.0 else 0.5 - 0.5 * cos(2.0 * PI * n / (WIN - 1))
            }
        }

        /** Frames for [samples] input samples (after the pre-emphasis drops one): 1 + (N − 1) / 320. */
        fun frameCount(samples: Int): Int = 1 + (samples - 1) / HOP

        /** The model input `[1, 128, T, 1]` flattened mel-major (`m * T + t`) for `x[from, from + length)` at 32 kHz mono. */
        fun mel(x: FloatArray, from: Int = 0, length: Int = x.size - from): FloatArray {
            require(length >= 2 && from >= 0 && from + length <= x.size)
            val pre = FloatArray(length - 1) { n -> x[from + n + 1] - 0.97f * x[from + n] }
            val padded = reflectPad(pre, N_FFT / 2)
            val frames = 1 + pre.size / HOP
            val re = DoubleArray(N_FFT)
            val im = DoubleArray(N_FFT)
            val power = DoubleArray(N_FFT / 2 + 1)
            val out = FloatArray(N_MELS * frames)
            for (t in 0 until frames) {
                val off = t * HOP
                for (i in 0 until N_FFT) {
                    re[i] = padded[off + i] * window[i]
                    im[i] = 0.0
                }
                fft(re, im)
                for (k in power.indices) power[k] = re[k] * re[k] + im[k] * im[k]
                for (b in 0 until N_MELS) out[b * frames + t] = ((ln(bank.apply(power, b) + 1e-5) + 4.5) / 5.0).toFloat()
            }
            return out
        }
    }

    /**
     * Windowed-sinc polyphase resampler (Blackman window, [ZERO_CROSSINGS] zero crossings each side of the low-pass at the lower
     * Nyquist × [CUTOFF]). Mono float in, mono float out; output length `floor(N · out / in)`. Simple and correct, not the
     * resampler the models were trained with (musicnn: librosa's of 2019; EfficientAT: librosa's soxr): see row 1691.
     */
    object Resampler {
        const val ZERO_CROSSINGS = 16
        const val CUTOFF = 0.95

        private fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)

        fun resample(x: FloatArray, inRate: Int, outRate: Int): FloatArray {
            require(inRate > 0 && outRate > 0)
            if (inRate == outRate) return x.copyOf()
            val g = gcd(inRate, outRate)
            val up = outRate / g // L
            val down = inRate / g // M
            val scale = min(1.0, up.toDouble() / down) // low-pass relative to the input Nyquist
            val fc = 0.5 * scale * CUTOFF // cycles per input sample
            val half = kotlin.math.ceil(ZERO_CROSSINGS / scale).toInt()
            val taps = 2 * half
            // table[phase][j]: weight of input sample (base - half + 1 + j) for an output at base + phase / L.
            val table = Array(up) { phase ->
                val frac = phase.toDouble() / up
                val row = DoubleArray(taps)
                var sum = 0.0
                for (j in 0 until taps) {
                    val t = (j - half + 1) - frac // input sample offset from the output position
                    val sinc = if (t == 0.0) 2.0 * fc else sin(2.0 * PI * fc * t) / (PI * t)
                    val w = blackman(t, half.toDouble())
                    row[j] = sinc * w
                    sum += row[j]
                }
                if (sum != 0.0) for (j in 0 until taps) row[j] /= sum // unity DC gain per phase
                row
            }
            val outLen = floor(x.size.toDouble() * up / down).toInt()
            val out = FloatArray(outLen)
            for (n in 0 until outLen) {
                val pos = n.toLong() * down
                val base = (pos / up).toInt()
                val phase = (pos % up).toInt()
                val row = table[phase]
                var acc = 0.0
                val first = base - half + 1
                for (j in 0 until taps) {
                    val k = first + j
                    if (k >= 0 && k < x.size) acc += row[j] * x[k]
                }
                out[n] = acc.toFloat()
            }
            return out
        }

        private fun blackman(t: Double, half: Double): Double {
            if (kotlin.math.abs(t) >= half) return 0.0
            val p = (t + half) / (2.0 * half) // 0..1
            return 0.42 - 0.5 * cos(2.0 * PI * p) + 0.08 * cos(4.0 * PI * p)
        }
    }

    /** Length of one analysed window, in seconds (EfficientAT was trained on 10-s clips). */
    const val WINDOW_SECONDS = 10

    /** musicnn reads each 10-s window as three consecutive 3-s patches (561 of its 625 frames). */
    const val PATCHES_PER_WINDOW = 3

    /** Pure: the musicnn log-mel frame where a window starting at [seconds] begins. */
    fun patchStartFrame(seconds: Double): Int = Math.round(seconds * Musicnn.SAMPLE_RATE / Musicnn.HOP).toInt()

    /** Where the windows start inside the clip (the owner's «varios trozos por canción»): ~10 s, ~25 s and the last full window. */
    val WINDOW_STARTS_SECONDS = intArrayOf(10, 25)

    /**
     * Pure: the start (in seconds) of each analysed window of a clip [clipSeconds] long: 10 s, 25 s and the last full window,
     * each kept only if it fits; a window that would overlap a kept one by more than half is dropped. A clip shorter than one
     * window gives none (the song is not analysed).
     */
    fun windowStarts(clipSeconds: Double): List<Double> {
        if (clipSeconds < WINDOW_SECONDS) return emptyList()
        val candidates = WINDOW_STARTS_SECONDS.map { it.toDouble() } + (clipSeconds - WINDOW_SECONDS)
        val kept = ArrayList<Double>()
        for (s in candidates) {
            if (s < 0 || s + WINDOW_SECONDS > clipSeconds + 1e-9) continue
            if (kept.any { kotlin.math.abs(it - s) < WINDOW_SECONDS / 2.0 }) continue
            kept += s
        }
        if (kept.isEmpty()) kept += (clipSeconds - WINDOW_SECONDS).coerceAtLeast(0.0)
        return kept
    }
}
