/**
 * Mixed-radix (2, 3, 4, 5) FFT used by the karaoke STFT.
 *
 * Adapted from limusic `crates/karaoke/src/stft.rs` (GPL-3.0), which relies on the `realfft` crate:
 * this file replaces that crate with the same conventions (forward `e^{-i}`, unnormalised inverse,
 * real inverse returning `n * x`).
 *
 * Plans keep their own work arrays, so a plan is not thread-safe: use one per thread.
 */
package iad1tya.echo.music.karaoke

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Complex FFT plan for one size. Data is interleaved `re, im`, length `2 * n`, transformed in place. */
class KaraokeComplexFft(val n: Int) {
    private val radices: IntArray
    private val twiddles: Array<FloatArray>
    private val work = FloatArray(2 * n)

    init {
        require(n >= 1) { "FFT size must be positive" }
        val list = ArrayList<Int>()
        var rest = n
        while (rest % 4 == 0) { list.add(4); rest /= 4 }
        while (rest % 2 == 0) { list.add(2); rest /= 2 }
        while (rest % 3 == 0) { list.add(3); rest /= 3 }
        while (rest % 5 == 0) { list.add(5); rest /= 5 }
        require(rest == 1) { "FFT size $n is not a product of 2, 3 and 5" }
        radices = list.toIntArray()
        var len = n
        twiddles = Array(radices.size) { stage ->
            val r = radices[stage]
            val m = len / r
            val tw = FloatArray(2 * m * (r - 1))
            for (p in 0 until m) {
                for (k in 1 until r) {
                    // Double so the table carries no float rounding of the angle itself.
                    val angle = -2.0 * PI * p.toDouble() * k.toDouble() / len.toDouble()
                    val idx = 2 * (p * (r - 1) + (k - 1))
                    tw[idx] = cos(angle).toFloat()
                    tw[idx + 1] = sin(angle).toFloat()
                }
            }
            len = m
            tw
        }
    }

    fun forward(data: FloatArray) = transform(data)

    /** Unnormalised: `inverse(forward(x)) == n * x`. */
    fun inverse(data: FloatArray) {
        conjugate(data)
        transform(data)
        conjugate(data)
    }

    private fun conjugate(data: FloatArray) {
        var i = 1
        val end = 2 * n
        while (i < end) { data[i] = -data[i]; i += 2 }
    }

    // Stockham autosort, decimation in frequency: natural order in and out, no bit reversal.
    private fun transform(data: FloatArray) {
        require(data.size >= 2 * n) { "FFT buffer too small" }
        var x = data
        var y = work
        var len = n
        var s = 1
        for (stage in radices.indices) {
            val r = radices[stage]
            val m = len / r
            val tw = twiddles[stage]
            when (r) {
                2 -> radix2(x, y, m, s, tw)
                3 -> radix3(x, y, m, s, tw)
                4 -> radix4(x, y, m, s, tw)
                else -> radix5(x, y, m, s, tw)
            }
            val t = x; x = y; y = t
            len = m
            s *= r
        }
        if (x !== data) System.arraycopy(x, 0, data, 0, 2 * n)
    }

    private fun radix2(x: FloatArray, y: FloatArray, m: Int, s: Int, tw: FloatArray) {
        for (p in 0 until m) {
            val wr = tw[2 * p]; val wi = tw[2 * p + 1]
            for (q in 0 until s) {
                val i0 = 2 * (q + s * p); val i1 = 2 * (q + s * (p + m))
                val ar = x[i0]; val ai = x[i0 + 1]; val br = x[i1]; val bi = x[i1 + 1]
                val o0 = 2 * (q + s * (2 * p)); val o1 = o0 + 2 * s
                y[o0] = ar + br; y[o0 + 1] = ai + bi
                val dr = ar - br; val di = ai - bi
                y[o1] = dr * wr - di * wi; y[o1 + 1] = dr * wi + di * wr
            }
        }
    }

    private fun radix3(x: FloatArray, y: FloatArray, m: Int, s: Int, tw: FloatArray) {
        val h = SIN_60
        for (p in 0 until m) {
            val t = 4 * p
            val w1r = tw[t]; val w1i = tw[t + 1]; val w2r = tw[t + 2]; val w2i = tw[t + 3]
            for (q in 0 until s) {
                val i0 = 2 * (q + s * p); val i1 = 2 * (q + s * (p + m)); val i2 = 2 * (q + s * (p + 2 * m))
                val a0r = x[i0]; val a0i = x[i0 + 1]
                val a1r = x[i1]; val a1i = x[i1 + 1]
                val a2r = x[i2]; val a2i = x[i2 + 1]
                val tr = a1r + a2r; val ti = a1i + a2i
                val ur = a1r - a2r; val ui = a1i - a2i
                val mr = a0r - 0.5f * tr; val mi = a0i - 0.5f * ti
                val b1r = mr + h * ui; val b1i = mi - h * ur
                val b2r = mr - h * ui; val b2i = mi + h * ur
                val o0 = 2 * (q + s * (3 * p)); val o1 = o0 + 2 * s; val o2 = o1 + 2 * s
                y[o0] = a0r + tr; y[o0 + 1] = a0i + ti
                y[o1] = b1r * w1r - b1i * w1i; y[o1 + 1] = b1r * w1i + b1i * w1r
                y[o2] = b2r * w2r - b2i * w2i; y[o2 + 1] = b2r * w2i + b2i * w2r
            }
        }
    }

