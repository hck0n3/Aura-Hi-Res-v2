package iad1tya.echo.music.playback

import iad1tya.echo.music.playback.audio.CrossfadeDjSweep
import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Locks the crossfade gain curves. These are the audio-critical invariants of the transition the owner
 * likes — any accidental change to the math must fail here before it ships.
 */
class CrossfadeMathTest {

    private val curves = listOf(0, 1, 2, 3, 4, 5, 6, 7, 8)

    @Test
    fun `every curve starts silent-in full-out and ends full-in silent-out`() {
        curves.forEach { curve ->
            val (in0, out0) = CrossfadeMath.getGains(curve, 0f)
            val (in1, out1) = CrossfadeMath.getGains(curve, 1f)
            assertEquals("curve $curve incoming at p=0", 0f, in0, 1e-4f)
            assertEquals("curve $curve outgoing at p=0", 1f, out0, 1e-4f)
            assertEquals("curve $curve incoming at p=1", 1f, in1, 1e-4f)
            assertEquals("curve $curve outgoing at p=1", 0f, out1, 1e-4f)
        }
    }

    @Test
    fun `every curve is monotonic - incoming rises outgoing falls`() {
        curves.forEach { curve ->
            var lastIn = -1f
            var lastOut = 2f
            for (step in 0..100) {
                val p = step / 100f
                val (fadeIn, fadeOut) = CrossfadeMath.getGains(curve, p)
                assertTrue("curve $curve incoming must not decrease (p=$p)", fadeIn >= lastIn - 1e-4f)
                assertTrue("curve $curve outgoing must not increase (p=$p)", fadeOut <= lastOut + 1e-4f)
                // Epsilon on both ends: cos(PI/2) in float is ~-4.4e-8, not exactly 0 (ExoPlayer clamps
                // volume to 0..1 internally, so the sub-float negative is inaudible and harmless).
                assertTrue(
                    "curve $curve gains in range (p=$p)",
                    fadeIn >= -1e-4f && fadeIn <= 1f + 1e-4f && fadeOut >= -1e-4f && fadeOut <= 1f + 1e-4f
                )
                lastIn = fadeIn
                lastOut = fadeOut
            }
        }
    }

    @Test
    fun `default curve 1 is equal-power - constant power through the whole blend`() {
        for (step in 0..100) {
            val p = step / 100f
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(1, p)
            assertEquals("in^2+out^2 must stay 1 at p=$p", 1f, fadeIn * fadeIn + fadeOut * fadeOut, 1e-3f)
        }
    }

    @Test
    fun `curve 0 is linear - amplitudes always sum to exactly 1`() {
        for (step in 0..100) {
            val p = step / 100f
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(0, p)
            assertEquals("in+out must stay 1 at p=$p", 1f, fadeIn + fadeOut, 1e-4f)
        }
    }

    @Test
    fun `curve 4 natural cross - the outgoing falls over the whole window, equal-power gains before headroom, dB table of row 1256`() {
        // Owner (beta 19): «el efecto de salida casi no se nota». Row 1256: equal-power sin/cos over the WHOLE window.
        fun db(g: Float) = 20.0 * log10(g.toDouble())
        for (step in 0..100) {
            val p = step / 100f
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(4, p)
            assertEquals("equal-power gains before the row-912 headroom at p=$p", 1f, fadeIn * fadeIn + fadeOut * fadeOut, 1e-3f)
            if (step in 1..99) assertTrue("outgoing still sounding at p=$p", fadeOut > CrossfadeLyricsPin.INAUDIBLE_CURVE_GAIN || p > 0.98f)
        }
        // Curve gain (before the row-912 headroom) still at −6 dB or louder at the midpoint (it is −3.01 dB).
        assertEquals(-3.01, db(CrossfadeMath.getGains(4, 0.5f).second), 0.01)
        // The registry table, 6 s fade: curve gains before headroom, outgoing (and mirrored incoming) in dB at 1..5 s.
        val sixOut = listOf(-0.30, -1.25, -3.01, -6.02, -11.74)
        for (s in 1..5) {
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(4, s / 6f)
            assertEquals("6 s fade, outgoing at $s s", sixOut[s - 1], db(fadeOut), 0.01)
            assertEquals("6 s fade, incoming at $s s", sixOut[5 - s], db(fadeIn), 0.01)
        }
        // 5 s fade at 1..4 s.
        val fiveOut = listOf(-0.44, -1.84, -4.61, -10.20)
        for (s in 1..4) {
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(4, s / 5f)
            assertEquals("5 s fade, outgoing at $s s", fiveOut[s - 1], db(fadeOut), 0.01)
            assertEquals("5 s fade, incoming at $s s", fiveOut[4 - s], db(fadeIn), 0.01)
        }
        // The old shape was silent from 85 % of the window on; the new one is still at −12 dB at 5 of 6 s.
        assertTrue(CrossfadeMath.getGains(4, 0.85f).second > 0.2f)
    }

    @Test
    fun `curve 4 DJ low-pass sweeps while the outgoing is still loud, other curves untouched`() {
        // The sweep ends exactly where the curve-4 outgoing reaches −6 dB.
        assertEquals(0.5f, CrossfadeMath.getGains(4, CrossfadeMath.NATURAL_DJ_SWEEP_END).second, 1e-4f)
        assertEquals(1f, CrossfadeMath.djOutgoingSweepProgress(4, CrossfadeMath.NATURAL_DJ_SWEEP_END), 1e-6f)
        assertEquals(1f, CrossfadeMath.djOutgoingSweepProgress(4, 1f), 0f)
        assertEquals(0f, CrossfadeMath.djOutgoingSweepProgress(4, 0f), 0f)
        // The cutoff reaches 1 kHz with the outgoing at −6 dB or louder (it used to be at −10 dB).
        var first = -1f
        for (step in 0..1000) {
            val p = step / 1000f
            if (CrossfadeDjSweep.lowPassCutoffHz(CrossfadeMath.djOutgoingSweepProgress(4, p)) <= 1000f) { first = p; break }
        }
        assertTrue("cutoff reaches 1 kHz at p=$first", first in 0.25f..0.3f) // row 1355: earlier (was 0.3..0.5)
        assertTrue(CrossfadeMath.getGains(4, first).second >= 0.5f)
        // Full sweep done by 2/3 of the window, then held at its end.
        assertEquals(
            CrossfadeDjSweep.lowPassCutoffHz(1f),
            CrossfadeDjSweep.lowPassCutoffHz(CrossfadeMath.djOutgoingSweepProgress(4, 0.8f)),
            0f,
        )
        for (curve in listOf(0, 1, 2, 3, 5, 6, 7, 8)) for (step in 0..100) {
            val p = step / 100f
            assertEquals("curve $curve sweep untouched", p, CrossfadeMath.djOutgoingSweepProgress(curve, p), 0f)
        }
    }

    @Test
    fun `curve 5 V-fade - outgoing dies at the midpoint, incoming is born there, never both audible`() {
        // First half: fade-out only — the incoming stays silent.
        val (inEarly, outEarly) = CrossfadeMath.getGains(5, 0.25f)
        assertEquals("incoming silent in the first half", 0f, inEarly, 1e-4f)
        assertEquals("outgoing mid-fade at p=0.25 (cos pi/4)", 0.70711f, outEarly, 1e-3f)
        // Midpoint: back-to-back handover — the outgoing has just reached 0 and the incoming starts
        // rising from 0 at that very instant (a=b=0.5, so there is NO silence gap in between).
        val (inMid, outMid) = CrossfadeMath.getGains(5, 0.5f)
        assertEquals("outgoing fully out at p=0.5", 0f, outMid, 1e-4f)
        assertEquals("incoming starts exactly at p=0.5", 0f, inMid, 1e-4f)
        // Second half: fade-in only — the outgoing stays silent.
        val (inLate, outLate) = CrossfadeMath.getGains(5, 0.75f)
        assertEquals("outgoing silent in the second half", 0f, outLate, 1e-4f)
        assertEquals("incoming mid-fade at p=0.75 (sin pi/4)", 0.70711f, inLate, 1e-3f)
        // The defining property: the two songs are NEVER audible at the same time.
        for (step in 0..100) {
            val p = step / 100f
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(5, p)
            assertTrue("tracks must never overlap (p=$p)", fadeIn < 1e-3f || fadeOut < 1e-3f)
        }
    }