    private fun radix4(x: FloatArray, y: FloatArray, m: Int, s: Int, tw: FloatArray) {
        for (p in 0 until m) {
            val t = 6 * p
            val w1r = tw[t]; val w1i = tw[t + 1]; val w2r = tw[t + 2]; val w2i = tw[t + 3]
            val w3r = tw[t + 4]; val w3i = tw[t + 5]
            for (q in 0 until s) {
                val i0 = 2 * (q + s * p); val i1 = 2 * (q + s * (p + m))
                val i2 = 2 * (q + s * (p + 2 * m)); val i3 = 2 * (q + s * (p + 3 * m))
                val a0r = x[i0]; val a0i = x[i0 + 1]
                val a1r = x[i1]; val a1i = x[i1 + 1]
                val a2r = x[i2]; val a2i = x[i2 + 1]
                val a3r = x[i3]; val a3i = x[i3 + 1]
                val t0r = a0r + a2r; val t0i = a0i + a2i
                val t1r = a0r - a2r; val t1i = a0i - a2i
                val t2r = a1r + a3r; val t2i = a1i + a3i
                val t3r = a1r - a3r; val t3i = a1i - a3i
                val b1r = t1r + t3i; val b1i = t1i - t3r
                val b2r = t0r - t2r; val b2i = t0i - t2i
                val b3r = t1r - t3i; val b3i = t1i + t3r
                val o0 = 2 * (q + s * (4 * p)); val o1 = o0 + 2 * s; val o2 = o1 + 2 * s; val o3 = o2 + 2 * s
                y[o0] = t0r + t2r; y[o0 + 1] = t0i + t2i
                y[o1] = b1r * w1r - b1i * w1i; y[o1 + 1] = b1r * w1i + b1i * w1r
                y[o2] = b2r * w2r - b2i * w2i; y[o2 + 1] = b2r * w2i + b2i * w2r
                y[o3] = b3r * w3r - b3i * w3i; y[o3 + 1] = b3r * w3i + b3i * w3r
            }
        }
    }

    private fun radix5(x: FloatArray, y: FloatArray, m: Int, s: Int, tw: FloatArray) {
        val c1 = C1_5; val c2 = C2_5; val s1 = S1_5; val s2 = S2_5
        for (p in 0 until m) {
            val t = 8 * p
            val w1r = tw[t]; val w1i = tw[t + 1]; val w2r = tw[t + 2]; val w2i = tw[t + 3]
            val w3r = tw[t + 4]; val w3i = tw[t + 5]; val w4r = tw[t + 6]; val w4i = tw[t + 7]
            for (q in 0 until s) {
                val i0 = 2 * (q + s * p); val i1 = 2 * (q + s * (p + m)); val i2 = 2 * (q + s * (p + 2 * m))
                val i3 = 2 * (q + s * (p + 3 * m)); val i4 = 2 * (q + s * (p + 4 * m))
                val a0r = x[i0]; val a0i = x[i0 + 1]
                val t1r = x[i1] + x[i4]; val t1i = x[i1 + 1] + x[i4 + 1]
                val u1r = x[i1] - x[i4]; val u1i = x[i1 + 1] - x[i4 + 1]
                val t2r = x[i2] + x[i3]; val t2i = x[i2 + 1] + x[i3 + 1]
                val u2r = x[i2] - x[i3]; val u2i = x[i2 + 1] - x[i3 + 1]
                val ar = a0r + c1 * t1r + c2 * t2r; val ai = a0i + c1 * t1i + c2 * t2i
                val br = a0r + c2 * t1r + c1 * t2r; val bi = a0i + c2 * t1i + c1 * t2i
                val vr = s1 * u1r + s2 * u2r; val vi = s1 * u1i + s2 * u2i
                val zr = s2 * u1r - s1 * u2r; val zi = s2 * u1i - s1 * u2i
                val b1r = ar + vi; val b1i = ai - vr
                val b4r = ar - vi; val b4i = ai + vr
                val b2r = br + zi; val b2i = bi - zr
                val b3r = br - zi; val b3i = bi + zr
                val o0 = 2 * (q + s * (5 * p)); val o1 = o0 + 2 * s; val o2 = o1 + 2 * s
                val o3 = o2 + 2 * s; val o4 = o3 + 2 * s
                y[o0] = a0r + t1r + t2r; y[o0 + 1] = a0i + t1i + t2i
                y[o1] = b1r * w1r - b1i * w1i; y[o1 + 1] = b1r * w1i + b1i * w1r
                y[o2] = b2r * w2r - b2i * w2i; y[o2 + 1] = b2r * w2i + b2i * w2r
                y[o3] = b3r * w3r - b3i * w3i; y[o3 + 1] = b3r * w3i + b3i * w3r
                y[o4] = b4r * w4r - b4i * w4i; y[o4 + 1] = b4r * w4i + b4i * w4r
            }
        }
    }

    private companion object {
        val SIN_60 = (sqrt(3.0) / 2.0).toFloat()
        val C1_5 = cos(2.0 * PI / 5.0).toFloat()
        val C2_5 = cos(4.0 * PI / 5.0).toFloat()
        val S1_5 = sin(2.0 * PI / 5.0).toFloat()
        val S2_5 = sin(4.0 * PI / 5.0).toFloat()
    }
}

/**
 * Real-input FFT plan for one size `n` (any product of 2, 3 and 5).
 *
 * [forward] takes `n` reals and writes `bins = n / 2 + 1` complex values interleaved `re, im`.
 * [inverse] takes those bins and writes `n` reals equal to `n * x`, like `realfft`'s c2r; the
 * imaginary parts of the DC bin (and of the Nyquist bin when `n` is even) are ignored.
 */
class KaraokeRealFft(val n: Int) {
    val bins: Int = n / 2 + 1
    private val even = n % 2 == 0
    private val half = n / 2
    private val complex = KaraokeComplexFft(if (even) half.coerceAtLeast(1) else n)
    private val buf = FloatArray(2 * (if (even) half.coerceAtLeast(1) else n))
    private val rtw: FloatArray

    init {
        require(n >= 2) { "Real FFT size must be at least 2" }
        rtw = FloatArray(2 * (half + 1))
        for (k in 0..half) {
            val angle = -2.0 * PI * k.toDouble() / n.toDouble()
            rtw[2 * k] = cos(angle).toFloat()
            rtw[2 * k + 1] = sin(angle).toFloat()
        }
    }

    fun forward(input: FloatArray, output: FloatArray) {
        require(input.size >= n && output.size >= 2 * bins) { "Real FFT buffer too small" }
        if (!even) {
            for (j in 0 until n) { buf[2 * j] = input[j]; buf[2 * j + 1] = 0f }
            complex.forward(buf)
            System.arraycopy(buf, 0, output, 0, 2 * bins)
            return
        }
        // Packs even/odd samples as one complex signal of half the size, then splits the spectra.
        System.arraycopy(input, 0, buf, 0, n)
        complex.forward(buf)
        val h = half
        for (k in 0..h) {
            val ik = 2 * (if (k == h) 0 else k)
            val ic = 2 * (if (k == 0) 0 else h - k)
            val zr = buf[ik]; val zi = buf[ik + 1]
            val cr = buf[ic]; val ci = -buf[ic + 1]
            val er = 0.5f * (zr + cr); val ei = 0.5f * (zi + ci)
            val odr = 0.5f * (zi - ci); val odi = -0.5f * (zr - cr)
            val wr = rtw[2 * k]; val wi = rtw[2 * k + 1]
            output[2 * k] = er + (odr * wr - odi * wi)
            output[2 * k + 1] = ei + (odr * wi + odi * wr)
        }
    }

    fun inverse(input: FloatArray, output: FloatArray) {
        require(input.size >= 2 * bins && output.size >= n) { "Real FFT buffer too small" }
        if (!even) {
            buf[0] = input[0]; buf[1] = 0f
            for (k in 1 until bins) {
                buf[2 * k] = input[2 * k]; buf[2 * k + 1] = input[2 * k + 1]
                buf[2 * (n - k)] = input[2 * k]; buf[2 * (n - k) + 1] = -input[2 * k + 1]
            }
            complex.inverse(buf)
            for (j in 0 until n) output[j] = buf[2 * j]
            return
        }
        val h = half
        for (k in 0 until h) {
            val xr = input[2 * k]; val xi = if (k == 0) 0f else input[2 * k + 1]
            val c = h - k
            val cr = input[2 * c]; val ci = if (c == h) 0f else -input[2 * c + 1]
            val er = xr + cr; val ei = xi + ci
            val dr = xr - cr; val di = xi - ci
            // times conj(W^k)
            val wr = rtw[2 * k]; val wi = -rtw[2 * k + 1]
            val odr = dr * wr - di * wi; val odi = dr * wi + di * wr
            buf[2 * k] = er - odi
            buf[2 * k + 1] = ei + odr
        }
        complex.inverse(buf)
        System.arraycopy(buf, 0, output, 0, n)
    }
}