    @Test
    fun `curve 6 dB-linear - minus 30dB deep valley at the midpoint, mirrored halves`() {
        // Straight line in dB over R=60dB: at p=0.5 each track sits at −30dB → raw 10^−1.5 (~0.0316),
        // then the exact endpoint splice (subtract the 10^−3 floor, renormalize) gives ~0.03065.
        val expectedMid = ((Math.pow(10.0, -1.5) - 1e-3) / (1.0 - 1e-3)).toFloat()
        val (inMid, outMid) = CrossfadeMath.getGains(6, 0.5f)
        assertEquals("outgoing at −30dB (spliced) at p=0.5", expectedMid, outMid, 1e-4f)
        assertEquals("incoming at −30dB (spliced) at p=0.5", expectedMid, inMid, 1e-4f)
        // "Dies for real": the outgoing is below −20dB (0.1) well before the midpoint region ends.
        assertTrue("outgoing under 0.1 by p=0.35", CrossfadeMath.getGains(6, 0.35f).second < 0.1f)
        // The incoming is the exact mirror of the outgoing: g_in(p) = g_out(1−p).
        for (step in 0..100) {
            val p = step / 100f
            val fadeIn = CrossfadeMath.getGains(6, p).first
            val mirroredOut = CrossfadeMath.getGains(6, 1f - p).second
            assertEquals("g_in(p) must equal g_out(1−p) at p=$p", mirroredOut, fadeIn, 1e-4f)
        }
    }

    @Test
    fun `curve 7 deep dip - a minus 12dB cubic breath at the center, never silence, distinct from curve 3`() {
        val (inMid, outMid) = CrossfadeMath.getGains(7, 0.5f)
        assertEquals("incoming at 0.125 at the center", 0.125f, inMid, 1e-4f)
        assertEquals("outgoing at 0.125 at the center", 0.125f, outMid, 1e-4f)
        assertEquals("summed amplitude dips to 0.25 (−12dB) at the center", 0.25f, inMid + outMid, 1e-4f)
        // The dip is a deep breath, not silence: summed amplitude never falls below 0.25 anywhere.
        for (step in 0..100) {
            val p = step / 100f
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(7, p)
            assertTrue("sum must stay >= 0.25 (p=$p)", fadeIn + fadeOut >= 0.25f - 1e-4f)
        }
        // Cubic ≠ parabolic: curve 7 must NOT alias curve 3 (the original parabolic dipped duplicate).
        val three = CrossfadeMath.getGains(3, 0.5f)
        assertTrue("curve 7 must differ from curve 3", kotlin.math.abs(three.first - inMid) > 0.05f)
    }

    @Test
    fun `curve 8 equal-gain - amplitudes sum to exactly 1 with zero-slope ends`() {
        for (step in 0..100) {
            val p = step / 100f
            val (fadeIn, fadeOut) = CrossfadeMath.getGains(8, p)
            assertEquals("in+out must stay exactly 1 at p=$p", 1f, fadeIn + fadeOut, 1e-4f)
        }
        // Zero-slope ends (raised cosine): the edges barely move — gentlest possible start/landing.
        assertTrue("gentle start (<0.01 at p=0.05)", CrossfadeMath.getGains(8, 0.05f).first < 0.01f)
        assertTrue("gentle landing (>0.99 at p=0.95)", CrossfadeMath.getGains(8, 0.95f).first > 0.99f)
    }

    @Test
    fun `unknown curve falls back to linear`() {
        for (step in 0..10) {
            val p = step / 10f
            assertEquals(CrossfadeMath.getGains(0, p), CrossfadeMath.getGains(99, p))
        }
    }
}
